package chat.simplex.common.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource

/**
 * SimpleGo: the tokens and motion of the approved main screen (Briefing B13b, design export).
 * Values are the ones of the design files and the briefing.
 */
object SimpleGo {
  val Gold = Color(0xFFD4AF37)
  val GoldLight = Color(0xFFF7E7A6)
  val Glint = Color(0xFFFFF3C4)
  val Background = Color(0xFF0A0A0B)
  val Surface = Color(0xFF161618)
  val Sheet = Color(0xFF0F0F11)
  val DiscTop = Color(0xFF2A2416)
  val RouteLine = Color(0xFF3A321C)
  val Text = Color(0xFFF2F2F2)
  val Secondary = Color(0xFF9C9CA3)
  val SecondaryStrong = Color(0xFFB4B4BA)
  val Warning = Color(0xFFFB923C)
  val Hairline = Color(0xFF1E1E21)
  val OnGold = Color(0xFF0A0A0B)
  val QrGround = Color(0xFFF2F2F2)
  val ScanGround = Color(0xFF050506)
  val ScanLight = Color(0xFF16140D)

  // Template release 1 (B35): every colour of the release that is not above
  /** The starry sky (section 2): its ground and the tints of the stars. */
  val SkyGround = Color(0xFF06070A)
  val StarWhite = Color(0xFFFFFFFF)
  val StarBlue = Color(0xFFD6E2FF)
  val StarDeepBlue = Color(0xFFBED2FF)
  val StarWarm = Color(0xFFFFECC8)
  /** The gold of a filled ring, top and bottom, and the rim and icon of GO past the threshold. */
  val GoldTop = Color(0xFFEACB6B)
  val GoldLow = Color(0xFFB8952A)
  val GoldArmed = Color(0xFFF0D77A)
  /** The ground of a ring icon, and the glyph on a filled one. */
  val RingGround = Color(0xFF14120C)
  val OnGoldGlyph = Color(0xFF1A160C)
  /** Dividers inside rows of cells. */
  val CellDivider = Color(0xFF26262A)
  /** The label of a tile. */
  val Label = Color(0xFFE8E2CC)
  val TextSoft = Color(0xFFC9C9CE)

  // The Dock (Phone handover 16)
  val CloseRed = Color(0xFFE8857B)
  /** The ground of a ring in [CloseRed]. */
  val RedGround = Color(0xFF1A1110)
  val Amber = Color(0xFFF2A23A)
  val AmberText = Color(0xFFF2C88A)
  val CloseTop = Color(0xFF19191C)
  val CloseLow = Color(0xFF111113)
  val CloseLine = Color(0xFF2E2E33)
  val FreeRing = Color(0xFF34343A)
  val HowBorder = Color(0xFF232327)
  val DotOff = Color(0xFF3A3A40)
  /** Offline: rim, word and ground of GO; [Offline] is also the label of a free slot. */
  val Offline = Color(0xFF4A4A50)
  val OfflineText = Color(0xFF8A8A92)
  val OfflineDiscTop = Color(0xFF1E1E22)
  /** The globe in GO while Tor connects. */
  val TorLand = Color(0xFFB98BDC)
  val TorGround = Color(0xFF1F132B)

  // The header bar, the section row and the level-2 pages (sections 4 to 7)
  val BarOpen = Color(0xFF121214)
  val RowLow = Color(0xFF0C0C0E)
  val Dim = Color(0xFF000000)
  val BarPressed = Color(0xFF1C1C1F)
  val TorDot = Color(0xFFC9A5DF)
  val TorGlow = Color(0xFF7D4698)
  /** A tile that steps back while a level-2 page is open: its ring and its label. */
  val GoldDim = Color(0xFF6B5418)
  /** The ring of an App that is switched off. */
  val GoldOff = Color(0xFF4A3D16)
  /** The status of an App in use, and the track of a switch that is off. */
  val Active = Color(0xFF8FD9A8)
  val SwitchOff = Color(0xFF2A2A2E)
  val LabelDim = Color(0xFF8A8578)
  val Unit = Color(0xFFB4B4BB)
  val Technical = Color(0xFF6E6E76)

  /** The springs of the briefing (stiffness, damping ratio). */
  fun <T> stage(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 260f)
  fun <T> press(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 700f)
  fun <T> go(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 320f)
  fun <T> item(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 150f)
  fun <T> msg(): SpringSpec<T> = spring(dampingRatio = 0.78f, stiffness = 220f)

  /** The dark ground of round elements: radial from #2A2416 at the top to #0F0F11 (120% x 140% at 50% 0%, 0% to 70%). */
  fun discBrush(width: Float, height: Float): Brush = Brush.radialGradient(
    0f to DiscTop, 0.7f to Sheet, 1f to Sheet,
    center = Offset(width / 2, 0f),
    radius = maxOf(width * 1.2f, height * 1.4f, 1f)
  )
}

/** The dark disc ground as a background. */
fun Modifier.simpleGoDisc(shape: Shape = CircleShape): Modifier =
  clip(shape).drawBehind { drawRect(SimpleGo.discBrush(size.width, size.height)) }

/**
 * The "Leuchtring" icon: a circle with a gold ring (2 dp, 2.5 dp from 52 dp up; never thinner
 * than 2 dp), the dark disc ground, a gold glow of 14 dp at 25 %, and the line icon in
 * #F7E7A6 with a small gold glow.
 */
@Composable
fun Leuchtring(icon: SimpleGoIcon, size: Dp, iconSize: Dp = if (size >= 52.dp) 24.dp else if (size >= 42.dp) 22.dp else 20.dp, modifier: Modifier = Modifier) {
  val ring = if (size >= 52.dp) 2.5.dp else 2.dp
  Box(
    modifier
      .size(size)
      .simpleGoGlow(14.dp, SimpleGo.Gold.copy(alpha = 0.25f))
      .simpleGoDisc()
      .border(ring, SimpleGo.Gold, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    GlowingLineIcon(icon, iconSize, SimpleGo.GoldLight)
  }
}

/** A line icon with a small gold glow (CSS "drop-shadow 0 0 4px gold 80 %"). */
@Composable
fun GlowingLineIcon(icon: SimpleGoIcon, size: Dp, color: Color, modifier: Modifier = Modifier) {
  Box(modifier.size(size), contentAlignment = Alignment.Center) {
    // The glow: the icon drawn wider in gold at low alpha, behind the icon itself
    SimpleGoIconView(SimpleGoIcon(icon.strokeWidth * 3.2f, icon.paths, icon.viewport), size, SimpleGo.Gold.copy(alpha = 0.28f))
    SimpleGoIconView(icon, size, color)
  }
}

/** The SimpleGo mark: simplego-mark-gold.svg, imported unchanged as an image resource. */
@Composable
fun SimpleGoMark(size: Dp, modifier: Modifier = Modifier) {
  Image(painterResource(MR.images.simplego_mark_gold), contentDescription = null, modifier = modifier.size(size))
}

/** The SimpleGo wordmark: simplego-wordmark.svg, imported unchanged, [height] high at its own aspect ratio. */
@Composable
fun SimpleGoWordmark(height: Dp, modifier: Modifier = Modifier) {
  val painter = painterResource(MR.images.simplego_wordmark)
  val ratio = painter.intrinsicSize.width / painter.intrinsicSize.height
  Image(painter, contentDescription = "SimpleGo", modifier = modifier.height(height).aspectRatio(ratio))
}
