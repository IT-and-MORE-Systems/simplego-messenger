package chat.simplex.app.unlock

import android.util.Log
import chat.simplex.app.BuildConfig

/**
 * Short state texts of the key slots and the hard lock, for tests on a phone: debug and staging
 * builds only, a release build logs nothing. Never a key, a calculation or a passphrase.
 */
object LockLog {
  private const val TAG = "SimpleGoLock"
  private val on = BuildConfig.BUILD_TYPE != "release"

  fun i(text: String) {
    if (on) Log.i(TAG, text)
  }

  /** Timing texts only exist in non-release builds (null in release). */
  val timing: ((String) -> Unit)? get() = if (on) { text -> Log.i(TAG, "Unlock: $text") } else null
}
