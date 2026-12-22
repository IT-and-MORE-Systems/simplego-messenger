package chat.simplex.app.unlock

import chat.simplex.common.model.API
import chat.simplex.common.model.CC
import chat.simplex.common.model.CR
import chat.simplex.common.model.ChatController
import chat.simplex.common.model.ChatDeleteMode
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatType
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.views.remote.isPlainGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Runs a pending removal of the groups ([GroupsRemoval]) while the core runs on its root, in Standby too. It ends
 * with the core ([stop]: hard lock, a change of root) and starts again with the next opening of the root.
 */
object GroupsLeaving {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var job: Job? = null

  private const val FIRST_WAIT_MS = 2_000L
  private const val LONGEST_WAIT_MS = 30_000L

  /** Held by one pass over the groups, so that a new start never meets the one before it. */
  private val pass = Object()

  /** The core runs on [root] with [key]: what a removal left to do there goes on. */
  @Synchronized
  fun start(root: Int, key: String) {
    job?.cancel()
    val removal = GroupsRemoval(Roots.layout) { LockLog.i(it) }
    if (!removal.isPending(root, key)) return
    job = scope.launch {
      var wait = FIRST_WAIT_MS
      while (isActive) {
        if (synchronized(pass) { isActive && removal.proceed(root, key, RunningCore(root)) }) {
          withContext(Dispatchers.Main) { if (Roots.current == root) SgApps.removalFinished(SgApps.GROUPS) }
          return@launch
        }
        delay(wait)
        wait = (wait * 2).coerceAtMost(LONGEST_WAIT_MS)
      }
    }
  }

  @Synchronized
  fun stop() {
    job?.cancel()
    job = null
  }

  /**
   * The core that runs on [root]. It is held from the first call: should the root change meanwhile, the commands go
   * to the core of [root], which is closed then, and never to the other one.
   */
  private class RunningCore(private val root: Int) : GroupsCore {
    private val ctrl = ChatController.getChatCtrl()?.takeIf { it != -1L && Roots.current == root }

    private fun send(cmd: CC, log: Boolean = true): CR? {
      val c = ctrl ?: return null
      if (Roots.current != root || ChatController.getChatCtrl() != c || chatModel.chatRunning.value != true) return null
      return runBlocking { (ChatController.sendCmd(null, cmd, c, log = log) as? API.Result)?.res }
    }

    private val user: Long? by lazy { (send(CC.ShowActiveUser()) as? CR.ActiveUser)?.user?.userId }

    override fun groups(): List<LeavableGroup>? {
      val chats = (send(CC.ApiGetChats(user ?: return null)) as? CR.ApiChats)?.chats ?: return null
      return chats.mapNotNull { (it.chatInfo as? ChatInfo.Group)?.groupInfo }.filter { it.isPlainGroup }.map { g ->
        val member = g.membership.memberCurrentOrPending
        val members = if (member) (send(CC.ApiListMembers(g.groupId)) as? CR.GroupMembers)?.group?.members ?: return null else emptyList()
        LeavableGroup(g.groupId, member, tells = members.any { it.memberCurrentOrPending && it.activeConn != null })
      }
    }

    override fun connected(): Boolean {
      if (!chatModel.networkInfo.value.online || Roots.mutedNow()) return false
      return (send(CC.GetAgentSubsTotal(user ?: return false), log = false) as? CR.AgentSubsTotal)?.hasSession == true
    }

    override fun leave(id: Long): Boolean = send(CC.ApiLeaveGroup(id)) is CR.LeftMemberUser

    override fun delete(id: Long): Boolean {
      // Nothing is announced: this phone left the group before
      if (send(CC.ApiDeleteChat(ChatType.Group, id, ChatDeleteMode.Full(notify = false))) !is CR.GroupDeletedUser) return false
      runBlocking(Dispatchers.Main) {
        if (Roots.current == root && chatModel.currentUser.value != null) {
          val chatId = "#$id"
          chatModel.chatsContext.removeChat(null, chatId)
          if (chatModel.draftChatId.value == chatId) {
            chatModel.draft.value = null
            chatModel.draftChatId.value = null
          }
        }
      }
      return true
    }

    override fun undelivered(): Int? = countOf(send(CC.Console(UNDELIVERED), log = false))
  }

  /**
   * The core has no command that says whether the members have been told: its agent keeps a connection that is to be
   * deleted until its last message is at the relay, and this reads how many such messages there are.
   */
  private const val UNDELIVERED =
    "/sql agent SELECT COUNT(1) FROM snd_message_deliveries d JOIN connections c ON c.conn_id = d.conn_id WHERE c.deleted_at_wait_delivery IS NOT NULL AND d.failed = 0"

  private fun countOf(answer: CR?): Int? = countOf((answer as? CR.Response)?.json)

  /** The number in the core's answer to a query for one count (a row with the name, a row with the number), or null. */
  internal fun countOf(json: String?): Int? = try {
    // The core's CRSQLResult: only the first letter after CR becomes a small one
    val answer = json?.let { Json.parseToJsonElement(it).jsonObject }?.takeIf { it["type"]?.jsonPrimitive?.content == "sQLResult" }
    val rows = answer?.get("rows")?.jsonArray
    if (rows?.size == 2) rows[1].jsonPrimitive.content.toIntOrNull() else null
  } catch (e: Exception) {
    null
  }
}
