package chat.simplex.common.views.chat

import chat.simplex.common.simplego.keyboard.SgEmojiSmiley
import chat.simplex.common.simplego.keyboard.SgTyping
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.CryptoFile
import chat.simplex.common.model.SimpleGoConnPhase
import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.views.chatlist.drawGoRimOver
import chat.simplex.common.views.chatlist.goHeartbeatGlow
import chat.simplex.common.views.chatlist.rememberGoHeartbeat
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.*

/*
 * B17: the multifunction send button of Sendeknopf.dc.html (artboard "Multifunktionsknopf im
 * Gespräch", approved by Sascha 2026-11-26).
 *
 * The composer is a pill of 52 dp with a radius of 26 on every corner in every state; GO (44 dp)
 * sits concentric in its right end cap, 4 dp from every side. With text GO is solid gold and
 * sends. With an empty field a tap opens the attachments (Gallery, Camera, File, One-time link)
 * inside the composer, which grows upward; holding GO for 300 ms records a voice message: release
 * sends, slide up locks, slide left cancels ("slide to unlock" of the first iPhones). The sizes,
 * colours, springs and durations are the design file's.
 */

/** The springs of the design file (its mkSpring: stiffness, damping ratio). */
internal object GoSprings {
  fun <T> tray(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 240f)
  fun <T> msg(): SpringSpec<T> = spring(dampingRatio = 0.78f, stiffness = 220f)
  fun <T> press(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 700f)
  fun <T> go(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 320f)
  fun <T> slide(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 260f)
  fun <T> item(): SpringSpec<T> = spring(dampingRatio = 0.82f, stiffness = 170f)
}

internal object GoColors {
  val Composer = Color(0xFF18181B)
  val Tile = Color(0xFF1F1F23)
  val TileText = Color(0xFFEDEDEF)
  val RingTop = Color(0xFF2C2C31)
  val RingBottom = Color(0xFF0F0F11)
  val GoldA = Color(0xFFEACB6B)
  val GoldB = Color(0xFFD4AF37)
  val GoldC = Color(0xFFB8952A)
  val GoldRim = Color(0xFFE6C45C)
  val GoldLight = Color(0xFFF7E7A6)
  val Red = Color(0xFFEF4444)
  val RedRim = Color(0xFFC2414A)
  val RedText = Color(0xFFF3B4B4)
  val BarIdle = Color(0xFF5C5C62)
  val SlideBase = Color(0xFF5E5E66)
  val SlideLight = Color(0xFFF2F2F2)
  val OnGold = Color(0xFF0A0A0B)
}

/** CSS `ease` and the cubic-bezier curves of the design. */
internal val GoEase = CubicBezierEasing(.25f, .1f, .25f, 1f)
private val BackEase = CubicBezierEasing(.34f, 1.4f, .64f, 1f)
private val OutEase = CubicBezierEasing(.7f, 0f, .84f, 0f)
private val SweepEase = CubicBezierEasing(.4f, 0f, .2f, 1f)
private val HaloEase = CubicBezierEasing(.2f, .7f, .3f, 1f)
internal val GoSnapEase = CubicBezierEasing(.2f, .9f, .3f, 1.2f)
private val SheenEase = CubicBezierEasing(.65f, 0f, .35f, 1f)

/** `linear-gradient(<deg>, ...)` of CSS for a box of [size]. */
internal fun cssLinearGradient(deg: Float, size: Size, vararg stops: Pair<Float, Color>): Brush {
  val a = Math.toRadians(deg.toDouble())
  val dx = sin(a).toFloat()
  val dy = -cos(a).toFloat()
  val half = (abs(size.width * dx) + abs(size.height * dy)) / 2
  val c = Offset(size.width / 2, size.height / 2)
  return Brush.linearGradient(*stops, start = c - Offset(dx * half, dy * half), end = c + Offset(dx * half, dy * half))
}

/** The gold of a filled GO and of the own bubbles: 165deg, #EACB6B 0 %, #D4AF37 52 %, #B8952A 100 %. */
internal fun goldGradient(size: Size): Brush =
  cssLinearGradient(165f, size, 0f to GoColors.GoldA, 0.52f to GoColors.GoldB, 1f to GoColors.GoldC)

/** The dark ground of GO and of the rings: radial 120 % x 140 % at the top centre, #2C2C31 to #0F0F11 at 70 %. */
internal fun ringGradient(size: Size): Brush = Brush.radialGradient(
  0f to GoColors.RingTop, 0.7f to GoColors.RingBottom, 1f to GoColors.RingBottom,
  center = Offset(size.width / 2, 0f),
  radius = maxOf(size.width * 1.2f, size.height * 1.4f, 1f)
)

/** The ring of the design (`.lr`): the dark ground, a 2 dp gold rim and a gold glow of 14 dp at 25 %. */
@Composable
internal fun GoRing(size: Dp, modifier: Modifier = Modifier, rim: Color = GoColors.GoldB, content: @Composable BoxScope.() -> Unit) {
  Box(
    modifier
      .size(size)
      .simpleGoGlow(14.dp, rim.copy(alpha = 0.25f))
      .clip(CircleShape)
      .drawBehind { drawRect(ringGradient(this.size)) }
      .border(2.dp, rim, CircleShape),
    contentAlignment = Alignment.Center,
    content = content
  )
}

/**
 * The ground of the compose area: upstream's Surface, or in the SimpleGo conversation the same colours
 * without its clip, so that GO can stretch upward beyond the compose area.
 */
@Composable
fun SimpleGoComposeGround(simpleGo: Boolean, content: @Composable () -> Unit) {
  if (!simpleGo) {
    androidx.compose.material.Surface(color = androidx.compose.material.MaterialTheme.colors.background, contentColor = androidx.compose.material.MaterialTheme.colors.onBackground, content = content)
    return
  }
  Box(Modifier.background(androidx.compose.material.MaterialTheme.colors.background), propagateMinConstraints = true) {
    CompositionLocalProvider(androidx.compose.material.LocalContentColor provides androidx.compose.material.MaterialTheme.colors.onBackground, content = content)
  }
}

/** True for the text field inside [SimpleGoComposer]: no room for upstream's buttons, and the keyboard's action sends. */
val LocalSimpleGoComposerField = staticCompositionLocalOf { false }

private enum class GoMode { IDLE, REC, LOCKED, REVIEW }
private enum class RedPhase { DONE, OUT }

/** What the composer may do in this chat; ComposeView computes it from upstream's rules. */
class SimpleGoComposerAccess(
  /** Null when the user can send; otherwise upstream's reason (title, text). */
  val cantSend: Pair<String, String?>?,
  /** Upstream disables sending this content here (a prohibited link, file or voice message). */
  val sendBlocked: Boolean,
  val attachmentsEnabled: Boolean,
  val linkEnabled: Boolean,
  /** Voice is allowed by the chat's preferences and by the contact. */
  val voiceAllowed: Boolean,
  /** Shows upstream's alert when voice is not allowed. */
  val voiceRefused: () -> Unit,
)

private const val MAX_VOICE_MS = 120_000
private const val WARN_VOICE_MS = 110_000
private const val MIN_VOICE_MS = 600
private const val WAVE_MIN = 0.08f

/**
 * The bar height of a microphone peak (0..1 of full scale) on a decibel scale: -50 dB and below rest
 * at the minimum, 0 dB is full height. Room noise stays low, speech fills the bars.
 */
internal fun goLevel(peak: Float): Float {
  if (peak <= 0f) return WAVE_MIN
  val db = 20f * log10(peak)
  return ((db + 50f) / 50f).coerceIn(WAVE_MIN, 1f)
}

/** The design's time format: m:ss. */
internal fun goTime(sec: Int): String = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

@Composable
fun SimpleGoComposer(
  composeState: MutableState<ComposeState>,
  recState: MutableState<RecordingState>,
  access: SimpleGoComposerAccess,
  pickAttachment: (AttachmentOption) -> Unit,
  sendOneTimeLink: () -> Unit,
  send: () -> Unit,
  cancelVoice: () -> Unit,
  showSendMenu: () -> Unit,
  field: @Composable () -> Unit,
) {
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val view = LocalMultiplatformView()
  val cs = composeState.value
  val trayOpen = SimpleGoConversation.trayOpen.value
  val canSend = cs.preview !is ComposePreview.VoicePreview && cs.sendEnabled() && !access.sendBlocked
  val askPermission = voiceRecordPermission()

  var mode by remember { mutableStateOf(GoMode.IDLE) }
  var axis by remember { mutableStateOf<Char?>(null) }
  var gx by remember { mutableStateOf(0f) }
  var gy by remember { mutableStateOf(0f) }
  var dragging by remember { mutableStateOf(false) }
  var redPhase by remember { mutableStateOf<RedPhase?>(null) }
  var goHidden by remember { mutableStateOf(false) }
  var leavingUp by remember { mutableStateOf(false) }
  val amps = remember { mutableStateListOf<Float>() }
  var composerWidth by remember { mutableStateOf(0f) }
  val rec = remember { RecorderNative() }
  val pulse = remember { Animatable(1f) }
  // Plain flags of the running gesture
  val gesture = remember { object { var held = false; var menu = false } }

  val recLike = mode != GoMode.IDLE
  val elapsedMs = when (val r = recState.value) {
    is RecordingState.Started -> r.progressMs
    is RecordingState.Finished -> r.durationMs
    else -> 0
  }
  val voicePath = recState.value.filePathNullable ?: (cs.preview as? ComposePreview.VoicePreview)?.voice

  DisposableEffect(Unit) { onDispose { rec.stop() } }
  // The recording ended outside the composer (chat switch, voice turned off by the contact): back to idle
  LaunchedEffect(cs.preview is ComposePreview.VoicePreview, recState.value is RecordingState.NotStarted) {
    if (recLike && redPhase == null && !leavingUp && cs.preview !is ComposePreview.VoicePreview && recState.value is RecordingState.NotStarted) {
      mode = GoMode.IDLE
      axis = null; gx = 0f; gy = 0f; dragging = false
    }
  }

  val px = { d: Dp -> with(density) { d.toPx() } }
  val kmax = (composerWidth - px(52.dp)).coerceAtLeast(1f)
  val karm = (kmax - px(44.dp)).coerceAtLeast(1f)
  val knob = if (axis == 'x') min(-gx, kmax) else 0f
  val armed = knob >= karm
  val extY = if (axis == 'y') min(-gy, px(110.dp)) else 0f

  fun reset() {
    mode = GoMode.IDLE; leavingUp = false; axis = null; gx = 0f; gy = 0f; dragging = false
    amps.clear()
  }

  fun startRecording(): Boolean {
    if (!access.voiceAllowed) { access.voiceRefused(); return false }
    if (askPermission != null) { askPermission(); return false }
    SimpleGoConversation.trayOpen.value = false
    hideKeyboard(view)
    val path = rec.start { progress: Int?, finished: Boolean ->
      val state = recState.value
      if (state is RecordingState.Started && progress != null) {
        recState.value = if (!finished) RecordingState.Started(state.filePath, progress) else RecordingState.Finished(state.filePath, progress)
      }
    }
    if (path.isEmpty()) return false
    recState.value = RecordingState.Started(filePath = path)
    amps.clear()
    mode = GoMode.REC
    dragging = true
    return true
  }

  fun lock() {
    mode = GoMode.LOCKED; axis = null; gx = 0f; gy = 0f; dragging = false
  }

  fun toReview() {
    if (mode != GoMode.LOCKED) return
    rec.stop()
    mode = GoMode.REVIEW
  }

  fun discard() {
    rec.stop()
    cancelVoice()
    // The red stage holds the whole field, says the recording is gone, then slides out to the left
    redPhase = RedPhase.DONE
    dragging = false
    scope.launch {
      delay(750)
      redPhase = RedPhase.OUT
      delay(400)
      reset()
      goHidden = true
      redPhase = null
      delay(50)
      goHidden = false
    }
  }

  fun sendVoice() {
    val duration = elapsedMs
    if (mode == GoMode.REC || mode == GoMode.LOCKED) rec.stop()
    if (duration < MIN_VOICE_MS) {
      // Too short to be a message (a tap that was held a moment): nothing is sent
      cancelVoice()
      reset()
      return
    }
    // The recording slides up out of the field, the bubble rises into the chat
    leavingUp = true
    dragging = false; axis = null; gx = 0f; gy = 0f
    scope.launch {
      delay(260)
      val preview = withTimeoutOrNull(5000) {
        snapshotFlow { composeState.value.preview }.first { (it is ComposePreview.VoicePreview && it.finished) || it is ComposePreview.NoPreview }
      }
      if (preview is ComposePreview.VoicePreview) send()
      reset()
    }
  }

  fun sendText() {
    send()
    scope.launch {
      pulse.snapTo(0.88f)
      delay(140)
      pulse.animateTo(1f, GoSprings.press())
    }
  }

  // The level of the microphone, sampled as the design's wave every 80 ms
  LaunchedEffect(mode) {
    while (mode == GoMode.REC || mode == GoMode.LOCKED) {
      val a = rec.amplitude()
      amps.add(goLevel(a))
      if (amps.size > 2000) amps.removeAt(0)
      delay(80)
    }
  }
  // At 2:00 the message is sent
  val limitReached = elapsedMs >= MAX_VOICE_MS
  LaunchedEffect(limitReached) {
    if (limitReached && (mode == GoMode.REC || mode == GoMode.LOCKED) && !leavingUp) sendVoice()
  }

  fun onHold() {
    if (mode != GoMode.IDLE) return
    if (canSend) {
      // Upstream's menu of the send button (live message, disappearing message)
      gesture.menu = true
      showSendMenu()
      return
    }
    if (access.cantSend != null || cs.inProgress || !cs.whitespaceOnly) return
    gesture.held = startRecording()
  }

  fun onMove(d: Offset) {
    if (!recLike || redPhase != null || leavingUp) return
    val dx = min(0f, d.x)
    val dy = if (mode == GoMode.REC) min(0f, d.y) else 0f
    var a = axis
    if (a == null && (abs(dx) > px(8.dp) || abs(dy) > px(8.dp))) a = if (abs(dx) > abs(dy)) 'x' else 'y'
    if (a == null) return
    axis = a
    gx = if (a == 'x') dx else 0f
    gy = if (a == 'y') dy else 0f
    dragging = true
  }

  fun onTap() {
    if (access.cantSend != null) {
      AlertManager.shared.showAlertMsg(title = generalGetString(MR.strings.cant_send_message_alert_title), text = access.cantSend.second)
      return
    }
    if (cs.inProgress) return
    if (canSend) { sendText(); return }
    // Text that may not be sent here: GO stays dark and does nothing (upstream shows why above the field)
    if (!cs.whitespaceOnly || cs.preview !is ComposePreview.NoPreview && cs.preview !is ComposePreview.CLinkPreview) return
    if (!trayOpen) hideKeyboard(view)
    SimpleGoConversation.trayOpen.value = !trayOpen
  }

  /** The finger left GO. [cancelled]: the system took the gesture away. [moved]: the finger left the tap slop. */
  fun onUp(cancelled: Boolean, moved: Boolean) {
    if (gesture.menu) return
    if (redPhase != null || leavingUp) return
    if (axis == 'x' && recLike) {
      if (knob >= karm && !cancelled) { discard(); return }
      // Not slid far enough: the knob springs back. A recording keeps running hands-free; nothing is sent by accident.
      if (mode == GoMode.REC) { lock(); return }
      axis = null; gx = 0f; dragging = false
      return
    }
    if (mode == GoMode.REC && gesture.held) {
      if (cancelled || (axis == 'y' && -gy >= px(96.dp))) { lock(); return }
      sendVoice()
      return
    }
    if (mode == GoMode.LOCKED || mode == GoMode.REVIEW) {
      if (!cancelled) sendVoice()
      return
    }
    if (!cancelled && !moved && mode == GoMode.IDLE) onTap()
  }

  // The gesture runs across recompositions: it always calls the handlers of the latest one
  val holdNow = rememberUpdatedState<() -> Unit> { onHold() }
  val moveNow = rememberUpdatedState<(Offset) -> Unit> { onMove(it) }
  val upNow = rememberUpdatedState<(Boolean, Boolean) -> Unit> { cancelled, moved -> onUp(cancelled, moved) }

  // Back closes the tray
  if (trayOpen) BackHandler { SimpleGoConversation.trayOpen.value = false }
  // The field takes the focus: the tray closes, as the artboard's onFocus
  val imeOpen = WindowInsets.ime.getBottom(density) > 0
  LaunchedEffect(imeOpen) { if (imeOpen) SimpleGoConversation.trayOpen.value = false }

  val trayShown = trayOpen && !recLike
  val trayProgress by animateFloatAsState(if (trayShown) 1f else 0f, GoSprings.tray())
  val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val bottomGap = (24.dp - navBottom).coerceAtLeast(8.dp)

  Box(
    Modifier
      .fillMaxWidth()
      .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomGap)
  ) {
    // The pill
    Column(
      Modifier
        .fillMaxWidth()
        .onSizeChanged { composerWidth = it.width.toFloat() }
        .onGloballyPositioned { c ->
          SimpleGoConversation.composerTopPx.value = (c.findRootCoordinates().size.height - c.positionInRoot().y).roundToInt()
        }
        .clip(RoundedCornerShape(26.dp))
        .background(GoColors.Composer)
    ) {
      // The attachments: the composer grows upward by 120 dp (52 to 172 in the artboard)
      Box(Modifier.fillMaxWidth().height(120.dp * trayProgress)) {
        if (trayProgress > 0f) GoTray(trayShown, access, pickAttachment, sendOneTimeLink)
      }
      Box(Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        GoFieldArea(mode, leavingUp, knob, field, amps, elapsedMs, voicePath, onWaveTap = { toReview() })
        GoSlideText(mode, knob, redPhase)
        GoRedTrack(knob, armed, redPhase, composerWidth)
        // The recording glow of GO: drawn inside the pill's clip, so it never leaves the field
        if (mode == GoMode.REC && axis == null && redPhase == null && !goHidden) GoRecGlow(pulse.value)
      }
    }
    // GO, outside the pill's clip: it stretches upward to lock and becomes the knob of the slide
    GoButton(
      Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 4.dp),
      recording = mode == GoMode.REC, recLike = recLike, axis = axis, knob = knob, kmax = kmax, extY = extY, armed = armed,
      dragging = dragging, canSend = canSend, tray = trayShown, pulse = pulse.value,
      hidden = redPhase != null || goHidden, snapToEnd = redPhase != null, snapHome = goHidden
    )
    // The touch target of GO stays where GO rests: the finger keeps its gesture while GO moves
    val label = stringResource(MR.strings.sx_go_descr)
    Box(
      Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 4.dp, bottom = 4.dp)
        .size(44.dp)
        .semantics {
          contentDescription = label
          role = Role.Button
          onClick {
            if (mode == GoMode.LOCKED || mode == GoMode.REVIEW) sendVoice() else if (mode == GoMode.IDLE) onTap()
            true
          }
        }
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            gesture.held = false
            gesture.menu = false
            var moved = false
            var cancelled = true
            val holdJob = scope.launch {
              delay(300)
              holdNow.value()
            }
            try {
              while (true) {
                val event = awaitPointerEvent()
                val c = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) {
                  c.consume()
                  cancelled = false
                  break
                }
                val d = c.position - down.position
                if (d.getDistance() > viewConfiguration.touchSlop) moved = true
                moveNow.value(d)
                c.consume()
              }
            } finally {
              holdJob.cancel()
              upNow.value(cancelled, moved)
            }
          }
        }
    )
  }
}

// Tray

// oneLine: the label stays on one line (the link tile: "One-time link" is one line on the canvas, Sendeknopf.dc.html)
private class GoTile(val icon: SimpleGoIcon, val label: StringResource, val option: AttachmentOption?, val oneLine: Boolean = false)

@Composable
private fun BoxScope.GoTray(open: Boolean, access: SimpleGoComposerAccess, pick: (AttachmentOption) -> Unit, sendLink: () -> Unit) {
  val tiles = remember {
    listOf(
      GoTile(SimpleGoIcons.Gallery, MR.strings.sx_chat_tray_gallery, AttachmentOption.GalleryMedia),
      GoTile(SimpleGoIcons.Camera, MR.strings.sx_chat_tray_camera, AttachmentOption.CameraPhoto),
      GoTile(SimpleGoIcons.File, MR.strings.sx_chat_tray_file, AttachmentOption.File),
      GoTile(SimpleGoIcons.OneTimeLink, MR.strings.sx_one_time_link, null, oneLine = true),
    )
  }
  val scope = rememberCoroutineScope()
  Row(
    Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    tiles.forEachIndexed { i, tile ->
      val enabled = if (tile.option == null) access.linkEnabled else access.attachmentsEnabled
      GoTrayTile(tile, i, open, enabled, Modifier.weight(1f)) {
        SimpleGoConversation.trayOpen.value = false
        val option = tile.option
        if (option != null) {
          pick(option)
        } else {
          // As the artboard: the tray closes, then the card goes into the chat
          scope.launch { delay(180); sendLink() }
        }
      }
    }
  }
}

@Composable
private fun GoTrayTile(tile: GoTile, index: Int, open: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
  val rise = remember { Animatable(0f) }
  val alpha = remember { Animatable(0f) }
  LaunchedEffect(open) {
    if (open) {
      val delayMs = 80 + index * 50
      launch { alpha.animateTo(1f, tween(200, delayMillis = delayMs, easing = GoEase)) }
      delay(delayMs.toLong())
      rise.animateTo(1f, GoSprings.item())
    } else {
      launch { alpha.animateTo(0f, tween(120, easing = GoEase)) }
      rise.animateTo(0f, tween(140, easing = GoEase))
    }
  }
  val label = stringResource(tile.label)
  Column(
    modifier
      .height(100.dp)
      .graphicsLayer { translationY = (1f - rise.value) * 40.dp.toPx(); this.alpha = alpha.value * if (enabled) 1f else 0.45f }
      .clip(RoundedCornerShape(16.dp))
      .background(GoColors.Tile)
      .clickable(enabled = open && enabled, role = Role.Button, onClick = onClick)
      .padding(top = 10.dp, start = 4.dp, end = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(7.dp)
  ) {
    GoRing(42.dp) { GlowingLineIcon(tile.icon, 20.dp, GoColors.GoldLight) }
    // A one-line label gets a slightly tighter letter spacing (-0.4 sp), so "One-time link" fits the tile without wrapping
    Text(
      label,
      style = simpleGoTextStyle(
        12.5f, GoColors.TileText, FontWeight.Medium, lineHeight = 15f / 12.5f, align = TextAlign.Center,
        letterSpacing = if (tile.oneLine) (-0.4f).sp else TextUnit.Unspecified
      ),
      maxLines = if (tile.oneLine) 1 else 2
    )
  }
}

// The field: the text input, or the recording that slides in over it

@Composable
private fun BoxScope.GoFieldArea(
  mode: GoMode,
  leavingUp: Boolean,
  knob: Float,
  field: @Composable () -> Unit,
  amps: List<Float>,
  elapsedMs: Int,
  voicePath: String?,
  onWaveTap: () -> Unit,
) {
  val recLike = mode != GoMode.IDLE
  // The placeholder and the text slide up and out; the recording slides in from below
  val inputAway by animateFloatAsState(if (recLike) 1f else 0f, GoSprings.slide())
  val recIn by animateFloatAsState(if (recLike) 1f else 0f, GoSprings.slide())
  val leave by animateFloatAsState(if (leavingUp) 1f else 0f, GoSprings.slide())
  val knobFade = (knob / with(LocalDensity.current) { 30.dp.toPx() }).coerceIn(0f, 1f)
  // B33: the smiley at the start of the field opens the emoji palette (Android, the own keyboard)
  val smiley = SgTyping.enabled
  Box(
    Modifier
      .align(Alignment.BottomStart)
      .fillMaxWidth()
      .padding(start = if (smiley) 6.dp else 16.dp, end = 64.dp, top = 6.dp, bottom = 6.dp)
      .heightIn(min = 40.dp),
    contentAlignment = Alignment.CenterStart
  ) {
    Row(
      Modifier.graphicsLayer {
        translationY = -inputAway * 44.dp.toPx()
        alpha = 1f - inputAway
      },
      verticalAlignment = Alignment.CenterVertically
    ) {
      if (smiley) SgEmojiSmiley(focus = { SgTyping.focusComposer() }, modifier = Modifier.padding(end = 4.dp))
      Box(Modifier.weight(1f)) { field() }
    }
    if (recIn > 0f || recLike) {
      val reviewLabel = stringResource(MR.strings.sx_voice_review)
      Box(
        Modifier
          .matchParentSize()
          .graphicsLayer {
            translationY = if (leavingUp) -leave * 44.dp.toPx() else (1f - recIn) * 44.dp.toPx()
            alpha = (if (leavingUp) 1f - leave else recIn) * (1f - knobFade)
          }
          .background(GoColors.Composer)
          .then(
            if (mode == GoMode.LOCKED) Modifier.clickable(
              interactionSource = remember { MutableInteractionSource() }, indication = null,
              onClickLabel = reviewLabel, role = Role.Button, onClick = onWaveTap
            ) else Modifier
          ),
        contentAlignment = Alignment.CenterStart
      ) {
        GoRecordingRow(mode, amps, knob > 0f, elapsedMs, voicePath)
      }
    }
  }
}

@Composable
private fun GoRecordingRow(mode: GoMode, amps: List<Float>, frozen: Boolean, elapsedMs: Int, voicePath: String?) {
  val audioPlaying = remember { mutableStateOf(false) }
  val progress = remember { mutableStateOf(0) }
  val duration = remember { mutableStateOf(max(1, elapsedMs)) }
  if (mode != GoMode.REVIEW && audioPlaying.value) {
    LaunchedEffect(Unit) { AudioPlayer.pause(audioPlaying, progress) }
  }
  val recordingLabel = stringResource(MR.strings.sx_voice_recording)
  Row(
    Modifier.fillMaxWidth().semantics { if (mode != GoMode.REVIEW) contentDescription = recordingLabel },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    if (mode == GoMode.REVIEW) {
      val playLabel = stringResource(if (audioPlaying.value) MR.strings.sx_voice_pause else MR.strings.sx_voice_play)
      GoRing(
        32.dp,
        Modifier
          .clickable(role = Role.Button, onClickLabel = playLabel) {
            if (audioPlaying.value) {
              AudioPlayer.pause(audioPlaying, progress)
            } else if (voicePath != null) {
              AudioPlayer.play(CryptoFile.plain(voicePath), audioPlaying, progress, duration, resetOnEnd = true, smallView = false)
            }
          }
          .semantics { contentDescription = playLabel }
      ) {
        SimpleGoIconView(if (audioPlaying.value) SimpleGoIcons.Pause else SimpleGoIcons.Play, 14.dp, GoColors.GoldLight)
      }
    } else {
      GoRecDot()
    }
    val playing = mode == GoMode.REVIEW && (audioPlaying.value || progress.value > 0)
    val pos = if (playing) (progress.value.toFloat() / max(1, duration.value)).coerceIn(0f, 1f) else 0f
    val warn = mode != GoMode.REVIEW && elapsedMs >= WARN_VOICE_MS
    val timeText = when {
      warn -> String.format(generalGetString(MR.strings.sx_voice_seconds_left), max(0, ceil((MAX_VOICE_MS - elapsedMs) / 1000f).toInt()))
      playing -> goTime((elapsedMs * pos / 1000).toInt())
      else -> goTime(elapsedMs / 1000)
    }
    val timeColor by androidx.compose.animation.animateColorAsState(if (warn) GoColors.Red else SimpleGo.Text, tween(300, easing = GoEase))
    Text(
      timeText,
      Modifier.widthIn(min = 38.dp),
      style = simpleGoTextStyle(15f, timeColor, FontWeight.SemiBold, SpaceGrotesk).copy(fontFeatureSettings = "tnum"),
      maxLines = 1
    )
    if (mode == GoMode.REVIEW) {
      GoReviewBars(amps, if (playing) pos else 1.01f, Modifier.weight(1f).height(34.dp))
    } else {
      GoLiveBars(amps, frozen, Modifier.weight(1f).height(34.dp))
    }
  }
}

/** The red dot of a running recording: it pulses once a second. */
@Composable
private fun GoRecDot() {
  val t = rememberInfiniteTransition()
  val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)))
  // 0 %, 100 %: opaque at full size; 50 %: 35 % at 80 %; ease-in-out between
  val k = FastOutSlowInEasing.transform(if (p < 0.5f) p * 2 else (1 - p) * 2)
  Box(
    Modifier
      .size(9.dp)
      .graphicsLayer { alpha = 1f - 0.65f * k; scaleX = 1f - 0.2f * k; scaleY = scaleX }
      .simpleGoGlow(10.dp, GoColors.Red.copy(alpha = 0.8f))
      .clip(CircleShape)
      .background(GoColors.Red)
  )
}

/** The live wave: the newest levels at the right, 3 dp bars with 3 dp gaps, fading out at the left over 16 dp. */
@Composable
private fun GoLiveBars(amps: List<Float>, frozen: Boolean, modifier: Modifier) {
  val snapshot = remember { mutableStateOf<List<Float>?>(null) }
  if (frozen && snapshot.value == null) snapshot.value = amps.takeLast(60)
  if (!frozen && snapshot.value != null) snapshot.value = null
  val levels = snapshot.value ?: amps
  Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
    val w = 3.dp.toPx()
    val step = w + 3.dp.toPx()
    val count = min(44, ((size.width + 3.dp.toPx()) / step).toInt())
    val shown = levels.takeLast(count)
    shown.forEachIndexed { i, v ->
      val x = size.width - (shown.size - i) * step + 3.dp.toPx()
      drawWaveBar(x, w, max(3.dp.toPx(), v * 30.dp.toPx()), lit = true, glow = true)
    }
    drawRect(
      Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = 16.dp.toPx()),
      blendMode = BlendMode.DstIn
    )
  }
}

/** The recording under review: 36 bars across the field, lit up to the playback position. */
@Composable
private fun GoReviewBars(amps: List<Float>, progress: Float, modifier: Modifier) {
  val bars = remember(amps.size) { compressLevels(amps, 36) }
  Canvas(modifier) {
    val w = 3.dp.toPx()
    val n = bars.size
    bars.forEachIndexed { i, v ->
      val x = if (n > 1) i * (size.width - w) / (n - 1) else 0f
      drawWaveBar(x, w, max(3.dp.toPx(), v * 28.dp.toPx()), lit = i.toFloat() / n < progress, glow = false)
    }
  }
}

internal fun compressLevels(a: List<Float>, n: Int): List<Float> =
  if (a.isEmpty()) List(n) { 0.2f } else List(n) { i -> a[(i.toLong() * a.size / n).toInt().coerceIn(0, a.size - 1)] }

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWaveBar(x: Float, w: Float, h: Float, lit: Boolean, glow: Boolean) {
  val top = (size.height - h) / 2
  val r = CornerRadius(w / 2, w / 2)
  if (lit && glow) {
    // box-shadow 0 0 6px gold 45 %
    val g = 3.dp.toPx()
    drawRoundRect(GoColors.GoldB.copy(alpha = 0.18f), Offset(x - g, top - g), Size(w + 2 * g, h + 2 * g), CornerRadius(w / 2 + g, w / 2 + g))
  }
  if (lit) {
    drawRoundRect(Brush.verticalGradient(listOf(GoColors.GoldLight, GoColors.GoldB), startY = top, endY = top + h), Offset(x, top), Size(w, h), r)
  } else {
    drawRoundRect(GoColors.BarIdle, Offset(x, top), Size(w, h), r)
  }
}

// Slide to cancel

/** "Slide to cancel" (recording) or "Slide to delete" (locked, review), shimmering; it fades in under the knob and out again. */
@Composable
private fun BoxScope.GoSlideText(mode: GoMode, knob: Float, redPhase: RedPhase?) {
  if (mode == GoMode.IDLE || knob <= 0f || redPhase != null) return
  val d = LocalDensity.current
  val k30 = with(d) { 30.dp.toPx() }
  val k70 = with(d) { 70.dp.toPx() }
  val k170 = with(d) { 170.dp.toPx() }
  val opacity = (knob / k30).coerceIn(0f, 1f) * (1f - ((knob - k70) / k170).coerceIn(0f, 1f))
  val text = "‹ ‹  " + stringResource(if (mode == GoMode.REC) MR.strings.sx_voice_slide_cancel else MR.strings.sx_voice_slide_delete)
  val t = rememberInfiniteTransition()
  val shine by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)))
  Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(52.dp).padding(end = 44.dp), contentAlignment = Alignment.Center) {
    Text(
      text,
      Modifier
        .graphicsLayer { alpha = opacity; compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
          drawContent()
          // background-size 300 %: the light band (42 % to 58 % of the gradient) crosses the text from left to right
          val w = size.width
          val cx = -0.5f * w + 2f * w * shine
          val half = 0.24f * w
          drawRect(
            Brush.horizontalGradient(
              0f to GoColors.SlideBase, 0.5f to GoColors.SlideLight, 1f to GoColors.SlideBase,
              startX = cx - half, endX = cx + half
            ),
            blendMode = BlendMode.SrcAtop
          )
        },
      style = simpleGoTextStyle(16f, GoColors.SlideBase, FontWeight.Medium, letterSpacing = androidx.compose.ui.unit.TextUnit(0.2f, androidx.compose.ui.unit.TextUnitType.Sp)),
      maxLines = 1
    )
  }
}

/**
 * The red stage: the field fills muted red behind the knob as a pill concentric with it. Armed at
 * the end, a red light sweeps through it. On release it holds the whole field with "Recording
 * discarded" and a check, then slides out to the left.
 */
@Composable
private fun BoxScope.GoRedTrack(knob: Float, armed: Boolean, redPhase: RedPhase?, composerWidth: Float) {
  val d = LocalDensity.current
  val base = with(d) { 52.dp.toPx() }
  val width = remember { Animatable(base) }
  val shift = remember { Animatable(0f) }
  LaunchedEffect(redPhase, knob) {
    when (redPhase) {
      RedPhase.DONE -> width.animateTo(composerWidth, tween(460, easing = BackEase))
      RedPhase.OUT -> shift.animateTo(1.04f, tween(380, easing = OutEase))
      null -> { width.snapTo(base + knob); shift.snapTo(0f) }
    }
  }
  val opacity = if (redPhase != null) 1f else (knob / with(d) { 60.dp.toPx() }).coerceIn(0f, 1f)
  if (opacity <= 0f) return
  val labelAlpha by animateFloatAsState(if (redPhase != null) 1f else 0f, tween(200, delayMillis = 120, easing = GoEase))
  val shape = RoundedCornerShape(26.dp)
  Box(
    Modifier
      .align(Alignment.BottomEnd)
      .height(52.dp)
      .width(with(d) { width.value.toDp() })
      .graphicsLayer { alpha = opacity; translationX = -shift.value * size.width }
      .clip(shape)
      .drawBehind {
        drawRect(Brush.horizontalGradient(0f to Color(0xFF241315), 0.55f to Color(0xFF3A1719), 1f to Color(0xFF4A1C1F)))
      }
      .border(1.dp, GoColors.Red.copy(alpha = 0.28f), shape)
  ) {
    if (armed && redPhase == null) {
      val t = rememberInfiniteTransition()
      val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = SweepEase)))
      Box(
        Modifier.matchParentSize().drawBehind {
          val bw = 90.dp.toPx()
          val x = -120.dp.toPx() + p * (composerWidth + 182.dp.toPx())
          drawRect(
            Brush.horizontalGradient(0f to Color.Transparent, 0.5f to GoColors.Red.copy(alpha = 0.16f), 1f to Color.Transparent, startX = x, endX = x + bw),
            Offset(x, 0f), Size(bw, size.height)
          )
        }
      )
    }
    if (labelAlpha > 0f) {
      Row(
        Modifier
          .align(Alignment.CenterEnd)
          .wrapContentWidth(Alignment.End, unbounded = true)
          .width(with(d) { composerWidth.toDp() })
          .graphicsLayer { alpha = labelAlpha },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
      ) {
        val pop = remember { Animatable(0f) }
        LaunchedEffect(Unit) { pop.animateTo(1f, tween(420, easing = GoSnapEase)) }
        SimpleGoIconView(SimpleGoIcons.Discarded, 18.dp, GoColors.RedText, Modifier.graphicsLayer { val s = snapScale(pop.value); scaleX = s; scaleY = s })
        Text(stringResource(MR.strings.sx_voice_discarded), style = simpleGoTextStyle(15f, GoColors.RedText, FontWeight.SemiBold), maxLines = 1)
      }
    }
  }
}

/** lockSnap of the design: 0 % scale 1, 45 % scale 1.3, 100 % scale 1. */
internal fun snapScale(p: Float): Float = if (p < 0.45f) 1f + 0.3f * (p / 0.45f) else 1.3f - 0.3f * ((p - 0.45f) / 0.55f)

// GO

@Composable
private fun GoButton(
  modifier: Modifier,
  recording: Boolean,
  recLike: Boolean,
  axis: Char?,
  knob: Float,
  kmax: Float,
  extY: Float,
  armed: Boolean,
  dragging: Boolean,
  canSend: Boolean,
  tray: Boolean,
  pulse: Float,
  hidden: Boolean,
  snapToEnd: Boolean,
  snapHome: Boolean,
) {
  val d = LocalDensity.current
  // B28: only the rim follows the connection state (heartbeat while connecting, grey offline)
  val heartbeat = rememberGoHeartbeat(if (SimpleGoConnectionStatus.enabled) SimpleGoConnectionStatus.phase.value else SimpleGoConnPhase.CONNECTED)
  val knobX = remember { Animatable(0f) }
  val stretch = remember { Animatable(0f) }
  LaunchedEffect(knob, dragging, snapToEnd, snapHome) {
    when {
      snapToEnd -> knobX.snapTo(kmax)
      snapHome || dragging -> knobX.snapTo(knob)
      // Released early: the knob springs back
      else -> knobX.animateTo(knob, tween(460, easing = BackEase))
    }
  }
  LaunchedEffect(extY, dragging) {
    if (dragging) stretch.snapTo(extY) else stretch.animateTo(extY, GoSprings.go())
  }
  val goAlpha by animateFloatAsState(if (hidden) 0f else 1f, if (snapHome || !hidden) snap() else tween(160, easing = GoEase))
  val gold by animateFloatAsState(if (canSend && !recLike) 1f else 0f, tween(220, easing = GoEase))
  val rim by androidx.compose.animation.animateColorAsState(
    when {
      canSend && !recLike -> GoColors.GoldRim
      armed -> GoColors.RedRim
      else -> GoColors.GoldB
    },
    tween(220, easing = GoEase)
  )
  val scale by animateFloatAsState(if (tray) 1.06f else 1f, GoSprings.press())
  // While recording at rest the glow is drawn by GoRecGlow inside the field's clip
  val inField = recording && axis == null
  // Sendeknopf.dc.html: "0 6px 18px rgba(212,175,55,.3)" with text, "0 0 14px rgba(212,175,55,.3)" otherwise
  val glowRadius = when {
    canSend && !recLike -> 18.dp
    else -> 14.dp
  }
  val glowOffset = if (canSend && !recLike) 6f else 0f
  val glowAlpha = 0.3f
  val extDp = with(d) { stretch.value.toDp() }
  val out = if (axis == 'y') (stretch.value / with(d) { 28.dp.toPx() }).coerceIn(0f, 1f) else 0f
  val innY = if (axis == 'y') ((stretch.value - with(d) { 30.dp.toPx() }) / with(d) { 60.dp.toPx() }).coerceIn(0f, 1f) else 0f
  val pill = RoundedCornerShape(percent = 50)
  // GO takes 44 dp in the layout; stretched, it grows upward over the conversation without moving the composer
  Box(
    modifier
      .size(44.dp)
      .wrapContentHeight(Alignment.Bottom, unbounded = true)
      .width(44.dp)
      .height(44.dp + extDp)
      .graphicsLayer { translationX = -knobX.value; alpha = goAlpha }
  ) {
    if (recording && axis == null) GoHalo(Modifier.align(Alignment.BottomEnd))
    Box(
      Modifier
        .matchParentSize()
        .graphicsLayer { val s = scale * pulse; scaleX = s; scaleY = s }
        .then(if (inField) Modifier else Modifier.goHeartbeatGlow(heartbeat, pill, glowRadius.value, GoColors.GoldB.copy(alpha = glowAlpha), follow = !recLike, offsetY = glowOffset))
        .clip(pill)
        .drawBehind {
          drawRect(ringGradient(size))
          if (gold > 0f) drawRect(goldGradient(size), alpha = gold)
        }
        .drawWithContent {
          drawContent()
          drawGoRimOver(heartbeat, rim, 2.dp.toPx(), follow = !recLike && !armed)
        }
    ) {
      GoSheen()
      // The label "GO", exactly centred in the 44 dp end cap; it leaves when GO stretches upward
      Box(
        Modifier
          .align(Alignment.BottomEnd)
          .size(44.dp)
          .graphicsLayer {
            translationY = out * 14.dp.toPx()
            val s = 1f - 0.45f * out
            scaleX = s; scaleY = s
            alpha = 1f - out
          },
        contentAlignment = Alignment.Center
      ) {
        val textColor = lerp(GoColors.GoldLight, GoColors.OnGold, gold)
        Text(
          "GO",
          style = simpleGoTextStyle(15f, textColor, FontWeight.Bold, SpaceGrotesk, lineHeight = 1f, align = TextAlign.Center).copy(
            shadow = Shadow(GoColors.GoldB.copy(alpha = 0.75f * (1f - gold)), blurRadius = with(d) { 10.dp.toPx() })
          ),
          maxLines = 1
        )
      }
      // The lock wipes in at the top while GO stretches
      if (innY > 0f) {
        val pop = remember { Animatable(0f) }
        LaunchedEffect(innY >= 1f) { if (innY >= 1f) { pop.snapTo(0f); pop.animateTo(1f, tween(420, easing = GoSnapEase)) } }
        Column(
          Modifier
            .align(Alignment.TopCenter)
            .padding(top = 14.dp)
            .graphicsLayer {
              translationY = (1f - innY) * 16.dp.toPx()
              val s = 0.7f + 0.3f * innY
              scaleX = s; scaleY = s
              alpha = innY
            },
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          GlowingLineIcon(
            if (innY >= 1f) SimpleGoIcons.LockClosed else SimpleGoIcons.LockOpen, 20.dp, GoColors.GoldLight,
            Modifier.graphicsLayer { val s = if (innY >= 1f) snapScale(pop.value) else 1f; scaleX = s; scaleY = s }
          )
          Text(
            stringResource(MR.strings.sx_voice_lock),
            style = simpleGoTextStyle(12f, GoColors.GoldLight, FontWeight.SemiBold).copy(shadow = Shadow(GoColors.GoldB.copy(alpha = 0.6f), blurRadius = with(d) { 10.dp.toPx() })),
            maxLines = 1
          )
        }
      }
    }
  }
}

/**
 * The glow of GO while recording (8 dp at 45 %, `Sendeknopf.dc.html`). It is drawn in the field, inside the
 * pill's clip, so the glow fades out at the field edge. [pulse] is GO's press scale. The same 44 dp cap as GO.
 */
@Composable
private fun BoxScope.GoRecGlow(pulse: Float) {
  Box(
    Modifier
      .align(Alignment.BottomEnd)
      .padding(end = 4.dp, bottom = 4.dp)
      .size(44.dp)
      .graphicsLayer { scaleX = pulse; scaleY = pulse }
      .simpleGoGlow(8.dp, GoColors.GoldB.copy(alpha = 0.45f), RoundedCornerShape(percent = 50))
  )
}

/**
 * The halo of a running recording (`.rec-halo`): a gold ring that grows from 44 dp to exactly 52 dp,
 * the height of the field, and fades from 0.7 to 0, every 1.3 s. It stays inside the field.
 */
@Composable
private fun GoHalo(modifier: Modifier) {
  val t = rememberInfiniteTransition()
  val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = HaloEase)))
  Box(
    modifier
      .size(44.dp)
      .graphicsLayer { val s = 1f + (52f / 44f - 1f) * p; scaleX = s; scaleY = s; alpha = 0.7f * (1f - p) }
      .border(2.dp, GoColors.GoldB, CircleShape)
  )
}

/** The GO sheen: the light that runs once around the main GO, here once when the composer appears. */
@Composable
private fun BoxScope.GoSheen() {
  val p = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(900)
    p.animateTo(1f, tween(2400, easing = SheenEase))
  }
  val v = p.value
  if (v <= 0f || v >= 1f) return
  // 0 %: transparent, 12 % to 85 %: visible, 100 %: transparent
  val alpha = when {
    v < 0.12f -> v / 0.12f
    v > 0.85f -> (1f - v) / 0.15f
    else -> 1f
  }
  Box(
    Modifier.matchParentSize().drawBehind {
      val stroke = 2.dp.toPx()
      rotate(v * 360f - 90f) {
        drawCircle(
          Brush.sweepGradient(
            0f to GoColors.SlideLight.copy(alpha = 0f),
            28f / 360f to Color(0xFFFFF3C4).copy(alpha = 0.95f * alpha),
            64f / 360f to GoColors.SlideLight.copy(alpha = 0f),
            1f to GoColors.SlideLight.copy(alpha = 0f),
          ),
          radius = size.minDimension / 2 - stroke / 2,
          style = Stroke(stroke)
        )
      }
    }
  )
}
