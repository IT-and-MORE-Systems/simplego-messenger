package chat.simplex.app.unlock

import chat.simplex.common.simplego.text.SgTextStep

/**
 * The test entry of the way through the app (B35b), in debug and staging builds only, for the adb shell behind
 * [ActivationProvider]: `text_size` with `small`, `normal`, `large`, `extra_large` or `auto` stores the choice in
 * the open root as its settings page will (B36) and draws the messenger again, only while the messenger is open.
 */
class HomeTestEntry(
  private val enabled: Boolean,
  private val unlocked: () -> Boolean,
  private val setTextStep: (SgTextStep?) -> Boolean,
) {
  /** The answer of [method], or null if this build or this method does not have it. */
  fun handle(method: String, arg: String?): String? {
    if (!enabled) return null
    return when (method) {
      METHOD_TEXT_SIZE -> {
        if (!unlocked()) return EmergencyCalculation.ERROR_LOCKED
        val step = SgTextStep.entries.firstOrNull { it.name.lowercase() == arg }
        if (step == null && arg != AUTO) return ERROR_STEP
        if (setTextStep(step)) OK else EmergencyCalculation.ERROR_LOCKED
      }
      else -> null
    }
  }

  companion object {
    const val METHOD_TEXT_SIZE = "text_size"
    const val AUTO = "auto"
    const val OK = "ok"
    const val ERROR_STEP = "error: small, normal, large, extra_large or auto"
  }
}
