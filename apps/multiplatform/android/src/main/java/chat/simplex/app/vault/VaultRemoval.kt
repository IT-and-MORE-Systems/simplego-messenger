package chat.simplex.app.vault

import chat.simplex.app.unlock.ProfileRoots
import chat.simplex.app.unlock.RootState
import java.security.SecureRandom

/**
 * "Remove" of the Vault App (B35b): everything the Vault of one root holds is deleted, the old private notes that
 * its Notes show included. The removal is part of the root's sealed record ([RootState.vaultWipe]), set in the
 * write that removes the App and cleared only when nothing is left; so a removal that was cut short is finished
 * at the next opening of the root, before its Vault can open. Every step can run again. Only the root it is
 * called with is touched.
 *
 * [wipeFiles] empties the Vault folder of a root, [clearNotes] deletes the private notes of that root in the
 * core; it returns false if that was not possible.
 */
class VaultRemoval(
  private val roots: ProfileRoots,
  private val clearNotes: (Int) -> Boolean,
  private val log: (String) -> Unit = { },
  private val wipeFiles: (Int) -> Unit = { VaultStore.wipe(roots.vaultDir(it), SecureRandom()) },
) {
  fun isRemoved(root: Int, key: String): Boolean = synchronized(roots) { roots.readState(root, key)?.vaultApp == RootState.APP_REMOVED }

  fun isPending(root: Int, key: String): Boolean = synchronized(roots) { roots.readState(root, key)?.vaultWipe == true }

  /** Deletes what a removal left to delete in [root]; true if nothing is pending afterwards. */
  fun finish(root: Int, key: String): Boolean {
    if (!isPending(root, key)) return true
    return try {
      wipeFiles(root)
      if (!clearNotes(root)) {
        log("vault: the removal is finished at the next unlock")
        return false
      }
      synchronized(roots) {
        val state = roots.readState(root, key) ?: return false
        roots.writeState(root, key, state.copy(vaultWipe = false))
      }
      log("vault: removed")
      true
    } catch (e: Exception) {
      log("vault: the removal was not finished: ${e.javaClass.simpleName}")
      false
    }
  }
}
