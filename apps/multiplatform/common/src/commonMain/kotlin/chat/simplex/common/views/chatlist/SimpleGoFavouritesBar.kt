package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.VaultArea
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.favourites.FavTarget
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.text.sgExactTextStyle
import chat.simplex.common.simplego.ui.SgMenu
import chat.simplex.common.simplego.ui.SgMenuEntry
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.vault.VaultIcons
import chat.simplex.common.views.usersettings.SgSettingsPages
import chat.simplex.common.views.vault.areaName
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlin.math.floor
import kotlin.math.roundToInt

/** The favourites bar in u (template release 2, section 2). It does not grow with the text size. */
object FavBarValues {
  const val WIDTH = 60f
  const val ENTRY_WIDTH = 48f
  const val ENTRY_HEIGHT = 52f
  const val GAP = 4f
  /** Above the first entry and below the last. */
  const val PADDING = 8f
  const val RADIUS = 12f
  const val ICON = 27f
  const val PICTURE = 36f
  const val BADGE = 18f
  /** The soft line at the right edge ends this far from the bar's own ends. */
  const val LINE_INSET = 12f

  /** From the top of one entry to the top of the next. */
  const val PITCH = ENTRY_HEIGHT + GAP
  /** The entries' centre is the axis of the fold chevron. */
  const val ENTRY_LEFT = HeaderValues.AXIS - ENTRY_WIDTH / 2

  const val HOLD_MS = 450L
  /** A finger that moves further scrolls before the hold and drags after it. */
  const val SLOP = 8f
  /** Near the bar's ends a dragged entry scrolls the bar, at most this far in a second. */
  const val EDGE = 44f
  const val EDGE_SPEED = 480f

  /** The left margin of the list's rows beside the bar; without it they keep [SimpleGoRowValues.MARGIN]. */
  const val ROW_LEFT = 6f
}

/** The left margin of the rows of the main views, in u. */
val LocalSimpleGoRowLeft = staticCompositionLocalOf { SimpleGoRowValues.MARGIN }

/** One entry as it is drawn: looked up now, never stored. [ring]: a person or a group without a picture. */
class FavItem(
  val target: FavTarget,
  val name: String,
  val kind: String,
  val icon: SimpleGoIcon? = null,
  val image: String? = null,
  val initials: String? = null,
  val ring: Boolean = false,
  val badge: String? = null,
  val unread: Int = 0,
  val muted: Boolean = false,
)

/** The entries of the open root's bar with what stands behind them. */
@Composable
fun favItems(): List<FavItem> {
  val targets = SgFavourites.shown()
  val chats = chatModel.chats.value.associateBy { it.id }
  return targets.mapNotNull { t ->
    when (t) {
      FavTarget.Chats -> FavItem(t, stringResource(MR.strings.sx_fav_chats), stringResource(MR.strings.sx_fav_kind_view), SimpleGoDesignIcons.Messages)
      FavTarget.Apps -> FavItem(t, stringResource(MR.strings.sx_home_apps), stringResource(MR.strings.sx_fav_kind_view), SimpleGoDesignIcons.Apps)
      is FavTarget.App -> SgApps.byId(t.id)?.let { FavItem(t, stringResource(it.name), stringResource(MR.strings.sx_fav_kind_app), it.icon) }
      is FavTarget.Area -> VaultArea.of(t.code)?.let { FavItem(t, stringResource(areaName(it)), stringResource(MR.strings.sx_fav_kind_area), VaultIcons.area(it)) }
      // B36: the icon and the name of the page
      is FavTarget.Settings -> SgSettingsPages.byId(t.id)?.let { FavItem(t, stringResource(it.name), stringResource(MR.strings.sx_start_settings), it.icon) }
      is FavTarget.Contact, is FavTarget.Group -> chats[t.chatId]?.let { chat ->
        val info = chat.chatInfo
        val group = info is ChatInfo.Group
        FavItem(
          t, info.chatViewName,
          stringResource(if (group) MR.strings.sx_fav_kind_group else MR.strings.sx_fav_kind_chat),
          icon = if (group) SimpleGoDesignIcons.Groups else null,
          image = info.image,
          initials = if (group) null else simpleGoInitials(info.chatViewName),
          ring = info.image == null,
          badge = SgFavourites.badge(chat.chatStats.unreadCount, chat.chatStats.unreadChat),
          unread = chat.chatStats.unreadCount,
          // As in the list
          muted = !info.ntfsEnabled(false),
        )
      }
      is FavTarget.Unknown -> null
    }
  }
}

/** The entry under the finger after the hold: lifted, and on its way once it moves. */
private class FavLift(val key: String, val from: Int, /** From the entry's top to the finger, px. */ val grab: Float) {
  var moving by mutableStateOf(false)
  /** The finger in the bar's window, px. */
  var finger = 0f
  /** The entry's top among the entries, px. */
  var top by mutableFloatStateOf(0f)
  /** The place it would take now. */
  var to by mutableIntStateOf(from)
}

/**
 * The favourites bar at the left of the list (B35c): what the user opens most, one entry under the other, their
 * centres on the axis of the fold chevron. A tap opens; a finger that moves at once scrolls the bar; after a hold
 * the entry lifts, and then letting go opens its menu while moving takes it to another place. For TalkBack it is
 * a list, and everything an entry can do is one of its actions. [added] is an entry to scroll to, once.
 */
@Composable
fun SimpleGoFavouritesBar(
  items: List<FavItem>,
  active: FavTarget?,
  u: Dp,
  modifier: Modifier,
  added: FavTarget?,
  onAdded: () -> Unit,
  open: (FavItem) -> Unit,
  menu: (FavItem) -> Unit,
  move: (Int, Int) -> Unit,
  remove: (FavItem) -> Unit,
) {
  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val scroll = rememberScrollState()
  val px = with(density) { u.toPx() }
  val pitch = FavBarValues.PITCH * px
  val padding = FavBarValues.PADDING * px
  var lifted by remember { mutableStateOf<FavLift?>(null) }
  var pressed by remember { mutableStateOf<String?>(null) }
  val currentItems by rememberUpdatedState(items)
  val currentOpen by rememberUpdatedState(open)
  val currentMenu by rememberUpdatedState(menu)
  val currentMove by rememberUpdatedState(move)

  /** Puts the lifted entry under the finger, and with it the place it would take. */
  fun follow(l: FavLift) {
    val last = (currentItems.size - 1).coerceAtLeast(0)
    l.top = (l.finger - l.grab + scroll.value).coerceIn(0f, last * pitch)
    l.to = (l.top / pitch).roundToInt().coerceIn(0, last)
  }

  val moving = lifted?.takeIf { it.moving }
  // Near the ends the bar scrolls along under the finger
  if (moving != null) LaunchedEffect(moving) {
    var last = withFrameNanos { it }
    while (true) {
      val now = withFrameNanos { it }
      val pull = favEdgePull(moving.finger, scroll.viewportSize.toFloat(), FavBarValues.EDGE * px)
      if (pull != 0f) {
        scroll.dispatchRawDelta(pull * FavBarValues.EDGE_SPEED * px * (now - last) / 1e9f)
        follow(moving)
      }
      last = now
    }
  }
  if (added != null && items.any { it.target == added }) LaunchedEffect(added) {
    // The entry is laid out first
    withFrameNanos { }
    withFrameNanos { }
    val top = items.indexOfFirst { it.target == added } * pitch
    val bottom = top + pitch + 2 * padding - scroll.viewportSize
    if (top < scroll.value) scroll.animateScrollTo(top.roundToInt()) else if (bottom > scroll.value) scroll.animateScrollTo(bottom.roundToInt())
    onAdded()
  }

  val title = stringResource(MR.strings.sx_fav_title)
  Box(
    modifier
      .width(u * FavBarValues.WIDTH)
      .drawBehind {
        drawRect(SimpleGo.Background)
        drawFavLine(u)
      }
      .semantics {
        contentDescription = title
        isTraversalGroup = true
        collectionInfo = CollectionInfo(rowCount = items.size, columnCount = 1)
      }
      .pointerInput(px) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
          // A touch on the running bar only stops it
          if (scroll.isScrollInProgress) return@awaitEachGesture
          val at = down.position.y + scroll.value - padding
          val index = favIndexAt(at, pitch, FavBarValues.ENTRY_HEIGHT * px, currentItems.size) ?: return@awaitEachGesture
          val item = currentItems[index]
          val slop = FavBarValues.SLOP * px
          pressed = item.target.key
          try {
            // True: a tap. False: the finger moved or the system took it. Null: it stayed for the hold
            val tap = withTimeoutOrNull(FavBarValues.HOLD_MS) {
              var result: Boolean? = null
              while (result == null) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                result = when {
                  c == null || c.isConsumed -> false
                  !c.pressed -> true.also { c.consume() }
                  (c.position - down.position).getDistance() > slop -> false
                  else -> null
                }
              }
              result
            }
            if (tap == true) currentOpen(item)
            if (tap != null) return@awaitEachGesture
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val l = FavLift(item.target.key, index, grab = at - index * pitch + padding)
            lifted = l
            var released = false
            while (true) {
              val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
              if (c.isConsumed) break
              // The bar does not scroll under a lifted entry by itself
              c.consume()
              if (!c.pressed) {
                released = true
                break
              }
              l.finger = c.position.y
              if (!l.moving && (c.position - down.position).getDistance() > slop) {
                follow(l)
                l.moving = true
              }
              if (l.moving) follow(l)
            }
            if (released && l.moving) {
              // The bar can have changed meanwhile: the entry is looked up again
              val from = currentItems.indexOfFirst { it.target.key == l.key }
              if (from >= 0) currentMove(from, l.to.coerceIn(currentItems.indices))
            } else if (released) currentMenu(item)
          } finally {
            pressed = null
            lifted = null
          }
        }
      }
      .verticalScroll(scroll)
  ) {
    val order = favOrder(items, moving?.key, moving?.to ?: 0)
    // Only what is near the window is composed, as in a lazy list; the lifted entry always
    val window by remember(pitch) {
      derivedStateOf {
        val first = floor((scroll.value - padding) / pitch).toInt()
        first - 2..first + (scroll.viewportSize / pitch).toInt() + 4
      }
    }
    Box(Modifier.fillMaxWidth().height(u * (order.size * FavBarValues.PITCH - FavBarValues.GAP + 2 * FavBarValues.PADDING).coerceAtLeast(0f)))
    order.forEachIndexed { i, item ->
      val k = item.target.key
      if (i in window || k == lifted?.key) key(k) {
        val lift = lifted?.takeIf { it.key == k }
        val last = remember { mutableStateOf<FavLift?>(null) }
        val y = remember { Animatable(i * pitch) }
        val held = lift?.takeIf { it.moving }
        if (held != null) last.value = held
        LaunchedEffect(i, pitch, held) {
          if (held != null) return@LaunchedEffect
          // Let go, the entry glides from the finger to its place
          last.value?.let {
            y.snapTo(it.top)
            last.value = null
          }
          y.animateTo(i * pitch, tween(220, easing = SimpleGoPageEasing))
        }
        FavEntry(
          item, i, items.size, active = item.target == active, pressed = pressed == k, lifted = lift != null, u,
          Modifier
            .zIndex(if (lift != null) 1f else 0f)
            .offset { IntOffset((FavBarValues.ENTRY_LEFT * px).roundToInt(), (padding + ((held ?: last.value)?.top ?: y.value)).roundToInt()) },
          open, menu, move, remove
        )
      }
    }
  }
}

/** The soft line at the bar's right edge, transparent towards both ends. */
private fun DrawScope.drawFavLine(u: Dp) {
  val px = u.toPx()
  val inset = FavBarValues.LINE_INSET * px
  val height = size.height - 2 * inset
  if (height <= 0f) return
  val clear = SimpleGo.CellDivider.copy(alpha = 0f)
  drawRect(
    Brush.verticalGradient(0f to clear, 0.12f to SimpleGo.CellDivider, 0.88f to SimpleGo.CellDivider, 1f to clear, startY = inset, endY = size.height - inset),
    topLeft = Offset(size.width, inset), size = Size(px, height)
  )
}

/** The entry at [y] px among the entries, or null between two of them and behind the last. */
internal fun favIndexAt(y: Float, pitch: Float, height: Float, count: Int): Int? {
  val i = floor(y / pitch).toInt()
  return i.takeIf { it in 0 until count && y - it * pitch <= height }
}

/** How the bar scrolls under a finger at [y] of a window of [height]: from -1 at its top to 1 at its bottom, 0 between the [edge] zones. */
internal fun favEdgePull(y: Float, height: Float, edge: Float): Float = when {
  height < 2 * edge -> 0f
  y < edge -> -((edge - y) / edge).coerceAtMost(1f)
  y > height - edge -> ((y - height + edge) / edge).coerceAtMost(1f)
  else -> 0f
}

/** [items] with the entry [key] at [to] while it is dragged. */
internal fun favOrder(items: List<FavItem>, key: String?, to: Int): List<FavItem> {
  val from = items.indexOfFirst { it.target.key == key }
  if (from < 0) return items
  return items.toMutableList().apply { add(to.coerceIn(items.indices), removeAt(from)) }
}

@Composable
private fun FavEntry(
  item: FavItem,
  index: Int,
  count: Int,
  active: Boolean,
  pressed: Boolean,
  lifted: Boolean,
  u: Dp,
  modifier: Modifier,
  open: (FavItem) -> Unit,
  menu: (FavItem) -> Unit,
  move: (Int, Int) -> Unit,
  remove: (FavItem) -> Unit,
) {
  val on by animateFloatAsState(if (active) 1f else 0f, tween(250), label = "active")
  val touch by animateFloatAsState(if (pressed || lifted) 1f else 0f, tween(120), label = "touch")
  val scale by animateFloatAsState(if (lifted) 1.12f else 1f, tween(180, easing = SimpleGoPageEasing), label = "lift")
  val unread = when {
    item.unread == 1 -> stringResource(MR.strings.sx_fav_unread_one)
    item.unread > 1 -> String.format(stringResource(MR.strings.sx_fav_unread), item.unread)
    item.badge != null -> stringResource(MR.strings.sx_fav_unread_marked)
    else -> null
  }
  val up = stringResource(MR.strings.sx_fav_move_up)
  val down = stringResource(MR.strings.sx_fav_move_down)
  val removeLabel = stringResource(MR.strings.sx_fav_remove)
  val menuLabel = stringResource(MR.strings.sx_fav_menu)
  Box(
    modifier
      .size(u * FavBarValues.ENTRY_WIDTH, u * FavBarValues.ENTRY_HEIGHT)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .clearAndSetSemantics {
        contentDescription = listOfNotNull(item.name, item.kind, unread).joinToString(", ")
        role = Role.Button
        selected = active
        collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
        onClick { open(item); true }
        onLongClick(menuLabel) { menu(item); true }
        customActions = buildList {
          if (index > 0) add(CustomAccessibilityAction(up) { move(index, index - 1); true })
          if (index < count - 1) add(CustomAccessibilityAction(down) { move(index, index + 1); true })
          add(CustomAccessibilityAction(removeLabel) { remove(item); true })
          add(CustomAccessibilityAction(menuLabel) { menu(item); true })
        }
      }
      .drawBehind {
        val px = u.toPx()
        val corner = CornerRadius(FavBarValues.RADIUS * px)
        if (touch > 0f) drawRoundRect(SimpleGo.BarPressed, cornerRadius = corner, alpha = touch)
        if (on > 0f) {
          drawRoundRect(Brush.verticalGradient(listOf(SimpleGo.DiscTop, SimpleGo.RingGround)), cornerRadius = corner, alpha = on)
          // The gold line at the left of the entry that is on screen
          translate(0f, 17f * px) {
            val line = Size(2.5f * px, 18f * px)
            favLineGlow(line, 6f * px, on)
            drawRoundRect(SimpleGo.Gold, size = line, cornerRadius = CornerRadius(1.25f * px), alpha = on)
          }
        }
      },
    contentAlignment = Alignment.Center
  ) {
    when {
      item.image != null || item.ring -> SimpleGoRowDisc(item.icon, item.initials, item.image, u * FavBarValues.PICTURE)
      item.icon != null -> SimpleGoGlowIcon(
        item.icon, u * FavBarValues.ICON,
        lerp(SimpleGo.Unit, SimpleGo.Glint, on), SimpleGo.GoldTop.copy(alpha = 0.8f * on), u * 4f
      )
    }
    if (item.badge != null) FavBadge(item.badge, item.muted, u, Modifier.align(Alignment.TopEnd))
  }
}

/** CSS "box-shadow: 0 0 [blur] rgba(212,175,55,.6)" of the active entry's line of [line] px. */
private fun DrawScope.favLineGlow(line: Size, blur: Float, alpha: Float) {
  inset(0f, 0f, size.width - line.width, size.height - line.height) {
    drawSimpleGoGlow(blur, SimpleGo.Gold.copy(alpha = 0.6f * alpha), RoundedCornerShape(50))
  }
}

/** The unread badge of an entry with its ring in the ground's colour, high enough that "99+" leaves the letter free; [text] empty for a conversation marked as unread. */
@Composable
private fun FavBadge(text: String, muted: Boolean, u: Dp, modifier: Modifier) {
  Box(
    modifier
      .defaultMinSize(minWidth = u * FavBarValues.BADGE)
      .height(u * FavBarValues.BADGE)
      .drawBehind {
        val ring = 2f * u.toPx()
        drawRoundRect(SimpleGo.Background, Offset(-ring, -ring), Size(size.width + 2 * ring, size.height + 2 * ring), CornerRadius(size.height / 2 + ring))
      }
      .background(if (muted) SimpleGo.Secondary else SimpleGo.Gold, RoundedCornerShape(50))
      .padding(horizontal = u * 5f),
    contentAlignment = Alignment.Center
  ) {
    if (text.isNotEmpty()) Text(text, style = sgExactTextStyle(12f, u, SimpleGo.OnGold, FontWeight.Bold, align = TextAlign.Center), maxLines = 1, softWrap = false)
  }
}

/** The menu of an entry of the bar: its name, where it leads, its place and, in red, its way out. */
fun simpleGoFavouriteMenu(item: FavItem, open: () -> Unit, move: (Int, Int) -> Unit, remove: () -> Unit) = SgMenu(title = { item.name }) {
  val shown = SgFavourites.shown()
  val i = shown.indexOf(item.target)
  buildList {
    add(SgMenuEntry("open", item.icon ?: SimpleGoDesignIcons.Messages, stringResource(MR.strings.sx_apps_open), opens = true, run = open))
    if (i > 0) add(SgMenuEntry("up", SimpleGoDesignIcons.ArrowUp, stringResource(MR.strings.sx_fav_move_up)) { move(i, i - 1) })
    if (i in 0 until shown.lastIndex) add(SgMenuEntry("down", SimpleGoDesignIcons.ArrowDown, stringResource(MR.strings.sx_fav_move_down)) { move(i, i + 1) })
    add(SgMenuEntry("remove", SimpleGoDesignIcons.StarOff, stringResource(MR.strings.sx_fav_remove), danger = true, run = remove))
  }
}

/** "Add to favourites" or "Remove from favourites" of [target] for a menu; null while the bar is switched off. */
@Composable
fun simpleGoFavouriteEntry(target: FavTarget): SgMenuEntry? {
  if (!SgFavourites.offered()) return null
  return if (SgFavourites.current()?.contains(target) == true)
    SgMenuEntry("favourite", SimpleGoDesignIcons.StarOff, stringResource(MR.strings.sx_fav_remove)) { SgFavourites.remove(target) }
  else SgMenuEntry("favourite", SimpleGoDesignIcons.Star, stringResource(MR.strings.sx_fav_add)) { addToFavourites(target) }
}

/** [target] goes to the end of the bar; when the bar is full, one sentence says so. */
fun addToFavourites(target: FavTarget) {
  if (!SgFavourites.add(target)) SgFavourites.notice.value = MR.strings.sx_fav_full
}

/** The menu of an area of the Vault, from a long press on its tile. */
fun simpleGoVaultAreaMenu(area: VaultArea, open: () -> Unit) = SgMenu(title = { stringResource(areaName(area)) }) {
  listOfNotNull(
    SgMenuEntry("open", VaultIcons.area(area), stringResource(MR.strings.sx_apps_open), opens = true, run = open),
    simpleGoFavouriteEntry(FavTarget.Area(area.code))
  )
}
