package chat.simplex.common.simplego.favourites

import chat.simplex.common.simplego.VaultArea
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.views.chatlist.favEdgePull
import chat.simplex.common.views.chatlist.favIndexAt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The favourites bar (B35c): its entries, their stored form, what is shown and what is active. */
class SgFavouritesTest {
  private val contact = FavTarget.Contact(7)
  private val group = FavTarget.Group(9)
  private val vault = FavTarget.App(SgApps.VAULT)
  private val groups = FavTarget.App(SgApps.GROUPS)
  private val tor = FavTarget.App(SgApps.TOR)
  private val photos = FavTarget.Area(VaultArea.entries.first().code)

  @AfterTest
  fun reset() {
    SgApps.reset()
    SgFavourites.forget()
    SgFavourites.chatsGone()
    SgFavourites.user = currentUser
  }

  private val currentUser = SgFavourites.user

  private fun open(user: Long?, vararg parts: Pair<Long, Favourites>) {
    SgFavourites.user = { user }
    SgFavourites.open(FavouritesOfRoot(parts.toMap()))
  }

  // First start

  @Test
  fun theFirstEntriesWithEveryCombinationOfStates() {
    for (g in SgAppState.entries) for (v in SgAppState.entries) {
      SgApps.load(SgAppsRecord(mapOf(SgApps.GROUPS to g, SgApps.VAULT to v)))
      val first = Favourites.first(SgApps::isOn)
      val expected = if (SgApps.isOn(SgApps.VAULT)) listOf(FavTarget.Chats, vault, FavTarget.Apps) else listOf(FavTarget.Chats, FavTarget.Apps)
      assertEquals(expected, first.entries, "Groups $g, Vault $v")
      assertTrue(first.on)
      assertFalse(first.taken)
    }
    SgApps.load(SgAppsRecord(mapOf(SgApps.VAULT to SgAppState.INSTALLED)))
    assertEquals(2, Favourites.first(SgApps::isOn).entries.size)
  }

  // Adding, removing, moving

  @Test
  fun anEntryGoesToTheEndAndNeverTwice() {
    val f = Favourites.first { true }.with(contact)
    assertEquals(listOf(FavTarget.Chats, vault, FavTarget.Apps, contact), f.entries)
    assertEquals(f, f.with(contact))
    assertEquals(f, f.with(FavTarget.Chats))
    assertEquals(listOf(FavTarget.Chats, FavTarget.Apps, contact), f.without(vault).entries)
    assertEquals(f, f.without(group))
    assertEquals(emptyList(), listOf(FavTarget.Chats, vault, FavTarget.Apps, contact).fold(f) { a, t -> a.without(t) }.entries)
  }

  @Test
  fun movingUpAndDown() {
    val f = Favourites(entries = listOf(FavTarget.Chats, vault, FavTarget.Apps, contact))
    val all = { _: FavTarget -> true }
    assertEquals(listOf(vault, FavTarget.Chats, FavTarget.Apps, contact), f.moved(0, 1, all).entries)
    assertEquals(listOf(contact, FavTarget.Chats, vault, FavTarget.Apps), f.moved(3, 0, all).entries)
    assertEquals(listOf(vault, FavTarget.Apps, contact, FavTarget.Chats), f.moved(0, 3, all).entries)
    for ((from, to) in listOf(-1 to 0, 0 to -1, 4 to 0, 0 to 4, 2 to 2)) assertEquals(f, f.moved(from, to, all))
  }

  @Test
  fun whatIsNotShownKeepsItsPlaceWhileOthersMove() {
    val f = Favourites(entries = listOf(FavTarget.Chats, groups, group, FavTarget.Apps, contact))
    val shown = { t: FavTarget -> t != groups && t != group }
    // Shown: Chats, Apps, contact
    assertEquals(listOf(contact, groups, group, FavTarget.Chats, FavTarget.Apps), f.moved(2, 0, shown).entries)
  }

  @Test
  fun theRegistryChangesTheOpenRootOnly() {
    assertFalse(SgFavourites.add(contact), "locked")
    open(1)
    assertTrue(SgFavourites.add(contact))
    assertEquals(contact, SgFavourites.added.value)
    SgFavourites.chatRemoved("@7")
    assertFalse(contact in SgFavourites.current()!!)
    SgFavourites.setOn(false)
    assertEquals(3, SgFavourites.current()!!.entries.size, "switched off, the entries stay")
    SgFavourites.forget()
    assertNull(SgFavourites.current())
    assertNull(SgFavourites.added.value)
  }

  // Conversations and Apps that go

  @Test
  fun aDeletedConversationTakesItsEntryAlong() {
    val f = Favourites(entries = listOf(FavTarget.Chats, contact, FavTarget.Group(7), photos))
    assertEquals(listOf(FavTarget.Chats, FavTarget.Group(7), photos), f.withChats { it != "@7" }.entries)
    assertEquals(listOf(FavTarget.Chats, contact, photos), f.withChats { it != "#7" }.entries)
  }

  @Test
  fun anAppThatIsOffHidesItsEntriesAndGivesThemBack() {
    val entries = listOf(FavTarget.Chats, groups, group, vault, photos, contact, tor, FavTarget.Apps)
    fun shown() = entries.filter { SgFavourites.shows(it, SgApps::isOn) { true } }
    SgApps.load(SgAppsRecord())
    assertEquals(entries, shown())
    SgApps.set(SgApps.GROUPS, SgAppState.INSTALLED)
    assertEquals(entries - groups - group, shown())
    SgApps.set(SgApps.VAULT, SgAppState.INSTALLED)
    assertEquals(listOf(FavTarget.Chats, contact, tor, FavTarget.Apps), shown())
    SgApps.set(SgApps.GROUPS, SgAppState.ACTIVE)
    SgApps.set(SgApps.VAULT, SgAppState.ACTIVE)
    assertEquals(entries, shown())
  }

  @Test
  fun anAppThatIsRemovedTakesWhatItHeldForGood() {
    val f = Favourites(entries = listOf(FavTarget.Chats, groups, group, vault, photos, contact, tor))
    assertEquals(listOf(FavTarget.Chats, vault, photos, contact, tor), f.withoutApp(SgApps.GROUPS).entries)
    assertEquals(listOf(FavTarget.Chats, groups, group, contact, tor), f.withoutApp(SgApps.VAULT).entries)
  }

  @Test
  fun aConversationThatIsNotThereIsNotShown() {
    assertFalse(SgFavourites.shows(contact, { true }) { false })
    assertFalse(SgFavourites.shows(group, { true }) { it == "@9" })
    assertTrue(SgFavourites.shows(group, { true }) { it == "#9" })
    assertFalse(SgFavourites.shows(FavTarget.Area(250), { true }) { true })
    assertFalse(SgFavourites.shows(FavTarget.Unknown(8, listOf(1)), { true }) { true })
  }

  // Storage

  @Test
  fun everyKindIsStoredAndReadBack() {
    val entries = listOf(FavTarget.Chats, FavTarget.Apps, tor, vault, contact, FavTarget.Contact(Long.MAX_VALUE), group, photos)
    for (on in listOf(true, false)) for (taken in listOf(true, false)) {
      val f = Favourites(on, taken, entries)
      val root = FavouritesOfRoot(mapOf(1L to f))
      val bytes = FavouritesCode.encode(root)!!
      assertEquals(FavouritesCode.BYTES, bytes.size)
      assertEquals(root, FavouritesCode.decode(bytes))
    }
    val empty = FavouritesOfRoot(mapOf(1L to Favourites()))
    assertEquals(empty, FavouritesCode.decode(FavouritesCode.encode(empty)!!), "an empty bar is a choice, not a first start")
  }

  @Test
  fun aHundredEntriesFitAndAFullBarSaysSo() {
    val hundred = FavouritesOfRoot(mapOf(1L to Favourites(entries = (1L..100L).map { FavTarget.Group(it) })))
    assertEquals(hundred, FavouritesCode.decode(FavouritesCode.encode(hundred)!!))
    val (f, n) = full()
    assertTrue(f.entries.size >= 100)
    open(1, 1L to f)
    assertFalse(SgFavourites.add(FavTarget.Contact(n)))
    assertEquals(f, SgFavourites.current(), "nothing is cut or changed")
    assertNull(SgFavourites.added.value)
  }

  @Test
  fun aLaterKindIsKeptAndNotShown() {
    val folder = FavTarget.Unknown(11, listOf<Byte>(4, 1, 2, 3, 99))
    val f = Favourites(taken = true, entries = listOf(FavTarget.Chats, folder, contact))
    val read = FavouritesCode.decode(FavouritesCode.encode(FavouritesOfRoot(mapOf(1L to f)))!!)!!.parts.getValue(1)
    assertEquals(f, read)
    assertEquals(listOf(contact, folder, FavTarget.Chats), read.moved(0, 1) { it !is FavTarget.Unknown }.entries)
  }

  @Test
  fun whatIsDamagedIsNotRead() {
    val good = FavouritesCode.encode(FavouritesOfRoot(mapOf(1L to Favourites.first { true })))!!
    assertNotNull(FavouritesCode.decode(good))
    assertNull(FavouritesCode.decode(ByteArray(FavouritesCode.BYTES)), "zeros: none stored yet")
    assertNull(FavouritesCode.decode(good.copyOf(100)))
    assertNull(FavouritesCode.decode(ByteArray(0)))
    assertNull(FavouritesCode.decode(good.copyOf().also { it[0] = 9 }), "another version")
    assertNull(FavouritesCode.decode(good.copyOf().also { it[11] = -1; it[12] = -1 }), "a part beyond the end")
    assertNull(FavouritesCode.decode(good.copyOf().also { it[17] = -1; it[18] = -1 }), "an entry beyond its part")
  }

  /** As many entries as one chat profile can have, and the id of the first one that does not fit. */
  private fun full(): Pair<Favourites, Long> {
    var f = Favourites()
    var n = 0L
    while (true) f = f.with(FavTarget.Contact(++n)).takeIf { FavouritesCode.encode(FavouritesOfRoot(mapOf(1L to it))) != null } ?: break
    return f to n
  }

  // Several chat profiles (addendum 1)

  @Test
  fun twoAndEightChatProfilesHaveABarOfTheirOwn() {
    for (users in listOf(2L, 8L)) {
      open(null)
      for (u in 1..users) {
        SgFavourites.user = { u }
        assertFalse(FavTarget.Contact(u - 1) in SgFavourites.current()!!, "$u starts with the first entries")
        assertTrue(SgFavourites.add(FavTarget.Contact(u)))
        SgFavourites.setOn(u % 2 == 0L)
      }
      for (u in 1..users) {
        SgFavourites.user = { u }
        assertEquals(listOf(FavTarget.Chats, vault, FavTarget.Apps, FavTarget.Contact(u)), SgFavourites.current()!!.entries)
        assertEquals(u % 2 == 0L, SgFavourites.current()!!.on)
      }
      // One is deleted, the others keep theirs
      SgFavourites.userDeleted(2)
      SgFavourites.user = { 2 }
      assertEquals(Favourites.first { true }, SgFavourites.current())
      for (u in (1..users) - 2L) {
        SgFavourites.user = { u }
        assertTrue(FavTarget.Contact(u) in SgFavourites.current()!!)
      }
    }
  }

  @Test
  fun eightChatProfilesFitEvenWhenEachIsFull() {
    val (f, _) = full()
    assertTrue(f.entries.size >= 100)
    val eight = FavouritesOfRoot((1L..8L).associateWith { f })
    val bytes = FavouritesCode.encode(eight)!!
    assertEquals(FavouritesCode.BYTES, bytes.size)
    assertEquals(eight, FavouritesCode.decode(bytes))
    // The longest ids there are: a hundred of them fit too
    val apps = Favourites(entries = (1..100).map { FavTarget.App("simplego.incognito$it") })
    assertEquals(FavouritesCode.BYTES, FavouritesCode.encode(FavouritesOfRoot((1L..8L).associateWith { apps }))!!.size)
    for (n in listOf(0L, 1L, 2L, 8L, 20L)) assertEquals(FavouritesCode.BYTES, FavouritesCode.encode(FavouritesOfRoot((1L..n).associateWith { Favourites() }))!!.size)
  }

  @Test
  fun aRemovedAppLeavesTheBarOfEveryChatProfile() {
    val f = Favourites(entries = listOf(FavTarget.Chats, groups, group, photos))
    open(1, 1L to f, 2L to f)
    SgFavourites.appRemoved(SgApps.GROUPS)
    for (u in 1L..2L) {
      SgFavourites.user = { u }
      assertEquals(listOf(FavTarget.Chats, photos), SgFavourites.current()!!.entries)
    }
    SgFavourites.chatRemoved("@7")
  }

  // On screen

  @Test
  fun theActiveEntryInEveryPlace() {
    for (main in SgSection.entries) {
      val expected = when (main) {
        SgSection.MESSAGES -> FavTarget.Chats
        SgSection.APPS -> FavTarget.Apps
        else -> SgApps.of(main)?.let { FavTarget.App(it.id) }
      }
      assertEquals(expected, SgFavourites.active(SgPlace(main = main)), "$main")
      assertEquals(expected, SgFavourites.active(SgPlace(page = main)), "$main as a page")
    }
  }

  @Test
  fun theBadge() {
    assertNull(SgFavourites.badge(0, false))
    assertEquals("", SgFavourites.badge(0, true))
    assertEquals("1", SgFavourites.badge(1, false))
    assertEquals("99", SgFavourites.badge(99, true))
    assertEquals("99+", SgFavourites.badge(100, false))
    assertEquals("99+", SgFavourites.badge(12345, false))
  }

  @Test
  fun theEntryUnderTheFinger() {
    assertEquals(0, favIndexAt(0f, 56f, 52f, 3))
    assertEquals(0, favIndexAt(52f, 56f, 52f, 3))
    assertNull(favIndexAt(54f, 56f, 52f, 3), "between two entries")
    assertEquals(2, favIndexAt(112f, 56f, 52f, 3))
    assertNull(favIndexAt(170f, 56f, 52f, 3))
    assertNull(favIndexAt(-1f, 56f, 52f, 3))
  }

  @Test
  fun theBarScrollsOnlyNearItsEnds() {
    assertEquals(0f, favEdgePull(300f, 600f, 44f))
    assertEquals(-1f, favEdgePull(-20f, 600f, 44f))
    assertEquals(-0.5f, favEdgePull(22f, 600f, 44f))
    assertEquals(0.5f, favEdgePull(578f, 600f, 44f))
    assertEquals(1f, favEdgePull(700f, 600f, 44f))
    assertEquals(0f, favEdgePull(10f, 60f, 44f), "too small to scroll")
  }
}
