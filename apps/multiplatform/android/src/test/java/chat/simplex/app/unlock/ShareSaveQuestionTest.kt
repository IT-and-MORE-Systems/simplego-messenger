package chat.simplex.app.unlock

import chat.simplex.app.vault.Vault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** "Don't ask again" before sharing or saving a chat file (B32): per root, per kind, in the sealed record, asking by default. */
class ShareSaveQuestionTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private val key0 = fixtureKey("root-zero-key-for-the-tests")
  private val key1 = fixtureKey("root-one-key-for-the-tests")

  private fun share(roots: ProfileRoots, open: OpenRoot?) = Vault.shareNoAskSetting(roots) { open }
  private fun save(roots: ProfileRoots, open: OpenRoot?) = Vault.saveNoAskSetting(roots) { open }

  @Test
  fun everyRootAsksByDefaultForBothKinds() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    assertTrue(r.createUsed(1, key1, "Second"))
    for ((index, key) in listOf(0 to key0, 1 to key1)) {
      assertFalse(share(r, OpenRoot(index, key)).isOn())
      assertFalse(save(r, OpenRoot(index, key)).isOn())
    }
  }

  @Test
  fun theChoiceBelongsToTheRootAndToTheKind() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    assertTrue(r.createUsed(1, key1, "Second"))
    assertTrue(share(r, OpenRoot(0, key0)).set(true))
    assertTrue(share(r, OpenRoot(0, key0)).isOn())
    // The other kind of the same root and the same kind of the other root still ask
    assertFalse(save(r, OpenRoot(0, key0)).isOn())
    assertFalse(share(r, OpenRoot(1, key1)).isOn())
    assertTrue(save(r, OpenRoot(1, key1)).set(true))
    assertTrue(save(r, OpenRoot(1, key1)).isOn())
    assertFalse(save(r, OpenRoot(0, key0)).isOn())
    assertTrue(share(r, OpenRoot(0, key0)).isOn())
  }

  @Test
  fun theChoiceKeepsTheRestOfTheRecordAndItsSize() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    r.writeState(0, key0, RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE, metaCleanOn = true, contactsByName = true))
    val size = r.recordFile(0).length()
    assertTrue(save(r, OpenRoot(0, key0)).set(true))
    assertEquals(
      RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE, metaCleanOn = true, contactsByName = true, saveNoAsk = true),
      r.readState(0, key0)
    )
    assertEquals(size, r.recordFile(0).length())
  }

  @Test
  fun whileLockedItAsksAndCannotBeSet() {
    val r = ProfileRoots(tmp.root, dbs)
    assertTrue(r.createUsed(0, key0, "First"))
    assertFalse(share(r, null).isOn())
    assertFalse(share(r, null).set(true))
    assertEquals(RootState(), r.readState(0, key0))
  }
}
