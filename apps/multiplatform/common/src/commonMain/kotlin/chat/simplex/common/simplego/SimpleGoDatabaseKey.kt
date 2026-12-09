package chat.simplex.common.simplego

/**
 * Called with the new database passphrase whenever the running messenger changes it (a changed
 * passphrase, a new database, an imported chat). The Android lock keeps a copy of the key in its key
 * slots and reseals it here, so that no path leaves a slot with an old key. Nothing on the desktop sets it.
 */
object SimpleGoDatabaseKey {
  var changed: (String) -> Unit = {}
}
