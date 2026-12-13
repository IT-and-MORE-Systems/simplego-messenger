package chat.simplex.common.views.vault

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.CIFileStatus
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatItem
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.simplego.SimpleGoFileExit
import chat.simplex.common.simplego.SimpleGoFileReach
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.simpleGoBottomInset
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource

/**
 * B32: the sheets of the conversation that ask before a file goes: a file that the contact may not be
 * able to fetch (the first time in a conversation), and, in the same shape, the question before Share
 * and Save (the file leaves the messenger's protection). Mounted in the conversation next to the sheet of a held attachment.
 */
@Composable
fun SimpleGoFileSheets() {
  val reach = SimpleGoFileReach.question.value
  if (reach != null) {
    ChoiceSheet(
      key = reach,
      title = MR.strings.sx_reach_title,
      lines = listOf(MR.strings.sx_reach_line_server, MR.strings.sx_reach_line_contact),
      confirm = MR.strings.sx_reach_send_anyway,
      checkbox = null,
      onConfirm = { SimpleGoFileReach.send(reach) },
      onCancel = { SimpleGoFileReach.cancel() },
    )
  }
  val exit = SimpleGoFileExit.question.value
  if (exit != null) {
    val share = exit.kind == SimpleGoFileExit.Kind.SHARE
    ChoiceSheet(
      key = exit,
      title = MR.strings.sx_exit_title,
      lines = if (share) listOf(MR.strings.sx_exit_share_line_1, MR.strings.sx_exit_share_line_2) else listOf(MR.strings.sx_exit_save_line_1, MR.strings.sx_exit_save_line_2),
      confirm = if (share) MR.strings.sx_exit_share else MR.strings.sx_exit_save,
      checkbox = MR.strings.sx_exit_dont_ask,
      onConfirm = { dontAskAgain -> SimpleGoFileExit.confirm(exit, dontAskAgain) },
      onCancel = { SimpleGoFileExit.cancel() },
    )
  }
}

/**
 * A bottom sheet with a title, a few lines, an optional box ([checkbox], its label) and two buttons: the
 * confirming one ([confirm]) and "Cancel". [onConfirm] gets the state of the box.
 */
@Composable
internal fun ChoiceSheet(
  key: Any,
  title: StringResource,
  lines: List<StringResource>,
  confirm: StringResource,
  checkbox: StringResource?,
  onConfirm: (Boolean) -> Unit,
  onCancel: () -> Unit,
) {
  BackHandler { onCancel() }
  val rise = remember(key) { Animatable(0f) }
  LaunchedEffect(key) { rise.animateTo(1f, SimpleGo.stage()) }
  val checked = remember(key) { mutableStateOf(false) }
  val density = LocalDensity.current
  Box(
    Modifier.fillMaxSize().background(VaultColors.Scrim.copy(alpha = 0.6f * rise.value)).pointerInput(key) { detectTapGestures { onCancel() } },
    contentAlignment = Alignment.BottomCenter
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        .graphicsLayer { translationY = (1f - rise.value) * with(density) { 420.dp.toPx() } }
        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
        .background(VaultColors.Tile)
        .pointerInput(Unit) { detectTapGestures { } }
        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp + simpleGoBottomInset()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Box(Modifier.size(40.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(VaultColors.FreeSlotRing))
      Text(stringResource(title), style = simpleGoTextStyle(18f, SimpleGo.Text, FontWeight.SemiBold, align = TextAlign.Center, lineHeight = 24f / 18f))
      lines.forEach { line ->
        Text(stringResource(line), style = simpleGoTextStyle(15f, VaultColors.Count, FontWeight.Medium, align = TextAlign.Center, lineHeight = 21f / 15f))
      }
      if (checkbox != null) {
        Row(
          Modifier
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked.value, role = Role.Checkbox, onValueChange = { checked.value = it })
            .padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          VaultCheck(checked.value)
          Text(stringResource(checkbox), style = simpleGoTextStyle(15f, SimpleGo.Text, FontWeight.Medium))
        }
      }
      Spacer(Modifier.height(4.dp))
      VaultPill(stringResource(confirm), filled = true, modifier = Modifier.fillMaxWidth()) { onConfirm(checked.value) }
      VaultPill(stringResource(MR.strings.sx_vault_cancel), filled = false, modifier = Modifier.fillMaxWidth()) { onCancel() }
    }
  }
}

/**
 * The amber line under a file this phone sent that its contact may not be able to fetch: "May not reach
 * this contact (no Tor)". The ticks of the message stay (they belong to the message); the line says what
 * they do not cover. Nothing shows when the file server has a public host as well.
 */
@Composable
fun SimpleGoFileReachLine(chat: ChatInfo, item: ChatItem, alignEnd: Boolean) {
  if (!SimpleGoFileReach.enabled || item.file == null || !item.chatDir.sent) return
  // The server of the file is known once the upload is done (the status changes with every progress step before)
  val uploaded = item.file?.fileStatus is CIFileStatus.SndComplete
  val show = produceState(false, item.id, uploaded) { value = uploaded && SimpleGoFileReach.lineFor(chat, item) }.value
  if (!show) return
  Row(
    Modifier
      // As the Vault line: it takes no width and hangs from the bubble's edge
      .layout { m, c ->
        val p = m.measure(c.copy(minWidth = 0))
        layout(0, p.height) { p.place(if (alignEnd) -p.width else 0, 0) }
      }
      .padding(start = if (alignEnd) 0.dp else 10.dp, end = if (alignEnd) 10.dp else 0.dp, top = 4.dp, bottom = 2.dp)
      .padding(horizontal = 4.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    SimpleGoIconView(VaultIcons.Info, 15.dp, VaultColors.Meta)
    // Wraps: under a picture the line has the picture's width only, and no word of it may be cut off
    Text(
      stringResource(MR.strings.sx_reach_line),
      style = simpleGoTextStyle(13f, VaultColors.Meta, FontWeight.Medium, lineHeight = 17f / 13f, align = if (alignEnd) TextAlign.End else TextAlign.Start)
    )
  }
}
