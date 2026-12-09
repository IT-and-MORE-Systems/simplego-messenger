package chat.simplex.app.unlock

/**
 * The test entry of the two roots, reached through the activation provider (shell and root only), for
 * debug and staging builds only; with [enabled] false (every other build type) [handle] answers
 * nothing and [status] reports nothing.
 *
 * Methods: `emergency_set` (extras `calc`, `name`, `effect` keep|erase), `emergency_effect` (extras
 * `calc`, `effect`), `emergency_remove`, `erase_messenger`, `storage_listing`. Status keys: `root`
 * (0, 1 or none), `roots` (ok or missing), `emergency` while unlocked, and the four step results
 * `erase_step1` to `erase_step4` after an erase. Calculations are never echoed.
 */
class ProfileTestEntry(
  private val enabled: Boolean,
  private val unlocked: () -> Boolean,
  private val emergencySet: (String, String, EmergencyCalculation.Effect) -> String,
  private val emergencyEffect: (String, EmergencyCalculation.Effect) -> String,
  private val emergencyRemove: () -> String,
  private val emergencyStatus: () -> String,
  private val eraseMessenger: () -> MessengerErase.Results,
  private val openRoot: () -> Int?,
  private val rootsOk: () -> Boolean,
  private val lastErase: () -> MessengerErase.Results?,
  private val listing: () -> List<String>,
) {
  /** The answer of [method], or null if this build or this method does not have it. */
  fun handle(method: String, extras: Map<String, String>): String? {
    if (!enabled) return null
    return when (method) {
      METHOD_SET -> {
        if (!unlocked()) return EmergencyCalculation.ERROR_LOCKED
        val effect = EmergencyCalculation.Effect.of(extras["effect"]) ?: return ERROR_EFFECT
        emergencySet(extras["calc"] ?: "", extras["name"] ?: "", effect)
      }
      METHOD_EFFECT -> {
        if (!unlocked()) return EmergencyCalculation.ERROR_LOCKED
        val effect = EmergencyCalculation.Effect.of(extras["effect"]) ?: return ERROR_EFFECT
        emergencyEffect(extras["calc"] ?: "", effect)
      }
      METHOD_REMOVE -> {
        if (!unlocked()) return EmergencyCalculation.ERROR_LOCKED
        emergencyRemove()
      }
      METHOD_ERASE -> {
        val r = eraseMessenger()
        listOf(r.step1, r.step2, r.step3, r.step4).joinToString("; ")
      }
      METHOD_LISTING -> listing().joinToString("\n")
      else -> null
    }
  }

  fun status(): Map<String, String> {
    if (!enabled) return emptyMap()
    val map = linkedMapOf(
      "root" to (openRoot()?.toString() ?: "none"),
      "roots" to if (rootsOk()) "ok" else "missing",
    )
    if (unlocked()) map["emergency"] = emergencyStatus()
    lastErase()?.let {
      map["erase_step1"] = it.step1
      map["erase_step2"] = it.step2
      map["erase_step3"] = it.step3
      map["erase_step4"] = it.step4
    }
    return map
  }

  companion object {
    const val METHOD_SET = "emergency_set"
    const val METHOD_EFFECT = "emergency_effect"
    const val METHOD_REMOVE = "emergency_remove"
    const val METHOD_ERASE = "erase_messenger"
    const val METHOD_LISTING = "storage_listing"
    const val ERROR_EFFECT = "error: effect must be keep or erase"
  }
}

/**
 * The four step results of the last `erase_messenger` of the test entry, for `status` after the erase
 * ended the process. Only the test entry of debug and staging builds writes this file, after the erase
 * (so the erase does not remove it); a release build never writes it. The next erase removes it.
 */
object EraseTestResults {
  const val FILE_NAME = "erase_results.txt"

  fun write(dir: java.io.File, results: MessengerErase.Results) {
    dir.mkdirs()
    java.io.File(dir, FILE_NAME).writeText(listOf(results.step1, results.step2, results.step3, results.step4).joinToString("\n"))
  }

  fun read(dir: java.io.File): MessengerErase.Results? {
    val lines = try {
      java.io.File(dir, FILE_NAME).readLines()
    } catch (e: Exception) {
      return null
    }
    if (lines.size != 4) return null
    return MessengerErase.Results(lines[0], lines[1], lines[2], lines[3])
  }
}
