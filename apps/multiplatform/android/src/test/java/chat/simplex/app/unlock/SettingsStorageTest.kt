package chat.simplex.app.unlock

import chat.simplex.common.simplego.text.SgTextStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** B36: the text size page's choice and the size of the chat history of a root. */
class SettingsStorageTest {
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
  fun theFirstTapStoresAChoiceAndFromThenOnOnlyThatCounts() {
    val r = two()
    val setting = TextStepSetting(r) { OpenRoot(0, key0) }
    assertNull(setting.chosen())
    // Android's font size decides while nothing is chosen
    assertEquals(SgTextStep.EXTRA_LARGE, SgTextStep.inForce(setting.chosen(), 1.3f))
    // Choosing the step that is marked already stores it too
    assertTrue(setting.set(SgTextStep.EXTRA_LARGE))
    assertEquals(SgTextStep.EXTRA_LARGE, setting.chosen())
    assertEquals("Android's font size changed afterwards changes nothing", SgTextStep.EXTRA_LARGE, SgTextStep.inForce(setting.chosen(), 1f))
    assertTrue(setting.set(SgTextStep.SMALL))
    assertEquals(SgTextStep.SMALL, SgTextStep.inForce(setting.chosen(), 1.3f))
    assertNull("the other root has its own", TextStepSetting(r) { OpenRoot(1, key1) }.chosen())
  }

  @Test
  fun theHistoryIsTheDatabaseFilesWithTheirJournals() {
    val r = two()
    // createUsed made two files of 4096 bytes each
    assertEquals(8192L, r.historyBytes(0))
    val db = r.databaseFiles(0)
    File(db[0].path + "-wal").writeBytes(ByteArray(100))
    File(db[0].path + "-shm").writeBytes(ByteArray(20))
    File(db[1].path + "-journal").writeBytes(ByteArray(3))
    // Not part of the history: backups, exports and the root's records
    File(db[0].path + ".bak").writeBytes(ByteArray(1000))
    File(db[0].path + ".exported").writeBytes(ByteArray(1000))
    assertEquals(8192L + 123L, r.historyBytes(0))
    assertEquals("the other root counts its own", 8192L, r.historyBytes(1))
  }
}
