package chat.simplex.common.simplego.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.drawSimpleGoDiscGlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** A star of the sky: its top left corner and its size in u, its tint, and its twinkle in seconds. */
class SgSkyStar(val x: Float, val y: Float, val size: Float, val color: Color, val period: Float, val offset: Float) {
  /** The largest 7 % carry a glow. */
  val glows: Boolean get() = size > SgSky.GLOW_FROM
}

/** The shooting star of a large area: where it starts in u, how often it comes, in seconds. */
class SgSkyMeteor(val x: Float, val y: Float, val period: Float, val offset: Float)

/**
 * The starry sky (template release 1, section 2, the Phone's canvas "MainSky"): few small stars with a slow
 * twinkle and drift, and in a large area a rare shooting star. The field is the preview's own: the same
 * generator with the same seed draws the same stars in an area of the same size. Everything in u and
 * seconds; [SgSkyView] draws it. Since B35c nothing in the messenger shows it: the grounds are plain until the
 * page Backgrounds makes it an option (B37).
 */
object SgSky {
  const val STARS = 32f
  const val STARS_AREA = 480f * 104f
  const val MIN_STARS = 4
  const val GLOW_FROM = 2.3f
  const val GLOW_ALPHA = 0.35f
  const val METEOR_AREA = 20000f
  const val METEOR_LENGTH = 70f
  const val METEOR_TRAVEL = 170f
  const val METEOR_ANGLE = -155f
  const val METEOR_ALPHA = 0.85f
  const val DRIFT_S = 40f
  /** The field is 6 u larger than the area on every side, so that the drift never shows its edge. */
  const val MARGIN = 6f
  private const val SEED = 7L

  // White 50 %, two blues 30 % and 10 %, warm 10 %
  private val tints = List(5) { SimpleGo.StarWhite } + List(3) { SimpleGo.StarBlue } + SimpleGo.StarDeepBlue + SimpleGo.StarWarm

  /** The CSS ease-in-out of the twinkle and the drift. */
  private val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

  class Field(val stars: List<SgSkyStar>, val meteor: SgSkyMeteor?)

  /** The stars of an area of [width] x [height] u. */
  fun field(width: Float, height: Float): Field {
    var seed = SEED
    fun rnd(): Float {
      seed = (seed * 16807L) % 2147483647L
      return ((seed - 1).toDouble() / 2147483646.0).toFloat()
    }
    val n = max(MIN_STARS, (STARS * width * height / STARS_AREA).roundToInt())
    val w = width + 2 * MARGIN
    val h = height + 2 * MARGIN
    val stars = List(n) {
      val r = rnd()
      val size = if (r < 0.75f) 0.7f + rnd() * 0.6f else if (r < 0.93f) 1.4f + rnd() * 0.8f else 2.4f + rnd() * 0.8f
      val tint = tints[(rnd() * tints.size).toInt().coerceAtMost(tints.lastIndex)]
      val alpha = 0.45f + rnd() * 0.53f
      val x = rnd() * w - MARGIN
      val y = rnd() * h - MARGIN
      SgSkyStar(x, y, size, tint.copy(alpha = alpha), period = 2.4f + rnd() * 4f, offset = rnd() * 6f)
    }
    val meteor = if (width * height > METEOR_AREA) {
      SgSkyMeteor(x = (0.55f + rnd() * 0.35f) * width, y = (0.05f + rnd() * 0.3f) * height, period = 18f + rnd() * 10f, offset = rnd() * 20f)
    } else null
    return Field(stars, meteor)
  }

  /** There and back, each way in [period] seconds with ease-in-out: 0 to 1. */
  private fun alternate(t: Float, period: Float): Float {
    val turns = t / period
    val n = floor(turns)
    val f = turns - n
    return easeInOut.transform(if (n.toLong() % 2L == 0L) f else 1f - f)
  }

  /** The opacity of [star] at [t] seconds, 0.45 to 1. */
  fun twinkle(star: SgSkyStar, t: Float): Float = 0.45f + 0.55f * alternate(t + star.offset, star.period)

  /** How far the whole field has drifted at [t] seconds, in u: 6 u to each side, 3 u up to 4 u down. */
  fun drift(t: Float): Offset {
    val k = alternate(t, DRIFT_S)
    return Offset(-6f + 12f * k, -3f + 7f * k)
  }

  /** The shooting star at [t] seconds: its opacity and its way in u; opacity 0 while there is none. */
  fun meteor(m: SgSkyMeteor, t: Float): Pair<Float, Float> {
    val turns = (t + m.offset) / m.period
    val f = turns - floor(turns)
    val alpha = when {
      f <= 0.78f || f >= 0.92f -> 0f
      f < 0.80f -> (f - 0.78f) / 0.02f
      else -> 1f - (f - 0.80f) / 0.12f
    }
    return alpha to METEOR_TRAVEL * ((f - 0.78f) / 0.14f).coerceIn(0f, 1f)
  }
}

/**
 * The starry sky over the whole of its place, drawn as shapes at the device's resolution, 1 u = [u]. It moves
 * only while [running]; while it does not, and while Android's animations are off (reduced motion), the stars
 * stand still, nothing is drawn again and there is no shooting star under way.
 */
@Composable
fun SgSkyView(u: Dp, running: Boolean, modifier: Modifier = Modifier) {
  // Seconds of motion so far; kept while the sky stands still, so that it goes on where it was
  val time = remember { mutableFloatStateOf(0f) }
  val moving = remember { mutableStateOf(false) }
  if (running) {
    LaunchedEffect(Unit) {
      val scale = coroutineContext[MotionDurationScale]
      snapshotFlow { (scale?.scaleFactor ?: 1f) > 0f }.collectLatest { motion ->
        moving.value = motion
        if (!motion) return@collectLatest
        var last = withFrameNanos { it }
        while (true) {
          val now = withFrameNanos { it }
          time.floatValue += ((now - last) / 1e9f).coerceIn(0f, 0.1f)
          last = now
        }
      }
    }
  }
  BoxWithConstraints(modifier) {
    val w = maxWidth / u
    val h = maxHeight / u
    val field = remember(w, h) { SgSky.field(w, h) }
    Canvas(Modifier.fillMaxSize()) { drawSky(field, time.floatValue, u.toPx(), meteor = moving.value) }
  }
}

private fun DrawScope.drawSky(field: SgSky.Field, t: Float, px: Float, meteor: Boolean) = clipRect {
  drawRect(SimpleGo.SkyGround)
  val drift = SgSky.drift(t)
  for (star in field.stars) {
    val alpha = star.color.alpha * SgSky.twinkle(star, t)
    val r = star.size / 2f
    val c = Offset((star.x + drift.x + r) * px, (star.y + drift.y + r) * px)
    // CSS "box-shadow: 0 0 (2 x size) (0.4 x size)"
    if (star.glows) {
      drawSimpleGoDiscGlow(c, (r + star.size * 0.4f) * px, blur = star.size * 2f * px, star.color.copy(alpha = SgSky.GLOW_ALPHA * SgSky.twinkle(star, t)))
    }
    drawCircle(star.color.copy(alpha = alpha), r * px, c)
  }
  val m = field.meteor
  if (meteor && m != null) {
    val (alpha, way) = SgSky.meteor(m, t)
    if (alpha > 0f) {
      val start = Offset(m.x * px, m.y * px)
      // Turned around the middle of its left end, then moved along its own line, its bright end first
      rotate(SgSky.METEOR_ANGLE, start + Offset(0f, px / 2f)) {
        val x = start.x - way * px
        val length = SgSky.METEOR_LENGTH * px
        val head = SimpleGo.StarWhite.copy(alpha = SgSky.METEOR_ALPHA * alpha)
        drawRect(Brush.horizontalGradient(listOf(head, head.copy(alpha = 0f)), startX = x, endX = x + length), Offset(x, start.y), Size(length, px))
      }
    }
  }
}
