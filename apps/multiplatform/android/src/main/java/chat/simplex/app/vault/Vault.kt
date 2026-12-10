package chat.simplex.app.vault

import chat.simplex.app.unlock.LockLog
import chat.simplex.app.unlock.OpenRoot
import chat.simplex.app.unlock.ProfileRoots
import chat.simplex.app.unlock.RootState
import chat.simplex.common.model.AChatItem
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

  /** Opens the Vault of [root] with that root's database key; called once the core runs on [root] with [databaseKey]. */
  fun open(root: Int, databaseKey: String) {
    val roots = layout ?: return
    synchronized(lock) {
      val current = store
      if (current != null && !current.isClosed && openRoot == root) return
      current?.close()
      store = null
      val key = VaultCrypto.vaultKey(databaseKey)
      try {
        store = VaultStore.open(roots.vaultDir(root), key, random) { path, k, n -> readCryptoFile(path, CryptoFileArgs(k, n)) }
        openRoot = root
        autoFileOn = roots.readState(root, databaseKey)?.vaultCopyOff != true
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
      s
    }
    s?.close()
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
      val (item, decision) = withReceivedFile(f) { VaultFiling.file(s, a, autoFileOn, it) }
      if (item != null) LockLog.i("vault: filed ${a.kind.name.lowercase()} as item ${item.id}") else LockLog.i("vault: not filed: ${decision.name.lowercase()}")
    } catch (e: Exception) {
      LockLog.i("vault: filing failed: ${e.javaClass.simpleName}")
    }
  }

  private fun awaitStore(): VaultStore? = synchronized(lock) {
    val until = System.currentTimeMillis() + OPEN_WAIT_MS
    while (store?.isClosed != false) {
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
   */
  private fun <T> withReceivedFile(f: AttachmentFile, block: (ReceivedFile) -> T): T {
    val file = File(f.path)
    if (!file.isFile) throw VaultException("the received file is missing")
    val args = f.cryptoArgs
    if (args == null) return block(ReceivedFile(false, file.length(), file.length(), ByteArray(0), ByteArray(0), ByteArray(0)) { FileInputStream(file) })
    val length = file.length()
    val head = if (length <= SNIFF_LIMIT) {
      val bytes = readCryptoFile(f.path, args)
      try {
        bytes.copyOf(minOf(bytes.size, VaultContent.HEAD_BYTES))
      } finally {
        bytes.fill(0)
      }
    } else ByteArray(0)
    val key = args.fileKey.toByteArray(Charsets.UTF_8)
    val nonce = args.fileNonce.toByteArray(Charsets.UTF_8)
    try {
      // The core's local encryption appends its 16-byte authentication tag
      return block(ReceivedFile(true, maxOf(0L, length - CORE_TAG_BYTES), length, key, nonce, head) { FileInputStream(file) })
    } finally {
      head.fill(0)
      key.fill(0)
      nonce.fill(0)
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
    return withReceivedFile(f) { VaultFiling.save(s, a, section ?: folder?.let { id -> s.folder(id)?.section }, folder, it) }
  }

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
