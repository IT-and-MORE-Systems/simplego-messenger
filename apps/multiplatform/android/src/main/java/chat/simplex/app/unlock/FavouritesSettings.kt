package chat.simplex.app.unlock

import chat.simplex.common.simplego.favourites.FavouritesCode
import chat.simplex.common.simplego.favourites.FavouritesOfRoot

/**
 * B35c: the favourites bars of a profile root, in the root's sealed file ([ProfileRoots.readFavourites]), never in
 * plain preferences: for every chat profile its entries in their order (kinds and ids only), its switch, and
 * whether the conversations marked in SimpleX were taken over. One file per root, never one per chat profile: how
 * many there are cannot be seen from outside. Both roots have a file of the same size, so nothing outside tells
 * them apart. [session] is null while locked.
 */
class FavouritesSettings(private val roots: ProfileRoots, private val session: () -> OpenRoot?) {
  /** The open root's favourites; none where the file is new or its key does not open it. Null while locked. */
  fun favourites(): FavouritesOfRoot? = synchronized(roots) {
    val s = session() ?: return null
    val content = roots.readFavourites(s.index, s.databaseKey)
    try {
      content?.let(FavouritesCode::decode) ?: FavouritesOfRoot()
    } finally {
      content?.fill(0)
    }
  }

  /** True if [favourites] were stored in the open root; what does not fit the file is refused as a whole. */
  fun set(favourites: FavouritesOfRoot): Boolean = synchronized(roots) {
    val s = session() ?: return false
    val content = FavouritesCode.encode(favourites) ?: return false
    try {
      // After an update this can be the first of the two files: the other root gets its own in the same step
      roots.randomFavouritesIfMissing(1 - s.index)
      roots.writeFavourites(s.index, s.databaseKey, content)
    } finally {
      content.fill(0)
    }
    true
  }
}
