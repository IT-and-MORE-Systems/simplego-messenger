package chat.simplex.app.unlock

import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.favourites.FavTarget
import chat.simplex.common.simplego.favourites.Favourites
import chat.simplex.common.simplego.favourites.FavouritesCode
import chat.simplex.common.simplego.favourites.FavouritesOfRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** B35c: the favourites bar per root, sealed, of one size, removed with the profile. */
class FavouritesSettingsTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private val key0 = fixtureKey("root-zero-key-for-the-tests")
  private val key1 = fixtureKey("root-one-key-for-the-tests")
  private val none = FavouritesOfRoot()
  private val first = Favourites(entries = listOf(FavTarget.Chats, FavTarget.App(SgApps.VAULT), FavTarget.Apps))

  private fun of(vararg entries: FavTarget, user: Long = 1) = FavouritesOfRoot(mapOf(user to entries.fold(first) { f, t -> f.with(t) }))

  private fun two(): ProfileRoots = ProfileRoots(tmp.root, dbs).also {
    assertTrue(it.createUsed(0, key0, "First"))
    assertTrue(it.createUsed(1, key1, "Second"))
  }

  private fun assertOneSize(r: ProfileRoots) {
    for (i in 0..1) assertEquals(ProfileRoots.FAVOURITES_BYTES.toLong(), r.favouritesFile(i).length())
  }

  @Test
  fun aNewRootHasNoneYet() {
    assertEquals(none, FavouritesSettings(two()) { OpenRoot(0, key0) }.favourites())
  }

  @Test
  fun theFavouritesArePerRootAndSurviveARestart() {
    val r = two()
    val zero = FavouritesSettings(r) { OpenRoot(0, key0) }
    val changed = FavouritesOfRoot(mapOf(1L to first.with(FavTarget.Contact(4)).copy(on = false, taken = true), 2L to first.with(FavTarget.Group(5))))
    assertTrue(zero.set(changed))
    assertEquals(changed, zero.favourites())
    assertEquals("the emergency profile shows nothing of the first", none, FavouritesSettings(r) { OpenRoot(1, key1) }.favourites())
    // A new process reads the same from the files
    assertEquals(changed, FavouritesSettings(ProfileRoots(tmp.root, dbs)) { OpenRoot(0, key0) }.favourites())
  }

  @Test
  fun anotherKeyOrADamagedFileIsAFirstStart() {
    val r = two()
    val zero = FavouritesSettings(r) { OpenRoot(0, key0) }
    assertTrue(zero.set(of(FavTarget.Contact(4))))
    assertNull(r.readFavourites(0, key1))
    assertEquals(none, FavouritesSettings(r) { OpenRoot(0, key1) }.favourites())
    val f = r.favouritesFile(0)
    f.writeBytes(f.readBytes().also { it[200] = (it[200] + 1).toByte() })
    assertEquals(none, zero.favourites())
    f.writeBytes(ByteArray(10))
    assertEquals(none, zero.favourites())
    assertTrue(zero.set(of()))
    assertOneSize(r)
  }

  @Test
  fun lockedNothingIsReadOrStored() {
    val locked = FavouritesSettings(two()) { null }
    assertNull(locked.favourites())
    assertFalse(locked.set(of()))
  }

  @Test
  fun theFileHasOneSizeUsedAndUnused() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUnused(0))
    assertTrue(r.createUsed(1, key1, "Second"))
    assertOneSize(r)
    val one = FavouritesSettings(r) { OpenRoot(1, key1) }
    val hundred = Favourites(entries = (1L..100L).map { FavTarget.Contact(it) })
    for (users in listOf(1L, 2L, 8L)) {
      val all = FavouritesOfRoot((1..users).associateWith { hundred })
      assertTrue(one.set(all))
      assertEquals(all, one.favourites())
      assertOneSize(r)
    }
    assertTrue(one.set(one.favourites()!!.without(3)))
    assertOneSize(r)
    assertFalse("more than fits is refused", one.set(FavouritesOfRoot(mapOf(1L to Favourites(entries = (1L..5000L).map { FavTarget.Contact(it) })))))
    assertEquals(7, one.favourites()!!.parts.size)
    assertTrue(r.isComplete(1))
    val names = r.allFiles(1).map { it.name }
    assertTrue(r.favouritesFile(1).name in names)
  }

  @Test
  fun theUpdateGivesBothRootsTheirFileInTheSameStep() {
    val r = two()
    // As the build before left them
    for (i in 0..1) assertTrue(r.favouritesFile(i).delete())
    val zero = FavouritesSettings(r) { OpenRoot(0, key0) }
    assertEquals(none, zero.favourites())
    assertTrue(zero.set(of()))
    assertOneSize(r)
    assertNull("random bytes, no content of the other root", r.readFavourites(1, key1))
    assertEquals(none, FavouritesSettings(r) { OpenRoot(1, key1) }.favourites())
  }

  @Test
  fun aRootWithoutAFileGetsOne() {
    val r = two()
    assertTrue(r.favouritesFile(1).delete())
    r.ensurePresent(1)
    assertOneSize(r)
    assertNull(r.readFavourites(1, key1))
    // The upkeep after an unlock gives the open root a file its key opens
    r.ensureFavourites(1, key1)
    assertNotNull(r.readFavourites(1, key1))
    val stored = of(FavTarget.Group(5))
    assertTrue(FavouritesSettings(r) { OpenRoot(1, key1) }.set(stored))
    r.ensureFavourites(1, key1)
    assertEquals("an existing file stays", stored, FavouritesSettings(r) { OpenRoot(1, key1) }.favourites())
  }

  @Test
  fun theFavouritesGoWithTheProfile() {
    val r = two()
    val zero = FavouritesSettings(r) { OpenRoot(0, key0) }
    assertTrue(zero.set(of(FavTarget.Contact(4))))
    r.deleteDatabase(0)
    assertNull(r.readFavourites(0, key0))
    assertEquals(none, zero.favourites())
    assertOneSize(r)
    r.delete(0)
    assertFalse(r.favouritesFile(0).exists())
  }

  @Test
  fun theFileHoldsNothingReadable() {
    val r = two()
    assertTrue(FavouritesSettings(r) { OpenRoot(0, key0) }.set(of()))
    val text = r.favouritesFile(0).readBytes().toString(Charsets.ISO_8859_1)
    assertFalse(SgApps.VAULT in text)
    assertEquals(FavouritesCode.BYTES, r.readFavourites(0, key0)!!.size)
  }
}
