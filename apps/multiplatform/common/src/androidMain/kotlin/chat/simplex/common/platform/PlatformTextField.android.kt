package chat.simplex.common.platform

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.*
import android.widget.EditText
import android.widget.TextView
import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.children
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.widget.doAfterTextChanged
import androidx.core.widget.doOnTextChanged
import chat.simplex.common.R
import chat.simplex.common.helpers.toURI
import chat.simplex.common.model.ChatController.appPrefs
import chat.simplex.common.model.ChatModel
import chat.simplex.common.simplego.keyboard.SgKeyboard
import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.ui.theme.CurrentColors
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.views.chat.*
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import java.lang.reflect.Field
import java.net.URI

@Composable
actual fun PlatformTextField(
  composeState: MutableState<ComposeState>,
  sendMsgEnabled: Boolean,
  disabledText: String?,
  sendMsgButtonDisabled: Boolean,
  textStyle: MutableState<TextStyle>,
  showDeleteTextButton: MutableState<Boolean>,
  placeholder: String,
  showVoiceButton: Boolean,
  onMessageChange: (ComposeMessage) -> Unit,
  onUpArrow: () -> Unit,
  onFilesPasted: (List<URI>) -> Unit,
  focusRequester: FocusRequester?,
  onDone: () -> Unit,
) {
  val cs = composeState.value
  val textColor = MaterialTheme.colors.onBackground
  val hintColor = MaterialTheme.colors.secondary
  // SimpleGo B17: inside the GO composer the field has no buttons of its own at its end
  val simpleGoField = LocalSimpleGoComposerField.current
  val padding = PaddingValues(0.dp, 7.dp, if (simpleGoField) 0.dp else 50.dp, 0.dp)
  val paddingStart = 0
  val paddingTop = with(LocalDensity.current) { 7.dp.roundToPx() }
  val paddingEnd = with(LocalDensity.current) { (if (simpleGoField) 0.dp else 50.dp).roundToPx() }
  val onDoneNow = rememberUpdatedState(onDone)
  val sendDisabledNow = rememberUpdatedState(sendMsgButtonDisabled)
  val paddingBottom = with(LocalDensity.current) { 7.dp.roundToPx() }
  var showKeyboard by remember { mutableStateOf(false) }
  var freeFocus by remember { mutableStateOf(false) }
  LaunchedEffect(cs.contextItem) {
    if (cs.contextItem is ComposeContextItem.QuotedItem) {
      delay(100)
      showKeyboard = true
    } else if (cs.contextItem is ComposeContextItem.EditingItem) {
      // Keyboard will not show up if we try to show it too fast
      delay(300)
      showKeyboard = true
    }
  }
  LaunchedEffect(sendMsgEnabled) {
    if (!sendMsgEnabled) {
      freeFocus = true
    }
  }
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect {
        freeFocus = true
      }
  }

  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  // SimpleGo (B35b): in pixels, from the messenger's own text size: a size in sp would go through Android's conversion
  val textSizePx = with(LocalDensity.current) { (textStyle.value.fontSize * appPrefs.fontScale.get()).toPx() }
  AndroidView(modifier = Modifier, factory = { context ->
    val editText = @SuppressLint("AppCompatCustomView") object: EditText(context) {
      override fun setOnReceiveContentListener(
        mimeTypes: Array<out String>?,
        listener: OnReceiveContentListener?
      ) {
        super.setOnReceiveContentListener(mimeTypes, listener)
      }

      // SimpleGo B33: the system's input method never gets a connection to this field and is never
      // started for it; the own keyboard types through [keyboardConnection]. Pictures from a system
      // keyboard (rich content) cannot arrive any more: there is no system keyboard.
      override fun onCreateInputConnection(editorInfo: EditorInfo): InputConnection? = null

      // True only while [keyboardConnection] builds the connection: TextView gives none to a view
      // that is no text editor, and the system must never see this view as one
      private var buildingOwnConnection = false

      override fun onCheckIsTextEditor(): Boolean = buildingOwnConnection

      /** The field's own connection, for the own keyboard only. */
      fun keyboardConnection(editorInfo: EditorInfo): InputConnection? {
        buildingOwnConnection = true
        val ic = try { super.onCreateInputConnection(editorInfo) } finally { buildingOwnConnection = false }
        return ic?.also { SimpleGoKeyboard.apply(editorInfo) }
      }

      override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        val start = minOf(text.length, minOf(selStart, selEnd))
        val end = minOf(text.length, maxOf(selStart, selEnd))
        onMessageChange(ComposeMessage(text.toString(), TextRange(start, end)))
        super.onSelectionChanged(start, end)
      }
    }
    editText.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    editText.maxLines = 16
    // SimpleGo B33: no suggestions, so the system's spell checker never reads the field
    editText.inputType = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or editText.inputType
    editText.showSoftInputOnFocus = false
    if (simpleGoField) {
      // SimpleGo B17: the keyboard's action key sends, as GO does; the text still wraps over several lines
      editText.setRawInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
      editText.imeOptions = EditorInfo.IME_ACTION_SEND
      editText.setHorizontallyScrolling(false)
      editText.maxLines = 6
      editText.setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_SEND) {
          if (!sendDisabledNow.value) onDoneNow.value()
          true
        } else false
      }
      editText.setOnKeyListener { _, keyCode, event ->
        if (keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN && !event.isShiftPressed) {
          if (!sendDisabledNow.value) onDoneNow.value()
          true
        } else false
      }
    }
    editText.setTextColor(textColor.toArgb())
    editText.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
    editText.background = ColorDrawable(Color.Transparent.toArgb())
    editText.textDirection = if (isRtl) EditText.TEXT_DIRECTION_LOCALE else EditText.TEXT_DIRECTION_ANY_RTL
    editText.setPaddingRelative(paddingStart, paddingTop, paddingEnd, paddingBottom)
    editText.setText(cs.message.text)
    editText.setSelection(cs.message.selection.start, cs.message.selection.end)
    editText.hint = placeholder
    editText.setHintTextColor(hintColor.toArgb())
    if (Build.VERSION.SDK_INT >= 29) {
      editText.textCursorDrawable?.let { DrawableCompat.setTint(it, SimpleGo.Gold.toArgb()) }
    } else {
      try {
        val f: Field = TextView::class.java.getDeclaredField("mCursorDrawableRes")
        f.isAccessible = true
        f.set(editText, R.drawable.edit_text_cursor)
      } catch (e: Exception) {
        Log.e(TAG, e.stackTraceToString())
      }
    }
    // SimpleGo B33: the field types with the own keyboard while it has the focus
    var keyboardTarget: SgKeyboard.Target? = null
    editText.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
      // shows keyboard when user had search field on ChatView focused before clicking on this text field
      // it still produce weird animation of closing/opening keyboard but the solution is to replace this Android EditText with Compose BasicTextField
      if (hasFocus) {
        val info = EditorInfo()
        editText.keyboardConnection(info)?.let { ic ->
          SgKeyboard.Target(ic, info, conversation = simpleGoField).also {
            keyboardTarget = it
            SgKeyboard.attach(it)
          }
        }
        showKeyboard = true
      } else {
        keyboardTarget?.let { SgKeyboard.detach(it) }
        keyboardTarget = null
      }
    }
    // A tap on the focused field brings the keys back (after Back closed them, or from the palette)
    editText.setOnTouchListener { v, ev ->
      if (ev.actionMasked == MotionEvent.ACTION_UP && v.hasFocus()) SgKeyboard.show()
      false
    }
    if (simpleGoField) SgTyping.focusComposer = { editText.requestFocus() }
    editText.doOnTextChanged { text, _, _, _ ->
      if (!composeState.value.inProgress) {
        onMessageChange(ComposeMessage(text.toString(), TextRange(minOf(editText.selectionStart, editText.selectionEnd), maxOf(editText.selectionStart, editText.selectionEnd))))
      } else if (text.toString() != composeState.value.message.text) {
        editText.setText(composeState.value.message.text)
        editText.setSelection(composeState.value.message.selection.start, composeState.value.message.selection.end)
      }
    }
    editText.doAfterTextChanged { text -> if (composeState.value.preview is ComposePreview.VoicePreview && text.toString() != "") editText.setText("") }
    val workaround = WorkaroundFocusSearchLayout(context)
    workaround.addView(editText)
    workaround.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    workaround
  }) {
    val it = it.children.first() as EditText
    it.setTextColor(textColor.toArgb())
    it.setHintTextColor(hintColor.toArgb())
    it.hint = placeholder
    it.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
    it.isFocusable = composeState.value.preview !is ComposePreview.VoicePreview
    it.isFocusableInTouchMode = it.isFocusable
    if (cs.message.text != it.text.toString() || cs.message.selection.start != it.selectionStart || cs.message.selection.end != it.selectionEnd) {
      it.setText(cs.message.text)
      it.setSelection(cs.message.selection.start, cs.message.selection.end)
    }
    if (showKeyboard) {
      it.requestFocus()
      // SimpleGo B33: the own keyboard, never the system's
      SgKeyboard.show()
      showKeyboard = false
    }
    if (freeFocus) {
      it.clearFocus()
      hideKeyboard(it)
      freeFocus = false
    }
    showDeleteTextButton.value = it.lineCount >= 4 && !cs.inProgress
  }
  if (composeState.value.preview is ComposePreview.VoicePreview) {
    ComposeOverlay(generalGetString(MR.strings.voice_message_send_text), textStyle, padding)
  } else if (disabledText != null) {
    ComposeOverlay(disabledText, textStyle, padding)
  }
}

@Composable
private fun ComposeOverlay(text: String, textStyle: MutableState<TextStyle>, padding: PaddingValues) {
  Text(
    text,
    Modifier.padding(padding),
    color = MaterialTheme.colors.secondary,
    style = textStyle.value.copy(fontStyle = FontStyle.Italic)
  )
}
