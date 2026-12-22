package chat.simplex.app.vault

import chat.simplex.app.unlock.AppSettings
import chat.simplex.app.unlock.FakeDatabases
import chat.simplex.app.unlock.OpenRoot
import chat.simplex.app.unlock.ProfileRoots
import chat.simplex.app.unlock.RootState
import chat.simplex.app.unlock.fixtureKey
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.SecureRandom

/** "Remove" of the Vault (B35b): everything of the open root goes, also after an interruption, and nothing else. */
class VaultRemovalTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private val random = SecureRandom()
  private val keys = listOf(fixtureKey("root-zero-key-for-the-tests"), fixtureKey("root-one-key-for-the-tests"))
  private val notesCleared = mutableListOf<Int>()

  private fun two(): ProfileRoots = ProfileRoots(tmp.root, dbs).also {
    assertTrue(it.createUsed(0, keys[0], "First"))
    assertTrue(it.createUsed(1, keys[1], "Second"))
  }

  private fun store(r: ProfileRoots, root: Int) = VaultStore.open(r.vaultDir(root), VaultCrypto.vaultKey(keys[root]), random, FakeCore().crypto)

  /** A folder, an item in it, a note and a chosen view in the Vault of [root]. */
  private fun fill(r: ProfileRoots, root: Int) = store(r, root).run {
    val folder = mkdir(VaultSection.FILES, null, "Folder")
    val content = ByteArray(5000).also { random.nextBytes(it) }
    add(VaultSection.FILES, folder.id, "item", VaultItemType.FILE, content.size.toLong(), 1L, 7L, 9L, false, ByteArrayInputStream(content), autoChatItemId = 9L)
    createNote(null, "Note", "a text", 1L)
    setView(VaultSection.FILES, VaultIndex.VIEW_GRID)
    close()
  }

  /** Every file and folder of the Vault of [root] with its content. */
  private fun content(r: ProfileRoots, root: Int): Map<String, List<Byte>?> =
    r.vaultDir(root).walkTopDown().associate { it.relativeTo(r.vaultDir(root)).path to if (it.isFile) it.readBytes().toList() else null }

  private fun shape(dir: File): Map<String, Long> = dir.walkTopDown().associate { it.relativeTo(dir).path to if (it.isFile) it.length() else -1L }

  private fun assertNeverUsed(r: ProfileRoots, root: Int) {
    val unused = tmp.newFolder().also { VaultStore.ensureShape(it) }
    assertEquals("the shape of a Vault that was never used", shape(unused), shape(r.vaultDir(root)))
    assertNull("no index opens", VaultCrypto.openIndex(VaultCrypto.vaultKey(keys[root]), File(r.vaultDir(root), VaultStore.INDEX).readBytes()))
    assertNull(VaultCrypto.openIndex(VaultCrypto.vaultKey(keys[root]), File(r.vaultDir(root), VaultStore.BACKUP).readBytes()))
  }

  private fun removal(r: ProfileRoots, notes: (Int) -> Boolean = { notesCleared.add(it) }) = VaultRemoval(r, notes)

  private fun settings(r: ProfileRoots, root: Int) = AppSettings(r) { OpenRoot(root, keys[root]) }

  @Test
  fun aRemovalLeavesAVaultThatWasNeverUsedAndTheOtherRootAlone() {
    for (root in 0..1) {
      tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
      notesCleared.clear()
      val r = two()
      fill(r, 0)
      fill(r, 1)
      val other = content(r, 1 - root)
      val otherState = r.readState(1 - root, keys[1 - root])
      assertTrue(settings(r, root).set(SgApps.VAULT, SgAppState.ABSENT))
      assertTrue(removal(r).isPending(root, keys[root]))
      assertTrue(removal(r).finish(root, keys[root]))
      assertNeverUsed(r, root)
      assertEquals(listOf(root), notesCleared)
      assertTrue(removal(r).isRemoved(root, keys[root]))
      assertFalse(removal(r).isPending(root, keys[root]))
      assertEquals("the other root's Vault is untouched", other, content(r, 1 - root))
      assertEquals(otherState, r.readState(1 - root, keys[1 - root]))
    }
  }

  @Test
  fun aRemovalThatWasCutShortIsFinishedAtTheNextUnlock() {
    class Killed : IOException()
    // The process ends before anything, after the index, after one of the blobs, and with everything deleted but no shape
    val cuts: List<(File) -> Unit> = listOf(
      { },
      { d -> File(d, VaultStore.INDEX).delete() },
      { d -> listOf(VaultStore.INDEX, VaultStore.BACKUP).forEach { File(d, it).delete() }; File(d, VaultStore.BLOBS).listFiles()!!.first().delete() },
      { d -> d.deleteRecursively() },
    )
    for (cut in cuts) {
      tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
      val r = two()
      fill(r, 0)
      assertTrue(settings(r, 0).set(SgApps.VAULT, SgAppState.ABSENT))
      assertFalse(VaultRemoval(r, { throw AssertionError("the notes come after the files") }) { cut(r.vaultDir(it)); throw Killed() }.finish(0, keys[0]))
      // A new process
      val again = ProfileRoots(tmp.root, dbs)
      assertTrue("still to be done", removal(again).isPending(0, keys[0]))
      assertFalse("it is not switched on before", settings(again, 0).set(SgApps.VAULT, SgAppState.ACTIVE))
      assertTrue(removal(again).finish(0, keys[0]))
      assertNeverUsed(again, 0)
      assertTrue(settings(again, 0).set(SgApps.VAULT, SgAppState.ACTIVE))
    }
  }

  @Test
  fun notesTheCoreCouldNotDeleteAreDeletedNextTime() {
    val r = two()
    fill(r, 0)
    assertTrue(settings(r, 0).set(SgApps.VAULT, SgAppState.ABSENT))
    assertFalse(removal(r) { false }.finish(0, keys[0]))
    assertNeverUsed(r, 0)
    assertTrue(removal(r).isPending(0, keys[0]))
    assertFalse(removal(r) { throw IllegalStateException("no core") }.finish(0, keys[0]))
    assertTrue(removal(r).isPending(0, keys[0]))
    assertTrue(removal(r).finish(0, keys[0]))
    assertEquals(listOf(0), notesCleared)
    assertFalse(removal(r).isPending(0, keys[0]))
  }

  @Test
  fun onAgainItStartsEmpty() {
    val r = two()
    fill(r, 0)
    val zero = settings(r, 0)
    assertTrue(zero.set(SgApps.VAULT, SgAppState.ABSENT))
    assertTrue(removal(r).finish(0, keys[0]))
    assertTrue(zero.set(SgApps.VAULT, SgAppState.ACTIVE))
    assertFalse(removal(r).isRemoved(0, keys[0]))
    val s = store(r, 0)
    assertTrue(s.items().isEmpty())
    assertTrue(VaultSection.values().all { s.folders(it).isEmpty() && s.view(it) == null })
    assertFalse("a file filed before can be filed again", s.isAutoFiled(9L))
    s.close()
  }

  @Test
  fun switchedOffNothingIsDeleted() {
    val r = two()
    fill(r, 0)
    val before = content(r, 0)
    assertTrue(settings(r, 0).set(SgApps.VAULT, SgAppState.INSTALLED))
    assertTrue(removal(r) { throw AssertionError("no removal") }.finish(0, keys[0]))
    assertEquals(before, content(r, 0))
    assertFalse(removal(r).isRemoved(0, keys[0]))
  }

  @Test
  fun theOtherSettingsOfTheRootStay() {
    val r = two()
    r.writeState(0, keys[0], RootState(contactsByName = true, muted = true, textStep = 3, appOrder = listOf(2, 1)))
    assertTrue(settings(r, 0).set(SgApps.VAULT, SgAppState.ABSENT))
    assertTrue(removal(r).finish(0, keys[0]))
    assertEquals(RootState(contactsByName = true, muted = true, textStep = 3, appOrder = listOf(2, 1), vaultApp = RootState.APP_REMOVED), r.readState(0, keys[0]))
  }
}
