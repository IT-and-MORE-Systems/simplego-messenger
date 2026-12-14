package chat.simplex.common.simplego.keyboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.SimpleGoIconView
import chat.simplex.common.ui.theme.SimpleGoIcons
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * B33: the smiley at the start of a field where an emoji makes sense (Phone handover 4.4, 15.6). One tap
 * opens the emoji palette for that field, also when it is empty; [focus] gives the field the focus if
 * it has none. Shown only where the own keyboard is (Android); nothing on the desktop.
 */
@Composable
fun SgEmojiSmiley(focus: () -> Unit, modifier: Modifier = Modifier, size: Dp = 36.dp, color: Color = SimpleGo.Gold) {
  if (!SgTyping.enabled) return
  val label = stringResource(MR.strings.sx_kb_emojis)
  Box(
    modifier
      .size(size)
      .clip(CircleShape)
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { SgTyping.openPalette(focus) }
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center
  ) {
    SimpleGoIconView(SimpleGoIcons.ReactionSmile, 22.dp, color)
  }
}
