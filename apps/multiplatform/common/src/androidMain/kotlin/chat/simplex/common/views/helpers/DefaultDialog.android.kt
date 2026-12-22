package chat.simplex.common.views.helpers

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import chat.simplex.common.simplego.text.SgEvenFontScale

@Composable
actual fun DefaultDialog(
  onDismissRequest: () -> Unit,
  content: @Composable () -> Unit
) {
  Dialog(
    onDismissRequest = onDismissRequest
  ) {
    // SimpleGo (B35b): a dialog is a window of its own and gets the system's density again
    SgEvenFontScale(content)
  }
}
