package chat.simplex.common.simplego

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.simplego.settings.SgSettingSave
import kotlinx.coroutines.*

/**
 * The setting "Copy attachments to the vault" (B29) for the settings board. The Android app switches it
 * on ([enabled]) and gives the value of the open profile root, kept in that root's sealed record; on the
 * desktop it stays off and the settings show no row. On by default.
 */
object SimpleGoVaultSetting {
  /** Set by the Android app at start. */
  @Volatile
  var enabled = false

  /** The value of the open profile root. Called off the main thread. */
  @Volatile
  var read: () -> Boolean = { true }

  /** Stores the value in the open profile root; true if it was stored. Called off the main thread. */
  @Volatile
  var write: (Boolean) -> Boolean = { false }

  /** What the switch shows. */
  val on = mutableStateOf(true)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /** Reads the value of the open root again; called when the settings appear. */
  fun refresh() {
    if (!enabled) return
    scope.launch {
      on.value = withContext(Dispatchers.IO) { runCatching { read() }.getOrDefault(true) }
    }
  }

  /** The switch: stored in the open root, then shown. */
  fun set(value: Boolean) {
    if (!enabled) return
    scope.launch {
      if (SgSettingSave.store("copy to the vault", { write(value) })) on.value = value
    }
  }
}
