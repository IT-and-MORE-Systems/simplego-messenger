package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** B33: the keyboard's vibration switch and Recent emojis, per root, sealed, removed with the profile. */
class TypingSettingsTest {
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
  fun vibrationIsOnByDefaultAndPerRoot() {
    val r = two()
    val zero = TypingSettings(r) { OpenRoot(0, key0) }
    val one = TypingSettings(r) { OpenRoot(1, key1) }
    assertTrue(zero.haptics.isOn())
    assertTrue(one.haptics.isOn())
    assertTrue(zero.haptics.set(false))
    assertFalse(zero.haptics.isOn())
    assertTrue(one.haptics.isOn())
    // In the sealed record, next to the other switches
    assertTrue(r.readState(0, key0)!!.typingHapticsOff)
    assertFalse(r.readState(1, key1)!!.typingHapticsOff)
  }

  @Test
  fun aRecordFromBeforeB33Vibrates() {
    val r = two()
    r.writeState(0, key0, RootState(statusBarOff = true))
    assertTrue(TypingSettings(r) { OpenRoot(0, key0) }.haptics.isOn())
  }

  @Test
  fun lockedNothingIsReadOrStored() {
    val r = two()
    val locked = TypingSettings(r) { null }
    assertFalse(locked.haptics.set(false))
    assertNull(locked.addRecent("\uD83D\uDE00"))
    assertEquals(emptyList<String>(), locked.recent())
  }

  @Test
  fun recentIsPerRootAndTheSecondShowsNothingOfTheFirst() {
    val r = two()
    val zero = TypingSettings(r) { OpenRoot(0, key0) }
    val one = TypingSettings(r) { OpenRoot(1, key1) }
    zero.addRecent("\uD83D\uDE00")
    zero.addRecent("\uD83D\uDC4D\uD83C\uDFFD")
    zero.addRecent("\uD83C\uDDE9\uD83C\uDDEA")
    assertEquals(listOf("\uD83C\uDDE9\uD83C\uDDEA", "\uD83D\uDC4D\uD83C\uDFFD", "\uD83D\uDE00"), zero.recent())
    assertEquals(emptyList<String>(), one.recent())
    // The other root's key does not open the file
    assertEquals(emptyList<String>(), r.readRecent(0, key1))
  }

  @Test
  fun recentKeeps32AndTheFileKeepsItsSize() {
    val r = two()
    val zero = TypingSettings(r) { OpenRoot(0, key0) }
    val size = r.typingFile(0).length()
    assertEquals(ProfileRoots.TYPING_BYTES.toLong(), size)
    // The longest emojis of the table: family sequences of 25 bytes
    val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
    for (i in 0 until 40) zero.addRecent(if (i % 2 == 0) family + "$i" else "\uD83D\uDE00$i")
    val recent = zero.recent()
    assertEquals(32, recent.size)
    assertEquals("\uD83D\uDE0039", recent.first())
    assertEquals(size, r.typingFile(0).length())
    assertEquals(r.typingFile(0).length(), r.typingFile(1).length())
  }

  @Test
  fun anUnusedRootHasATypingFileOfTheSameSize() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUnused(0))
    assertTrue(r.createUsed(1, key1, "Second"))
    assertEquals(r.typingFile(1).length(), r.typingFile(0).length())
    assertEquals(emptyList<String>(), r.readRecent(0, key0))
  }

  @Test
  fun recentGoesWithTheProfile() {
    val r = two()
    val zero = TypingSettings(r) { OpenRoot(0, key0) }
    zero.addRecent("\uD83D\uDE00")
    r.deleteDatabase(0)
    assertEquals(emptyList<String>(), r.readRecent(0, key0))
    assertEquals(ProfileRoots.TYPING_BYTES.toLong(), r.typingFile(0).length())
    zero.addRecent("\uD83D\uDE03")
    r.delete(0)
    assertFalse(r.typingFile(0).exists())
  }

  @Test
  fun aRootWithoutATypingFileGetsOne() {
    val r = two()
    r.typingFile(1).delete()
    r.ensurePresent(1)
    assertEquals(ProfileRoots.TYPING_BYTES.toLong(), r.typingFile(1).length())
    // Random bytes: the root's key does not open them, Recent reads as empty
    assertEquals(emptyList<String>(), r.readRecent(1, key1))
    r.typingFile(0).delete()
    r.ensureTyping(0, key0)
    assertEquals(emptyList<String>(), r.readRecent(0, key0))
    assertEquals(ProfileRoots.TYPING_BYTES.toLong(), r.typingFile(0).length())
  }
}
