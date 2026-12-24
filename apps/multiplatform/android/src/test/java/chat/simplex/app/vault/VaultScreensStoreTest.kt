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
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** B30 in the store: the seventh area, marks and kinds without values, cleaning, the Documents move, views, the chunk reader, the switches per root. */
class VaultScreensStoreTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val random = SecureRandom()
  private val dbKey = fixtureKey("root-zero-key-for-the-tests")
  private val key = VaultCrypto.vaultKey(dbKey)
  private val core = FakeCore()

  private fun dir() = File(tmp.root, "files/vault")

  private fun store() = VaultStore.open(dir(), key, random, core.crypto)

  private fun bytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

  private fun ascii(s: String) = s.toByteArray(Charsets.ISO_8859_1)

  private fun VaultStore.readAll(id: Long): ByteArray = open(id).use { it.readBytes() }

  private fun VaultStore.addFile(section: VaultSection, folder: Long?, name: String, content: ByteArray, type: VaultItemType = VaultItemType.FILE): VaultItem =
    add(section, folder, name, type, content.size.toLong(), 1L, 7L, null, false, ByteArrayInputStream(content))!!

  /** The plaintext of the sealed index on disk. */
  private fun indexPlain(): ByteArray = VaultCrypto.openIndex(key, File(dir(), VaultStore.INDEX).readBytes())!!

  private fun contains(hay: ByteArray, needle: String): Boolean = String(hay, Charsets.ISO_8859_1).contains(needle)

  @Test
  fun theVaultHasSevenAreasWithDocuments() {
    assertEquals(7, VaultSection.values().size)
    assertEquals(VaultSection.DOCUMENTS, VaultSection.named("Documents"))
    val s = store()
    s.mkdir(VaultSection.DOCUMENTS, null, "Contracts")
    s.close()
    assertEquals(1, store().stats().folders[VaultSection.DOCUMENTS])
  }

  @Test
  fun theMarkAndKindsAreInTheIndexButNoValue() {
    // A picture with a location and a camera, filed as the automatic filing does with the reader's result
    val jpeg = VaultMetaTestFiles.jpegWithLocation()
    val report = VaultMeta.read(jpeg)
    assertEquals(VaultMark.LOCATION, report.mark)
    val s = store()
    val a = ReceivedAttachment(5, 7, "Lab", false, AttachmentKind.PICTURE, "lab.jpg", 1L, false)
    val f = core.received(jpeg).let { r -> ReceivedFile(true, r.size, r.dataLength, r.key, r.nonce, r.head, report.mark, report.kinds) { r.open() } }
    val item = VaultFiling.file(s, a, true, f).first!!
    assertEquals(VaultMark.LOCATION, item.metaMark)
    s.close()
    val again = store()
    assertEquals(VaultMark.LOCATION, again.item(item.id)!!.metaMark)
    assertEquals(report.kinds, again.item(item.id)!!.metaKinds)
    // The index holds the kinds as bits, never the values that were read
    val plain = indexPlain()
    for (value in listOf("LabCam", "Test 1", "2026:12:11", "0.5000", "SN-LAB-1")) assertFalse(value, contains(plain, value))
    assertTrue(report.fields.any { it.value.contains("LabCam") })
  }

  @Test
  fun cleaningReplacesTheBlobAndTheOldOneGoes() {
    val jpeg = VaultMetaTestFiles.jpegWithLocation()
    val s = store()
    val item = s.addFile(VaultSection.PHOTOS, null, "lab.jpg", jpeg, VaultItemType.PICTURE)
    s.setMeta(item.id, VaultMark.LOCATION, VaultMeta.read(jpeg).kinds)
    val clean = (VaultMeta.clean(jpeg) as CleanResult.Cleaned).bytes
    val before = File(dir(), VaultStore.BLOBS).list()!!.toSet()
    s.replaceContent(item.id, clean, VaultMark.CLEAN, 0)
    val after = File(dir(), VaultStore.BLOBS).list()!!.toSet()
    assertEquals(1, after.size)
    assertTrue((before intersect after).isEmpty())
    assertArrayEquals(clean, s.readAll(item.id))
    assertEquals(VaultMark.CLEAN, s.item(item.id)!!.metaMark)
    assertEquals(clean.size.toLong(), s.item(item.id)!!.size)
    assertArrayEquals(VaultMeta.contentHash(jpeg), VaultMeta.contentHash(s.readAll(item.id)))
    s.close()
    assertArrayEquals(clean, store().readAll(item.id))
  }

  @Test
  fun aCoreItemIsCleanedIntoTheVaultsOwnFormat() {
    val jpeg = VaultMetaTestFiles.jpegWithLocation()
    val s = store()
    val a = ReceivedAttachment(6, 7, "Lab", false, AttachmentKind.PICTURE, "lab.jpg", 1L, false)
    val item = VaultFiling.file(s, a, true, core.received(jpeg)).first!!
    assertEquals(VaultBlobFormat.CORE, item.format)
    val clean = (VaultMeta.clean(s.readAll(item.id)) as CleanResult.Cleaned).bytes
    s.replaceContent(item.id, clean, VaultMark.CLEAN, 0)
    assertEquals(VaultBlobFormat.SEALED, s.item(item.id)!!.format)
    assertArrayEquals(clean, s.readAll(item.id))
  }

  @Test
  fun receivedWithTheSwitchOnTheCleanedContentIsFiled() {
    val jpeg = VaultMetaTestFiles.jpegWithLocation()
    val clean = (VaultMeta.clean(jpeg) as CleanResult.Cleaned).bytes
    val s = store()
    val a = ReceivedAttachment(8, 7, "Lab", false, AttachmentKind.PICTURE, "lab.jpg", 1L, false)
    val f = core.received(jpeg).let { r -> ReceivedFile(true, r.size, r.dataLength, r.key, r.nonce, r.head, VaultMark.LOCATION, 1, clean) { r.open() } }
    val item = VaultFiling.file(s, a, true, f).first!!
    assertEquals(VaultMark.CLEAN, item.metaMark)
    assertEquals(VaultBlobFormat.SEALED, item.format)
    assertArrayEquals(clean, s.readAll(item.id))
  }

  private fun docx(): ByteArray = ByteArrayOutputStream().also { b ->
    ZipOutputStream(b).use { z ->
      z.putNextEntry(ZipEntry("[Content_Types].xml")); z.write("<Types/>".toByteArray()); z.closeEntry()
      z.putNextEntry(ZipEntry("word/document.xml")); z.write("<w:document/>".toByteArray()); z.closeEntry()
    }
  }.toByteArray()

  @Test
  fun theDocumentsMoveOnceAndCountsWhatItDid() {
    val s = store()
    val anna = s.contactFolder(VaultSection.FILES, 7, "Anna")
    val own = s.mkdir(VaultSection.FILES, null, "Mine")
    val pdf = s.addFile(VaultSection.FILES, anna.id, "contract.pdf", ascii("%PDF-1.4\n%%EOF\n"))
    val archive = s.addFile(VaultSection.FILES, null, "photos.zip", ByteArrayOutputStream().also { b -> ZipOutputStream(b).use { z -> z.putNextEntry(ZipEntry("a.bin")); z.write(bytes(20)); z.closeEntry() } }.toByteArray())
    val text = s.addFile(VaultSection.FILES, own.id, "notes.txt", "Shopping list\n".toByteArray())
    val renamed = s.addFile(VaultSection.FILES, null, "report.zip", docx())
    val big = s.addFile(VaultSection.FILES, null, "big.pdf", bytes(3000))
    val binaryTxt = s.addFile(VaultSection.FILES, null, "data.txt", byteArrayOf(0, 1, 2, 0, 5))
    // A limit of 2000 bytes: "big.pdf" is decided by its name
    val m = VaultFiling.moveDocuments(s, 2000)!!
    assertEquals(DocumentsMove(checked = 6, moved = 4, byName = 1), m)
    assertEquals(VaultSection.DOCUMENTS, s.item(pdf.id)!!.section)
    assertEquals(VaultItemType.DOCUMENT, s.item(pdf.id)!!.type)
    // Anna's file goes to Anna's folder in Documents, made with the same name and contact
    val docAnna = s.folder(s.item(pdf.id)!!.folder!!)!!
    assertEquals(VaultFolderKind.CONTACT, docAnna.kind)
    assertEquals(7L, docAnna.contactId)
    assertEquals("Anna", docAnna.name)
    // An own folder's document goes to the top of Documents
    assertNull(s.item(text.id)!!.folder)
    assertEquals(VaultSection.DOCUMENTS, s.item(renamed.id)!!.section)
    assertEquals(VaultSection.DOCUMENTS, s.item(big.id)!!.section)
    assertEquals(VaultSection.FILES, s.item(archive.id)!!.section)
    assertEquals(VaultSection.FILES, s.item(binaryTxt.id)!!.section)
    // Once only, also after reopening
    assertNull(VaultFiling.moveDocuments(s, 2000))
    s.close()
    assertNull(VaultFiling.moveDocuments(store(), 2000))
    assertArrayEquals(ascii("%PDF-1.4\n%%EOF\n"), store().readAll(pdf.id))
  }

  @Test
  fun aNewDocumentIsFiledInDocuments() {
    val s = store()
    val a = ReceivedAttachment(9, 7, "Lab", false, AttachmentKind.FILE, "contract.pdf", 1L, false)
    val item = VaultFiling.file(s, a, true, core.received(ascii("%PDF-1.7\n%%EOF\n"))).first!!
    assertEquals(VaultSection.DOCUMENTS, item.section)
    assertEquals(VaultItemType.DOCUMENT, item.type)
  }

  @Test
  fun theViewOfEachAreaIsRemembered() {
    val s = store()
    assertNull(s.view(VaultSection.PHOTOS))
    s.setView(VaultSection.PHOTOS, VaultIndex.VIEW_LIST)
    s.setView(VaultSection.FILES, VaultIndex.VIEW_GRID)
    s.close()
    val again = store()
    assertEquals(VaultIndex.VIEW_LIST, again.view(VaultSection.PHOTOS))
    assertEquals(VaultIndex.VIEW_GRID, again.view(VaultSection.FILES))
    assertNull(again.view(VaultSection.VIDEOS))
  }

  @Test
  fun theChunkReaderReadsAnyPositionAndRefusesACutBlob() {
    val content = bytes(3 * VaultCrypto.CHUNK_PLAIN + 1234)
    val s = store()
    val item = s.addFile(VaultSection.VIDEOS, null, "clip.mp4", content, VaultItemType.VIDEO)
    s.sealedReader(item.id)!!.use { r ->
      assertEquals(content.size.toLong(), r.size)
      val buf = ByteArray(5000)
      for (pos in listOf(0L, 1L, VaultCrypto.CHUNK_PLAIN - 10L, 2L * VaultCrypto.CHUNK_PLAIN + 7, content.size - 100L, 12345L)) {
        val n = r.readAt(pos, buf, 0, buf.size)
        assertTrue(n > 0)
        assertArrayEquals(content.copyOfRange(pos.toInt(), pos.toInt() + n), buf.copyOf(n))
      }
      assertEquals(-1, r.readAt(content.size.toLong(), buf, 0, 10))
    }
    // A core-encrypted item has no chunk reader
    val a = ReceivedAttachment(10, 7, "Lab", false, AttachmentKind.FILE, "x.bin", 1L, false)
    assertNull(s.sealedReader(VaultFiling.file(s, a, true, core.received(bytes(100))).first!!.id))
    // A changed chunk does not open, a cut blob is refused
    val blob = File(File(dir(), VaultStore.BLOBS), s.item(item.id)!!.blob)
    // The byte is read and written at the same place, so that it is changed in every run
    RandomAccessFile(blob, "rw").use { it.seek(10); val old = it.read(); it.seek(10); it.write(old xor 1) }
    s.sealedReader(item.id)!!.use { r ->
      try {
        r.readAt(0, ByteArray(10), 0, 10)
        fail("a changed chunk must not open")
      } catch (e: IOException) {}
    }
    RandomAccessFile(blob, "rw").use { it.setLength(it.length() - 1) }
    try {
      s.sealedReader(item.id)
      fail("a cut blob must be refused")
    } catch (e: IOException) {}
  }

  /** The index as B29 wrote it (version 2), to check that it opens unchanged. */
  private fun encodeV2(items: List<VaultItem>, folders: List<VaultFolder>, nextId: Long): ByteArray {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { o ->
      o.writeByte(2)
      o.writeByte(6)
      listOf(0, 1, 2, 3, 4, 5).forEach { o.writeByte(it) }
      o.writeLong(nextId)
      o.writeInt(folders.size)
      folders.forEach { f ->
        o.writeLong(f.id); o.writeByte(f.section.code); o.writeLong(f.parent ?: -1); o.writeUTF(f.name); o.writeByte(f.kind.code); o.writeLong(f.contactId ?: -1)
      }
      o.writeInt(items.size)
      items.forEach { i ->
        o.writeLong(i.id); o.writeByte(i.section.code); o.writeLong(i.folder ?: -1); o.writeUTF(i.name); o.writeByte(i.type.code); o.writeLong(i.size)
        o.writeLong(i.receivedAt); o.writeLong(i.contactId ?: -1); o.writeLong(i.chatItemId ?: -1); o.writeByte(0); o.writeUTF(i.blob)
        o.write(i.fileKey); o.write(i.noncePrefix); o.writeByte(i.format); o.writeLong(i.dataLength)
        o.writeShort(i.coreKey.size); o.write(i.coreKey); o.writeShort(i.coreNonce.size); o.write(i.coreNonce)
      }
      o.writeInt(0)
    }
    return bytes.toByteArray()
  }

  @Test
  fun anIndexFromB29OpensUnchanged() {
    val content = bytes(5000)
    val s = store()
    val folder = s.mkdir(VaultSection.FILES, null, "Old")
    val item = s.addFile(VaultSection.FILES, folder.id, "old.bin", content)
    val snapshotItem = s.item(item.id)!!.copy(fileKey = s.item(item.id)!!.fileKey.copyOf(), noncePrefix = s.item(item.id)!!.noncePrefix.copyOf())
    s.close()
    // Rewrite the index as version 2 (B29), as on the phones before B30
    val v2 = encodeV2(listOf(snapshotItem), listOf(folder), 10)
    File(dir(), VaultStore.INDEX).writeBytes(VaultCrypto.sealIndex(key, v2, random))
    val again = store()
    assertEquals("old.bin", again.item(item.id)!!.name)
    assertEquals(VaultMark.UNKNOWN, again.item(item.id)!!.metaMark)
    assertArrayEquals(content, again.readAll(item.id))
    assertEquals("Old", again.folder(folder.id)!!.name)
    // The next write is version 3
    again.setView(VaultSection.FILES, VaultIndex.VIEW_GRID)
    assertEquals(VaultIndex.VERSION, indexPlain()[0].toInt())
  }

  @Test
  fun bothSwitchesAreKeptPerRootAndAnOlderRecordReadsThemOff() {
    val r = ProfileRoots(tmp.root, FakeDatabases())
    val k1 = fixtureKey("root-one-key-for-the-tests")
    assertTrue(r.createUsed(0, dbKey, "First"))
    assertTrue(r.createUsed(1, k1, "Second"))
    // A record as B29 wrote it: bytes 6 and 7 zero
    val plain = ByteArray(ProfileRoots.RECORD_PLAIN_BYTES).also { it[0] = 1; it[5] = 1 }
    r.recordFile(0).writeBytes(RootRecordCipher.seal(dbKey, bytes(RootRecordCipher.NONCE_BYTES), plain))
    val old = r.readState(0, dbKey)!!
    assertFalse(old.metaCleanOn)
    assertFalse(old.contactsByName)
    assertTrue(old.vaultCopyOff)
    r.writeState(0, dbKey, old.copy(metaCleanOn = true, contactsByName = true))
    r.writeState(1, k1, RootState())
    val now = r.readState(0, dbKey)!!
    assertTrue(now.vaultCopyOff && now.metaCleanOn && now.contactsByName)
    assertEquals(RootState(), r.readState(1, k1))
    // The same sizes in both roots
    assertEquals(r.recordFile(0).length(), r.recordFile(1).length())
    assertEquals(ProfileRoots.RECORD_BYTES.toLong(), r.recordFile(0).length())
  }

  @Test
  fun theChatItemFindsItsCopies() {
    val s = store()
    val a = ReceivedAttachment(42, 7, "Lab", false, AttachmentKind.PICTURE, "p.jpg", 1L, false)
    val first = VaultFiling.file(s, a, true, core.received(bytes(50))).first!!
    val second = VaultFiling.save(s, a, VaultSection.PHOTOS, null, core.received(bytes(50)))
    assertEquals(listOf(second.id, first.id), s.byChatItem(42).map { it.id })
    assertTrue(s.byChatItem(43).isEmpty())
    assertNotNull(s.folder(first.folder!!))
    assertEquals(1, s.countInside(first.folder!!))
  }
}
