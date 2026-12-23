package chat.simplex.common.views.chatlist

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.simplego.text.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.ProfileImage
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * SimpleGo: true inside the chat list of the approved design (Android). The upstream rows
 * ([ChatPreviewView], [ContactRequestView], [ContactConnectionView]) and the Android row
 * layout then draw the rows of the design; everywhere else (archived contacts, the desktop)
 * they stay as upstream. Click, long press and the row menus stay the upstream ones.
 */
val LocalSimpleGoChatRows = staticCompositionLocalOf { false }

/**
 * A picture without a caption: its chat list preview in the design is "Photo" (B27b), where
 * upstream shows the file name. A captioned picture shows its caption, a voice message
 * "Voice message" with its length and a file its name, as upstream.
 */
fun simpleGoUncaptionedPhoto(mc: MsgContent?): Boolean = mc is MsgContent.MCImage && mc.text.isBlank()

/** The rows of the main views in u: 12 from the edges (6 beside the favourites bar, [LocalSimpleGoRowLeft]), 8 between two rows. Their sizes follow the text size ([SgRowLayout]). */
object SimpleGoRowValues {
  const val MARGIN = 12f
  const val GAP = 8f
  const val RADIUS = 10f
}

/** The style of the one preview line. */
@Composable
fun simpleGoPreviewStyle(): TextStyle =
  sgExactTextStyle(SgTextSize.PREVIEW.at(SgText.step.value), simpleGoDockUnit(), SimpleGo.Secondary, lineHeight = SgRowLayout.PREVIEW_LINE)

/**
 * The arrow of a row of the main views (release 3, B35e): a tap folds the contact open or closes it, and never
 * opens the chat. [turn] is read while drawing, so that the arrow turns without composing the row again.
 */
class SgRowArrow(val open: Boolean, val turn: () -> Float, val focus: FocusRequester, val click: () -> Unit)

/** The arrow of the row being drawn; null for a row without lines, and everywhere outside the main views. */
val LocalSimpleGoRowArrow = compositionLocalOf<SgRowArrow?> { null }

/** False for a row that has faded out below an open contact: a tap on it must not open its chat. */
val LocalSimpleGoRowTaps = compositionLocalOf { true }

/**
 * One row of a main view (template release 2, section 3, and release 3): the disc, the name with an optional [count]
 * and the badge of the unread messages behind it, one line of preview and, for a row with lines, the arrow at the
 * right. With Small and Normal the time stands beside the name and the arrow below it; with the large steps the
 * arrow ends the name's line and the time stands on the second one.
 */
@Composable
fun SimpleGoChatRowLayout(
  disc: @Composable () -> Unit,
  name: String,
  time: String?,
  unread: String?,
  unreadMuted: Boolean,
  count: String? = null,
  preview: @Composable () -> Unit,
) {
  val u = simpleGoDockUnit()
  val step = SgText.step.value
  val layout = remember(step) { SgRowLayout(step) }
  val arrow = LocalSimpleGoRowArrow.current
  val timeText: @Composable (Modifier) -> Unit = { m ->
    if (time != null) Text(
      time, m.padding(top = u * layout.timeTop),
      style = sgExactTextStyle(SgTextSize.TIME.at(step), u, SimpleGo.Secondary, lineHeight = SgRowLayout.TIME_LINE), maxLines = 1
    )
  }
  Box(Modifier.fillMaxWidth().height(u * layout.height)) {
    Box(Modifier.padding(start = u * SgRowLayout.PORTRAIT_LEFT, top = u * layout.portraitTop)) { disc() }
    Row(Modifier.padding(start = u * layout.textLeft, end = u * layout.nameRight(arrow != null))) {
      // The name is measured last: it steps down in size before it would push the count or the badge away
      Row(Modifier.weight(1f).padding(top = u * layout.nameTop)) {
        SgFitText(
          name,
          Modifier.weight(1f, fill = false).alignByBaseline(),
          style = sgExactTextStyle(SgTextSize.LIST_NAME.at(step), u, SimpleGo.Text, FontWeight.SemiBold, lineHeight = SgRowLayout.NAME_LINE)
        )
        if (count != null) Text(
          count,
          Modifier.padding(start = u * 6f).alignByBaseline(),
          style = sgExactTextStyle(SgDerivedSize.memberCount(step), u, SimpleGo.Technical, FontWeight.Medium, SpaceGrotesk, letterSpacing = 0.2f), maxLines = 1
        )
        if (unread != null) Box(
          Modifier
            .align(Alignment.CenterVertically)
            .padding(start = u * SgRowLayout.BADGE_GAP)
            .defaultMinSize(minWidth = u * SgDerivedSize.badge(step))
            .height(u * SgDerivedSize.badge(step))
            .background(if (unreadMuted) SimpleGo.Secondary else SimpleGo.Gold, RoundedCornerShape(50))
            .padding(horizontal = u * 6f),
          contentAlignment = Alignment.Center
        ) {
          Text(unread, style = sgExactTextStyle(SgDerivedSize.badgeText(step), u, SimpleGo.OnGoldGlyph, FontWeight.Bold, align = TextAlign.Center), maxLines = 1)
        }
      }
      if (!layout.timeOnSecondLine) timeText(Modifier.padding(start = u * SgRowLayout.NAME_GAP))
    }
    Box(Modifier.padding(start = u * layout.textLeft, end = u * layout.previewRight(arrow != null), top = u * layout.previewTop).fillMaxWidth()) { preview() }
    if (layout.timeOnSecondLine) timeText(Modifier.align(Alignment.TopEnd).padding(end = u * SgRowLayout.RIGHT))
    if (arrow != null) SimpleGoRowArrowArea(arrow, name, layout, u, Modifier.align(Alignment.TopEnd))
  }
}

/** The arrow and its tap area: [SgRowLayout.ARROW_AREA] wide at the right end, the whole height of the row. */
@Composable
private fun SimpleGoRowArrowArea(arrow: SgRowArrow, name: String, layout: SgRowLayout, u: Dp, modifier: Modifier) {
  val label = if (arrow.open) stringResource(MR.strings.sx_fold_close) else String.format(stringResource(MR.strings.sx_fold_more), name)
  val state = stringResource(if (arrow.open) MR.strings.sx_fold_state_open else MR.strings.sx_fold_state_closed)
  Box(
    modifier
      .width(u * SgRowLayout.ARROW_AREA)
      .fillMaxHeight()
      .focusRequester(arrow.focus)
      .focusable()
      .semantics {
        contentDescription = label
        stateDescription = state
      }
      .sgTap(null) { arrow.click() }
  ) {
    SimpleGoIconView(
      SimpleGoDesignIcons.FoldArrow, u * SgRowLayout.ARROW, SimpleGo.Gold,
      Modifier
        .align(Alignment.TopEnd)
        .padding(top = u * layout.arrowTop, end = u * SgRowLayout.ARROW_RIGHT)
        .graphicsLayer { rotationZ = arrow.turn() }
    )
  }
}

/** The disc of a row: a round [portrait], or a ring icon with a line icon or the first letter of the name. */
@Composable
fun SimpleGoRowDisc(icon: SimpleGoIcon?, initials: String?, image: String? = null, portrait: Dp = simpleGoDockUnit() * SgTextSize.PORTRAIT.at(SgText.step.value)) {
  val u = simpleGoDockUnit()
  if (image != null) {
    ProfileImage(size = portrait, image = image)
    return
  }
  Box(
    Modifier.size(portrait).drawBehind {
      val px = u.toPx()
      val r = size.minDimension / 2
      drawSimpleGoDiscGlow(center, r, 10f * px, SimpleGo.Gold.copy(alpha = 0.28f))
      drawCircle(SimpleGo.RingGround, r)
      drawCircle(SimpleGo.Gold, r - px, style = Stroke(2f * px))
    },
    contentAlignment = Alignment.Center
  ) {
    // The icon is 46 % of the ring in every step; the letter keeps its size
    if (icon != null) SimpleGoGlowIcon(icon, portrait * 0.46f, SimpleGo.Glint, SimpleGo.Gold.copy(alpha = 0.7f), u * 3f)
    else if (initials != null) Text(initials, style = sgExactTextStyle(15f, u, SimpleGo.Glint, FontWeight.Bold, SpaceGrotesk, align = TextAlign.Center))
  }
}

/** One plain preview line, for the texts that are not messages. */
@Composable
fun SimpleGoPreviewText(text: String, color: Color = Color.Unspecified) {
  val style = simpleGoPreviewStyle()
  Text(text, style = if (color == Color.Unspecified) style else style.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The disc of a chat: its picture if it has one, else the first letter; a group has the icon of its view. */
@Composable
fun SimpleGoChatDisc(chatInfo: ChatInfo) {
  val image = when (chatInfo) {
    is ChatInfo.Direct, is ChatInfo.Group, is ChatInfo.ContactRequest -> chatInfo.image
    else -> null
  }
  if (chatInfo is ChatInfo.Group) SimpleGoRowDisc(if (chatInfo.groupInfo.isChannel) SimpleGoDesignIcons.Channels else SimpleGoDesignIcons.Groups, initials = null, image = image)
  else SimpleGoRowDisc(icon = null, initials = simpleGoInitials(chatInfo.chatViewName), image = image)
}

@Composable
fun SimpleGoDisc(icon: SimpleGoIcon?, initials: String?, image: String? = null, size: Float = 48f, initialsSize: Float = 18f) {
  val palette = simpleGoPalette()
  if (image != null) {
    ProfileImage(size = size.dp, image = image)
    return
  }
  Box(Modifier.size(size.dp).clip(CircleShape).background(palette.disc), contentAlignment = Alignment.Center) {
    if (icon != null) {
      SimpleGoIconView(icon, 22.dp, palette.gold)
    } else if (initials != null) {
      Text(initials, style = simpleGoTextStyle(initialsSize, palette.gold, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center))
    }
  }
}

/** The support request shows its initial like a contact; any other pending connection the link symbol. */
@Composable
private fun SimpleGoConnectionDisc(connection: PendingContactConnection) {
  if (connection.pccConnId == SimpleGoSupport.pendingConnectionId.value || connection.localAlias == SimpleGoSupport.LOCAL_NAME) {
    SimpleGoRowDisc(icon = null, initials = simpleGoInitials(connection.displayName))
  } else {
    SimpleGoRowDisc(icon = SimpleGoDesignIcons.Link, initials = null)
  }
}

/** The first letter of a name, upper case; empty for a name without letters or digits. */
fun simpleGoInitials(name: String): String {
  val first = name.trim().firstOrNull { it.isLetterOrDigit() } ?: return ""
  return first.uppercase()
}

@Composable
fun SimpleGoContactRequestRow(contactRequest: ChatInfo.ContactRequest) {
  SimpleGoChatRowLayout(
    disc = { SimpleGoChatDisc(contactRequest) },
    name = contactRequest.chatViewName,
    time = getTimestampText(contactRequest.contactRequest.updatedAt),
    unread = null,
    unreadMuted = false,
  ) {
    SimpleGoPreviewText(stringResource(MR.strings.contact_wants_to_connect_with_you), simpleGoPalette().gold)
  }
}

@Composable
fun SimpleGoContactConnectionRow(contactConnection: PendingContactConnection) {
  val support = contactConnection.pccConnId == SimpleGoSupport.pendingConnectionId.value
  SimpleGoChatRowLayout(
    disc = { SimpleGoConnectionDisc(contactConnection) },
    name = contactConnection.displayName,
    time = getTimestampText(contactConnection.updatedAt),
    unread = null,
    unreadMuted = false,
  ) {
    SimpleGoPreviewText(if (support) stringResource(MR.strings.sx_support_waiting) else contactConnection.description)
  }
}
