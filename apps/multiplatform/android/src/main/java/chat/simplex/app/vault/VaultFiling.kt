package chat.simplex.app.vault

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

/** The rules of the automatic filing (B29 sections 2 and 4). */
object VaultFiling {
  enum class Decision { FILE, SWITCH_OFF, GROUP, NO_CONTACT, ALREADY_FILED }

  /**
   * Groups are switched off on the phone (briefing 06b: no group can be created; one joined through a
   * received invitation still works). Its attachments are not filed.
   */
  const val GROUPS_ON_THE_PHONE = false

  /**
   * Where an attachment goes (Sascha 2026-12-10 19:46): a voice message stays a voice message; anything
   * else goes by what the file really is, from its first bytes [head] (in memory), the extension only as
   * a fallback: a picture or a video sent as a plain file goes to Photos or Videos, music and recordings
   * sent as files to Audio (Sascha 2026-12-10 20:50). Content that is recognised by neither goes by how it
   * was sent.
   */
  fun place(kind: AttachmentKind, head: ByteArray, fileName: String): Pair<VaultSection, VaultItemType> {
    if (kind == AttachmentKind.VOICE) return VaultSection.VOICE to VaultItemType.VOICE
    return when (VaultContent.kind(head, fileName)) {
      ContentKind.PICTURE -> VaultSection.PHOTOS to VaultItemType.PICTURE
      ContentKind.VIDEO -> VaultSection.VIDEOS to VaultItemType.VIDEO
      ContentKind.AUDIO -> VaultSection.AUDIO to VaultItemType.AUDIO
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

  fun decide(a: ReceivedAttachment, switchOn: Boolean, alreadyFiled: Boolean, groupsOn: Boolean = GROUPS_ON_THE_PHONE): Decision = when {
    !switchOn -> Decision.SWITCH_OFF
    a.group && !groupsOn -> Decision.GROUP
    a.contactId == null -> Decision.NO_CONTACT
    alreadyFiled -> Decision.ALREADY_FILED
    else -> Decision.FILE
  }

  /**
   * Files [a] in [store] if the rules say so: the section by its kind, the folder of its contact (made
   * with the contact's name at that time if missing), one item marked when it came with a disappearing
   * message. [size] and [open] give the content, [head] its first bytes ([place]). Returns the item, or
   * null with the decision why not.
   */
  fun file(store: VaultStore, a: ReceivedAttachment, switchOn: Boolean, size: Long, head: ByteArray, open: () -> InputStream): Pair<VaultItem?, Decision> {
    val decision = decide(a, switchOn, store.isAutoFiled(a.chatItemId))
    if (decision != Decision.FILE) return null to decision
    val (section, type) = place(a.kind, head, a.fileName)
    val folder = store.contactFolder(section, a.contactId!!, a.contactName)
    val item = open().use { source ->
      store.add(section, folder.id, a.fileName.ifBlank { a.kind.name.lowercase() }, type, size, a.receivedAt, a.contactId, a.chatItemId, a.disappearing, source, autoChatItemId = a.chatItemId)
    }
    return item to (if (item == null) Decision.ALREADY_FILED else Decision.FILE)
  }

  /** Saving by hand into [folder] of [section]: always a new item, also if the attachment was filed before. */
  fun save(store: VaultStore, a: ReceivedAttachment, section: VaultSection, folder: Long?, size: Long, head: ByteArray, open: () -> InputStream): VaultItem =
    open().use { source ->
      store.add(section, folder, a.fileName.ifBlank { a.kind.name.lowercase() }, place(a.kind, head, a.fileName).second, size, a.receivedAt, a.contactId, a.chatItemId, a.disappearing, source)!!
    }
}
