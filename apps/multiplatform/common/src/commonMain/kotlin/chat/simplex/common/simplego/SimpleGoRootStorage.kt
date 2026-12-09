package chat.simplex.common.simplego

/**
 * On Android the messenger has two storage roots in one data directory. Upstream's delete of the
 * database (the database view's delete and import, the self-destruct passcode, the migration) removes
 * the fixed `files` directory, which holds the first root's files and the wallpapers of both, and the
 * core's delete of the storage also removes the shared assets directory. With the second root open
 * that would remove files of the first.
 *
 * Android sets [deleteOpenRoot]: it deletes the database set and the files directories of the root in
 * use and nothing else. The caller closes the core's store first. Null on the desktop, which keeps
 * upstream's delete.
 */
object SimpleGoRootStorage {
  @Volatile
  var deleteOpenRoot: (() -> Unit)? = null
}
