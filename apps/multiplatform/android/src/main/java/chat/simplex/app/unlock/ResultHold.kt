package chat.simplex.app.unlock

/**
 * When the calculator shows its decision for "=" on a code candidate (Sascha 2026-12-10 20:50): a
 * formula that could be the unlock or the emergency calculation shows no result while it is typed, and
 * on "=" the decision (the messenger opens, or the result of a wrong candidate appears) comes no earlier
 * than [holdMs] after "=" and no earlier than the end of the background check. The check takes the same
 * time for a right and a wrong candidate (both slots are always tried, B24), so the hold is the same for
 * both and the timing gives nothing away. Plain logic with times in milliseconds; not thread-safe (the
 * hook keeps it on the main thread).
 */
class ResultHold(private val holdMs: Long = HOLD_MS) {
  private var equalsAt: Long? = null
  private var checkDoneAt: Long? = null

  /** A new candidate: nothing pressed, nothing checked yet. */
  fun reset() {
    equalsAt = null
    checkDoneAt = null
  }

  /** The check of the current candidate ended at [now] (right or wrong alike). */
  fun checkDone(now: Long) {
    if (checkDoneAt == null) checkDoneAt = now
  }

  /** "=" was pressed at [now]. */
  fun equalsPressed(now: Long) {
    equalsAt = now
  }

  /** The time to show the decision, or null while "=" was not pressed or the check still runs. */
  fun decisionAt(): Long? {
    val e = equalsAt ?: return null
    val c = checkDoneAt ?: return null
    return maxOf(e + holdMs, c)
  }

  companion object {
    /**
     * The hold after "=": longer than the check of a candidate typed at an ordinary pace (Argon2id and
     * the chip, 190 to 240 ms on the Pixel 6, started while the formula is typed), so it is usually
     * the same fixed time.
     */
    const val HOLD_MS = 300L
  }
}
