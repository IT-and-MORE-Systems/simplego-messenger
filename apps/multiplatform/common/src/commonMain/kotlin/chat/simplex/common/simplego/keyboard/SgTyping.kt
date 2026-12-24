package chat.simplex.common.simplego.keyboard

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.simplego.settings.SgSettingSave
import kotlinx.coroutines.*

/**
 * B33: what the shared screens know of the own keyboard. The Android app switches it on ([enabled]),
 * draws the keyboard and sets the hooks; on the desktop it stays off, nothing changes there and no
 * smiley is shown in the fields.
 *
 * The switch "Vibrate on key press" and Recent are the open profile root's, kept in its sealed record
 * and typing file; here they are only shown. Nothing typed passes through this object.
 */
object SgTyping {
  /** Set by the Android app at start. */
  @Volatile
  var enabled = false

  @Volatile
  var readHaptics: () -> Boolean = { true }

  @Volatile
  var writeHaptics: (Boolean) -> Boolean = { false }

  @Volatile
  var readRecent: () -> List<String> = { emptyList() }

  /** Puts an emoji first in the open root's Recent; the new list, or null if nothing could be stored. */
  @Volatile
  var addRecent: (String) -> List<String>? = { null }

  /** Opens the emoji palette for the focused field, or for the field that [focus] focuses. */
  @Volatile
  var openPalette: (focus: () -> Unit) -> Unit = {}

  /** The keyboard's own state goes (layer, caps lock, the `ä ö ü` key, the palette); set by the Android app. */
  @Volatile
  var resetKeyboard: () -> Unit = {}

  /** Focuses the message field of the open conversation (set by its field on Android). */
  @Volatile
  var focusComposer: () -> Unit = {}

  /** What the switch shows; the keyboard reads it for every key press. */
  val haptics = mutableStateOf(true)

  /** Recent of the open root, newest first. */
  val recent = mutableStateOf<List<String>>(emptyList())

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /** Reads both values of the open root again (after an unlock, when the settings or the palette appear). */
  fun refresh() {
    if (!enabled) return
    scope.launch {
      haptics.value = withContext(Dispatchers.IO) { runCatching { readHaptics() }.getOrDefault(true) }
      recent.value = withContext(Dispatchers.IO) { runCatching { readRecent() }.getOrDefault(emptyList()) }
    }
  }

  /** The switch: stored in the open root, then shown. */
  fun setHaptics(on: Boolean) {
    if (!enabled) return
    scope.launch {
      if (SgSettingSave.store("vibration", { writeHaptics(on) })) haptics.value = on
    }
  }

  /** An emoji was typed from the palette: it goes first in Recent (shown at once, stored in the root). */
  fun used(emoji: String) {
    if (!enabled) return
    recent.value = SgEmojiRecent.add(recent.value, emoji)
    scope.launch {
      withContext(Dispatchers.IO) { runCatching { addRecent(emoji) }.getOrNull() }?.let { recent.value = it }
    }
  }

  /** At every lock: nothing of the keyboard or of this root's values stays in memory. */
  fun lockReset() {
    if (!enabled) return
    resetKeyboard()
    recent.value = emptyList()
    haptics.value = true
  }
}
