package chat.simplex.app.unlock

import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord

/**
 * B35: which Apps the user switched off or removed, per profile root in the root's sealed record
 * ([RootState.groupsApp], [RootState.vaultApp]), never in plain preferences. Only the state is stored; the data
 * of an App stays where it is while it is off. A removal is written together with the order to delete what the App
 * holds, the Vault's files ([RootState.vaultWipe]) or the groups ([RootState.groupsLeave]), and the App is not
 * switched on again before that is done.
 * [session] is null while locked.
 */
class AppSettings(private val roots: ProfileRoots, private val session: () -> OpenRoot?) {
  /** The states and the order the user chose in the open root; null while locked. */
  fun record(): SgAppsRecord? = session()?.let { recordOf(roots, it.index, it.databaseKey) }

  /** True if [order] (App ids) was stored in the open root. */
  fun setOrder(order: List<String>): Boolean = synchronized(roots) {
    val s = session() ?: return false
    val before = roots.readState(s.index, s.databaseKey) ?: RootState()
    roots.writeState(s.index, s.databaseKey, before.copy(appOrder = order.mapNotNull { ORDER_CODES[it] }))
    true
  }

  /** True if [state] of the App [id] was stored in the open root. An App that cannot be switched is refused. */
  fun set(id: String, state: SgAppState): Boolean = synchronized(roots) {
    val s = session() ?: return false
    val code = when (state) {
      SgAppState.ACTIVE -> RootState.APP_ACTIVE
      SgAppState.INSTALLED -> RootState.APP_OFF
      SgAppState.ABSENT -> RootState.APP_REMOVED
      SgAppState.REQUIRED -> return false
    }
    val before = roots.readState(s.index, s.databaseKey) ?: RootState()
    val after = when (id) {
      SgApps.GROUPS -> {
        if (state != SgAppState.ABSENT && before.groupsLeave) return false
        before.copy(groupsApp = code, groupsLeave = before.groupsLeave || state == SgAppState.ABSENT)
      }
      SgApps.VAULT -> {
        if (state != SgAppState.ABSENT && before.vaultWipe) return false
        before.copy(vaultApp = code, vaultWipe = before.vaultWipe || state == SgAppState.ABSENT)
      }
      else -> return false
    }
    roots.writeState(s.index, s.databaseKey, after)
    true
  }

  /** The bytes of the open root's Vault, the one App whose data lies apart from the conversations. */
  fun storage(id: String): Long? = synchronized(roots) {
    val s = session() ?: return null
    if (id != SgApps.VAULT) return null
    roots.vaultDir(s.index).walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }

  companion object {
    /** The Apps in the order of the record; a code is never given to another App. */
    private val ORDER_CODES = mapOf(SgApps.GROUPS to 1, SgApps.VAULT to 2, SgApps.CHANNELS to 3, SgApps.INCOGNITO to 4, SgApps.TOR to 5, SgApps.SPACES to 6)

    /** What root [index] says about the Apps, read with its database [key] (the core's key, also in Standby). */
    fun recordOf(roots: ProfileRoots, index: Int, key: String): SgAppsRecord = synchronized(roots) {
      val state = roots.readState(index, key) ?: RootState()
      SgAppsRecord(
        mapOf(SgApps.GROUPS to stateOf(state.groupsApp), SgApps.VAULT to stateOf(state.vaultApp)),
        state.appOrder.mapNotNull { code -> ORDER_CODES.entries.firstOrNull { it.value == code }?.key },
        if (state.groupsLeave) setOf(SgApps.GROUPS) else emptySet(),
      )
    }

    private fun stateOf(code: Int): SgAppState = when (code) {
      RootState.APP_OFF -> SgAppState.INSTALLED
      RootState.APP_REMOVED -> SgAppState.ABSENT
      else -> SgAppState.ACTIVE
    }
  }
}
