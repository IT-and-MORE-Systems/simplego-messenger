package chat.simplex.app.unlock

import chat.simplex.common.simplego.dock.DockAssignment
import chat.simplex.common.simplego.dock.DockPackages

/**
 * B34: what the Dock keeps per profile root, never in plain preferences: its assignment (the slots, GO's
 * double tap, the slot each handle shows and the calculator's hint) in the root's sealed Dock file
 * ([ProfileRoots.readDock]), and Mute in the root's sealed record ([RootState.muted]). Both roots write
 * the same sizes, so nothing outside the sealed files tells them apart. [session] is null while locked.
 */
class DockSettings(private val roots: ProfileRoots, private val session: () -> OpenRoot?) {
  /** The open root's assignment, the default package where none is stored; null while locked. */
  fun assignment(): DockAssignment? = synchronized(roots) {
    val s = session() ?: return null
    assignmentOf(roots, s.index, s.databaseKey)
  }

  /** True if [assignment] was stored in the open root. */
  fun setAssignment(assignment: DockAssignment): Boolean = synchronized(roots) {
    val s = session() ?: return false
    roots.writeDock(s.index, s.databaseKey, assignment.encode())
    true
  }

  /** Mute of the open root; null while locked. */
  fun muted(): Boolean? = synchronized(roots) {
    val s = session() ?: return null
    mutedOf(roots, s.index, s.databaseKey)
  }

  /** True if Mute was stored in the open root's record. */
  fun setMuted(on: Boolean): Boolean = synchronized(roots) {
    val s = session() ?: return false
    val state = roots.readState(s.index, s.databaseKey) ?: RootState()
    roots.writeState(s.index, s.databaseKey, state.copy(muted = on))
    true
  }

  companion object {
    /** The assignment of root [index] with its database [key] (the core's key, also in Standby). */
    fun assignmentOf(roots: ProfileRoots, index: Int, key: String): DockAssignment = synchronized(roots) {
      val text = roots.readDock(index, key)
      val assignment = DockAssignment.decode(text) ?: return@synchronized DockPackages.default
      // An assignment stored in the form before format 14.15 or with an old name of a function is stored again
      if (DockAssignment.isOutdated(text)) roots.writeDock(index, key, assignment.encode())
      assignment
    }

    /** Mute of root [index] with its database [key]; a record the key does not open is not muted. */
    fun mutedOf(roots: ProfileRoots, index: Int, key: String): Boolean =
      synchronized(roots) { roots.readState(index, key)?.muted == true }
  }
}
