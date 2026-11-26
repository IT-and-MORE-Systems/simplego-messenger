package chat.simplex.common.platform

import android.content.ClipData
import android.content.ClipDescription
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString

actual fun ClipboardManager.setSensitiveText(text: String) {
  val system = androidAppContext.getSystemService(android.content.ClipboardManager::class.java)
  if (system == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
    setText(AnnotatedString(text))
    return
  }
  // The label as the Compose clipboard uses it
  val clip = ClipData.newPlainText("plain text", text)
  clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
  system.setPrimaryClip(clip)
}
