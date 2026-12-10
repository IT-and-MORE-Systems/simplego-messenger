package chat.simplex.app.vault

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * The six sections of the Vault (security concept 12.1, Audio added by Sascha 2026-12-10 20:50), each
 * with its own folder tree. Voice messages hold only real voice messages; music and recordings sent as
 * files go to Audio.
 */
enum class VaultSection(val code: Int, val label: String) {
  PHOTOS(0, "Photos"),
  VIDEOS(1, "Videos"),
  NOTES(2, "Notes"),
  FILES(3, "Files"),
  VOICE(4, "Voice messages"),
  AUDIO(5, "Audio");

  companion object {
    fun of(code: Int): VaultSection? = values().firstOrNull { it.code == code }

    /** A section by its English name, case ignored ("voice" for Voice messages too). */
    fun named(name: String): VaultSection? =
      values().firstOrNull { it.label.equals(name, ignoreCase = true) || it.name.equals(name, ignoreCase = true) }
  }
}

/** What an item holds. */
enum class VaultItemType(val code: Int) {
  PICTURE(0), VIDEO(1), VOICE(2), FILE(3), NOTE(4), AUDIO(5);

  companion object {
    fun of(code: Int): VaultItemType? = values().firstOrNull { it.code == code }
  }
}

/** A folder made by the automatic filing for a contact, or one of the user's own. */
enum class VaultFolderKind(val code: Int) {
  CONTACT(0), OWN(1);

  companion object {
    fun of(code: Int): VaultFolderKind? = values().firstOrNull { it.code == code }
  }
}

/** A folder; [parent] null is the top of its section. [contactId] only for a contact folder. */
data class VaultFolder(
  val id: Long,
  val section: VaultSection,
  val parent: Long?,
  val name: String,
  val kind: VaultFolderKind,
  val contactId: Long?,
)

/**
 * An item: its metadata and the name of its blob, with the blob's own random key and nonce prefix
 * (which live only here, in the encrypted index). [folder] null is the top of its section.
 */
class VaultItem(
  val id: Long,
  val section: VaultSection,
  val folder: Long?,
  val name: String,
  val type: VaultItemType,
  val size: Long,
  val receivedAt: Long,
  val contactId: Long?,
  val chatItemId: Long?,
  /** The attachment came with a disappearing (timed) message. */
  val disappearing: Boolean,
  /** Filed by the automatic filing (not by hand). */
  val auto: Boolean,
  val blob: String,
  val fileKey: ByteArray,
  val noncePrefix: ByteArray,
) {
  fun copy(
    folder: Long? = this.folder,
    name: String = this.name,
    id: Long = this.id,
    size: Long = this.size,
    blob: String = this.blob,
    fileKey: ByteArray = this.fileKey,
    noncePrefix: ByteArray = this.noncePrefix,
    receivedAt: Long = this.receivedAt,
  ) = VaultItem(id, section, folder, name, type, size, receivedAt, contactId, chatItemId, disappearing, auto, blob, fileKey, noncePrefix)

  fun wipe() {
    fileKey.fill(0)
    noncePrefix.fill(0)
  }
}

/**
 * The content of the index: the sections, folders, items, the chat items that were filed
 * automatically (so a second event files nothing, also after the user deleted the item), and the next id.
 * Ids are shared by folders and items. Not thread-safe; the store keeps it under its lock.
 */
class VaultIndex(
  var nextId: Long = 1,
  val folders: MutableList<VaultFolder> = mutableListOf(),
  val items: MutableList<VaultItem> = mutableListOf(),
  val autoFiled: MutableSet<Long> = linkedSetOf(),
) {
  fun newId(): Long = nextId++

  fun folder(id: Long): VaultFolder? = folders.firstOrNull { it.id == id }

  fun item(id: Long): VaultItem? = items.firstOrNull { it.id == id }

  fun wipe() {
    items.forEach { it.wipe() }
  }

  fun encode(): ByteArray {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { o ->
      o.writeByte(VERSION)
      o.writeByte(VaultSection.values().size)
      VaultSection.values().forEach { o.writeByte(it.code) }
      o.writeLong(nextId)
      o.writeInt(folders.size)
      folders.forEach { f ->
        o.writeLong(f.id)
        o.writeByte(f.section.code)
        o.writeLong(f.parent ?: NONE)
        o.writeUTF(f.name)
        o.writeByte(f.kind.code)
        o.writeLong(f.contactId ?: NONE)
      }
      o.writeInt(items.size)
      items.forEach { i ->
        o.writeLong(i.id)
        o.writeByte(i.section.code)
        o.writeLong(i.folder ?: NONE)
        o.writeUTF(i.name)
        o.writeByte(i.type.code)
        o.writeLong(i.size)
        o.writeLong(i.receivedAt)
        o.writeLong(i.contactId ?: NONE)
        o.writeLong(i.chatItemId ?: NONE)
        o.writeByte((if (i.disappearing) 1 else 0) or (if (i.auto) 2 else 0))
        o.writeUTF(i.blob)
        o.write(i.fileKey)
        o.write(i.noncePrefix)
      }
      o.writeInt(autoFiled.size)
      autoFiled.forEach { o.writeLong(it) }
    }
    return bytes.toByteArray()
  }

  companion object {
    const val VERSION = 1
    private const val NONE = -1L

    fun decode(bytes: ByteArray): VaultIndex {
      val i = DataInputStream(ByteArrayInputStream(bytes))
      if (i.readUnsignedByte() != VERSION) throw IOException("unknown index version")
      val sections = i.readUnsignedByte()
      repeat(sections) { i.readUnsignedByte() }
      val index = VaultIndex(nextId = i.readLong())
      repeat(i.readInt()) {
        val id = i.readLong()
        val section = VaultSection.of(i.readUnsignedByte()) ?: throw IOException("bad section")
        val parent = i.readLong().takeIf { it != NONE }
        val name = i.readUTF()
        val kind = VaultFolderKind.of(i.readUnsignedByte()) ?: throw IOException("bad folder kind")
        val contactId = i.readLong().takeIf { it != NONE }
        index.folders += VaultFolder(id, section, parent, name, kind, contactId)
      }
      repeat(i.readInt()) {
        val id = i.readLong()
        val section = VaultSection.of(i.readUnsignedByte()) ?: throw IOException("bad section")
        val folder = i.readLong().takeIf { it != NONE }
        val name = i.readUTF()
        val type = VaultItemType.of(i.readUnsignedByte()) ?: throw IOException("bad item type")
        val size = i.readLong()
        val receivedAt = i.readLong()
        val contactId = i.readLong().takeIf { it != NONE }
        val chatItemId = i.readLong().takeIf { it != NONE }
        val flags = i.readUnsignedByte()
        val blob = i.readUTF()
        val key = ByteArray(VaultCrypto.KEY_BYTES).also { i.readFully(it) }
        val prefix = ByteArray(VaultCrypto.PREFIX_BYTES).also { i.readFully(it) }
        index.items += VaultItem(id, section, folder, name, type, size, receivedAt, contactId, chatItemId, flags and 1 != 0, flags and 2 != 0, blob, key, prefix)
      }
      repeat(i.readInt()) { index.autoFiled += i.readLong() }
      return index
    }
  }
}
