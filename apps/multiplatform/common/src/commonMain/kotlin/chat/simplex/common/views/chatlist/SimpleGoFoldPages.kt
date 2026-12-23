package chat.simplex.common.views.chatlist

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.fold.SgFold
import chat.simplex.common.views.chat.ChatInfoView
import chat.simplex.common.views.chat.group.GroupChatInfoView
import chat.simplex.common.views.chat.showContactVerifyCode
import chat.simplex.common.views.helpers.ModalManager
import chat.simplex.common.views.helpers.ModalView
import chat.simplex.common.views.helpers.withBGApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * SimpleGo (B35e): the pages of a conversation opened from its row. They are loaded as the conversation loads them,
 * without opening it, so that Back leads to the list. While one is up, [SgFold.infoPageChatId] stands for the open
 * conversation on the pages of a group.
 */

fun sgShowContactPage(rhId: Long?, contactId: Long) {
  withBGApi {
    val info = chatModel.controller.apiContactInfo(rhId, contactId)
    val code = chatModel.controller.apiGetContactCode(rhId, contactId)?.second
    val id = "@$contactId"
    withContext(Dispatchers.Main) {
      SgFold.infoPageChatId.value = id
      ModalManager.end.showCustomModal { close ->
        ModalView(close, cardScreen = true) {
          val chat = remember { derivedStateOf { chatModel.chats.value.firstOrNull { it.id == id && it.remoteHostId == rhId } } }.value
          val cInfo = chat?.chatInfo
          if (cInfo is ChatInfo.Direct) {
            ChatInfoView(chatModel.chatsContext, chatModel, cInfo.contact, info?.first, info?.second, cInfo.localAlias, code, close) { sgOpenWithSearch(rhId, ChatType.Direct, contactId) }
          } else {
            LaunchedEffect(Unit) { close() }
          }
        }
      }
    }
  }
}

fun sgShowGroupPage(rhId: Long?, groupInfo: GroupInfo) {
  withBGApi {
    withContext(Dispatchers.Main) {
      SgFold.infoPageChatId.value = groupInfo.id
      sgClearGroupMembers()
    }
    setGroupMembers(rhId, groupInfo, chatModel)
    val link = chatModel.controller.apiGetGroupLink(rhId, groupInfo.groupId)
    withContext(Dispatchers.Main) {
      val selected = mutableStateOf<Set<Long>?>(null)
      ModalManager.end.showCustomModal { close ->
        val appBar = remember { mutableStateOf(null as @Composable (BoxScope.() -> Unit)?) }
        val scrollToItemId = remember { mutableStateOf<Long?>(null) }
        var groupLink by remember { mutableStateOf(link) }
        ModalView(close, cardScreen = true, appBar = appBar.value) {
          if (chatModel.chats.value.any { it.id == groupInfo.id && it.remoteHostId == rhId }) {
            GroupChatInfoView(chatModel.chatsContext, rhId, groupInfo.id, groupLink, true, selected, appBar, scrollToItemId, { groupLink = it }, close) {
              sgOpenWithSearch(rhId, ChatType.Group, groupInfo.groupId)
            }
          } else {
            LaunchedEffect(Unit) { close() }
          }
        }
      }
    }
  }
}

/** The page with the security code of a contact, loaded without opening the conversation. */
fun sgShowSecurityCode(rhId: Long?, contact: Contact) {
  withBGApi {
    val code = chatModel.controller.apiGetContactCode(rhId, contact.contactId)?.second
    withContext(Dispatchers.Main) { showContactVerifyCode(rhId, contact, code) }
  }
}

/** "Search" on a page opened from a row: the conversation opens with its search. */
private fun sgOpenWithSearch(rhId: Long?, type: ChatType, apiId: Long) {
  withBGApi {
    SgFold.searchOnOpen = type.type + apiId
    ModalManager.end.closeModals()
    openChat(secondaryChatsCtx = null, rhId, type, apiId)
  }
}

/**
 * A page of a group that is itself a conversation (the reports, a support chat) needs the group's conversation
 * open behind it. It opens when the user takes such a page, and closes again with the pages.
 */
suspend fun sgOpenConversationForPage(rhId: Long?, chatInfo: ChatInfo) {
  if (SgFold.infoPageChatId.value != chatInfo.id || chatModel.chatId.value != null) return
  SgFold.openedForPage = true
  openChat(secondaryChatsCtx = null, rhId, ChatType.Group, chatInfo.apiId)
}

/** No page is up any more: the group whose info page was open is left as a closed conversation leaves it. */
fun sgInfoPagesClosed() {
  val id = SgFold.infoPageChatId.value ?: return
  if (SgFold.openedForPage && chatModel.chatId.value == id) chatModel.chatId.value = null
  SgFold.openedForPage = false
  SgFold.infoPageChatId.value = null
  if (chatModel.chatId.value == null) sgClearGroupMembers()
}

private fun sgClearGroupMembers() {
  chatModel.groupMembers.value = emptyList()
  chatModel.groupMembersIndexes.value = emptyMap()
  chatModel.membersLoaded.value = false
}
