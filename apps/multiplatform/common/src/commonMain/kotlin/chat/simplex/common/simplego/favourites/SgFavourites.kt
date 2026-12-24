package chat.simplex.common.simplego.favourites

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.Chat
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.GroupMemberStatus
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.VaultArea
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.settings.SgSettingSave
import chat.simplex.common.views.usersettings.SgSettingsPages
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.*

/**
 * What an entry of the favourites bar leads to (B35c): a kind and an id, never a name, a picture or a path. The
 * entry is only a link: what stands behind it is looked up when the bar is drawn ([SgFavourites]).
 */
sealed class FavTarget {
  /** The private conversations with nothing above them. */
  object Chats : FavTarget()

  /** The Apps page. */
  object Apps : FavTarget()

  data class App(val id: String) : FavTarget()

  data class Contact(val id: Long) : FavTarget()

  data class Group(val id: Long) : FavTarget()

  /** An area of the Vault, by its code in the store ([VaultArea.code]). */
  data class Area(val code: Int) : FavTarget()

  /** A settings page, by its fixed id (B36, `SgSettingsPages`); one this build does not know is kept and not shown. */
  data class Settings(val id: String) : FavTarget()

  /** An entry this build does not know: it is kept where it is and not shown. */
  data class Unknown(val kind: Int, val data: List<Byte>) : FavTarget()

  /** The id of the conversation in the core's list, for an entry that is one. */
  val chatId: String?
    get() = when (this) {
      is Contact -> "@$id"
      is Group -> "#$id"
      else -> null
    }

  /** One of its kind in a bar: for the list on screen. */
  val key: String
    get() = when (this) {
      Chats -> "chats"
      Apps -> "apps"
      is App -> "app:$id"
      is Contact -> "contact:$id"
      is Group -> "group:$id"
      is Area -> "area:$code"
      is Settings -> "settings:$id"
      is Unknown -> "unknown:$kind:${data.hashCode()}"
    }
}

/**
 * The favourites of one chat profile (a user of the core): whether the bar is [on], whether the conversations
 * marked in SimpleX were [taken] over, and the entries in their order. Every change makes a new one; an entry never
 * appears twice.
 */
data class Favourites(val on: Boolean = true, val taken: Boolean = false, val entries: List<FavTarget> = emptyList()) {
  operator fun contains(t: FavTarget): Boolean = t in entries

  /** [t] at the end, or this one if it is in already. */
  fun with(t: FavTarget): Favourites = if (t in entries) this else copy(entries = entries + t)

  fun without(t: FavTarget): Favourites = if (t in entries) copy(entries = entries - t) else this

  /**
   * The entry shown at [from] goes to [to], both counted among the entries that [shown] lets through. The others
   * (an App that is off, what this build does not know) keep their places.
   */
  fun moved(from: Int, to: Int, shown: (FavTarget) -> Boolean): Favourites {
    val visible = entries.filter(shown)
    if (from !in visible.indices || to !in visible.indices || from == to) return this
    val next = visible.toMutableList().apply { add(to, removeAt(from)) }.iterator()
    return copy(entries = entries.map { if (shown(it)) next.next() else it })
  }

  /** The App [id] was removed: its own entry goes and those of what it held, for good. */
  fun withoutApp(id: String): Favourites = keeping {
    when (it) {
      is FavTarget.App -> it.id != id
      is FavTarget.Settings -> SgSettingsPages.byId(it.id)?.app != id
      is FavTarget.Group -> id != SgApps.GROUPS
      is FavTarget.Area -> id != SgApps.VAULT
      else -> true
    }
  }

  /** Only the conversations that [exists] knows (ids of the core's list); everything else stays. */
  fun withChats(exists: (String) -> Boolean): Favourites = keeping { it.chatId?.let(exists) ?: true }

  /** The conversations marked as favourites in SimpleX, at the end and only once per chat profile. */
  fun takenOver(marked: List<FavTarget>): Favourites =
    if (taken) this else marked.fold(this) { f, t -> f.with(t) }.copy(taken = true)

  private fun keeping(keep: (FavTarget) -> Boolean): Favourites =
    if (entries.all(keep)) this else copy(entries = entries.filter(keep))

  companion object {
    /** A chat profile without favourites of its own: Chats, Vault and Apps, an App only while it is on. */
    fun first(isOn: (String) -> Boolean): Favourites =
      Favourites(entries = listOf(FavTarget.Chats, FavTarget.App(SgApps.VAULT), FavTarget.Apps).filter { it !is FavTarget.App || isOn(it.id) })
  }
}

/**
 * The favourites of one profile root: a part for every chat profile in it, by the id of its user. A chat profile
 * without a part has not started yet. A part goes only when its chat profile is deleted, never because a list of
 * chat profiles does not name it: a hidden one is missing there.
 */
data class FavouritesOfRoot(val parts: Map<Long, Favourites> = emptyMap()) {
  fun with(user: Long, f: Favourites): FavouritesOfRoot = if (parts[user] == f) this else copy(parts = parts + (user to f))

  fun without(user: Long): FavouritesOfRoot = if (user in parts) copy(parts = parts - user) else this

  /** The Apps belong to the whole root: a removed one leaves the bar of every chat profile. */
  fun withoutApp(id: String): FavouritesOfRoot = copy(parts = parts.mapValues { it.value.withoutApp(id) })
}

/**
 * The favourites of a root as bytes, for its sealed file: version, the number of parts, then per part the user, the
 * length of the rest, the switches, the number of entries, and per entry its kind, the length of its id and the id.
 * The length lets a later build add kinds without changing the file: 7 a settings page (B36), 8 a Space, 9 a folder and
 * 10 a file of the Vault, 11 a folder of the bar with its entries inside. A build that does not know a kind keeps
 * the entry as it is. The size never says how many chat profiles or entries there are.
 */
object FavouritesCode {
  /** The size of the content in the file, whatever it holds. */
  const val BYTES = 32768

  private const val VERSION: Byte = 1
  private const val HEAD = 3
  private const val PART_HEAD = 10
  private const val PART_START = 3
  private const val ENTRY_HEAD = 3

  /** The most one chat profile takes, so that eight of them always fit: hundreds of entries each. */
  const val PART_BYTES = (BYTES - HEAD) / 8

  private const val OFF = 1
  private const val TAKEN = 2

  private const val CHATS = 1
  private const val APPS = 2
  private const val APP = 3
  private const val CONTACT = 4
  private const val GROUP = 5
  private const val AREA = 6
  private const val SETTINGS = 7

  /** The content of the file, or null if the favourites do not fit: nothing is cut. */
  fun encode(f: FavouritesOfRoot): ByteArray? {
    val parts = f.parts.mapValues { encode(it.value) ?: return null }
    if (HEAD + parts.values.sumOf { PART_HEAD + it.size } > BYTES) return null
    val out = ByteArray(BYTES)
    out[0] = VERSION
    out.putShort(1, parts.size)
    var p = HEAD
    for ((user, part) in parts) {
      long(user).copyInto(out, p)
      out.putShort(p + 8, part.size)
      part.copyInto(out, p + PART_HEAD)
      p += PART_HEAD + part.size
    }
    return out
  }

  private fun encode(f: Favourites): ByteArray? {
    val entries = f.entries.map { it.code() }
    val size = PART_START + entries.sumOf { ENTRY_HEAD + it.second.size }
    if (PART_HEAD + size > PART_BYTES) return null
    val out = ByteArray(size)
    out[0] = ((if (f.on) 0 else OFF) or (if (f.taken) TAKEN else 0)).toByte()
    out.putShort(1, entries.size)
    var p = PART_START
    for ((kind, id) in entries) {
      out[p] = kind.toByte()
      out.putShort(p + 1, id.size)
      id.copyInto(out, p + ENTRY_HEAD)
      p += ENTRY_HEAD + id.size
    }
    return out
  }

  /** The favourites in [bytes], or null if they are not of this form (damaged, or none stored yet). */
  fun decode(bytes: ByteArray): FavouritesOfRoot? {
    if (bytes.size != BYTES || bytes[0] != VERSION) return null
    val parts = LinkedHashMap<Long, Favourites>()
    var p = HEAD
    repeat(bytes.short(1)) {
      if (p + PART_HEAD > bytes.size) return null
      val size = bytes.short(p + 8)
      if (p + PART_HEAD + size > bytes.size) return null
      parts[long(bytes.copyOfRange(p, p + 8))] = decodePart(bytes.copyOfRange(p + PART_HEAD, p + PART_HEAD + size)) ?: return null
      p += PART_HEAD + size
    }
    return FavouritesOfRoot(parts)
  }

  private fun decodePart(bytes: ByteArray): Favourites? {
    if (bytes.size < PART_START) return null
    val entries = LinkedHashSet<FavTarget>()
    var p = PART_START
    repeat(bytes.short(1)) {
      if (p + ENTRY_HEAD > bytes.size) return null
      val size = bytes.short(p + 1)
      if (p + ENTRY_HEAD + size > bytes.size) return null
      entries += target(bytes[p].toInt() and 0xff, bytes.copyOfRange(p + ENTRY_HEAD, p + ENTRY_HEAD + size))
      p += ENTRY_HEAD + size
    }
    val switches = bytes[0].toInt()
    return Favourites(on = switches and OFF == 0, taken = switches and TAKEN != 0, entries = entries.toList())
  }

  private fun FavTarget.code(): Pair<Int, ByteArray> = when (this) {
    FavTarget.Chats -> CHATS to ByteArray(0)
    FavTarget.Apps -> APPS to ByteArray(0)
    is FavTarget.App -> APP to id.encodeToByteArray()
    is FavTarget.Contact -> CONTACT to long(id)
    is FavTarget.Group -> GROUP to long(id)
    is FavTarget.Area -> AREA to byteArrayOf(code.toByte())
    is FavTarget.Settings -> SETTINGS to id.encodeToByteArray()
    is FavTarget.Unknown -> kind to data.toByteArray()
  }

  private fun target(kind: Int, id: ByteArray): FavTarget = when {
    kind == CHATS && id.isEmpty() -> FavTarget.Chats
    kind == APPS && id.isEmpty() -> FavTarget.Apps
    kind == APP && id.isNotEmpty() -> FavTarget.App(id.decodeToString())
    kind == CONTACT && id.size == 8 -> FavTarget.Contact(long(id))
    kind == GROUP && id.size == 8 -> FavTarget.Group(long(id))
    kind == AREA && id.size == 1 -> FavTarget.Area(id[0].toInt() and 0xff)
    kind == SETTINGS && id.isNotEmpty() -> FavTarget.Settings(id.decodeToString())
    else -> FavTarget.Unknown(kind, id.toList())
  }

  private fun long(v: Long): ByteArray = ByteArray(8) { i -> (v shr (56 - 8 * i)).toByte() }

  private fun long(b: ByteArray): Long = b.fold(0L) { v, x -> (v shl 8) or (x.toLong() and 0xff) }

  private fun ByteArray.short(at: Int): Int = ((this[at].toInt() and 0xff) shl 8) or (this[at + 1].toInt() and 0xff)

  private fun ByteArray.putShort(at: Int, v: Int) {
    this[at] = (v shr 8).toByte()
    this[at + 1] = v.toByte()
  }
}

/**
 * The favourites for the screens (B35c): the parts of the open profile root, of which the one of the current chat
 * profile counts. They are read when the messenger is unlocked, before its list is drawn ([load]), and nothing of
 * them stays in memory after a lock ([forget]). The Android app sets the backend; on the desktop it stays off and
 * nothing of the bar is shown.
 */
object SgFavourites {
  @Volatile
  var enabled = false

  /** The favourites stored in the open root, none if it has none yet; null while locked. */
  @Volatile
  var read: () -> FavouritesOfRoot? = { null }

  /** Stores the favourites in the open root; true if they were stored. Called off the main thread. */
  @Volatile
  var write: (FavouritesOfRoot) -> Boolean = { false }

  /** The current chat profile, null while none is known. */
  internal var user: () -> Long? = { chatModel.currentUser.value?.userId }

  /** The open root's favourites, null while locked. */
  private val root = mutableStateOf<FavouritesOfRoot?>(null)

  /** The chat profile whose conversations the core has given: before that an entry cannot find its conversation. */
  private val chatsOf = mutableStateOf<Long?>(null)

  /** The conversations the core gave last. */
  private var lastIds: Set<String> = emptySet()

  /** The entry that was added last: the bar scrolls to it and takes it out of here. */
  val added = mutableStateOf<FavTarget?>(null)

  /** One sentence for the main screen to show, once. */
  val notice = mutableStateOf<StringResource?>(null)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /** One write after the other, in the order of the changes. */
  @OptIn(ExperimentalCoroutinesApi::class)
  private val writer = Dispatchers.IO.limitedParallelism(1)

  /** Which Apps are on is known: without it there are no first entries. */
  private val appsKnown: Boolean get() = !SgApps.enabled || SgApps.known

  /**
   * The favourites of the current chat profile, its first ones where it has none yet. They follow
   * [chatModel]'s current user at once, so the bar of one chat profile is gone when the next one is there. Null
   * while locked and while nothing is known yet.
   */
  fun current(): Favourites? {
    val r = root.value ?: return null
    return r.parts[user() ?: return null] ?: if (appsKnown) Favourites.first(SgApps::isOn) else null
  }

  /** The messenger was unlocked: called before anything of it is drawn. */
  fun load() {
    if (!enabled) return
    open(try {
      read()
    } catch (e: Exception) {
      Log.e(TAG, "SgFavourites: not read: ${e::class.simpleName}")
      null
    })
    settle()
  }

  internal fun open(stored: FavouritesOfRoot?) {
    root.value = stored
  }

  /** The messenger was locked. */
  fun forget() {
    root.value = null
    added.value = null
    notice.value = null
  }

  /** The core has read the conversations of the current chat profile ([chatModel]). */
  fun chatsLoaded() {
    val u = user()
    val ids = chatModel.chats.value.mapTo(HashSet()) { it.id }
    if (chatsOf.value != u) {
      // An id belongs to one chat profile of the root: with one of the profile before, this is still its list
      if (lastIds.any { it in ids }) return
      added.value = null
      chatsOf.value = u
    }
    lastIds = ids
    settle()
  }

  /** The core leaves its root: its conversations say nothing about the next one. */
  fun chatsGone() {
    chatsOf.value = null
    lastIds = emptySet()
  }

  /** A conversation was deleted: its entry goes along. */
  fun chatRemoved(chatId: String) = change { f -> f.withChats { it != chatId } }

  /** The App [id] was removed (not only switched off). */
  fun appRemoved(id: String) {
    store((root.value ?: return).withoutApp(id))
  }

  /** The chat profile [user] was deleted, and its part with it. */
  fun userDeleted(user: Long) {
    store((root.value ?: return).without(user))
  }

  private fun settle() {
    val r = root.value ?: return
    val u = user() ?: return
    if (!enabled || chatsOf.value != u || !appsKnown) return
    val gone = SgApps.all.map { it.id }.filter { SgApps.canSwitch(it) && SgApps.state(it) == SgAppState.ABSENT }
    val next = settled(current() ?: return, chatModel.chats.value.toList())
    store(gone.fold(r.with(u, next)) { a, id -> a.withoutApp(id) })
  }

  /**
   * What happened to the conversations of a chat profile while the messenger was locked, and once the ones marked in
   * SimpleX: an entry whose conversation is not in [chats] leaves the bar. A list the core could not read says nothing.
   */
  internal fun settled(before: Favourites, chats: List<Chat>): Favourites {
    val next = before.takenOver(marked(chats))
    if (chats.isEmpty() || chats.any { it.chatInfo is ChatInfo.InvalidJSON }) return next
    val there = chats.filter { !it.chatInfo.chatDeleted }.map { it.id }.toSet()
    return next.withChats { it in there }
  }

  /** [t] goes to the end of the bar; false if there is no room for it. */
  fun add(t: FavTarget): Boolean {
    val r = root.value ?: return false
    val u = user() ?: return false
    val next = r.with(u, (current() ?: return false).with(t))
    if (FavouritesCode.encode(next) == null) return false
    store(next)
    added.value = t
    return true
  }

  fun remove(t: FavTarget) = change { it.without(t) }

  /** The entry shown at [from] goes to [to] among those on screen. */
  fun move(from: Int, to: Int) = change { it.moved(from, to, shows()) }

  /** Settings > APPEARANCE. */
  fun setOn(on: Boolean) = change { it.copy(on = on) }

  /** Changes the part of the current chat profile. */
  private fun change(f: (Favourites) -> Favourites) {
    val r = root.value ?: return
    val before = current() ?: return
    val next = f(before)
    if (next != before) store(r.with(user() ?: return, next))
  }

  private fun store(next: FavouritesOfRoot) {
    val before = root.value
    if (next == before) return
    root.value = next
    if (!enabled) return
    scope.launch {
      val stored = withContext(writer) { runCatching { write(next) }.getOrDefault(false) }
      // The bar shows what is in force
      if (!stored) SgSettingSave.refused("favourites") { if (root.value == next) root.value = before }
    }
  }

  /**
   * The bar is part of the list: it is on in the current chat profile. Until that is known the list takes the place
   * it will have if every stored part says the same.
   */
  fun barOn(): Boolean {
    if (!enabled) return false
    val r = root.value ?: return true
    return user()?.let { r.parts[it]?.on ?: true } ?: (r.parts.isEmpty() || r.parts.values.any { it.on })
  }

  /** The bar is on and can be changed: the menus offer to add and to remove. */
  fun offered(): Boolean = enabled && current()?.on == true

  /** What the bar shows now, in its order. Nothing before the Apps and the conversations of the chat profile are known. */
  fun shown(): List<FavTarget> =
    if (!appsKnown || user() == null || chatsOf.value != user()) emptyList() else current()?.entries?.filter(shows()).orEmpty()

  private fun shows(): (FavTarget) -> Boolean {
    val there = chatModel.chats.value.filter { !it.chatInfo.chatDeleted }.mapTo(HashSet()) { it.id }
    return { shows(it, SgApps::isOn, there::contains) }
  }

  /** An App that is off takes its own entry and those of what it holds off the bar, until it is on again. */
  internal fun shows(t: FavTarget, isOn: (String) -> Boolean, hasChat: (String) -> Boolean): Boolean = when (t) {
    FavTarget.Chats, FavTarget.Apps -> true
    is FavTarget.App -> isOn(t.id)
    is FavTarget.Contact -> hasChat("@${t.id}")
    is FavTarget.Group -> isOn(SgApps.GROUPS) && hasChat("#${t.id}")
    is FavTarget.Area -> isOn(SgApps.VAULT) && VaultArea.of(t.code) != null
    // The settings of an App follow their App, as every entry of an App does
    is FavTarget.Settings -> SgSettingsPages.byId(t.id)?.let { it.available() && (it.app == null || isOn(it.app)) } ?: false
    is FavTarget.Unknown -> false
  }

  /** The entry whose view is on screen, whether or not it is in the bar. */
  fun active(place: SgPlace): FavTarget? = when (val s = place.page ?: place.main) {
    SgSection.MESSAGES -> FavTarget.Chats
    SgSection.APPS -> FavTarget.Apps
    else -> SgApps.of(s)?.let { FavTarget.App(it.id) }
  }

  /** The entry of a conversation, or null for one that cannot be added: a request, an open invitation, the notes. */
  fun of(chat: ChatInfo): FavTarget? = when (chat) {
    is ChatInfo.Direct -> if (chat.contact.nextAcceptContactRequest || chat.contactCard) null else FavTarget.Contact(chat.contact.contactId)
    is ChatInfo.Group -> when (chat.groupInfo.membership.memberStatus) {
      GroupMemberStatus.MemInvited, GroupMemberStatus.MemAccepted -> null
      else -> FavTarget.Group(chat.groupInfo.groupId)
    }
    else -> null
  }

  /** The conversations marked as favourites in SimpleX, in the order of the list. */
  internal fun marked(chats: List<Chat>): List<FavTarget> =
    chats.filter { it.chatInfo.chatSettings?.favorite == true && !it.chatInfo.chatDeleted }.mapNotNull { of(it.chatInfo) }

  /** The badge of an entry: the number up to 99, an empty one for a conversation marked as unread, or none. */
  fun badge(unread: Int, marked: Boolean): String? = when {
    unread > 99 -> "99+"
    unread > 0 -> "$unread"
    marked -> ""
    else -> null
  }
}
