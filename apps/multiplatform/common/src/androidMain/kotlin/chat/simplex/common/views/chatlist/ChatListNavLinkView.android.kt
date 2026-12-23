package chat.simplex.common.views.chatlist

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import chat.simplex.common.platform.onRightClick
import chat.simplex.common.views.helpers.*

@Composable
actual fun ChatListNavLinkLayout(
  chatLinkPreview: @Composable () -> Unit,
  click: () -> Unit,
  dropdownMenuItems: (@Composable () -> Unit)?,
  showMenu: MutableState<Boolean>,
  disabled: Boolean,
  selectedChat: State<Boolean>,
  nextChatSelected: State<Boolean>,
) {
  // SimpleGo: the rows of the main views; the list draws the gap and the soft line between two rows
  val simpleGo = LocalSimpleGoChatRows.current
  val u = simpleGoDockUnit()
  var modifier: Modifier = Modifier.fillMaxWidth()
  if (simpleGo) modifier = modifier.padding(start = u * LocalSimpleGoRowLeft.current, end = u * SimpleGoRowValues.MARGIN).clip(RoundedCornerShape(u * SimpleGoRowValues.RADIUS))

  // A row of the main views opens nothing with a long press or a right click: its arrow folds it open (B35e)
  if (!disabled && simpleGo) modifier = modifier.sgNoLongTap().combinedClickable(enabled = LocalSimpleGoRowTaps.current, onClick = click)
  else if (!disabled) modifier = modifier
    .combinedClickable(onClick = click, onLongClick = { showMenu.value = true })
    .onRightClick { showMenu.value = true }
  Box(modifier) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .then(if (simpleGo) Modifier else Modifier.padding(start = 8.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)),
      verticalAlignment = Alignment.Top
    ) {
      chatLinkPreview()
    }
    if (dropdownMenuItems != null && !simpleGo) {
      DefaultDropdownMenu(showMenu, dropdownMenuItems = dropdownMenuItems)
    }
  }
  if (!simpleGo) Divider(Modifier.padding(horizontal = 8.dp))
}

/**
 * A finger that rests on a row opens nothing: after the long press time its release no longer counts as a tap.
 * There is no long press action, so nothing is offered to TalkBack and nothing vibrates; a drag still scrolls.
 */
private fun Modifier.sgNoLongTap(): Modifier = pointerInput(Unit) {
  awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
      do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
      } while (event.changes.any { it.pressed })
      true
    }
    if (released == null) do {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      event.changes.forEach { if (it.changedToUpIgnoreConsumed()) it.consume() }
    } while (event.changes.any { it.pressed })
  }
}
