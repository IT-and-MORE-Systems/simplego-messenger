package chat.simplex.app.servers

import chat.simplex.app.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Test switch `simplego.failServerCheck` in the git-ignored local.properties, so that the
 * message of a failed check can be tested on a phone: with `true` the server check after every
 * chat start fails without applying or touching any server; with `once` only the check of the
 * first chat start in this app process fails, so that the way back (the retry of the message,
 * the test of the security centre) can be tested. Same rule as the screen capture switch: debug
 * and staging builds only; the build script fails a release build with the switch on, and a
 * release build ignores it here as well.
 */
object FailServerCheck {
  enum class Mode { OFF, ON, ONCE }

  private val mode: Mode = mode(BuildConfig.BUILD_TYPE, BuildConfig.SIMPLEGO_FAIL_SERVER_CHECK)
  private val failedOnce = AtomicBoolean(false)

  /** Whether this server check fails; with [Mode.ONCE] it uses up the one failure of the process. */
  fun failsNow(): Boolean = fails(mode, failedOnce)

  fun mode(buildType: String, value: String): Mode =
    if (buildType != "debug" && buildType != "staging") {
      Mode.OFF
    } else when (value) {
      "true" -> Mode.ON
      "once" -> Mode.ONCE
      else -> Mode.OFF
    }

  fun fails(mode: Mode, failedOnce: AtomicBoolean): Boolean = when (mode) {
    Mode.OFF -> false
    Mode.ON -> true
    Mode.ONCE -> failedOnce.compareAndSet(false, true)
  }
}
