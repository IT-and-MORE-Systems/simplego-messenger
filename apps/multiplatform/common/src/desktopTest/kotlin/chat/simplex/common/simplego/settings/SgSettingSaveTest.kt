package chat.simplex.common.simplego.settings

import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.simplego.SimpleGoRootSwitches
import chat.simplex.common.simplego.SimpleGoVaultSetting
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord
import chat.simplex.common.simplego.dock.DockPackages
import chat.simplex.common.simplego.dock.QuickFunctions
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.favourites.FavTarget
import chat.simplex.common.simplego.favourites.Favourites
import chat.simplex.common.simplego.favourites.FavouritesOfRoot
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.simplego.text.SgTextStep
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** B36: a setting that cannot be stored goes back to its old value, and the bar over the Dock says so. */
class SgSettingSaveTest {
  private val userBefore = SgFavourites.user

  @BeforeTest
  fun setUp() {
    SgSettingSave.forget()
  }

  @AfterTest
  fun tearDown() {
    SgDock.enabled = false
    SgDock.writeAssignment = { false }
    SgDock.assignment.value = DockPackages.default
    SgApps.enabled = false
    SgApps.write = { _, _ -> false }
    SgApps.reset()
    SimpleGoVaultSetting.enabled = false
    SimpleGoVaultSetting.write = { false }
    SimpleGoRootSwitches.enabled = false
    SimpleGoRootSwitches.writeMetaClean = { false }
    SimpleGoRootSwitches.writeContactsByName = { false }
    SgTyping.enabled = false
    SgTyping.writeHaptics = { false }
    SimpleGoConnectionStatus.enabled = false
    SimpleGoConnectionStatus.writeBarSetting = { false }
    SgAutoLock.enabled = false
    SgAutoLock.write = { false }
    SgAutoLock.forget()
    SgTextSizeSetting.enabled = false
    SgTextSizeSetting.read = { null }
    SgTextSizeSetting.write = { false }
    SgTextSizeSetting.apply = {}
    SgFavourites.enabled = false
    SgFavourites.write = { false }
    SgFavourites.forget()
    SgFavourites.chatsGone()
    SgFavourites.user = userBefore
    SgSettingSave.forget()
  }

  /** The stores run off the main thread and back: wait until the bar has something to say. */
  private fun awaitFailure() {
    val until = System.currentTimeMillis() + 5000
    while (SgSettingSave.failed.value == null && System.currentTimeMillis() < until) Thread.sleep(10)
    assertNotNull(SgSettingSave.failed.value, "the bar says it")
    SgSettingSave.forget()
  }

  private fun settle() = Thread.sleep(200)

  @Test
  fun theDoubleTapGoesBack() {
    SgDock.enabled = true
    SgDock.writeAssignment = { false }
    val before = SgDock.assignment.value
    SgDock.setDoubleTap(QuickFunctions.DEACTIVATE)
    awaitFailure()
    assertEquals(before, SgDock.assignment.value)
  }

  @Test
  fun anAppStaysAsItWas() {
    SgApps.enabled = true
    SgApps.load(SgAppsRecord())
    SgApps.write = { _, _ -> false }
    SgApps.set(SgApps.GROUPS, SgAppState.INSTALLED)
    awaitFailure()
    assertTrue(SgApps.isOn(SgApps.GROUPS))
  }

  @Test
  fun theSwitchesOfTheRootStayAsTheyWere() {
    SimpleGoVaultSetting.enabled = true
    SimpleGoVaultSetting.on.value = true
    SimpleGoVaultSetting.write = { false }
    SimpleGoVaultSetting.set(false)
    awaitFailure()
    assertTrue(SimpleGoVaultSetting.on.value)

    SimpleGoRootSwitches.enabled = true
    SimpleGoRootSwitches.metaClean.value = false
    SimpleGoRootSwitches.writeMetaClean = { false }
    SimpleGoRootSwitches.setMetaClean(true)
    awaitFailure()
    assertEquals(false, SimpleGoRootSwitches.metaClean.value)

    SimpleGoRootSwitches.contactsByName.value = false
    SimpleGoRootSwitches.writeContactsByName = { error("no record") }
    SimpleGoRootSwitches.setContactsByName(true)
    awaitFailure()
    assertEquals(false, SimpleGoRootSwitches.contactsByName.value)

    SgTyping.enabled = true
    SgTyping.haptics.value = true
    SgTyping.writeHaptics = { false }
    SgTyping.setHaptics(false)
    awaitFailure()
    assertTrue(SgTyping.haptics.value)

    SimpleGoConnectionStatus.enabled = true
    SimpleGoConnectionStatus.barSetting.value = true
    SimpleGoConnectionStatus.writeBarSetting = { false }
    SimpleGoConnectionStatus.setBarSetting(false)
    awaitFailure()
    assertTrue(SimpleGoConnectionStatus.barSetting.value)
  }

  @Test
  fun theAutomaticLockGoesBack() {
    SgAutoLock.enabled = true
    SgAutoLock.write = { false }
    SgAutoLock.set(true)
    awaitFailure()
    assertEquals(false, SgAutoLock.deactivated.value)
  }

  @Test
  fun theTextSizeBeforeIsInForceAgain() {
    val applied = mutableListOf<SgTextStep?>()
    SgTextSizeSetting.enabled = true
    SgTextSizeSetting.read = { SgTextStep.LARGE }
    SgTextSizeSetting.write = { false }
    SgTextSizeSetting.apply = { applied += it }
    SgTextSizeSetting.choose(SgTextStep.SMALL)
    awaitFailure()
    assertEquals<List<SgTextStep?>>(listOf(SgTextStep.SMALL, SgTextStep.LARGE), applied)
  }

  @Test
  fun theFavouritesBarGoesBack() {
    SgFavourites.enabled = true
    SgFavourites.user = { 1L }
    SgFavourites.open(FavouritesOfRoot(mapOf(1L to Favourites(entries = listOf(FavTarget.Chats)))))
    SgFavourites.write = { false }
    SgFavourites.setOn(false)
    awaitFailure()
    assertTrue(SgFavourites.barOn())
  }

  @Test
  fun whatIsStoredSaysNothing() {
    SimpleGoRootSwitches.enabled = true
    SimpleGoRootSwitches.writeMetaClean = { true }
    SimpleGoRootSwitches.metaClean.value = false
    SimpleGoRootSwitches.setMetaClean(true)
    settle()
    assertNull(SgSettingSave.failed.value)
    assertEquals(true, SimpleGoRootSwitches.metaClean.value)
    SimpleGoRootSwitches.metaClean.value = false
  }

  @Test
  fun aSettingAppliedOnTheMainThreadCountsWhenItIsThere() {
    assertTrue(SgSettingSave.apply("a test", {}) { true })
    assertNull(SgSettingSave.failed.value)
    assertEquals(false, SgSettingSave.apply("a test", { error("cannot write") }) { true })
    assertNotNull(SgSettingSave.failed.value)
    SgSettingSave.forget()
    assertEquals(false, SgSettingSave.apply("a test", {}) { false })
    assertNotNull(SgSettingSave.failed.value)
  }
}
