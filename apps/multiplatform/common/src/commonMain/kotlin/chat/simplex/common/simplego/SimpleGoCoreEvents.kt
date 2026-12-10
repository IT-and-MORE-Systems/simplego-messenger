package chat.simplex.common.simplego

import chat.simplex.common.model.AChatItem

/**
 * Events of the core that upstream's app does not handle but SimpleGo needs. The core's receiver calls
 * them on its own thread; a listener must not block.
 *
 * [onAgentUserDeleted]: the agent finished deleting a user that was deleted with its server queues
 * (agent event DEL_USER, core event CEvtAgentUserDeleted). The agent sends it only once every
 * connection of that user is gone: each queue deleted on its server, or given up after a permanent
 * error or too many temporary ones. Android's erase of the messenger waits for it.
 */
object SimpleGoCoreEvents {
  @Volatile
  var onAgentUserDeleted: ((Long) -> Unit)? = null

  /**
   * A received file is complete on this device (core event rcvFileComplete, of the app's own core, not
   * of a remote host): the chat item with its file. The Android Vault files a copy of it; the desktop
   * sets no listener. Called on the core's receiver thread: the listener hands the work on and returns.
   */
  @Volatile
  var onRcvFileComplete: ((AChatItem) -> Unit)? = null

  fun agentUserDeleted(agentUserId: Long) {
    onAgentUserDeleted?.invoke(agentUserId)
  }

  fun rcvFileComplete(item: AChatItem) {
    try {
      onRcvFileComplete?.invoke(item)
    } catch (e: Throwable) {
      // A listener never breaks the chat
    }
  }
}
