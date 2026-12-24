package chat.simplex.common.simplego.settings

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.*

/**
 * B36: how much the chat history of the open root takes on this phone: its database files with their journals.
 * The Android app sets the hook; on the desktop it stays off and no page of it is shown. Nothing but the size
 * leaves the hook.
 */
object SgStorage {
  @Volatile
  var enabled = false

  /** The bytes of the open root's database files with their journals, null while locked. Called off the main thread. */
  @Volatile
  var historyBytes: () -> Long? = { null }

  /** What the screen shows; null while it is not counted yet. */
  val history = mutableStateOf<Long?>(null)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /** Counts again (the settings appear, the Storage page opens). */
  fun refresh() {
    if (!enabled) return
    scope.launch {
      history.value = withContext(Dispatchers.IO) { runCatching(historyBytes).getOrNull() }
    }
  }

  /** At every lock: nothing of the root stays in memory. */
  fun forget() {
    history.value = null
  }
}
