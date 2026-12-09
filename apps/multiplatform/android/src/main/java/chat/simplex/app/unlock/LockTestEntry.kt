package chat.simplex.app.unlock

/**
 * The test entry of the hard lock, reached through the activation provider (shell and root only):
 * `lockmode` with `soft` or `hard`, `hardlock`, and the keys `lock_mode`, `hard_locked`, `chip`,
 * `slots`, `keystore_copy` and `old_record` of `status`. Debug and staging builds only: with [enabled] false (every other build type)
 * [handle] answers nothing and [status] reports nothing.
 */
class LockTestEntry(
  private val enabled: Boolean,
  private val flags: LockFlags,
  private val hardLock: () -> Unit,
  private val hardLocked: () -> Boolean,
  private val chipKind: () -> String,
  private val slotsOk: () -> Boolean,
  private val keystoreCopyPresent: () -> Boolean,
  private val oldRecordPresent: () -> Boolean,
) {
  /** The answer of [method], or null if this build or this method does not have it. */
  fun handle(method: String, arg: String?): String? {
    if (!enabled) return null
    return when (method) {
      METHOD_LOCKMODE -> {
        val mode = LockMode.values().firstOrNull { it.value == arg } ?: return "error: lockmode needs soft or hard"
        flags.mode = mode
        "ok"
      }
      METHOD_HARDLOCK -> {
        hardLock()
        "ok"
      }
      else -> null
    }
  }

  fun status(): Map<String, String> {
    if (!enabled) return emptyMap()
    return linkedMapOf(
      "lock_mode" to flags.mode.value,
      "hard_locked" to if (hardLocked()) "yes" else "no",
      "chip" to chipKind(),
      "slots" to if (slotsOk()) "ok" else "missing",
      // Not a staging build proof of the hard lock otherwise: the app cannot be inspected with run-as
      "keystore_copy" to if (keystoreCopyPresent()) "present" else "gone",
      "old_record" to if (oldRecordPresent()) "present" else "gone",
    )
  }

  companion object {
    const val METHOD_LOCKMODE = "lockmode"
    const val METHOD_HARDLOCK = "hardlock"

    fun enabled(buildType: String): Boolean = buildType == "debug" || buildType == "staging"
  }
}
