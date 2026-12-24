package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.platform.ntfManager
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.fold.*
import chat.simplex.common.simplego.motion.SgSlide
import chat.simplex.common.simplego.text.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chat.acceptMemberContact
import chat.simplex.common.views.chat.deleteContact
import chat.simplex.common.views.chat.deleteMemberContact
import chat.simplex.common.views.chat.group.deleteGroupWithChat
import chat.simplex.common.views.chat.group.leaveGroupNow
import chat.simplex.common.views.helpers.generalGetString
import chat.simplex.common.views.remote.groupEnabled
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource

/** The one curve of the fold: the list, the height, the fading and the arrow share it, and the time. */
val SgFoldEasing = SgSlide.Curve

const val SG_FOLD_OPEN_MS = 520
const val SG_FOLD_CLOSE_MS = 440

private object FoldValues {
  const val ICON = 22f
  /** The question and its words are never larger than this, u. */
  const val QUESTION_MAX = 19f
  /** Space at both sides of "Cancel" and of the red word, u. */
  const val WORD_PADDING = 10f
  val Icon = Color(0xFF8A8A92)
  val Red = Color(0xFFC98A82)
}

/** What the fold of one list needs to draw its movement. [p] runs from 0, the closed row, to 1, the open one. */
@Stable
class SgFoldMotion {
  val p = Animatable(0f)
  /** Where the row of the open contact stood below the top of the list's content when it opened, px. */
  var rowTop by mutableIntStateOf(0)
  /** How tall the lines below the contact are when they are all uncovered, px: the rows below go down by as much. */
  var panelHeight by mutableIntStateOf(0)
  /** Where the list stood when it opened: it stands there again after closing. */
  var firstIndex = 0
  var firstOffset = 0
}

/** What the lines of [chat] depend on beside the conversation itself. */
fun sgFoldEnv(chat: Chat): SgFoldEnv {
  val entry = SgFavourites.of(chat.chatInfo)
  return SgFoldEnv(
    barOn = SgFavourites.offered(),
    inBar = entry != null && SgFavourites.current()?.contains(entry) == true,
    addressShortLinkSet = chatModel.addressShortLinkDataSet(),
    canJoin = (chat.chatInfo as? ChatInfo.Group)?.groupInfo?.let(::groupEnabled) == true,
    joining = SgFold.joining.value == chat.id,
  )
}

/**
 * The lines below the open contact, uncovered from the top while the contact moves to the top of the list; the lines
 * themselves stand still under it. [rowHeight] is the height of the contact's row, [top] the list's padding above it.
 * A tap on the free area below the lines closes.
 */
@Composable
fun SimpleGoFoldPanel(chat: Chat, motion: SgFoldMotion, u: Dp, top: Dp, rowHeight: Dp, rowLeft: Float) {
  val layout = SgRowLayout(SgText.step.value)
  val shown by remember { derivedStateOf { motion.p.value >= 1f } }
  val first = remember { FocusRequester() }
  LaunchedEffect(shown) { if (shown && SgFold.open.value) runCatching { first.requestFocus() } }
  val follow = Modifier.graphicsLayer { translationY = motion.rowTop * (1f - motion.p.value) }
  Box(Modifier.fillMaxSize()) {
    if (SgFold.open.value) Box(
      Modifier
        .fillMaxSize()
        .padding(top = top + rowHeight)
        .then(follow)
        .clearAndSetSemantics { }
        .pointerInput(Unit) { detectTapGestures { SgFold.close() } }
    )
    Column(
      Modifier
        .padding(top = top + rowHeight, start = u * rowLeft, end = u * SimpleGoRowValues.MARGIN)
        .fillMaxWidth()
        .then(follow)
        .drawWithContent { clipRect(bottom = size.height * motion.p.value) { this@drawWithContent.drawContent() } }
        .onSizeChanged { motion.panelHeight = it.height }
        .verticalScroll(rememberScrollState())
        .semantics {
          isTraversalGroup = true
          paneTitle = chat.chatInfo.chatViewName
        }
    ) {
      FoldLines(chat, layout, u, first, enabled = shown && SgFold.open.value)
    }
  }
}

@Composable
private fun FoldLines(chat: Chat, layout: SgRowLayout, u: Dp, first: FocusRequester, enabled: Boolean) {
  val env = sgFoldEnv(chat)
  val lines = sgFoldLines(chat, env)
  val ask = SgFold.ask.value
  val name = chat.chatInfo.chatViewName
  val step = SgText.step.value
  val words = sgExactTextStyle(SgTextSize.PREVIEW.at(step).coerceAtMost(FoldValues.QUESTION_MAX), u, SimpleGo.TextSoft, lineHeight = 1.25f)
  if (ask == SgAsk.Ways || ask == SgAsk.OnlyChat || ask is SgAsk.Notify) {
    val notify = ask as? SgAsk.Notify
    val title = if (notify != null) MR.strings.sx_fold_q_notify else MR.strings.sx_fold_q_delete_name
    // TalkBack goes to the heading and reads it; deleting only the chat asks in its own line below
    val heading = remember { FocusRequester() }
    LaunchedEffect(notify != null) { if (ask != SgAsk.OnlyChat) runCatching { heading.requestFocus() } }
    FoldRow(layout, u, SimpleGoDesignIcons.FoldTrash, FoldValues.Red) {
      FoldQuestion(stringResource(title), name, words.copy(color = FoldValues.Red), Modifier.weight(1f).focusRequester(heading).focusable().semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (notify == null) {
      // Deleting only the chat asks once, in its own line
      if (ask == SgAsk.OnlyChat) {
        val line = SgFoldLine(SgFoldAct.DELETE_CONTACT, MR.strings.sx_fold_only_chat, SimpleGoDesignIcons.FoldClear)
        FoldAskRow(layout, u, line, stringResource(MR.strings.sx_fold_q_delete_chat), name, stringResource(MR.strings.delete_verb), words, Modifier.focusRequester(first).focusable(), enabled, cancel = { SgFold.ask.value = null }) {
          sgConfirm(chat, SgAsk.OnlyChat)
        }
      } else {
        FoldWay(layout, u, SimpleGoDesignIcons.FoldClear, MR.strings.sx_fold_only_chat, enabled, Modifier.focusRequester(first).focusable()) { SgFold.ask.value = sgDeleteWay(SgDeleteWay.ONLY_CHAT) }
      }
      FoldWay(layout, u, SimpleGoDesignIcons.Person, MR.strings.sx_fold_keep_chat, enabled) { SgFold.ask.value = sgDeleteWay(SgDeleteWay.CONTACT_KEEP_CHAT) }
      FoldWay(layout, u, SimpleGoDesignIcons.FoldTrash, MR.strings.sx_fold_contact_and_chat, enabled) { SgFold.ask.value = sgDeleteWay(SgDeleteWay.CONTACT_AND_CHAT) }
    } else {
      FoldWay(layout, u, SimpleGoDesignIcons.FoldRead, MR.strings.sx_fold_delete_notify, enabled, Modifier.focusRequester(first).focusable()) { sgDeleteNow(chat, notify.way, notify = true) }
      FoldWay(layout, u, SimpleGoDesignIcons.FoldMute, MR.strings.sx_fold_delete_silent, enabled) { sgDeleteNow(chat, notify.way, notify = false) }
    }
    FoldWay(layout, u, SimpleGoDesignIcons.Close, MR.strings.cancel_verb, enabled) { SgFold.ask.value = null }
    return
  }
  lines.forEachIndexed { i, line ->
    val asked = (ask as? SgAsk.Line)?.act == line.act
    val focus = if (i == 0) Modifier.focusRequester(first).focusable() else Modifier
    key(line.act) {
      if (asked) {
        val group = (chat.chatInfo as? ChatInfo.Group)?.groupInfo
        val (question, yes) = sgQuestion(line.act, forAll = group?.membership?.memberCurrent == true)
        FoldAskRow(layout, u, line, stringResource(question), name, stringResource(yes), words, focus, enabled, cancel = { SgFold.ask.value = null }) {
          sgConfirm(chat, ask ?: return@FoldAskRow)
        }
      } else {
        FoldWay(layout, u, line.icon, stringResource(line.label), line.red, line.on, enabled, focus) { sgRun(chat, line) }
      }
    }
  }
}

/** A line's frame: [icon] centred under the portrait, the rest starting under the name. */
@Composable
private fun FoldRow(layout: SgRowLayout, u: Dp, icon: SimpleGoIcon, iconColor: Color, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  Row(
    Modifier.fillMaxWidth().height(u * SgTextSize.FOLD_LINE.at(SgText.step.value)).then(modifier),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(Modifier.width(u * layout.textLeft).fillMaxHeight()) {
      SimpleGoIconView(
        icon, u * FoldValues.ICON, iconColor,
        Modifier.align(Alignment.CenterStart).padding(start = u * (SgRowLayout.PORTRAIT_LEFT + layout.portrait / 2 - FoldValues.ICON / 2))
      )
    }
    content()
  }
}

@Composable
private fun FoldWay(layout: SgRowLayout, u: Dp, icon: SimpleGoIcon, label: StringResource, enabled: Boolean, modifier: Modifier = Modifier, run: () -> Unit) =
  FoldWay(layout, u, icon, stringResource(label), red = false, on = false, enabled, modifier, run)

@Composable
private fun FoldWay(layout: SgRowLayout, u: Dp, icon: SimpleGoIcon, label: String, red: Boolean, on: Boolean, enabled: Boolean, modifier: Modifier = Modifier, run: () -> Unit) {
  val step = SgText.step.value
  val tap = if (enabled) Modifier.sgTap(null) { run() } else Modifier
  FoldRow(layout, u, icon, if (red) FoldValues.Red else if (on) SimpleGo.Gold else FoldValues.Icon, modifier.then(tap)) {
    SgFitText(label, Modifier.weight(1f), style = sgExactTextStyle(SgTextSize.PREVIEW.at(step), u, if (red) FoldValues.Red else SimpleGo.TextSoft, lineHeight = 1.25f))
  }
}

/** The question in the line of its action, with "Cancel" and the red word at the right, each as high as the line. */
@Composable
private fun FoldAskRow(
  layout: SgRowLayout, u: Dp, line: SgFoldLine, question: String, name: String, yes: String, words: TextStyle,
  focus: Modifier, enabled: Boolean, cancel: () -> Unit, confirm: () -> Unit,
) {
  val color = if (line.red) FoldValues.Red else SimpleGo.TextSoft
  // TalkBack goes to the question and reads it, then "Cancel" and the red word
  val asked = remember { FocusRequester() }
  LaunchedEffect(Unit) { runCatching { asked.requestFocus() } }
  FoldRow(layout, u, line.icon, if (line.red) FoldValues.Red else FoldValues.Icon) {
    FoldQuestion(question, name, words.copy(color = color), Modifier.weight(1f).focusRequester(asked).focusable().semantics { liveRegion = LiveRegionMode.Polite })
    FoldWord(u, stringResource(MR.strings.cancel_verb), words.copy(color = SimpleGo.Secondary), focus, enabled, cancel)
    FoldWord(u, yes, words.copy(color = SimpleGo.CloseRed, fontWeight = FontWeight.SemiBold), Modifier, enabled, confirm)
  }
}

@Composable
private fun FoldWord(u: Dp, text: String, style: TextStyle, modifier: Modifier, enabled: Boolean, run: () -> Unit) {
  Box(
    modifier.fillMaxHeight().then(if (enabled) Modifier.sgTap(null) { run() } else Modifier).padding(horizontal = u * FoldValues.WORD_PADDING),
    contentAlignment = Alignment.Center
  ) {
    Text(text, style = style, maxLines = 1, softWrap = false)
  }
}

/**
 * A question with a name in one line: it goes down in size to 75 % before the name is cut with three dots. [template]
 * holds "%s" where the name stands; a question without it is the whole [template].
 */
@Composable
private fun FoldQuestion(template: String, name: String, style: TextStyle, modifier: Modifier) {
  val parts = template.split("%s", limit = 2)
  if (parts.size == 1) {
    SgFitText(template, modifier, style = style)
    return
  }
  val measurer = rememberTextMeasurer()
  BoxWithConstraints(modifier) {
    val width = constraints.maxWidth
    val full = parts[0] + name + parts[1]
    val k = remember(full, width, style) {
      SgFit.size(1f) { k -> measurer.measure(full, style.copy(fontSize = style.fontSize * k), maxLines = 1, softWrap = false).size.width <= width }
    }
    val sized = style.copy(fontSize = style.fontSize * k)
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = full }) {
      if (parts[0].isNotEmpty()) Text(parts[0], style = sized, maxLines = 1, softWrap = false)
      Text(name, Modifier.weight(1f, fill = false), style = sized, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (parts[1].isNotEmpty()) Text(parts[1], style = sized, maxLines = 1, softWrap = false)
    }
  }
}

/** What a tap on a line does. The first three keep the contact open, what leads to a page closes it. */
private fun sgRun(chat: Chat, line: SgFoldLine) {
  val rhId = chat.remoteHostId
  val info = chat.chatInfo
  when (line.act) {
    SgFoldAct.FAVOURITE -> {
      val entry = SgFavourites.of(info) ?: return
      if (line.on) SgFavourites.remove(entry) else addToFavourites(entry)
    }
    SgFoldAct.READ ->
      if (chat.chatStats.unreadCount > 0 || chat.chatStats.unreadChat) {
        markChatRead(chat)
        ntfManager.cancelNotificationsForChat(chat.id)
      } else markChatUnread(chat, chatModel)
    SgFoldAct.MUTE -> {
      val (settings, mentions) = when (info) {
        is ChatInfo.Direct -> info.contact.chatSettings to false
        is ChatInfo.Group -> info.groupInfo.chatSettings to true
        else -> return
      }
      toggleNotifications(rhId, info, settings.enableNtfs.nextMode(mentions), chatModel)
    }
    SgFoldAct.INFO -> {
      SgFold.close()
      when (info) {
        is ChatInfo.Direct -> sgShowContactPage(rhId, info.contact.contactId)
        is ChatInfo.Group -> sgShowGroupPage(rhId, info.groupInfo)
        else -> {}
      }
    }
    SgFoldAct.CODE -> {
      val contact = (info as? ChatInfo.Direct)?.contact ?: return
      SgFold.close()
      sgShowSecurityCode(rhId, contact)
    }
    SgFoldAct.ACCEPT, SgFoldAct.ACCEPT_INCOGNITO -> {
      val incognito = line.act == SgFoldAct.ACCEPT_INCOGNITO
      val requestId = (info as? ChatInfo.ContactRequest)?.apiId ?: (info as? ChatInfo.Direct)?.contact?.contactRequestId
      if (requestId != null) acceptContactRequest(rhId, incognito, requestId, true, chatModel)
      else (info as? ChatInfo.Direct)?.contact?.let { acceptMemberContact(rhId, it.contactId) }
    }
    SgFoldAct.JOIN -> {
      val group = (info as? ChatInfo.Group)?.groupInfo ?: return
      joinInvitedGroup(rhId, group, chatModel) { busy -> SgFold.joining.value = if (busy) chat.id else null }
    }
    SgFoldAct.SET_NAME -> {
      val connection = (info as? ChatInfo.ContactConnection)?.contactConnection ?: return
      SgFold.close()
      setContactConnectionName(rhId, connection, chatModel)
    }
    SgFoldAct.DELETE_CONTACT -> {
      val contact = (info as? ChatInfo.Direct)?.contact ?: return
      SgFold.ask.value = sgDeleteStart(contact, info.chatDeleted)
    }
    else -> if (sgAsks(line.act)) SgFold.ask.value = SgAsk.Line(line.act)
  }
}

/** The red word of a question: does what was asked and closes the contact. */
private fun sgConfirm(chat: Chat, ask: SgAsk) {
  val rhId = chat.remoteHostId
  val info = chat.chatInfo
  if (ask == SgAsk.OnlyChat) return sgDeleteNow(chat, SgDeleteWay.ONLY_CHAT, notify = false)
  val act = (ask as? SgAsk.Line)?.act ?: return
  SgFold.close()
  when (act) {
    SgFoldAct.CLEAR -> chatModel.controller.clearChat(chat)
    SgFoldAct.REJECT -> {
      val requestId = (info as? ChatInfo.ContactRequest)?.apiId ?: (info as? ChatInfo.Direct)?.contact?.contactRequestId
      if (requestId != null) rejectContactRequest(rhId, requestId, chatModel)
      else (info as? ChatInfo.Direct)?.contact?.let { deleteMemberContact(rhId, it) }
    }
    SgFoldAct.DELETE_CONNECTION -> (info as? ChatInfo.ContactConnection)?.contactConnection?.let { c ->
      deleteContactConnection(rhId, c, chatModel) { chatModel.dismissConnReqView(c.id) }
    }
    SgFoldAct.ARCHIVE_REPORTS -> archiveAllReportsForMe(rhId, info.apiId)
    SgFoldAct.LEAVE -> (info as? ChatInfo.Group)?.groupInfo?.let { leaveGroupNow(rhId, it, chatModel) }
    SgFoldAct.DELETE_GROUP -> deleteGroupWithChat(chat, chatModel)
    // A contact that is not connected: nobody can be notified
    SgFoldAct.DELETE_CONTACT -> deleteContact(chat, chatModel, null, sgDeleteMode(SgDeleteWay.CONTACT_AND_CHAT, notify = false))
    else -> {}
  }
}

/** Deletes a contact the chosen way, with the function of the contact page, and says it where the way keeps something. */
private fun sgDeleteNow(chat: Chat, way: SgDeleteWay, notify: Boolean) {
  val name = chat.chatInfo.chatViewName
  val notice = when (way) {
    SgDeleteWay.ONLY_CHAT -> MR.strings.sx_fold_chat_deleted
    SgDeleteWay.CONTACT_KEEP_CHAT -> MR.strings.sx_fold_contact_deleted
    SgDeleteWay.CONTACT_AND_CHAT -> null
  }
  SgFold.close()
  deleteContact(chat, chatModel, notice?.let { { SgFold.notice.value = String.format(generalGetString(it), name) } }, sgDeleteMode(way, notify))
}
