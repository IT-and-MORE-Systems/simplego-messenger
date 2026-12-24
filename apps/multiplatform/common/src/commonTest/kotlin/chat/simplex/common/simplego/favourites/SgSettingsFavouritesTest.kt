package chat.simplex.common.simplego.favourites

import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord
import chat.simplex.common.simplego.settings.SgAutoLock
import chat.simplex.common.views.usersettings.SgSettingsPages
import chat.simplex.common.views.usersettings.SimpleGoSettingsPage
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** B36: a settings page in the favourites bar, kind 7 of the stored form. */
class SgSettingsFavouritesTest {
  private val lock = FavTarget.Settings("lock")
  private val vault = FavTarget.Settings("vault")
  private val later = FavTarget.Settings("a-page-of-a-later-build")

  @AfterTest
  fun reset() {
    SgApps.reset()
    SgAutoLock.enabled = false
  }

  @Test
  fun theIdsAreFixedTextsOfTheirOwn() {
    assertEquals(
      listOf("apps", "incognito", "tor", "groups", "vault", "about", "typing", "go", "relays", "lock", "files", "notifications", "appearance", "textsize", "language", "storage"),
      SgSettingsPages.all.map { it.id },
    )
    assertEquals(SgSettingsPages.all.size, SgSettingsPages.all.map { it.page }.toSet().size)
  }

  @Test
  fun everyPageWithABackChevronHasOne() {
    val without = setOf(SimpleGoSettingsPage.MAIN, SimpleGoSettingsPage.APP_INFO, SimpleGoSettingsPage.CODE_HINT, SimpleGoSettingsPage.CODE_DONE)
    assertEquals(SimpleGoSettingsPage.entries.toSet() - without, SgSettingsPages.all.map { it.page }.toSet())
    without.forEach { assertNull(SgSettingsPages.of(it)) }
  }

  @Test
  fun theStoredFormKeepsAPageAndOneThisBuildDoesNotKnow() {
    val f = FavouritesOfRoot(mapOf(1L to Favourites(entries = listOf(FavTarget.Chats, lock, later, vault))))
    assertEquals(f, FavouritesCode.decode(FavouritesCode.encode(f)!!))
    SgAutoLock.enabled = true
    assertTrue(SgFavourites.shows(lock, { true }, { false }))
    assertFalse(SgFavourites.shows(later, { true }, { false }), "kept and not shown")
  }

  @Test
  fun aBuildWithoutThePageDoesNotShowIt() {
    SgAutoLock.enabled = false
    assertFalse(SgFavourites.shows(lock, { true }, { false }))
  }

  @Test
  fun theSettingsOfAnAppFollowIt() {
    SgApps.load(SgAppsRecord(mapOf(SgApps.VAULT to SgAppState.ACTIVE)))
    assertTrue(SgFavourites.shows(vault, SgApps::isOn, { false }))
    assertFalse(SgFavourites.shows(vault, { false }, { false }), "off hides it")
    val f = Favourites(entries = listOf(FavTarget.Chats, vault, lock, FavTarget.Settings("tor"), FavTarget.Settings("groups")))
    assertEquals(listOf(FavTarget.Chats, lock, FavTarget.Settings("tor"), FavTarget.Settings("groups")), f.withoutApp(SgApps.VAULT).entries, "removed takes it out")
    assertEquals(listOf(FavTarget.Chats, vault, lock, FavTarget.Settings("tor")), f.withoutApp(SgApps.GROUPS).entries)
  }
}
