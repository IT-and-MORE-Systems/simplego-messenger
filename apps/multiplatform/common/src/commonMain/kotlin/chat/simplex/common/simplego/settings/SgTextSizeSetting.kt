package chat.simplex.common.simplego.settings

import chat.simplex.common.simplego.text.SgTextStep
import kotlinx.coroutines.*

/**
 * B36: the text size chosen in Settings > Appearance > Text size, stored in the open root's sealed record. The
 * step that is in force is [chat.simplex.common.simplego.text.SgText.step]: it is the chosen one, and while none
 * is chosen the one of Android's font size. The Android app sets the hooks; on the desktop it stays off and no
 * page of it is shown.
 */
object SgTextSizeSetting {
  @Volatile
  var enabled = false

  /** The user's own choice in the open root, or null if there is none. Called off the main thread. */
  @Volatile
  var read: () -> SgTextStep? = { null }

  /** Stores the choice in the open root; true if it was stored. Called off the main thread. */
  @Volatile
  var write: (SgTextStep) -> Boolean = { false }

  /** Puts [step] (null: nothing chosen, Android's font size) in force at once. Called on the main thread. */
  @Volatile
  var apply: (SgTextStep?) -> Unit = {}

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /** A field was tapped: the step is seen at once and stored; not stored, the one before is in force again. */
  fun choose(step: SgTextStep) {
    if (!enabled) return
    scope.launch {
      val before = withContext(Dispatchers.IO) { runCatching(read).getOrNull() }
      apply(step)
      SgSettingSave.store("text size", { write(step) }) { apply(before) }
    }
  }
}
