package chat.simplex.app.unlock

import chat.simplex.common.simplego.dock.QuickFunctions

/**
 * B36: what the automatic lock does (leaving the app, the screen turning off, "Lock now"): Standby or
 * Deactivated, per profile root in the root's sealed record ([RootState.autoLock]). It does not read GO's
 * double tap. 0 means that nothing was taken over yet: a lock then behaves as before B36 and follows the
 * double tap, until the next unlock carries that choice over. An unknown code, and a record that cannot be
 * read, count as Standby. Hard mode stays above it: every lock is Deactivated then ([HardLock]).
 */
object AutoLock {
  const val NOT_TAKEN = 0
  const val STANDBY = 1
  const val DEACTIVATED = 2

  /** Whether a lock with the stored [code] (null: not readable) is Deactivated. [doubleTap] counts only for [NOT_TAKEN]. */
  fun deactivates(code: Int?, doubleTap: String?, hardMode: Boolean = false): Boolean = hardMode || when (code) {
    DEACTIVATED -> true
    NOT_TAKEN -> doubleTap == QuickFunctions.DEACTIVATE
    else -> false
  }

  /** What an existing choice of the double tap is carried over as. */
  fun takenFrom(doubleTap: String?): Int = if (doubleTap == QuickFunctions.DEACTIVATE) DEACTIVATED else STANDBY
}

/** The stored value of the open root. [session] is null while locked. */
class AutoLockSetting(private val roots: ProfileRoots, private val session: () -> OpenRoot?) {
  /**
   * The stored code, or null while locked or if the record cannot be read. It does not wait for the other
   * settings of the root (the record is replaced atomically), and it never throws: a lock never waits for it
   * and never fails because of it.
   */
  fun code(): Int? = try {
    session()?.let { roots.readState(it.index, it.databaseKey)?.autoLock }
  } catch (e: Exception) {
    LockLog.i("auto lock: not read: ${e.javaClass.simpleName}")
    null
  }

  /** True if the choice was stored in the open root's record. */
  fun set(deactivated: Boolean): Boolean = synchronized(roots) {
    val s = session() ?: return false
    val state = roots.readState(s.index, s.databaseKey) ?: RootState()
    roots.writeState(s.index, s.databaseKey, state.copy(autoLock = if (deactivated) AutoLock.DEACTIVATED else AutoLock.STANDBY))
    true
  }

  /** At an unlock: once, what a lock does until now becomes the value. A record that cannot be read is left alone. */
  fun takeOver(doubleTap: String?): Unit = synchronized(roots) {
    val s = session() ?: return
    val state = roots.readState(s.index, s.databaseKey) ?: return
    if (state.autoLock != AutoLock.NOT_TAKEN) return
    roots.writeState(s.index, s.databaseKey, state.copy(autoLock = AutoLock.takenFrom(doubleTap)))
  }
}
