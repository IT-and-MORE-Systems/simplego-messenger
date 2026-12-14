package chat.simplex.common.model

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Mute (B34, Phone handover 14.3): the messenger goes offline. The core keeps running, so the
 * conversations can be read and written, but its network goes nowhere: every connection must go through
 * the SOCKS proxy [OFFLINE_PROXY] (127.0.0.1 port 1, a privileged port no app can listen on), so no
 * connection is made and nothing leaves the phone. A change of the network configuration makes the
 * core's agent close every relay connection at once. Nothing is received; what is written waits in the
 * core and is sent after Mute. Switched off, the stored network mode is applied again and the agent
 * starts once more ([ChatController.resumeAfterMute]), so every connection and every waiting message is
 * taken up at once. `/_stop` is not used for Mute: a stopped core answers no command, not even the
 * opening of a conversation.
 *
 * Mute belongs to the profile root, in its sealed record: [readForCore] reads it for the root the core
 * runs on, with the core's key (also in Standby, where no session is open), [write] stores it in the
 * open root. [ChatController.startChat] asks [atChatStart] before the core's agent starts, so a muted
 * root never connects, also not after a lock or a restart. The Android app switches it on; on the
 * desktop it stays off and nothing changes.
 */
object SimpleGoMute {
  /** The SOCKS proxy of the offline network: 127.0.0.1 port 1, which no app can open (ports below 1024). */
  const val OFFLINE_PROXY = "127.0.0.1:1"

  @Volatile
  var enabled = false

  /** True while the core runs with the offline network (set before the core's network is set). */
  @Volatile
  var active = false
    private set

  /** Mute of the root the core runs on; called off the main thread. */
  @Volatile
  var readForCore: () -> Boolean = { false }

  /** Stores Mute in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var write: (Boolean) -> Boolean = { false }

  /**
   * Applies the network of the app to the running core, with the offline network while [active]; true
   * if it is in force (Android: the stored network mode, NetworkModeApply).
   */
  @Volatile
  var applyNetwork: suspend () -> Boolean = { false }

  /** What the app does around it (Android: no background service and no notification while muted). */
  @Volatile
  var applied: (Boolean) -> Unit = {}

  /** Mute of the root the core runs on, for the screen. */
  val muted = mutableStateOf(false)

  private val change = Mutex()

  /** [cfg] with the offline network: every connection through [OFFLINE_PROXY]. */
  fun offline(cfg: NetCfg): NetCfg = cfg.copy(socksProxy = OFFLINE_PROXY, socksMode = SocksMode.Always)

  /**
   * Whether the core's [socksProxy] (its form: optional "user:password@", host, optional ":port") is
   * [OFFLINE_PROXY]: host 127.0.0.1 and port 1, which the core never takes as its default.
   */
  fun isOfflineProxy(socksProxy: String?): Boolean {
    val proxy = socksProxy?.substringAfterLast('@') ?: return false
    if (':' !in proxy) return false
    return proxy.substringBefore(':') == "127.0.0.1" && proxy.substringAfter(':').toIntOrNull() == 1
  }

  /** Called by [ChatController.startChat] before the core's agent starts: true if the core gets the offline network. */
  fun atChatStart(): Boolean {
    if (!enabled) return false
    val on = runCatching { readForCore() }.getOrDefault(false)
    active = on
    show(on)
    if (on) SimpleGoConnectionStatus.signal(SimpleGoConnSignal.Muted(true))
    return on
  }

  /**
   * Switches Mute of the open root on or off: stored first, then the core's network goes offline or back.
   * False if it could not be stored (then nothing changes). If the offline network cannot be set, the
   * core's agent is stopped instead, so that a muted phone is never online.
   */
  suspend fun set(on: Boolean): Boolean = change.withLock {
    if (!enabled) return false
    val stored = withContext(Dispatchers.IO) { runCatching { write(on) }.getOrDefault(false) }
    if (!stored) {
      Log.e(TAG, "SimpleGoMute: not stored")
      return false
    }
    active = on
    show(on)
    SimpleGoConnectionStatus.signal(SimpleGoConnSignal.Muted(on))
    val ctrl = chatModel.controller
    try {
      if (on) {
        if (ctrl.hasChatCtrl() && chatModel.chatRunning.value == true && !applyNetwork()) {
          Log.e(TAG, "SimpleGoMute: the offline network is not in force, the agent stops")
          ctrl.apiStopChat()
        }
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
