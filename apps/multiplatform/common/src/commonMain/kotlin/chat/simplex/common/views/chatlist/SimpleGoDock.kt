package chat.simplex.common.views.chatlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.SimpleGoConnPhase
import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.platform.appPlatform
import chat.simplex.common.views.chat.item.LocalWindowWidth
import chat.simplex.common.simplego.dock.DockSlide
import chat.simplex.common.simplego.dock.DockValues
import chat.simplex.common.simplego.dock.GoOpening
import chat.simplex.common.simplego.dock.GoOpeningSpring
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.text.sgExactTextStyle
import chat.simplex.common.simplego.ui.SgMenuClose
import chat.simplex.common.simplego.ui.SgMenuValues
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

/** The solid dock: 92 u from the screen's bottom edge. */
val SIMPLEGO_DOCK_HEIGHT: Dp
  @Composable get() = simpleGoDockUnit() * DockValues.DOCK_HEIGHT
/** The centre of the GO button from the bottom edge, for the circle reveal and the shockwave: the Dock's centre line, 46 u. */
fun goCentreFromBottom(bottomInset: Dp, u: Dp): Dp = bottomInset + u * (DockValues.DOCK_HEIGHT - DockValues.GO_LINE)

/**
 * The Dock's own area: every GO effect (glow, pulse, flash ring, shockwave, globe) and the sides draw only
 * inside it, below the Dock's 1 u line; nothing draws over that line.
 */
fun Modifier.simpleGoDockClip(u: Dp): Modifier = drawWithContent {
  clipRect(top = u.toPx()) { this@drawWithContent.drawContent() }
}

/**
 * SimpleGo: the solid dock with the round GO button (template release 1, sections 2, 3 and 11). Sizes in u
 * ([simpleGoDockUnit]). The dock is 92 u high from the screen's bottom edge, a plain ground with a straight
 * 1 u hairline on top; nothing scrolls behind it. GO is a 66 u circle in the Dock's exact vertical centre, 13 u
 * below its top and 13 u above the screen's edge, with the static chevrons on both sides on the same centre
 * line, a gold glint that runs once around the rim when the screen appears, and a gold shockwave when a drag
 * opens a board. Pushed sideways GO opens ([GoOpening]): it keeps its place, and an extension with the word
 * grows out of it under one continuous rim. Every effect of GO stays inside the Dock. [onAction] gets the
 * decisions of [GoGestures], measured in u.
 *
 * B34: with the Dock's side handles (Phone handover 16): while a side opens, GO and the chevrons move
 * with the parallax and fade, and GO does nothing. The handles show with the chevrons (no board open).
 *
 * B35b and B35e: while a menu is open above the Dock or a contact is folded open ([upperClose]) GO shows a red
 * X in its ring, and all a tap does is close it; hold, double tap and pull do nothing. [showSides]: the side
 * handles step back while a contact is open.
 */
@Composable
fun BoxScope.SimpleGoDock(boardOpen: Boolean, showChevrons: Boolean, bottomInset: Dp, showSides: Boolean = true, upperClose: (() -> Unit)? = null, onAction: (GoAction) -> Unit) {
  val density = LocalDensity.current
  val u = simpleGoDockUnit()
  val goSize = u * DockValues.GO_SIZE
  val goBottom = u * DockValues.GO_BELOW
  val dockHeight = u * DockValues.DOCK_HEIGHT
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  // The first 6 u only decide the direction; the threshold counts from there
  val gestures = remember { GoGestures(slopDp = GoOpening.DEAD_ZONE, sideDp = GoOpening.DEAD_ZONE + GoOpening.ARMED_AT) }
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
  val currentUpperClose by rememberUpdatedState(upperClose)
  val closeX by animateFloatAsState(if (upperClose != null) 1f else 0f, tween(SgMenuValues.RISE_MS, easing = SimpleGoPageEasing), label = "menuX")
  // When the X was tapped: a second tap right after it is the end of the first, not a tap on GO
  var closedAt by remember { mutableStateOf(-10_000L) }

  var axis by remember { mutableStateOf(GoAxis.NONE) }
  var pressed by remember { mutableStateOf(false) }
  var dragDown by remember { mutableStateOf(0f) }
  // GO's sideways travel ([GoOpening], u, > 0 to the right); it springs back after the release
  val opening = remember { mutableFloatStateOf(0f) }
  var closing by remember { mutableStateOf<Job?>(null) }
  val scale by animateFloatAsState(if (pressed) DockValues.GO_PRESSED else 1f, SimpleGo.press(), label = "goPress")
  // The shockwave
  val wave = remember { Animatable(1f) }

  fun act(action: GoAction) {
    if (action == GoAction.SECURITY_CENTRE) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
    if (action == GoAction.SEARCH || action == GoAction.SCAN || action == GoAction.LINK) {
      scope.launch {
        wave.snapTo(0f)
        wave.animateTo(1f, tween(760, easing = CubicBezierEasing(0.2f, 0.7f, 0.3f, 1f)))
      }
    }
    if (action != GoAction.NONE) currentOnAction(action)
  }

  // The dock: its plain ground under the hairline. The starry sky (SgSkyView) is not drawn: it becomes an option (B37)
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .fillMaxWidth()
      .height(dockHeight + bottomInset)
      .drawBehind {
        drawRect(SimpleGo.SkyGround)
        drawRect(SimpleGo.Hairline, size = Size(size.width, u.toPx()))
      }
  )

  // GO's layer: the shockwave, the chevrons and GO with all its effects, drawn only inside the Dock
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .fillMaxWidth()
      .height(dockHeight + bottomInset)
      .simpleGoDockClip(u)
  ) {
    // The shockwave: GO's circle as a gold ring, growing from 1 to 7 times its size in 760 ms
    if (wave.value < 1f) {
      Canvas(Modifier.matchParentSize()) {
        val a = WAVE_ALPHA * (1f - wave.value)
        val c = Offset(size.width / 2, size.height - goCentreFromBottom(bottomInset, u).toPx())
        val r = goSize.toPx() / 2f
        // The glow keeps its shape while it grows: drawn once at the size of GO and scaled as CSS scales it
        scale(1f + 6f * wave.value, c) {
          val outside = Path().apply { addOval(Rect(c, r)) }
          clipPath(outside, ClipOp.Difference) { drawSimpleGoDiscGlow(c, r, (u * 18f).toPx(), SimpleGo.Gold.copy(alpha = 0.5f * a)) }
          val w = (u * 2f).toPx()
          drawCircle(SimpleGo.Gold.copy(alpha = a), r - w / 2, c, style = Stroke(w))
        }
      }
    }

    // The chevrons: three per side, brightest nearest the button, on GO's centre line; those on the side GO
    // opens into fade with its way
    val chevronAlpha by animateFloatAsState(if (showChevrons && axis != GoAxis.Y) 1f else 0f, tween(200), label = "chevrons")
    if (chevronAlpha > 0f) {
      val room = u * CHEVRON_GLOW_ROOM
      for (right in listOf(false, true)) {
        val centre = if (right) CHEVRONS_RIGHT else -CHEVRONS_LEFT
        Box(
          Modifier
            .align(Alignment.BottomCenter)
            // The row's centre (a chevron is 18 u high) on the Dock's centre line
            .padding(bottom = goCentreFromBottom(bottomInset, u) - u * (CHEVRON_HEIGHT / 2) - room)
            .graphicsLayer {
              alpha = chevronAlpha * middleAlpha * GoOpening.chevronAlpha(opening.floatValue, right)
              translationX = (u * (middleShift + centre)).toPx()
            }
            // Room for the glow inside the layer of the fade
            .padding(room)
        ) {
          GoChevrons(left = !right, u)
        }
      }
    }

    // The button: centred, it never moves; pushed sideways it opens towards that side
    val opened by remember { derivedStateOf { GoOpening.length(opening.floatValue) >= GoOpening.MIN_LENGTH } }
    val toRight by remember { derivedStateOf { opening.floatValue >= 0f } }
    val armed by remember { derivedStateOf { GoOpening.armed(opening.floatValue) } }
    val glint = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
      delay(900)
      glint.animateTo(1f, tween(2400, easing = LinearEasing))
    }
    val description = simpleGoGestures(MR.strings.sx_go_description, MR.strings.sx_go_description_double)
    val scanLabel = stringResource(MR.strings.sx_go_scan)
    val linkLabel = stringResource(MR.strings.sx_go_link)
    val closeLabel = stringResource(MR.strings.sx_menu_close)
    // B28: the connection state on GO (heartbeat while connecting, grey offline)
    val heartbeat = rememberGoHeartbeat(if (SimpleGoConnectionStatus.enabled) SimpleGoConnectionStatus.phase.value else SimpleGoConnPhase.CONNECTED)
    // The visible button
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = bottomInset + goBottom)
        .size(goSize)
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
          alpha = middleAlpha
          translationX = (u * middleShift).toPx()
        },
      contentAlignment = Alignment.Center
    ) {
      Box(
        Modifier
          .matchParentSize()
          .then(
            if (opened) Modifier.drawBehind { drawGoOpened(heartbeat, opening.floatValue, u) }
            else Modifier.goHeartbeatGround(heartbeat, CircleShape, u)
          )
          .drawWithContent {
            drawContent()
            if (!opened) {
              drawGoRim(heartbeat, (u * DockValues.GO_RIM).toPx())
              drawGlint(glint.value, (u * DockValues.GO_RIM).toPx())
            }
          }
      )
      if (opened) {
        GoOpeningLabel(if (toRight) scanLabel else linkLabel, if (toRight) SimpleGoDesignIcons.ScanBold else SimpleGoDesignIcons.LinkBold, armed, u) { opening.floatValue }
      }
      // The word and the globe leave; the ring stays, with the X in its middle
      Box(Modifier.matchParentSize().graphicsLayer { alpha = 1f - closeX }, contentAlignment = Alignment.Center) {
        GoContent(if (axis == GoAxis.Y) dragDown else 0f, heartbeat, u)
      }
      SgMenuClose(closeX, u)
    }
    // The touch area: the circle at rest, fixed, so that the drag is measured against the screen
    // and not against what is drawn. A drag keeps going to it outside its bounds.
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = bottomInset + goBottom)
        .size(goSize)
        .then(
          if (sideOpen) Modifier.clearAndSetSemantics { }
          else if (upperClose != null) Modifier.semantics(mergeDescendants = true) {
            contentDescription = closeLabel
            role = Role.Button
            onClick { currentUpperClose?.invoke(); true }
          }
          else Modifier.semantics(mergeDescendants = true) {
            contentDescription = description
            role = Role.Button
            onClick { act(if (currentBoardOpen) GoAction.CLOSE_BOARD else GoAction.TOGGLE_MENU); true }
            // What a push to the side does, for TalkBack
            if (!boardOpen) {
              customActions = listOf(
                CustomAccessibilityAction(scanLabel) { act(GoAction.SCAN); true },
                CustomAccessibilityAction(linkLabel) { act(GoAction.LINK); true },
              )
            }
          }
        )
        .pointerInput(u) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // While a side of the Dock is open GO is faded and does nothing
            if (currentSideOpen) return@awaitEachGesture
            val close = currentUpperClose
            if (close != null) {
              // Only a tap closes: a finger that rests or travels does nothing
              var tap = true
              while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) tap = false
                change.consume()
                if (change.pressed) continue
                if (tap && change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                  closedAt = change.uptimeMillis
                  close()
                }
                break
              }
              return@awaitEachGesture
            }
            if (down.uptimeMillis - closedAt < gestures.doubleTapMs) return@awaitEachGesture
            val t0 = down.uptimeMillis
            gestures.down(t0, currentBoardOpen)
            pressed = true
            closing?.cancel()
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
                axis = gestures.axis
                dragDown = gestures.dragDown
                if (gestures.axis == GoAxis.X) opening.floatValue = GoOpening.travel(gestures.dragX)
              }
            }
            holdJob.cancel()
            val action = if (upTime != null) gestures.up(upTime, currentBoardOpen) else {
              gestures.cancel()
              GoAction.NONE
            }
            pressed = false
            dragDown = 0f
            axis = GoAxis.NONE
            if (opening.floatValue != 0f) {
              closing = scope.launch {
                if (sgNoMotion()) {
                  opening.floatValue = 0f
                  return@launch
                }
                val spring = GoOpeningSpring(opening.floatValue)
                var last = withFrameNanos { it }
                while (true) {
                  val now = withFrameNanos { it }
                  val rest = spring.step((now - last) / 1e9f)
                  last = now
                  opening.floatValue = spring.travel
                  if (rest) break
                }
              }
            }
            act(action)
          }
        }
    )
  }
  // B34: the side handles and their panels, and the help of a tile over everything
  if (sides) {
    SimpleGoDockSides(slide, shown = showChevrons && showSides, bottomInset = bottomInset, u = u, opening = { opening.floatValue }) { help.value = it }
    SimpleGoDockHelp(help.value) { help.value = null }
  }
}

/** The middle of the chevrons left and right of GO, from GO's centre, u (the preview's 152 and 298 of 480, each 34 wide). */
private const val CHEVRONS_LEFT = 71f
private const val CHEVRONS_RIGHT = 75f
/** The shockwave starts at this opacity. */
private const val WAVE_ALPHA = 0.9f
/** The search symbol: CSS "drop-shadow(0 0 4px rgba(212,175,55,.8))" (GoReference-approved). */
private val LabelIconGlow = SimpleGo.Gold.copy(alpha = 0.8f)
/** Room around the word GO for its glow, u: the text shadow of CSS 6 u (sigma 3 u) reaches 9 u (3 sigma). */
private const val WORD_GLOW_ROOM = 12f

/**
 * GO opened by [travel] (section 11): the circle and the extension as one shape, filled with GO's ground,
 * one rim around their union without a seam, and the glow of that union. Past the threshold rim and glow
 * brighten. Drawn to the right, mirrored for the left. This scope is GO's circle.
 */
private fun DrawScope.drawGoOpened(hb: GoHeartbeat, travel: Float, u: Dp) {
  val px = u.toPx()
  val c = Offset(size.width / 2, size.height / 2)
  val r = size.width / 2
  val rim = DockValues.GO_RIM * px
  val half = GoOpening.HEIGHT * px / 2
  val end = c.x + r + GoOpening.length(travel) * px
  // The union, [inset] px inside its outer edge
  fun shape(inset: Float): Path {
    val circle = Path().apply { addOval(Rect(c, r - inset)) }
    val h = half + rim - inset
    val extension = Path().apply { addRoundRect(RoundRect(c.x - rim + inset, c.y - h, end - inset, c.y + h, CornerRadius(h))) }
    return Path.combine(PathOperation.Union, circle, extension)
  }
  val armed = GoOpening.armed(travel)
  val outer = shape(0f)
  scale(if (travel < 0f) -1f else 1f, 1f, c) {
    if (armed) drawSimpleGoOpenedGlow(c, r, 2 * (half + rim), end, GoOpening.ARMED_GLOW * px, SimpleGo.Gold.copy(alpha = GoOpening.ARMED_GLOW_ALPHA), outer)
    else drawSimpleGoOpenedGlow(c, r, 2 * (half + rim), end, hb.glowRadius * px, hb.glowColor, outer)
    // The outer ring of the pulse while connecting runs around the circle, outside the union
    clipPath(outer, ClipOp.Difference) { drawGoRing(hb, u) }
    // The ground reaches under the middle of the rim, so that its edge does not show
    clipPath(shape(rim / 2)) { drawGoGround(hb, rim, right = end) }
    val edge = Path.combine(PathOperation.Difference, outer, shape(rim))
    drawPath(edge, if (armed) SimpleGo.GoldArmed else hb.rimColor.copy(alpha = hb.rimAlpha))
  }
}

/**
 * The word in GO's extension with its icon: "Scan QR" to the right, "Create link" to the left. Laid out once;
 * while GO opens it only moves with the middle of the visible extension and fades in. A word wider than the
 * visible extension is drawn smaller as a whole, so that no language ever shows it cut.
 */
@Composable
private fun GoOpeningLabel(text: String, icon: SimpleGoIcon, armed: Boolean, u: Dp, travel: () -> Float) {
  Box(
    Modifier
      .requiredSize(u * GoOpening.labelWidth(GoOpening.MAX_LENGTH), u * GoOpening.HEIGHT)
      .graphicsLayer {
        val t = travel()
        val length = GoOpening.length(t)
        val x = DockValues.GO_SIZE / 2f - GoOpening.LABEL_OVERLAP + GoOpening.labelWidth(length) / 2f
        translationX = (u * (if (t < 0f) -x else x)).toPx()
        alpha = GoOpening.labelAlpha(length)
      }
      .clearAndSetSemantics { },
    contentAlignment = Alignment.Center
  ) {
    Row(
      Modifier
        .wrapContentSize(unbounded = true)
        .graphicsLayer {
          val fit = GoOpening.labelScale(size.width / u.toPx(), GoOpening.length(travel()))
          scaleX = fit
          scaleY = fit
        },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(u * GoOpening.LABEL_GAP)
    ) {
      SimpleGoIconView(icon, u * GoOpening.LABEL_ICON, if (armed) SimpleGo.GoldArmed else SimpleGo.Gold)
      Text(text, style = sgExactTextStyle(GoOpening.LABEL_SIZE, u, SimpleGo.Glint, FontWeight.SemiBold, lineHeight = 1f), maxLines = 1, softWrap = false)
    }
  }
}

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
          drawPath(path, SimpleGo.Glint, style = Stroke(CHEVRON_STROKE * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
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
 * What is in GO's circle: the word, while connecting the globe, and while GO is pulled down ([dragDown], u)
 * the search symbol in their place. The word stays when GO opens sideways. Every size in [u], the text too.
 */
@Composable
private fun BoxScope.GoContent(dragDown: Float, heartbeat: GoHeartbeat, u: Dp) {
  val density = LocalDensity.current
  val out = (dragDown / 12f).coerceIn(0f, 1f)
  val down = ((dragDown - 14f) / 18f).coerceIn(0f, 1f)

  // GO, centred by its letters on the Dock's centre line: the letters' middle (G and O run from -14 to 714
  // of 1000 in Space Grotesk Bold: 0.35 em above the baseline) exactly on the middle of the button, not the
  // middle of the line box placed in whole pixels; while connecting the globe takes its place (B34),
  // offline it is grey
  val grey = heartbeat.grey.value
  val wordSize = with(density) { (u * DockValues.GO_WORD).toSp() }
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
        // The spacing after the last letter does not count: the two letters are centred, as in the preview
        translationX = (u * (DockValues.GO_WORD_SPACING / 2f)).toPx()
        translationY = capShift + with(density) { out * (u * 18f).toPx() }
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
      letterSpacing = with(density) { (u * DockValues.GO_WORD_SPACING).toSp() },
      color = lerp(SimpleGo.Glint, GoHeartbeat.OfflineWord, grey),
      shadow = Shadow(SimpleGo.Gold.copy(alpha = DockValues.GO_WORD_GLOW_ALPHA * (1f - grey)), Offset.Zero, with(density) { cssTextShadowRadius(u * DockValues.GO_WORD_GLOW) })
    ),
    maxLines = 1,
    onTextLayout = { r -> baseline = r.firstBaseline }
  )
  // The globe while connecting (B34), in the circle of the button; it leaves as GO does when the button is pulled down
  GoGlobe(heartbeat, u, Modifier.graphicsLayer { alpha = 1f - out })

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

/**
 * The globe in GO while it connects (16.9), [DockValues.GLOBE_SIZE], one turn in 12 s counted from the start of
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
  val land by animateColorAsState(if (tor) SimpleGo.TorLand else accent.top, tween(300), label = "globeLand")
  val ground by animateColorAsState(if (tor) SimpleGo.TorGround else accent.surface, tween(300), label = "globeGround")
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
private fun DrawScope.drawGlint(t: Float, w: Float) {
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
      size = Size(size.width - w, size.height - w),
      cornerRadius = CornerRadius((size.height - w) / 2),
      style = Stroke(w)
    )
  }
}
