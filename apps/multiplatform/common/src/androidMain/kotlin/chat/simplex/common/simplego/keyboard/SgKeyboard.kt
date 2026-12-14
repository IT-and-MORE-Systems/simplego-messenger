package chat.simplex.common.simplego.keyboard

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.SoftwareKeyboardController
import chat.simplex.common.platform.androidAppContext
import kotlinx.coroutines.*

/**
 * B33: the own keyboard's state and what its keys do to the focused field. The keyboard is not an input
 * method of the system: the field's input connection is made by the messenger for the messenger
 * ([attach]), and the keys drive it directly. Nothing typed leaves the field: no input method, no
 * system dictionary, no suggestions, no learning. Nothing typed is logged here, in any build.
 *
 * Main thread only.
 */
object SgKeyboard {
  /** The focused field: its connection, how it was described, and whether it is the message field of a conversation. */
  class Target(val connection: InputConnection, val info: EditorInfo, val conversation: Boolean)

  val target = mutableStateOf<Target?>(null)

  /** The keyboard (or the palette) is up. */
  val shown = mutableStateOf(false)

  /** The emoji palette in place of the keys. */
  val palette = mutableStateOf(false)

  val layer = mutableStateOf(KbLayer.LETTERS)

  private val shift = KbShift()
  val shiftState = mutableStateOf(KbShift.State.OFF)

  /** The `ä ö ü` key is armed: the next a, o, u, s becomes ä, ö, ü, ß. */
  val umlaut = mutableStateOf(false)

  /** The action key can act (it cannot send or search an empty field). */
  val actionEnabled = mutableStateOf(true)

  /** The accent row opened by TalkBack's custom action, as a list to step through. */
  val accessibleRow = mutableStateOf<AccessibleRow?>(null)

  class AccessibleRow(val key: KbKey, val cells: List<String>)

  private var pendingPalette = false
  private var lastSpaceTap: Long? = null
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var hideJob: Job? = null

  /** What the text fields' "show" and "hide" reach (Compose's software keyboard controller). */
  val controller = object : SoftwareKeyboardController {
    override fun show() = this@SgKeyboard.show()
    override fun hide() = this@SgKeyboard.hide()
  }

  // The field

  /** A field took the focus: the keyboard comes up for it (or the palette, if the smiley asked for it). */
  fun attach(t: Target) {
    hideJob?.cancel()
    target.value = t
    val cls = t.info.inputType and InputType.TYPE_MASK_CLASS
    layer.value = if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE) KbLayer.NUMBERS else KbLayer.LETTERS
    umlaut.value = false
    accessibleRow.value = null
    lastSpaceTap = null
    palette.value = pendingPalette
    pendingPalette = false
    shown.value = true
    refresh()
  }

  /** The field lost the focus. The keyboard goes, unless another field takes the focus in the same moment. */
  fun detach(t: Target) {
    if (target.value !== t) return
    target.value = null
    hideJob?.cancel()
    hideJob = scope.launch {
      delay(60)
      if (target.value == null) close()
    }
  }

  fun show() {
    if (target.value == null) return
    palette.value = false
    shown.value = true
  }

  fun hide() {
    close()
  }

  private fun close() {
    shown.value = false
    palette.value = false
    accessibleRow.value = null
  }

  /** The smiley in a field: the palette for the focused field, or for the field [focus] focuses. */
  fun openPalette(focus: () -> Unit) {
    if (target.value != null) {
      palette.value = true
      shown.value = true
    } else {
      pendingPalette = true
      focus()
      // No field took the focus: nothing is pending any more
      scope.launch {
        delay(300)
        pendingPalette = false
      }
    }
  }

  /** At a lock: nothing of the keyboard's state stays (layer, caps lock, the `ä ö ü` key, the palette). */
  fun reset() {
    hideJob?.cancel()
    target.value = null
    shown.value = false
    palette.value = false
    layer.value = KbLayer.LETTERS
    shift.reset()
    shiftState.value = shift.state
    umlaut.value = false
    actionEnabled.value = true
    accessibleRow.value = null
    pendingPalette = false
    lastSpaceTap = null
  }

  // Reading the field (only what the rules of typing need, never kept)

  private fun before(n: Int): CharSequence = target.value?.connection?.getTextBeforeCursor(n, 0) ?: ""

  private fun autoCapitalAllowed(info: EditorInfo): Boolean {
    val type = info.inputType
    if (type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
    return when (type and InputType.TYPE_MASK_VARIATION) {
      InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
      InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_URI -> false
      else -> true
    }
  }

  /** The automatic capital and the action key follow the text before the cursor. */
  fun refresh() {
    val t = target.value ?: return
    shift.follow(autoCapitalAllowed(t.info) && KbEditing.sentenceStart(before(64)))
    shiftState.value = shift.state
    val action = t.info.imeOptions and EditorInfo.IME_MASK_ACTION
    actionEnabled.value = when (action) {
      EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_GO -> hasText(t.connection)
      else -> true
    }
  }

  private fun hasText(ic: InputConnection): Boolean =
    (ic.getTextBeforeCursor(1, 0)?.isNotEmpty() == true) || (ic.getTextAfterCursor(1, 0)?.isNotEmpty() == true)

  // The keys

  private fun edit(block: (InputConnection) -> Unit) {
    val ic = target.value?.connection ?: return
    ic.beginBatchEdit()
    try {
      block(ic)
    } finally {
      ic.endBatchEdit()
    }
    refreshSoon()
  }

  /**
   * Compose's fields take an edit in their next frame, so the text before the cursor is read again
   * then; a view's field has it at once.
   */
  private fun refreshSoon() {
    refresh()
    scope.launch {
      delay(40)
      refresh()
    }
  }

  fun commit(text: String) = edit { it.commitText(text, 1) }

  /** A letter key's result: Shift and the `ä ö ü` key apply to a plain tap and to the accent row in lower case. */
  fun typeLetter(r: KbPress.Result) {
    var text = r.text
    if (umlaut.value) {
      KbAccents.umlaut(text)?.let { text = it }
      umlaut.value = false
    }
    if (r.shiftable && shift.capitals) text = KbAccents.capital(text)
    shift.used()
    commit(text)
  }

  /** Any other key's tap, the same for touch and TalkBack. */
  fun tap(key: KbKey) {
    val now = SystemClock.uptimeMillis()
    if (key.kind != KbKind.SPACE) lastSpaceTap = null
    when (key.kind) {
      KbKind.CHAR -> if (key.isLetter) typeLetter(KbPress.Result(key.text, shiftable = true)) else commit(key.text)
      KbKind.SHIFT -> {
        shift.tap(now)
        shiftState.value = shift.state
      }
      KbKind.DELETE -> delete()
      KbKind.SPACE -> space(now)
      KbKind.LAYER -> {
        layer.value = key.target ?: KbLayer.LETTERS
        if (layer.value != KbLayer.LETTERS) umlaut.value = false
      }
      KbKind.UMLAUT -> if (layer.value != KbLayer.LETTERS) {
        layer.value = KbLayer.LETTERS
        umlaut.value = true
      } else umlaut.value = !umlaut.value
      KbKind.ACTION -> action()
      KbKind.RETURN -> commit("\n")
      KbKind.SPACER -> {}
    }
  }

  fun delete() = edit { ic ->
    val sel = ic.getSelectedText(0)
    if (!sel.isNullOrEmpty()) ic.commitText("", 1)
    else {
      val n = KbEditing.graphemeLength(ic.getTextBeforeCursor(32, 0) ?: "")
      if (n > 0) ic.deleteSurroundingText(n, 0)
    }
  }

  fun deleteWords(words: Int) {
    if (words <= 0) return
    edit { ic ->
      val before = ic.getTextBeforeCursor(4096, 0) ?: ""
      val n = KbEditing.wordsLength(before, words)
      if (n > 0) ic.deleteSurroundingText(n, 0)
    }
  }

  private fun space(now: Long) {
    val since = lastSpaceTap?.let { now - it }
    if (KbEditing.doubleSpace(before(8), since)) {
      edit {
        it.deleteSurroundingText(1, 0)
        it.commitText(". ", 1)
      }
      lastSpaceTap = null
    } else {
      commit(" ")
      lastSpaceTap = now
    }
  }

  /** The space bar's slide: the cursor moves by [steps] characters (a surrogate pair counts as one). */
  fun moveCursor(steps: Int) {
    if (steps == 0) return
    val ic = target.value?.connection ?: return
    val et = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return
    val text = et.text ?: return
    val pos = (et.selectionEnd).coerceIn(0, text.length)
    val next = try {
      Character.offsetByCodePoints(text, pos, steps)
    } catch (e: IndexOutOfBoundsException) {
      if (steps < 0) 0 else text.length
    }
    val abs = et.startOffset + next.coerceIn(0, text.length)
    ic.setSelection(abs, abs)
    lastSpaceTap = null
    refresh()
  }

  /** The action key: the page's action, or a new line in a field of several lines without one. */
  fun action() {
    val t = target.value ?: return
    if (!actionEnabled.value) return
    if (actsAsReturn(t.info)) commit("\n")
    else t.connection.performEditorAction(actionOf(t.info))
  }

  fun actionOf(info: EditorInfo): Int {
    val a = info.imeOptions and EditorInfo.IME_MASK_ACTION
    return if (a == EditorInfo.IME_ACTION_UNSPECIFIED || a == EditorInfo.IME_ACTION_NONE) EditorInfo.IME_ACTION_DONE else a
  }

  /** A field of several lines without an action of its own: the action key is a return key. */
  fun actsAsReturn(info: EditorInfo): Boolean {
    val multi = info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
    val a = info.imeOptions and EditorInfo.IME_MASK_ACTION
    return multi && (a == EditorInfo.IME_ACTION_UNSPECIFIED || a == EditorInfo.IME_ACTION_NONE || info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0)
  }

  /** An emoji from the palette. */
  fun typeEmoji(emoji: String) {
    commit(emoji)
    SgTyping.used(emoji)
  }

  // Haptics: a short tick per key press, never when the open root switched it off

  private val vibrator: Vibrator? by lazy {
    val c = androidAppContext
    if (Build.VERSION.SDK_INT >= 31) (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    else @Suppress("DEPRECATION") (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
  }

  fun tick() {
    if (!SgTyping.haptics.value) return
    val v = vibrator ?: return
    if (!v.hasVibrator()) return
    runCatching {
      if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
      else v.vibrate(VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE))
    }
  }

  // TalkBack

  /** The custom action "Accents": the row opens as a list TalkBack steps through. */
  fun openAccessibleRow(key: KbKey) {
    val cells = KbAccents.cells(key.text, shift.capitals) ?: return
    accessibleRow.value = AccessibleRow(key, cells)
  }

  fun typeFromAccessibleRow(cell: String) {
    accessibleRow.value = null
    umlaut.value = false
    shift.used()
    commit(cell)
  }

}
