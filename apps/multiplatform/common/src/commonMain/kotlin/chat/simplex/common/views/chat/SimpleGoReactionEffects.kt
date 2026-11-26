package chat.simplex.common.views.chat

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.platform.isAppVisibleAndFocused
import chat.simplex.common.views.helpers.ModalManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * B15: the reaction effects of Gespraech.dc.html. A reaction of the contact on one of my messages
 * plays its effect once over the conversation, while the conversation is open and in front. One
 * effect at a time: a new one replaces the running one. Nothing loops.
 *
 * The particles are the ones of the artboard's `particles()` with the same random sequence, the
 * same keyframes (sg-rise, sg-burst, sg-ring, sg-fly) and timing functions. Positions of the
 * 390 x 844 artboard are scaled to the screen, sizes stay in dp. Everything is drawn in one canvas.
 */
object SimpleGoReactionEffects {
  private val _events = MutableSharedFlow<MREmojiChar>(extraBufferCapacity = 1)
  /** Effects to play; collected only while a conversation is composed, so nothing is kept for later. */
  val events: SharedFlow<MREmojiChar> = _events.asSharedFlow()

  /**
   * Called for every received `chatItemReaction` event. Plays only a reaction that was added by the
   * contact of a direct chat to my own message, in the conversation that is open and in front.
   */
  fun onReactionEvent(added: Boolean, reaction: ACIReaction) {
    if (!added) return
    val cInfo = reaction.chatInfo
    val r = reaction.chatReaction
    if (cInfo !is ChatInfo.Direct || r.chatDir !is CIDirection.DirectRcv || !r.chatItem.chatDir.sent) return
    if (chatModel.chatId.value != cInfo.id || !isAppVisibleAndFocused() || ModalManager.end.hasModalsOpen()) return
    val emoji = (r.reaction as? MsgReaction.Emoji)?.emoji ?: return
    _events.tryEmit(emoji)
  }
}

/** The end of an effect: the artboard clears it 3400 ms after it started. */
private const val EFFECT_MS = 3400L

private const val ARTBOARD_WIDTH = 390f
private const val ARTBOARD_HEIGHT = 844f

private enum class ParticleKind { HEART, STAR, DROP, RING, ROCKET, CHIP }
private enum class ParticleAnim { RISE, BURST, RING, FLY }

private class Particle(
  val kind: ParticleKind,
  val x: Float, val y: Float, val w: Float, val h: Float,
  val dx: Float, val dy: Float, val g: Float, val r: Float, val s: Float,
  val anim: ParticleAnim, val dur: Float, val delay: Float, val ease: Easing, val color: Color
)

private val EaseDefault = CubicBezierEasing(.2f, .8f, .2f, 1f)
private val EaseHeart = CubicBezierEasing(.3f, .6f, .4f, 1f)
private val EaseLaugh = CubicBezierEasing(.15f, .7f, .3f, 1f)
private val EaseRing = CubicBezierEasing(.2f, .7f, .3f, 1f)
private val EaseFly = CubicBezierEasing(.5f, 0f, .3f, 1f)

private val Gold = listOf(Color(0xFFD4AF37), Color(0xFFE2C25A), Color(0xFFF7E7A6), Color(0xFFBE9A2C))

/** The particles of the artboard for [type]; [seq] is the number of the effect, the seed of its random sequence. */
private fun particlesFor(type: MREmojiChar, seq: Int): List<Particle> {
  var seed = seq.toLong() * 9301 + 49297
  fun rnd(): Float { seed = (seed * 9301 + 49297) % 233280; return seed.toFloat() / 233280f }
  fun rr(a: Float, b: Float): Float = a + (b - a) * rnd()
  fun pick(list: List<Color>): Color = list[floor(rnd() * list.size).toInt().coerceIn(0, list.size - 1)]
  // The effects of the contact's reactions start at my side (the artboard's out = true)
  val ox = 290f
  val oy = 600f
  val out = ArrayList<Particle>()
  fun add(
    kind: ParticleKind, x: Float, y: Float, w: Float, h: Float = w, dx: Float = 0f, dy: Float = 0f, g: Float = 0f, r: Float = 0f, s: Float = 1f,
    anim: ParticleAnim, dur: Float, delay: Float = 0f, ease: Easing = EaseDefault, color: Color = Gold[0]
    // Durations and delays are whole milliseconds, as the artboard's Math.round
  ) { out.add(Particle(kind, x, y, w, h, dx, dy, g, r, s, anim, dur.roundToInt().toFloat(), delay.roundToInt().toFloat(), ease, color)) }

  // The arguments are evaluated in the order of the artboard's object literals, so the sequence of rnd() is the same
  when (type) {
    MREmojiChar.Heart -> repeat(22) {
      val w = rr(14f, 34f)
      val x = rr(10f, 360f - w); val dx = rr(-40f, 40f); val dy = -rr(700f, 950f); val dur = rr(1800f, 2800f); val delay = rr(0f, 800f); val c = pick(Gold)
      add(ParticleKind.HEART, x, 850f, w, dx = dx, dy = dy, anim = ParticleAnim.RISE, dur = dur, delay = delay, ease = EaseHeart, color = c)
    }
    MREmojiChar.ThumbsUp -> repeat(16) {
      val a = rr(0f, (PI * 2).toFloat()); val d = rr(60f, 150f); val w = rr(10f, 18f)
      val s = rr(.8f, 1.4f); val dur = rr(900f, 1300f); val c = pick(Gold)
      add(ParticleKind.STAR, ox - w / 2, oy - w / 2, w, dx = cos(a) * d, dy = sin(a) * d - 40f, g = 30f, r = 90f, s = s, anim = ParticleAnim.BURST, dur = dur, color = c)
    }
    MREmojiChar.Laugh -> repeat(46) {
      val w = rr(6f, 10f)
      val h = rr(10f, 14f); val dx = rr(-170f, 170f); val dy = -rr(140f, 380f)
      val r = rr(180f, 540f) * (if (rnd() < .5f) -1f else 1f)
      val dur = rr(1600f, 2400f); val c = pick(Gold + listOf(Color(0xFFF2F2F2), Color(0xFF9C9CA3)))
      add(ParticleKind.CHIP, ox - w / 2, oy, w, h, dx = dx, dy = dy, g = 380f, r = r, s = 1f, anim = ParticleAnim.BURST, dur = dur, ease = EaseLaugh, color = c)
    }
    MREmojiChar.Smile -> {
      add(ParticleKind.RING, ox, oy, 70f, s = 6f, anim = ParticleAnim.RING, dur = 1300f, ease = EaseRing, color = Color(212, 175, 55).copy(alpha = 0.55f))
      repeat(10) {
        val a = rr(0f, (PI * 2).toFloat()); val d = rr(40f, 110f); val w = rr(8f, 14f)
        val dur = rr(1000f, 1400f); val delay = rr(80f, 260f); val c = pick(Gold)
        add(ParticleKind.STAR, ox - w / 2, oy - w / 2, w, dx = cos(a) * d, dy = sin(a) * d - 30f, g = 20f, r = 60f, s = 1f, anim = ParticleAnim.BURST, dur = dur, delay = delay, color = c)
      }
    }
    MREmojiChar.Sad -> repeat(18) {
      val w = rr(8f, 14f)
      val x = rr(10f, 370f); val dx = rr(0f, 10f); val dy = rr(900f, 1000f); val s = rr(.7f, 1.2f); val dur = rr(1600f, 2400f); val delay = rr(0f, 900f)
      val c = pick(listOf(Color(0xFF9C9CA3), Color(0xFFB4B4BA), Color(0xFF5C5C62)))
      add(ParticleKind.DROP, x, -40f, w, dx = dx, dy = dy, s = s, anim = ParticleAnim.RISE, dur = dur, delay = delay, ease = LinearEasing, color = c)
    }
    MREmojiChar.ThumbsDown -> repeat(10) {
      val w = rr(6f, 10f)
      val dx = rr(-60f, 60f); val dy = rr(20f, 80f); val dur = rr(700f, 1000f); val c = pick(listOf(Color(0xFF5C5C62), Color(0xFF9C9CA3)))
      add(ParticleKind.DROP, ox - w / 2, oy, w, dx = dx, dy = dy, g = 40f, r = 0f, s = 1f, anim = ParticleAnim.BURST, dur = dur, color = c)
    }
    MREmojiChar.Launch -> {
      add(ParticleKind.ROCKET, 0f, 790f, 56f, anim = ParticleAnim.FLY, dur = 1500f, ease = EaseFly)
      for (i in 0 until 14) {
        val f = i / 14f
        val w = rr(8f, 14f)
        val dx = rr(-20f, 20f); val dy = rr(10f, 40f); val c = pick(Gold)
        add(ParticleKind.STAR, 24f + f * 380f, 810f - f * 700f, w, dx = dx, dy = dy, g = 30f, r = 90f, s = 1f, anim = ParticleAnim.BURST, dur = 700f, delay = 300f + f * 1000f, color = c)
      }
    }
    MREmojiChar.Check -> for (i in 0 until 3) {
      add(ParticleKind.RING, ox, oy, 60f, s = 3f + i, anim = ParticleAnim.RING, dur = 1100f, delay = i * 160f, ease = EaseRing, color = Gold[0])
    }
  }
  return out
}

/** The state of one particle at a time: offset of its centre, rotation, scale and opacity. */
private class Frame(var tx: Float = 0f, var ty: Float = 0f, var rot: Float = 0f, var scale: Float = 1f, var alpha: Float = 1f)

/**
 * The keyframes of the artboard's CSS, with the timing function applied per keyframe interval and
 * `animation-fill-mode: both` (the first keyframe before the delay, the last one after the end).
 */
private fun Particle.frameAt(t: Float, f: Frame) {
  val p = ((t - delay) / dur).coerceIn(0f, 1f)
  when (anim) {
    ParticleAnim.RISE -> {
      val q = ease.transform(p)
      f.tx = dx * q; f.ty = dy * q; f.rot = 0f; f.scale = s
      f.alpha = if (p < .12f) ease.transform(p / .12f) else 1f - ease.transform((p - .12f) / .88f)
    }
    ParticleAnim.BURST -> if (p < .55f) {
      val q = ease.transform(p / .55f)
      f.tx = dx * q; f.ty = dy * q; f.rot = r * q; f.scale = .5f + (s - .5f) * q; f.alpha = 1f
    } else {
      val q = ease.transform((p - .55f) / .45f)
      f.tx = dx; f.ty = dy + g * q; f.rot = r + r * q; f.scale = s; f.alpha = 1f - q
    }
    ParticleAnim.RING -> {
      val q = ease.transform(p)
      // translate(-50%, -50%): the ring is centred on its x, y
      f.tx = -w / 2; f.ty = -h / 2; f.rot = 0f; f.scale = .2f + (s - .2f) * q; f.alpha = .9f * (1f - q)
    }
    ParticleAnim.FLY -> {
      val q = ease.transform(p)
      f.tx = 420f * q; f.ty = -760f * q; f.rot = 35f; f.scale = 1f
      f.alpha = if (p < .1f) ease.transform(p / .1f) else 1f
    }
  }
}

private object EffectShapes {
  val heart: Path = PathParser().parsePathString("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z").toPath()
  val star: Path = PathParser().parsePathString("M12 1l2.2 8.8L23 12l-8.8 2.2L12 23l-2.2-8.8L1 12l8.8-2.2z").toPath()
  val drop: Path = PathParser().parsePathString("M12 2c4 5.5 6 9 6 12a6 6 0 0 1-12 0c0-3 2-6.5 6-12z").toPath()
  val rocket: List<Path> = listOf(
    "M12 3c3 2 5 5.5 4.5 10.5L12 17l-4.5-3.5C7 8.5 9 5 12 3z",
    "M10.4 9.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0-3.2 0z",
    "M7.5 13.5L5 16.5l3 .5M16.5 13.5l2.5 3-3 .5M10.5 19l1.5 2.5 1.5-2.5"
  ).map { PathParser().parsePathString(it).toPath() }
}

private class RunningEffect(val type: MREmojiChar, val seq: Int)

/** The layer of the effects, over the whole conversation; it takes no touches. */
@Composable
fun SimpleGoReactionEffectLayer() {
  val effect = remember { mutableStateOf<RunningEffect?>(null) }
  val seq = remember { mutableStateOf(0) }
  LaunchedEffect(Unit) {
    SimpleGoReactionEffects.events.collect { type ->
      seq.value += 1
      effect.value = RunningEffect(type, seq.value)
    }
  }
  val running = effect.value ?: return
  val particles = remember(running) { particlesFor(running.type, running.seq) }
  val time = remember(running) { mutableFloatStateOf(0f) }
  LaunchedEffect(running) {
    val start = withFrameMillis { it }
    while (true) {
      val now = withFrameMillis { it }
      val t = (now - start).toFloat()
      if (t >= EFFECT_MS) break
      time.floatValue = t
    }
    if (effect.value === running) effect.value = null
  }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val sx = maxWidth.value / ARTBOARD_WIDTH
    val sy = maxHeight.value / ARTBOARD_HEIGHT
    Canvas(Modifier.fillMaxSize()) {
      val t = time.floatValue
      val f = Frame()
      for (p in particles) {
        p.frameAt(t, f)
        if (f.alpha <= 0f) continue
        drawParticle(p, f, sx, sy)
      }
    }
  }
}

private fun DrawScope.drawParticle(p: Particle, f: Frame, sx: Float, sy: Float) {
  val dp = density
  // The centre of the element box: its position scaled to the screen, its size in dp
  val cx = (p.x * sx + p.w / 2) * dp + (if (p.anim == ParticleAnim.RING) f.tx else f.tx * sx) * dp
  val cy = (p.y * sy + p.h / 2) * dp + (if (p.anim == ParticleAnim.RING) f.ty else f.ty * sy) * dp
  val w = p.w * dp
  val h = p.h * dp
  withTransform({
    translate(cx, cy)
    rotate(f.rot, Offset.Zero)
    scale(f.scale, f.scale, Offset.Zero)
  }) {
    when (p.kind) {
      ParticleKind.HEART, ParticleKind.STAR, ParticleKind.DROP -> {
        val path = when (p.kind) {
          ParticleKind.HEART -> EffectShapes.heart
          ParticleKind.STAR -> EffectShapes.star
          else -> EffectShapes.drop
        }
        withTransform({
          translate(-w / 2, -h / 2)
          scale(w / 24f, h / 24f, Offset.Zero)
        }) {
          drawPath(path, p.color, alpha = f.alpha)
        }
      }
      ParticleKind.RING -> {
        val border = 3f * dp
        drawCircle(p.color, radius = w / 2 - border / 2, center = Offset.Zero, alpha = f.alpha, style = Stroke(border))
      }
      ParticleKind.CHIP ->
        drawRoundRect(p.color, topLeft = Offset(-w / 2, -h / 2), size = Size(w, h), cornerRadius = CornerRadius(2f * dp), alpha = f.alpha)
      ParticleKind.ROCKET ->
        withTransform({
          translate(-w / 2, -h / 2)
          scale(w / 24f, h / 24f, Offset.Zero)
        }) {
          for (path in EffectShapes.rocket) {
            drawPath(path, p.color, alpha = f.alpha, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          }
        }
    }
  }
}
