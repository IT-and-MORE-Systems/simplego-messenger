package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.SimpleGoConnPhase
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.inflate
import kotlinx.coroutines.launch
import kotlin.math.pow

/**
 * GO while the app connects, variant H "Heartbeat" (Conn2H.dc.html, B28): the rim pulses, a pulse line
 * runs through the button instead of the word; connected, the line fades out and GO springs in with one
 * light ring and a flash of the glow; offline, rim and word are grey without a glow (MainOffline.dc.html).
 * The values are read where they are drawn, so the pulse redraws the button without recomposing it.
 * Nothing runs while the app is connected or offline; the frame clock stops with the screen.
 */
@Stable
class GoHeartbeat internal constructor() {
  /** 1: the line shows (connecting); 0: the word shows. */
  internal val mix = Animatable(0f)

  /** 1: offline grey. */
  internal val grey = Animatable(0f)

  /** The time (ms) of the connect flash; [FLASH_END] at rest. */
  internal val flashMs = Animatable(FLASH_END)

  /** The rim pulse, 0 to 1 and back in 1.6 s, while connecting. */
  internal var pulse: State<Float>? = null

  /** The dash offset of the trace (path units), 150 to -150 in 1.4 s, while connecting. */
  internal var trace: State<Float>? = null

  private val p: Float get() = pulse?.value ?: 0f

  /** The rim pulse now, 0 to 1. */
  val pulseValue: Float get() = p
  private val flashing: Boolean get() = flashMs.value < FLASH_END

  /** The alpha of the rim. */
  val rimAlpha: Float get() = 1f - mix.value * (1f - (0.45f + 0.55f * p))

  /** The colour of the rim: gold, grey offline. */
  val rimColor: Color get() = lerp(SimpleGo.Gold, OfflineRim, grey.value)

  /** The outer ring (CSS spread) in dp, 0 to 6. */
  val ring: Float get() = 6f * p * mix.value

  /** The glow: radius in dp, colour with its alpha. */
  val glowRadius: Float
    get() {
      val t = flashMs.value
      return when {
        flashing && t < 360f -> lerpF(PULSE_LOW_GLOW, 46f, t / 360f)
        flashing -> lerpF(46f, REST_GLOW, ((t - 360f) / 960f).coerceIn(0f, 1f))
        else -> lerpF(REST_GLOW, 10f + 16f * p, mix.value)
      }
    }

  val glowColor: Color
    get() {
      val t = flashMs.value
      val c = when {
        flashing && t < 360f -> lerp(SimpleGo.Gold.copy(alpha = 0.15f), FlashGold.copy(alpha = 0.85f), t / 360f)
        flashing -> lerp(FlashGold.copy(alpha = 0.85f), SimpleGo.Gold.copy(alpha = REST_GLOW_ALPHA), ((t - 360f) / 960f).coerceIn(0f, 1f))
        else -> SimpleGo.Gold.copy(alpha = lerpF(REST_GLOW_ALPHA, 0.15f + 0.30f * p, mix.value))
      }
      return c.copy(alpha = c.alpha * (1f - grey.value))
    }

  /** The pulse line. */
  val lineAlpha: Float get() = if (flashing) (1f - flashMs.value / 240f).coerceIn(0f, 1f) else mix.value

  /** The word GO. */
  val wordAlpha: Float get() = if (flashing) ((flashMs.value - 60f) / 420f).coerceIn(0f, 1f) else 1f - mix.value

  val wordScale: Float
    get() {
      val t = flashMs.value
      return when {
        !flashing -> 1f
        t < 60f -> 0.6f
        t < 480f -> lerpF(0.6f, 1.08f, easeOut((t - 60f) / 420f))
        t < 720f -> lerpF(1.08f, 1f, (t - 480f) / 240f)
        else -> 1f
      }
    }

  /** The light ring of the connect moment: alpha and scale. */
  val flashAlpha: Float
    get() {
      val t = flashMs.value
      return when {
        !flashing -> 0f
        t < 240f -> t / 240f
        t < 1080f -> 1f - (t - 240f) / 840f
        else -> 0f
      }
    }

  val flashScale: Float
    get() {
      val t = flashMs.value
      return if (t < 240f) lerpF(0.9f, 1.05f, t / 240f) else lerpF(1.05f, 1.35f, easeOut(((t - 240f) / 840f).coerceIn(0f, 1f)))
    }

  val traceOffset: Float get() = trace?.value ?: 0f

  companion object {
    internal const val FLASH_END = 1320f
    private const val REST_GLOW = 18f
    private const val REST_GLOW_ALPHA = 0.35f
    private const val PULSE_LOW_GLOW = 10f
    val OfflineRim = Color(0xFF4A4A50)
    val OfflineWord = Color(0xFF8A8A92)
    val OfflineDiscTop = Color(0xFF1E1E22)
    private val FlashGold = Color(0xFFEACB6B)
  }
}

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
private fun easeOut(t: Float) = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)

private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** The heartbeat of GO for [phase]. */
@Composable
fun rememberGoHeartbeat(phase: SimpleGoConnPhase): GoHeartbeat {
  val hb = remember { GoHeartbeat() }
  val connecting = phase == SimpleGoConnPhase.CONNECTING
  if (connecting) {
    val inf = rememberInfiniteTransition(label = "goHeartbeat")
    hb.pulse = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(800, easing = EaseInOut), RepeatMode.Reverse), label = "goPulse")
    hb.trace = inf.animateFloat(150f, -150f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "goTrace")
  } else {
    hb.pulse = null
    hb.trace = null
  }
  val first = remember { mutableStateOf(true) }
  val previous = remember { mutableStateOf(phase) }
  LaunchedEffect(phase) {
    val was = previous.value
    previous.value = phase
    if (first.value) {
      // As it is now, without a transition
      first.value = false
      hb.mix.snapTo(if (connecting) 1f else 0f)
      hb.grey.snapTo(if (phase == SimpleGoConnPhase.OFFLINE) 1f else 0f)
      return@LaunchedEffect
    }
    when (phase) {
      SimpleGoConnPhase.CONNECTING -> {
        launch { hb.grey.animateTo(0f, tween(300)) }
        hb.flashMs.snapTo(GoHeartbeat.FLASH_END)
        hb.mix.animateTo(1f, tween(240))
      }
      SimpleGoConnPhase.CONNECTED -> {
        launch { hb.grey.animateTo(0f, tween(300)) }
        if (was == SimpleGoConnPhase.CONNECTING) {
          // The connect moment: line out, GO in with a spring, one light ring, the glow flashes
          hb.flashMs.snapTo(0f)
          launch { hb.mix.animateTo(0f, tween(240)) }
          hb.flashMs.animateTo(GoHeartbeat.FLASH_END, tween(GoHeartbeat.FLASH_END.toInt(), easing = LinearEasing))
        } else {
          hb.mix.animateTo(0f, tween(240))
        }
      }
      SimpleGoConnPhase.OFFLINE -> {
        hb.flashMs.snapTo(GoHeartbeat.FLASH_END)
        launch { hb.mix.animateTo(0f, tween(240)) }
        hb.grey.animateTo(1f, tween(300))
      }
    }
  }
  return hb
}

/**
 * The glow, the outer ring and the dark ground of the button under [hb], for a button of [shape]
 * (round or a stretched pill); [extraGlow] in dp adds to the glow (the stretch). Clips to the shape.
 */
fun Modifier.goHeartbeatGround(hb: GoHeartbeat, shape: Shape, extraGlow: () -> Float = { 0f }): Modifier =
  drawBehind { drawGoGlow(hb.glowRadius + extraGlow(), hb.glowColor, shape) }
    .goHeartbeatRing(hb)
    // The light ring of the connect moment, over the button and not clipped
    .drawWithContent {
      drawContent()
      val a = hb.flashAlpha
      if (a > 0f) {
        val w = 3.dp.toPx()
        val inset = 4.dp.toPx()
        val sc = hb.flashScale
        val width = (size.width + 2 * inset) * sc - w
        val height = (size.height + 2 * inset) * sc - w
        drawRoundRect(
          FlashRing.copy(alpha = a),
          topLeft = Offset((size.width - width) / 2, (size.height - height) / 2),
          size = Size(width, height),
          cornerRadius = CornerRadius(height / 2),
          style = Stroke(w)
        )
      }
    }
    .clip(shape)
    .drawBehind {
      val top = lerp(SimpleGo.DiscTop, GoHeartbeat.OfflineDiscTop, hb.grey.value)
      drawRect(
        Brush.radialGradient(
          0f to top, 0.7f to SimpleGo.Sheet, 1f to SimpleGo.Sheet,
          center = Offset(size.width / 2, 0f),
          radius = maxOf(size.width * 1.2f, size.height * 1.4f, 1f)
        )
      )
    }

private val FlashRing = Color(0xFFFFF3C4)

/** The outer ring of the pulse (CSS spread 0 to 6 at gold 10 %), outside the bounds of a round or pill button. */
fun Modifier.goHeartbeatRing(hb: GoHeartbeat): Modifier = drawBehind {
  val s = hb.ring.dp.toPx()
  if (s > 0f) {
    val r = size.height / 2
    drawRoundRect(
      SimpleGo.Gold.copy(alpha = 0.10f),
      topLeft = Offset(-s / 2, -s / 2),
      size = Size(size.width + s, size.height + s),
      cornerRadius = CornerRadius(r + s / 2),
      style = Stroke(s)
    )
  }
}

/**
 * For a GO that keeps its own look (the conversation's GO of B17): its glow of [radius] dp in [color]
 * follows the state (the pulse while connecting, none offline), and the outer ring pulses. With
 * [follow] false (a recording) it is the plain glow.
 */
fun Modifier.goHeartbeatGlow(hb: GoHeartbeat, shape: Shape, radius: Float, color: Color, follow: Boolean): Modifier =
  if (!follow) {
    drawBehind { drawGoGlow(radius, color, shape) }
  } else {
    drawBehind {
      val m = hb.mix.value
      val p = hb.pulseValue
      drawGoGlow(lerpF(radius, 10f + 16f * p, m), color.copy(alpha = lerpF(color.alpha, 0.15f + 0.30f * p, m) * (1f - hb.grey.value)), shape)
    }.goHeartbeatRing(hb)
  }

/** The rim of [width] in [base], drawn inside the bounds; with [follow] it pulses while connecting and is grey offline. */
fun DrawScope.drawGoRimOver(hb: GoHeartbeat, base: Color, width: Float, follow: Boolean) {
  val color = if (follow) lerp(base, GoHeartbeat.OfflineRim, hb.grey.value).let { it.copy(alpha = it.alpha * hb.rimAlpha) } else base
  drawRoundRect(
    color,
    topLeft = Offset(width / 2, width / 2),
    size = Size(size.width - width, size.height - width),
    cornerRadius = CornerRadius((size.height - width) / 2),
    style = Stroke(width)
  )
}

/** The rim of [width] under [hb], drawn inside the bounds as a border is. */
fun DrawScope.drawGoRim(hb: GoHeartbeat, width: Float) {
  drawRoundRect(
    hb.rimColor.copy(alpha = hb.rimAlpha),
    topLeft = Offset(width / 2, width / 2),
    size = Size(size.width - width, size.height - width),
    cornerRadius = CornerRadius((size.height - width) / 2),
    style = Stroke(width)
  )
}

/** The glow as CSS "box-shadow: 0 0 [radius]dp [color]", as [chat.simplex.common.ui.theme.simpleGoGlow] draws it. */
private fun DrawScope.drawGoGlow(radius: Float, color: Color, shape: Shape) {
  val blur = radius.dp.toPx()
  if (blur <= 0f || color.alpha <= 0f) return
  val outline = shape.createOutline(size, layoutDirection, this)
  val layers = 24
  val layerAlpha = 1f - (1f - color.alpha).pow(1f / layers)
  val range = blur * 1.5f
  for (k in 0 until layers) {
    val e = range * (k + 0.5f) / layers - range / 2
    if (e <= 0f) continue
    val path = Path()
    when (outline) {
      is Outline.Rounded -> path.addRoundRect(outline.roundRect.inflate(e))
      is Outline.Rectangle -> path.addRoundRect(RoundRect(outline.rect.inflate(e), CornerRadius(e)))
      is Outline.Generic -> path.addPath(outline.path)
    }
    drawPath(path, color.copy(alpha = layerAlpha))
  }
}

private val PULSE_POINTS = listOf(8f to 52f, 34f to 52f, 40f to 40f, 46f to 66f, 52f to 30f, 58f to 58f, 62f to 52f, 92f to 52f)
private val PulseBase = Color(0x2EFFF3C4)
private val PulseTrace = Color(0xFFEACB6B)
private const val TRACE_WIDTH = 3f
private const val TRACE_GLOW_SIGMA = 4f
private const val TRACE_GLOW_ALPHA = 0.9f
private const val TRACE_GLOW_BANDS = 12

/**
 * The pulse line of variant H in a square of [side] px centred in the draw area: the path
 * "M8 52H34L40 40L46 66L52 30L58 58L62 52H92" in a 100 x 100 box, a faint base line (stroke 2.4) and
 * the live trace (#EACB6B, stroke 3, round, dash 70 gap 80, dash offset [offset]) with a glow of 4.
 */
fun DrawScope.drawGoPulseLine(side: Float, alpha: Float, offset: Float) {
  if (alpha <= 0f) return
  val s = side / 100f
  val ox = (size.width - side) / 2
  val oy = (size.height - side) / 2
  val path = Path().apply {
    PULSE_POINTS.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(ox + x * s, oy + y * s) else lineTo(ox + x * s, oy + y * s) }
  }
  drawPath(path, PulseBase, alpha = alpha, style = Stroke(2.4f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
  // The SVG dash offset: the pattern starts [offset] units into it; one period is 150
  val phase = (((offset % 150f) + 150f) % 150f) * s
  val dash = PathEffect.dashPathEffect(floatArrayOf(70f * s, 80f * s), phase)
  // The glow (CSS drop-shadow 4 at 90 %): nested strokes whose stacked alpha follows the blurred line
  val sigma = TRACE_GLOW_SIGMA * s * 100f / 72f
  val reach = TRACE_WIDTH * s / 2 + 3 * sigma
  var below = 0f
  for (j in 0 until TRACE_GLOW_BANDS) {
    val half = reach * (TRACE_GLOW_BANDS - j) / TRACE_GLOW_BANDS
    val mid = reach * (TRACE_GLOW_BANDS - j - 0.5f) / TRACE_GLOW_BANDS
    val target = TRACE_GLOW_ALPHA * blurredLineAlpha(mid, TRACE_WIDTH * s, sigma)
    if (target <= below) continue
    val a = 1f - (1f - target) / (1f - below)
    drawPath(path, PulseTrace, alpha = a * alpha, style = Stroke(2 * half, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
    below = target
  }
  drawPath(path, PulseTrace, alpha = alpha, style = Stroke(TRACE_WIDTH * s, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
}
