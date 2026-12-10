package chat.simplex.app.vault

import chat.simplex.app.unlock.FakeDatabases
import chat.simplex.app.unlock.ProfileRoots
import chat.simplex.app.unlock.RootRecordCipher
import chat.simplex.app.unlock.RootState
import chat.simplex.app.unlock.fixtureKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom

/** The Vault store of B29: sections, index operations, its cryptography, padding and the filing rules. */
class VaultStoreTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val random = SecureRandom()
  private val key = VaultCrypto.vaultKey(fixtureKey("root-zero-key-for-the-tests"))
  private val otherKey = VaultCrypto.vaultKey(fixtureKey("root-one-key-for-the-tests"))

  private fun dir() = File(tmp.root, "files/vault")

  private fun store(d: File = dir(), k: ByteArray = key) = VaultStore.open(d, k, random)

  private fun bytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

  private fun VaultStore.addBytes(section: VaultSection, folder: Long?, content: ByteArray, chatItem: Long? = null, disappearing: Boolean = false): VaultItem =
    add(section, folder, "item", VaultItemType.FILE, content.size.toLong(), 1L, 7L, chatItem, disappearing, ByteArrayInputStream(content))!!

  private fun VaultStore.readAll(id: Long): ByteArray = open(id).use { it.readBytes() }

  private fun blobFiles(d: File = dir()) = File(d, VaultStore.BLOBS).listFiles()!!.toList()

  // Sections

  @Test
  fun theVaultHasSixSections() {
    assertEquals(listOf("Photos", "Videos", "Notes", "Files", "Voice messages", "Audio"), VaultSection.values().map { it.label })
    assertEquals(VaultSection.VOICE, VaultSection.named("voice messages"))
    assertEquals(VaultSection.VOICE, VaultSection.named("VOICE"))
    val s = store()
    VaultSection.values().forEach { assertEquals(VaultListing(emptyList(), emptyList()), s.list(it, null)) }
    assertEquals(6, s.stats().items.size)
  }

  // Index operations

  @Test
  fun foldersAndItemsCanBeMadeRenamedMovedCopiedAndDeleted() {
    val s = store()
    val a = s.mkdir(VaultSection.PHOTOS, null, "Album")
    val b = s.mkdir(VaultSection.PHOTOS, a.id, "Inner")
    val content = bytes(1000)
    val item = s.addBytes(VaultSection.PHOTOS, b.id, content)
    s.rename(a.id, "Holidays")
    s.rename(item.id, "Beach")
    assertEquals("Holidays", s.folder(a.id)!!.name)
    assertEquals("Beach", s.item(item.id)!!.name)

    s.move(item.id, a.id)
    assertEquals(a.id, s.item(item.id)!!.folder)
    s.move(b.id, null)
    assertNull(s.folder(b.id)!!.parent)

    val copy = s.copy(item.id, b.id)
    assertArrayEquals(content, s.readAll(copy))
    assertTrue("a copy has a blob of its own", s.item(copy)!!.blob != s.item(item.id)!!.blob)
    s.delete(item.id)
    assertArrayEquals("deleting one copy leaves the other", content, s.readAll(copy))

    val folderCopy = s.copy(b.id, a.id)
    val inside = s.list(VaultSection.PHOTOS, folderCopy)
    assertEquals(1, inside.items.size)
    assertArrayEquals(content, s.readAll(inside.items[0].id))
    assertEquals(2, blobFiles().size)

    // The changes are in the index on disk
    s.close()
    val again = store()
    assertEquals("Holidays", again.folder(a.id)!!.name)
    assertEquals(folderCopy, again.list(VaultSection.PHOTOS, a.id).folders.single().id)
  }

  @Test
  fun deletingAFolderDeletesEverythingInIt() {
    val s = store()
    val top = s.mkdir(VaultSection.FILES, null, "Top")
    val mid = s.mkdir(VaultSection.FILES, top.id, "Mid")
    val low = s.mkdir(VaultSection.FILES, mid.id, "Low")
    s.addBytes(VaultSection.FILES, top.id, bytes(10))
    s.addBytes(VaultSection.FILES, mid.id, bytes(20))
    s.addBytes(VaultSection.FILES, low.id, bytes(30))
    val keep = s.addBytes(VaultSection.FILES, null, bytes(40))
    assertEquals(4, blobFiles().size)
    s.delete(top.id)
    assertNull(s.folder(mid.id))
    assertNull(s.folder(low.id))
    assertEquals(listOf(keep.id), s.list(VaultSection.FILES, null).items.map { it.id })
    assertEquals(listOf(keep.blob), blobFiles().map { it.name })
  }

  @Test
  fun aFolderCannotGoIntoItselfOrIntoAnotherSection() {
    val s = store()
    val a = s.mkdir(VaultSection.FILES, null, "A")
    val b = s.mkdir(VaultSection.FILES, a.id, "B")
    val photos = s.mkdir(VaultSection.PHOTOS, null, "P")
    expectRefused { s.move(a.id, b.id) }
    expectRefused { s.move(a.id, a.id) }
    expectRefused { s.copy(a.id, b.id) }
    expectRefused { s.move(a.id, photos.id) }
    expectRefused { s.mkdir(VaultSection.FILES, photos.id, "X") }
    // The top of another section: refused, the node stays where it was
    expectRefused { s.move(b.id, null, VaultSection.PHOTOS) }
    expectRefused { s.copy(b.id, null, VaultSection.PHOTOS) }
    assertEquals(a.id, s.folder(b.id)!!.parent)
    s.move(b.id, null, VaultSection.FILES)
    assertNull(s.folder(b.id)!!.parent)
    expectRefused { s.rename(a.id, "   ") }
  }

  @Test
  fun notesAreCreatedEditedAndDeletedInNotes() {
    val s = store()
    val n = s.createNote(null, "Shopping", "milk", 5L)
    assertEquals(VaultSection.NOTES, n.section)
    assertEquals("milk", String(s.readAll(n.id)))
    s.editNote(n.id, "milk and bread", 6L)
    assertEquals("milk and bread", String(s.readAll(n.id)))
    assertEquals(1, blobFiles().size)
    s.delete(n.id)
    assertTrue(blobFiles().isEmpty())
  }

  // Cryptography

  @Test
  fun blobsRoundTripAtEverySizeAroundTheChunks() {
    val s = store()
    for (n in listOf(0, 1, VaultCrypto.CHUNK_PLAIN - 1, VaultCrypto.CHUNK_PLAIN, VaultCrypto.CHUNK_PLAIN + 1, 3 * VaultCrypto.CHUNK_PLAIN + 7, 1024 * 1024 + 3)) {
      val content = bytes(n)
      val item = s.addBytes(VaultSection.FILES, null, content)
      assertArrayEquals("size $n", content, s.readAll(item.id))
      assertEquals(VaultCrypto.blobBytes(n.toLong()), File(File(dir(), VaultStore.BLOBS), item.blob).length())
    }
  }

  @Test
  fun aChangedBlobIsRefused() {
    val s = store()
    val item = s.addBytes(VaultSection.FILES, null, bytes(3 * VaultCrypto.CHUNK_PLAIN))
    val f = File(File(dir(), VaultStore.BLOBS), item.blob)
    val good = f.readBytes()

    // A flipped byte in the content
    f.writeBytes(good.copyOf().also { it[100] = (it[100].toInt() xor 1).toByte() })
    expectUnreadable { s.readAll(item.id) }
    // A flipped byte in the padding after the content (the last chunk)
    f.writeBytes(good.copyOf().also { it[it.size - 20] = (it[it.size - 20].toInt() xor 1).toByte() })
    expectUnreadable { s.readAll(item.id) }
    // Two chunks swapped
    val c = VaultCrypto.CHUNK_BYTES
    f.writeBytes(good.copyOfRange(c, 2 * c) + good.copyOfRange(0, c) + good.copyOfRange(2 * c, good.size))
    expectUnreadable { s.readAll(item.id) }
    // Cut off
    f.writeBytes(good.copyOfRange(0, good.size - c))
    expectUnreadable { s.readAll(item.id) }
    // Back as it was
    f.writeBytes(good)
    assertEquals(3 * VaultCrypto.CHUNK_PLAIN, s.readAll(item.id).size)
  }

  @Test
  fun anotherItemsKeyDoesNotOpenABlob() {
    val a = bytes(500)
    val out = ByteArrayOutputStream()
    VaultCrypto.writeBlob(bytes(32), bytes(7), a.size.toLong(), ByteArrayInputStream(a), out)
    val blob = out.toByteArray()
    expectUnreadable { VaultCrypto.BlobInputStream(ByteArrayInputStream(blob), bytes(32), bytes(7), a.size.toLong(), blob.size.toLong()).readBytes() }
  }

  @Test
  fun theIndexOpensOnlyWithItsKeyAndAChangedIndexIsRefused() {
    val s = store()
    s.mkdir(VaultSection.PHOTOS, null, "First")
    s.mkdir(VaultSection.PHOTOS, null, "Second")
    s.close()
    val cur = File(dir(), VaultStore.INDEX)
    val bak = File(dir(), VaultStore.BACKUP)
    assertNull(VaultCrypto.openIndex(otherKey, cur.readBytes()))
    assertNotNull(VaultCrypto.openIndex(key, cur.readBytes()))

    // A changed index: the generation before it is used, the change is refused
    val sealed = cur.readBytes()
    cur.writeBytes(sealed.copyOf().also { it[50] = (it[50].toInt() xor 1).toByte() })
    assertNull(VaultCrypto.openIndex(key, cur.readBytes()))
    val back = store()
    assertEquals(listOf("First"), back.list(VaultSection.PHOTOS, null).folders.map { it.name })
    // The damaged file was replaced by the backup's content, and the backup stayed
    assertNotNull(VaultCrypto.openIndex(key, cur.readBytes()))
    assertNotNull(VaultCrypto.openIndex(key, bak.readBytes()))
  }

  @Test
  fun aStoreOpenedWithAnotherKeyIsEmptyAndTheItemsOfTheOtherKeyCannotBeRead() {
    val s = store()
    val secret = bytes(2000)
    s.addBytes(VaultSection.FILES, null, secret)
    s.close()
    // As the Vault of a root that is opened for the first time (its index is random bytes)
    val other = store(k = otherKey)
    assertEquals(0, other.stats().items.values.sum())
    assertTrue("blobs that no index names are gone", blobFiles().isEmpty())
  }

  @Test
  fun aClosedStoreRefusesEverythingAndARekeyedIndexOpensWithTheNewKey() {
    val s = store()
    val item = s.addBytes(VaultSection.FILES, null, bytes(10))
    s.rekey(otherKey)
    s.close()
    expectRefused { s.list(VaultSection.FILES, null) }
    expectRefused { s.readAll(item.id) }
    assertNull(VaultCrypto.openIndex(key, File(dir(), VaultStore.INDEX).readBytes()))
    assertNull(VaultCrypto.openIndex(key, File(dir(), VaultStore.BACKUP).readBytes()))
    val again = store(k = otherKey)
    assertEquals(10, again.readAll(item.id).size)
  }

  @Test
  fun aFailedWriteLeavesNoItemAndNoBlob() {
    val s = store()
    val before = File(dir(), VaultStore.INDEX).readBytes()
    // The source ends before its size, as a read that fails half way (or a disk that is full)
    val broken = object : InputStream() {
      var n = 0
      override fun read(): Int = if (n++ < 70_000) 1 else throw IOException("no space left")
    }
    try {
      s.add(VaultSection.FILES, null, "big", VaultItemType.FILE, 200_000, 1L, 1L, 2L, false, broken, autoChatItemId = 2L)
      fail("the write should fail")
    } catch (e: IOException) {}
    assertEquals(0, s.stats().items.values.sum())
    assertFalse(s.isAutoFiled(2L))
    assertTrue(blobFiles().isEmpty())
    assertArrayEquals("the index on disk is unchanged", before, File(dir(), VaultStore.INDEX).readBytes())
  }

  @Test
  fun anInterruptedBlobIsRemovedAtTheNextOpen() {
    val s = store()
    s.close()
    File(File(dir(), VaultStore.BLOBS), "0123456789abcdef.part").writeBytes(bytes(100))
    File(File(dir(), VaultStore.BLOBS), "feedfacefeedface").writeBytes(bytes(100))
    store()
    assertTrue(blobFiles().isEmpty())
  }

  // Padding

  @Test
  fun blobsArePaddedTo64KiBBelowOneMiBThenToOneMiB() {
    val k = 64L * 1024
    val m = 1024L * 1024
    assertEquals(k, VaultCrypto.blobBytes(0))
    assertEquals(k, VaultCrypto.blobBytes(1))
    assertEquals(k, VaultCrypto.blobBytes(VaultCrypto.CHUNK_PLAIN.toLong()))
    assertEquals(2 * k, VaultCrypto.blobBytes(VaultCrypto.CHUNK_PLAIN + 1L))
    assertEquals(15 * k, VaultCrypto.blobBytes(15L * VaultCrypto.CHUNK_PLAIN))
    assertEquals(m, VaultCrypto.blobBytes(15L * VaultCrypto.CHUNK_PLAIN + 1))
    assertEquals(m, VaultCrypto.blobBytes(16L * VaultCrypto.CHUNK_PLAIN))
    assertEquals(2 * m, VaultCrypto.blobBytes(16L * VaultCrypto.CHUNK_PLAIN + 1))
    assertEquals(3 * m, VaultCrypto.blobBytes(2 * m + 5))
  }

  @Test
  fun theIndexIsPaddedToSteps() {
    val s = store()
    assertEquals(VaultCrypto.INDEX_STEP.toLong(), File(dir(), VaultStore.INDEX).length())
    repeat(300) { s.mkdir(VaultSection.FILES, null, "A folder with a fairly long name number $it") }
    val len = File(dir(), VaultStore.INDEX).length()
    assertTrue(len > VaultCrypto.INDEX_STEP)
    assertEquals(0L, len % VaultCrypto.INDEX_STEP)
  }

  // Filing

  private fun attachment(kind: AttachmentKind, chatItem: Long = 11L, contact: Long? = 3L, group: Boolean = false, disappearing: Boolean = false) =
    ReceivedAttachment(chatItem, contact, "Anna", group, kind, "file.bin", 1000L, disappearing)

  private fun file(s: VaultStore, a: ReceivedAttachment, on: Boolean = true, content: ByteArray = bytes(100)) =
    VaultFiling.file(s, a, on, content.size.toLong(), content.copyOf(minOf(content.size, VaultContent.HEAD_BYTES))) { ByteArrayInputStream(content) }

  /** Random content and the name file.bin: neither content nor extension says anything, so it goes by how it was sent. */
  @Test
  fun unrecognisedContentGoesByHowItWasSent() {
    assertEquals(VaultSection.PHOTOS, VaultFiling.section(AttachmentKind.PICTURE))
    assertEquals(VaultSection.VIDEOS, VaultFiling.section(AttachmentKind.VIDEO))
    assertEquals(VaultSection.VOICE, VaultFiling.section(AttachmentKind.VOICE))
    assertEquals(VaultSection.FILES, VaultFiling.section(AttachmentKind.FILE))
    val s = store()
    AttachmentKind.values().forEachIndexed { i, k -> assertNotNull(file(s, attachment(k, chatItem = 100L + i)).first) }
    for (section in listOf(VaultSection.PHOTOS, VaultSection.VIDEOS, VaultSection.VOICE, VaultSection.FILES)) {
      val folder = s.list(section, null).folders.single()
      assertEquals("Anna", folder.name)
      assertEquals(VaultFolderKind.CONTACT, folder.kind)
      assertEquals(1, s.list(section, folder.id).items.size)
    }
    assertEquals(VaultListing(emptyList(), emptyList()), s.list(VaultSection.NOTES, null))
  }

  @Test
  fun aChatItemIsFiledOnceAlsoAfterItsCopyWasDeleted() {
    val s = store()
    val (first, d1) = file(s, attachment(AttachmentKind.PICTURE))
    assertEquals(VaultFiling.Decision.FILE, d1)
    assertEquals(VaultFiling.Decision.ALREADY_FILED, file(s, attachment(AttachmentKind.PICTURE)).second)
    s.delete(first!!.id)
    assertEquals(VaultFiling.Decision.ALREADY_FILED, file(s, attachment(AttachmentKind.PICTURE)).second)
    assertEquals(0, s.stats().items.values.sum())
  }

  @Test
  fun theContactFolderIsMadeOnceAndKeepsItsName() {
    val s = store()
    file(s, attachment(AttachmentKind.PICTURE, chatItem = 1))
    val folder = s.list(VaultSection.PHOTOS, null).folders.single()
    s.rename(folder.id, "Anna (work)")
    // The contact was renamed in the meantime: the folder stays
    file(s, attachment(AttachmentKind.PICTURE, chatItem = 2).copy(contactName = "Anna B."))
    val folders = s.list(VaultSection.PHOTOS, null).folders
    assertEquals(listOf("Anna (work)"), folders.map { it.name })
    assertEquals(2, s.list(VaultSection.PHOTOS, folder.id).items.size)
  }

  @Test
  fun anAttachmentOfADisappearingMessageIsFiledAndMarked() {
    val s = store()
    val item = file(s, attachment(AttachmentKind.PICTURE, disappearing = true)).first!!
    assertTrue(item.disappearing)
    assertTrue(item.auto)
    assertEquals(1, s.stats().disappearing)
    s.close()
    assertTrue(store().item(item.id)!!.disappearing)
  }

  @Test
  fun withTheSwitchOffOrFromAGroupNothingIsFiled() {
    val s = store()
    assertEquals(VaultFiling.Decision.SWITCH_OFF, file(s, attachment(AttachmentKind.PICTURE), on = false).second)
    assertEquals(VaultFiling.Decision.GROUP, file(s, attachment(AttachmentKind.PICTURE, chatItem = 2, group = true)).second)
    assertEquals(VaultFiling.Decision.NO_CONTACT, file(s, attachment(AttachmentKind.PICTURE, chatItem = 3, contact = null)).second)
    assertEquals(0, s.stats().items.values.sum())
    assertTrue(s.list(VaultSection.PHOTOS, null).folders.isEmpty())
    assertFalse("switched off, the chat item is not recorded as filed", s.isAutoFiled(11L))
  }

  @Test
  fun savingByHandMakesASecondItemOfAFiledAttachment() {
    val s = store()
    val content = bytes(300)
    val a = attachment(AttachmentKind.PICTURE)
    file(s, a, content = content)
    val own = s.mkdir(VaultSection.PHOTOS, null, "Mine")
    val saved = VaultFiling.save(s, a, VaultSection.PHOTOS, own.id, content.size.toLong(), content.copyOf(16)) { ByteArrayInputStream(content) }
    assertFalse(saved.auto)
    assertEquals(2, s.stats().items[VaultSection.PHOTOS])
    assertArrayEquals(content, s.readAll(saved.id))
  }

  // The switch and the shape of both roots

  @Test
  fun aRootRecordFromBeforeB29ReadsTheSwitchAsOn() {
    val r = ProfileRoots(tmp.root, FakeDatabases())
    val dk = fixtureKey("root-zero-key-for-the-tests")
    assertTrue(r.createUsed(0, dk, "First"))
    // A record as B28 wrote it: version 1, the B28 byte set, byte 5 zero
    val plain = ByteArray(ProfileRoots.RECORD_PLAIN_BYTES).also { it[0] = 1; it[4] = 1 }
    r.recordFile(0).writeBytes(RootRecordCipher.seal(dk, bytes(RootRecordCipher.NONCE_BYTES), plain))
    assertEquals(RootState(statusBarOff = true, vaultCopyOff = false), r.readState(0, dk))
    r.writeState(0, dk, RootState(vaultCopyOff = true))
    assertEquals(ProfileRoots.RECORD_BYTES.toLong(), r.recordFile(0).length())
    assertTrue(r.readState(0, dk)!!.vaultCopyOff)
  }

  @Test
  fun bothRootsHaveAVaultOfTheSameShapeAndSizes() {
    val r = ProfileRoots(tmp.root, FakeDatabases())
    val dk = fixtureKey("root-zero-key-for-the-tests")
    assertTrue(r.createUsed(0, dk, "First"))
    assertTrue(r.ensurePresent(1))
    fun shape(i: Int) = r.vaultDir(i).walkTopDown().map { it.relativeTo(r.vaultDir(i)).path + if (it.isDirectory) "/" else " " + it.length() }.toList().sorted()
    assertEquals(shape(0), shape(1))
    // Root 0 opens its Vault (a real index replaces the random one): the sizes stay the same
    val s = VaultStore.open(r.vaultDir(0), VaultCrypto.vaultKey(dk), random)
    s.mkdir(VaultSection.PHOTOS, null, "Anna")
    assertEquals(shape(0), shape(1))
    assertNotNull(VaultCrypto.openIndex(VaultCrypto.vaultKey(dk), File(r.vaultDir(0), VaultStore.INDEX).readBytes()))
    // The second root's Vault is its own: the first root's key does not open it
    s.close()
    assertEquals(0, VaultStore.open(r.vaultDir(1), VaultCrypto.vaultKey(fixtureKey("root-one-key-for-the-tests")), random).stats().folders.values.sum())
  }

  @Test
  fun theRootsDeleteAndReplaceTheVaultWithTheProfile() {
    val r = ProfileRoots(tmp.root, FakeDatabases())
    val dk = fixtureKey("root-zero-key-for-the-tests")
    assertTrue(r.createUsed(1, dk, "Second"))
    val s = VaultStore.open(r.vaultDir(1), VaultCrypto.vaultKey(dk), random)
    s.addBytes(VaultSection.FILES, null, bytes(10))
    s.close()
    // The erase effect makes the root unused again: an empty shape in place of the Vault
    assertTrue(r.createUnused(1))
    assertTrue(File(r.vaultDir(1), VaultStore.BLOBS).list()!!.isEmpty())
    assertEquals(VaultCrypto.INDEX_STEP.toLong(), File(r.vaultDir(1), VaultStore.INDEX).length())
    assertNull(VaultCrypto.openIndex(VaultCrypto.vaultKey(dk), File(r.vaultDir(1), VaultStore.INDEX).readBytes()))
  }

  private fun expectRefused(block: () -> Unit) {
    try {
      block()
      fail("refused expected")
    } catch (e: VaultException) {}
  }

  private fun expectUnreadable(block: () -> Unit) {
    try {
      block()
      fail("unreadable expected")
    } catch (e: IOException) {}
  }
}
