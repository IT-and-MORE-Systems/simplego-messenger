package chat.simplex.common.simplego.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.simplego.text.SgFitText
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.*

/**
 * One entry of a menu. [opens]: it opens something, shown by a chevron. [danger]: it stands in a card of its own,
 * in red. [keepsOpen]: the menu stays after the tap (a list that is being put in order).
 */
class SgMenuEntry(
  val key: String,
  val icon: SimpleGoIcon,
  val label: String,
  val second: String? = null,
  val opens: Boolean = false,
  val danger: Boolean = false,
  val keepsOpen: Boolean = false,
  val run: () -> Unit,
)

/** A menu: its [title], one line of text below it where there is one, and its entries, read while it is shown. */
class SgMenu(val title: @Composable () -> String, val line: (@Composable () -> String)? = null, val entries: @Composable () -> List<SgMenuEntry>)

/**
 * The menu that is open, one at a time (specification `ui.menu`). Any screen above the Dock opens one here; the
 * main screen draws it ([SgMenuLayer]) and its GO becomes the X that closes it. In memory only, gone after a lock.
 */
object SgMenus {
  val open = mutableStateOf<SgMenu?>(null)

  fun show(menu: SgMenu) {
    open.value = menu
  }

  fun close() {
    open.value = null
  }

  /** The cards of a menu: the entries together, then every dangerous one in a card of its own. */
  fun cards(entries: List<SgMenuEntry>): List<List<SgMenuEntry>> =
    listOf(entries.filter { !it.danger }).filter { it.isNotEmpty() } + entries.filter { it.danger }.map { listOf(it) }
}

object SgMenuValues {
  const val RISE_MS = 320
  /** From both screen edges to the cards. */
  const val SIDE = 24f
  const val RING = 34f
  /** The air around the ring on all four sides of a row: [ROW] is the ring with it. */
  const val AIR = 12f
  const val ROW = 58f
  const val ROW_SECOND = 74f
  const val DIM = 0.72f
}

/**
 * The open menu above the page: it rises straight up out of the Dock's top line as one block while the page
 * behind it dims; the Dock stays as it is. A tap beside it, Back and the X in GO's place close it.
 */
@Composable
fun SgMenuLayer(modifier: Modifier, u: Dp) {
  val menu = SgMenus.open.value
  val shown = remember { mutableStateOf(menu) }
  if (menu != null) shown.value = menu
  val rise = remember { Animatable(0f) }
  LaunchedEffect(menu != null) {
    rise.animateTo(if (menu != null) 1f else 0f, tween(SgMenuValues.RISE_MS, easing = SimpleGoPageEasing))
    if (menu == null) shown.value = null
  }
  if (menu != null) BackHandler { SgMenus.close() }
  val m = shown.value ?: return
  BoxWithConstraints(modifier.clipToBounds()) {
    Box(
      Modifier
        .fillMaxSize()
        .drawBehind { drawRect(SimpleGo.Dim.copy(alpha = SgMenuValues.DIM * rise.value)) }
        .clearAndSetSemantics { }
        .pointerInput(Unit) { detectTapGestures { SgMenus.close() } }
    )
    val title = m.title()
    Column(
      Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .heightIn(max = maxHeight)
        .graphicsLayer { translationY = (1f - rise.value) * size.height }
        .drawBehind {
          drawRect(SimpleGo.Sheet)
          drawRect(SimpleGo.Hairline, Offset.Zero, Size(size.width, u.toPx()))
        }
        .semantics {
          paneTitle = title
          isTraversalGroup = true
        }
        // The block takes every touch: only what is beside it closes it
        .pointerInput(Unit) { detectTapGestures { } }
        .verticalScroll(rememberScrollState())
        .padding(horizontal = u * SgMenuValues.SIDE)
        .padding(top = u * 20f, bottom = u * 20f)
    ) {
      Text(
        title,
        Modifier.fillMaxWidth().semantics { heading() },
        style = simpleGoTextStyle(20f * u.value, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f, align = TextAlign.Center),
        maxLines = 2
      )
      if (m.line != null) Text(
        m.line.invoke(),
        Modifier.fillMaxWidth().padding(top = u * 4f),
        style = simpleGoTextStyle(14f * u.value, SimpleGo.Secondary, lineHeight = 20f / 14f, align = TextAlign.Center)
      )
      SgMenus.cards(m.entries()).forEachIndexed { i, card ->
        Spacer(Modifier.height(u * (if (i == 0) 16f else 12f)))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(u * 18f)).background(SimpleGo.Surface)) {
          card.forEachIndexed { n, e -> key(e.key) { SgMenuRow(e, divider = n > 0, u) } }
        }
      }
    }
  }
}

@Composable
private fun SgMenuRow(e: SgMenuEntry, divider: Boolean, u: Dp) {
  val color = if (e.danger) SimpleGo.CloseRed else SimpleGo.Text
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = u * (if (e.second != null) SgMenuValues.ROW_SECOND else SgMenuValues.ROW))
      .drawBehind {
        // The line starts at the label
        val left = u.toPx() * (SgMenuValues.RING + 2 * SgMenuValues.AIR)
        if (divider) drawRect(SimpleGo.CellDivider, Offset(left, 0f), Size(size.width - left, u.toPx()))
      }
      .sgTap(null) {
        if (!e.keepsOpen) SgMenus.close()
        e.run()
      }
      .padding(u * SgMenuValues.AIR),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(u * SgMenuValues.AIR)
  ) {
    SgMenuRing(e.icon, SgMenuValues.RING, e.danger, u)
    Column(Modifier.weight(1f)) {
      SgFitText(e.label, style = simpleGoTextStyle(16f * u.value, color, FontWeight.Medium, lineHeight = 1.25f))
      if (e.second != null) SgFitText(e.second, style = simpleGoTextStyle(13f * u.value, SimpleGo.Secondary, lineHeight = 1.3f))
    }
    if (e.opens) SimpleGoIconView(SimpleGoDesignIcons.ChevronRight, u * 16f, SimpleGo.Technical)
  }
}

/** The ring icon of a menu or a warning, [size] u; [danger] in red. */
@Composable
fun SgMenuRing(icon: SimpleGoIcon, size: Float, danger: Boolean, u: Dp) {
  val ring = if (danger) SimpleGo.CloseRed else SimpleGo.Gold
  Box(
    Modifier.size(u * size).drawBehind {
      val px = u.toPx()
      val r = this.size.minDimension / 2
      drawSimpleGoDiscGlow(center, r, size * 0.28f * px, ring.copy(alpha = 0.28f))
      drawCircle(if (danger) SimpleGo.RedGround else SimpleGo.RingGround, r)
      drawCircle(ring, r - px, style = Stroke(2f * px))
    }.clip(CircleShape),
    contentAlignment = Alignment.Center
  ) {
    SimpleGoIconView(icon, u * (size / 2f), if (danger) SimpleGo.CloseRed else SimpleGo.Glint)
  }
}

/** The red X in the middle of GO's ring while a menu or a contact is open: [shown] from 0 to 1. */
@Composable
fun SgMenuClose(shown: Float, u: Dp, modifier: Modifier = Modifier) {
  if (shown <= 0f) return
  SimpleGoIconView(
    SimpleGoDesignIcons.Close, u * 26f, SimpleGo.CloseRed,
    modifier.graphicsLayer {
      alpha = shown
      val s = 0.6f + 0.4f * shown
      scaleX = s
      scaleY = s
    }
  )
}

/** What a full-screen warning says and does: [confirm] is the one button, in the danger colour. */
class SgWarning(val title: String, val text: String, val confirm: String, val run: () -> Unit)

/** The full-screen warning that is open (removing an App with everything it keeps), or null. In memory only. */
object SgWarnings {
  val open = mutableStateOf<SgWarning?>(null)
}

/** The open warning over the whole screen, the Dock too: Back at the top left, the sign, the words and one button. */
@Composable
fun SgWarningLayer(u: Dp, topInset: Dp, bottomInset: Dp, back: String) {
  val warning = SgWarnings.open.value
  val shown = remember { mutableStateOf(warning) }
  if (warning != null) shown.value = warning
  val rise = remember { Animatable(0f) }
  LaunchedEffect(warning != null) {
    rise.animateTo(if (warning != null) 1f else 0f, tween(SgMenuValues.RISE_MS, easing = SimpleGoPageEasing))
    if (warning == null) shown.value = null
  }
  fun close() {
    SgWarnings.open.value = null
  }
  if (warning != null) BackHandler { close() }
  val w = shown.value ?: return
  Box(
    Modifier
      .fillMaxSize()
      .graphicsLayer { translationY = (1f - rise.value) * size.height }
      .background(SimpleGo.Background)
      .semantics {
        paneTitle = w.title
        isTraversalGroup = true
      }
      .pointerInput(Unit) { detectTapGestures { } }
      .padding(top = topInset, bottom = bottomInset)
  ) {
    Box(
      Modifier.padding(start = u * 8f, top = u * 8f).size(u * 56f).semantics { contentDescription = back }.sgTap(null, onTap = ::close),
      contentAlignment = Alignment.Center
    ) { SimpleGoIconView(SimpleGoDesignIcons.Back, u * 24f, SimpleGo.Gold) }
    Column(
      Modifier.align(Alignment.Center).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = u * 32f, vertical = u * 72f),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      SgMenuRing(SimpleGoDesignIcons.WarningSign, 96f, danger = true, u)
      Text(
        w.title,
        Modifier.padding(top = u * 28f).semantics { heading() },
        style = simpleGoTextStyle(24f * u.value, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 30f / 24f, align = TextAlign.Center)
      )
      Text(
        w.text,
        Modifier.padding(top = u * 12f),
        style = simpleGoTextStyle(16f * u.value, SimpleGo.TextSoft, lineHeight = 23f / 16f, align = TextAlign.Center)
      )
    }
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(horizontal = u * SgMenuValues.SIDE, vertical = u * 24f)
        .fillMaxWidth()
        .heightIn(min = u * 56f)
        .clip(RoundedCornerShape(u * 16f))
        .background(SimpleGo.CloseRed)
        .sgTap(null) {
          close()
          w.run()
        }
        .padding(vertical = u * 12f),
      contentAlignment = Alignment.Center
    ) {
      Text(w.confirm, style = simpleGoTextStyle(17f * u.value, SimpleGo.OnGold, FontWeight.SemiBold, align = TextAlign.Center))
    }
  }
}
