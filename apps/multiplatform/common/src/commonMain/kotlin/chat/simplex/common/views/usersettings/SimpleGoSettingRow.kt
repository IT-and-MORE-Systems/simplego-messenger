package chat.simplex.common.views.usersettings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.DEFAULT_PADDING

/**
 * SimpleGo (phone): the title and the content (a switch, a selection) of a settings row, so that
 * the title never breaks inside a word (B27b, "Bestätigungen senden" in the German contact info).
 * As upstream the content takes at most [contentMaxWidth] at the end of the row and the title the
 * rest. When the rest is narrower than the title's longest word, or the content is wider than
 * [contentMaxWidth], the title takes the whole width and the content goes below it, at the end, as
 * wide as it needs; no text is shortened (B35e: "Voreinstellung (Ja)" in Extra large).
 */
@Composable
fun RowScope.SimpleGoSettingTitleAndContent(text: String, textColor: Color, contentMaxWidth: Dp, content: @Composable RowScope.() -> Unit) {
  val padding = with(LocalDensity.current) { 6.sp.toDp() }
  Layout(
    content = {
      Text(text, Modifier.padding(vertical = padding), color = textColor)
      Row { content() }
    },
    modifier = Modifier.weight(1f)
  ) { measurables, constraints ->
    val width = constraints.maxWidth
    val spacer = DEFAULT_PADDING.roundToPx()
    val title = measurables[0]
    val value = measurables[1].measure(Constraints(maxWidth = width))
    val besideWidth = (width - value.width - spacer).coerceAtLeast(0)
    // Beside the content only if the content keeps to its share and the title's longest word fits beside it
    if (value.width <= contentMaxWidth.roundToPx() && title.minIntrinsicWidth(Constraints.Infinity) <= besideWidth) {
      val t = title.measure(Constraints(minWidth = besideWidth, maxWidth = besideWidth))
      val height = maxOf(t.height, value.height, constraints.minHeight)
      layout(width, height) {
        t.placeRelative(0, (height - t.height) / 2)
        value.placeRelative(width - value.width, (height - value.height) / 2)
      }
    } else {
      val t = title.measure(Constraints(maxWidth = width))
      val height = maxOf(t.height + value.height + padding.roundToPx(), constraints.minHeight)
      layout(width, height) {
        t.placeRelative(0, 0)
        value.placeRelative(width - value.width, t.height)
      }
    }
  }
}
