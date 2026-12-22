package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.SimpleGoConnPhase
import chat.simplex.common.simplego.dock.DockValues
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.drawSimpleGoGlow
import kotlinx.coroutines.launch
import kotlin.math.pow

/**
 * GO while the app connects, variant H "Heartbeat" (Conn2H.dc.html, B28) with the globe of B34 (Phone
 * handover 16.9): the rim pulses, a turning globe takes the place of the word; connected, the globe fades
 * out in 260 ms, then GO springs in with one light ring and a flash of the glow; offline (and muted), rim
 * and word are grey without a glow and without a globe (MainOffline.dc.html).
 * The values are read where they are drawn, so the pulse redraws the button without recomposing it.
 * Nothing runs while the app is connected or offline; the frame clock stops with the screen.
 */
@Stable
class GoHeartbeat internal constructor() {
  /** 1: connecting (the rim pulses, the word is away); 0: the word shows. */
  internal val mix = Animatable(0f)

  /** The globe's opacity: 1 while connecting; it fades out in 260 ms once connected (B34). */
  internal val globe = Animatable(0f)

  /** 1: offline grey. */
  internal val grey = Animatable(0f)

  /** The time (ms) of the connect flash; [FLASH_END] at rest. */
  internal val flashMs = Animatable(FLASH_END)

  /** The rim pulse, 0 to 1 and back in 1.6 s, while connecting. */
  internal var pulse: State<Float>? = null

  private val p: Float get() = pulse?.value ?: 0f

  /** The rim pulse now, 0 to 1. */
  val pulseValue: Float get() = p
  private val flashing: Boolean get() = flashMs.value < FLASH_END

  /** The alpha of the rim. */
  val rimAlpha: Float get() = 1f - mix.value * (1f - (0.45f + 0.55f * p))

  /** The colour of the rim: gold, grey offline. */
  val rimColor: Color get() = lerp(SimpleGo.Gold, OfflineRim, grey.value)

  /** The outer ring (CSS spread), 0 to 6 (dp; u in the Dock). */
  val ring: Float get() = 6f * p * mix.value

  /** The glow: radius (dp; u in the Dock), colour with its alpha. */
  val glowRadius: Float
    get() {
      val t = flashMs.value
      return when {
        flashing && t < 360f -> lerpF(PULSE_LOW_GLOW, FLASH_GLOW, t / 360f)
        flashing -> lerpF(FLASH_GLOW, REST_GLOW, ((t - 360f) / 960f).coerceIn(0f, 1f))
        else -> lerpF(REST_GLOW, (10f + 16f * p) * PULSE_SCALE, mix.value)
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

  /** The globe. */
  val globeAlpha: Float get() = globe.value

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
      return if (t < 240f) lerpF(0.9f, 1.05f, t / 240f) else lerpF(1.05f, FLASH_RING_END, easeOut(((t - 240f) / 840f).coerceIn(0f, 1f)))
    }

  companion object {
    internal const val FLASH_END = 1320f
    /** At rest: "0 0 8 at 0.22" (template release 1, section 3). */
    private const val REST_GLOW = DockValues.GO_GLOW
    private const val REST_GLOW_ALPHA = DockValues.GO_GLOW_ALPHA
    /**
     * Every glow of GO fits inside the Dock by itself (Sascha): it is drawn out to 3 sigma (blur / 2) from
     * GO's edge, so a blur of 2 / 3 x (13 - 1) u ends at the lower edge of the Dock's 1 u line.
     */
    internal const val GLOW_MAX = 2f * (DockValues.GO_ABOVE - 1f) / 3f
    private const val FLASH_GLOW = GLOW_MAX
    /** The pulse while connecting: the design's blur of 10 to 26, scaled as a whole so that it fits too. */
    internal const val PULSE_SCALE = GLOW_MAX / 26f
    private const val PULSE_LOW_GLOW = 10f * PULSE_SCALE
    /** The light ring (4 u outside the rim, 3 u wide) grows to an outer radius of 44 u: 2 u inside the Dock's edge. */
    private const val FLASH_RING_END = (DockValues.GO_LINE - 2f) / (DockValues.GO_SIZE / 2f + 4f)
    val OfflineRim = SimpleGo.Offline
    val OfflineWord = SimpleGo.OfflineText
    val OfflineDiscTop = SimpleGo.OfflineDiscTop
    private val FlashGold = SimpleGo.GoldTop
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
  } else {
    hb.pulse = null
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
      hb.globe.snapTo(if (connecting) 1f else 0f)
      hb.grey.snapTo(if (phase == SimpleGoConnPhase.OFFLINE) 1f else 0f)
      return@LaunchedEffect
    }
    when (phase) {
      SimpleGoConnPhase.CONNECTING -> {
        launch { hb.grey.animateTo(0f, tween(300)) }
        launch { hb.globe.animateTo(1f, tween(240)) }
        hb.flashMs.snapTo(GoHeartbeat.FLASH_END)
        hb.mix.animateTo(1f, tween(240))
      }
      SimpleGoConnPhase.CONNECTED -> {
        launch { hb.grey.animateTo(0f, tween(300)) }
        if (was == SimpleGoConnPhase.CONNECTING) {
          // The connect moment: the globe fades out in 260 ms; then GO in with a spring, one light ring,
          // the glow flashes
          hb.globe.animateTo(0f, tween(260))
          hb.flashMs.snapTo(0f)
          launch { hb.mix.animateTo(0f, tween(240)) }
          hb.flashMs.animateTo(GoHeartbeat.FLASH_END, tween(GoHeartbeat.FLASH_END.toInt(), easing = LinearEasing))
        } else {
          launch { hb.globe.animateTo(0f, tween(240)) }
          hb.mix.animateTo(0f, tween(240))
        }
      }
      SimpleGoConnPhase.OFFLINE -> {
        hb.flashMs.snapTo(GoHeartbeat.FLASH_END)
        launch { hb.globe.animateTo(0f, tween(240)) }
        launch { hb.mix.animateTo(0f, tween(240)) }
        hb.grey.animateTo(1f, tween(300))
      }
    }
  }
  return hb
}

/**
 * The glow, the outer ring and the dark ground of the Dock's GO under [hb], for a button of [shape]
 * (round); every size in [u] of the Dock. Clips to the shape.
 */
fun Modifier.goHeartbeatGround(hb: GoHeartbeat, shape: Shape, u: Dp): Modifier =
  drawBehind { drawSimpleGoGlow((u * hb.glowRadius).toPx(), hb.glowColor, shape) }
    .goHeartbeatRing(hb, u)
    // The light ring of the connect moment, over the button and not clipped by it
    .drawWithContent {
      drawContent()
      val a = hb.flashAlpha
      if (a > 0f) {
        val w = (u * 3f).toPx()
        val inset = (u * 4f).toPx()
        val sc = hb.flashScale
        val width = (size.width + 2 * inset) * sc - w
        val height = (size.height + 2 * inset) * sc - w
        drawRoundRect(
          SimpleGo.Glint.copy(alpha = a),
          topLeft = Offset((size.width - width) / 2, (size.height - height) / 2),
          size = Size(width, height),
          cornerRadius = CornerRadius(height / 2),
          style = Stroke(w)
        )
      }
    }
    .clip(shape)
    .drawBehind { drawGoGround(hb, (u * DockValues.GO_RIM).toPx(), right = size.width) }

/**
 * GO's dark ground over this scope (the circle), on to [right] when GO is open: CSS "radial-gradient(120% 140%
 * at 50% 0%, #2A2416 0%, #0F0F11 70%)" in the padding box of the circle (inside the [rim]), an ellipse 1.2 x
 * its width and 1.4 x its height around its top centre, drawn as a circle of the vertical radius scaled
 * sideways. Grey offline.
 */
fun DrawScope.drawGoGround(hb: GoHeartbeat, rim: Float, right: Float) {
  val top = lerp(SimpleGo.DiscTop, GoHeartbeat.OfflineDiscTop, hb.grey.value)
  val ry = maxOf((size.height - 2 * rim) * 1.4f, 1f)
  val sx = maxOf((size.width - 2 * rim) * 1.2f, 1f) / ry
  val c = Offset(size.width / 2, rim)
  scale(sx, 1f, pivot = c) {
    drawRect(
      Brush.radialGradient(0f to top, 0.7f to SimpleGo.Sheet, 1f to SimpleGo.Sheet, center = c, radius = ry),
      topLeft = Offset(c.x - size.width / 2 / sx, 0f),
      size = Size((size.width / 2 + right - c.x) / sx, size.height)
    )
  }
}

/** The outer ring of the pulse (CSS spread 0 to 6 [u] at gold 10 %), outside the bounds of a round or pill button. */
fun Modifier.goHeartbeatRing(hb: GoHeartbeat, u: Dp = 1.dp): Modifier = drawBehind { drawGoRing(hb, u) }

/** [goHeartbeatRing] in this scope. */
fun DrawScope.drawGoRing(hb: GoHeartbeat, u: Dp) {
  val s = (u * hb.ring).toPx()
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
 * For a GO that keeps its own look (the conversation's GO of B17): its glow of [radius] dp in [color],
 * [offsetY] dp down (CSS "box-shadow: 0 [offsetY] [radius] [color]", the exact glow of
 * [drawSimpleGoGlow]), follows the state (the pulse while connecting, none offline), and the outer ring
 * pulses. With [follow] false (a recording) it is the plain glow.
 */
fun Modifier.goHeartbeatGlow(hb: GoHeartbeat, shape: Shape, radius: Float, color: Color, follow: Boolean, offsetY: Float = 0f): Modifier =
  if (!follow) {
    drawBehind { drawSimpleGoGlow(radius.dp.toPx(), color, shape, offsetY.dp.toPx()) }
  } else {
    drawBehind {
      val m = hb.mix.value
      val p = hb.pulseValue
      drawSimpleGoGlow(lerpF(radius, 10f + 16f * p, m).dp.toPx(), color.copy(alpha = lerpF(color.alpha, 0.15f + 0.30f * p, m) * (1f - hb.grey.value)), shape, offsetY.dp.toPx())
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
