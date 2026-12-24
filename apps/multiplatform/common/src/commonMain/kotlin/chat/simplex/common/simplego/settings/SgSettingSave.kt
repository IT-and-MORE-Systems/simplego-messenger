package chat.simplex.common.simplego.settings

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import kotlinx.coroutines.*

/**
 * B36: the one place for a setting that could not be stored. It goes back to its old value on the screen and the
 * bar over the Dock says "Setting not saved". Every row of the settings stores through [store] or, for a value
 * whose setter cannot be run off the main thread, [apply]; nothing else decides what a failure does.
 */
object SgSettingSave {
  /** Set while the bar says "Setting not saved"; a new number for every failure. */
  val failed = mutableStateOf<Int?>(null)

  private var count = 0

  /**
   * Runs [write] off the main thread. If it says it did not store, or throws, [revert] puts the old value back
   * on the screen and the bar says so. True if it was stored. [what] is for the log only.
   */
  suspend fun store(what: String, write: () -> Boolean, revert: () -> Unit = {}): Boolean {
    val stored = withContext(Dispatchers.IO) { runCatching(write).getOrDefault(false) }
    if (!stored) refused(what, revert)
    return stored
  }

  /**
   * For a setting that is applied on the main thread ([set]) and has no answer of its own: it counts as stored
   * if [set] does not throw and [isSet] confirms the value afterwards.
   */
  fun apply(what: String, set: () -> Unit, isSet: () -> Boolean): Boolean {
    val stored = runCatching { set(); isSet() }.getOrDefault(false)
    if (!stored) refused(what) {}
    return stored
  }

  /** A setting outside these two ways could not be stored; it has put its own value back. */
  fun refused(what: String, revert: () -> Unit = {}) {
    Log.e(TAG, "SgSettingSave: not stored: $what")
    revert()
    failed.value = ++count
  }

  /** The bar has said it, or the messenger was locked. */
  fun forget() {
    failed.value = null
  }
}
