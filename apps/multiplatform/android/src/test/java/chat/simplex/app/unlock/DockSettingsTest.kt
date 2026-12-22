package chat.simplex.app.unlock

import chat.simplex.common.simplego.dock.CalcHint
import chat.simplex.common.simplego.dock.DockPackages
import chat.simplex.common.simplego.dock.DockSide
import chat.simplex.common.simplego.dock.QuickFunctions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** B34: the Dock's assignment and Mute, per root, sealed, removed with the profile. */
class DockSettingsTest {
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
  fun aNewRootHasThePrivacyPackageAndIsNotMuted() {
    val r = two()
    val zero = DockSettings(r) { OpenRoot(0, key0) }
    assertEquals(DockPackages.PRIVACY, zero.assignment())
    assertEquals(false, zero.muted())
  }

  @Test
  fun theAssignmentIsPerRootAndSurvivesARestart() {
    val r = two()
    val zero = DockSettings(r) { OpenRoot(0, key0) }
    val one = DockSettings(r) { OpenRoot(1, key1) }
    val changed = DockPackages.PRIVACY.withShown(DockSide.RIGHT, 1).copy(doubleTap = QuickFunctions.DEACTIVATE, hint = CalcHint.COUNT)
    assertTrue(zero.setAssignment(changed))
    assertEquals(changed, zero.assignment())
    assertEquals("the emergency profile shows nothing of the first", DockPackages.PRIVACY, one.assignment())
    // A new process reads the same from the files
    val again = ProfileRoots(tmp.root, dbs)
    assertEquals(changed, DockSettings.assignmentOf(again, 0, key0))
    // The other root's key does not open the file
    assertNull(r.readDock(0, key1))
  }

  @Test
  fun muteIsPerRootAndInTheSealedRecord() {
    val r = two()
    val zero = DockSettings(r) { OpenRoot(0, key0) }
    val one = DockSettings(r) { OpenRoot(1, key1) }
    assertTrue(zero.setMuted(true))
    assertEquals(true, zero.muted())
    assertEquals(false, one.muted())
    assertTrue(r.readState(0, key0)!!.muted)
    // Read with the core's key, as at a start in Standby
    assertTrue(DockSettings.mutedOf(r, 0, key0))
    assertFalse("a key that does not open the record: not muted", DockSettings.mutedOf(r, 0, key1))
    // The other switches of the record stay as they were
    r.writeState(0, key0, r.readState(0, key0)!!.copy(statusBarOff = true))
    assertTrue(r.readState(0, key0)!!.muted)
    assertTrue(zero.setMuted(false))
    assertTrue(r.readState(0, key0)!!.statusBarOff)
  }

  @Test
  fun aRecordFromBeforeB34IsNotMuted() {
    val r = two()
    r.writeState(0, key0, RootState(statusBarOff = true, typingHapticsOff = true))
    assertEquals(false, DockSettings(r) { OpenRoot(0, key0) }.muted())
  }

  @Test
  fun lockedNothingIsReadOrStored() {
    val r = two()
    val locked = DockSettings(r) { null }
    assertNull(locked.assignment())
    assertNull(locked.muted())
    assertFalse(locked.setAssignment(DockPackages.PRIVACY))
    assertFalse(locked.setMuted(true))
  }

  @Test
  fun theDockFileHasOneSizeInEveryRoot() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUnused(0))
    assertTrue(r.createUsed(1, key1, "Second"))
    assertEquals(ProfileRoots.DOCK_BYTES.toLong(), r.dockFile(0).length())
    assertEquals(r.dockFile(0).length(), r.dockFile(1).length())
    DockSettings(r) { OpenRoot(1, key1) }.setAssignment(DockPackages.PRIVACY.copy(hint = CalcHint.MEMORY))
    assertEquals(r.dockFile(0).length(), r.dockFile(1).length())
    assertTrue(r.isComplete(1))
  }

  @Test
  fun theAssignmentGoesWithTheProfile() {
    val r = two()
    val zero = DockSettings(r) { OpenRoot(0, key0) }
    zero.setAssignment(DockPackages.PRIVACY.copy(hint = CalcHint.COUNT))
    r.deleteDatabase(0)
    assertNull(r.readDock(0, key0))
    assertEquals(DockPackages.PRIVACY, zero.assignment())
    assertEquals(ProfileRoots.DOCK_BYTES.toLong(), r.dockFile(0).length())
    r.delete(0)
    assertFalse(r.dockFile(0).exists())
  }

  @Test
  fun aRootWithoutADockFileGetsOne() {
    val r = two()
    r.dockFile(1).delete()
    r.ensurePresent(1)
    assertEquals(ProfileRoots.DOCK_BYTES.toLong(), r.dockFile(1).length())
    assertNull(r.readDock(1, key1))
    // The upkeep after an unlock gives the open root a file its key opens
    r.ensureDock(1, key1)
    assertEquals(DockPackages.PRIVACY, DockSettings.assignmentOf(r, 1, key1))
    val stored = DockPackages.PRIVACY.copy(hint = CalcHint.MEMORY)
    DockSettings(r) { OpenRoot(1, key1) }.setAssignment(stored)
    r.ensureDock(1, key1)
    assertEquals("an existing file stays", stored, DockSettings.assignmentOf(r, 1, key1))
  }

  @Test
  fun anAssignmentStoredBeforeTheTokensIsStoredAgainWithTheNewKeys() {
    val r = two()
    r.writeDock(0, key0, "v=1;r=lock.standby,lock.deactivated,,;l=net.mute,calc.hint_memory,calc.hint_count,;d=lock.deactivated;rs=1;ls=2;h=count")
    val expected = DockPackages.PRIVACY.withShown(DockSide.RIGHT, 1).withShown(DockSide.LEFT, 2)
      .copy(doubleTap = QuickFunctions.DEACTIVATE, hint = CalcHint.COUNT)
    assertEquals(expected, DockSettings.assignmentOf(r, 0, key0))
    assertEquals("migrated in the file", expected.encode(), r.readDock(0, key0))
    assertEquals(expected, DockSettings(r) { OpenRoot(0, key0) }.assignment())
    assertEquals("the other root is untouched", DockPackages.PRIVACY, DockSettings.assignmentOf(r, 1, key1))
  }

  @Test
  fun theOldNameOfAFunctionIsCarriedOverInBothRoots() {
    val r = two()
    val keys = listOf(key0, key1)
    val expected = listOf(
      DockPackages.PRIVACY.copy(doubleTap = QuickFunctions.DEACTIVATE),
      DockPackages.PRIVACY.copy(right = List(4) { null }, left = listOf(null, QuickFunctions.DEACTIVATE, null, null), leftShown = 1),
    )
    for (i in 0..1) r.writeDock(i, keys[i], expected[i].encode().replace("simplego.incognito/deactivate", "simplego.incognito/deactivated"))
    for (i in 0..1) {
      assertEquals(expected[i], DockSettings.assignmentOf(r, i, keys[i]))
      assertEquals("stored again under the new name", expected[i].encode(), r.readDock(i, keys[i]))
    }
  }

  @Test
  fun aBrokenTextReadsAsTheDefault() {
    val r = two()
    r.writeDock(0, key0, "v=9;nothing")
    assertEquals(DockPackages.PRIVACY, DockSettings(r) { OpenRoot(0, key0) }.assignment())
  }
}
