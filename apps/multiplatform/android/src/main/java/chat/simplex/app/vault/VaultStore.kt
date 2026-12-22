package chat.simplex.app.vault

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom

/** A listing of a section or a folder. */
data class VaultListing(val folders: List<VaultFolder>, val items: List<VaultItem>)

/** Counts and sizes for the test entry and the screens; never names or content. */
data class VaultStats(
  val folders: Map<VaultSection, Int>,
  val items: Map<VaultSection, Int>,
  val contentBytes: Long,
  val blobBytes: Long,
  val indexBytes: Long,
  val disappearing: Int,
)

/**
 * The Vault of one profile root on disk, in the root's folder `vault`:
 *
 * - `index.bin`: the sealed index ([VaultCrypto.sealIndex]); `index.bak`: the generation before it;
 * - `blobs/`: one file per item with a random name ([VaultCrypto.writeBlob]).
 *
 * Every change writes the blob first and the index after it, so a failure (a full disk) never leaves an
 * item in the index without its blob; a blob that no index names (an interrupted write, a delete whose
 * index was written) is removed at the next open. A deleted item's blob goes after the index no longer
 * names it. Opened with the vault key of its root, which it wipes on [close]. Thread-safe.
 */
class VaultStore private constructor(
  private val dir: File,
  private val key: ByteArray,
  private val index: VaultIndex,
  private val random: SecureRandom,
  private val core: CoreFileCrypto?,
) {
  private val blobs = File(dir, BLOBS)
  private var closed = false

  // Set by [close] before it takes the lock, so that a long blob write stops at its next chunk
  @Volatile
  private var closing = false

  /** The section and folder of an item; ids are shared by folders and items. */
  fun item(id: Long): VaultItem? = synchronized(this) { check(); index.item(id) }

  fun folder(id: Long): VaultFolder? = synchronized(this) { check(); index.folder(id) }

  /** What lies in [folder] (null: the top of [section]). */
  fun list(section: VaultSection, folder: Long?): VaultListing = synchronized(this) {
    check()
    VaultListing(
      index.folders.filter { it.section == section && it.parent == folder }.sortedBy { it.name.lowercase() },
      index.items.filter { it.section == section && it.folder == folder }.sortedByDescending { it.receivedAt },
    )
  }

  /** Every folder of [section] that a contact's attachments are filed in. */
  fun contactFolders(section: VaultSection): List<VaultFolder> = synchronized(this) {
    check()
    index.folders.filter { it.section == section && it.kind == VaultFolderKind.CONTACT }
  }

  fun isAutoFiled(chatItemId: Long): Boolean = synchronized(this) { check(); chatItemId in index.autoFiled }

  /** Every item (B30: the counts, the location card and "Recently added" of the Vault home). */
  fun items(): List<VaultItem> = synchronized(this) { check(); index.items.toList() }

  /** Every folder of [section] (B30: the folder picker). */
  fun folders(section: VaultSection): List<VaultFolder> = synchronized(this) { check(); index.folders.filter { it.section == section } }

  /** The items that are copies of chat item [chatItemId] (filed automatically or saved by hand), newest first. */
  fun byChatItem(chatItemId: Long): List<VaultItem> = synchronized(this) {
    check()
    index.items.filter { it.chatItemId == chatItemId }.sortedByDescending { it.id }
  }

  /** The items in [folder] and every folder below it. */
  fun countInside(folder: Long): Int = synchronized(this) {
    check()
    val ids = HashSet<Long>()
    fun collectIds(id: Long) {
      ids += id
      index.folders.filter { it.parent == id }.forEach { collectIds(it.id) }
    }
    collectIds(folder)
    index.items.count { it.folder in ids }
  }

  /** The view chosen for [section] ([VaultIndex.VIEW_GRID], [VaultIndex.VIEW_LIST]), or null for the section's default. */
  fun view(section: VaultSection): Int? = synchronized(this) { check(); index.views[section] }

  fun setView(section: VaultSection, view: Int) = synchronized(this) {
    check()
    val before = index.views[section]
    if (before == view) return@synchronized
    index.views[section] = view
    commit { if (before == null) index.views.remove(section) else index.views[section] = before }
  }

  fun hasFlag(flag: Int): Boolean = synchronized(this) { check(); index.flags and flag != 0 }

  fun setFlag(flag: Int) = synchronized(this) {
    check()
    val before = index.flags
    if (before and flag != 0) return@synchronized
    index.flags = before or flag
    commit { index.flags = before }
  }

  /** Stores the metadata mark and the kinds found for item [id] (never the values). */
  fun setMeta(id: Long, mark: Int, kinds: Int) = synchronized(this) {
    check()
    val i = index.item(id) ?: throw VaultException("no such item")
    if (i.metaMark == mark && i.metaKinds == kinds) return@synchronized
    val at = index.items.indexOf(i)
    index.items[at] = i.copy(metaMark = mark, metaKinds = kinds)
    commit { index.items[at] = i }
  }

  /**
   * Moves item [id] into another section (the one-time move of documents, B30): into [folder] of
   * [section] (null: its top), with [type]. Only for that step; the screens move within a section.
   */
  fun reassign(id: Long, section: VaultSection, folder: Long?, type: VaultItemType) = synchronized(this) {
    check()
    val i = index.item(id) ?: throw VaultException("no such item")
    if (folder != null && index.folder(folder)?.section != section) throw VaultException("the folder is in another section")
    val at = index.items.indexOf(i)
    index.items[at] = VaultItem(
      i.id, section, folder, i.name, type, i.size, i.receivedAt, i.contactId, i.chatItemId, i.disappearing, i.auto, i.blob,
      i.fileKey, i.noncePrefix, i.format, i.dataLength, i.coreKey, i.coreNonce, i.metaMark, i.metaKinds,
    )
    commit { index.items[at] = i }
  }

  /**
   * Replaces the content of item [id] with [content] (B30: a cleaned file): a new blob of the Vault's own
   * format is written and synced, read back and compared, then the index takes it with [mark] and [kinds];
   * the old blob is deleted afterwards. On any failure the item stays as it was.
   */
  fun replaceContent(id: Long, content: ByteArray, mark: Int, kinds: Int) = synchronized(this) {
    check()
    val old = index.item(id) ?: throw VaultException("no such item")
    val (blob, key, prefix) = writeBlob(content.size.toLong(), ByteArrayInputStream(content))
    val fresh = old.copy(size = content.size.toLong(), blob = blob, fileKey = key, noncePrefix = prefix, format = VaultBlobFormat.SEALED, metaMark = mark, metaKinds = kinds)
    // Read back before the old one goes
    val same = try {
      openItemLocked(fresh).use { s ->
        val buf = ByteArray(64 * 1024)
        var pos = 0
        var ok = true
        while (ok) {
          val n = s.read(buf)
          if (n < 0) break
          if (pos + n > content.size) ok = false
          else for (k in 0 until n) if (buf[k] != content[pos + k]) { ok = false; break }
          pos += n
        }
        buf.fill(0)
        ok && pos == content.size
      }
    } catch (e: Exception) {
      false
    }
    if (!same) {
      File(blobs, blob).delete()
      fresh.wipe()
      throw VaultException("the new content could not be read back")
    }
    val at = index.items.indexOf(old)
    index.items[at] = fresh
    commit {
      index.items[at] = old
      File(blobs, blob).delete()
    }
    File(blobs, old.blob).delete()
    old.wipe()
  }

  /**
   * A seekable reader of a core-encrypted item (B30: a player reads a received video over the read limit
   * by ranges): the core's file at the start of the blob, its tag checked in one pass before the reader is
   * returned; null for an item in the Vault's own format. Throws if the tag does not match.
   */
  fun coreReader(id: Long): chat.simplex.common.simplego.SimpleGoCryptoFileReader? = synchronized(this) {
    check()
    val i = index.item(id) ?: throw VaultException("no such item")
    if (i.format != VaultBlobFormat.CORE) return@synchronized null
    val f = File(blobs, i.blob)
    if (!f.isFile || f.length() != i.blobLength) throw VaultException("the blob is missing")
    val key = chat.simplex.common.simplego.SimpleGoCryptoFileReader.decodeArg(String(i.coreKey, Charsets.UTF_8))
    val nonce = chat.simplex.common.simplego.SimpleGoCryptoFileReader.decodeArg(String(i.coreNonce, Charsets.UTF_8))
    val r = try {
      chat.simplex.common.simplego.SimpleGoCryptoFileReader(f, key, nonce, i.dataLength)
    } finally {
      key.fill(0)
      nonce.fill(0)
    }
    r
  }.also { r ->
    if (r != null && !r.verify()) {
      r.close()
      throw IOException("the blob does not open")
    }
  }

  /** A seekable reader of an item in the Vault's own format (B30: a player reads it chunk by chunk); null for a core-encrypted item. */
  fun sealedReader(id: Long): VaultCrypto.BlobReader? = synchronized(this) {
    check()
    val i = index.item(id) ?: throw VaultException("no such item")
    if (i.format != VaultBlobFormat.SEALED) return@synchronized null
    val f = File(blobs, i.blob)
    if (!f.isFile) throw VaultException("the blob is missing")
    VaultCrypto.BlobReader(f, i.fileKey, i.noncePrefix, i.size)
  }

  fun stats(): VaultStats = synchronized(this) {
    check()
    VaultStats(
      VaultSection.values().associateWith { s -> index.folders.count { it.section == s } },
      VaultSection.values().associateWith { s -> index.items.count { it.section == s } },
      index.items.sumOf { it.size },
      index.items.sumOf { it.blobLength },
      File(dir, INDEX).length(),
      index.items.count { it.disappearing },
    )
  }

  /** A new folder in [parent] (null: the top of [section]). */
  fun mkdir(section: VaultSection, parent: Long?, name: String, kind: VaultFolderKind = VaultFolderKind.OWN, contactId: Long? = null): VaultFolder =
    synchronized(this) {
      check()
      val n = cleanName(name)
      if (parent != null) {
        val p = index.folder(parent) ?: throw VaultException("no such folder")
        if (p.section != section) throw VaultException("the folder is in another section")
      }
      val f = VaultFolder(index.newId(), section, parent, n, kind, contactId)
      index.folders += f
      commit { index.folders.remove(f) }
      f
    }

  /**
   * The folder of [contactId] in [section], made with [name] if there is none. It keeps its name when
   * the contact is renamed or deleted; the user can rename it.
   */
  fun contactFolder(section: VaultSection, contactId: Long, name: String): VaultFolder = synchronized(this) {
    check()
    index.folders.firstOrNull { it.section == section && it.kind == VaultFolderKind.CONTACT && it.contactId == contactId }
      ?: mkdir(section, null, name.ifBlank { "?" }, VaultFolderKind.CONTACT, contactId)
  }

  /** Renames the folder or item [id]. */
  fun rename(id: Long, name: String) = synchronized(this) {
    check()
    val n = cleanName(name)
    val f = index.folder(id)
    if (f != null) {
      val at = index.folders.indexOf(f)
      index.folders[at] = f.copy(name = n)
      commit { index.folders[at] = f }
      return@synchronized
    }
    val i = index.item(id) ?: throw VaultException("no such folder or item")
    val at = index.items.indexOf(i)
    index.items[at] = i.copy(name = n)
    commit { index.items[at] = i }
  }

  /**
   * Moves the folder or item [id] into [target] (null: the top of its section), in the same section. With
   * [targetSection] the target is the top or a folder of that section, which must be the node's own.
   */
  fun move(id: Long, target: Long?, targetSection: VaultSection? = null) = synchronized(this) {
    check()
    val section = sectionOf(id)
    if (targetSection != null && targetSection != section) throw VaultException("the target is in another section")
    if (target != null) {
      val t = index.folder(target) ?: throw VaultException("no such folder")
      if (t.section != section) throw VaultException("the folder is in another section")
      if (target == id || isInside(target, id)) throw VaultException("a folder cannot move into itself")
    }
    val f = index.folder(id)
    if (f != null) {
      val at = index.folders.indexOf(f)
      index.folders[at] = f.copy(parent = target)
      commit { index.folders[at] = f }
      return@synchronized
    }
    val i = index.item(id)!!
    val at = index.items.indexOf(i)
    index.items[at] = i.copy(folder = target)
    commit { index.items[at] = i }
  }

  /**
   * Copies the folder (with everything in it) or item [id] into [target] (null: the top of its section).
   * Each copied item gets a blob of its own, so deleting one copy never touches the other. Returns the
   * new id. A copied contact folder is an own folder. [targetSection] as for [move].
   */
  fun copy(id: Long, target: Long?, targetSection: VaultSection? = null): Long = synchronized(this) {
    check()
    val section = sectionOf(id)
    if (targetSection != null && targetSection != section) throw VaultException("the target is in another section")
    if (target != null) {
      val t = index.folder(target) ?: throw VaultException("no such folder")
      if (t.section != section) throw VaultException("the folder is in another section")
      if (target == id || isInside(target, id)) throw VaultException("a folder cannot be copied into itself")
    }
    val newFolders = mutableListOf<VaultFolder>()
    val newItems = mutableListOf<VaultItem>()
    try {
      val newId = copyInto(id, target, newFolders, newItems)
      index.folders += newFolders
      index.items += newItems
      commit {
        index.folders.removeAll(newFolders)
        index.items.removeAll(newItems)
        newItems.forEach { File(blobs, it.blob).delete() }
      }
      newId
    } catch (e: Exception) {
      newItems.forEach { File(blobs, it.blob).delete() }
      throw e
    }
  }

  private fun copyInto(id: Long, target: Long?, folders: MutableList<VaultFolder>, items: MutableList<VaultItem>): Long {
    val f = index.folder(id)
    if (f != null) {
      val nf = VaultFolder(index.newId(), f.section, target, f.name, VaultFolderKind.OWN, null)
      folders += nf
      index.folders.filter { it.parent == id }.forEach { copyInto(it.id, nf.id, folders, items) }
      index.items.filter { it.folder == id }.forEach { copyInto(it.id, nf.id, folders, items) }
      return nf.id
    }
    val i = index.item(id) ?: throw VaultException("no such folder or item")
    // The blob's bytes are copied as they are (still encrypted), into a blob of its own
    val blob = copyBlob(i)
    val ni = i.copy(id = index.newId(), folder = target, blob = blob, fileKey = i.fileKey.copyOf(), noncePrefix = i.noncePrefix.copyOf())
    items += ni
    return ni.id
  }

  private fun copyBlob(i: VaultItem): String {
    val from = File(blobs, i.blob)
    if (!from.isFile || from.length() != i.blobLength) throw VaultException("the blob is missing")
    val name = randomName()
    val part = File(blobs, "$name$PART")
    try {
      FileInputStream(from).use { input ->
        FileOutputStream(part).use { out ->
          val buf = ByteArray(256 * 1024)
          while (true) {
            if (closing) throw IOException("the vault closed")
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
          }
          out.fd.sync()
        }
      }
      Files.move(part.toPath(), File(blobs, name).toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (e: Exception) {
      part.delete()
      throw e
    }
    return name
  }

  /** Deletes the folder (with everything in it) or item [id]. */
  fun delete(id: Long) = synchronized(this) {
    check()
    val f = index.folder(id)
    val goneFolders = mutableListOf<VaultFolder>()
    val goneItems = mutableListOf<VaultItem>()
    if (f != null) {
      collect(f, goneFolders, goneItems)
    } else {
      goneItems += index.item(id) ?: throw VaultException("no such folder or item")
    }
    index.folders.removeAll(goneFolders)
    index.items.removeAll(goneItems)
    commit {
      index.folders += goneFolders
      index.items += goneItems
    }
    goneItems.forEach {
      File(blobs, it.blob).delete()
      it.wipe()
    }
  }

  private fun collect(f: VaultFolder, folders: MutableList<VaultFolder>, items: MutableList<VaultItem>) {
    folders += f
    items += index.items.filter { it.folder == f.id }
    index.folders.filter { it.parent == f.id }.forEach { collect(it, folders, items) }
  }

  /**
   * A new item from [size] bytes of [source]: the blob is written and synced first, then the index. With
   * [autoChatItemId] the item is the automatic copy of that chat item, which is recorded as filed; if it
   * is already, nothing is filed and null is returned.
   */
  fun add(
    section: VaultSection,
    folder: Long?,
    name: String,
    type: VaultItemType,
    size: Long,
    receivedAt: Long,
    contactId: Long?,
    chatItemId: Long?,
    disappearing: Boolean,
    source: InputStream,
    autoChatItemId: Long? = null,
    metaMark: Int = VaultMark.UNKNOWN,
    metaKinds: Int = 0,
  ): VaultItem? = synchronized(this) {
    check()
    if (autoChatItemId != null && autoChatItemId in index.autoFiled) return@synchronized null
    if (folder != null) {
      val f = index.folder(folder) ?: throw VaultException("no such folder")
      if (f.section != section) throw VaultException("the folder is in another section")
    }
    val (blob, key, prefix) = writeBlob(size, source)
    val item = VaultItem(index.newId(), section, folder, cleanName(name), type, size, receivedAt, contactId, chatItemId, disappearing, autoChatItemId != null, blob, key, prefix, metaMark = metaMark, metaKinds = metaKinds)
    index.items += item
    if (autoChatItemId != null) index.autoFiled += autoChatItemId
    commit {
      index.items.remove(item)
      if (autoChatItemId != null) index.autoFiled.remove(autoChatItemId)
      File(blobs, blob).delete()
    }
    item
  }

  /**
   * A new item from a received file as the core stores it: [dataLength] bytes of [encrypted] (the core's
   * local encryption, never decrypted here) are copied as they are into a new blob, zero padding is
   * appended to [VaultCrypto.paddedLength], the blob is synced, then the index takes the item with the
   * file's own [coreKey] and [coreNonce]. [size] is the content's length. With [autoChatItemId] as in [add].
   */
  fun addCoreFile(
    section: VaultSection,
    folder: Long?,
    name: String,
    type: VaultItemType,
    size: Long,
    dataLength: Long,
    receivedAt: Long,
    contactId: Long?,
    chatItemId: Long?,
    disappearing: Boolean,
    encrypted: InputStream,
    coreKey: ByteArray,
    coreNonce: ByteArray,
    autoChatItemId: Long? = null,
    metaMark: Int = VaultMark.UNKNOWN,
    metaKinds: Int = 0,
  ): VaultItem? = synchronized(this) {
    check()
    if (autoChatItemId != null && autoChatItemId in index.autoFiled) return@synchronized null
    if (folder != null) {
      val f = index.folder(folder) ?: throw VaultException("no such folder")
      if (f.section != section) throw VaultException("the folder is in another section")
    }
    blobs.mkdirs()
    val blob = randomName()
    val part = File(blobs, "$blob$PART")
    try {
      FileOutputStream(part).use { out ->
        val buf = ByteArray(256 * 1024)
        var left = dataLength
        while (left > 0) {
          if (closing) throw IOException("the vault closed")
          val n = encrypted.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
          if (n < 0) throw IOException("the received file ended early")
          out.write(buf, 0, n)
          left -= n
        }
        if (encrypted.read() != -1) throw IOException("the received file is longer than its length")
        var pad = VaultCrypto.paddedLength(dataLength) - dataLength
        buf.fill(0)
        while (pad > 0) {
          val n = minOf(buf.size.toLong(), pad).toInt()
          out.write(buf, 0, n)
          pad -= n
        }
        out.fd.sync()
      }
      Files.move(part.toPath(), File(blobs, blob).toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (e: Exception) {
      part.delete()
      throw e
    }
    val item = VaultItem(
      index.newId(), section, folder, cleanName(name), type, size, receivedAt, contactId, chatItemId, disappearing,
      autoChatItemId != null, blob, ByteArray(VaultCrypto.KEY_BYTES), ByteArray(VaultCrypto.PREFIX_BYTES),
      VaultBlobFormat.CORE, dataLength, coreKey.copyOf(), coreNonce.copyOf(), metaMark, metaKinds,
    )
    index.items += item
    if (autoChatItemId != null) index.autoFiled += autoChatItemId
    commit {
      index.items.remove(item)
      if (autoChatItemId != null) index.autoFiled.remove(autoChatItemId)
      File(blobs, blob).delete()
    }
    item
  }

  /** A text note in Notes. */
  fun createNote(folder: Long?, name: String, text: String, now: Long): VaultItem {
    val bytes = text.toByteArray(Charsets.UTF_8)
    try {
      return add(VaultSection.NOTES, folder, name, VaultItemType.NOTE, bytes.size.toLong(), now, null, null, false, ByteArrayInputStream(bytes))!!
    } finally {
      bytes.fill(0)
    }
  }

  /** Replaces the text of note [id]: a new blob, then the index, then the old blob goes. */
  fun editNote(id: Long, text: String, now: Long) = synchronized(this) {
    check()
    val old = index.item(id)?.takeIf { it.type == VaultItemType.NOTE } ?: throw VaultException("no such note")
    val bytes = text.toByteArray(Charsets.UTF_8)
    val (blob, key, prefix) = try {
      writeBlob(bytes.size.toLong(), ByteArrayInputStream(bytes))
    } finally {
      bytes.fill(0)
    }
    val at = index.items.indexOf(old)
    index.items[at] = old.copy(size = bytes.size.toLong(), blob = blob, fileKey = key, noncePrefix = prefix, receivedAt = now)
    commit {
      index.items[at] = old
      File(blobs, blob).delete()
    }
    File(blobs, old.blob).delete()
    old.wipe()
  }

  /** The content of item [id] as a stream, for a viewer; it keeps a copy of the item's key until it is closed. */
  fun open(id: Long): InputStream = synchronized(this) {
    check()
    openItemLocked(index.item(id) ?: throw VaultException("no such item"))
  }

  private fun openItemLocked(i: VaultItem): InputStream {
    val f = File(blobs, i.blob)
    if (!f.isFile) throw VaultException("the blob is missing")
    if (i.format == VaultBlobFormat.CORE) return openCoreItem(i, f)
    return VaultCrypto.BlobInputStream(FileInputStream(f).buffered(256 * 1024), i.fileKey, i.noncePrefix, i.size, f.length())
  }

  /**
   * A core-encrypted item, decrypted in memory by the core's own local decryption (as the chat reads a
   * file), never into a file. The core reads a file of exactly its length, so the encrypted bytes without
   * the padding are written to a temporary file next to the blobs (still encrypted) and deleted at once.
   * The padding must be zero; the core checks the rest (its authentication tag). Items larger than
   * [CORE_READ_LIMIT] are refused rather than decrypted into a file.
   */
  private fun openCoreItem(i: VaultItem, f: File): InputStream {
    val c = core ?: throw VaultException("no local decryption")
    if (f.length() != i.blobLength) throw IOException("the blob has the wrong length")
    if (i.dataLength > CORE_READ_LIMIT) throw VaultException("too large to open in memory")
    val tmp = File(blobs, randomName() + READ)
    try {
      FileInputStream(f).use { input ->
        FileOutputStream(tmp).use { out ->
          val buf = ByteArray(256 * 1024)
          var left = i.dataLength
          while (left > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw IOException("the blob ended early")
            out.write(buf, 0, n)
            left -= n
          }
        }
        // The padding is zero bytes only
        val buf = ByteArray(64 * 1024)
        while (true) {
          val n = input.read(buf)
          if (n < 0) break
          for (k in 0 until n) if (buf[k].toInt() != 0) throw IOException("the padding of the blob was changed")
        }
      }
      val plain = try {
        c.read(tmp.path, String(i.coreKey, Charsets.UTF_8), String(i.coreNonce, Charsets.UTF_8))
      } catch (e: Exception) {
        throw IOException("the blob does not open")
      }
      return WipingInputStream(plain)
    } finally {
      tmp.delete()
    }
  }

  /** Seals the index again under a new vault key (the root's database key changed). */
  fun rekey(newKey: ByteArray) = synchronized(this) {
    check()
    val old = key.copyOf()
    System.arraycopy(newKey, 0, key, 0, key.size)
    try {
      writeIndex(rotate = true)
      // The generation before it is under the old key: sealed again so both open with the new one
      writeIndex(rotate = true)
    } catch (e: Exception) {
      System.arraycopy(old, 0, key, 0, key.size)
      throw e
    } finally {
      old.fill(0)
    }
  }

  /** Wipes the vault key and every item key from memory; the store cannot be used afterwards. */
  fun close() {
    closing = true
    closeLocked()
  }

  private fun closeLocked() = synchronized(this) {
    if (closed) return@synchronized
    closed = true
    key.fill(0)
    index.wipe()
  }

  val isClosed: Boolean get() = synchronized(this) { closed }

  private fun check() {
    if (closed) throw VaultException("the vault is closed")
  }

  private fun sectionOf(id: Long): VaultSection =
    index.folder(id)?.section ?: index.item(id)?.section ?: throw VaultException("no such folder or item")

  /** True if folder [candidate] lies somewhere below folder [ancestor]. */
  private fun isInside(candidate: Long, ancestor: Long): Boolean {
    var p = index.folder(candidate)?.parent
    while (p != null) {
      if (p == ancestor) return true
      p = index.folder(p)?.parent
    }
    return false
  }

  private fun cleanName(name: String): String {
    val n = name.trim().filter { it >= ' ' }
    if (n.isEmpty()) throw VaultException("the name is empty")
    return n.take(MAX_NAME)
  }

  /** Writes [size] bytes of [source] as a new blob (`.part`, synced, renamed); returns its name and keys. */
  private fun writeBlob(size: Long, source: InputStream): Triple<String, ByteArray, ByteArray> {
    blobs.mkdirs()
    val name = randomName()
    val key = ByteArray(VaultCrypto.KEY_BYTES).also { random.nextBytes(it) }
    val prefix = ByteArray(VaultCrypto.PREFIX_BYTES).also { random.nextBytes(it) }
    val part = File(blobs, "$name$PART")
    try {
      FileOutputStream(part).use { out ->
        val buffered = out.buffered(256 * 1024)
        VaultCrypto.writeBlob(key, prefix, size, source, buffered) { closing }
        buffered.flush()
        out.fd.sync()
      }
      Files.move(part.toPath(), File(blobs, name).toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (e: Exception) {
      part.delete()
      key.fill(0)
      prefix.fill(0)
      throw e
    }
    return Triple(name, key, prefix)
  }

  private fun randomName(): String {
    val b = ByteArray(16).also { random.nextBytes(it) }
    return b.joinToString("") { "%02x".format(it) }
  }

  /** Writes the index; on failure [undo] restores the index in memory and the failure is thrown. */
  private fun commit(undo: () -> Unit) {
    try {
      writeIndex(rotate = true)
    } catch (e: Exception) {
      undo()
      throw e
    }
  }

  private var currentIsGood = true

  /**
   * The sealed index goes to `index.tmp`, is synced and renamed to `index.bin`; the one before becomes
   * `index.bak`. When the store was opened from the backup (the current file did not open), the damaged
   * file is replaced without becoming the backup.
   */
  private fun writeIndex(rotate: Boolean) {
    val content = index.encode()
    val sealed = try {
      VaultCrypto.sealIndex(key, content, random)
    } finally {
      content.fill(0)
    }
    val tmp = File(dir, TMP)
    val cur = File(dir, INDEX)
    try {
      FileOutputStream(tmp).use {
        it.write(sealed)
        it.fd.sync()
      }
      if (rotate && currentIsGood && cur.isFile) Files.move(cur.toPath(), File(dir, BACKUP).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      Files.move(tmp.toPath(), cur.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      currentIsGood = true
    } catch (e: Exception) {
      tmp.delete()
      throw IOException("the vault index could not be written")
    }
  }

  companion object {
    const val DIR = "vault"
    const val INDEX = "index.bin"
    const val BACKUP = "index.bak"
    const val TMP = "index.tmp"
    const val BLOBS = "blobs"
    const val PART = ".part"
    const val READ = ".read"
    const val MAX_NAME = 200

    /** The largest core-encrypted item that is opened (in memory). */
    const val CORE_READ_LIMIT = 128L * 1024 * 1024

    /**
     * The shape of a Vault without its content, the same for every root, used or unused: the folder,
     * `blobs/`, and an index and its backup of one padding step. Missing parts are made; an index
     * that is there is never touched. A made index is random bytes until its root opens the Vault.
     */
    fun ensureShape(dir: File, random: SecureRandom = SecureRandom()) {
      File(dir, BLOBS).mkdirs()
      listOf(INDEX, BACKUP).map { File(dir, it) }.filter { !it.isFile }.forEach { f ->
        val bytes = ByteArray(VaultCrypto.INDEX_STEP).also { random.nextBytes(it) }
        FileOutputStream(f).use {
          it.write(bytes)
          it.fd.sync()
        }
      }
    }

    /**
     * Deletes everything in the Vault folder [dir] and leaves the shape of a Vault that was never used (B35b).
     * The index goes first: it holds the key of every item, so no blob can be read without it. The files are
     * deleted, not overwritten: storage that works with flash memory gives no way to overwrite a place. Throws
     * if something is left; can run again after an interruption.
     */
    fun wipe(dir: File, random: SecureRandom = SecureRandom()) {
      listOf(INDEX, BACKUP, TMP).forEach { File(dir, it).delete() }
      File(dir, BLOBS).listFiles()?.forEach { it.deleteRecursively() }
      if (listOf(INDEX, BACKUP, TMP).any { File(dir, it).exists() } || !File(dir, BLOBS).list().isNullOrEmpty()) throw IOException("the vault could not be emptied")
      ensureShape(dir, random)
    }

    /**
     * Opens the Vault in [dir] with [vaultKey] (kept by the store, wiped on [close]). The current index,
     * else its backup; if neither opens (a root whose Vault was never opened: random bytes), a new, empty
     * Vault, whose blobs could not be read without an index anyway. A read error throws and changes
     * nothing. Blobs that the index does not name are removed.
     */
    fun open(dir: File, vaultKey: ByteArray, random: SecureRandom = SecureRandom(), core: CoreFileCrypto? = null): VaultStore {
      ensureShape(dir, random)
      File(dir, TMP).delete()
      val cur = File(dir, INDEX).readBytes()
      val bak = File(dir, BACKUP).readBytes()
      val fromCur = VaultCrypto.openIndex(vaultKey, cur)?.let { decodeOrNull(it) }
      val fromBak = if (fromCur == null) VaultCrypto.openIndex(vaultKey, bak)?.let { decodeOrNull(it) } else null
      val store = VaultStore(dir, vaultKey.copyOf(), fromCur ?: fromBak ?: VaultIndex(), random, core)
      when {
        fromCur != null -> {}
        fromBak != null -> {
          store.currentIsGood = false
          store.writeIndex(rotate = false)
        }
        else -> {
          store.currentIsGood = false
          store.writeIndex(rotate = false)
          store.writeIndex(rotate = true)
        }
      }
      store.removeUnnamedBlobs()
      return store
    }

    private fun decodeOrNull(bytes: ByteArray): VaultIndex? = try {
      VaultIndex.decode(bytes)
    } catch (e: Exception) {
      null
    } finally {
      bytes.fill(0)
    }
  }

  private fun removeUnnamedBlobs() = synchronized(this) {
    val named = index.items.map { it.blob }.toSet()
    blobs.listFiles()?.filter { it.name !in named }?.forEach { it.deleteRecursively() }
  }
}

class VaultException(message: String) : Exception(message)

/** The core's local file decryption: the whole file at [path] in memory, its tag checked. */
fun interface CoreFileCrypto {
  fun read(path: String, key: String, nonce: String): ByteArray
}

/** Content in memory, wiped when the stream is closed. */
class WipingInputStream(private val bytes: ByteArray) : ByteArrayInputStream(bytes) {
  override fun close() {
    bytes.fill(0)
    super.close()
  }
}
