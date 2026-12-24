package chat.simplex.common.simplego.dock

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.SimpleGoConnStep
import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.model.SimpleGoMute
import chat.simplex.common.simplego.settings.SgSettingSave
import kotlinx.coroutines.*

/** The backend of a quick function: what a tap on its handle does, and for a switch whether it is on. */
interface QuickHandler {
  fun run()

  fun isOn(): Boolean = false
}

/**
 * The Dock of the open profile root (B34): its assignment as the screen shows it, the backends of the quick
 * functions, and what a tap on a handle, a tile or GO's double tap does. The Dock's screen only calls this;
 * which function sits where comes from the assignment ([DockAssignment]), what it does from the handler
 * registered for its id ([handlers]). A function without a handler has no backend in this build and is
 * not offered. The Android app switches it on; on the desktop it stays off and no Dock is shown.
 */
object SgDock {
  @Volatile
  var enabled = false

  /** The open root's assignment, or null while locked; called off the main thread. */
  @Volatile
  var readAssignment: () -> DockAssignment? = { null }

  /** Stores the assignment in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var writeAssignment: (DockAssignment) -> Boolean = { false }

  /** Whether an App of the activation format is present and enabled on this device. */
  @Volatile
  var appEnabled: (String) -> Boolean = { false }

  /** The backends by function id; set by the app at start, read on the main thread. */
  val handlers: MutableMap<String, QuickHandler> = mutableMapOf()

  /** The open root's assignment, for the screen. */
  val assignment = mutableStateOf(DockPackages.default)

  /** Counts changes of a switch, so that the handles draw its state again. */
  val changes = mutableIntStateOf(0)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  val environment: QuickEnvironment = object : QuickEnvironment {
    override fun backendPresent(id: String): Boolean = handlers.containsKey(id)
    override fun appEnabled(appId: String): Boolean = this@SgDock.appEnabled(appId)
  }

  /** The Dock as it is drawn now. */
  fun slots(): DockSlots = DockSlots(assignment.value, { QuickFunctions.available(it, environment) }, { QuickFunctions.appOff(it, environment) })

  fun isOn(id: String): Boolean = handlers[id]?.isOn() ?: false

  /** Reads the open root's assignment again; called when the main screen appears after an unlock. */
  fun refresh() {
    if (!enabled) return
    scope.launch {
      val a = withContext(Dispatchers.IO) { runCatching { readAssignment() }.getOrNull() } ?: return@launch
      assignment.value = a
      changes.intValue++
    }
  }

  /** Shows [next] at once and stores it in the open root. */
  fun store(next: DockAssignment) {
    val before = assignment.value
    assignment.value = next
    changes.intValue++
    if (!enabled) return
    scope.launch {
      SgSettingSave.store("Dock assignment", { writeAssignment(next) }) {
        if (assignment.value == next) {
          assignment.value = before
          changes.intValue++
        }
      }
    }
  }

  /** A tile of the open panel was tapped: it only chooses what the handle of [side] shows (16.2). */
  fun choose(side: DockSide, slot: Int) {
    if (slots().slot(side, slot) == null) return
    store(assignment.value.withShown(side, slot))
  }

  /** Settings > GO: the function GO's double tap runs. */
  fun setDoubleTap(id: String?) = store(assignment.value.copy(doubleTap = id))

  /** A tap on the closed handle of [side]: runs the function it shows (16.2). */
  fun tapHandle(side: DockSide) {
    val f = slots().shown(side) ?: return
    handlers[f.id]?.run()
    changes.intValue++
  }

  /** GO's double tap: runs what the assignment gives it, never what a handle shows; without a function nothing. */
  fun doubleTapGo() {
    val f = slots().doubleTap() ?: return
    handlers[f.id]?.run()
    changes.intValue++
  }

  /** The backend of Mute ([SimpleGoMute]); the bar says what happened. */
  fun registerMute() {
    handlers[QuickFunctions.MUTE] = object : QuickHandler {
      override fun run() {
        val on = !SimpleGoMute.muted.value
        scope.launch {
          if (SimpleGoMute.set(on)) changes.intValue++
        }
      }

      override fun isOn(): Boolean = SimpleGoMute.muted.value
    }
  }

  /**
   * The backends of the two hints: a tap switches that hint on, or off again (then the hint is None); the
   * choice is part of the assignment. Registered only where the calculator shows the hint.
   */
  fun registerHints() {
    fun hint(id: String, to: CalcHint, on: SimpleGoConnStep) {
      handlers[id] = object : QuickHandler {
        override fun run() {
          val next = assignment.value.hint.toggled(to)
          store(assignment.value.copy(hint = next))
          SimpleGoConnectionStatus.note(if (next == CalcHint.NONE) SimpleGoConnStep.HINT_OFF else on)
        }

        override fun isOn(): Boolean = assignment.value.hint == to
      }
    }
    hint(QuickFunctions.HINT_MEMORY, CalcHint.MEMORY, SimpleGoConnStep.HINT_ON_MEMORY)
    hint(QuickFunctions.HINT_COUNT, CalcHint.COUNT, SimpleGoConnStep.HINT_ON_COUNT)
  }

  /**
   * The backends of Standby, Deactivate and Lock (Standby without a hint): each locks as the app does; while
   * [lockOn] is false (no calculator lock) they only say so (16.2).
   */
  fun registerLocks(lockOn: () -> Boolean, standby: () -> Unit, deactivate: () -> Unit, lock: () -> Unit) {
    fun register(id: String, action: () -> Unit) {
      handlers[id] = object : QuickHandler {
        override fun run() {
          if (lockOn()) action() else SimpleGoConnectionStatus.note(SimpleGoConnStep.LOCK_FIRST)
        }
      }
    }
    register(QuickFunctions.STANDBY, standby)
    register(QuickFunctions.DEACTIVATE, deactivate)
    register(QuickFunctions.LOCK, lock)
  }
}
