package chat.simplex.app.unlock

import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.text.SgTextStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** B35: the states of the Apps, per root, sealed; and the settings that moved under an App keep their values. */
class AppSettingsTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private val key0 = fixtureKey("root-zero-key-for-the-tests")
  private val key1 = fixtureKey("root-one-key-for-the-tests")

  private fun two(): ProfileRoots = ProfileRoots(tmp.root, dbs).also {
    assertTrue(it.createUsed(0, key0, "First"))
    assertTrue(it.createUsed(1, key1, "Second"))
  }

  @Test
  fun theStatesArePerRootAndSurviveARestart() {
    val r = two()
    val zero = AppSettings(r) { OpenRoot(0, key0) }
    val both = mapOf(SgApps.GROUPS to SgAppState.ACTIVE, SgApps.VAULT to SgAppState.ACTIVE)
    assertEquals(both, zero.record()!!.states)
    assertTrue(zero.set(SgApps.GROUPS, SgAppState.INSTALLED))
    assertTrue(zero.set(SgApps.VAULT, SgAppState.ABSENT))
    assertEquals(mapOf(SgApps.GROUPS to SgAppState.INSTALLED, SgApps.VAULT to SgAppState.ABSENT), AppSettings(ProfileRoots(tmp.root, dbs)) { OpenRoot(0, key0) }.record()!!.states)
    assertEquals("the emergency profile shows nothing of the first", both, AppSettings(r) { OpenRoot(1, key1) }.record()!!.states)
  }

  @Test
  fun lockedOrRequiredNothingIsStored() {
    val r = two()
    assertNull(AppSettings(r) { null }.record())
    assertFalse(AppSettings(r) { null }.setOrder(listOf(SgApps.TOR)))
    assertFalse(AppSettings(r) { null }.set(SgApps.GROUPS, SgAppState.INSTALLED))
    val zero = AppSettings(r) { OpenRoot(0, key0) }
    assertFalse(zero.set(SgApps.INCOGNITO, SgAppState.INSTALLED))
    assertFalse(zero.set(SgApps.TOR, SgAppState.ABSENT))
    assertFalse(zero.set(SgApps.GROUPS, SgAppState.REQUIRED))
  }

  @Test
  fun theOrderIsPerRootAndLeavesTheStates() {
    val r = two()
    val zero = AppSettings(r) { OpenRoot(0, key0) }
    assertEquals(emptyList<String>(), zero.record()!!.order)
    assertTrue(zero.set(SgApps.GROUPS, SgAppState.INSTALLED))
    val order = listOf(SgApps.TOR, SgApps.VAULT, SgApps.INCOGNITO, SgApps.GROUPS)
    assertTrue(zero.setOrder(order))
    val again = AppSettings.recordOf(ProfileRoots(tmp.root, dbs), 0, key0)
    assertEquals(order, again.order)
    assertEquals(SgAppState.INSTALLED, again.states[SgApps.GROUPS])
    assertEquals(emptyList<String>(), AppSettings.recordOf(r, 1, key1).order)
    // A shorter order leaves nothing of the longer one behind
    assertTrue(zero.setOrder(listOf(SgApps.VAULT)))
    assertEquals(listOf(SgApps.VAULT), zero.record()!!.order)
  }

  @Test
  fun theTextSizeIsPerRootAndNotChosenAtFirst() {
    val r = two()
    val zero = TextStepSetting(r) { OpenRoot(0, key0) }
    assertNull(zero.chosen())
    assertTrue(zero.set(SgTextStep.EXTRA_LARGE))
    assertEquals(SgTextStep.EXTRA_LARGE, TextStepSetting(ProfileRoots(tmp.root, dbs)) { OpenRoot(0, key0) }.chosen())
    assertNull(TextStepSetting(r) { OpenRoot(1, key1) }.chosen())
    assertTrue(zero.set(null))
    assertNull(zero.chosen())
    assertFalse(TextStepSetting(r) { null }.set(SgTextStep.SMALL))
  }

  @Test
  fun removingTheGroupsOrdersTheirDeletionAndSwitchingThemOffDoesNot() {
    val r = two()
    val zero = AppSettings(r) { OpenRoot(0, key0) }
    assertTrue(zero.set(SgApps.GROUPS, SgAppState.INSTALLED))
    assertFalse(r.readState(0, key0)!!.groupsLeave)
    assertTrue(zero.set(SgApps.GROUPS, SgAppState.ABSENT))
    assertTrue(r.readState(0, key0)!!.groupsLeave)
    assertEquals(setOf(SgApps.GROUPS), AppSettings.recordOf(ProfileRoots(tmp.root, dbs), 0, key0).removing)
    assertFalse("not on again before the groups are gone", zero.set(SgApps.GROUPS, SgAppState.ACTIVE))
    assertFalse(zero.set(SgApps.GROUPS, SgAppState.INSTALLED))
    assertEquals(emptySet<String>(), AppSettings.recordOf(r, 1, key1).removing)
    assertFalse(r.readState(1, key1)!!.groupsLeave)
  }

  @Test
  fun aSwitchTouchesNoOtherSettingAndNoData() {
    val r = two()
    // The moved settings: the Vault's copy and metadata switches; and one of the messenger itself
    r.writeState(0, key0, RootState(vaultCopyOff = true, metaCleanOn = true, contactsByName = true))
    val item = File(r.vaultDir(0), "kept").also { it.writeBytes(ByteArray(2000)) }
    val zero = AppSettings(r) { OpenRoot(0, key0) }
    assertTrue(zero.set(SgApps.VAULT, SgAppState.INSTALLED))
    val state = r.readState(0, key0)!!
    assertTrue(state.vaultCopyOff && state.metaCleanOn && state.contactsByName)
    assertEquals(2000, item.length())
    assertTrue(zero.storage(SgApps.VAULT)!! >= 2000)
    assertNull(zero.storage(SgApps.GROUPS))
  }
}
