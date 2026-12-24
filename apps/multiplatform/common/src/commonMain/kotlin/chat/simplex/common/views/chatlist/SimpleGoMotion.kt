package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.motion.SgBarSwap
import chat.simplex.common.simplego.motion.SgLayer
import chat.simplex.common.simplego.motion.SgLift
import chat.simplex.common.simplego.motion.SgPagePlan
import chat.simplex.common.simplego.motion.SgSlide
import chat.simplex.common.simplego.motion.SgSwapPhase
import chat.simplex.common.simplego.motion.sgPagePlan
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/** True while Android's animations are off ("Remove animations"): a movement is then only the change. */
internal suspend fun sgNoMotion(): Boolean = coroutineContext[MotionDurationScale]?.scaleFactor == 0f

/** How long a level-2 page waits for the bar before it comes; the delays of its contents start after it. */
internal val LocalSgPageWait = compositionLocalOf { 0 }

/** Content that is moving: it takes no touch and is not read by TalkBack. */
internal fun Modifier.sgMoving(moving: Boolean): Modifier =
  if (!moving) this else clearAndSetSemantics { }.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
  }

/** How much further than its own width content goes, so that the glow of a row is gone too. */
private val INTO_EXTRA = 24.dp

/**
 * Content that goes into the favourites bar and comes out of it: moved left by [at] (0 fully out, 1 gone) of its
 * width and cut off at the bar's line, which is [line] wide. Without the bar [line] is 0 and the screen's left edge
 * is the edge. Only the layer and the drawing read [at].
 */
internal fun Modifier.sgIntoBar(line: Dp, at: () -> Float): Modifier =
  drawWithContent { clipRect(left = line.toPx()) { this@drawWithContent.drawContent() } }
    .graphicsLayer { translationX = -at() * (size.width + INTO_EXTRA.toPx()) }

/**
 * Pages side by side: from one level-2 page to the other the old one leaves to one side and the new one comes in
 * from the other, by the order of the sections, 760 ms. The new one is composed before it moves. A tap back to
 * the page that is leaving turns both round where they are.
 */
@Composable
fun SgSidePanels(section: SgSection, modifier: Modifier = Modifier, content: @Composable (SgSection) -> Unit) {
  var current by remember { mutableStateOf(section) }
  var previous by remember { mutableStateOf<SgSection?>(null) }
  val p = remember { Animatable(1f) }
  LaunchedEffect(section) {
    if (section != current) {
      val back = section == previous
      previous = current
      current = section
      p.snapTo(if (back) 1f - p.value else 0f)
      // The page that comes is composed first, so that its first frame is not late
      withFrameNanos { }
    }
    if (previous != null) {
      p.animateTo(1f, tween(SgSlide.share(SgSlide.PAGE_IN_MS, 1f - p.value), easing = SgSlide.Curve))
      previous = null
    }
  }
  val moving = previous != null
  Box(modifier.clipToBounds()) {
    for (s in listOfNotNull(previous, current)) {
      val leaving = s != current
      key(s) {
        Box(
          Modifier
            .fillMaxSize()
            .graphicsLayer {
              val from = previous ?: return@graphicsLayer
              val d = current.directionFrom(from)
              translationX = d * size.width * (if (leaving) -p.value else 1f - p.value)
            }
            .sgMoving(moving)
        ) { content(s) }
      }
    }
  }
}

/** Where the messenger was before the last change, for the movement of the next one. */
private class SgLastPlace(var place: SgPlace)

/** The change of the main views of the main screen: how far the content is gone into the bar, and how visible the title is. */
@Stable
internal class SgMainViews(initial: SgSection) {
  val swap = SgBarSwap(initial)
  val into = Animatable(0f)
  val titleAlpha = Animatable(1f)

  /** Whether the content is on its way. */
  val moving: Boolean get() = swap.phase != SgSwapPhase.REST
}

/**
 * The main view of [place] with its movement: the old content goes into the bar and the new one comes out of it, at
 * the top of its list ([toTop]). While [covered] by a board, the menu or a conversation, and under a page, the view
 * is simply there.
 */
@Composable
internal fun rememberSgMainViews(place: SgPlace, covered: Boolean, toTop: (SgSection) -> Unit): SgMainViews {
  val views = remember { SgMainViews(place.main) }
  val last = remember { SgLastPlace(place) }
  val currentToTop by rememberUpdatedState(toTop)
  LaunchedEffect(place) {
    val was = last.place
    last.place = place
    if (place.main != views.swap.wanted) {
      if (was.page != null || covered) {
        currentToTop(place.main)
        views.swap.snap(place.main)
      } else views.swap.choose(place.main)
    }
  }
  val swap = views.swap
  LaunchedEffect(swap.phase, swap.shown) {
    when (swap.phase) {
      SgSwapPhase.INTO_BAR -> {
        // "Remove animations": only the change, without an empty moment between the two views
        if (sgNoMotion()) {
          currentToTop(swap.wanted)
          swap.snap(swap.wanted)
          return@LaunchedEffect
        }
        launch { views.titleAlpha.animateTo(0f, tween((SgSlide.INTO_BAR_MS * SgSlide.TITLE_OUT_SHARE).roundToInt(), easing = EaseInOut)) }
        views.into.animateTo(1f, tween(SgSlide.intoBarMs(views.into.value), easing = SgSlide.IntoBar))
        swap.inBar()
      }
      SgSwapPhase.OUT_OF_BAR -> {
        // Every view comes out at the top of its list, composed before it moves
        currentToTop(swap.shown)
        withFrameNanos { }
        launch { views.titleAlpha.animateTo(1f, tween((SgSlide.OUT_OF_BAR_MS * SgSlide.TITLE_IN_SHARE).roundToInt(), easing = EaseInOut)) }
        views.into.animateTo(0f, tween(SgSlide.OUT_OF_BAR_MS, easing = SgSlide.OutOfBar))
        swap.out()
      }
      SgSwapPhase.REST -> {
        views.into.snapTo(0f)
        views.titleAlpha.snapTo(1f)
      }
    }
  }
  return views
}

/**
 * The level-2 page of [place] with the bar's way: [row] is the section row, whose height decides how long the page
 * waits for the bar. While [covered], the end is simply there.
 */
@Composable
internal fun rememberSgPages(place: SgPlace, row: SectionRowState, covered: Boolean): Pair<SgPageState, SgPagePlan> {
  val pages = remember { SgPageState(place.page != null) }
  val open = place.page != null
  val plan = remember(open) { Snapshot.withoutReadObservation { sgPagePlan(open, row.at / HeaderValues.ROW, pages.bar.value, pages.page.value) } }
  LaunchedEffect(open) { pages.run(open, plan, snap = covered) }
  return pages to plan
}

/** The strip of content, menu and boards that stands at [layer]: a change of it is one movement. */
@Composable
internal fun rememberSgLift(layer: SgLayer): SgLift {
  val lift = remember { SgLift(layer) }
  LaunchedEffect(layer) {
    lift.go(layer)
    if (!lift.resting) {
      // What comes is composed before it starts to move
      withFrameNanos { }
      animate(lift.camera, lift.index(lift.target).toFloat(), animationSpec = tween(lift.durationMs(), easing = SgSlide.Curve)) { v, _ -> lift.camera = v }
    }
    lift.arrived()
  }
  return lift
}

/**
 * While [moving], nothing is drawn over the status bar: content and board pass below it, as scrolled pages do (B15).
 * At rest the header's ground reaches up under it as before.
 */
@Composable
internal fun Modifier.sgBelowStatusBarWhile(moving: () -> Boolean): Modifier {
  val top = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
  return drawWithContent { if (moving()) clipRect(top = top) { this@drawWithContent.drawContent() } else drawContent() }
}

/** Puts [layer] where the strip has it: [away] is what lies above the Dock, the way of one screen. */
internal fun Modifier.sgOnStrip(lift: SgLift, layer: SgLayer, away: Dp): Modifier =
  offset { IntOffset(0, (lift.offset(layer) * away.toPx()).roundToInt()) }

/** The bar and the level-2 page of the main screen: [bar] is how far the bar is away, [page] how far the page is down. */
@Stable
internal class SgPageState(open: Boolean) {
  val bar = Animatable(if (open) 1f else 0f)
  val page = Animatable(if (open) 1f else 0f)

  /** Runs [plan]; with [snap] the end is simply there (under a conversation or a board). */
  suspend fun run(opening: Boolean, plan: SgPagePlan, snap: Boolean) {
    if (snap) {
      bar.snapTo(plan.bar.to)
      page.snapTo(plan.page.to)
      return
    }
    // The page is composed before it starts to move
    if (opening) withFrameNanos { }
    coroutineScope {
      launch { bar.animateTo(plan.bar.to, tween(plan.bar.ms, plan.bar.delayMs, plan.bar.easing)) }
      launch { page.animateTo(plan.page.to, tween(plan.page.ms, plan.page.delayMs, plan.page.easing)) }
    }
  }
}
