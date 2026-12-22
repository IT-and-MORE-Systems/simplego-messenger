package chat.simplex.common.simplego.home

import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.Contact
import chat.simplex.common.model.GroupInfo
import chat.simplex.common.model.NoteFolder
import chat.simplex.common.simplego.home.SgSection.*
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The main views and level-2 pages (template release 1, sections 5, 6 and 8). */
class SgHomeTest {
  @AfterTest
  fun home() = SgHome.home()

  @Test
  fun goLeadsHomeButOverTheGroupsItOpensTheMenu() {
    assertEquals(false, SgPlace().goLeadsHome(rowOut = false))
    assertEquals(false, SgPlace(GROUPS).goLeadsHome(rowOut = false))
    assertEquals(true, SgPlace(CHANNELS).goLeadsHome(rowOut = false))
    // What lies above a main view closes first
    for (main in listOf(MESSAGES, GROUPS)) {
      assertEquals(true, SgPlace(main).goLeadsHome(rowOut = true))
      assertEquals(true, SgPlace(main, APPS).goLeadsHome(rowOut = false))
    }
  }

  @Test
  fun theMainViewOnScreenIsNeverInTheRow() {
    assertEquals(listOf(CHANNELS, GROUPS, VAULT, APPS, SPACES), SgPlace().tiles())
    assertEquals(listOf(CHANNELS, MESSAGES, VAULT, APPS, SPACES), SgPlace(GROUPS).tiles())
    assertEquals(listOf(MESSAGES, GROUPS, VAULT, APPS, SPACES), SgPlace(CHANNELS).tiles())
  }

  @Test
  fun aPageOpensIsReplacedAndClosesWithItsOwnTile() {
    val apps = SgPlace(GROUPS).tapped(APPS)
    assertEquals(SgPlace(GROUPS, APPS), apps)
    assertEquals(SgPlace(GROUPS, SPACES), apps.tapped(SPACES))
    assertEquals(SgPlace(GROUPS), apps.tapped(APPS))
  }

  @Test
  fun aMainViewClosesThePageAboveIt() {
    assertEquals(SgPlace(GROUPS), SgPlace(MESSAGES, VAULT).tapped(GROUPS))
  }

  @Test
  fun panelsSlideByTheOrderOfTheSections() {
    assertEquals(1, GROUPS.directionFrom(MESSAGES))
    assertEquals(-1, MESSAGES.directionFrom(GROUPS))
    assertEquals(1, SPACES.directionFrom(VAULT))
    assertEquals(-1, VAULT.directionFrom(APPS))
  }

  @Test
  fun goLeadsHomeFromEverywhere() {
    for (main in SgSection.entries.filter { it.mainView }) for (page in listOf(null, VAULT, APPS, SPACES)) {
      SgHome.place.value = SgPlace(main, page)
      SgHome.home()
      assertTrue(SgHome.place.value.isHome)
    }
    assertFalse(SgPlace(MESSAGES, VAULT).isHome)
    assertFalse(SgPlace(GROUPS).isHome)
  }

  @Test
  fun anAppThatGoesTakesItsViewWithIt() {
    assertEquals(SgPlace(), SgPlace(GROUPS).without(GROUPS))
    assertEquals(SgPlace(GROUPS), SgPlace(GROUPS, VAULT).without(VAULT))
    assertEquals(SgPlace(MESSAGES, APPS), SgPlace(GROUPS, APPS).without(GROUPS))
    assertEquals(SgPlace(GROUPS, APPS), SgPlace(GROUPS, APPS).without(VAULT))
  }

  @Test
  fun messagesHoldsPrivateConversationsOnly() {
    assertEquals(MESSAGES, SgHome.sectionOf(ChatInfo.Direct(Contact.sampleData)))
    assertEquals(GROUPS, SgHome.sectionOf(ChatInfo.Group(GroupInfo.sampleData, null)))
    assertNull(SgHome.sectionOf(ChatInfo.Local(NoteFolder.sampleData)))
  }
}
