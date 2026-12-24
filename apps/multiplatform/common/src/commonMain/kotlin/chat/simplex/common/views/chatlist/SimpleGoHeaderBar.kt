package chat.simplex.common.views.chatlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.SimpleGoConnStep
import chat.simplex.common.model.SimpleGoConnStepKind
import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.simplego.apps.SgApp
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.home.SgSectionPull
import chat.simplex.common.simplego.text.*
import chat.simplex.common.simplego.ui.SgMenus
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chat.item.ItemAction
import chat.simplex.common.views.helpers.DefaultDropdownMenu
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The header bar and the section row of template release 2, sizes in u; the texts follow the text size. */
object HeaderValues {
  const val HEIGHT = 72f
  const val ROW = SgSectionPull.HEIGHT
  const val TILE_WIDTH = 96f
  const val PADDING = 24f

  /** The one vertical axis at the top left: the chevron's centre, and the title from here. */
  const val AXIS = 30f
  const val TITLE_LEFT = 54f
  const val CHEVRON = 22f
}

/** The curve of the release for pages, panels and the chevron. */
val SimpleGoPageEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/** A soft line of the release, 1 u, transparent towards both ends, [inset] from the edges, its middle at [y]. */
internal fun DrawScope.drawSoftLine(y: Float, inset: Float, u: Dp) {
  val h = u.toPx()
  val clear = SimpleGo.CellDivider.copy(alpha = 0f)
  drawRect(
    Brush.horizontalGradient(0f to clear, 0.2f to SimpleGo.CellDivider, 0.8f to SimpleGo.CellDivider, 1f to clear, startX = inset, endX = size.width - inset),
    topLeft = Offset(inset, y - h / 2),
    size = Size(size.width - 2 * inset, h)
  )
}

/** The section row's movement: [at] is how far it is out, u. */
@Stable
class SectionRowState {
  var at by mutableFloatStateOf(0f)
  private var job: Job? = null

  /** The row is open or on its way there. */
  var open by mutableStateOf(false)
    private set

  fun stop() {
    job?.cancel()
    job = null
  }

  fun springTo(scope: CoroutineScope, target: Float, velocity: Float = 0f) {
    stop()
    open = target > 0f
    job = scope.launch {
      // "Remove animations": no movement, only the change
      if (sgNoMotion()) {
        at = target
        return@launch
      }
      val s = SgSectionPull.Spring(at, velocity, target)
      var last = withFrameNanos { it }
      while (true) {
        val now = withFrameNanos { it }
        val rest = s.step((now - last) / 1e9f)
        last = now
        at = s.at
        if (rest) break
      }
    }
  }

  fun openRow(scope: CoroutineScope) = springTo(scope, SgSectionPull.HEIGHT)

  fun close(scope: CoroutineScope) = springTo(scope, 0f)
}

internal fun sectionLabel(s: SgSection): StringResource = when (s) {
  SgSection.MESSAGES -> MR.strings.sx_home_messages
  SgSection.CHANNELS -> MR.strings.sx_home_channels
  SgSection.GROUPS -> MR.strings.sx_home_groups
  SgSection.VAULT -> MR.strings.sx_vault
  SgSection.APPS -> MR.strings.sx_home_apps
  SgSection.SPACES -> MR.strings.sx_home_spaces
}

private fun sectionIcon(s: SgSection): SimpleGoIcon = when (s) {
  SgSection.MESSAGES -> SimpleGoDesignIcons.Messages
  SgSection.CHANNELS -> SimpleGoDesignIcons.Channels
  SgSection.GROUPS -> SimpleGoDesignIcons.Groups
  SgSection.VAULT -> SimpleGoDesignIcons.Vault
  SgSection.APPS -> SimpleGoDesignIcons.Apps
  SgSection.SPACES -> SimpleGoDesignIcons.Spaces
}

/**
 * The header bar with the section row below it. The bar is pulled or tapped to bring the row out; the row
 * covers the list and does not push it. [top] is the height of the system's status bar, over which the bar's
 * ground continues. With a level-2 page open the row stays out, and a touch of the bar closes both.
 */
@Composable
fun SimpleGoHeaderBar(
  place: SgPlace,
  row: SectionRowState,
  top: Dp,
  u: Dp,
  onSection: (SgSection) -> Unit,
  onAppSettings: (SgApp) -> Unit,
  onAppInfo: (SgApp) -> Unit,
  onHeader: () -> Unit,
  /** The main view the title names, and how much of it is visible: it fades with the content (release 5). */
  title: SgSection = place.main,
  titleAlpha: () -> Float = { 1f },
) {
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val currentPlace by rememberUpdatedState(place)
  val currentHeader by rememberUpdatedState(onHeader)
  val ground by animateColorAsState(if (row.open) SimpleGo.BarOpen else SimpleGo.Background, tween(300), label = "bar")
  val turn by animateFloatAsState(if (row.open) 180f else 0f, tween(300, easing = SimpleGoPageEasing), label = "chevron")
  val openLabel = stringResource(if (row.open) MR.strings.sx_home_close_sections else MR.strings.sx_home_open_sections)
  Box(Modifier.fillMaxWidth().height(top + u * (HeaderValues.HEIGHT + HeaderValues.ROW + 1f))) {
    // The row, from behind the bar
    Box(
      Modifier
        .padding(top = top + u * HeaderValues.HEIGHT)
        .fillMaxWidth()
        .height(u * (HeaderValues.ROW + 1f))
        .clipToBounds()
    ) {
      if (row.at > 0f) SectionRow(place, row, u, onSection, onAppSettings, onAppInfo)
    }
    Box(
      Modifier
        .fillMaxWidth()
        .height(top + u * HeaderValues.HEIGHT)
        .drawBehind {
          drawRect(ground)
          drawSoftLine(size.height - u.toPx() / 2, (u * HeaderValues.PADDING).toPx(), u)
        }
        .semantics(mergeDescendants = true) {
          role = Role.Button
          heading()
          onClick(openLabel) { currentHeader(); true }
        }
        .pointerInput(Unit) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val unit = with(density) { u.toPx() }
            val from = row.at
            row.stop()
            var moved = false
            var velocity = 0f
            var lastY = down.position.y
            var lastTime = down.uptimeMillis
            var upTime = down.uptimeMillis
            while (true) {
              val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
              upTime = change.uptimeMillis
              if (!change.pressed) break
              val dy = (change.position.y - down.position.y) / unit
              if (abs(dy) > SgSectionPull.SLOP) moved = true
              // With a page open the bar does not move: its touch only closes
              if (!moved || currentPlace.page != null) continue
              change.consume()
              val dt = (change.uptimeMillis - lastTime).coerceAtLeast(1)
              velocity = 0.8f * velocity + 0.2f * ((change.position.y - lastY) / unit / (dt / 1000f))
              lastY = change.position.y
              lastTime = change.uptimeMillis
              row.at = SgSectionPull.drag(from, dy)
            }
            when {
              currentPlace.page != null || !moved -> currentHeader()
              // A finger that rested before it let go throws nothing
              else -> {
                val v = if (upTime - lastTime > 90) 0f else velocity
                row.springTo(scope, SgSectionPull.target(row.at, v), v)
              }
            }
          }
        }
        .padding(top = top, start = u * (HeaderValues.AXIS - HeaderValues.CHEVRON / 2), end = u * HeaderValues.PADDING)
    ) {
      Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        SimpleGoIconView(SimpleGoDesignIcons.FoldDown, u * HeaderValues.CHEVRON, SimpleGo.Gold, Modifier.graphicsLayer { rotationZ = turn })
        Spacer(Modifier.width(u * (HeaderValues.TITLE_LEFT - HeaderValues.AXIS - HeaderValues.CHEVRON / 2)))
        // Measured before the connection line, so it is never cut
        Text(
          stringResource(sectionLabel(title)),
          Modifier.graphicsLayer { alpha = titleAlpha() },
          style = sgExactTextStyle(SgTextSize.HEADER_TITLE.at(SgText.step.value), u, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 1.2f, letterSpacing = 0.2f),
          maxLines = 1
        )
        Spacer(Modifier.width(u * 12f))
        HeaderStatus(Modifier.weight(1f), u)
      }
    }
  }
}

/** The two lines on the right: how the messenger is connected, and the encryption. */
@Composable
private fun HeaderStatus(modifier: Modifier, u: Dp) {
  val textStep = SgText.step.value
  val tor = SimpleGoConnectionStatus.torConnected.value
  val step = SimpleGoConnectionStatus.headerStep.value
  Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(u)) {
    if (tor || step != null) {
      val problem = !tor && step?.kind == SimpleGoConnStepKind.PROBLEM
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 6f)) {
        Canvas(Modifier.size(u * 7f)) {
          val r = size.minDimension / 2
          when {
            tor -> {
              drawSimpleGoDiscGlow(center, r, 6f * u.toPx(), SimpleGo.TorGlow.copy(alpha = 0.9f))
              drawSimpleGoDiscGlow(center, r, 2f * u.toPx(), SimpleGo.TorGlow)
              drawCircle(SimpleGo.TorDot, r)
            }
            // The colours of the status bar (B28): gold, amber for a problem, grey and still for a note
            step?.kind == SimpleGoConnStepKind.NOTE -> drawCircle(SimpleGo.OfflineText, r)
            else -> {
              val c = if (problem) SimpleGo.Amber else SimpleGo.Gold
              drawSimpleGoDiscGlow(center, r, 8f * u.toPx(), c)
              drawCircle(c, r)
            }
          }
        }
        SgFitText(
          stringResource(if (tor) MR.strings.sx_home_tor else stepText(step ?: SimpleGoConnStep.RELAY_CONNECTING)),
          Modifier.weight(1f, fill = false),
          style = sgExactTextStyle(SgTextSize.CONNECTION.at(textStep), u, if (problem) SimpleGo.AmberText else SimpleGo.TextSoft, lineHeight = 1.35f, align = TextAlign.End)
        )
      }
    }
    SgFitText(
      stringResource(MR.strings.sx_home_e2ee),
      style = sgExactTextStyle(SgDerivedSize.encryptionLine(textStep), u, SimpleGo.Secondary, lineHeight = 1.35f, align = TextAlign.End)
    )
  }
}

/** A tap, and what a long press does if there is something, for a finger and for TalkBack. */
@Composable
internal fun Modifier.sgTap(label: String?, holdLabel: String? = null, onHold: (() -> Unit)? = null, onTap: () -> Unit): Modifier {
  val tap by rememberUpdatedState(onTap)
  val hold by rememberUpdatedState(onHold)
  return semantics(mergeDescendants = true) {
    role = Role.Button
    onClick(label) { tap(); true }
    if (onHold != null) onLongClick(holdLabel) { hold?.invoke(); true }
  }.pointerInput(onHold != null) {
    detectTapGestures(onLongPress = if (onHold != null) ({ hold?.invoke() }) else null) { tap() }
  }
}

@Composable
private fun SectionRow(place: SgPlace, row: SectionRowState, u: Dp, onSection: (SgSection) -> Unit, onAppSettings: (SgApp) -> Unit, onAppInfo: (SgApp) -> Unit) {
  val tiles = place.tiles(SgApps::showsTile)
  Row(
    Modifier
      .graphicsLayer { translationY = (u * (row.at - HeaderValues.ROW)).toPx() }
      .fillMaxWidth()
      .height(u * HeaderValues.ROW)
      .drawBehind {
        val px = u.toPx()
        // Pulled past its end the row keeps its ground up to the bar
        drawRect(SimpleGo.BarOpen, Offset(0f, -40f * px), Size(size.width, 40f * px))
        drawRect(Brush.verticalGradient(listOf(SimpleGo.BarOpen, SimpleGo.RowLow)))
        drawRect(SimpleGo.Hairline, Offset(0f, size.height - px), Size(size.width, px))
        // Dividers between the tiles, 14 u short of both ends
        val left = (size.width - tiles.size * HeaderValues.TILE_WIDTH * px) / 2
        for (i in 1 until tiles.size) drawRect(SimpleGo.CellDivider, Offset(left + i * HeaderValues.TILE_WIDTH * px, 14f * px), Size(px, size.height - 28f * px))
      }
      // The row takes every touch: nothing below it reacts
      .pointerInput(Unit) { detectTapGestures { } },
    horizontalArrangement = Arrangement.Center
  ) {
    tiles.forEach { s ->
      key(s) { SectionTile(s, active = place.page == s, back = place.page != null && place.page != s, u, onAppSettings, onAppInfo) { onSection(s) } }
    }
  }
}

/** A tile: the ring icon with its label. [active]: its page is open; [back]: another page is, the tile steps back. */
@Composable
private fun SectionTile(section: SgSection, active: Boolean, back: Boolean, u: Dp, onAppSettings: (SgApp) -> Unit, onAppInfo: (SgApp) -> Unit, onClick: () -> Unit) {
  val label = stringResource(sectionLabel(section))
  val currentClick by rememberUpdatedState(onClick)
  val fill by animateFloatAsState(if (active) 1f else 0f, tween(300), label = "fill")
  val away by animateFloatAsState(if (back) 1f else 0f, tween(300), label = "away")
  val color by animateColorAsState(if (active) SimpleGo.Glint else if (back) SimpleGo.LabelDim else SimpleGo.Label, tween(300), label = "label")
  // A long press opens the menu of the App behind the tile; a tile without an App of this build has none
  val app = SgApps.of(section)?.takeIf { it.carried }
  val menuLabel = stringResource(MR.strings.sx_home_app_menu)
  val showMenu: (() -> Unit)? = if (app == null) null else ({
    SgMenus.show(simpleGoAppMenu(app, open = { if (!active) currentClick() }, settings = { onAppSettings(app) }, info = { onAppInfo(app) }))
  })
  Column(
    Modifier
      .size(u * HeaderValues.TILE_WIDTH, u * HeaderValues.ROW)
      .semantics { selected = active }
      .sgTap(null, menuLabel, showMenu) { currentClick() },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center
  ) {
    Box(
      Modifier.size(u * 50f).drawBehind {
        val px = u.toPx()
        val r = size.minDimension / 2
        drawSimpleGoDiscGlow(center, r, 12f * px, SimpleGo.Gold.copy(alpha = 0.28f * (1f - away) * (1f - fill)))
        if (fill > 0f) drawSimpleGoDiscGlow(center, r, 18f * px, SimpleGo.Gold.copy(alpha = 0.55f * fill))
        drawCircle(androidx.compose.ui.graphics.lerp(SimpleGo.RingGround, SimpleGo.Sheet, away), r)
        if (fill > 0f) drawCircle(Brush.verticalGradient(0f to SimpleGo.GoldTop, 0.55f to SimpleGo.Gold, 1f to SimpleGo.GoldLow), r, alpha = fill)
        drawCircle(androidx.compose.ui.graphics.lerp(SimpleGo.Gold, SimpleGo.GoldDim, away), r - px, style = Stroke(2f * px))
      },
      contentAlignment = Alignment.Center
    ) {
      SectionGlyph(section, u * 24f, if (active) SimpleGo.OnGoldGlyph else SimpleGo.Glint, Modifier.graphicsLayer { alpha = 1f - 0.4f * away })
    }
    Spacer(Modifier.height(u * 7f))
    SgFitText(label, Modifier.padding(horizontal = u * 2f), style = sgExactTextStyle(SgTextSize.TILE_LABEL.at(SgText.step.value), u, color, FontWeight.SemiBold, lineHeight = 16f / 13f, align = TextAlign.Center))
  }
}

/** The icon of a section; Messages carries a small grey dot at its corner. */
@Composable
private fun SectionGlyph(section: SgSection, size: Dp, color: Color, modifier: Modifier = Modifier) {
  Box(modifier.size(size)) {
    SimpleGoIconView(sectionIcon(section), size, color)
    if (section == SgSection.MESSAGES) Canvas(Modifier.matchParentSize()) {
      val s = this.size.width / 24f
      drawCircle(SimpleGo.Secondary, 2.2f * s, Offset(19.5f * s, 19f * s))
      drawCircle(SimpleGo.Sheet, 2.2f * s, Offset(19.5f * s, 19f * s), style = Stroke(1.2f * s))
    }
  }
}
