package chat.simplex.app.vault

import java.io.ByteArrayInputStream
import java.io.InputStream

/** How a received attachment was sent: as a picture, a video, a voice message or a plain file. */
enum class AttachmentKind { PICTURE, VIDEO, VOICE, FILE }

/**
 * A received attachment whose file is complete on this device, in the words of the Vault (no type of
 * the chat model, so the rules can be tested). [contactId] and [contactName] are the sender's; a group
 * message has [group] true.
 */
data class ReceivedAttachment(
  val chatItemId: Long,
  val contactId: Long?,
  val contactName: String,
  val group: Boolean,
  val kind: AttachmentKind,
  val fileName: String,
  val receivedAt: Long,
  val disappearing: Boolean,
)

/**
 * A received file as the core stores it: [dataLength] encrypted bytes from [open] (never decrypted to
 * disk), [size] the content's length, the core's [key] and [nonce] (UTF-8), and [head], the first bytes of
 * the content decrypted in memory for [VaultFiling.place] (empty if that was not possible). A file the core
 * stores plain has [encrypted] false and is not filed.
 *
 * B30: [metaMark] and [metaKinds] are what the metadata reader found in the content in memory
 * ([VaultMark.UNKNOWN] if it was not read). [cleaned] is the content without its metadata when "Remove
 * metadata from received files" is on and something was removed; it is then filed in the Vault's own
 * format instead of the core's encrypted bytes (nothing is written in clear).
 */
class ReceivedFile(
  val encrypted: Boolean,
  val size: Long,
  val dataLength: Long,
  val key: ByteArray,
  val nonce: ByteArray,
  val head: ByteArray,
  val metaMark: Int = VaultMark.UNKNOWN,
  val metaKinds: Int = 0,
  val cleaned: ByteArray? = null,
  val open: () -> InputStream,
)

/** What the one-time move of documents (B30) did: items of Files checked, moved to Documents, and those read by their name only (too large). */
data class DocumentsMove(val checked: Int, val moved: Int, val byName: Int)

/** The rules of the automatic filing (B29 sections 2 and 4). */
object VaultFiling {
  enum class Decision { FILE, SWITCH_OFF, GROUP, NO_CONTACT, ALREADY_FILED, NOT_ENCRYPTED }

  /**
   * Groups are switched off on the phone (briefing 06b: no group can be created; one joined through a
   * received invitation still works). Its attachments are not filed.
   */
  const val GROUPS_ON_THE_PHONE = false

  /**
   * Where an attachment goes (Sascha 2026-12-10 19:46): a voice message stays a voice message; anything
   * else goes by what the file really is, from its first bytes [head] (in memory), the extension only as
   * a fallback: a picture or a video sent as a plain file goes to Photos or Videos, music and recordings
   * sent as files to Audio (Sascha 2026-12-10 20:50), documents to Documents (B30). Content that is
   * recognised by none goes by how it was sent. An empty [head] (the content could not be read in memory)
   * leaves the extension.
   */
  fun place(kind: AttachmentKind, head: ByteArray, fileName: String): Pair<VaultSection, VaultItemType> {
    if (kind == AttachmentKind.VOICE) return VaultSection.VOICE to VaultItemType.VOICE
    return when (VaultContent.kind(head, fileName)) {
      ContentKind.PICTURE -> VaultSection.PHOTOS to VaultItemType.PICTURE
      ContentKind.VIDEO -> VaultSection.VIDEOS to VaultItemType.VIDEO
      ContentKind.AUDIO -> VaultSection.AUDIO to VaultItemType.AUDIO
      ContentKind.DOCUMENT -> VaultSection.DOCUMENTS to VaultItemType.DOCUMENT
      null -> section(kind) to itemType(kind)
    }
  }

  /** The section by how the message was sent, when the content says nothing. */
  fun section(kind: AttachmentKind): VaultSection = when (kind) {
    AttachmentKind.PICTURE -> VaultSection.PHOTOS
    AttachmentKind.VIDEO -> VaultSection.VIDEOS
    AttachmentKind.VOICE -> VaultSection.VOICE
    AttachmentKind.FILE -> VaultSection.FILES
  }

  fun itemType(kind: AttachmentKind): VaultItemType = when (kind) {
    AttachmentKind.PICTURE -> VaultItemType.PICTURE
    AttachmentKind.VIDEO -> VaultItemType.VIDEO
    AttachmentKind.VOICE -> VaultItemType.VOICE
    AttachmentKind.FILE -> VaultItemType.FILE
  }

  /**
   * [encrypted]: the received file is stored encrypted by the core (local file encryption on). A file
   * stored plain is not filed: the Vault never writes a plaintext blob (Sascha 2026-12-10 20:50).
   */
  fun decide(a: ReceivedAttachment, switchOn: Boolean, alreadyFiled: Boolean, encrypted: Boolean = true, groupsOn: Boolean = GROUPS_ON_THE_PHONE): Decision = when {
    !switchOn -> Decision.SWITCH_OFF
    !encrypted -> Decision.NOT_ENCRYPTED
    a.group && !groupsOn -> Decision.GROUP
    a.contactId == null -> Decision.NO_CONTACT
    alreadyFiled -> Decision.ALREADY_FILED
    else -> Decision.FILE
  }

  /**
   * Files [a] in [store] if the rules say so: the section by [place], the folder of its contact (made
   * with the contact's name at that time if missing), one item marked when it came with a disappearing
   * message. [f] is the received file as the core stores it; its encrypted bytes are copied as they are.
   * Returns the item, or null with the decision why not.
   */
  fun file(store: VaultStore, a: ReceivedAttachment, switchOn: Boolean, f: ReceivedFile): Pair<VaultItem?, Decision> {
    val decision = decide(a, switchOn, store.isAutoFiled(a.chatItemId), f.encrypted)
    if (decision != Decision.FILE) return null to decision
    val (section, type) = place(a.kind, f.head, a.fileName)
    val folder = store.contactFolder(section, a.contactId!!, a.contactName)
    val item = store(store, section, folder.id, type, a, f, autoChatItemId = a.chatItemId)
    return item to (if (item == null) Decision.ALREADY_FILED else Decision.FILE)
  }

  /** The item from [f]: its cleaned content in the Vault's own format, else the core's encrypted bytes as they are. */
  private fun store(store: VaultStore, section: VaultSection, folder: Long?, type: VaultItemType, a: ReceivedAttachment, f: ReceivedFile, autoChatItemId: Long?): VaultItem? {
    val cleaned = f.cleaned
    return if (cleaned != null) {
      store.add(section, folder, name(a), type, cleaned.size.toLong(), a.receivedAt, a.contactId, a.chatItemId, a.disappearing, ByteArrayInputStream(cleaned), autoChatItemId, VaultMark.CLEAN, 0)
    } else f.open().use { source ->
      store.addCoreFile(section, folder, name(a), type, f.size, f.dataLength, a.receivedAt, a.contactId, a.chatItemId, a.disappearing, source, f.key, f.nonce, autoChatItemId, f.metaMark, f.metaKinds)
    }
  }

  /**
   * Saving by hand into [folder] of [section] (null: the section by [place]): always a new item, also if
   * the attachment was filed before. A file stored plain is refused.
   */
  fun save(store: VaultStore, a: ReceivedAttachment, section: VaultSection?, folder: Long?, f: ReceivedFile): VaultItem {
    if (!f.encrypted) throw VaultException("the file is not stored encrypted")
    val (placed, type) = place(a.kind, f.head, a.fileName)
    return store(store, section ?: placed, folder, type, a, f, autoChatItemId = null)!!
  }

  private fun name(a: ReceivedAttachment) = a.fileName.ifBlank { a.kind.name.lowercase() }

  /**
   * The one-time move of documents (B30 section 1): items in Files that are documents by their first
   * bytes (read through the item's stream in memory, up to [limit]; larger ones by their name) move to
   * Documents, an item in a contact's folder to that contact's folder in Documents, every other item to
   * the top of Documents. Nothing else moves. Done once per root (a flag in the index); null if it was
   * done before.
   */
  fun moveDocuments(s: VaultStore, limit: Long): DocumentsMove? {
    if (s.isClosed || s.hasFlag(VaultIndex.FLAG_DOCUMENTS_MOVED)) return null
    val candidates = s.items().filter { it.section == VaultSection.FILES && it.type == VaultItemType.FILE }
    var moved = 0
    var byName = 0
    for (i in candidates) {
      val head = if (i.size <= limit) {
        s.open(i.id).use { input ->
          val h = ByteArray(VaultContent.HEAD_BYTES)
          var n = 0
          while (n < h.size) {
            val r = input.read(h, n, h.size - n)
            if (r < 0) break
            n += r
          }
          h.copyOf(n).also { h.fill(0) }
        }
      } else {
        byName++
        ByteArray(0)
      }
      try {
        if (VaultContent.kind(head, i.name) != ContentKind.DOCUMENT) continue
      } finally {
        head.fill(0)
      }
      val from = i.folder?.let { s.folder(it) }
      val target = if (from != null && from.kind == VaultFolderKind.CONTACT && from.contactId != null) {
        s.contactFolder(VaultSection.DOCUMENTS, from.contactId, from.name).id
      } else null
      s.reassign(i.id, VaultSection.DOCUMENTS, target, VaultItemType.DOCUMENT)
      moved++
    }
    s.setFlag(VaultIndex.FLAG_DOCUMENTS_MOVED)
    return DocumentsMove(candidates.size, moved, byName)
  }
}
