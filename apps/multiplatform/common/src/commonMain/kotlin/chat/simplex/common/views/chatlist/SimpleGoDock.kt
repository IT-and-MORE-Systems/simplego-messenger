package chat.simplex.common.views.chatlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.SimpleGoConnPhase
import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.platform.appPlatform
import chat.simplex.common.views.chat.item.LocalWindowWidth
import chat.simplex.common.simplego.dock.DockSlide
import chat.simplex.common.simplego.dock.DockValues
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Where the Dock stands above the screen's bottom edge: on the edge itself (Sascha, 2026-12-15). Like the
 * Phone's, the Dock reaches into Android's swipe-up zone and its background fills down to the edge. Taps,
 * holds and drags on GO and the side handles work there; only a swipe up from the very edge is Android's
 * home gesture, and no gesture of the Dock is a swipe up.
 */
val SIMPLEGO_DOCK_BASE = 0.dp

/**
 * 1 u of the Dock (design system, request 183): the screen's width / 480, measured at runtime, so that the
 * Dock is the Phone's 480 px Dock at any width. The desktop keeps 1 u = 1 dp (the Dock is the phone's; B34).
 */
@Composable
fun simpleGoDockUnit(): Dp {
  if (!appPlatform.isAndroid) return 1.dp
  val px = LocalWindowInfo.current.containerSize.width
  val width = if (px > 0) with(LocalDensity.current) { px.toDp() } else LocalWindowWidth()
  return width / DockValues.SCREEN_UNITS
}

/** The solid dock: 104 u from the screen's bottom edge. */
val SIMPLEGO_DOCK_HEIGHT: Dp
  @Composable get() = simpleGoDockUnit() * DockValues.DOCK_HEIGHT
/** Where search, scanner and link open: the centre, and 135 u right or left of it (the ends of the stretched button). */
private const val REVEAL_SIDE = 135f

/** Where a board opens from: the centre of the button, or one of its stretched ends. */
enum class GoReveal(val side: Int) { LEFT(-1), CENTRE(0), RIGHT(1) }

/** The centre of the GO button from the bottom edge, for the circle reveal and the shockwave: the Dock's centre line, 52 u. */
fun goCentreFromBottom(bottomInset: Dp, u: Dp): Dp = bottomInset + u * (DockValues.DOCK_HEIGHT - DockValues.GO_LINE)

fun goRevealOffset(reveal: GoReveal, u: Dp): Dp = u * (REVEAL_SIDE * reveal.side)

/**
 * The Dock's own area: every GO effect (glow, pulse, flash ring, shockwave, globe) and the sides draw only
 * inside it, below the Dock's 1 dp line; nothing draws over that line.
 */
fun Modifier.simpleGoDockClip(): Modifier = drawWithContent {
  clipRect(top = 1.dp.toPx()) { this@drawWithContent.drawContent() }
}

/**
 * SimpleGo: the solid dock with the round GO button (Main.dc.html). Sizes in u ([simpleGoDockUnit]). The
 * dock is 104 u high from the screen's bottom edge with a straight 1 dp hairline on top; nothing scrolls
 * behind it. GO is a 72 u circle in the Dock's exact vertical centre, 16 u below its line and 16 u above the
 * screen's edge, with the static chevrons on both sides on the same centre line, a gold glint that runs once
 * around the rim when the screen appears, and a gold shockwave when a drag opens a board. Every effect of
 * GO stays inside the Dock. [onAction] gets the decisions of [GoGestures], measured in u.
 *
 * B34: with the Dock's side handles (Phone handover 16): while a side opens, GO and the chevrons move
 * with the parallax and fade, and GO does nothing. The handles show with the chevrons (no board open).
 */
@Composable
fun BoxScope.SimpleGoDock(boardOpen: Boolean, showChevrons: Boolean, bottomInset: Dp, onAction: (GoAction) -> Unit) {
  val palette = simpleGoPalette()
  val density = LocalDensity.current
  val u = simpleGoDockUnit()
  val goSize = u * DockValues.GO_SIZE
  val goBottom = u * DockValues.GO_BELOW
  val dockHeight = u * DockValues.DOCK_HEIGHT
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val gestures = remember { GoGestures() }
  // B34: the slide of the Dock's sides and the help of a tile
  val slide = remember { DockSlideState() }
  val help = remember { mutableStateOf<DockHelpRequest?>(null) }
  val sides = SgDock.enabled
  val middleShift = if (sides) slide.off * DockValues.PARALLAX else 0f
  val middleAlpha = if (sides) DockSlide.middleAlpha(slide.progress) else 1f
  val sideOpen = sides && slide.progress > 0f
  val currentSideOpen by rememberUpdatedState(sideOpen)
  val currentBoardOpen by rememberUpdatedState(boardOpen)
  val currentOnAction by rememberUpdatedState(onAction)

  var axis by remember { mutableStateOf(GoAxis.NONE) }
  var dragging by remember { mutableStateOf(false) }
  var pressed by remember { mutableStateOf(false) }
  var dragDown by remember { mutableStateOf(0f) }
  // The stretch (dp) and its side; it springs back after the release
  val stretch = remember { Animatable(0f) }
  var side by remember { mutableStateOf(1) }
  val scale by animateFloatAsState(if (pressed && !dragging) 0.94f else 1f, SimpleGo.press(), label = "goPress")
  // The shockwave
  val wave = remember { Animatable(0f) }
  var waveReveal by remember { mutableStateOf<GoReveal?>(null) }

  fun act(action: GoAction) {
    when (action) {
      GoAction.SEARCH -> waveReveal = GoReveal.CENTRE
      GoAction.SCAN -> waveReveal = GoReveal.RIGHT
      GoAction.LINK -> waveReveal = GoReveal.LEFT
      GoAction.SECURITY_CENTRE -> haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
      else -> {}
    }
    if (action == GoAction.SEARCH || action == GoAction.SCAN || action == GoAction.LINK) {
      scope.launch {
        wave.snapTo(0f)
        wave.animateTo(1f, tween(760, easing = CubicBezierEasing(0.2f, 0.7f, 0.3f, 1f)))
        waveReveal = null
      }
    }
    if (action != GoAction.NONE) currentOnAction(action)
  }

  // The dock
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .fillMaxWidth()
      .height(dockHeight + bottomInset)
      .background(palette.background)
      .drawBehind { drawRect(SimpleGo.Hairline, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
  )

  // GO's layer: the shockwave, the chevrons and GO with all its effects, drawn only inside the Dock
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .fillMaxWidth()
      .height(dockHeight + bottomInset)
      .simpleGoDockClip()
  ) {
    // The shockwave: a 44 u gold ring from the button, scaled from 0.3 to 26 in 760 ms
    val reveal = waveReveal
    if (reveal != null) {
      Canvas(Modifier.matchParentSize()) {
        val p = wave.value
        val r = (u * 22f).toPx() * (0.3f + 25.7f * p)
        val c = Offset(size.width / 2 + goRevealOffset(reveal, u).toPx(), size.height - goCentreFromBottom(bottomInset, u).toPx())
        val a = 1f - p
        drawCircle(SimpleGo.Gold.copy(alpha = 0.35f * a), r, c, style = Stroke((u * 10f).toPx()))
        drawCircle(SimpleGo.GoldLight.copy(alpha = a), r, c, style = Stroke((u * 2f).toPx()))
      }
    }

    // The chevrons: three per side, brightest nearest the button, on GO's centre line; hidden while the
    // button is dragged
    val chevronAlpha by animateFloatAsState(if (showChevrons && !dragging) 1f else 0f, tween(200), label = "chevrons")
    if (chevronAlpha > 0f) {
      val room = u * CHEVRON_GLOW_ROOM
      Row(
        Modifier
          .align(Alignment.BottomCenter)
          // The row's centre (a chevron is 18 u high) on the Dock's centre line
          .padding(bottom = goCentreFromBottom(bottomInset, u) - u * (CHEVRON_HEIGHT / 2) - room)
          .graphicsLayer {
            alpha = chevronAlpha * middleAlpha
            translationX = (u * middleShift).toPx()
          }
          // Room for the glow inside the layer of the fade
          .padding(room),
        verticalAlignment = Alignment.CenterVertically
      ) {
        GoChevrons(left = true, u)
        Spacer(Modifier.width(goSize + u * (CHEVRON_GAP * 2)))
        GoChevrons(left = false, u)
      }
    }

    // The button: centred; it stretches towards the side it is pushed to
    val ext = stretch.value
    val width = goSize + u * ext
    val shift = if (side > 0) ext / 2 else -ext / 2
    val glint = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
      delay(900)
      glint.animateTo(1f, tween(2400, easing = LinearEasing))
    }
    val description = stringResource(MR.strings.sx_go_description)
    // B28: the connection state on GO (heartbeat while connecting, grey offline)
    val heartbeat = rememberGoHeartbeat(if (SimpleGoConnectionStatus.enabled) SimpleGoConnectionStatus.phase.value else SimpleGoConnPhase.CONNECTED)
    // The visible button
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = bottomInset + goBottom)
        .offset { IntOffset((u * shift).roundToPx(), 0) }
        .size(width, goSize)
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
          alpha = middleAlpha
          translationX = (u * middleShift).toPx()
        }
        .goHeartbeatGround(heartbeat, RoundedCornerShape(50), u) { stretch.value * 0.12f }
        .drawWithContent {
          drawContent()
          drawGoRim(heartbeat, (u * DockValues.GO_RIM).toPx())
          drawGlint(glint.value, (u * DockValues.GO_RIM).toPx())
        },
      contentAlignment = Alignment.Center
    ) {
      GoContent(ext, side, axis, dragDown, dragging, heartbeat, u)
    }
    // The touch area: the circle at rest, fixed, so that the drag is measured against the screen
    // and not against the stretching button. A drag keeps going to it outside its bounds.
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = bottomInset + goBottom)
        .size(goSize)
        .then(
          if (sideOpen) Modifier.clearAndSetSemantics { }
          else Modifier.semantics(mergeDescendants = true) {
            contentDescription = description
            role = Role.Button
            onClick { act(if (currentBoardOpen) GoAction.CLOSE_BOARD else GoAction.TOGGLE_MENU); true }
          }
        )
        .pointerInput(u) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // While a side of the Dock is open GO is faded and does nothing
            if (currentSideOpen) return@awaitEachGesture
            val t0 = down.uptimeMillis
            gestures.down(t0, currentBoardOpen)
            pressed = true
            val holdJob: Job = scope.launch {
              delay(gestures.holdMs)
              val a = gestures.holdDue(t0 + gestures.holdMs)
              if (a != GoAction.NONE) {
                pressed = false
                act(a)
              }
            }
            var upTime: Long? = null
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (!change.pressed) {
                upTime = change.uptimeMillis
                change.consume()
                break
              }
              // The finger in u, as GO's sizes
              val d = (change.position - down.position) / with(density) { u.toPx() }
              gestures.move(d.x, d.y)
              if (gestures.dragging) {
                holdJob.cancel()
                change.consume()
                dragging = true
                axis = gestures.axis
                dragDown = gestures.dragDown
                if (gestures.axis == GoAxis.X) {
                  side = if (gestures.dragX >= 0) 1 else -1
                  scope.launch { stretch.snapTo(gestures.stretch) }
                }
              }
            }
            holdJob.cancel()
            val action = if (upTime != null) gestures.up(upTime, currentBoardOpen) else {
              gestures.cancel()
              GoAction.NONE
            }
            pressed = false
            dragging = false
            dragDown = 0f
            axis = GoAxis.NONE
            scope.launch { stretch.animateTo(0f, SimpleGo.go()) }
            act(action)
          }
        }
    )
  }
  // B34: the side handles and their panels, and the help of a tile over everything
  if (sides) {
    SimpleGoDockSides(slide, shown = showChevrons, bottomInset = bottomInset, u = u) { help.value = it }
    SimpleGoDockHelp(help.value) { help.value = null }
  }
}

/** The chevrons' distance from GO, u. */
private const val CHEVRON_GAP = 10f
/** The icons of the action labels: CSS "drop-shadow(0 0 4px rgba(212,175,55,.8))" (GoReference-approved). */
private val LabelIconGlow = SimpleGo.Gold.copy(alpha = 0.8f)
/** Room around a label for its glow, u. */
private const val GLOW_ROOM = 12f
/**
 * Room around the word GO for its glow, u: the text shadow of CSS 14 u (sigma 7 u) reaches 21 u (3 sigma);
 * 24 u leaves it whole, also while the word fades or is blurred by a push.
 */
private const val WORD_GLOW_ROOM = 24f

@Composable
private fun GoChevrons(left: Boolean, u: Dp) {
  // Opacity 0.2, 0.45, 0.8 from the outside in, with a gold glow
  val alphas = if (left) listOf(0.2f, 0.45f, 0.8f) else listOf(0.8f, 0.45f, 0.2f)
  Row(horizontalArrangement = Arrangement.spacedBy(u * 2f)) {
    for (a in alphas) {
      // Each chevron keeps its 10 x 18 u place; its layer (the opacity of the whole chevron with
      // its glow, as in CSS) is CHEVRON_GLOW_ROOM larger on every side, so that the glow is not cut off
      Box(Modifier.size(u * 10f, u * CHEVRON_HEIGHT), contentAlignment = Alignment.Center) {
        Canvas(Modifier.requiredSize(u * (10f + CHEVRON_GLOW_ROOM * 2), u * (CHEVRON_HEIGHT + CHEVRON_GLOW_ROOM * 2)).graphicsLayer { alpha = a }) {
          val s = u.toPx()
          val o = CHEVRON_GLOW_ROOM * s
          val path = Path().apply {
            if (left) { moveTo(o + 8 * s, o + 2 * s); lineTo(o + 2 * s, o + 9 * s); lineTo(o + 8 * s, o + 16 * s) }
            else { moveTo(o + 2 * s, o + 2 * s); lineTo(o + 8 * s, o + 9 * s); lineTo(o + 2 * s, o + 16 * s) }
          }
          // The glow under the chevron: drop-shadow(0 0 4px gold 70 %) at the device's resolution
          drawShapeGlow(if (left) "go.chevron.left" else "go.chevron.right", CHEVRON_GLOW_SIGMA * s, SimpleGo.Gold.copy(alpha = CHEVRON_GLOW_ALPHA)) {
            drawPath(path, Color.White, style = Stroke(CHEVRON_STROKE * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
          }
          drawPath(path, SimpleGo.GoldLight, style = Stroke(CHEVRON_STROKE * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
      }
    }
  }
}

/** A chevron's height and the room for its glow, u; its shape runs from 2 to 16 of the 18, centred. */
private const val CHEVRON_HEIGHT = 18f
private const val CHEVRON_GLOW_ROOM = 14f

private const val CHEVRON_STROKE = 2.2f
private const val CHEVRON_GLOW_SIGMA = 4f
private const val CHEVRON_GLOW_ALPHA = 0.7f

/**
 * The label and the action labels of the button, as in the design: while stretching, "GO"
 * slides out sideways and fades (progress = stretch / 28 u); the action label wipes in from the
 * stretched end (progress = (stretch - 36 u) / 64 u). Dragging down shows the search symbol. Every size
 * in [u], the text too.
 */
@Composable
private fun BoxScope.GoContent(ext: Float, side: Int, axis: GoAxis, dragDown: Float, dragging: Boolean, heartbeat: GoHeartbeat, u: Dp) {
  val density = LocalDensity.current
  val out = when {
    axis == GoAxis.Y -> (dragDown / 12f).coerceIn(0f, 1f)
    else -> (ext / 28f).coerceIn(0f, 1f)
  }
  val inn = ((ext - 36f) / 64f).coerceIn(0f, 1f)
  val down = if (axis == GoAxis.Y) ((dragDown - 14f) / 18f).coerceIn(0f, 1f) else 0f
  val labelStyle = TextStyle(
    fontFamily = Inter,
    fontSize = 16.sp * u.value,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.2.sp * u.value,
    color = SimpleGo.GoldLight,
    shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.6f), Offset.Zero, with(density) { cssTextShadowRadius(u * 10f) })
  )

  // GO, centred by its letters on the Dock's centre line: the letters' middle (G and O run from -14 to 714
  // of 1000 in Space Grotesk Bold: 0.35 em above the baseline) exactly on the middle of the button, not the
  // middle of the line box placed in whole pixels; while connecting the globe takes its place (B34),
  // offline it is grey
  val grey = heartbeat.grey.value
  val wordSize = 22.sp * u.value
  var baseline by remember { mutableFloatStateOf(Float.NaN) }
  var textTop by remember { mutableFloatStateOf(0f) }
  var buttonHeight by remember { mutableFloatStateOf(0f) }
  val wordRoom = u * WORD_GLOW_ROOM
  Text(
    "GO",
    Modifier
      // The word's layer holds its glow: WORD_GLOW_ROOM around the text, larger than the button if need be
      .wrapContentSize(unbounded = true)
      .onPlaced { c ->
        textTop = c.positionInParent().y + with(density) { wordRoom.toPx() }
        buttonHeight = (c.parentLayoutCoordinates?.size?.height ?: 0).toFloat()
      }
      .graphicsLayer {
        // While it fades its opacity applies to each drawing, without an offscreen copy cut to the layer
        compositingStrategy = CompositingStrategy.ModulateAlpha
        val capShift = if (baseline.isNaN() || buttonHeight <= 0f) 0f else buttonHeight / 2f + 0.35f * wordSize.toPx() - (textTop + baseline)
        val move = with(density) { if (axis == GoAxis.Y) 0f else (-side * out * (u * 34f).toPx()) }
        translationX = move
        translationY = capShift + if (axis == GoAxis.Y) with(density) { out * (u * 18f).toPx() } else 0f
        val s = (1f - 0.45f * out) * heartbeat.wordScale
        scaleX = s
        scaleY = s
        alpha = (1f - out) * heartbeat.wordAlpha
      }
      .then(if (out > 0f) Modifier.blur(u * (out * 3f), BlurredEdgeTreatment.Unbounded) else Modifier)
      .padding(wordRoom),
    style = TextStyle(
      fontFamily = SpaceGrotesk,
      fontSize = wordSize,
      fontWeight = FontWeight.Bold,
      letterSpacing = 3.sp * u.value,
      color = lerp(SimpleGo.GoldLight, GoHeartbeat.OfflineWord, grey),
      shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.75f * (1f - grey)), Offset.Zero, with(density) { cssTextShadowRadius(u * 14f) })
    ),
    maxLines = 1,
    onTextLayout = { r -> baseline = r.firstBaseline }
  )
  // The globe while connecting (B34), in the circle of the button; it leaves as GO does when the button is pushed
  GoGlobe(heartbeat, u, Modifier.graphicsLayer {
    translationX = with(density) { if (axis == GoAxis.Y) 0f else (-side * out * (u * 34f).toPx()) }
    alpha = 1f - out
  })

  // Right: "QR scannen" with the scan symbol, wiping in from the right end. The wipe clips with
  // GLOW_ROOM around the label, so that its glow is not cut off
  if (side > 0 && inn > 0f) {
    Row(
      Modifier
        .align(Alignment.CenterEnd)
        .padding(end = u * (22f - GLOW_ROOM))
        .graphicsLayer { translationX = with(density) { (1f - inn) * (u * 26f).toPx() } }
        .drawWithContent { clipRect(left = size.width * (1f - inn)) { this@drawWithContent.drawContent() } }
        .padding(u * GLOW_ROOM),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(u * 8f)
    ) {
      Text(stringResource(MR.strings.sx_go_scan), style = labelStyle, maxLines = 1)
      SimpleGoGlowIcon(SimpleGoDesignIcons.ScanBold, u * 20f, SimpleGo.GoldLight, LabelIconGlow, u * 4f)
    }
  }
  // Left: "Link erzeugen" with the link symbol, wiping in from the left end
  if (side < 0 && inn > 0f) {
    Row(
      Modifier
        .align(Alignment.CenterStart)
        .padding(start = u * (22f - GLOW_ROOM))
        .graphicsLayer { translationX = with(density) { -(1f - inn) * (u * 26f).toPx() } }
        .drawWithContent { clipRect(right = size.width * inn) { this@drawWithContent.drawContent() } }
        .padding(u * GLOW_ROOM),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(u * 8f)
    ) {
      SimpleGoGlowIcon(SimpleGoDesignIcons.LinkBold, u * 20f, SimpleGo.GoldLight, LabelIconGlow, u * 4f)
      Text(stringResource(MR.strings.sx_go_link), style = labelStyle, maxLines = 1)
    }
  }
  // Down: the search symbol
  if (down > 0f) {
    SimpleGoGlowIcon(
      SimpleGoDesignIcons.Search, u * 22f, SimpleGo.GoldLight, LabelIconGlow, u * 4f,
      Modifier.graphicsLayer {
        translationY = with(density) { -(1f - down) * (u * 18f).toPx() }
        val s = 0.6f + 0.4f * down
        scaleX = s
        scaleY = s
        alpha = down
      }
    )
  }
}

private val TorLand = Color(0xFFB98BDC)
private val TorGround = Color(0xFF1F132B)

/**
 * The globe in GO while it connects (16.9): 46 u, 13 u from the rim, one turn in 12 s counted from the start of
 * connecting; violet while Tor connects (on Android: waiting for Orbot), else the accent's top colour on its
 * dark surface. It turns only while it shows.
 */
@Composable
private fun GoGlobe(heartbeat: GoHeartbeat, u: Dp, modifier: Modifier) {
  val visible = heartbeat.globeAlpha > 0f
  val globe = remember { SimpleGoGlobe() }
  val angle = remember { mutableFloatStateOf(0f) }
  if (visible) {
    LaunchedEffect(Unit) {
      val start = withFrameMillis { it }
      while (true) {
        withFrameMillis { angle.floatValue = SimpleGoGlobe.angle((it - start).toFloat()) }
      }
    }
  }
  if (!visible) return
  val accent = SimpleGoAccent.current.value
  val tor = SimpleGoConnectionStatus.torStep.value
  val land by animateColorAsState(if (tor) TorLand else accent.top, tween(300), label = "globeLand")
  val ground by animateColorAsState(if (tor) TorGround else accent.surface, tween(300), label = "globeGround")
  Canvas(modifier.size(u * DockValues.GLOBE_SIZE)) {
    with(globe) { draw(center, size.minDimension / 2 * GLOBE_RADIUS, angle.floatValue, land, ground, heartbeat.globeAlpha) }
  }
}

/** The sphere's radius in its box: 22.8 of 46 on the Phone. */
private const val GLOBE_RADIUS = 22.8f / 23f

/**
 * A CSS text-shadow blur of [blur] as the blur radius of a Compose [Shadow]: CSS blurs with a standard
 * deviation of half its length, the shadow layer of the text with 0.57735 x its radius + 0.5 px.
 */
private fun Density.cssTextShadowRadius(blur: Dp): Float = ((blur.toPx() / 2f - 0.5f) / 0.57735f).coerceAtLeast(0f)

/** The timing of the sheen (CSS cubic-bezier(.65,0,.35,1)). */
private val SheenEase = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/**
 * The sheen of the reference ("goOnce", 2400 ms after 900 ms, once): one conic highlight of 64 degrees,
 * brightest at 28 degrees, sweeping once around the rim. As in the CSS keyframes, the angle eases over the
 * whole time [t] (0 to 1, linear), the opacity rises over the first 12 % and falls over the last 15 %,
 * each part eased on its own. It then rests.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlint(t: Float, w: Float) {
  if (t <= 0f || t >= 1f) return
  val a = when {
    t < 0.12f -> SheenEase.transform(t / 0.12f)
    t > 0.85f -> 1f - SheenEase.transform((t - 0.85f) / 0.15f)
    else -> 1f
  }
  val p = SheenEase.transform(t)
  val c = Offset(size.width / 2, size.height / 2)
  val clear = SimpleGo.Glint.copy(alpha = 0f)
  val brush = Brush.sweepGradient(
    0f to clear, (28f / 360f) to SimpleGo.Glint.copy(alpha = 0.95f * a), (64f / 360f) to clear, 1f to clear,
    center = c
  )
  // The conic gradient starts at the top; a sweep gradient at 3 o'clock
  rotate(360f * p - 90f, c) {
    drawRoundRect(
      brush,
      topLeft = Offset(w / 2, w / 2),
      size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
      cornerRadius = androidx.compose.ui.geometry.CornerRadius((size.height - w) / 2),
      style = Stroke(w)
    )
  }
}
