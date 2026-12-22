package chat.simplex.common.simplego.apps

import chat.simplex.common.simplego.dock.QuickEnvironment
import chat.simplex.common.simplego.dock.QuickFunctions
import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The App registry (B35): states, order, what follows a switch, and what cannot be switched. */
class SgAppsTest {
  @AfterTest
  fun reset() {
    SgApps.reset()
    SgHome.home()
  }

  private fun tiles(place: SgPlace = SgPlace()) = place.tiles(SgApps::showsTile)

  @Test
  fun theFirstStatesAndTheOrder() {
    assertEquals(listOf(SgApps.GROUPS, SgApps.VAULT, SgApps.CHANNELS, SgApps.SPACES, SgApps.INCOGNITO, SgApps.TOR), SgApps.all.map { it.id })
    assertEquals(SgAppState.ACTIVE, SgApps.state(SgApps.GROUPS))
    assertEquals(SgAppState.ACTIVE, SgApps.state(SgApps.VAULT))
    assertEquals(SgAppState.REQUIRED, SgApps.state(SgApps.INCOGNITO))
    assertEquals(SgAppState.REQUIRED, SgApps.state(SgApps.TOR))
    assertEquals(SgAppState.ABSENT, SgApps.state(SgApps.CHANNELS))
    assertEquals(SgAppState.ABSENT, SgApps.state(SgApps.SPACES))
    assertEquals(listOf(SgSection.GROUPS, SgSection.VAULT, SgSection.APPS), tiles())
    assertEquals(SgAppState.ABSENT, SgApps.state("simplego.unknown"))
  }

  @Test
  fun anAppThatIsOffLeavesTheRowAndStaysOnTheAppsPage() {
    SgApps.set(SgApps.GROUPS, SgAppState.INSTALLED)
    assertFalse(SgApps.isOn(SgApps.GROUPS))
    assertEquals(listOf(SgSection.VAULT, SgSection.APPS), tiles())
    assertTrue(SgApps.installed().any { it.id == SgApps.GROUPS })
    SgApps.set(SgApps.GROUPS, SgAppState.ACTIVE)
    assertEquals(3, tiles().size)
  }

  @Test
  fun aRemovedAppLeavesTheAppsPageAndCanComeBackFromTheSettings() {
    SgApps.set(SgApps.VAULT, SgAppState.ABSENT)
    assertFalse(SgSection.VAULT in tiles())
    assertFalse(SgApps.installed().any { it.id == SgApps.VAULT })
    assertTrue(SgApps.carried().any { it.id == SgApps.VAULT })
    SgApps.set(SgApps.VAULT, SgAppState.ACTIVE)
    assertTrue(SgApps.isOn(SgApps.VAULT))
  }

  @Test
  fun anAppWhoseRemovalIsNotDoneStaysAwayUntilItIs() {
    SgApps.load(SgAppsRecord(mapOf(SgApps.GROUPS to SgAppState.ABSENT), removing = setOf(SgApps.GROUPS)))
    assertTrue(SgApps.isRemoving(SgApps.GROUPS))
    SgApps.set(SgApps.GROUPS, SgAppState.ACTIVE)
    assertFalse(SgApps.isOn(SgApps.GROUPS))
    assertFalse(SgSection.GROUPS in tiles())
    assertFalse(SgApps.installed().any { it.id == SgApps.GROUPS })
    assertTrue(SgApps.carried().any { it.id == SgApps.GROUPS })
    // Another App is not held up
    SgApps.set(SgApps.VAULT, SgAppState.INSTALLED)
    assertEquals(SgAppState.INSTALLED, SgApps.state(SgApps.VAULT))
    SgApps.removalFinished(SgApps.GROUPS)
    assertFalse(SgApps.isRemoving(SgApps.GROUPS))
    assertEquals(SgAppState.ABSENT, SgApps.state(SgApps.GROUPS))
    SgApps.set(SgApps.GROUPS, SgAppState.ACTIVE)
    assertTrue(SgApps.isOn(SgApps.GROUPS))
  }

  @Test
  fun aRequiredAppAndOneThatIsNotInTheBuildCannotBeSwitched() {
    for (id in listOf(SgApps.INCOGNITO, SgApps.TOR, SgApps.CHANNELS, SgApps.SPACES)) {
      val before = SgApps.state(id)
      assertFalse(SgApps.canSwitch(id))
      for (s in SgAppState.entries) {
        SgApps.set(id, s)
        assertEquals(before, SgApps.state(id))
        // Nor by a stored choice
        assertEquals(before, SgApps.state(SgApps.byId(id), s))
      }
    }
  }

  @Test
  fun nobodyMakesAnAppRequired() {
    SgApps.set(SgApps.GROUPS, SgAppState.REQUIRED)
    assertEquals(SgAppState.ACTIVE, SgApps.state(SgApps.GROUPS))
    assertEquals(SgAppState.ACTIVE, SgApps.state(SgApps.byId(SgApps.GROUPS), SgAppState.REQUIRED))
  }

  @Test
  fun anAppThisBuildDoesNotCarryHasNoTileAndNoEntry() {
    for ((id, section) in listOf(SgApps.CHANNELS to SgSection.CHANNELS, SgApps.SPACES to SgSection.SPACES)) {
      assertFalse(SgApps.showsTile(section))
      assertFalse(SgApps.installed().any { it.id == id })
      assertFalse(SgApps.carried().any { it.id == id })
    }
  }

  @Test
  fun aTileShowsInUseAndRequiredOnly() {
    for (state in SgAppState.entries) {
      SgApps.load(SgAppsRecord(mapOf(SgApps.GROUPS to state)))
      // Nobody makes an App required: such a record is no choice, the App keeps its first state
      val on = state == SgAppState.ACTIVE || state == SgAppState.REQUIRED
      assertEquals(on, SgSection.GROUPS in tiles(), "$state")
      assertTrue(SgSection.APPS in tiles(), "the messenger's own tile is always there")
    }
  }

  @Test
  fun anAppThatIsSwitchedOffLeavesTheScreen() {
    SgHome.place.value = SgPlace(SgSection.GROUPS, SgSection.VAULT)
    SgApps.set(SgApps.VAULT, SgAppState.INSTALLED)
    assertEquals(SgPlace(SgSection.GROUPS), SgHome.place.value)
    SgApps.set(SgApps.GROUPS, SgAppState.ABSENT)
    assertEquals(SgPlace(), SgHome.place.value)
  }

  @Test
  fun aTapPutsAnAppFirst() {
    fun order() = SgApps.installed().map { it.id }
    assertEquals(listOf(SgApps.GROUPS, SgApps.VAULT, SgApps.INCOGNITO, SgApps.TOR), order())
    SgApps.putFirst(SgApps.TOR)
    assertEquals(listOf(SgApps.TOR, SgApps.GROUPS, SgApps.VAULT, SgApps.INCOGNITO), order())
    SgApps.putFirst(SgApps.VAULT)
    assertEquals(listOf(SgApps.VAULT, SgApps.TOR, SgApps.GROUPS, SgApps.INCOGNITO), order())
    // An App that is not in the build is not put anywhere
    SgApps.putFirst(SgApps.CHANNELS)
    assertEquals(listOf(SgApps.VAULT, SgApps.TOR, SgApps.GROUPS, SgApps.INCOGNITO), order())
    // The order is the one of the Apps page, the row keeps its own
    assertEquals(listOf(SgSection.GROUPS, SgSection.VAULT, SgSection.APPS), tiles())
    // An App that comes back takes its place in the order again
    SgApps.set(SgApps.TOR, SgAppState.ABSENT)
    SgApps.set(SgApps.GROUPS, SgAppState.ABSENT)
    assertEquals(listOf(SgApps.VAULT, SgApps.TOR, SgApps.INCOGNITO), order())
    SgApps.set(SgApps.GROUPS, SgAppState.ACTIVE)
    assertEquals(listOf(SgApps.VAULT, SgApps.TOR, SgApps.GROUPS, SgApps.INCOGNITO), order())
  }

  @Test
  fun anAppTheStoredOrderDoesNotKnowComesAfterTheOthers() {
    SgApps.load(SgAppsRecord(order = listOf(SgApps.TOR, "simplego.unknown", SgApps.VAULT)))
    assertEquals(listOf(SgApps.TOR, SgApps.VAULT, SgApps.GROUPS, SgApps.INCOGNITO), SgApps.installed().map { it.id })
  }

  @Test
  fun theQuickFunctionsFollowTheStateOfTheirApp() {
    fun env(on: (String) -> Boolean) = object : QuickEnvironment {
      override fun backendPresent(id: String) = true
      override fun appEnabled(appId: String) = on(appId)
    }
    val standby = QuickFunctions.byId(QuickFunctions.STANDBY)!!
    assertTrue(QuickFunctions.available(standby, env(SgApps::isOn)))
    assertFalse(QuickFunctions.available(standby, env { false }))
    assertTrue(QuickFunctions.available(QuickFunctions.byId(QuickFunctions.MUTE)!!, env { false }), "Mute belongs to the messenger itself")
  }
}
