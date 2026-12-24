package chat.simplex.common.simplego

import chat.simplex.common.simplego.apps.SgApps
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatItem
import chat.simplex.common.simplego.settings.SgSettingSave
import kotlinx.coroutines.*

/**
 * The seven areas of the Vault in the order of the home grid (B30, Vault8-B: Photos | Videos, Audio |
 * Voice messages, Documents | Files, Notes | free slot). [code] is the store's section code.
 */
enum class VaultArea(val code: Int, val thumbnailsByDefault: Boolean) {
  PHOTOS(0, true),
  VIDEOS(1, true),
  AUDIO(5, false),
  VOICE(4, false),
  DOCUMENTS(6, false),
  FILES(3, false),
  NOTES(2, false);

  companion object {
    fun of(code: Int): VaultArea? = entries.firstOrNull { it.code == code }
  }
}

/** What an item holds. [code] is the store's item type code. */
enum class VaultKind(val code: Int) {
  PICTURE(0), VIDEO(1), VOICE(2), FILE(3), NOTE(4), AUDIO(5), DOCUMENT(6);

  companion object {
    fun of(code: Int): VaultKind = entries.firstOrNull { it.code == code } ?: FILE
  }
}

/** The metadata mark of an item (the shield): not read (or not readable), clean, metadata, a location. */
enum class VaultMarkKind { UNKNOWN, CLEAN, META, LOCATION;
  companion object {
    fun of(code: Int): VaultMarkKind = entries.getOrNull(code) ?: UNKNOWN
  }
}

/** The kinds of details a file can carry; [bit] as stored by the Vault. The values are never stored. */
enum class VaultMetaKind(val bit: Int) {
  LOCATION(0), DATE(1), CAMERA(2), SERIAL(3), SOFTWARE(4), AUTHOR(5), COPYRIGHT(6), COMMENT(7),
  TITLE(8), THUMBNAIL(9), XMP(10), IPTC(11), MAKER_NOTES(12), PROPERTIES(13), TAGS(14),
  /** GPS fields present but all zero (blanked by the system): metadata, not a location. */
  LOCATION_REMOVED(15);

  companion object {
    fun of(bits: Int): List<VaultMetaKind> = entries.filter { bits and (1 shl it.bit) != 0 }
  }
}

/** An item of the Vault as the screens see it (no key, no blob name). */
data class VaultEntry(
  val id: Long,
  val area: VaultArea,
  val folder: Long?,
  val name: String,
  val kind: VaultKind,
  val size: Long,
  val receivedAt: Long,
  val contactId: Long?,
  val disappearing: Boolean,
  val mark: VaultMarkKind,
  val metaKinds: Int,
  /** A copy of a chat attachment. */
  val fromChat: Boolean,
)

/** A folder; [fromContact] for the folder the automatic filing made for a contact; [count] its items, nested ones included. */
data class VaultFolderEntry(val id: Long, val area: VaultArea, val parent: Long?, val name: String, val fromContact: Boolean, val count: Int)

data class VaultListing(val folders: List<VaultFolderEntry>, val items: List<VaultEntry>)

/** The Vault home: counts per area, the items that show a location, the newest items. */
data class VaultHome(val counts: Map<VaultArea, Int>, val located: List<VaultEntry>, val recent: List<VaultEntry>)

/** One detail found in a file, for the screen only. */
data class VaultMetaField(val kind: VaultMetaKind, val value: String)

/** The metadata of a file as read now, for the file page; [cleanable]: "Remove metadata" can remove it. */
data class VaultMetadata(val format: String, val readable: Boolean, val fields: List<VaultMetaField>, val cleanable: Boolean, val orientation: Int?)

enum class VaultCleanOutcome { CLEANED, NOTHING, NOT_POSSIBLE }

/** Where the copy of a chat attachment is: "In the vault: Photos / Anna". [folderName] null: the top of the area. */
data class VaultPlace(val itemId: Long, val area: VaultArea, val folderName: String?)

/**
 * The Vault of the open profile root for the screens (B30). The Android app sets [SimpleGoVault.backend];
 * the desktop sets none and shows nothing of it. Every call reads or writes files: never on the main
 * thread (the screens use [SimpleGoVault.io]).
 */
interface SimpleGoVaultBackend {
  val isOpen: Boolean
  fun home(): VaultHome
  fun list(area: VaultArea, folder: Long?): VaultListing
  fun entry(id: Long): VaultEntry?
  fun folder(id: Long): VaultFolderEntry?
  /** Every folder of [area], for the folder picker. */
  fun folders(area: VaultArea): List<VaultFolderEntry>
  fun mkdir(area: VaultArea, parent: Long?, name: String): Long
  fun rename(id: Long, name: String)
  /** Into [target] (null: the top of [area]); another area is refused by the store. */
  fun move(id: Long, target: Long?, area: VaultArea)
  fun copy(id: Long, target: Long?, area: VaultArea): Long
  /** Deletes the item, or the folder with everything in it. */
  fun delete(id: Long)
  /** The metadata, read in memory now (the mark is updated); null if the item is too large to read in memory. */
  fun metadata(id: Long): VaultMetadata?
  fun clean(id: Long): VaultCleanOutcome
  /** True for a grid, false for a list, null for the area's default. */
  fun gridView(area: VaultArea): Boolean?
  fun setGridView(area: VaultArea, grid: Boolean)
  fun noteText(id: Long): String?
  fun createNote(folder: Long?, name: String, text: String): Long
  fun editNote(id: Long, text: String)
  /** A picture of the item no larger than [maxPx] on its longer side (pictures, a frame of a video), decoded in memory. */
  fun picture(id: Long, maxPx: Int): ImageBitmap?
  /** The text of a plain text document, read in memory; null if it is not text or too large. */
  fun text(id: Long): String?
  /** True if the item can be played (a video or sound), from memory or a decrypting reader. */
  fun playable(id: Long): Boolean
  /** The player of a video or sound, playing from memory or a decrypting reader, never from a decrypted file. */
  @Composable
  fun Player(id: Long, video: Boolean, modifier: Modifier)
  /** Where the copy of chat item [chatItemId] is; null if it has none. */
  fun place(chatItemId: Long): VaultPlace?
  /** The area suggested for saving the attachment of [item] by hand; null if it cannot be saved (not on this device, stored plain). */
  fun suggestedArea(chat: ChatInfo, item: ChatItem): VaultArea?
  /** Saves the attachment of [item] by hand into [folder] of [area]; returns the new item's id. */
  fun saveFromChat(chat: ChatInfo, item: ChatItem, area: VaultArea, folder: Long?): Long
}

/**
 * The Vault for the screens. [changes] counts every change, so a screen reloads; [open] asks the chat
 * list to show the Vault (and an item or area in it).
 */
object SimpleGoVault {
  @Volatile
  var backend: SimpleGoVaultBackend? = null

  /** The Vault App is there and on (B35). Off, the screens show nothing of it; its data and the filing stay. */
  val enabled: Boolean get() = backend != null && SgApps.isOn(SgApps.VAULT)

  /** Raised after every change of the Vault (by the screens or the automatic filing). */
  val changes = mutableStateOf(0)

  /** A request to show the Vault at an item ([VaultOpenRequest]); the chat list takes it. */
  val openRequest = mutableStateOf<VaultOpenRequest?>(null)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  fun changed() {
    scope.launch { changes.value++ }
  }

  /** Counts the closings of the Vault (hard lock, erase, a change of root): the screens start over. */
  val closings = mutableStateOf(0)

  fun closed() {
    scope.launch {
      closings.value++
      changes.value++
      openRequest.value = null
    }
  }

  /** Runs [block] on the IO threads and returns its result, or null if it failed or the Vault is closed. */
  suspend fun <T> io(block: SimpleGoVaultBackend.() -> T): T? {
    val b = backend ?: return null
    return withContext(Dispatchers.IO) { runCatching { b.block() }.getOrNull() }
  }

  /** As [io], and [changed] afterwards; the error's message if it failed. */
  suspend fun <T> change(block: SimpleGoVaultBackend.() -> T): Result<T> {
    val b = backend ?: return Result.failure(IllegalStateException("closed"))
    val r = withContext(Dispatchers.IO) { runCatching { b.block() } }
    changes.value++
    return r
  }
}

/** Show the Vault at [itemId] (its file page) or at [area] / [folder]. */
data class VaultOpenRequest(val itemId: Long? = null, val area: VaultArea? = null, val folder: Long? = null)

/**
 * The switches of the open profile root for the chat list and the settings (B30): "Remove metadata from
 * received files" (off by default) and "Contacts sorted by" (by the last message by default, or by name).
 * The Android app sets the hooks; on the desktop they stay off and nothing is shown.
 */
object SimpleGoRootSwitches {
  @Volatile
  var enabled = false

  @Volatile
  var readMetaClean: () -> Boolean = { false }

  @Volatile
  var writeMetaClean: (Boolean) -> Boolean = { false }

  @Volatile
  var readContactsByName: () -> Boolean = { false }

  @Volatile
  var writeContactsByName: (Boolean) -> Boolean = { false }

  val metaClean = mutableStateOf(false)
  val contactsByName = mutableStateOf(false)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /** Reads both values of the open root again (the settings appear, the chat list opens after an unlock). */
  fun refresh() {
    if (!enabled) return
    scope.launch {
      metaClean.value = withContext(Dispatchers.IO) { runCatching { readMetaClean() }.getOrDefault(false) }
      contactsByName.value = withContext(Dispatchers.IO) { runCatching { readContactsByName() }.getOrDefault(false) }
    }
  }

  fun setMetaClean(on: Boolean) {
    if (!enabled) return
    scope.launch {
      if (SgSettingSave.store("remove metadata", { writeMetaClean(on) })) metaClean.value = on
    }
  }

  fun setContactsByName(on: Boolean) {
    if (!enabled) return
    scope.launch {
      if (SgSettingSave.store("contact sorting", { writeContactsByName(on) })) contactsByName.value = on
    }
  }
}
