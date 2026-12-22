package chat.simplex.app.unlock

/**
 * A group of the open root as its removal sees it. [member]: this phone still belongs to it; [tells]: there is
 * another member with a connection, who has to hear that this phone leaves.
 */
data class LeavableGroup(val id: Long, val member: Boolean, val tells: Boolean)

/** What the removal of the groups needs from the core of one root. Every call answers for that root only. */
interface GroupsCore {
  /** The groups of the root, without channels and business chats; null if the core does not run on it. */
  fun groups(): List<LeavableGroup>?

  /** The phone reaches the relays. */
  fun connected(): Boolean

  /** This phone left the group, stored, and the message to the members is in the core's queue. */
  fun leave(id: Long): Boolean

  /** The group is gone from this phone with everything in it. */
  fun delete(id: Long): Boolean

  /** How many messages of connections that wait for their deletion are not at a relay yet; null if unknown. */
  fun undelivered(): Int?
}

/**
 * "Remove" of the Groups App (B35b, addendum 2): this phone leaves every group of one root and deletes it. The
 * removal is part of the root's sealed record ([RootState.groupsLeave]), set in the write that removes the App
 * and cleared only when no group is left and every member can hear of it; so one that was cut short, by a lock, a
 * restart or a missing network, goes on at the next opening of the root. Every step can run again.
 *
 * The order matters. The core keeps the message about leaving and sends it again after a restart, but for two days
 * only: a group whose members have to hear of it is therefore left only while the phone is connected. And a group
 * is deleted only once this phone has left it: deleting a group this phone still owns ends it for all its members.
 */
class GroupsRemoval(private val roots: ProfileRoots, private val log: (String) -> Unit = { }) {
  fun isPending(root: Int, key: String): Boolean = synchronized(roots) { roots.readState(root, key)?.groupsLeave == true }

  /** Goes as far as possible in [root], whose core is [core]; true if nothing is pending afterwards. */
  fun proceed(root: Int, key: String, core: GroupsCore): Boolean {
    if (!isPending(root, key)) return true
    return try {
      val groups = core.groups() ?: return false
      // One group that cannot be left now does not hold up the others
      val left = groups.count { !remove(it, core) }
      if (left > 0 || core.undelivered() != 0) return false
      synchronized(roots) {
        val state = roots.readState(root, key) ?: return false
        roots.writeState(root, key, state.copy(groupsLeave = false))
      }
      log("groups: removed")
      true
    } catch (e: Exception) {
      log("groups: the removal was not finished: ${e.javaClass.simpleName}")
      false
    }
  }

  private fun remove(g: LeavableGroup, core: GroupsCore): Boolean {
    if (g.member) {
      if (g.tells && !core.connected()) return false
      if (!core.leave(g.id)) return false
    }
    return core.delete(g.id)
  }
}
