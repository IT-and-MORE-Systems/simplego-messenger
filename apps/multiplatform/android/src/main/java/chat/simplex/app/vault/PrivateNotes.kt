package chat.simplex.app.vault

import chat.simplex.app.unlock.Roots
import chat.simplex.common.model.API
import chat.simplex.common.model.CC
import chat.simplex.common.model.CR
import chat.simplex.common.model.ChatController
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatType
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** The old private notes conversation of SimpleX, which the Vault shows as "Earlier notes". */
object PrivateNotes {
  /**
   * Deletes every private note of [root] with its files, by the core. False if the core does not run on [root]
   * or refused. The core is held from the start: should the root change meanwhile, the commands go to the core
   * of [root], which is closed then, and never to the other one. Not on the main thread.
   */
  fun clear(root: Int): Boolean = runBlocking {
    val ctrl = ChatController.getChatCtrl()
    if (ctrl == null || ctrl == -1L || Roots.current != root) return@runBlocking false
    val user = ChatController.apiGetActiveUser(null, ctrl) ?: return@runBlocking false
    val answer = ChatController.sendCmd(null, CC.ApiGetChats(user.userId), ctrl)
    val chats = ((answer as? API.Result)?.res as? CR.ApiChats)?.chats ?: return@runBlocking false
    chats.mapNotNull { it.chatInfo as? ChatInfo.Local }.forEach { notes ->
      val cleared = ((ChatController.sendCmd(null, CC.ApiClearChat(ChatType.Local, notes.apiId), ctrl) as? API.Result)?.res as? CR.ChatCleared)?.chatInfo
        ?: return@runBlocking false
      withContext(Dispatchers.Main) {
        if (Roots.current == root && chatModel.currentUser.value != null) {
          chatModel.chatsContext.clearChat(null, cleared)
          if (chatModel.draftChatId.value == cleared.id) {
            chatModel.draft.value = null
            chatModel.draftChatId.value = null
          }
        }
      }
    }
    true
  }
}
