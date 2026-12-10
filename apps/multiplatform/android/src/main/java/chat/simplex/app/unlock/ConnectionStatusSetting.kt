package chat.simplex.app.unlock

/**
 * The setting "Connection status" of B28 for the open root: kept in that root's sealed record
 * ([RootState.statusBarOff]), so each root has its own value, written the same way in both roots, and
 * nothing outside the record says which root is which. While locked it reads as on and cannot be set.
 */
class ConnectionStatusSetting(
  private val roots: ProfileRoots,
  /** The open session, null while locked. */
  private val session: () -> OpenRoot?,
) {
  fun isOn(): Boolean = synchronized(roots) {
    val s = session() ?: return true
    roots.readState(s.index, s.databaseKey)?.statusBarOff != true
  }

  /** True if the value was stored in the open root's record. */
  fun set(on: Boolean): Boolean = synchronized(roots) {
    val s = session() ?: return false
    val state = roots.readState(s.index, s.databaseKey) ?: RootState()
    roots.writeState(s.index, s.databaseKey, state.copy(statusBarOff = !on))
    true
  }
}
