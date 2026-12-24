package chat.simplex.common.views.chatlist

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import chat.simplex.common.model.SimpleGoConnStep
import chat.simplex.common.model.SimpleGoConnStepKind
import chat.simplex.common.model.SimpleGoConnCollector
import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.simplego.settings.SgSettingSave
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.simpleGoTextStyle
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlin.math.exp
import kotlin.math.sqrt

internal val BAR_HEIGHT = 36.dp
private val SlideEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/**
 * The connection status bar of B28 (ConnSteps.dc.html, Conn2H.dc.html): while the app connects, a
 * 36 dp black bar with a 1 dp hairline on top slides up in 260 ms and says, in one centred line, what
 * happens; the newest step replaces the text with a short cross-fade. Working: a breathing gold dot;
 * a problem: dot and text in amber; done: a gold tick, then the bar slides back. With the setting off
 * it never shows.
 *
 * [grow] false: the bar keeps its 36 dp and slides up from behind what is drawn over it (the dock).
 * [grow] true: the bar takes its height from 0 as it slides up, so that what is above it moves up with
 * it (the conversation, which has no dock). [hidden] keeps it down (a board or the menu is open).
 * [shown] is how far it is out, 0 to 1, for what ends above it ([simpleGoEndsAboveBar]).
 */
@Composable
fun SimpleGoConnectionBar(
  modifier: Modifier = Modifier,
  grow: Boolean = false,
  hidden: Boolean = false,
  shown: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) },
) {
  if (!SimpleGoConnectionStatus.enabled) return
  val raw = if (hidden) null else SimpleGoConnectionStatus.barStep.value
  // A done step stays 1.5 s from the first frame that shows it: at the moment the app connects its
  // main thread can be busy for a while, so that frame may come later than the step was set
  val done = remember { DoneHold() }
  val held = remember { mutableStateOf<SimpleGoConnStep?>(null) }
  LaunchedEffect(raw, hidden) {
    when {
      raw?.kind == SimpleGoConnStepKind.DONE -> {
        held.value = null
        done.step = raw
        done.shownAt = 0L
        withFrameMillis { }
        done.shownAt = System.currentTimeMillis()
      }
      raw == null && !hidden && done.step != null -> {
        val left = if (done.shownAt == 0L) DONE_HOLD_MS else DONE_HOLD_MS - (System.currentTimeMillis() - done.shownAt)
        if (left > 0) {
          held.value = done.step
          delay(left)
        }
        held.value = null
        done.step = null
      }
      else -> {
        held.value = null
        done.step = null
      }
    }
  }
  val step = raw ?: held.value
  val last = remember { mutableStateOf(step) }
  LaunchedEffect(step) { if (step != null) last.value = step }
  LaunchedEffect(step != null) { shown.animateTo(if (step != null) 1f else 0f, tween(260, easing = SlideEasing)) }
  val display = step ?: last.value ?: return
  if (step == null && shown.value <= 0f) return
  Box(
    modifier
      .fillMaxWidth()
      .then(if (grow) Modifier.height(BAR_HEIGHT * shown.value) else Modifier.height(BAR_HEIGHT))
      .clipToBounds()
  ) {
    Box(
      Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
        .requiredHeight(BAR_HEIGHT)
        .graphicsLayer { translationY = (1f - shown.value) * BAR_HEIGHT.toPx() }
        .background(Color.Black)
        .drawBehind { drawRect(SimpleGo.Hairline, size = Size(size.width, 1.dp.toPx())) }
        .semantics { liveRegion = LiveRegionMode.Polite },
      contentAlignment = Alignment.Center
    ) {
      Crossfade(display, animationSpec = tween(180), label = "barStep") { s -> BarLine(s) }
    }
  }
}

/** How long "Setting not saved" stays, as a problem that ends something does. */
private const val NOT_SAVED_MS = SimpleGoConnCollector.PROBLEM_MS

/**
 * B36: "Setting not saved" in the bar over the Dock ([SgSettingSave.failed]), in the look of the connection
 * status bar. Unlike it, it shows over the boards and whatever "Connection status" says: the settings are one
 * of the boards, and the setting of the bar says nothing about a failure.
 */
@Composable
fun SimpleGoNotSavedBar(modifier: Modifier = Modifier) {
  val failure = SgSettingSave.failed.value
  val shown = remember { Animatable(0f) }
  LaunchedEffect(failure) {
    if (failure == null) {
      shown.animateTo(0f, tween(260, easing = SlideEasing))
      return@LaunchedEffect
    }
    shown.animateTo(1f, tween(260, easing = SlideEasing))
    delay(NOT_SAVED_MS)
    shown.animateTo(0f, tween(260, easing = SlideEasing))
    SgSettingSave.forget()
  }
  if (failure == null && shown.value <= 0f) return
  Box(modifier.fillMaxWidth().height(BAR_HEIGHT).clipToBounds()) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { translationY = (1f - shown.value) * BAR_HEIGHT.toPx() }
        .background(Color.Black)
        .drawBehind { drawRect(SimpleGo.Hairline, size = Size(size.width, 1.dp.toPx())) }
        .semantics { liveRegion = LiveRegionMode.Polite },
      contentAlignment = Alignment.Center
    ) {
      Row(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
      ) {
        Box(Modifier.size(7.dp).background(SimpleGo.Amber, CircleShape))
        Text(
          stringResource(MR.strings.sx_setting_not_saved),
          Modifier.weight(1f, fill = false),
          style = simpleGoTextStyle(14f, SimpleGo.AmberText, FontWeight.Medium, align = TextAlign.Center),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

/**
 * This content gives the bar its place while it is out ([shown], 0 to 1): it ends where the bar begins, so that
 * nothing of it is covered. Read in the layout only: the bar's slide composes nothing again.
 */
fun Modifier.simpleGoEndsAboveBar(shown: () -> Float): Modifier = layout { measurable, constraints ->
  val bar = (BAR_HEIGHT * shown()).roundToPx()
  val content = measurable.measure(constraints.offset(vertical = -bar))
  layout(content.width, content.height + bar) { content.place(0, 0) }
}

private const val DONE_HOLD_MS = 1500L

private class DoneHold {
  var step: SimpleGoConnStep? = null
  var shownAt = 0L
}

@Composable
private fun BarLine(step: SimpleGoConnStep) {
  val problem = step.kind == SimpleGoConnStepKind.PROBLEM
  Row(
    Modifier.fillMaxSize().padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
  ) {
    when (step.kind) {
      SimpleGoConnStepKind.DONE -> Tick()
      SimpleGoConnStepKind.NOTE -> NoteDot()
      else -> Dot(if (problem) SimpleGo.Amber else SimpleGo.Gold)
    }
    Text(
      when (step) {
        SimpleGoConnStep.HINT_ON_MEMORY -> String.format(stringResource(MR.strings.sx_dock_hint_on), stringResource(MR.strings.sx_dock_memory))
        SimpleGoConnStep.HINT_ON_COUNT -> String.format(stringResource(MR.strings.sx_dock_hint_on), stringResource(MR.strings.sx_dock_count))
        else -> stringResource(stepText(step))
      },
      Modifier.weight(1f, fill = false),
      style = simpleGoTextStyle(14f, if (problem) SimpleGo.AmberText else SimpleGo.TextSoft, FontWeight.Medium, align = TextAlign.Center),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

/** The 7 dp dot with a glow of 8, breathing from 0.35 to 1 in 1.2 s. */
@Composable
private fun Dot(color: Color) {
  val breath by rememberInfiniteTransition(label = "barDot").animateFloat(
    0.35f, 1f, infiniteRepeatable(tween(600, easing = EaseInOut), RepeatMode.Reverse), label = "barDotAlpha"
  )
  Box(
    Modifier
      .graphicsLayer { alpha = breath }
      .size(7.dp)
      .dotGlow(color)
      .background(color, CircleShape)
  )
}

/** The 7 dp grey dot of a note: still, without a glow. */
@Composable
private fun NoteDot() {
  Box(Modifier.size(7.dp).background(SimpleGo.OfflineText, CircleShape))
}

/**
 * CSS "box-shadow: 0 0 8px [color]" of the round dot: the dot blurred with a Gaussian of sigma 4 dp.
 * The centre of a disc of radius r blurred so has the alpha 1 - exp(-r^2 / (2 sigma^2)); the falloff is a
 * Gaussian widened by the disc. (simpleGoGlow stacks layers and needs a colour below full alpha.)
 */
private fun Modifier.dotGlow(color: Color): Modifier = drawBehind {
  val r = size.minDimension / 2
  val sigma = 4.dp.toPx()
  val peak = 1f - exp(-(r * r) / (2 * sigma * sigma))
  val spread = sqrt(sigma * sigma + r * r / 4)
  val reach = 3 * spread
  val stops = Array(13) { i ->
    val t = i / 12f
    val d = t * reach
    t to color.copy(alpha = color.alpha * peak * exp(-(d * d) / (2 * spread * spread)))
  }
  drawCircle(Brush.radialGradient(*stops, center = center, radius = reach), radius = reach)
}

/** The 14 dp gold tick: "M5 12.5l4.5 4.5L19 7.5" in a 24 box, stroke 3, round. */
@Composable
private fun Tick() {
  Canvas(Modifier.size(14.dp)) {
    val s = size.width / 24f
    val path = Path().apply {
      moveTo(5f * s, 12.5f * s)
      lineTo(9.5f * s, 17f * s)
      lineTo(19f * s, 7.5f * s)
    }
    drawPath(path, SimpleGo.Gold, style = Stroke(3f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
  }
}

internal fun stepText(step: SimpleGoConnStep) = when (step) {
  SimpleGoConnStep.NETWORK_WAIT -> MR.strings.sx_conn_network_wait
  SimpleGoConnStep.TOR_CONNECTING -> MR.strings.sx_conn_tor_connecting
  SimpleGoConnStep.RELAY_CONNECTING -> MR.strings.sx_conn_relay_connecting
  SimpleGoConnStep.SESSION_RESTORING -> MR.strings.sx_conn_session_restoring
  SimpleGoConnStep.RELAY_CONNECTED -> MR.strings.sx_conn_relay_connected
  SimpleGoConnStep.CONTACT_CREATING -> MR.strings.sx_conn_contact_creating
  SimpleGoConnStep.INVITATION_RECEIVED -> MR.strings.sx_conn_invitation_received
  SimpleGoConnStep.CONTACT_CONNECTING -> MR.strings.sx_conn_contact_connecting
  SimpleGoConnStep.KEYS_EXCHANGING -> MR.strings.sx_conn_keys_exchanging
  SimpleGoConnStep.CONFIRMATION_SENDING -> MR.strings.sx_conn_confirmation_sending
  SimpleGoConnStep.CONTACT_WAITING -> MR.strings.sx_conn_contact_waiting
  SimpleGoConnStep.CONTACT_CONNECTED -> MR.strings.sx_conn_contact_connected
  SimpleGoConnStep.CONTACT_UNREACHABLE -> MR.strings.sx_conn_contact_unreachable
  SimpleGoConnStep.CONTACT_CHANGING_RELAY -> MR.strings.sx_conn_contact_changing_relay
  SimpleGoConnStep.INVITATION_INVALID -> MR.strings.sx_conn_invitation_invalid
  SimpleGoConnStep.CONTACT_APP_OLD -> MR.strings.sx_conn_contact_app_old
  SimpleGoConnStep.CONTACT_QUEUE_FULL -> MR.strings.sx_conn_contact_queue_full
  SimpleGoConnStep.MUTED -> MR.strings.sx_dock_mute_on
  SimpleGoConnStep.MUTE_OFF -> MR.strings.sx_dock_mute_off
  SimpleGoConnStep.HINT_ON_MEMORY, SimpleGoConnStep.HINT_ON_COUNT -> MR.strings.sx_dock_hint_on
  SimpleGoConnStep.HINT_OFF -> MR.strings.sx_dock_hint_off
  SimpleGoConnStep.LOCK_FIRST -> MR.strings.sx_dock_lock_first
}
