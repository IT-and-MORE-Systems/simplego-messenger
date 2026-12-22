package chat.simplex.common.views.chatlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.text.*
import chat.simplex.common.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Section 6 of template release 1: times in ms, sizes in u. */
internal const val OPEN_MS = 560
private const val CLOSE_MS = 420
private const val PER_PAGE = 8

/**
 * Panels that slide sideways by the order of the sections: the old one leaves to one side, the new one comes in
 * from the other. Used by the main views and by the level-2 pages.
 */
@Composable
fun SimpleGoPanels(section: SgSection, modifier: Modifier = Modifier, content: @Composable (SgSection) -> Unit) {
  AnimatedContent(
    section,
    modifier.clipToBounds(),
    transitionSpec = {
      val d = targetState.directionFrom(initialState)
      val spec = tween<androidx.compose.ui.unit.IntOffset>(OPEN_MS, easing = SimpleGoPageEasing)
      slideInHorizontally(spec) { d * it } togetherWith slideOutHorizontally(spec) { -d * it }
    },
    label = "panels"
  ) { content(it) }
}

/**
 * The one frame of every level-2 page: it slides down from under the section row and covers the list down to the
 * Dock; closed it slides up again. [content] gets the section and whether the page came with the frame (then it
 * plays its entrance) or from the side.
 */
@Composable
fun SimpleGoLevel2(page: SgSection?, modifier: Modifier, u: Dp, content: @Composable (SgSection, Boolean) -> Unit) {
  // Coming back from a board the page is simply there: it slides down only when it is opened
  val slide = remember { Animatable(if (page != null) 1f else 0f) }
  val last = remember { mutableStateOf(page) }
  if (page != null) last.value = page
  LaunchedEffect(page != null) {
    if (page != null) slide.animateTo(1f, tween(OPEN_MS, easing = SimpleGoPageEasing))
    else {
      slide.animateTo(0f, tween(CLOSE_MS, easing = SimpleGoPageEasing))
      last.value = null
    }
  }
  val shown = last.value ?: return
  Box(modifier.clipToBounds()) {
    // The first page of an open frame is the one that came down with it
    val first = remember { mutableStateOf(slide.value < 1f) }
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { translationY = -(1f - slide.value) * (size.height + 26f * u.toPx()) }
        .drawBehind { drawRect(Brush.verticalGradient(0f to SimpleGo.Sheet, 1f to SimpleGo.Background, endY = 164f * u.toPx())) }
        // The page takes every touch: nothing below it reacts
        .pointerInput(Unit) { detectTapGestures { } }
    ) {
      SimpleGoPanels(shown, Modifier.fillMaxSize()) { s ->
        val entrance = remember { first.value.also { first.value = false } }
        content(s, entrance)
      }
    }
  }
}

/** One cell of the summary row: a number that counts up, its unit and its label. */
class SgSummary(val value: Int, val label: String, val unit: String? = null, /** Digits after the point: 18 with 1 is 1.8. */ val decimals: Int = 0)

/** The summary row, 72 u: three equal cells with dividers. */
@Composable
fun SgSummaryRow(cells: List<SgSummary>, entrance: Boolean, u: Dp) {
  val step = SgText.step.value
  Row(
    Modifier.fillMaxWidth().height(u * 72f).drawBehind {
      val px = u.toPx()
      drawRect(SimpleGo.Hairline, Offset(0f, size.height - px), Size(size.width, px))
      for (i in 1 until cells.size) drawRect(SimpleGo.CellDivider, Offset(size.width * i / cells.size, 14f * px), Size(px, size.height - 28f * px))
    }
  ) {
    cells.forEachIndexed { i, c ->
      Column(
        Modifier
          .weight(1f)
          .fillMaxHeight()
          .sgEntrance(entrance, delayMs = if (i == 1) 120 else 180, ms = 480, from = -10f, u)
          .semantics(mergeDescendants = true) { },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
      ) {
        Row {
          Text(
            countText(countUp(c.value, entrance), c.decimals),
            Modifier.alignByBaseline(),
            style = sgExactTextStyle(22f, u, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 22f),
            maxLines = 1
          )
          if (c.unit != null) Text(c.unit, Modifier.alignByBaseline().padding(start = u * 2f), style = sgExactTextStyle(12f, u, SimpleGo.Unit, FontWeight.Medium), maxLines = 1)
        }
        Spacer(Modifier.height(u))
        SgFitText(c.label, Modifier.padding(horizontal = u * 4f), style = sgExactTextStyle(SgTextSize.CELL_STATUS.at(step), u, SimpleGo.Secondary, lineHeight = 1.35f, align = TextAlign.Center))
      }
    }
  }
}

internal fun countText(value: Int, decimals: Int): String =
  if (decimals <= 0) "$value" else "${value / 10}.${value % 10}"

/** Counts from 0 to [to]: 700 ms after 200 with the entrance, 600 after 120 when the page came from the side. */
@Composable
private fun countUp(to: Int, entrance: Boolean): Int {
  val k = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(if (entrance) 200 else 120)
    k.animateTo(1f, tween(if (entrance) 700 else 600, easing = { t -> 1f - (1f - t) * (1f - t) * (1f - t) }))
  }
  return (to * k.value).roundToInt()
}

/** Comes in from [from] u above or below, once, if the page plays its entrance. */
@Composable
private fun Modifier.sgEntrance(entrance: Boolean, delayMs: Int, ms: Int, from: Float, u: Dp): Modifier {
  val p = remember { Animatable(if (entrance) 0f else 1f) }
  LaunchedEffect(Unit) { if (p.value < 1f) p.animateTo(1f, tween(ms, delayMs, SimpleGoPageEasing)) }
  return graphicsLayer {
    translationY = (1f - p.value) * from * u.toPx()
    alpha = p.value
  }
}

/** One cell of a level-2 grid. */
class SgCell(
  val key: String,
  val icon: SimpleGoIcon,
  val name: String,
  val technical: String,
  val status: String? = null,
  val statusColor: Color = SimpleGo.Secondary,
  /** The dot before the name. */
  val dot: Color? = null,
  /** Switched off: the ring without its light, the icon and the name step back. */
  val off: Boolean = false,
  /** The current one: its ring is filled. */
  val current: Boolean = false,
  val trailing: (@Composable () -> Unit)? = null,
  val modifier: Modifier = Modifier,
)

/**
 * The cell grid: 2 columns x 4 rows that fill the height; from the ninth cell on pages with the Dock's chevrons
 * at both sides and dots below.
 */
@Composable
fun ColumnScope.SgCellGrid(cells: List<SgCell>, entrance: Boolean, u: Dp) {
  val pages = cells.chunked(PER_PAGE)
  val pager = rememberPagerState { pages.size.coerceAtLeast(1) }
  Column(
    Modifier.weight(1f).fillMaxWidth().drawBehind {
      drawRect(SimpleGo.Hairline, Offset(0f, size.height - u.toPx()), Size(size.width, u.toPx()))
    }
  ) {
    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = pages.size > 1) { i ->
      SgCellPage(pages.getOrNull(i).orEmpty(), entrance && i == 0, u)
    }
    if (pages.size > 1) {
      Row(Modifier.fillMaxWidth().height(u * 24f), horizontalArrangement = Arrangement.spacedBy(u * 8f, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        pages.indices.forEach { i ->
          val on = pager.currentPage == i
          val w by animateDpAsState(u * (if (on) 24f else 8f), tween(300, easing = SimpleGoPageEasing), label = "dot")
          Box(Modifier.size(w, u * 8f).background(if (on) SimpleGo.Gold else SimpleGo.DiscTop, RoundedCornerShape(50)))
        }
      }
    }
  }
}

@Composable
private fun SgCellPage(cells: List<SgCell>, entrance: Boolean, u: Dp) {
  Column(
    Modifier.fillMaxSize().drawBehind {
      val px = u.toPx()
      val rowHeight = size.height / 4
      val rows = (cells.size + 1) / 2
      for (r in 0 until rows) {
        drawRect(SimpleGo.CellDivider, Offset(size.width / 2, r * rowHeight + 14f * px), Size(px, rowHeight - 28f * px))
        if (r > 0) for (c in 0..1) drawRect(SimpleGo.CellDivider, Offset(c * size.width / 2 + 14f * px, r * rowHeight), Size(size.width / 2 - 28f * px, px))
      }
    }
  ) {
    for (r in 0 until 4) Row(Modifier.weight(1f).fillMaxWidth()) {
      for (c in 0..1) {
        val cell = cells.getOrNull(r * 2 + c)
        Box(Modifier.weight(1f).fillMaxHeight()) {
          if (cell != null) key(cell.key) { SgCellView(cell, r, entrance, u) }
        }
      }
    }
  }
}

@Composable
private fun SgCellView(cell: SgCell, row: Int, entrance: Boolean, u: Dp) {
  val flash = remember { Animatable(if (entrance && !cell.off) 0f else 1f) }
  LaunchedEffect(Unit) { if (flash.value < 1f) flash.animateTo(1f, tween(760, 340 + row * 60, LinearOutSlowInEasing)) }
  val off by animateFloatAsState(if (cell.off) 1f else 0f, tween(250), label = "off")
  val step = SgText.step.value
  Row(
    Modifier
      .fillMaxSize()
      .then(cell.modifier)
      .sgEntrance(entrance, delayMs = 220 + row * 60, ms = 480, from = 14f, u)
      .padding(start = u * 16f, end = u * 14f),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(u * 10f)
  ) {
    Box(
      Modifier.size(u * 40f).drawBehind {
        val px = u.toPx()
        val r = size.minDimension / 2
        // The ring flashes once: 0 to 24 u at 45 % of the time, then to its rest of 12 u
        val f = flash.value
        val up = (f / 0.45f).coerceAtMost(1f)
        val down = ((f - 0.45f) / 0.55f).coerceIn(0f, 1f)
        val restBlur = if (cell.current) 14f else 12f
        val restAlpha = if (cell.current) 0.45f else 0.28f
        val blur = if (f < 0.45f) 24f * up else 24f + (restBlur - 24f) * down
        val a = if (f < 0.45f) 0.65f * up else 0.65f + (restAlpha - 0.65f) * down
        if (blur > 0f) drawSimpleGoDiscGlow(center, r, blur * px, SimpleGo.Gold.copy(alpha = a * (1f - off)))
        drawCircle(androidx.compose.ui.graphics.lerp(SimpleGo.RingGround, SimpleGo.Sheet, off), r)
        if (cell.current) drawCircle(Brush.verticalGradient(0f to SimpleGo.GoldTop, 0.55f to SimpleGo.Gold, 1f to SimpleGo.GoldLow), r)
        drawCircle(androidx.compose.ui.graphics.lerp(SimpleGo.Gold, SimpleGo.GoldOff, off), r - px, style = Stroke(2f * px))
      },
      contentAlignment = Alignment.Center
    ) {
      val icon = Modifier.graphicsLayer { alpha = 1f - 0.55f * off }
      if (cell.current) SimpleGoIconView(cell.icon, u * 20f, SimpleGo.OnGoldGlyph, icon)
      else SimpleGoGlowIcon(cell.icon, u * 20f, SimpleGo.Glint, SimpleGo.Gold.copy(alpha = if (cell.off) 0f else 0.8f), u * 4f, icon)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (cell.dot != null) {
          Box(Modifier.size(u * 7f).background(cell.dot, CircleShape))
          Spacer(Modifier.width(u * 7f))
        }
        SgFitText(cell.name, style = sgExactTextStyle(SgTextSize.CELL_NAME.at(step), u, if (cell.off) SimpleGo.OfflineText else SimpleGo.Text, FontWeight.SemiBold, lineHeight = 1.3f))
      }
      // The technical line is never cut: with the large steps it may take two lines
      SgFitText(
        cell.technical,
        style = sgExactTextStyle(SgDerivedSize.cellTechnical(step), u, SimpleGo.Technical, FontWeight.Medium, SpaceGrotesk, lineHeight = 1.35f, letterSpacing = 0.2f),
        maxLines = if (step.large) 2 else 1
      )
      if (cell.status != null) SgFitText(cell.status, style = sgExactTextStyle(SgTextSize.CELL_STATUS.at(step), u, cell.statusColor, lineHeight = 1.35f))
    }
    cell.trailing?.invoke()
  }
}

/** The unread badge of a level-2 cell: 22 u; nothing at zero. */
@Composable
fun SgCellBadge(count: Int, u: Dp) {
  if (count <= 0) return
  Box(
    Modifier.defaultMinSize(minWidth = u * 22f).height(u * 22f).background(SimpleGo.Gold, RoundedCornerShape(50)).padding(horizontal = u * 6f),
    contentAlignment = Alignment.Center
  ) {
    Text(unreadCountStr(count), style = sgExactTextStyle(12f, u, SimpleGo.OnGold, FontWeight.Bold, align = TextAlign.Center), maxLines = 1)
  }
}

/** An action of the actions row; the middle one is the primary one. */
class SgAction(val icon: SimpleGoIcon, val label: String, val primary: Boolean = false, val run: () -> Unit)

/** The height of the actions row, u. */
internal const val ACTIONS_ROW = 60f

/** The actions row, 60 u: equal cells with dividers. */
@Composable
fun SgActionsRow(actions: List<SgAction>, entrance: Boolean, u: Dp) {
  Row(
    Modifier.fillMaxWidth().height(u * ACTIONS_ROW).drawBehind {
      val px = u.toPx()
      for (i in 1 until actions.size) drawRect(SimpleGo.CellDivider, Offset(size.width * i / actions.size, 14f * px), Size(px, size.height - 28f * px))
    }
  ) {
    actions.forEach { a ->
      Row(
        Modifier
          .weight(1f)
          .fillMaxHeight()
          .sgTap(a.label, onTap = a.run)
          .sgEntrance(entrance, delayMs = if (a.primary) 600 else 660, ms = 420, from = 10f, u),
        horizontalArrangement = Arrangement.spacedBy(u * 8f, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
      ) {
        SimpleGoIconView(a.icon, u * 18f, SimpleGo.GoldTop)
        SgFitText(a.label, Modifier.weight(1f, fill = false), style = sgExactTextStyle(SgDerivedSize.action(SgText.step.value), u, if (a.primary) SimpleGo.Glint else SimpleGo.Label, FontWeight.SemiBold))
      }
    }
  }
}
