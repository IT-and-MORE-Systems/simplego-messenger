package chat.simplex.app.vault

import chat.simplex.app.unlock.LockLog
import chat.simplex.app.unlock.OpenRoot
import chat.simplex.app.unlock.ProfileRoots
import chat.simplex.app.unlock.RootState
import chat.simplex.common.model.AChatItem
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.model.CIDirection
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatItem
import chat.simplex.common.model.CryptoFileArgs
import chat.simplex.common.model.MsgContent
import chat.simplex.common.model.readCryptoFile
import chat.simplex.common.platform.getAppFilePath
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Where the content of an attachment is on this device: the core's file in the files folder of the open
 * root, with its local encryption arguments (null when the file is stored plain).
 */
class AttachmentFile(val path: String, val cryptoArgs: CryptoFileArgs?)

/**
 * The Vault of the open profile root on the phone (B29): the one object for the screens and the test
 * entry. It opens with the root ([open], after the core opened the root with its database key) and
 * closes with it ([close]: hard lock, erase, a change of root); in Standby it stays open and the
 * automatic filing goes on. The vault key exists only in memory while it is open.
 *
 * Every call that touches the store reads or writes files: never call it on the main thread. The
 * automatic filing runs on a thread of its own, one attachment after the other.
 */
object Vault {
  private val lock = Object()
  private var store: VaultStore? = null
  private var openRoot: Int? = null
  private var layout: ProfileRoots? = null

  /** "Copy attachments to the vault" of the open root, read from its record when the Vault opened. */
  @Volatile
  var autoFileOn: Boolean = true
    private set

  /** "Remove metadata from received files" of the open root (B30, off by default), read when the Vault opened. */
  @Volatile
  var metaCleanOn: Boolean = false
    private set

  /** The result of the one-time move of documents from Files to Documents, once it ran for the open root. */
  @Volatile
  var lastDocumentsMove: DocumentsMove? = null
    private set

  /** Called when the content of the open Vault changed (filed, cleaned, moved), for the screens. */
  @Volatile
  var onChanged: (() -> Unit)? = null

  /** Called when the Vault closed (hard lock, erase, a change of root): the screens forget where they were. */
  @Volatile
  var onClosed: (() -> Unit)? = null

  /** The App was removed in the open root (B35b): nothing is filed, and the store stays closed. */
  @Volatile
  private var removed = false

  /** Held while the Vault opens, is removed or comes back, so that none of them meets another half done. */
  private val switching = Object()

  /** Deletes the private notes of a root in the core ([PrivateNotes]). */
  @Volatile
  var clearPrivateNotes: (Int) -> Boolean = { false }

  private fun removal(roots: ProfileRoots) = VaultRemoval(roots, clearPrivateNotes, { LockLog.i(it) })

  private val filing = Executors.newSingleThreadExecutor { r -> Thread(r, "vault").apply { isDaemon = true } }
  private val random = SecureRandom()

  /** Received files up to this size are decrypted in memory for the section test (first bytes only kept). */
  const val SNIFF_LIMIT = 32L * 1024 * 1024

  /** The length of the core's authentication tag at the end of a locally encrypted file. */
  const val CORE_TAG_BYTES = 16L

  /** How long a received attachment waits for the Vault of a root that is opening. */
  private const val OPEN_WAIT_MS = 30_000L

  fun install(roots: ProfileRoots) {
    layout = roots
  }

  /**
   * Opens the Vault of [root] with that root's database key; called once the core runs on [root] with
   * [databaseKey]. A removal that was cut short is finished first; the Vault of a root that removed the App
   * does not open.
   */
  fun open(root: Int, databaseKey: String) {
    val roots = layout ?: return
    synchronized(switching) {
      val removal = removal(roots)
      if (!removal.finish(root, databaseKey) || removal.isRemoved(root, databaseKey)) closeRemoved()
      else openStore(roots, root, databaseKey)
    }
  }

  /**
   * The Vault App of the open root [s] goes to [state]; [store] writes that into its record. Removed, the Vault
   * closes and everything in it is deleted, the private notes of its Notes included; what cannot be deleted now
   * is deleted at the next opening of the root. On again, it starts empty, and not before the removal is
   * finished. Switched off it stays open: received files are still filed. True if the state was stored.
   */
  fun switchTo(s: OpenRoot, state: SgAppState, store: () -> Boolean): Boolean {
    val roots = layout ?: return false
    synchronized(switching) {
      if (state == SgAppState.ABSENT) {
        if (!store()) return false
        closeRemoved()
        removal(roots).finish(s.index, s.databaseKey)
        return true
      }
      if (!removal(roots).finish(s.index, s.databaseKey) || !store()) return false
      openStore(roots, s.index, s.databaseKey)
      return true
    }
  }

  private fun closeRemoved() {
    close()
    synchronized(lock) {
      removed = true
      lock.notifyAll()
    }
  }

  private fun openStore(roots: ProfileRoots, root: Int, databaseKey: String) {
    synchronized(lock) {
      removed = false
      val current = store
      if (current != null && !current.isClosed && openRoot == root) return
      current?.close()
      store = null
      val key = VaultCrypto.vaultKey(databaseKey)
      try {
        store = VaultStore.open(roots.vaultDir(root), key, random) { path, k, n -> readCryptoFile(path, CryptoFileArgs(k, n)) }
        openRoot = root
        val state = roots.readState(root, databaseKey)
        autoFileOn = state?.vaultCopyOff != true
        metaCleanOn = state?.metaCleanOn == true
        lastDocumentsMove = null
        // The one-time move of documents (B30) runs on the filing thread, before anything filed after it
        store?.let { s -> filing.execute { moveDocuments(s) } }
        onChanged?.invoke()
      } catch (e: Exception) {
        LockLog.i("vault: it could not be opened: ${e.javaClass.simpleName}")
      } finally {
        key.fill(0)
        lock.notifyAll()
      }
    }
  }

  /** Closes the Vault: the vault key and every item key are wiped from memory. */
  fun close() {
    val s = synchronized(lock) {
      val s = store
      store = null
      openRoot = null
      removed = false
      s
    }
    s?.close()
    if (s != null) onClosed?.invoke()
  }

  /** The database key of the open root changed: the index is sealed under the new vault key. */
  fun databaseKeyChanged(newKey: String) {
    val s = synchronized(lock) { store } ?: return
    val key = VaultCrypto.vaultKey(newKey)
    try {
      s.rekey(key)
    } catch (e: Exception) {
      LockLog.i("vault: the index could not follow the new key: ${e.javaClass.simpleName}")
    } finally {
      key.fill(0)
    }
  }

  val isOpen: Boolean get() = synchronized(lock) { store?.isClosed == false }

  /** The open store, or a [VaultException] if the Vault is closed. */
  private fun open(): VaultStore = synchronized(lock) { store?.takeIf { !it.isClosed } } ?: throw VaultException("the vault is closed")

  // The automatic filing

  /**
   * A received file is complete (core event): handed to the filing thread at once. Called on the core's
   * receiver thread; never blocks it.
   */
  fun onFileReceived(item: AChatItem) {
    if (removed) return
    val (a, f) = attachmentOf(item.chatInfo, item.chatItem, receivedOnly = true) ?: return
    if (!autoFileOn && isOpen) return
    filing.execute { fileNow(a, f) }
  }

  private fun fileNow(a: ReceivedAttachment, f: AttachmentFile) {
    val s = awaitStore() ?: run {
      LockLog.i("vault: a received attachment was not filed, the vault is closed")
      return
    }
    try {
      val (item, decision) = withReceivedFile(f, clean = metaCleanOn) { VaultFiling.file(s, a, autoFileOn, it) }
      if (item != null) {
        LockLog.i("vault: filed ${a.kind.name.lowercase()} as item ${item.id}")
        onChanged?.invoke()
      } else LockLog.i("vault: not filed: ${decision.name.lowercase()}")
    } catch (e: Exception) {
      LockLog.i("vault: filing failed: ${e.javaClass.simpleName}")
    }
  }

  private fun awaitStore(): VaultStore? = synchronized(lock) {
    val until = System.currentTimeMillis() + OPEN_WAIT_MS
    while (store?.isClosed != false) {
      if (removed) return null
      val left = until - System.currentTimeMillis()
      if (left <= 0) return null
      lock.wait(left)
    }
    store
  }

  /** Waits until the filing thread has handled every attachment handed to it so far (tests and the test entry). */
  fun awaitFiling(timeoutMs: Long = 10_000) {
    val done = java.util.concurrent.CountDownLatch(1)
    filing.execute { done.countDown() }
    done.await(timeoutMs, TimeUnit.MILLISECONDS)
  }

  /**
   * The attachment of [item] in [chat] with the place of its file, if the file is complete on this
   * device. With [receivedOnly] only a received one (automatic filing); saving by hand takes any.
   */
  fun attachmentOf(chat: ChatInfo, item: ChatItem, receivedOnly: Boolean): Pair<ReceivedAttachment, AttachmentFile>? {
    val file = item.file ?: return null
    if (!file.loaded) return null
    val source = file.fileSource ?: return null
    val received = item.chatDir is CIDirection.DirectRcv || item.chatDir is CIDirection.GroupRcv
    if (receivedOnly && !received) return null
    val kind = when (item.content.msgContent) {
      is MsgContent.MCImage -> AttachmentKind.PICTURE
      is MsgContent.MCVideo -> AttachmentKind.VIDEO
      is MsgContent.MCVoice -> AttachmentKind.VOICE
      else -> AttachmentKind.FILE
    }
    val (contactId, name, group) = when (chat) {
      is ChatInfo.Direct -> Triple(chat.contact.contactId, chat.contact.displayName, false)
      is ChatInfo.Group -> Triple((item.chatDir as? CIDirection.GroupRcv)?.groupMember?.memberContactId, "", true)
      else -> Triple(null, "", false)
    }
    val path = if (source.isAbsolutePath) source.filePath else getAppFilePath(source.filePath)
    val a = ReceivedAttachment(
      chatItemId = item.id,
      contactId = contactId,
      contactName = name,
      group = group,
      kind = kind,
      fileName = file.fileName,
      receivedAt = item.meta.itemTs.toEpochMilliseconds(),
      disappearing = item.meta.itemTimed != null,
    )
    return a to AttachmentFile(path, source.cryptoArgs)
  }

  /**
   * The received file [f] as the core stores it, for [VaultFiling]: its encrypted bytes are copied as
   * they are, nothing is decrypted to storage (Sascha 2026-12-10 20:50). For the section, a file up to
   * [SNIFF_LIMIT] is decrypted in memory by the core's own local decryption (the core offers no
   * decryption of the first bytes alone) and only its first bytes are kept, the rest wiped at once; a
   * larger file goes by its extension, then by how it was sent. A file stored plain is marked so and not
   * filed. [block] gets the file; its key, nonce and first bytes are wiped afterwards.
   *
   * B30: the content in memory is also read for metadata (only the mark and the kinds are kept), and with
   * [clean] the metadata is removed in memory; the cleaned content is then filed in the Vault's own format.
   */
  private fun <T> withReceivedFile(f: AttachmentFile, clean: Boolean = false, block: (ReceivedFile) -> T): T {
    val file = File(f.path)
    if (!file.isFile) throw VaultException("the received file is missing")
    val args = f.cryptoArgs
    if (args == null) return block(ReceivedFile(false, file.length(), file.length(), ByteArray(0), ByteArray(0), ByteArray(0)) { FileInputStream(file) })
    val length = file.length()
    var mark = VaultMark.UNKNOWN
    var kinds = 0
    var cleaned: ByteArray? = null
    val head = if (length <= SNIFF_LIMIT) {
      val bytes = readCryptoFile(f.path, args)
      try {
        val report = VaultMeta.read(bytes)
        mark = report.mark
        kinds = report.kinds
        if (clean && report.fields.isNotEmpty()) (VaultMeta.clean(bytes) as? CleanResult.Cleaned)?.let { cleaned = it.bytes }
        bytes.copyOf(minOf(bytes.size, VaultContent.HEAD_BYTES))
      } finally {
        bytes.fill(0)
      }
    } else ByteArray(0)
    val key = args.fileKey.toByteArray(Charsets.UTF_8)
    val nonce = args.fileNonce.toByteArray(Charsets.UTF_8)
    try {
      // The core's local encryption appends its 16-byte authentication tag
      return block(ReceivedFile(true, maxOf(0L, length - CORE_TAG_BYTES), length, key, nonce, head, mark, kinds, cleaned) { FileInputStream(file) })
    } finally {
      head.fill(0)
      key.fill(0)
      nonce.fill(0)
      cleaned?.fill(0)
    }
  }

  // The API for the screens and the test entry (off the main thread)

  fun list(section: VaultSection, folder: Long?): VaultListing = open().list(section, folder)

  fun item(id: Long): VaultItem? = open().item(id)

  fun folder(id: Long): VaultFolder? = open().folder(id)

  fun stats(): VaultStats = open().stats()

  /** The content of item [id] for a viewer; close the stream when done. */
  fun read(id: Long): InputStream = open().open(id)

  fun mkdir(section: VaultSection, parent: Long?, name: String): VaultFolder = open().mkdir(section, parent, name)

  fun rename(id: Long, name: String) = open().rename(id, name)

  /** Into [target], or with [target] null the top of [section] (the node's own section if null; another is refused). */
  fun move(id: Long, target: Long?, section: VaultSection? = null) = open().move(id, target, section)

  fun copy(id: Long, target: Long?, section: VaultSection? = null): Long = open().copy(id, target, section)

  /** Deletes the item, or the folder with everything in it. */
  fun delete(id: Long) = open().delete(id)

  fun createNote(folder: Long?, name: String, text: String): VaultItem = open().createNote(folder, name, text, System.currentTimeMillis())

  fun editNote(id: Long, text: String) = open().editNote(id, text, System.currentTimeMillis())

  fun deleteNote(id: Long) = delete(id)

  /** The section suggested for saving the attachment of [item] by hand. */
  fun suggestedSection(chat: ChatInfo, item: ChatItem): VaultSection? =
    // Without the bytes: the extension, else how it was sent ([save] decides by the content)
    attachmentOf(chat, item, receivedOnly = false)?.let { VaultFiling.place(it.first.kind, ByteArray(0), it.first.fileName).first }

  /**
   * Saves the attachment of [item] in [chat] by hand into [folder] of [section] (null: the suggested
   * section, its top): always a new item, also when it was filed before.
   */
  fun save(chat: ChatInfo, item: ChatItem, section: VaultSection?, folder: Long?): VaultItem {
    val s = open()
    val (a, f) = attachmentOf(chat, item, receivedOnly = false) ?: throw VaultException("the attachment is not on this device")
    val received = item.chatDir is CIDirection.DirectRcv || item.chatDir is CIDirection.GroupRcv
    return withReceivedFile(f, clean = metaCleanOn && received) { VaultFiling.save(s, a, section ?: folder?.let { id -> s.folder(id)?.section }, folder, it) }
      .also { onChanged?.invoke() }
  }

  // B30: the screens

  fun items(): List<VaultItem> = open().items()

  fun folders(section: VaultSection): List<VaultFolder> = open().folders(section)

  fun byChatItem(chatItemId: Long): List<VaultItem> = open().byChatItem(chatItemId)

  fun countInside(folder: Long): Int = open().countInside(folder)

  fun view(section: VaultSection): Int? = open().view(section)

  fun setView(section: VaultSection, view: Int) = open().setView(section, view)

  /** A seekable reader of a core-encrypted item, its tag checked (null for one in the Vault's own format); close it when done. */
  fun coreReader(id: Long): chat.simplex.common.simplego.SimpleGoCryptoFileReader? = open().coreReader(id)

  /** A seekable reader of an item in the Vault's own format (null for a core-encrypted one); close it when done. */
  fun sealedReader(id: Long): VaultCrypto.BlobReader? = open().sealedReader(id)

  /**
   * The content of item [id] in memory (for a picture, a player, text, the metadata), up to
   * [VaultMeta.LIMIT]; null if larger. The caller wipes it.
   */
  fun bytes(id: Long): ByteArray? {
    val i = item(id) ?: throw VaultException("no such item")
    if (i.size > VaultMeta.LIMIT) return null
    return read(id).use { s ->
      val out = ByteArray(i.size.toInt())
      var pos = 0
      while (pos < out.size) {
        val n = s.read(out, pos, out.size - pos)
        if (n < 0) break
        pos += n
      }
      if (pos != out.size) {
        out.fill(0)
        throw VaultException("the item is shorter than its size")
      }
      out
    }
  }

  /**
   * The metadata of item [id], read in memory (B30): its mark and kinds are stored in the index, the
   * values are returned for the screen only. Null if the item is too large to read in memory.
   */
  fun metadata(id: Long): MetaReport? {
    val b = bytes(id) ?: return null
    try {
      val report = VaultMeta.read(b)
      val before = item(id)
      open().setMeta(id, report.mark, report.kinds)
      // The screens show the new mark at once
      if (before != null && (before.metaMark != report.mark || before.metaKinds != report.kinds)) onChanged?.invoke()
      return report
    } finally {
      b.fill(0)
    }
  }

  enum class CleanOutcome { CLEANED, NOTHING, NOT_POSSIBLE }

  /**
   * Removes the metadata of item [id] (B30): in memory, the content unchanged byte for byte; the cleaned
   * file replaces the item's blob (written in the Vault's own format, read back, then the old blob is
   * deleted). A type that cannot be cleaned, or a file too large for memory, stays as it is.
   */
  fun clean(id: Long): CleanOutcome {
    val b = bytes(id) ?: return CleanOutcome.NOT_POSSIBLE
    try {
      return when (val r = VaultMeta.clean(b)) {
        is CleanResult.Cleaned -> try {
          val after = VaultMeta.read(r.bytes)
          open().replaceContent(id, r.bytes, after.mark, after.kinds)
          CleanOutcome.CLEANED
        } finally {
          r.bytes.fill(0)
        }
        is CleanResult.NothingFound -> {
          open().setMeta(id, VaultMark.CLEAN, 0)
          CleanOutcome.NOTHING
        }
        is CleanResult.NotPossible -> {
          val report = VaultMeta.read(b)
          open().setMeta(id, report.mark, report.kinds)
          CleanOutcome.NOT_POSSIBLE
        }
      }
    } finally {
      b.fill(0)
      onChanged?.invoke()
    }
  }

  /** The one-time move of documents (B30), on the filing thread; see [VaultFiling.moveDocuments]. */
  private fun moveDocuments(s: VaultStore) {
    try {
      val m = VaultFiling.moveDocuments(s, SNIFF_LIMIT) ?: return
      lastDocumentsMove = m
      LockLog.i("vault: documents moved from Files: ${m.moved} of ${m.checked} checked, ${m.byName} by name")
      if (m.moved > 0) onChanged?.invoke()
    } catch (e: Exception) {
      LockLog.i("vault: the move of documents failed: ${e.javaClass.simpleName}")
    }
  }

  /** Waits for the filing thread and reports the move of documents of the open root (test entry). */
  fun documentsMove(): DocumentsMove? {
    awaitFiling()
    return lastDocumentsMove
  }

  /**
   * A switch kept in the open root's sealed record (B30: "Remove metadata from received files", "Contacts
   * sorted by"). [session] null while locked: [locked] is returned and nothing can be set.
   */
  class RootSwitch(
    private val roots: ProfileRoots,
    private val session: () -> OpenRoot?,
    private val locked: () -> Boolean,
    private val get: (RootState) -> Boolean,
    private val put: (RootState, Boolean) -> RootState,
    private val applied: (Int, Boolean) -> Unit = { _, _ -> },
  ) {
    fun isOn(): Boolean = synchronized(roots) {
      val s = session() ?: return locked()
      get(roots.readState(s.index, s.databaseKey) ?: RootState())
    }

    /** True if the value was stored in the open root's record. */
    fun set(on: Boolean): Boolean = synchronized(roots) {
      val s = session() ?: return false
      val state = roots.readState(s.index, s.databaseKey) ?: RootState()
      roots.writeState(s.index, s.databaseKey, put(state, on))
      applied(s.index, on)
      true
    }
  }

  /** "Remove metadata from received files" of the open root (B30, off by default). */
  fun metaCleanSetting(roots: ProfileRoots, session: () -> OpenRoot?) = RootSwitch(
    roots, session, { metaCleanOn }, { it.metaCleanOn }, { st, on -> st.copy(metaCleanOn = on) },
    { root, on -> synchronized(lock) { if (openRoot == root) metaCleanOn = on } },
  )

  /** "Contacts sorted by": on is by name (B30, by the last message by default). */
  fun contactsByNameSetting(roots: ProfileRoots, session: () -> OpenRoot?) = RootSwitch(
    roots, session, { false }, { it.contactsByName }, { st, on -> st.copy(contactsByName = on) },
  )

  /** "Don't ask again" before sharing a chat file (B32): on means the question is not asked in this root. */
  fun shareNoAskSetting(roots: ProfileRoots, session: () -> OpenRoot?) = RootSwitch(
    roots, session, { false }, { it.shareNoAsk }, { st, on -> st.copy(shareNoAsk = on) },
  )

  /** "Don't ask again" before saving a chat file (B32). */
  fun saveNoAskSetting(roots: ProfileRoots, session: () -> OpenRoot?) = RootSwitch(
    roots, session, { false }, { it.saveNoAsk }, { st, on -> st.copy(saveNoAsk = on) },
  )

  /** The switch "Copy attachments to the vault" of the open root ([session] null while locked: on, not settable). */
  class CopySetting(private val roots: ProfileRoots, private val session: () -> OpenRoot?) {
    fun isOn(): Boolean = synchronized(roots) {
      val s = session() ?: return autoFileOn
      roots.readState(s.index, s.databaseKey)?.vaultCopyOff != true
    }

    /** True if the value was stored in the open root's record. */
    fun set(on: Boolean): Boolean = synchronized(roots) {
      val s = session() ?: return false
      val state = roots.readState(s.index, s.databaseKey) ?: RootState()
      roots.writeState(s.index, s.databaseKey, state.copy(vaultCopyOff = !on))
      synchronized(lock) { if (openRoot == s.index) autoFileOn = on }
      true
    }
  }
}
