package chat.simplex.common.simplego.fold

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.*
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.ui.theme.SimpleGoDesignIcons
import chat.simplex.common.ui.theme.SimpleGoIcon
import chat.simplex.common.views.chat.ContactDeleteMode
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource

/** What a line below an open contact does; the order of the entries here is not the order on screen. */
enum class SgFoldAct {
  ACCEPT, ACCEPT_INCOGNITO, REJECT, SET_NAME, DELETE_CONNECTION, JOIN,
  FAVOURITE, READ, MUTE, INFO, CODE, ARCHIVE_REPORTS, CLEAR, LEAVE, DELETE_GROUP, DELETE_CONTACT,
}

/** One line: what it does, its words, its icon; [red] for what takes something away, [on] for what is on. */
data class SgFoldLine(
  val act: SgFoldAct,
  val label: StringResource,
  val icon: SimpleGoIcon,
  val red: Boolean = false,
  val on: Boolean = false,
)

/** What the lines depend on beside the conversation itself. */
data class SgFoldEnv(
  /** The favourites bar is on and can be changed. */
  val barOn: Boolean,
  /** The conversation is in the favourites bar. */
  val inBar: Boolean,
  /** The own address has no short link yet: a request can be accepted incognito. */
  val addressShortLinkSet: Boolean,
  /** An invitation to this kind of group can be accepted ([chat.simplex.common.views.remote.groupEnabled]). */
  val canJoin: Boolean = false,
  /** The invitation is being accepted right now. */
  val joining: Boolean = false,
)

/**
 * The lines of a conversation, in their order (briefing B35e, section 3): every entry that the menus of the row
 * offered, with the same conditions, and the info page and the security code of a contact. A conversation that
 * cannot be read has none.
 */
fun sgFoldLines(chat: Chat, env: SgFoldEnv): List<SgFoldLine> = when (val info = chat.chatInfo) {
  is ChatInfo.Direct -> contactLines(chat, info.contact, env)
  is ChatInfo.ContactRequest -> requestLines(env)
  is ChatInfo.ContactConnection -> listOf(
    SgFoldLine(SgFoldAct.SET_NAME, MR.strings.set_contact_name, SimpleGoDesignIcons.FoldName),
    SgFoldLine(SgFoldAct.DELETE_CONNECTION, MR.strings.sx_fold_delete_connection, SimpleGoDesignIcons.FoldTrash, red = true),
  )
  is ChatInfo.Group -> groupLines(chat, info.groupInfo, env)
  else -> emptyList()
}

private fun requestLines(env: SgFoldEnv): List<SgFoldLine> = buildList {
  add(SgFoldLine(SgFoldAct.ACCEPT, MR.strings.accept_contact_button, SimpleGoDesignIcons.Check))
  if (!env.addressShortLinkSet) add(SgFoldLine(SgFoldAct.ACCEPT_INCOGNITO, MR.strings.accept_contact_incognito_button, SimpleGoDesignIcons.Incognito))
  add(SgFoldLine(SgFoldAct.REJECT, MR.strings.reject_contact_button, SimpleGoDesignIcons.Close, red = true))
}

private fun hasUnread(chat: Chat): Boolean = chat.chatStats.unreadCount > 0 || chat.chatStats.unreadChat

private fun readLine(chat: Chat) = SgFoldLine(SgFoldAct.READ, if (hasUnread(chat)) MR.strings.sx_fold_mark_read else MR.strings.sx_fold_mark_unread, SimpleGoDesignIcons.FoldRead)

private fun favouriteLine(env: SgFoldEnv) =
  SgFoldLine(SgFoldAct.FAVOURITE, if (env.inBar) MR.strings.sx_fav_remove else MR.strings.sx_fav_add, if (env.inBar) SimpleGoDesignIcons.FoldStarOn else SimpleGoDesignIcons.FoldStar, on = env.inBar)

/** The label is the step the line takes, as in the menus of upstream: all, only mentions (groups), none. */
private fun muteLine(chat: Chat, settings: ChatSettings, mentions: Boolean): SgFoldLine {
  val next = settings.enableNtfs.nextMode(mentions)
  return SgFoldLine(SgFoldAct.MUTE, next.text(chat.chatInfo.hasMentions), SimpleGoDesignIcons.FoldMute, on = settings.enableNtfs != MsgFilter.All)
}

private fun contactLines(chat: Chat, contact: Contact, env: SgFoldEnv): List<SgFoldLine> {
  val delete = SgFoldLine(SgFoldAct.DELETE_CONTACT, MR.strings.sx_fold_delete_contact, SimpleGoDesignIcons.FoldTrash, red = true)
  if (contact.nextAcceptContactRequest) {
    val invitation = contact.groupDirectInv
    return when {
      contact.contactRequestId != null -> requestLines(env)
      invitation != null && !invitation.memberRemoved -> listOf(
        SgFoldLine(SgFoldAct.ACCEPT, MR.strings.accept_contact_button, SimpleGoDesignIcons.Check),
        SgFoldLine(SgFoldAct.REJECT, MR.strings.reject_contact_button, SimpleGoDesignIcons.Close, red = true),
      )
      else -> listOf(delete)
    }
  }
  val connected = contact.activeConn != null
  return buildList {
    if (connected && env.barOn && SgFavourites.of(chat.chatInfo) != null) add(favouriteLine(env))
    if (connected) {
      add(readLine(chat))
      add(muteLine(chat, contact.chatSettings, mentions = false))
    }
    add(SgFoldLine(SgFoldAct.INFO, MR.strings.sx_chat_contact_info, SimpleGoDesignIcons.FoldInfo))
    if (connected) {
      add(SgFoldLine(SgFoldAct.CODE, MR.strings.verify_security_code, SimpleGoDesignIcons.FoldShield))
      add(SgFoldLine(SgFoldAct.CLEAR, MR.strings.sx_fold_clear_history, SimpleGoDesignIcons.FoldClear))
    }
    add(delete)
  }
}

private fun groupLines(chat: Chat, group: GroupInfo, env: SgFoldEnv): List<SgFoldLine> {
  val me = group.membership
  val leave = SgFoldLine(
    SgFoldAct.LEAVE,
    when {
      group.useRelays -> MR.strings.button_leave_channel
      group.businessChat != null -> MR.strings.button_leave_chat
      else -> MR.strings.button_leave_group
    },
    SimpleGoDesignIcons.FoldTrash, red = true
  )
  val delete = SgFoldLine(SgFoldAct.DELETE_GROUP, MR.strings.button_delete_group, SimpleGoDesignIcons.FoldTrash, red = true)
  val canLeave = me.memberCurrentOrPending && !(group.useRelays && group.isOwner)
  return buildList {
    when (me.memberStatus) {
      GroupMemberStatus.MemInvited -> {
        if (env.canJoin && !env.joining) add(SgFoldLine(SgFoldAct.JOIN, if (chat.chatInfo.incognito) MR.strings.join_group_incognito_button else MR.strings.join_group_button, SimpleGoDesignIcons.Check))
        if (group.canDelete) add(delete)
      }
      GroupMemberStatus.MemAccepted -> {
        if (canLeave) add(leave)
        if (group.canDelete) add(delete)
      }
      else -> {
        if (env.barOn && SgFavourites.of(chat.chatInfo) != null) add(favouriteLine(env))
        add(readLine(chat))
        add(muteLine(chat, group.chatSettings, mentions = true))
        add(SgFoldLine(
          SgFoldAct.INFO,
          when {
            group.useRelays -> MR.strings.sx_fold_channel_info
            group.businessChat != null -> MR.strings.sx_fold_chat_info
            else -> MR.strings.sx_fold_group_info
          },
          SimpleGoDesignIcons.FoldInfo
        ))
        if (chat.chatStats.reportsCount > 0 && me.memberRole >= GroupMemberRole.Moderator) add(SgFoldLine(SgFoldAct.ARCHIVE_REPORTS, MR.strings.archive_reports, SimpleGoDesignIcons.Archive))
        add(SgFoldLine(SgFoldAct.CLEAR, MR.strings.sx_fold_clear_history, SimpleGoDesignIcons.FoldClear))
        if (canLeave) add(leave)
        if (group.canDelete) add(delete)
      }
    }
  }
}

/** The question of a line and its red word; [forAll] for a group that is deleted for all its members. "%s" is the name. */
fun sgQuestion(act: SgFoldAct, forAll: Boolean): Pair<StringResource, StringResource> = when (act) {
  SgFoldAct.CLEAR -> MR.strings.sx_fold_q_clear to MR.strings.sx_fold_clear
  SgFoldAct.REJECT -> MR.strings.sx_fold_q_reject to MR.strings.reject_contact_button
  SgFoldAct.DELETE_CONNECTION -> MR.strings.sx_fold_q_delete to MR.strings.delete_verb
  SgFoldAct.ARCHIVE_REPORTS -> MR.strings.sx_fold_q_archive to MR.strings.sx_fold_archive
  SgFoldAct.LEAVE -> MR.strings.sx_fold_q_leave to MR.strings.leave_group_button
  SgFoldAct.DELETE_GROUP -> (if (forAll) MR.strings.sx_fold_q_delete_all else MR.strings.sx_fold_q_delete) to MR.strings.delete_verb
  else -> MR.strings.sx_fold_q_delete_name to MR.strings.delete_verb
}

/** True for a line that asks before it does anything. */
fun sgAsks(act: SgFoldAct): Boolean = act in setOf(
  SgFoldAct.CLEAR, SgFoldAct.REJECT, SgFoldAct.DELETE_CONNECTION, SgFoldAct.ARCHIVE_REPORTS, SgFoldAct.LEAVE, SgFoldAct.DELETE_GROUP,
)

/** The ways of deleting a contact, as the dialogs of the contact page offer them. */
enum class SgDeleteWay { ONLY_CHAT, CONTACT_KEEP_CHAT, CONTACT_AND_CHAT }

/** The question that stands in place of a line, or in place of all of them. */
sealed class SgAsk {
  /** In the line of [act] itself. */
  data class Line(val act: SgFoldAct): SgAsk()
  /** "Delete <name>?": the three ways and Cancel take the place of the lines. */
  object Ways: SgAsk()
  /** "Delete chat?" in the line of the way that deletes only the chat. */
  object OnlyChat: SgAsk()
  /** "Notify <name>?" for the chosen way. */
  data class Notify(val way: SgDeleteWay): SgAsk()
}

/** What the line "Delete contact" asks, by the state of the contact, as the dialogs of the contact page decide it. */
fun sgDeleteStart(contact: Contact, chatDeleted: Boolean): SgAsk = when {
  contact.sndReady && contact.active && !chatDeleted -> SgAsk.Ways
  // The chat was deleted before: only the question of notifying is left
  contact.sndReady && contact.active -> SgAsk.Notify(SgDeleteWay.CONTACT_AND_CHAT)
  // Nobody can be notified
  else -> SgAsk.Line(SgFoldAct.DELETE_CONTACT)
}

/** The question that follows a chosen way. */
fun sgDeleteWay(way: SgDeleteWay): SgAsk = if (way == SgDeleteWay.ONLY_CHAT) SgAsk.OnlyChat else SgAsk.Notify(way)

/** What each way deletes. [notify] tells the other side; deleting only the chat tells nobody. */
fun sgDeleteMode(way: SgDeleteWay, notify: Boolean): ChatDeleteMode = when (way) {
  SgDeleteWay.ONLY_CHAT -> ChatDeleteMode.Messages()
  SgDeleteWay.CONTACT_KEEP_CHAT -> ContactDeleteMode.Entity().toChatDeleteMode(notify)
  SgDeleteWay.CONTACT_AND_CHAT -> ContactDeleteMode.Full().toChatDeleteMode(notify)
}

/** The conversation whose arrow was used, with its chat profile, so that another profile never inherits it. */
data class SgFoldTarget(val rhId: Long?, val chatId: String, val userId: Long?)

/**
 * The open contact (briefing B35e, section 2): only one at a time. In memory only; a lock and another chat
 * profile drop it. The list draws the movement, GO and Back close it.
 */
object SgFold {
  val target = mutableStateOf<SgFoldTarget?>(null)
  /** True while it opens or is open, false on the way back. */
  val open = mutableStateOf(false)
  /** The question that is being asked, or null for the lines. */
  val ask = mutableStateOf<SgAsk?>(null)
  /** The order of the list while a contact is open: new messages and new contacts do not move it. */
  val order = mutableStateOf<List<Pair<Long?, String>>>(emptyList())
  /** The conversation whose invitation is being accepted from its line. */
  val joining = mutableStateOf<String?>(null)
  /** A short notice for the main screen. */
  val notice = mutableStateOf<String?>(null)

  /**
   * The conversation whose info page was opened from a row without opening it: the pages of a group work on the
   * open conversation, and take this one in its place ([pageChatId]).
   */
  val infoPageChatId = mutableStateOf<String?>(null)
  /** A page of the info page opened the conversation: it closes with the pages, so that Back leads to the list. */
  var openedForPage = false
  /** "Search" on an info page opened from a row: the conversation opens with its search. */
  var searchOnOpen: String? = null

  fun pageChatId(open: String?): String? = open ?: infoPageChatId.value

  /** The open contact is this one and it is open or on its way there. */
  fun isOpen(t: SgFoldTarget): Boolean = open.value && target.value == t

  /**
   * The arrow of a row: opens it, or turns the movement round from where it is. While one is open or on its way
   * back, the arrow of another row does nothing.
   */
  fun arrow(t: SgFoldTarget, rows: List<Pair<Long?, String>>) {
    val now = target.value
    if (now == null) {
      target.value = t
      order.value = rows
      ask.value = null
      joining.value = null
      open.value = true
    } else if (now == t) {
      if (open.value) close() else open.value = true
    }
  }

  /** Back to the closed row, with the movement. Every question is dropped. */
  fun close() {
    if (target.value == null) return
    open.value = false
    ask.value = null
  }

  /** The movement back has ended. */
  fun closed() {
    if (!open.value) drop()
  }

  /** Closed at once, without movement: the conversation is gone, the view changed, or a lock. */
  fun drop() {
    target.value = null
    open.value = false
    ask.value = null
    order.value = emptyList()
    joining.value = null
  }

  /** Closes at once when the open conversation is gone or belongs to another chat profile. */
  fun check(userId: Long?, present: (SgFoldTarget) -> Boolean) {
    val t = target.value ?: return
    if (t.userId != userId || !present(t)) drop()
  }

  /** After a lock nothing is left of it. */
  fun forget() {
    drop()
    notice.value = null
    infoPageChatId.value = null
    openedForPage = false
    searchOnOpen = null
  }
}
