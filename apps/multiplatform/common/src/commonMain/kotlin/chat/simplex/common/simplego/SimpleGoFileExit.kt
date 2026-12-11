package chat.simplex.common.simplego

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * B32 (found in B30): Share and Save take a file out of the messenger. Share hands it to another app, Save
 * writes it to the phone's storage; both are the user's own decision, so they stay. Before the first of each
 * kind per profile root a question says plainly that the file leaves the messenger's protection and can
 * be read by the other app or on the storage, with a box "Don't ask again" (stored in the root's sealed
 * record by the Android app). The desktop leaves [enabled] off and behaves as before.
 */
object SimpleGoFileExit {
  enum class Kind { SHARE, SAVE }

  /** Set by the Android app at start. */
  @Volatile
  var enabled = false

  /** Whether the open root still asks before [Kind]; true if unknown. Called off the main thread. */
  @Volatile
  var readAsk: (Kind) -> Boolean = { true }

  /** Stores "don't ask again" for [Kind] in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var writeDontAsk: (Kind) -> Boolean = { false }

  /** The question that waits for the user's answer: [proceed] shares or saves. */
  class Question(val kind: Kind, val proceed: () -> Unit)

  val question = mutableStateOf<Question?>(null)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /** True if the user is asked before [kind]. */
  fun asks(kind: Kind): Boolean = enabled && readAsk(kind)

  /** Runs [proceed] (the share or the save) now, or after the user's "Share" / "Save". Called on the main thread. */
  fun request(kind: Kind, proceed: () -> Unit) {
    if (!enabled) {
      proceed()
      return
    }
    scope.launch {
      val ask = withContext(Dispatchers.IO) { runCatching { asks(kind) }.getOrDefault(true) }
      if (ask) question.value = Question(kind, proceed) else proceed()
    }
  }

  /** "Share" or "Save": with the box ticked the question is not asked again in this root. */
  fun confirm(q: Question, dontAskAgain: Boolean) {
    question.value = null
    if (dontAskAgain) writer.launch { runCatching { writeDontAsk(q.kind) } }
    q.proceed()
  }

  fun cancel() {
    question.value = null
  }

  /** Closes an open question (the messenger locks). */
  fun reset() {
    question.value = null
  }
}
