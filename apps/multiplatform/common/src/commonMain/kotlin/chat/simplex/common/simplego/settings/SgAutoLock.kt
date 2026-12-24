package chat.simplex.common.simplego.settings

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import kotlinx.coroutines.*

/**
 * The automatic lock of the open profile root as Settings > Lock shows it (B36): Standby or Deactivated. The
 * Android app sets the hooks; on the desktop it stays off and nothing is shown. The lock itself is in the
 * Android app and reads the stored value on its own.
 */
object SgAutoLock {
  @Volatile
  var enabled = false

  /** True if a lock of the open root is Deactivated. Called off the main thread. */
  @Volatile
  var read: () -> Boolean = { false }

  /** Stores the choice in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var write: (Boolean) -> Boolean = { false }

  /** Hard mode: every lock is Deactivated and there is nothing to choose. */
  @Volatile
  var hardMode: () -> Boolean = { false }

  /** "Lock now": locks at once with the kind chosen above. */
  @Volatile
  var lockNow: () -> Unit = {}

  /** What the screen shows. */
  val deactivated = mutableStateOf(false)

  /** What the screen shows: hard mode. */
  val hard = mutableStateOf(false)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /** Reads the value of the open root again (the settings appear, the Lock page opens). */
  fun refresh() {
    if (!enabled) return
    scope.launch {
      val (value, isHard) = withContext(Dispatchers.IO) { runCatching { read() }.getOrDefault(false) to runCatching { hardMode() }.getOrDefault(false) }
      deactivated.value = value
      hard.value = isHard
    }
  }

  /** The radio choice: shown at once, stored in the open root; not stored, it goes back. */
  fun set(value: Boolean) {
    if (!enabled || hard.value) return
    val before = deactivated.value
    if (before == value) return
    deactivated.value = value
    scope.launch {
      val stored = withContext(Dispatchers.IO) { runCatching { write(value) }.getOrDefault(false) }
      if (!stored && deactivated.value == value) {
        Log.e(TAG, "SgAutoLock: the choice could not be stored")
        deactivated.value = before
      }
    }
  }

  /** At every lock: nothing of the root stays in memory. */
  fun forget() {
    deactivated.value = false
  }
}
