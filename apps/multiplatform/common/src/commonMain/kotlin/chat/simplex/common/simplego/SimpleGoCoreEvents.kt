package chat.simplex.common.simplego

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

  fun agentUserDeleted(agentUserId: Long) {
    onAgentUserDeleted?.invoke(agentUserId)
  }
}
