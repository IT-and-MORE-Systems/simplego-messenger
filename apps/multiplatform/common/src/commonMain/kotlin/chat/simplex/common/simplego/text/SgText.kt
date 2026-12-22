package chat.simplex.common.simplego.text

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import chat.simplex.common.ui.theme.Inter
import chat.simplex.common.ui.theme.simpleGoTextStyle

/** The step of the text size that is in force. The platform sets it; the desktop has its own text size and stays at Normal. */
object SgText {
  val step = mutableStateOf(SgTextStep.NORMAL)
}

/**
 * A text style whose size is exact on screen: [size] in u of [u], whatever the font scale is. For the texts of
 * the table, which have the step in them already, and for what keeps its size in every step (the Dock).
 */
@Composable
fun sgExactTextStyle(
  size: Float,
  u: Dp,
  color: Color,
  weight: FontWeight = FontWeight.Normal,
  family: FontFamily = Inter,
  /** A multiple of the size, as in CSS. */
  lineHeight: Float? = null,
  /** In u. */
  letterSpacing: Float? = null,
  align: TextAlign = TextAlign.Start,
): TextStyle = with(LocalDensity.current) {
  simpleGoTextStyle(1f, color, weight, family, align = align).copy(
    fontSize = (u * size).toSp(),
    lineHeight = if (lineHeight != null) (u * (size * lineHeight)).toSp() else TextUnit.Unspecified,
    letterSpacing = if (letterSpacing != null) (u * letterSpacing).toSp() else TextUnit.Unspecified,
  )
}

/** [SgFit] for a Compose text: the size of its style, or the largest one below it at which the text fits. */
private data class SgFitAutoSize(private val size: TextUnit) : TextAutoSize {
  override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit =
    size * (SgFit.size(1f) { k -> !performLayout(constraints, text, size * k).let { it.hasVisualOverflow || (it.lineCount > 0 && it.isLineEllipsized(it.lineCount - 1)) } })
}

/** A text that is not cut: too long for its place it steps its own size down ([SgFit]) before it ends with three dots. */
@Composable
fun SgFitText(text: String, modifier: Modifier = Modifier, style: TextStyle, maxLines: Int = 1) {
  BasicText(text, modifier, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, autoSize = remember(style.fontSize) { SgFitAutoSize(style.fontSize) })
}

/**
 * The density with its font scale applied evenly. From Android 14 the system's own conversion makes a text the
 * less larger the larger it is; the steps of the messenger multiply every text by the same factor. A window of
 * its own (a dialog, a dropdown menu) gets the system's density again, so its content is wrapped too.
 */
@Composable
fun SgEvenFontScale(content: @Composable () -> Unit) {
  val d = LocalDensity.current
  CompositionLocalProvider(LocalDensity provides remember(d.density, d.fontScale) { Density(d.density, d.fontScale) }, content = content)
}
