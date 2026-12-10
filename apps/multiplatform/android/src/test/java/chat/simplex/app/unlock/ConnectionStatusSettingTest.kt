package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The setting "Connection status" (B28): per root, in its sealed record, on by default. */
class ConnectionStatusSettingTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private val key0 = fixtureKey("root-zero-key-for-the-tests")
  private val key1 = fixtureKey("root-one-key-for-the-tests")

  private fun setting(roots: ProfileRoots, open: OpenRoot?) = ConnectionStatusSetting(roots) { open }

  @Test
  fun eachRootHasItsOwnValueOnByDefault() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    assertTrue(r.createUsed(1, key1, "Second"))
    val zero = setting(r, OpenRoot(0, key0))
    val one = setting(r, OpenRoot(1, key1))
    assertTrue(zero.isOn())
    assertTrue(one.isOn())
    assertTrue(one.set(false))
    assertFalse(one.isOn())
    assertTrue("the other root keeps its value", zero.isOn())
    assertTrue(one.set(true))
    assertTrue(one.isOn())
  }

  @Test
  fun theSettingKeepsTheRestOfTheRecordAndItsSize() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    r.writeState(0, key0, RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE))
    val size = r.recordFile(0).length()
    assertTrue(setting(r, OpenRoot(0, key0)).set(false))
    assertEquals(RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE, statusBarOff = true), r.readState(0, key0))
    assertEquals("written the same way: the record keeps its size", size, r.recordFile(0).length())
    assertEquals(ProfileRoots.RECORD_BYTES.toLong(), r.recordFile(0).length())
  }

  @Test
  fun aRecordFromBeforeTheSettingReadsAsOn() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    // createUsed writes the default state, the same bytes as a record before B28
    assertEquals(RootState(), r.readState(0, key0))
    assertTrue(setting(r, OpenRoot(0, key0)).isOn())
  }

  @Test
  fun whileLockedItReadsOnAndCannotBeSet() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    val locked = setting(r, null)
    assertTrue(locked.isOn())
    assertFalse(locked.set(false))
    assertEquals(RootState(), r.readState(0, key0))
  }
}
