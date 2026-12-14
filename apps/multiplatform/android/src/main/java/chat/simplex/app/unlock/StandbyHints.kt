package chat.simplex.app.unlock

import android.os.Handler
import android.os.Looper
import chat.simplex.common.simplego.dock.CalcHint
import com.android.calculator2.FormulaHook
import java.util.concurrent.atomic.AtomicInteger

/**
 * The rules of the calculator's indicators with the hint of B34 (security concept 6.1, 6.2, 12.7):
 *
 * - The memory indicator "M" shows while the memory holds a value; and in Standby with the memory hint
 *   while at least one message waits, but only while the memory is empty (one M for both, so neither
 *   gives the other away). The calculator's MR then recalls 0, as for an empty memory: the hint never
 *   changes what the calculator does, only what its display shows.
 * - The open bracket count "( n" shows the brackets the formula leaves open; and in Standby with the
 *   count hint the number of waiting messages, but only while no bracket is open. At most [MAX_COUNT].
 * - No hint while muted or deactivated: nothing arrives then (6.2).
 */
object CalculatorHintRules {
  const val MAX_COUNT = 99

  fun showsMemory(stored: Boolean, hint: CalcHint, waiting: Int, active: Boolean): Boolean =
    stored || (active && hint == CalcHint.MEMORY && waiting > 0)

  fun openBracketsShown(open: Int, hint: CalcHint, waiting: Int, active: Boolean): Int = when {
    open > 0 -> open
    active && hint == CalcHint.COUNT && waiting > 0 -> minOf(waiting, MAX_COUNT)
    else -> 0
  }
}

/**
 * The hint of the calculator in Standby (B34), in memory only: at a lock to Standby the open root's hint
 * choice and Mute are taken over and the count starts at 0; it counts the messages that arrive while
 * locked (the fact only: no chat, sender or content); the hint and the count go when the messenger is
 * opened. Deactivated ends the process, so nothing of it is left there. A process that starts in
 * Standby takes the hint over at its start ([started]).
 */
object StandbyHints {
  private val main = Handler(Looper.getMainLooper())
  private val waiting = AtomicInteger(0)

  @Volatile
  private var hint = CalcHint.NONE

  @Volatile
  private var standby = false

  @Volatile
  private var muted = false

  private val active: Boolean get() = standby && !muted

  /** A lock: to Standby (with [hint] and [muted] of the open root) or, with [deactivated], to Deactivated. */
  fun locked(hint: CalcHint, muted: Boolean, deactivated: Boolean) {
    this.hint = hint
    this.muted = muted
    standby = !deactivated
    waiting.set(0)
    changed()
  }

  /** The app started while locked in Standby (a new process): the root's hint and Mute, the count from 0. */
  fun started(hint: CalcHint, muted: Boolean) {
    if (standby) return
    locked(hint, muted, deactivated = false)
  }

  /** The messenger was opened: no hint, no count. */
  fun unlocked() {
    standby = false
    hint = CalcHint.NONE
    waiting.set(0)
    changed()
  }

  /** A new message arrived; counts only in Standby and not muted. Any thread. */
  fun messageReceived(locked: Boolean) {
    if (!locked || !active) return
    waiting.incrementAndGet()
    changed()
  }

  fun showsMemory(stored: Boolean): Boolean = CalculatorHintRules.showsMemory(stored, hint, waiting.get(), active)

  fun openBracketsShown(open: Int): Int = CalculatorHintRules.openBracketsShown(open, hint, waiting.get(), active)

  private fun changed() {
    if (Looper.myLooper() == Looper.getMainLooper()) FormulaHook.Registry.indicatorsChanged()
    else main.post { FormulaHook.Registry.indicatorsChanged() }
  }
}
