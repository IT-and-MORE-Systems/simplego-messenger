package chat.simplex.app.unlock

import chat.simplex.common.simplego.dock.QuickFunctions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** B36: the automatic lock has its own value per root, in the root's sealed record. */
class AutoLockTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private val key0 = fixtureKey("root-zero-key-for-the-tests")
  private val key1 = fixtureKey("root-one-key-for-the-tests")

  private fun two(): ProfileRoots = ProfileRoots(tmp.root, dbs).also {
    assertTrue(it.createUsed(0, key0, "First"))
    assertTrue(it.createUsed(1, key1, "Second"))
  }

  private fun setting(roots: ProfileRoots, open: OpenRoot?) = AutoLockSetting(roots) { open }

  private fun takenOver(doubleTap: String?): Int? {
    val r = ProfileRoots(tmp.newFolder(), dbs).also { assertTrue(it.createUsed(0, key0, "First")) }
    val s = setting(r, OpenRoot(0, key0))
    assertEquals("nothing taken over yet", AutoLock.NOT_TAKEN, s.code())
    s.takeOver(doubleTap)
    return s.code()
  }

  @Test
  fun theChoiceOfTheDoubleTapIsTakenOver() {
    assertEquals(AutoLock.STANDBY, takenOver(QuickFunctions.STANDBY))
    assertEquals(AutoLock.DEACTIVATED, takenOver(QuickFunctions.DEACTIVATE))
    assertEquals(AutoLock.STANDBY, takenOver(null))
    assertEquals(AutoLock.STANDBY, takenOver(QuickFunctions.MUTE))
  }

  @Test
  fun aLaterChangeOfTheDoubleTapChangesNothing() {
    val r = two()
    val zero = setting(r, OpenRoot(0, key0))
    zero.takeOver(QuickFunctions.DEACTIVATE)
    zero.takeOver(QuickFunctions.STANDBY)
    assertEquals(AutoLock.DEACTIVATED, zero.code())
    assertTrue(AutoLock.deactivates(zero.code(), QuickFunctions.STANDBY))
    assertTrue(zero.set(false))
    assertFalse(AutoLock.deactivates(zero.code(), QuickFunctions.DEACTIVATE))
    zero.takeOver(QuickFunctions.DEACTIVATE)
    assertEquals("a choice stays", AutoLock.STANDBY, zero.code())
  }

  @Test
  fun beforeItIsTakenOverALockFollowsTheDoubleTapAsBefore() {
    assertTrue(AutoLock.deactivates(AutoLock.NOT_TAKEN, QuickFunctions.DEACTIVATE))
    assertFalse(AutoLock.deactivates(AutoLock.NOT_TAKEN, QuickFunctions.STANDBY))
    assertFalse(AutoLock.deactivates(AutoLock.NOT_TAKEN, null))
  }

  @Test
  fun bothRootsHaveTheirOwnValue() {
    val r = two()
    val zero = setting(r, OpenRoot(0, key0))
    val one = setting(r, OpenRoot(1, key1))
    assertTrue(zero.set(true))
    assertTrue(one.set(false))
    assertEquals(AutoLock.DEACTIVATED, zero.code())
    assertEquals(AutoLock.STANDBY, one.code())
    // A new process reads the same from the files
    assertEquals(AutoLock.DEACTIVATED, setting(ProfileRoots(tmp.root, dbs), OpenRoot(0, key0)).code())
  }

  @Test
  fun hardModeIsAboveEverything() {
    for (code in listOf(AutoLock.NOT_TAKEN, AutoLock.STANDBY, AutoLock.DEACTIVATED, 7, null)) {
      assertTrue("$code", AutoLock.deactivates(code, null, hardMode = true))
    }
  }

  @Test
  fun anUnreadableRecordAndAnUnknownCodeAreStandby() {
    val r = two()
    // The key of the other root does not open this record, as random bytes do not
    val wrong = setting(r, OpenRoot(0, key1))
    assertNull(wrong.code())
    assertFalse(AutoLock.deactivates(wrong.code(), QuickFunctions.DEACTIVATE))
    wrong.takeOver(QuickFunctions.DEACTIVATE)
    assertEquals("an unreadable record is left alone", AutoLock.NOT_TAKEN, setting(r, OpenRoot(0, key0)).code())
    assertFalse(AutoLock.deactivates(7, QuickFunctions.DEACTIVATE))
  }

  @Test
  fun theValueKeepsTheRestOfTheRecordAndItsSize() {
    val r = two()
    r.writeState(0, key0, RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE, textStep = 3, groupsLeave = true))
    val size = r.recordFile(0).length()
    assertTrue(setting(r, OpenRoot(0, key0)).set(true))
    assertEquals(
      RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE, textStep = 3, groupsLeave = true, autoLock = AutoLock.DEACTIVATED),
      r.readState(0, key0)
    )
    assertEquals(size, r.recordFile(0).length())
    assertEquals(ProfileRoots.RECORD_BYTES.toLong(), r.recordFile(0).length())
  }

  @Test
  fun aRecordFromBeforeReadsAsNotTakenOver() {
    val r = two()
    // createUsed writes the default state, the same bytes as a record before B36
    assertEquals(RootState(), r.readState(0, key0))
    assertEquals(AutoLock.NOT_TAKEN, setting(r, OpenRoot(0, key0)).code())
  }

  @Test
  fun whileLockedNothingIsReadOrStored() {
    val r = two()
    val locked = setting(r, null)
    assertNull(locked.code())
    assertFalse(locked.set(true))
    locked.takeOver(QuickFunctions.DEACTIVATE)
    assertEquals(AutoLock.NOT_TAKEN, setting(r, OpenRoot(0, key0)).code())
  }
}
