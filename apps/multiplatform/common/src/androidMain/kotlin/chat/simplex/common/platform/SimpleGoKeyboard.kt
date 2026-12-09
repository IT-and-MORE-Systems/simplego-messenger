package chat.simplex.common.platform

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * SimpleGo: the incognito keyboard. While it is on, every text field of the messenger asks the
 * system keyboard not to learn from what is typed (IME_FLAG_NO_PERSONALIZED_LEARNING): no
 * personal dictionary, no suggestions from earlier input. On by default (Sascha, 2026-11-26).
 * The setting is stored in [SimpleGoPreferences.FILE]; its switch comes with the new settings.
 */
object SimpleGoKeyboard {
  const val KEY_INCOGNITO = "incognito_keyboard"

  private fun prefs(context: Context) = context.getSharedPreferences(SimpleGoPreferences.FILE, Context.MODE_PRIVATE)

  fun incognito(context: Context = androidAppContext): Boolean = prefs(context).getBoolean(KEY_INCOGNITO, true)

  fun setIncognito(on: Boolean, context: Context = androidAppContext) {
    prefs(context).edit().putBoolean(KEY_INCOGNITO, on).apply()
  }

  /** Adds the flag to [editorInfo] while the incognito keyboard is on. */
  fun apply(editorInfo: EditorInfo, incognito: Boolean = incognito()) {
    if (incognito) editorInfo.imeOptions = editorInfo.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
  }
}

/** Every Compose text field in [content], dialogs included, gets the flag of [SimpleGoKeyboard]. */
@Composable
fun SimpleGoIncognitoKeyboard(content: @Composable () -> Unit) {
  InterceptPlatformTextInput(
    interceptor = { request, nextHandler ->
      val incognito = object : PlatformTextInputMethodRequest {
        override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
          request.createInputConnection(outAttributes).also { SimpleGoKeyboard.apply(outAttributes) }
      }
      nextHandler.startInputMethod(incognito)
    },
    content = content
  )
}
