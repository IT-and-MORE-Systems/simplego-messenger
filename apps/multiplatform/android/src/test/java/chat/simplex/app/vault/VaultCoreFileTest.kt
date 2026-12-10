package chat.simplex.app.vault

import chat.simplex.app.unlock.fixtureKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom

/**
 * The Vault takes over a received file as the core stores it (Sascha 2026-12-10 20:50): its encrypted
 * bytes as they are, zero padding to the size step, its own key and nonce only in the encrypted index;
 * never a decrypted copy on storage; a file stored plain is not filed.
 */
class VaultCoreFileTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val random = SecureRandom()
  private val key = VaultCrypto.vaultKey(fixtureKey("root-zero-key-for-the-tests"))
  private val core = FakeCore()

  private fun dir() = File(tmp.root, "files/vault")

  private fun store() = VaultStore.open(dir(), key, random, core.crypto)

  private fun blobFile(i: VaultItem) = File(File(dir(), VaultStore.BLOBS), i.blob)

  private fun plain(n: Int) = ByteArray(n).also { random.nextBytes(it) }

  private fun attachment(chatItem: Long = 5L) = ReceivedAttachment(chatItem, 3L, "Anna", false, AttachmentKind.FILE, "data.bin", 1L, false)

  /** Every file below the data directory, as name and content. */
  private fun everyFile(): List<File> = tmp.root.walkTopDown().filter { it.isFile }.toList()

  private fun contains(hay: ByteArray, needle: ByteArray): Boolean {
    outer@ for (i in 0..hay.size - needle.size) {
      for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
      return true
    }
    return false
  }

  @Test
  fun theBlobIsTheEncryptedFileAsItIsWithZeroPaddingAndTheKeyOnlyInTheIndex() {
    val s = store()
    val content = plain(150_000)
    val f = core.received(content, key = "the-files-own-key", nonce = "the-files-own-nonce")
    val encrypted = core.encrypt(content, "the-files-own-key", "the-files-own-nonce")
    val (item, d) = VaultFiling.file(s, attachment(), true, f)
    assertEquals(VaultFiling.Decision.FILE, d)
    assertEquals(VaultBlobFormat.CORE, item!!.format)
    assertEquals(content.size.toLong(), item.size)
    assertEquals(encrypted.size.toLong(), item.dataLength)
    val blob = blobFile(item).readBytes()
    assertEquals(VaultCrypto.paddedLength(encrypted.size.toLong()), blob.size.toLong())
    assertArrayEquals("the encrypted bytes as they are", encrypted, blob.copyOf(encrypted.size))
    assertTrue("zero padding after them", blob.copyOfRange(encrypted.size, blob.size).all { it.toInt() == 0 })
    // The file's own key and nonce are nowhere on disk in clear
    for (file in everyFile()) {
      val bytes = file.readBytes()
      assertFalse(contains(bytes, "the-files-own-key".toByteArray()))
      assertFalse(contains(bytes, "the-files-own-nonce".toByteArray()))
    }
    // Reading decrypts with them (after the index was opened again)
    s.close()
    assertArrayEquals(content, store().open(item.id).use { it.readBytes() })
  }

  @Test
  fun nothingIsDecryptedAndNoPlaintextIsWrittenWhileFiling() {
    val s = store()
    val content = ByteArray(200_000) { (it % 251).toByte() }
    // A probe of the content that would show up in any decrypted copy
    val probe = content.copyOfRange(100_000, 100_064)
    // The source records the files of the data directory in the middle of the copy, as the device's storage listing does
    val enc = core.encrypt(content, "k", "n")
    var seenDuringCopy: List<File> = emptyList()
    val source = object : InputStream() {
      val inner = ByteArrayInputStream(enc)
      var n = 0
      override fun read(): Int = inner.read().also { if (++n == enc.size / 2) seenDuringCopy = everyFile() }
      override fun read(b: ByteArray, off: Int, len: Int): Int {
        val r = inner.read(b, off, minOf(len, 4096))
        if (r > 0) {
          n += r
          if (seenDuringCopy.isEmpty() && n >= enc.size / 2) seenDuringCopy = everyFile()
        }
        return r
      }
    }
    val f = ReceivedFile(true, content.size.toLong(), enc.size.toLong(), "k".toByteArray(), "n".toByteArray(), ByteArray(0)) { source }
    core.reads = 0
    VaultFiling.file(s, attachment(), true, f)
    assertEquals("filing never decrypts", 0, core.reads)
    assertTrue(seenDuringCopy.isNotEmpty())
    for (file in seenDuringCopy + everyFile()) if (file.isFile) assertFalse("no plaintext in ${file.name}", contains(file.readBytes(), probe))
  }

  @Test
  fun aChangedEncryptedFileOrPaddingIsRefused() {
    val s = store()
    val item = VaultFiling.file(s, attachment(), true, core.received(plain(1000))).first!!
    val f = blobFile(item)
    val good = f.readBytes()
    f.writeBytes(good.copyOf().also { it[10] = (it[10].toInt() xor 1).toByte() })
    expectUnreadable { s.open(item.id).use { it.readBytes() } }
    f.writeBytes(good.copyOf().also { it[it.size - 1] = 1 })
    expectUnreadable { s.open(item.id).use { it.readBytes() } }
    f.writeBytes(good.copyOf(good.size - 1))
    expectUnreadable { s.open(item.id).use { it.readBytes() } }
    f.writeBytes(good)
    assertEquals(1000, s.open(item.id).use { it.readBytes() }.size)
  }

  @Test
  fun aCopyHasABlobOfItsOwnAndReadsTheSame() {
    val s = store()
    val content = plain(70_000)
    val item = VaultFiling.file(s, attachment(), true, core.received(content)).first!!
    val copy = s.copy(item.id, null)
    assertTrue(s.item(copy)!!.blob != item.blob)
    s.delete(item.id)
    assertArrayEquals(content, s.open(copy).use { it.readBytes() })
  }

  @Test
  fun aFileStoredPlainIsNotFiledAndNotSavedByHand() {
    val s = store()
    val content = plain(500)
    val f = ReceivedFile(false, 500, 500, ByteArray(0), ByteArray(0), ByteArray(0)) { ByteArrayInputStream(content) }
    assertEquals(VaultFiling.Decision.NOT_ENCRYPTED, VaultFiling.file(s, attachment(), true, f).second)
    try {
      VaultFiling.save(s, attachment(), VaultSection.FILES, null, f)
      fail("refused expected")
    } catch (e: VaultException) {}
    assertEquals(0, s.stats().items.values.sum())
    assertEquals(0, s.stats().folders.values.sum())
    assertTrue(File(dir(), VaultStore.BLOBS).list()!!.isEmpty())
    assertFalse("not recorded as filed", s.isAutoFiled(5L))
  }

  @Test
  fun aFailedCopyLeavesNoItemAndNoBlob() {
    val s = store()
    val enc = core.encrypt(plain(300_000), "k", "n")
    val broken = object : InputStream() {
      var n = 0
      override fun read(): Int = if (n++ < 100_000) enc[n - 1].toInt() and 0xff else throw IOException("no space left")
    }
    val f = ReceivedFile(true, 300_000, enc.size.toLong(), "k".toByteArray(), "n".toByteArray(), ByteArray(0)) { broken }
    try {
      VaultFiling.file(s, attachment(), true, f)
      fail("the copy should fail")
    } catch (e: IOException) {}
    assertEquals(0, s.stats().items.values.sum())
    assertTrue(File(dir(), VaultStore.BLOBS).list()!!.isEmpty())
  }

  @Test
  fun paddedLengthGoesIn64KiBStepsBelowOneMiBThenInOneMiBSteps() {
    val k = 64L * 1024
    val m = 1024L * 1024
    assertEquals(k, VaultCrypto.paddedLength(0))
    assertEquals(k, VaultCrypto.paddedLength(k))
    assertEquals(2 * k, VaultCrypto.paddedLength(k + 1))
    assertEquals(m, VaultCrypto.paddedLength(m - 1))
    assertEquals(m, VaultCrypto.paddedLength(m))
    assertEquals(2 * m, VaultCrypto.paddedLength(m + 1))
    assertEquals(35 * m, VaultCrypto.paddedLength(34 * m + 16))
  }

  @Test
  fun anIndexWrittenBeforeTheChangeStillOpensAndItsItemsRead() {
    // A version 1 index with one item sealed by the Vault itself, as on the phones before 20:50
    dir().mkdirs()
    val blobs = File(dir(), VaultStore.BLOBS).also { it.mkdirs() }
    val content = plain(5000)
    val itemKey = plain(32)
    val prefix = plain(7)
    FileOutputStream(File(blobs, "00112233445566778899aabbccddeeff")).use { VaultCrypto.writeBlob(itemKey, prefix, 5000, ByteArrayInputStream(content), it) }
    val v1 = ByteArrayOutputStream()
    DataOutputStream(v1).use { o ->
      o.writeByte(1)
      o.writeByte(5); for (c in 0..4) o.writeByte(c)
      o.writeLong(3)
      o.writeInt(1)
      o.writeLong(1); o.writeByte(3); o.writeLong(-1); o.writeUTF("Anna"); o.writeByte(0); o.writeLong(3)
      o.writeInt(1)
      o.writeLong(2); o.writeByte(3); o.writeLong(1); o.writeUTF("old.bin"); o.writeByte(3); o.writeLong(5000); o.writeLong(1); o.writeLong(3); o.writeLong(9); o.writeByte(2)
      o.writeUTF("00112233445566778899aabbccddeeff"); o.write(itemKey); o.write(prefix)
      o.writeInt(1); o.writeLong(9)
    }
    val sealed = VaultCrypto.sealIndex(key, v1.toByteArray(), random)
    File(dir(), VaultStore.INDEX).writeBytes(sealed)
    File(dir(), VaultStore.BACKUP).writeBytes(sealed)
    val s = store()
    val old = s.item(2)!!
    assertEquals(VaultBlobFormat.SEALED, old.format)
    assertArrayEquals(content, s.open(2).use { it.readBytes() })
    assertTrue(s.isAutoFiled(9))
    // A new item is added and the index is written in the new version; both read after reopening
    val added = VaultFiling.file(s, attachment(10), true, core.received(plain(100))).first!!
    s.close()
    val again = store()
    assertArrayEquals(content, again.open(2).use { it.readBytes() })
    assertEquals(100, again.open(added.id).use { it.readBytes() }.size)
  }

  @Test
  fun theSixSectionsAreInTheIndex() {
    val s = store()
    s.mkdir(VaultSection.AUDIO, null, "Mixes")
    s.close()
    assertNull(store().list(VaultSection.AUDIO, null).folders.firstOrNull { it.name != "Mixes" })
    assertEquals(1, store().stats().folders[VaultSection.AUDIO])
  }

  private fun expectUnreadable(block: () -> Unit) {
    try {
      block()
      fail("unreadable expected")
    } catch (e: IOException) {}
  }
}
