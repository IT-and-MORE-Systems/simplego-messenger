package chat.simplex.app.unlock

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.calculator2.Evaluator
import com.android.calculator2.ExpressionDB
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The calculator's history (security concept 12.9, Sascha 2026-12-10): cleared at every lock (Standby and
 * Deactivated, automatic, by the GO double tap and by "Lock now") and right after every successful
 * unlock, so that no calculation, the unlock calculation included, can be read from it. The clearing is
 * the calculator's own "clear history" ([Evaluator.clearEverything]), the same as the erase of the
 * messenger uses.
 */
object CalculatorHistory {
  private val main = Handler(Looper.getMainLooper())

  /**
   * Clears the history now if called on the main thread, else as the next task of the main thread. The
   * evaluator is created if this process has none yet (it opens the history database on its own).
   */
  fun clear(context: Context) {
    val app = context.applicationContext
    val run = Runnable {
      try {
        Evaluator.getInstance(app).clearEverything()
      } catch (e: Throwable) {
        LockLog.i("calculator history: not cleared: ${e.javaClass.simpleName}")
      }
    }
    if (Looper.myLooper() == Looper.getMainLooper()) run.run() else main.post(run)
  }

  /**
   * Off the main thread: clears the history of the evaluator of this process (if there is one) on the
   * main thread and waits until its database is empty and its indexes are stored, so that a process that
   * ends right afterwards leaves no history behind. True if done or nothing of the history was open.
   */
  fun clearAndWait(context: Context, timeoutSeconds: Long = 5): Boolean {
    // Without an evaluator in this process nothing of the history is open
    val evaluator = Evaluator.existingInstance() ?: return true
    // The history's eraser finishes on the main thread, so this cannot wait for it there
    if (Looper.myLooper() == Looper.getMainLooper()) return false
    val cleared = CountDownLatch(1)
    main.post {
      try {
        evaluator.clearEverything()
      } finally {
        cleared.countDown()
      }
    }
    if (!cleared.await(timeoutSeconds, TimeUnit.SECONDS)) return false
    // The history's indexes are stored with apply(): a commit after it waits for that write
    context.getSharedPreferences(context.packageName + "_preferences", Context.MODE_PRIVATE).edit().commit()
    // Waits until the database is empty again (the history's eraser runs in the background)
    return try {
      evaluator.minIndex == ExpressionDB.MAXIMUM_MIN_INDEX && evaluator.maxIndex == 0L
    } catch (e: Throwable) {
      LockLog.i("calculator history: not cleared: ${e.javaClass.simpleName}")
      false
    }
  }
}
