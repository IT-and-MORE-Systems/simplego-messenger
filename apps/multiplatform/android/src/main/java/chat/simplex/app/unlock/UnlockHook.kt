package chat.simplex.app.unlock

import chat.simplex.common.simplego.unlock.CalculatorCode
import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import chat.simplex.app.setup.SetupCalculatorDisplay
import chat.simplex.app.setup.SetupCode
import chat.simplex.app.setup.SetupSession
import chat.simplex.app.setup.SetupSession.CalculatorStep
import com.android.calculator2.FormulaHook
import java.lang.ref.WeakReference
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Checks the formula on "=" against a stored code. Every other formula is left to the
 * calculator, which calculates as usual: there are no wrong attempts, no counter and no delay.
 *
 * - An unlock code is stored: a formula in the unlock code format is checked against it; a
 *   match opens the messenger.
 * - No unlock code, but an activation record (stored at delivery): a formula in the
 *   activation code format is checked against it; a match starts the setup assistant.
 * - Neither (not activated yet, self-installation): "=" with a formula in the activation code
 *   format starts the setup assistant in file mode with that code, in memory only; it is tried
 *   on the activation file the customer chooses there. Every other formula is calculated.
 * - Setup mode (the assistant asks for the personal code): "=" with a formula in the unlock
 *   code format hands it to the assistant without evaluating it; no check runs then.
 * - Code change mode (the calculator of the code change of the settings, [CodeChange]): every
 *   "=" goes to the code change and never shows a result; no unlock check runs then.
 *
 * Argon2id takes a noticeable time, so the check starts on one worker thread as soon as the
 * formula has the form of a code. Nothing waits on the main thread: "=" leaves the formula on
 * screen and the result decides when it arrives. Only the latest formula counts; results of older
 * formulas are ignored.
 *
 * A candidate for the unlock store (the unlock or the emergency calculation, B29 by Sascha
 * 2026-12-10 20:50) shows no instant result while it is typed ([holdsInstantResult]), and its "="
 * is decided by [ResultHold]: the messenger opens, or the result of a wrong candidate appears, after
 * the same hold for both, with no result frame and no other sign before it. Every other formula
 * shows its result at once, as before.
 * All methods except the worker task run on the main thread.
 */
class UnlockHook(
  private val context: Context,
  private val store: CodeRecord,
  private val activation: CodeRecord,
  private val onUnlocked: (Activity) -> Unit,
  private val onActivated: (Activity) -> Unit,
  private val onSetupCode: (Activity, String) -> Unit,
  private val onSetupCancelled: () -> Unit,
  private val onFileSetup: (Activity, String) -> Unit
) : FormulaHook {
  private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
    Thread(r, "formula").apply { isDaemon = true }
  }
  private val main = Handler(Looper.getMainLooper())

  // Incremented for every new candidate, so that results of older candidates are ignored
  private var generation = 0
  private var candidate: String? = null
  private var candidateStore: CodeRecord? = null
  private var running: Future<*>? = null
  private var result: Boolean? = null
  private var pending: Pending? = null
  private val hold = ResultHold()
  private val decide = Runnable { decideHeld() }

  private class Pending(val activity: WeakReference<Activity>, val callback: FormulaHook.EqualsCallback)

  private val setupMode: Boolean get() = SetupSession.calculatorStep != CalculatorStep.NONE || CodeChange.active

  /** The store [code] is checked against, or null if it is not checked at all. */
  private fun target(code: String): CodeRecord? = when {
    setupMode -> null
    store.hasCode() -> if (CalculatorCode.isValid(code)) store else null
    CalculatorCode.isActivationCode(code) && activation.hasCode() -> activation
    else -> null
  }

  override fun onFormulaChanged(formula: String, groupingSeparator: Char, decimalSeparator: Char) {
    if (CodeChange.active) CodeChange.formulaChanged()
    val code = CalculatorCode.normalize(formula, groupingSeparator, decimalSeparator)
    val target = target(code)
    if (target == null) {
      clear()
    } else if (code != candidate || target !== candidateStore) {
      check(code, target)
    }
  }

  /** No instant result below a formula that could be the unlock or the emergency calculation. */
  override fun holdsInstantResult(formula: String, groupingSeparator: Char, decimalSeparator: Char): Boolean {
    val code = CalculatorCode.normalize(formula, groupingSeparator, decimalSeparator)
    return target(code) === store
  }

  override fun onEquals(
    activity: Activity,
    formula: String,
    groupingSeparator: Char,
    decimalSeparator: Char,
    callback: FormulaHook.EqualsCallback
  ): Int {
    val code = CalculatorCode.normalize(formula, groupingSeparator, decimalSeparator)
    if (CodeChange.active) {
      clear()
      return CodeChange.onEquals(code, callback)
    }
    if (setupMode) {
      if (!CalculatorCode.isValid(code)) return FormulaHook.EVALUATE
      clear()
      onSetupCode(activity, code)
      return FormulaHook.CONSUMED
    }
    if (isFileSetupCode(code)) {
      clear()
      onFileSetup(activity, code)
      return FormulaHook.CONSUMED
    }
    val target = target(code) ?: return FormulaHook.EVALUATE
    if (target === store) Roots.equalsAt = android.os.SystemClock.elapsedRealtime()
    if (code != candidate || target !== candidateStore) check(code, target)
    if (target === store) {
      // Held: the decision comes after the same hold for a right and a wrong candidate
      hold.equalsPressed(android.os.SystemClock.uptimeMillis())
      pending = Pending(WeakReference(activity), callback)
      scheduleHeld()
      return FormulaHook.PENDING
    }
    return when (result) {
      true -> {
        clear()
        onMatch(activity, target)
        FormulaHook.CONSUMED
      }
      false -> FormulaHook.EVALUATE
      null -> {
        pending = Pending(WeakReference(activity), callback)
        FormulaHook.PENDING
      }
    }
  }

  // The display of the calculator in setup mode
  private val setupDisplay = SetupCalculatorDisplay(onSetupCancelled)

  override fun updateViews(
    activity: Activity,
    header: ViewGroup,
    footer: ViewGroup,
    display: View,
    formula: String,
    groupingSeparator: Char,
    decimalSeparator: Char
  ) {
    val code = CalculatorCode.normalize(formula, groupingSeparator, decimalSeparator)
    val changeMode = CodeChange.active && CodeChange.isFlowCalculator(activity)
    if (changeMode) CodeChange.displayShown(display)
    setupDisplay.update(activity, header, footer, display, SetupSession.calculatorStep, SetupCode.strength(code), changeMode)
    RecentsPreview.update(activity)
  }

  /** B34: the memory indicator, with the hint of Standby ([StandbyHints]); none in setup mode. */
  override fun showsMemory(stored: Boolean): Boolean = if (setupMode) stored else StandbyHints.showsMemory(stored)

  /** B34: the open bracket count, with the count of Standby ([StandbyHints]); none in setup mode. */
  override fun openBracketsShown(open: Int): Int = if (setupMode) open else StandbyHints.openBracketsShown(open)

  /** Not activated and not set up: an activation code opens the file mode of the setup. */
  private fun isFileSetupCode(code: String): Boolean =
    !store.hasCode() && !activation.hasCode() && CalculatorCode.isActivationCode(code)

  /** Drops a check in progress and a pending "=", for example when the messenger is locked. */
  fun clear() {
    generation++
    main.removeCallbacks(decide)
    hold.reset()
    running?.cancel(false)
    running = null
    candidate = null
    candidateStore = null
    result = null
    pending = null
  }

  private fun onMatch(activity: Activity, target: CodeRecord) {
    if (target === store) onUnlocked(activity) else onActivated(activity)
  }

  private fun check(code: String, target: CodeRecord) {
    clear()
    val gen = generation
    candidate = code
    candidateStore = target
    running = executor.submit {
      val ok = try {
        target.verify(code)
      } catch (e: Exception) {
        false
      }
      main.post { onResult(gen, target, ok) }
    }
  }

  private fun onResult(gen: Int, target: CodeRecord, ok: Boolean) {
    if (gen != generation) return
    running = null
    result = ok
    if (target === store) {
      hold.checkDone(android.os.SystemClock.uptimeMillis())
      scheduleHeld()
      return
    }
    val p = pending ?: return
    pending = null
    val activity = p.activity.get()
    // Never start the messenger or the setup from the background or into a closed calculator
    val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    if (activity == null || activity.isFinishing || activity.isDestroyed || !inFront) return
    if (ok) {
      clear()
      p.callback.consume()
      onMatch(activity, target)
    } else {
      p.callback.evaluate()
    }
  }

  /** Posts the decision of a held "=" for its time, once "=" was pressed and the check ended. */
  private fun scheduleHeld() {
    if (pending == null) return
    val at = hold.decisionAt() ?: return
    main.removeCallbacks(decide)
    main.postAtTime(decide, at)
  }

  private fun decideHeld() {
    val p = pending ?: return
    val ok = result ?: return
    pending = null
    val activity = p.activity.get()
    if (Roots.equalsAt != 0L) LockLog.i("calculator: decision ${android.os.SystemClock.elapsedRealtime() - Roots.equalsAt} ms after =")
    val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    if (activity == null || activity.isFinishing || activity.isDestroyed || !inFront) return
    if (ok) {
      clear()
      p.callback.consume()
      onMatch(activity, store)
    } else {
      p.callback.evaluate()
    }
  }
}
