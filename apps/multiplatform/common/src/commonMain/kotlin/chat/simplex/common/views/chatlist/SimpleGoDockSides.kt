package chat.simplex.common.views.chatlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.platform.simpleGoGestureExclusion
import chat.simplex.common.simplego.dock.*
import chat.simplex.common.simplego.text.SgFitText
import chat.simplex.common.simplego.text.SgText
import chat.simplex.common.simplego.text.SgTextSize
import chat.simplex.common.simplego.text.sgExactTextStyle
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The slide of the Dock (B34, Phone handover 16.3): one offset in u ([simpleGoDockUnit]), > 0 the left side
 * open, < 0 the right side. A drag follows the finger; a release goes to the spring of [DockSpring].
 */
@Stable
class DockSlideState {
  var off by mutableFloatStateOf(0f)
  var travel by mutableFloatStateOf(DockValues.travel(DockValues.SCREEN_UNITS))
  private var spring: Job? = null

  /** The side that is open or opening, or null. */
  val openSide: DockSide? get() = when {
    off < -0.5f -> DockSide.RIGHT
    off > 0.5f -> DockSide.LEFT
    else -> null
  }

  val progress: Float get() = DockSlide.progress(off, travel)

  fun progress(side: DockSide): Float = DockSlide.progress(off, travel, side)

  fun stop() {
    spring?.cancel()
    spring = null
  }

  /** Springs to [target] from the finger's [velocity] (u/s). */
  fun springTo(scope: CoroutineScope, target: Float, velocity: Float = 0f) {
    stop()
    spring = scope.launch {
      // "Remove animations": no movement, only the change
      if (sgNoMotion()) {
        off = target
        return@launch
      }
      val s = DockSpring(off, velocity, target)
      var last = withFrameNanos { it }
      while (true) {
        val now = withFrameNanos { it }
        val rest = s.step((now - last) / 1e9f)
        last = now
        off = s.position
        if (rest) break
      }
    }
  }

  fun close(scope: CoroutineScope) = springTo(scope, 0f)
}

/** Which help is open: the side and the function its pages open on. */
data class DockHelpRequest(val side: DockSide, val functionId: String)

private val StageEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/**
 * The two sides of the Dock (16.1 to 16.4) in the Dock's area of [DockValues.DOCK_HEIGHT], every size in [u]:
 * a handle on each side of GO, on its centre line, a half pill flush to the screen edge; pulled towards the
 * centre, that side's panel of four
 * tiles slides in and the handle becomes the closing surface. [shown] false lets the handles slide away
 * (a board is open); they slide in from the edges in 520 ms when they appear. [opening] is GO's sideways
 * travel ([GoOpening], signed): the handle on the side GO opens into slides out past the screen's edge.
 * [onHelp] opens the help of a tile held for 2 s.
 */
@Composable
fun BoxScope.SimpleGoDockSides(state: DockSlideState, shown: Boolean, bottomInset: Dp, u: Dp, opening: () -> Float, onHelp: (DockHelpRequest) -> Unit) {
  val scope = rememberCoroutineScope()
  val slideIn = remember { Animatable(1f) }
  LaunchedEffect(shown) {
    if (shown) slideIn.animateTo(0f, tween(DockValues.SLIDE_IN_MS, easing = StageEasing))
    else {
      state.close(scope)
      slideIn.animateTo(1f, tween(260, easing = StageEasing))
    }
  }
  if (!shown && slideIn.value >= 1f) return
  // The system back gesture with a side open closes it, like the red X
  BackHandler(enabled = state.openSide != null) { state.close(scope) }
  BoxWithConstraints(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = bottomInset)
      .fillMaxWidth()
      .height(u * DockValues.DOCK_HEIGHT)
      .simpleGoDockClip(u)
  ) {
    // The screen's width in u: 480
    val width = maxWidth / u
    SideEffect { state.travel = DockValues.travel(width) }
    // Changes of the assignment and of a switch redraw the handles
    SgDock.changes.intValue
    val slots = SgDock.slots()
    for (side in DockSide.entries) {
      DockSideLayer(side, state, slots, width, u, slideIn.value, opening, scope, onHelp)
    }
  }
}

@Composable
private fun BoxScope.DockSideLayer(
  side: DockSide,
  state: DockSlideState,
  slots: DockSlots,
  width: Float,
  u: Dp,
  slideIn: Float,
  opening: () -> Float,
  scope: CoroutineScope,
  onHelp: (DockHelpRequest) -> Unit,
) {
  val density = LocalDensity.current
  val accent = SimpleGoAccent.current.value
  val right = side == DockSide.RIGHT
  val other = if (right) DockSide.LEFT else DockSide.RIGHT
  val p = state.progress(side)
  val otherOpen = state.progress(other) > 0f
  val fade = DockSlide.middleAlpha(state.progress(other))
  // The opening side moves 1:1, the other with the parallax and fades with the middle layer
  val shift = if (state.openSide == side) state.off else state.off * DockValues.PARALLAX
  val alpha = if (otherOpen) fade else 1f
  if (alpha < DockValues.HIDDEN_BELOW) return
  val shape = DockHandleShape.at(p, side)
  val tile = DockValues.tileWidth(width)
  // The box moves shape.edge u further in while it becomes the closing surface, so that it ends flush
  val handleLeft = if (right) width - DockValues.HANDLE_VISIBLE - shape.edge else DockValues.HANDLE_VISIBLE + shape.edge - shape.width
  val panelLeft = if (right) width + (DockValues.CLOSE_WIDTH - DockValues.TRAVEL_INSET) else DockValues.TRAVEL_INSET - width
  val shownSlot = slots.shownSlot(side)
  val shownFn = shownSlot?.let { slots.slot(side, it) }
  val muted = shownFn?.id == QuickFunctions.MUTE && SgDock.isOn(QuickFunctions.MUTE)
  val dimmed = shownFn != null && shownFn.tap == QuickTap.TOGGLE && shownFn.id != QuickFunctions.MUTE && !SgDock.isOn(shownFn.id)
  val outward = if (right) 1f else -1f
  val inSlide = slideIn * (DockValues.HANDLE_VISIBLE + DockValues.HANDLE_GLOW) * outward

  Box(
    Modifier
      .matchParentSize()
      .graphicsLayer {
        translationX = (u * (shift + inSlide + GoOpening.handleShift(opening(), right))).toPx()
        this.alpha = alpha
      }
      .then(if (otherOpen) Modifier.clearAndSetSemantics { } else Modifier)
  ) {
    // The panel and its tiles
    if (p > 0f) {
      DockPanel(side, slots, panelLeft, tile, u, p, open = p >= 0.95f && state.openSide == side, scope, state, onHelp)
    }
    // The handle: the pill at rest, the closing surface when open
    val border = if (muted) SimpleGo.Amber else accent.main
    val radius = u * shape.radius
    Box(
      Modifier
        .offset { IntOffset((u * handleLeft).roundToPx(), (u * shape.top).roundToPx()) }
        .size(u * shape.width, u * shape.height)
    ) {
      if (shape.pillAlpha > 0f) {
        Box(
          Modifier
            .matchParentSize()
            .graphicsLayer { this.alpha = shape.pillAlpha }
            .simpleGoGlow(u * DockValues.HANDLE_GLOW, border.copy(alpha = DockValues.HANDLE_GLOW_ALPHA), RoundedCornerShape(radius))
            .clip(RoundedCornerShape(radius))
            .background(Brush.verticalGradient(listOf(accent.surface, SimpleGo.RingGround)))
            .border(u * DockValues.HANDLE_BORDER, border, RoundedCornerShape(radius))
        )
      }
      if (shape.closeAlpha > 0f) {
        Box(
          Modifier
            .matchParentSize()
            .graphicsLayer { this.alpha = shape.closeAlpha }
            .background(Brush.verticalGradient(listOf(SimpleGo.CloseTop, SimpleGo.CloseLow)))
            .drawBehind {
              val line = u.toPx()
              val x = if (right) size.width - line / 2 else line / 2
              drawLine(SimpleGo.CloseLine, Offset(x, 0f), Offset(x, size.height), line)
            }
        )
      }
      if (shownFn != null && shape.iconAlpha > 0f) {
        val icon = if (shownFn.tap == QuickTap.TOGGLE && SgDock.isOn(shownFn.id)) shownFn.iconOn else shownFn.icon
        DockGlyph(
          icon,
          color = if (muted) SimpleGo.AmberText else accent.glyph,
          glow = if (muted) SimpleGo.Amber else accent.top,
          modifier = Modifier
            // Centred in the pill's height by the layout, on the pill's centre line
            .align(Alignment.CenterStart)
            .offset { IntOffset((u * (shape.iconX - DockValues.ICON_BOX / 2)).roundToPx(), 0) }
            .size(u * DockValues.ICON_BOX)
            .graphicsLayer { this.alpha = shape.iconAlpha * if (dimmed) DockValues.ICON_OFF_ALPHA else 1f },
          glowSigma = u * 5f,
          unit = u
        )
      }
      if (shape.crossAlpha > 0f) {
        Canvas(
          Modifier
            .align(Alignment.Center)
            .size(u * DockValues.CLOSE_X_SIZE)
            .graphicsLayer { this.alpha = shape.crossAlpha }
        ) {
          val s = size.width / 24f
          val w = DockValues.CLOSE_X_STROKE * s
          drawLine(SimpleGo.CloseRed, Offset(6.5f * s, 6.5f * s), Offset(17.5f * s, 17.5f * s), w, StrokeCap.Round)
          drawLine(SimpleGo.CloseRed, Offset(17.5f * s, 6.5f * s), Offset(6.5f * s, 17.5f * s), w, StrokeCap.Round)
        }
      }
    }
    // The touch area of the handle: 8 u larger on every side
    HandleTouch(side, state, shape, handleLeft, shownFn, otherOpen, scope, density, u)
  }
}

@Composable
private fun BoxScope.HandleTouch(
  side: DockSide,
  state: DockSlideState,
  shape: DockHandleShape,
  handleLeft: Float,
  shownFn: QuickFunction?,
  otherOpen: Boolean,
  scope: CoroutineScope,
  density: androidx.compose.ui.unit.Density,
  u: Dp,
) {
  val extra = DockValues.HANDLE_TOUCH_EXTRA
  val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
  val sideTitle = stringResource(if (side == DockSide.RIGHT) MR.strings.sx_dock_help_right else MR.strings.sx_dock_help_left)
  val fnLabel = shownFn?.label?.let { stringResource(it) }
  val runLabel = stringResource(MR.strings.sx_dock_a11y_run)
  val openLabel = stringResource(MR.strings.sx_dock_a11y_open)
  val closeLabel = stringResource(MR.strings.sx_dock_a11y_close)
  val onText = stringResource(MR.strings.sx_dock_a11y_on)
  val offText = stringResource(MR.strings.sx_dock_a11y_off)
  val open = state.openSide == side
  val isOn = shownFn != null && shownFn.tap == QuickTap.TOGGLE && SgDock.isOn(shownFn.id)
  Box(
    Modifier
      .offset { IntOffset((u * (handleLeft - extra)).roundToPx(), (u * (shape.top - extra)).roundToPx()) }
      .size(u * (shape.width + 2 * extra), u * (shape.height + 2 * extra))
      .simpleGoGestureExclusion()
      .onGloballyPositioned { coords[0] = it }
      .semantics {
        role = Role.Button
        if (open) {
          contentDescription = closeLabel
          onClick(closeLabel) { state.close(scope); true }
        } else {
          contentDescription = if (fnLabel != null) "$sideTitle: $fnLabel" else sideTitle
          if (shownFn?.tap == QuickTap.TOGGLE) stateDescription = if (isOn) onText else offText
          if (shownFn != null) onClick(runLabel) { SgDock.tapHandle(side); true }
          customActions = listOf(CustomAccessibilityAction(openLabel) {
            state.springTo(scope, DockSlide.openOffset(side, state.travel))
            true
          })
        }
      }
      .pointerInput(side, u) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          // While the other side is open, this handle does nothing
          if (otherOpen || state.progress(if (side == DockSide.RIGHT) DockSide.LEFT else DockSide.RIGHT) > 0f) return@awaitEachGesture
          state.stop()
          // The finger in u, as the slide
          fun rootX(pos: Offset): Float = (coords[0]?.localToRoot(pos)?.x ?: pos.x) / (density.density * u.value)
          val x0 = rootX(down.position)
          val o0 = state.off
          val velocity = DockVelocity()
          velocity.reset(down.uptimeMillis)
          var lastX = x0
          var moved = false
          var upAt: Long? = null
          while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
              upAt = change.uptimeMillis
              break
            }
            val x = rootX(change.position)
            if (!moved && abs(x - x0) > DockValues.TAP_SLOP) moved = true
            if (moved) {
              change.consume()
              velocity.move(x - lastX, change.uptimeMillis)
              lastX = x
              val (lo, hi) = DockSlide.range(side, state.travel)
              state.off = DockSlide.rubberBand(o0 + (x - x0), lo, hi)
            }
          }
          val up = upAt
          if (!moved) {
            if (up == null) return@awaitEachGesture
            // A tap: on the closing surface it closes, on the closed handle it runs what it shows
            if (abs(o0) > 1f) state.close(scope) else SgDock.tapHandle(side)
            return@awaitEachGesture
          }
          val speed = if (up != null) velocity.atRelease(up) else 0f
          state.springTo(scope, DockSlide.releaseTarget(state.off, speed, state.travel, side), speed)
        }
      }
  )
}

@Composable
private fun DockPanel(
  side: DockSide,
  slots: DockSlots,
  panelLeft: Float,
  tile: Float,
  u: Dp,
  p: Float,
  open: Boolean,
  scope: CoroutineScope,
  state: DockSlideState,
  onHelp: (DockHelpRequest) -> Unit,
) {
  val right = side == DockSide.RIGHT
  Box(
    Modifier
      .offset { IntOffset((u * panelLeft).roundToPx(), 0) }
      .size(u * (tile * 4), u * DockValues.TILE_HEIGHT)
      .drawBehind {
        // A 1 u line between neighbours, 14 u short of the top and bottom
        val inset = (u * DockValues.TILE_DIVIDER_INSET).toPx()
        for (k in 1..3) {
          val x = (u * (tile * k)).toPx()
          drawLine(SimpleGo.CellDivider, Offset(x, inset), Offset(x, size.height - inset), u.toPx())
        }
      }
  ) {
    for (k in 0 until DockAssignment.SLOTS) {
      // Tile 1 sits next to the handle: the right panel's first, the left panel's last
      val position = if (right) k else DockAssignment.SLOTS - 1 - k
      val t = DockTileState.at(p, k, if (right) 1f else -1f)
      DockTile(
        side, k, slots.slot(side, k), chosen = slots.shownSlot(side) == k, open = open, u = u,
        modifier = Modifier
          .offset { IntOffset((u * (tile * position)).roundToPx(), 0) }
          .size(u * tile, u * DockValues.TILE_HEIGHT)
          .graphicsLayer {
            alpha = t.alpha
            translationX = (u * t.shift).toPx()
            scaleX = t.scale
            scaleY = t.scale
          },
        choose = {
          SgDock.choose(side, k)
          state.close(scope)
        },
        help = { fn -> onHelp(DockHelpRequest(side, fn.id)) },
      )
    }
  }
}

@Composable
private fun DockTile(
  side: DockSide,
  slot: Int,
  fn: QuickFunction?,
  chosen: Boolean,
  open: Boolean,
  u: Dp,
  modifier: Modifier,
  choose: () -> Unit,
  help: (QuickFunction) -> Unit,
) {
  val accent = SimpleGoAccent.current.value
  val label = fn?.label?.let { stringResource(it) } ?: stringResource(MR.strings.sx_dock_free)
  val chooseLabel = stringResource(MR.strings.sx_dock_a11y_choose)
  val helpLabel = stringResource(MR.strings.sx_dock_a11y_help)
  val currentOpen by rememberUpdatedState(open)
  val currentChoose by rememberUpdatedState(choose)
  val currentHelp by rememberUpdatedState(help)
  val currentFn by rememberUpdatedState(fn)
  val scope = rememberCoroutineScope()
  Box(
    modifier
      .semantics(mergeDescendants = true) {
        contentDescription = label
        if (fn == null) {
          disabled()
        } else {
          role = Role.Button
          selected = chosen
          onClick(chooseLabel) { currentChoose(); true }
          onLongClick(helpLabel) { currentFn?.let(currentHelp); true }
        }
      }
      .then(
        if (fn == null) Modifier else Modifier.pointerInput(side, slot) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!currentOpen) return@awaitEachGesture
            var helped = false
            val hold = scope.launch {
              delay(DockValues.HELP_HOLD_MS)
              helped = true
              currentFn?.let(currentHelp)
            }
            var tapped = false
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              val inside = change.position.x in 0f..size.width.toFloat() && change.position.y in 0f..size.height.toFloat()
              if (!inside) break
              if (!change.pressed) {
                change.consume()
                tapped = true
                break
              }
            }
            hold.cancel()
            // Moving off the tile cancels; a tap after the help opened does not choose
            if (tapped && !helped) currentChoose()
          }
        }
      ),
    contentAlignment = Alignment.Center
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      val ring = u * DockValues.TILE_RING
      val ringMod = when {
        fn == null -> Modifier.size(ring).drawBehind {
          val w = (u * DockValues.TILE_RING_BORDER).toPx()
          drawCircle(SimpleGo.FreeRing, radius = size.minDimension / 2 - w / 2, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf((u * 5f).toPx(), (u * 4f).toPx()))))
        }
        chosen -> Modifier
          .size(ring)
          .simpleGoGlow(u * DockValues.TILE_CHOSEN_GLOW, accent.main.copy(alpha = DockValues.TILE_CHOSEN_GLOW_ALPHA))
          .clip(CircleShape)
          .background(Brush.verticalGradient(0f to accent.top, 0.55f to accent.main, 1f to accent.low))
        else -> Modifier
          .size(ring)
          .simpleGoGlow(u * DockValues.TILE_RING_GLOW, accent.main.copy(alpha = DockValues.TILE_RING_GLOW_ALPHA))
          .clip(CircleShape)
          .background(SimpleGo.RingGround)
          .border(u * DockValues.TILE_RING_BORDER, accent.main, CircleShape)
      }
      Box(ringMod, contentAlignment = Alignment.Center) {
        if (fn != null) {
          val icon = if (fn.tap == QuickTap.TOGGLE && fn.id == QuickFunctions.MUTE) fn.iconOn else fn.icon
          DockGlyph(icon, color = if (chosen) SimpleGo.OnGoldGlyph else accent.glyph, glow = if (chosen) null else accent.top, modifier = Modifier.size(u * DockValues.ICON_BOX), glowSigma = u * 4f, glowAlpha = 0.8f, unit = u)
        }
      }
      Spacer(Modifier.height(u * DockValues.TILE_LABEL_GAP))
      SgFitText(
        label,
        Modifier.padding(horizontal = u * 2f),
        style = sgExactTextStyle(SgTextSize.TILE_LABEL.at(SgText.step.value), u, if (fn == null) SimpleGo.Offline else SimpleGo.Label, FontWeight.SemiBold, lineHeight = DockValues.TILE_LABEL_LINE, align = TextAlign.Center)
      )
    }
  }
}

// The glyphs of 16.1, in a 24 box, each centred by its drawn shape (Phone 19 prototype paths)
private val GlyphPaths: Map<QuickIcon, List<String>> = mapOf(
  QuickIcon.MOON to listOf("M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z"),
  QuickIcon.LOCK to SimpleGoDesignIcons.Lock.paths,
  QuickIcon.POWER to listOf("M12 3.5v8", "M7 6.5a7.5 7.5 0 1 0 10 0"),
  QuickIcon.BELL to listOf("M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0"),
  QuickIcon.BELL_CROSSED to listOf("M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0", "M3.5 3.5l17 17"),
  QuickIcon.SHIELD_PLUS to listOf("M12 3l7.5 3v5.5c0 4.6-3.2 8.2-7.5 9.9-4.3-1.7-7.5-5.3-7.5-9.9V6z", "M12 8.5v7M8.5 12h7"),
  QuickIcon.BIN to listOf("M4.5 7h15", "M9.5 7V4.5h5V7", "M6.5 7l1 13h9l1-13", "M10.5 11v5.5M13.5 11v5.5"),
)

private class GlyphShape(val path: Path, val bounds: Rect)

private val glyphCache = mutableMapOf<QuickIcon, GlyphShape>()

private fun glyphShape(icon: QuickIcon): GlyphShape? = GlyphPaths[icon]?.let { paths ->
  glyphCache.getOrPut(icon) {
    val path = Path()
    paths.forEach { path.addPath(PathParser().parsePathString(it).toPath()) }
    GlyphShape(path, path.getBounds())
  }
}

/**
 * A glyph of the Dock: a line icon (stroke 2, round) or the letters of a hint ("M", "( 3"), moved so that
 * its drawn shape sits on the centre of its 24 dp box; with the prototype's glow in [glow] when given,
 * CSS "drop-shadow(0 0 [glowSigma] [glow] at [glowAlpha])" of the glyph at the device's resolution: the
 * handles' icons 5 u at 0.85, the tiles' 4 u at 0.8 (P19 prototype). The letters are [unit] x their size.
 */
@Composable
fun DockGlyph(icon: QuickIcon, color: Color, glow: Color?, modifier: Modifier = Modifier, glowSigma: Dp = 5.dp, glowAlpha: Float = 0.85f, unit: Dp = 1.dp) {
  val text = when (icon) {
    QuickIcon.MEMORY -> "M"
    QuickIcon.COUNT -> "( 3"
    else -> null
  }
  if (text != null) {
    val measurer = rememberTextMeasurer()
    val size = with(LocalDensity.current) { (unit * (if (icon == QuickIcon.MEMORY) 20f else 16f)).toSp() }
    val style = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = size, color = color)
    Canvas(modifier) {
      val layout = measurer.measure(text, style)
      val em = size.toPx()
      // Centred by the shape: the cap height (0.7 em of Space Grotesk) around the box's middle
      val x = (this.size.width - layout.size.width) / 2
      val y = this.size.height / 2 + 0.35f * em - layout.firstBaseline
      if (glow != null) {
        drawShapeGlow(listOf("dock.glyph", icon), glowSigma.toPx(), glow.copy(alpha = glowAlpha)) {
          drawText(layout, color = Color.White, topLeft = Offset(x, y))
        }
      }
      drawText(layout, color = color, topLeft = Offset(x, y))
    }
    return
  }
  val shape = glyphShape(icon) ?: return
  Canvas(modifier) {
    val s = this.size.width / 24f
    val b = shape.bounds
    // The shape's centre onto the box's centre
    val dx = 12f - (b.left + b.right) / 2
    val dy = 12f - (b.top + b.bottom) / 2
    val drawGlyph: DrawScope.(Color) -> Unit = { c ->
      scale(s, s, pivot = Offset.Zero) {
        translate(dx, dy) {
          drawPath(shape.path, c, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
      }
    }
    if (glow != null) drawShapeGlow(listOf("dock.glyph", icon), glowSigma.toPx(), glow.copy(alpha = glowAlpha)) { drawGlyph(Color.White) }
    drawGlyph(color)
  }
}

/**
 * The help of a side (16.5): a full-screen page slides up from below in 450 ms, one page per function of
 * that side, swiped sideways, with dots; it opens on the held tile's page. "or double tap GO" only on the
 * page of the function GO's double tap runs. [close] slides it back.
 */
@Composable
fun BoxScope.SimpleGoDockHelp(request: DockHelpRequest?, close: () -> Unit) {
  val shown = remember { Animatable(0f) }
  val last = remember { mutableStateOf<DockHelpRequest?>(null) }
  LaunchedEffect(request) {
    if (request != null) {
      last.value = request
      shown.animateTo(1f, tween(DockValues.HELP_SLIDE_MS, easing = StageEasing))
    } else {
      shown.animateTo(0f, tween(DockValues.HELP_SLIDE_MS, easing = StageEasing))
      last.value = null
    }
  }
  val r = request ?: last.value ?: return
  BackHandler(enabled = request != null) { close() }
  val slots = SgDock.slots()
  val pages = slots.helpPages(r.side)
  if (pages.isEmpty()) return
  val accent = SimpleGoAccent.current.value
  val doubleTap = slots.doubleTap()?.id
  BoxWithConstraints(Modifier.matchParentSize()) {
    val height = maxHeight
    Column(
      Modifier
        .fillMaxSize()
        .graphicsLayer { translationY = (1f - shown.value) * height.toPx() }
        .background(SimpleGo.Background)
        .windowInsetsPadding(WindowInsets.systemBars)
        // Nothing below the page reacts while it shows
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
    ) {
      // Head: the title centred on the line of the close button
      Box(Modifier.fillMaxWidth().height(DockValues.HELP_HEAD.dp)) {
        Text(
          stringResource(if (r.side == DockSide.RIGHT) MR.strings.sx_dock_help_right else MR.strings.sx_dock_help_left),
          Modifier.align(Alignment.TopCenter).padding(top = 8.dp).height(DockValues.HELP_CLOSE.dp).wrapContentHeight(Alignment.CenterVertically).semantics { heading() },
          style = simpleGoTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center)
        )
        val closeLabel = stringResource(MR.strings.sx_dock_a11y_help_close)
        Box(
          Modifier
            .align(Alignment.TopEnd)
            .padding(top = 8.dp, end = 12.dp)
            .size(DockValues.HELP_CLOSE.dp)
            .clip(CircleShape)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = closeLabel; onClick(closeLabel) { close(); true } }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); if (waitForUpOrCancellation() != null) close() } },
          contentAlignment = Alignment.Center
        ) {
          GlowingLineIcon(SimpleGoDesignIcons.Close, 24.dp, accent.glyph)
        }
      }
      val start = pages.indexOfFirst { it.id == r.functionId }.coerceAtLeast(0)
      val pager = rememberPagerState(initialPage = start) { pages.size }
      LaunchedEffect(r) { pager.scrollToPage(start) }
      HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
        HelpPage(pages[i], r.side, slots.hintSide(), doubleTap, accent)
      }
      // The dots: the current one 24 dp wide in the accent colour
      val pageLabel = stringResource(MR.strings.sx_dock_a11y_page, pager.currentPage + 1, pages.size)
      Row(
        Modifier.fillMaxWidth().height(DockValues.HELP_DOTS_ROW.dp).semantics(mergeDescendants = true) { contentDescription = pageLabel },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
      ) {
        for (i in pages.indices) {
          val on = i == pager.currentPage
          val w by animateDpAsState(if (on) 24.dp else 8.dp, tween(DockValues.HELP_DOTS_MS, easing = StageEasing), label = "dot")
          val c by animateColorAsState(if (on) accent.main else SimpleGo.DotOff, tween(DockValues.HELP_DOTS_MS), label = "dotColor")
          Box(Modifier.size(w, 8.dp).clip(RoundedCornerShape(4.dp)).background(c))
        }
      }
    }
  }
}

@Composable
private fun HelpPage(fn: QuickFunction, side: DockSide, hintSide: DockSide?, doubleTap: String?, accent: SimpleGoAccentColors) {
  Column(
    Modifier
      .fillMaxSize()
      .padding(top = 30.dp, start = 44.dp, end = 44.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    val ring = DockValues.HELP_RING.dp
    Box(
      Modifier
        .size(ring)
        .simpleGoGlow(22.dp, accent.main.copy(alpha = 0.35f))
        .clip(CircleShape)
        .background(SimpleGo.RingGround)
        .border(2.dp, accent.main, CircleShape),
      contentAlignment = Alignment.Center
    ) {
      val icon = if (fn.id == QuickFunctions.MUTE) fn.iconOn else fn.icon
      // The prototype scales the icon with its glow by 1.7
      DockGlyph(icon, accent.glyph, accent.top, Modifier.size((DockValues.ICON_BOX * DockValues.HELP_ICON_SCALE).dp), glowSigma = (5f * DockValues.HELP_ICON_SCALE).dp)
    }
    Spacer(Modifier.height(26.dp))
    fn.title?.let {
      Text(stringResource(it), Modifier.semantics { heading() }, style = simpleGoTextStyle(26f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 32f / 26f, align = TextAlign.Center))
    }
    Spacer(Modifier.height(12.dp))
    fn.text?.let {
      // Standby names the side its hint is chosen on, wherever that is
      val hint = hintSide.takeIf { fn.id == QuickFunctions.STANDBY }?.let { s -> " " + stringResource(if (s == DockSide.RIGHT) MR.strings.sx_dock_hint_right else MR.strings.sx_dock_hint_left) }
      Text(stringResource(it) + hint.orEmpty(), style = simpleGoTextStyle(16f, SimpleGo.TextSoft, lineHeight = 24f / 16f, align = TextAlign.Center))
    }
    Spacer(Modifier.height(24.dp))
    fn.howFor(doubleTap)?.let { how ->
      Column(
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(18.dp))
          .background(SimpleGo.Surface)
          .border(2.dp, SimpleGo.HowBorder, RoundedCornerShape(18.dp))
          .padding(horizontal = 18.dp, vertical = 14.dp)
      ) {
        Text(stringResource(MR.strings.sx_dock_help_how), style = simpleGoTextStyle(12f, accent.main, FontWeight.Bold, letterSpacing = 2.sp))
        Spacer(Modifier.height(6.dp))
        val button = stringResource(if (side == DockSide.RIGHT) MR.strings.sx_dock_button_right else MR.strings.sx_dock_button_left)
        Text(String.format(stringResource(how), button), style = simpleGoTextStyle(15f, SimpleGo.Text, lineHeight = 22f / 15f))
      }
    }
  }
}
