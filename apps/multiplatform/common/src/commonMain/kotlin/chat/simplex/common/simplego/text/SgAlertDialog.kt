package chat.simplex.common.simplego.text

import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/*
 * Compose's alert dialogs with the messenger's text size (B35b): a dialog is a window of its own and gets the
 * system's density again, so each of its parts is wrapped. Same names and parameters: a file only imports these.
 */

private fun even(content: (@Composable () -> Unit)?): (@Composable () -> Unit)? = content?.let { { SgEvenFontScale(it) } }

@Composable
fun AlertDialog(
  onDismissRequest: () -> Unit,
  buttons: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  title: (@Composable () -> Unit)? = null,
  text: @Composable (() -> Unit)? = null,
  shape: Shape = MaterialTheme.shapes.medium,
) = androidx.compose.material.AlertDialog(onDismissRequest, buttons = { SgEvenFontScale(buttons) }, modifier, even(title), even(text), shape)

@Composable
fun AlertDialog(
  onDismissRequest: () -> Unit,
  confirmButton: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  dismissButton: @Composable (() -> Unit)? = null,
  title: @Composable (() -> Unit)? = null,
  text: @Composable (() -> Unit)? = null,
  shape: Shape = MaterialTheme.shapes.medium,
) = androidx.compose.material.AlertDialog(onDismissRequest, confirmButton = { SgEvenFontScale(confirmButton) }, modifier, even(dismissButton), even(title), even(text), shape)
