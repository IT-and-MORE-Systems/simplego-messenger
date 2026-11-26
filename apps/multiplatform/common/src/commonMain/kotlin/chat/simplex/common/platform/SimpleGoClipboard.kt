package chat.simplex.common.platform

import androidx.compose.ui.platform.ClipboardManager

/**
 * SimpleGo: copies [text] that must not be shown by the system, such as a one-time link, which
 * carries our server's host. On Android 13 and later the clip is marked sensitive, so that the
 * clipboard preview does not show it in plain text; otherwise it is copied as [setText] does.
 */
expect fun ClipboardManager.setSensitiveText(text: String)
