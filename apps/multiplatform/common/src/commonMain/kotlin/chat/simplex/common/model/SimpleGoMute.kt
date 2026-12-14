package chat.simplex.common.model

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Mute (B34, Phone handover 14.3): the messenger goes offline. The core's agent is stopped (`/_stop`,
 * which closes every relay connection), so nothing is received and nothing is sent, in the open
 * messenger and in Standby, until Mute is switched off: then the agent starts again (`/_start`), which
 * reconnects and fetches what waited. The chat itself stays open, so the conversations can be read.
 *
 * Mute belongs to the profile root, in its sealed record: [readForCore] reads it for the root the core
 * runs on, with the core's key (also in Standby, where no session is open), [write] stores it in the
 * open root. [ChatController.startChat] asks [atChatStart] before the core connects, so a muted root
 * never connects, also not after a lock or a restart. The Android app switches it on; on the desktop it
 * stays off and nothing changes.
 */
object SimpleGoMute {
  @Volatile
  var enabled = false

  /** Mute of the root the core runs on; called off the main thread. */
  @Volatile
  var readForCore: () -> Boolean = { false }

  /** Stores Mute in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var write: (Boolean) -> Boolean = { false }

  /** What the app does around it (Android: no background service and no notification while muted). */
  @Volatile
  var applied: (Boolean) -> Unit = {}

  /** Mute of the root the core runs on, for the screen. */
  val muted = mutableStateOf(false)

  private val change = Mutex()

  /** Called by [ChatController.startChat] before the core connects: true keeps the core away from the relays. */
  fun atChatStart(): Boolean {
    if (!enabled) return false
    val on = runCatching { readForCore() }.getOrDefault(false)
    show(on)
    if (on) SimpleGoConnectionStatus.signal(SimpleGoConnSignal.Muted(true))
    return on
  }

  /**
   * Switches Mute of the open root on or off: stored first, then the core's agent stops or starts again.
   * False if it could not be stored (then nothing changes).
   */
  suspend fun set(on: Boolean): Boolean = change.withLock {
    if (!enabled) return false
    val stored = withContext(Dispatchers.IO) { runCatching { write(on) }.getOrDefault(false) }
    if (!stored) {
      Log.e(TAG, "SimpleGoMute: not stored")
      return false
    }
    show(on)
    SimpleGoConnectionStatus.signal(SimpleGoConnSignal.Muted(on))
    val ctrl = chatModel.controller
    try {
      if (on) {
        if (ctrl.hasChatCtrl()) ctrl.apiStopChat()
        applied(true)
      } else {
        if (ctrl.hasChatCtrl() && chatModel.chatRunning.value == true) ctrl.resumeAfterMute()
        applied(false)
      }
    } catch (e: Exception) {
      Log.e(TAG, "SimpleGoMute: ${e.javaClass.simpleName}")
    }
    return true
  }

  private fun show(on: Boolean) {
    CoroutineScope(Dispatchers.Main).launch { muted.value = on }
  }
}
