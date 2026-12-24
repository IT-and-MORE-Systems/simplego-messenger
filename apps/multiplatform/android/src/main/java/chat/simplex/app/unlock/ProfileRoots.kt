package chat.simplex.app.unlock

import chat.simplex.app.vault.VaultStore
import chat.simplex.common.simplego.favourites.FavouritesCode
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom

/** What the core does for a root: open a new database set at a prefix with a key, and close it again. */
interface RootDatabases {
  /**
   * Creates and initialises the encrypted database set at [prefix] with [key] and closes it again.
   * With [profileName] a user with that name is created in it. True if that worked.
   */
  fun create(prefix: String, key: String, profileName: String?): Boolean

  /** A new random database key. */
  fun randomKey(): String
}

/**
 * The state a root keeps for itself, sealed with a key derived from that root's database key, so it is
 * known only to whoever has that root open. An unused root holds random bytes of the same size instead.
 *
 * - [emergencySet]: an emergency calculation is set for this root, with [effect] (a slot flag).
 * - [eraseOther]: the other root is to be erased (set before the erase starts, cleared when it is done).
 * - [statusBarOff]: the connection status bar is switched off for this root (B28; on by default, so a
 *   record written before B28 reads as on).
 * - [vaultCopyOff]: received attachments are not copied into the Vault of this root (B29; on by default,
 *   so a record written before B29 reads as on).
 * - [metaCleanOn]: metadata is removed from received files as they are filed (B30; off by default, so a
 *   record written before B30 reads as off).
 * - [contactsByName]: the chat list sorts contacts by name instead of by the last message (B30; off by
 *   default, so a record written before B30 sorts by the last message).
 * - [shareNoAsk], [saveNoAsk]: the user ticked "Don't ask again" in the question before sharing or
 *   saving a chat file (B32; off by default, so a record written before B32 asks).
 * - [typingHapticsOff]: the own keyboard does not vibrate on a key press (B33; on by default, so a record
 *   written before B33 vibrates).
 * - [muted]: Mute is on for this root (B34): the core does not connect to a relay until it is switched off
 *   (off by default, so a record written before B34 is not muted).
 * - [groupsApp], [vaultApp]: what the user chose for the App (B35): [APP_ACTIVE], [APP_OFF] or [APP_REMOVED]
 *   (active by default, so a record written before B35 has both Apps in use).
 * - [textStep]: the text size the user chose (B35b, a code of `SgTextStep`), 0 while none was chosen: the
 *   messenger then follows Android's font size.
 * - [vaultWipe]: the Vault was removed and its files are to be deleted (B35b): set in the same write that
 *   removes the App, cleared when nothing is left, so that an interruption is finished at the next opening.
 * - [groupsLeave]: the Groups were removed and this phone is to leave and delete them (B35b): set in the same
 *   write that removes the App, cleared when no group is left and the members have been told.
 * - [appOrder]: the order of the Apps page (B35b), the codes of `SgApps`, empty for the built-in order.
 * - [autoLock]: what the automatic lock does (B36), a code of [AutoLock]: 0 while nothing was taken over yet.
 */
data class RootState(
  val emergencySet: Boolean = false,
  val effect: Int = KeySlots.FLAG_KEEP,
  val eraseOther: Boolean = false,
  val statusBarOff: Boolean = false,
  val vaultCopyOff: Boolean = false,
  val metaCleanOn: Boolean = false,
  val contactsByName: Boolean = false,
  val shareNoAsk: Boolean = false,
  val saveNoAsk: Boolean = false,
  val typingHapticsOff: Boolean = false,
  val muted: Boolean = false,
  val groupsApp: Int = APP_ACTIVE,
  val vaultApp: Int = APP_ACTIVE,
  val textStep: Int = 0,
  val vaultWipe: Boolean = false,
  val appOrder: List<Int> = emptyList(),
  val groupsLeave: Boolean = false,
  val autoLock: Int = 0,
) {
  companion object {
    const val APP_ACTIVE = 0
    const val APP_OFF = 1
    const val APP_REMOVED = 2
  }
}

/**
 * The two storage roots of the messenger in the app's data directory. Root X is what slot X opens.
 * Each root has the same set of names, built from its name N:
 *
 * - `N_chat.db`, `N_agent.db`: the core's encrypted database set (with `-wal`, `-shm`, `-journal` while open),
 * - `N_settings.bin`: the sealed [RootState],
 * - `N_typing.bin`: the sealed Recent emojis of the own keyboard (B33), a fixed size whatever it holds,
 * - `N_dock.bin`: the sealed assignment of the Dock (B34), a fixed size whatever it holds,
 * - `N_favourites.bin`: the sealed favourites bar (B35c), a fixed size whatever it holds,
 * - `N/app_files`, `N/temp_files`: the core's files directories,
 * - `N/vault`: the root's Vault ([VaultStore]), the same shape in every root, used or unused.
 *
 * Root 0 is upstream's layout (`files`), so an existing profile stays where it is. Nothing here names
 * which root is in use or which was opened last. The caller never touches a root the core has open.
 */
class ProfileRoots(
  private val dataDir: File,
  private val databases: RootDatabases,
  private val random: SecureRandom = SecureRandom(),
) {
  fun name(index: Int): String = NAMES[index]

  fun prefix(index: Int): String = File(dataDir, NAMES[index]).absolutePath

  fun databaseFiles(index: Int): List<File> = DB_SUFFIXES.map { File(dataDir, NAMES[index] + it) }

  fun recordFile(index: Int): File = File(dataDir, NAMES[index] + RECORD_SUFFIX)

  /** What the chat history of the root takes: its database files with their journals (B36). */
  fun historyBytes(index: Int): Long =
    databaseFiles(index).sumOf { db -> (listOf(db) + JOURNAL_SUFFIXES.map { File(db.path + it) }).sumOf { it.length() } }

  /** The root's sealed Recent emojis (B33). */
  fun typingFile(index: Int): File = File(dataDir, NAMES[index] + TYPING_SUFFIX)

  /** The root's sealed Dock assignment (B34). */
  fun dockFile(index: Int): File = File(dataDir, NAMES[index] + DOCK_SUFFIX)

  /** The root's sealed favourites bar (B35c). */
  fun favouritesFile(index: Int): File = File(dataDir, NAMES[index] + FAVOURITES_SUFFIX)

  fun directories(index: Int): List<File> = DIRS.map { File(File(dataDir, NAMES[index]), it) }

  /** The root's Vault folder (B29). */
  fun vaultDir(index: Int): File = File(File(dataDir, NAMES[index]), VaultStore.DIR)

  /** The core's directories and the shape of the Vault ([VaultStore.ensureShape]); nothing that exists is changed. */
  private fun ensureDirectories(index: Int) {
    directories(index).forEach { it.mkdirs() }
    VaultStore.ensureShape(vaultDir(index), random)
  }

  /** Every file of the root that can exist: the databases with their journals and backups, the records. */
  fun allFiles(index: Int): List<File> =
    databaseFiles(index).flatMap { db -> listOf(db) + SIDE_SUFFIXES.map { File(db.path + it) } } + recordFile(index) +
      File(recordFile(index).path + ".tmp") + typingFile(index) + File(typingFile(index).path + ".tmp") +
      dockFile(index) + File(dockFile(index).path + ".tmp") +
      favouritesFile(index) + File(favouritesFile(index).path + ".tmp")

  /** The database set, the record and the directories exist. */
  fun isComplete(index: Int): Boolean =
    databaseFiles(index).all { it.isFile } && recordFile(index).isFile && recordFile(index).length() == RECORD_BYTES.toLong() &&
      directories(index).all { it.isDirectory }

  fun bothComplete(): Boolean = isComplete(0) && isComplete(1)

  /** Root [index] holds a database (used or unused). */
  fun hasDatabase(index: Int): Boolean = databaseFiles(index).all { it.isFile }

  /**
   * Makes sure the root has all its names. A root without any database file becomes an unused root. A
   * root with a database is never deleted here: only a missing record (random bytes until the root is
   * opened, see [stateOrDefault]) and missing directories are added. Never call it for a root the core
   * is creating.
   */
  fun ensurePresent(index: Int): Boolean {
    if (databaseFiles(index).none { it.exists() }) return createUnused(index)
    val f = recordFile(index)
    if (!f.isFile || f.length() != RECORD_BYTES.toLong()) writeRaw(index, ByteArray(RECORD_BYTES).also { random.nextBytes(it) })
    randomTypingIfMissing(index)
    randomDockIfMissing(index)
    randomFavouritesIfMissing(index)
    ensureDirectories(index)
    return isComplete(index)
  }

  /**
   * The state of the open root [index]. A record that its key does not open (a root from before the
   * records, or a damaged record) is replaced by the default state, so the root has a record of its own.
   */
  fun stateOrDefault(index: Int, key: String): RootState =
    readState(index, key) ?: RootState().also { writeState(index, key, it) }

  /**
   * A real, initialised, encrypted database set whose key is thrown away, a record of random bytes and
   * empty directories, in place of whatever the root held.
   */
  fun createUnused(index: Int): Boolean {
    delete(index)
    val ok = databases.create(prefix(index), databases.randomKey(), null)
    writeRaw(index, ByteArray(RECORD_BYTES).also { random.nextBytes(it) })
    writeRawTo(typingFile(index), ByteArray(TYPING_BYTES).also { random.nextBytes(it) })
    writeRawTo(dockFile(index), ByteArray(DOCK_BYTES).also { random.nextBytes(it) })
    writeRawTo(favouritesFile(index), ByteArray(FAVOURITES_BYTES).also { random.nextBytes(it) })
    ensureDirectories(index)
    return ok && isComplete(index)
  }

  /** A new database set with [key] and a user named [profileName], a record with the default state. */
  fun createUsed(index: Int, key: String, profileName: String): Boolean {
    delete(index)
    if (!databases.create(prefix(index), key, profileName)) {
      createUnused(index)
      return false
    }
    writeState(index, key, RootState())
    writeRecent(index, key, emptyList())
    writeDock(index, key, null)
    writeFavourites(index, key, null)
    ensureDirectories(index)
    return isComplete(index)
  }

  /** Deletes the database files, the record, the directories and the Vault of the root (with their content). */
  fun delete(index: Int) {
    allFiles(index).forEach { it.delete() }
    directories(index).forEach { it.deleteRecursively() }
    vaultDir(index).deleteRecursively()
    // The root's own directory goes when it is empty (root 0 shares it with upstream's other files)
    File(dataDir, NAMES[index]).let { if (it.isDirectory && it.list()?.isEmpty() == true) it.delete() }
  }

  /**
   * Upstream's delete of the database, for root [index] (the root in use, its store closed): the
   * database files with their journals and backups go and the root's directories are emptied. The
   * Vault goes with the profile (its key came from the deleted database's key) and an empty shape takes
   * its place, and so do the Recent emojis, the Dock assignment and the favourites bar (random bytes until
   * the next database writes its own). The
   * root's record (the lock's state of the root, which follows the key of the next database) and every
   * file of the other root and of upstream's shared directories stay.
   */
  fun deleteDatabase(index: Int) {
    databaseFiles(index).flatMap { db -> listOf(db) + SIDE_SUFFIXES.map { File(db.path + it) } }.forEach { it.delete() }
    directories(index).forEach {
      it.deleteRecursively()
      it.mkdirs()
    }
    vaultDir(index).deleteRecursively()
    VaultStore.ensureShape(vaultDir(index), random)
    writeRawTo(typingFile(index), ByteArray(TYPING_BYTES).also { random.nextBytes(it) })
    writeRawTo(dockFile(index), ByteArray(DOCK_BYTES).also { random.nextBytes(it) })
    writeRawTo(favouritesFile(index), ByteArray(FAVOURITES_BYTES).also { random.nextBytes(it) })
  }

  /** The state of the root, or null if [key] does not open its record. */
  fun readState(index: Int, key: String): RootState? {
    val f = recordFile(index)
    if (!f.isFile || f.length() != RECORD_BYTES.toLong()) return null
    val plain = RootRecordCipher.open(key, f.readBytes()) ?: return null
    try {
      if (plain[0] != RECORD_VERSION) return null
      return RootState(plain[1].toInt() == 1, plain[2].toInt() and 0xff, plain[3].toInt() == 1, plain[4].toInt() == 1, plain[5].toInt() == 1, plain[6].toInt() == 1, plain[7].toInt() == 1, plain[8].toInt() == 1, plain[9].toInt() == 1, plain[10].toInt() == 1, plain[11].toInt() == 1, plain[12].toInt(), plain[13].toInt(),
        textStep = plain[14].toInt(), vaultWipe = plain[15].toInt() == 1,
        appOrder = plain.slice(ORDER_AT until ORDER_AT + ORDER_BYTES).map { it.toInt() }.takeWhile { it != 0 },
        groupsLeave = plain[GROUPS_LEAVE_AT].toInt() == 1,
        autoLock = plain[AUTO_LOCK_AT].toInt() and 0xff)
    } finally {
      plain.fill(0)
    }
  }

  fun writeState(index: Int, key: String, state: RootState) {
    val plain = ByteArray(RECORD_PLAIN_BYTES)
    plain[0] = RECORD_VERSION
    plain[1] = if (state.emergencySet) 1 else 0
    plain[2] = state.effect.toByte()
    plain[3] = if (state.eraseOther) 1 else 0
    plain[4] = if (state.statusBarOff) 1 else 0
    plain[5] = if (state.vaultCopyOff) 1 else 0
    plain[6] = if (state.metaCleanOn) 1 else 0
    plain[7] = if (state.contactsByName) 1 else 0
    plain[8] = if (state.shareNoAsk) 1 else 0
    plain[9] = if (state.saveNoAsk) 1 else 0
    plain[10] = if (state.typingHapticsOff) 1 else 0
    plain[11] = if (state.muted) 1 else 0
    plain[12] = state.groupsApp.toByte()
    plain[13] = state.vaultApp.toByte()
    plain[14] = state.textStep.toByte()
    plain[15] = if (state.vaultWipe) 1 else 0
    state.appOrder.take(ORDER_BYTES).forEachIndexed { i, code -> plain[ORDER_AT + i] = code.toByte() }
    plain[GROUPS_LEAVE_AT] = if (state.groupsLeave) 1 else 0
    plain[AUTO_LOCK_AT] = state.autoLock.toByte()
    val nonce = ByteArray(RootRecordCipher.NONCE_BYTES).also { random.nextBytes(it) }
    writeRaw(index, RootRecordCipher.seal(key, nonce, plain))
  }

  /**
   * The Recent emojis of the open root [index] (B33), newest first, or an empty list if [key] does not
   * open the file (none yet, or random bytes).
   */
  fun readRecent(index: Int, key: String): List<String> {
    val f = typingFile(index)
    if (!f.isFile || f.length() != TYPING_BYTES.toLong()) return emptyList()
    val plain = RootRecordCipher.open(key, f.readBytes(), TYPING_INFO) ?: return emptyList()
    try {
      if (plain[0] != TYPING_VERSION) return emptyList()
      val count = plain[1].toInt() and 0xff
      val out = ArrayList<String>(count)
      var p = 2
      repeat(count) {
        if (p >= plain.size) return out
        val len = plain[p].toInt() and 0xff
        if (p + 1 + len > plain.size) return out
        out += String(plain, p + 1, len, Charsets.UTF_8)
        p += 1 + len
      }
      return out
    } finally {
      plain.fill(0)
    }
  }

  /** Stores [recent] (newest first) for the open root [index]; what does not fit the fixed size is left out, oldest first. */
  fun writeRecent(index: Int, key: String, recent: List<String>) {
    val plain = ByteArray(TYPING_PLAIN_BYTES)
    plain[0] = TYPING_VERSION
    var p = 2
    var count = 0
    for (e in recent) {
      val b = e.toByteArray(Charsets.UTF_8)
      if (b.isEmpty() || b.size > 255 || p + 1 + b.size > plain.size || count == 255) break
      plain[p] = b.size.toByte()
      b.copyInto(plain, p + 1)
      p += 1 + b.size
      count++
    }
    plain[1] = count.toByte()
    val nonce = ByteArray(RootRecordCipher.NONCE_BYTES).also { random.nextBytes(it) }
    try {
      writeRawTo(typingFile(index), RootRecordCipher.seal(key, nonce, plain, TYPING_INFO))
    } finally {
      plain.fill(0)
    }
  }

  /** The open root [index] gets an empty Recent file of its own if it has none of the right size. */
  fun ensureTyping(index: Int, key: String) {
    val f = typingFile(index)
    if (!f.isFile || f.length() != TYPING_BYTES.toLong()) writeRecent(index, key, emptyList())
  }

  /**
   * The Dock assignment of the open root [index] (B34) as its text, or null if there is none (a new root)
   * or [key] does not open the file (random bytes).
   */
  fun readDock(index: Int, key: String): String? {
    val f = dockFile(index)
    if (!f.isFile || f.length() != DOCK_BYTES.toLong()) return null
    val plain = RootRecordCipher.open(key, f.readBytes(), DOCK_INFO) ?: return null
    try {
      if (plain[0] != DOCK_VERSION) return null
      val len = ((plain[1].toInt() and 0xff) shl 8) or (plain[2].toInt() and 0xff)
      if (len == 0 || 3 + len > plain.size) return null
      return String(plain, 3, len, Charsets.UTF_8)
    } finally {
      plain.fill(0)
    }
  }

  /** Stores [text] (null: none, the default) for the open root [index]; a text too long for the fixed size is refused. */
  fun writeDock(index: Int, key: String, text: String?) {
    val bytes = text?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
    require(3 + bytes.size <= DOCK_PLAIN_BYTES)
    val plain = ByteArray(DOCK_PLAIN_BYTES)
    plain[0] = DOCK_VERSION
    plain[1] = (bytes.size shr 8).toByte()
    plain[2] = bytes.size.toByte()
    bytes.copyInto(plain, 3)
    val nonce = ByteArray(RootRecordCipher.NONCE_BYTES).also { random.nextBytes(it) }
    try {
      writeRawTo(dockFile(index), RootRecordCipher.seal(key, nonce, plain, DOCK_INFO))
    } finally {
      plain.fill(0)
    }
  }

  /** The open root [index] gets a Dock file of its own (the default) if it has none of the right size. */
  fun ensureDock(index: Int, key: String) {
    val f = dockFile(index)
    if (!f.isFile || f.length() != DOCK_BYTES.toLong() || RootRecordCipher.open(key, f.readBytes(), DOCK_INFO) == null) writeDock(index, key, null)
  }

  /**
   * The content of the favourites bar of the open root [index] (B35c, [FavouritesCode]), or null if [key] does
   * not open the file (none yet, or random bytes). The caller clears it.
   */
  fun readFavourites(index: Int, key: String): ByteArray? {
    val f = favouritesFile(index)
    if (!f.isFile || f.length() != FAVOURITES_BYTES.toLong()) return null
    return RootRecordCipher.open(key, f.readBytes(), FAVOURITES_INFO)
  }

  /** Stores [content] (null: none yet, zeros) for the open root [index]; it always has the full size. */
  fun writeFavourites(index: Int, key: String, content: ByteArray?) {
    val plain = content ?: ByteArray(FavouritesCode.BYTES)
    require(plain.size == FavouritesCode.BYTES)
    val nonce = ByteArray(RootRecordCipher.NONCE_BYTES).also { random.nextBytes(it) }
    writeRawTo(favouritesFile(index), RootRecordCipher.seal(key, nonce, plain, FAVOURITES_INFO))
  }

  /** The open root [index] gets a file of its own for the bar if it has none that its key opens. */
  fun ensureFavourites(index: Int, key: String) = synchronized(this) {
    val content = readFavourites(index, key)
    if (content == null) writeFavourites(index, key, null) else content.fill(0)
  }

  fun randomFavouritesIfMissing(index: Int) {
    val f = favouritesFile(index)
    if (!f.isFile || f.length() != FAVOURITES_BYTES.toLong()) writeRawTo(f, ByteArray(FAVOURITES_BYTES).also { random.nextBytes(it) })
  }

  private fun randomDockIfMissing(index: Int) {
    val f = dockFile(index)
    if (!f.isFile || f.length() != DOCK_BYTES.toLong()) writeRawTo(f, ByteArray(DOCK_BYTES).also { random.nextBytes(it) })
  }

  private fun randomTypingIfMissing(index: Int) {
    val f = typingFile(index)
    if (!f.isFile || f.length() != TYPING_BYTES.toLong()) writeRawTo(f, ByteArray(TYPING_BYTES).also { random.nextBytes(it) })
  }

  private fun writeRaw(index: Int, bytes: ByteArray) {
    require(bytes.size == RECORD_BYTES)
    writeRawTo(recordFile(index), bytes)
  }

  private fun writeRawTo(f: File, bytes: ByteArray) {
    val tmp = File(f.path + ".tmp")
    FileOutputStream(tmp).use { out ->
      out.write(bytes)
      out.fd.sync()
    }
    try {
      Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (e: Exception) {
      tmp.delete()
      throw IOException("cannot store a root record")
    }
  }

  companion object {
    /** Root 0 keeps upstream's names; root 1 has the same shape. */
    val NAMES = listOf("files", "store")
    val DB_SUFFIXES = listOf("_chat.db", "_agent.db")
    val SIDE_SUFFIXES = listOf("-wal", "-shm", "-journal", ".bak", ".exported")
    private val JOURNAL_SUFFIXES = listOf("-wal", "-shm", "-journal")
    const val RECORD_SUFFIX = "_settings.bin"
    val DIRS = listOf("app_files", "temp_files")
    const val ROOTS = 2

    private const val RECORD_VERSION: Byte = 1
    const val RECORD_PLAIN_BYTES = 32
    /** The order of the Apps in the record: one byte per App, zeros at the end. */
    private const val ORDER_AT = 16
    private const val ORDER_BYTES = 12
    private const val GROUPS_LEAVE_AT = 28
    private const val AUTO_LOCK_AT = 29
    const val RECORD_BYTES = RootRecordCipher.NONCE_BYTES + RECORD_PLAIN_BYTES + RootRecordCipher.TAG_BYTES

    const val TYPING_SUFFIX = "_typing.bin"
    private const val TYPING_VERSION: Byte = 1
    /** Room for 32 emojis of up to 47 bytes each. */
    const val TYPING_PLAIN_BYTES = 1536
    const val TYPING_BYTES = RootRecordCipher.NONCE_BYTES + TYPING_PLAIN_BYTES + RootRecordCipher.TAG_BYTES
    private val TYPING_INFO = "simplego-root-typing-v1".toByteArray(Charsets.US_ASCII)

    const val DOCK_SUFFIX = "_dock.bin"
    private const val DOCK_VERSION: Byte = 1
    /** Room for an assignment of nine ids of up to 48 characters each, with room to spare. */
    const val DOCK_PLAIN_BYTES = 1024
    const val DOCK_BYTES = RootRecordCipher.NONCE_BYTES + DOCK_PLAIN_BYTES + RootRecordCipher.TAG_BYTES
    private val DOCK_INFO = "simplego-root-dock-v1".toByteArray(Charsets.US_ASCII)

    const val FAVOURITES_SUFFIX = "_favourites.bin"
    const val FAVOURITES_BYTES = RootRecordCipher.NONCE_BYTES + FavouritesCode.BYTES + RootRecordCipher.TAG_BYTES
    private val FAVOURITES_INFO = "simplego-root-favourites-v1".toByteArray(Charsets.US_ASCII)
  }
}

/**
 * AES-256-GCM of a root's record under HKDF-SHA256(database key, info "simplego-root-record-v1"); the
 * Recent emojis (B33) the same way with the info "simplego-root-typing-v1", the Dock assignment (B34)
 * with "simplego-root-dock-v1" and the favourites bar (B35c) with "simplego-root-favourites-v1", so the keys differ.
 */
object RootRecordCipher {
  const val NONCE_BYTES = 12
  const val TAG_BYTES = 16
  private val INFO = "simplego-root-record-v1".toByteArray(Charsets.US_ASCII)

  private fun key(databaseKey: String, info: ByteArray): ByteArray {
    val ikm = databaseKey.toByteArray(Charsets.UTF_8)
    return Hkdf.sha256(ikm, ByteArray(0), info).also { ikm.fill(0) }
  }

  fun seal(databaseKey: String, nonce: ByteArray, plain: ByteArray, info: ByteArray = INFO): ByteArray {
    val k = key(databaseKey, info)
    try {
      val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(k, "AES"), javax.crypto.spec.GCMParameterSpec(128, nonce))
      cipher.updateAAD(info)
      return nonce + cipher.doFinal(plain)
    } finally {
      k.fill(0)
    }
  }

  fun open(databaseKey: String, sealed: ByteArray, info: ByteArray = INFO): ByteArray? {
    val k = key(databaseKey, info)
    return try {
      val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(k, "AES"), javax.crypto.spec.GCMParameterSpec(128, sealed.copyOfRange(0, NONCE_BYTES)))
      cipher.updateAAD(info)
      cipher.doFinal(sealed.copyOfRange(NONCE_BYTES, sealed.size))
    } catch (e: Exception) {
      null
    } finally {
      k.fill(0)
    }
  }
}

/**
 * Effect `erase` and the upkeep after a root opened, apart from Android so that the order can be tested.
 */
class RootMaintenance(private val layout: ProfileRoots, private val slots: KeySlots) {
  interface FirstStepEnv {
    /** Nothing may start the core from the Keystore copy any more (committed). */
    fun setCopyGoneFlag()

    /** The Keystore copy and its stored ciphertext go (committed). */
    fun removeKeystoreCopy()
  }

  enum class Outcome { OTHER_PRESENT, OTHER_ERASED }

  /**
   * Effect `erase`, step 1, before root [opened] opens: the other slot gets random bytes (written and
   * synced) and the Keystore copy goes; from here the other root is unreadable. Then the opened root
   * records that the other root is to be erased, so that an interruption is finished later.
   */
  fun eraseOtherFirst(opened: OpenedSlot, env: FirstStepEnv) {
    slots.randomize(1 - opened.index)
    env.setCopyGoneFlag()
    env.removeKeystoreCopy()
    val state = layout.readState(opened.index, opened.databaseKey) ?: RootState()
    layout.writeState(opened.index, opened.databaseKey, state.copy(eraseOther = true))
  }

  /**
   * After root [root] opened with [key] (the core does not use the other root): the root gets its
   * record if it has none; a pending erase of the other root is finished (its slot random again, its
   * files replaced by an unused root, the record cleared, then [resetFlag]); otherwise the other root
   * is made present.
   */
  fun afterOpen(root: Int, key: String, resetFlag: () -> Unit = {}): Outcome {
    val other = 1 - root
    val state = layout.stateOrDefault(root, key)
    layout.ensureTyping(root, key)
    layout.ensureDock(root, key)
    layout.ensureFavourites(root, key)
    if (!state.eraseOther) {
      layout.ensurePresent(other)
      return Outcome.OTHER_PRESENT
    }
    if (slots.isWellFormed()) slots.randomize(other)
    layout.createUnused(other)
    layout.writeState(root, key, state.copy(eraseOther = false))
    resetFlag()
    return Outcome.OTHER_ERASED
  }
}

/** What the unlock does with the slot that opened, in order; decided apart from Android so that it can be tested. */
object UnlockPlan {
  enum class Step {
    /** Effect `erase`, step 1 ([RootMaintenance.eraseOtherFirst]). */
    ERASE_OTHER_FIRST,
    /** The Keystore copy of the other key goes, the core stops and starts on the slot's root ([Roots.open]). */
    OPEN_ROOT,
    /** The core runs on the slot's root already: the key in use was compared with the slot's. */
    KEEP_RUNNING,
  }

  fun steps(openedRoot: Int, flag: Int, currentRoot: Int, needsKey: Boolean): List<Step> {
    val erase = flag == KeySlots.FLAG_ERASE
    val steps = mutableListOf<Step>()
    if (erase) steps += Step.ERASE_OTHER_FIRST
    steps += if (!needsKey && !erase && openedRoot == currentRoot) Step.KEEP_RUNNING else Step.OPEN_ROOT
    return steps
  }
}
