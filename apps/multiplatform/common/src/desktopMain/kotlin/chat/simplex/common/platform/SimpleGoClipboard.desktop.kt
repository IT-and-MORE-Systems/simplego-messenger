package chat.simplex.common.platform

import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString

actual fun ClipboardManager.setSensitiveText(text: String) = setText(AnnotatedString(text))
