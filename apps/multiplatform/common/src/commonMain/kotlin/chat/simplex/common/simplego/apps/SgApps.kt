package chat.simplex.common.simplego.apps

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.ui.theme.SimpleGoDesignIcons
import chat.simplex.common.ui.theme.SimpleGoIcon
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.*

/**
 * The state of an App (activation format 14.13): not on this phone, there but switched off, in use, or in use
 * and not to be switched off.
 */
enum class SgAppState { ABSENT, INSTALLED, ACTIVE, REQUIRED;
  /** The App is in use: its tile, its functions and its settings show. */
  val on: Boolean get() = this == ACTIVE || this == REQUIRED
}

/**
 * One App of the messenger. [carried]: this build has it; [initial]: its state where the user has chosen
 * nothing; [section]: the view it opens, or null for an App without one (then its settings open).
 */
class SgApp(
  val id: String,
  val name: StringResource,
  val icon: SimpleGoIcon,
  val initial: SgAppState,
  val section: SgSection? = null,
  val carried: Boolean = true,
)

/**
 * What the open root says about the Apps: the [states] the user chose, the [order] of the Apps page (ids, may be
 * incomplete) and the Apps whose removal is not finished yet ([removing]).
 */
data class SgAppsRecord(val states: Map<String, SgAppState> = emptyMap(), val order: List<String> = emptyList(), val removing: Set<String> = emptySet())

/**
 * The registry of the Apps (B35): the one place that says which Apps this build has and in which state each of
 * them is. The section row, the Apps page, the Dock's quick functions, the group functions and the settings read
 * it from here. What the user switched is part of the open profile root's sealed record. It is read when the
 * core starts on a root, before anything of that root can arrive ([load]), and stays while the core runs, in
 * Standby too: an App that is off announces nothing there either. It goes when the root closes ([reset]).
 */
object SgApps {
  const val INCOGNITO = "simplego.incognito"
  const val TOR = "simplego.tor"
  const val GROUPS = "simplego.groups"
  const val VAULT = "simplego.vault"
  const val CHANNELS = "simplego.channels"
  const val SPACES = "simplego.spaces"

  /**
   * Every App the messenger knows, in the order of the bar. Incognito and Tor are required: today's activation
   * format has no word about Apps, every activated phone is a calculator phone, and Tor only is the one network
   * mode with a backend. Channels is not in this build, and Spaces are not yet (B40): neither has a tile, a view
   * or an entry.
   */
  val all: List<SgApp> = listOf(
    SgApp(GROUPS, MR.strings.sx_home_groups, SimpleGoDesignIcons.Groups, SgAppState.ACTIVE, SgSection.GROUPS),
    SgApp(VAULT, MR.strings.sx_vault, SimpleGoDesignIcons.Vault, SgAppState.ACTIVE, SgSection.VAULT),
    SgApp(CHANNELS, MR.strings.sx_home_channels, SimpleGoDesignIcons.Channels, SgAppState.ABSENT, SgSection.CHANNELS, carried = false),
    SgApp(SPACES, MR.strings.sx_home_spaces, SimpleGoDesignIcons.Layers, SgAppState.ABSENT, SgSection.SPACES, carried = false),
    SgApp(INCOGNITO, MR.strings.sx_app_incognito, SimpleGoDesignIcons.Incognito, SgAppState.REQUIRED),
    SgApp(TOR, MR.strings.sx_app_tor, SimpleGoDesignIcons.Globe, SgAppState.REQUIRED),
  )

  private val byId = all.associateBy { it.id }

  fun byId(id: String): SgApp? = byId[id]

  /** The App behind a section of the messenger; Messages and Apps belong to the messenger itself. */
  fun of(section: SgSection): SgApp? = all.firstOrNull { it.section == section }

  /** The record of the open root; null while locked. Called off the main thread. */
  @Volatile
  var read: () -> SgAppsRecord? = { null }

  /** Stores the state of one App in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var write: (String, SgAppState) -> Boolean = { _, _ -> false }

  /** Stores the order of the Apps page in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var writeOrder: (List<String>) -> Boolean = { false }

  /** The App with this id is off from now on, stored: what it announced goes. Called on the main thread. */
  @Volatile
  var switchedOff: (String) -> Unit = { }

  /** The App with this id was removed, stored: what led to it goes for good. Called on the main thread. */
  @Volatile
  var removed: (String) -> Unit = { }

  /** The bytes an App keeps on this phone, or null if they cannot be told apart. Called off the main thread. */
  @Volatile
  var storage: (String) -> Long? = { null }

  @Volatile
  var enabled = false

  /** The record of the root the core runs on, null while none is known. */
  private val record = mutableStateOf<SgAppsRecord?>(null)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  fun state(id: String): SgAppState = state(byId[id], record.value?.states?.get(id))

  /** The state of [app] with the user's [choice]: a choice counts only for an App that can be switched. */
  internal fun state(app: SgApp?, choice: SgAppState?): SgAppState = when {
    app == null || !app.carried -> SgAppState.ABSENT
    app.initial == SgAppState.REQUIRED || choice == null || choice == SgAppState.REQUIRED -> app.initial
    else -> choice
  }

  fun isOn(id: String): Boolean = state(id).on

  /** The open root's record is here: [isOn] is what the user chose. */
  val known: Boolean get() = record.value != null

  /** The App is on and the open root says so: for what must not happen while nothing is known yet. */
  fun isKnownOn(id: String): Boolean = enabled && record.value != null && isOn(id)

  /** The App can be switched off, on and removed. */
  fun canSwitch(id: String): Boolean = byId[id]?.let { it.carried && it.initial != SgAppState.REQUIRED } ?: false

  /** [id] was removed, and what it keeps is not all gone yet: it stays away and cannot be switched on before that. */
  fun isRemoving(id: String): Boolean = id in record.value?.removing.orEmpty()

  /** The removal of [id] is done: it can be switched on again, and then starts with nothing. */
  fun removalFinished(id: String) {
    record.value = record.value?.let { it.copy(removing = it.removing - id) }
  }

  /** The Apps of the Apps page in the user's order: everything on this phone, in use or not. */
  fun installed(): List<SgApp> = inOrder(all, record.value?.order.orEmpty()).filter { state(it.id) != SgAppState.ABSENT }

  /** [apps] with those of [order] first; an App the order does not know keeps its place after them. */
  internal fun inOrder(apps: List<SgApp>, order: List<String>): List<SgApp> =
    apps.sortedBy { app -> order.indexOf(app.id).let { if (it < 0) order.size else it } }

  /** Puts [id] first on the Apps page and stores the order. */
  fun putFirst(id: String) {
    if (byId[id]?.carried != true) return
    val before = record.value ?: SgAppsRecord()
    val order = listOf(id) + inOrder(all, before.order).filter { it.carried && it.id != id }.map { it.id }
    record.value = before.copy(order = order)
    if (!enabled) return
    scope.launch {
      val stored = withContext(Dispatchers.IO) { runCatching { writeOrder(order) }.getOrDefault(false) }
      if (!stored) {
        Log.e(TAG, "SgApps: the order could not be stored")
        record.value = record.value?.copy(order = before.order)
      }
    }
  }

  /** The Apps of Settings > Apps: everything this build carries, a removed App too, so that it can come back. */
  fun carried(): List<SgApp> = all.filter { it.carried }

  /** Whether the tile of [section] is in the section row: a tile without an App always, the tile of an App while it is on. */
  fun showsTile(section: SgSection): Boolean = of(section)?.let { isOn(it.id) } ?: true

  /** Switches [id] to [state] at once and stores it; a required App and one that is not in this build stay as they are. */
  fun set(id: String, state: SgAppState) {
    if (!canSwitch(id) || state == SgAppState.REQUIRED || isRemoving(id)) return
    val before = record.value ?: SgAppsRecord()
    // Leaving the groups takes a connection: the only removal that is not done at once
    val removing = enabled && id == GROUPS && state == SgAppState.ABSENT
    record.value = before.copy(states = before.states + (id to state), removing = if (removing) before.removing + id else before.removing)
    if (!state.on) byId[id]?.section?.let(SgHome::leave)
    if (!enabled) return
    scope.launch {
      val stored = withContext(Dispatchers.IO) { runCatching { write(id, state) }.getOrDefault(false) }
      if (!stored) {
        // The switch shows what is in force
        Log.e(TAG, "SgApps: the state could not be stored")
        record.value = record.value?.copy(states = before.states, removing = before.removing)
      } else if (!state.on) {
        switchedOff(id)
        if (state == SgAppState.ABSENT) removed(id)
      }
    }
  }

  /** The core is about to run on a root with this record. */
  fun load(root: SgAppsRecord) {
    record.value = root
  }

  /** Reads the open root's record again; called when the main screen appears after an unlock. */
  fun refresh() {
    if (!enabled) return
    scope.launch { record.value = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() } ?: return@launch }
  }

  /** The root closed: nothing of it stays in memory. */
  fun reset() {
    record.value = null
  }
}
