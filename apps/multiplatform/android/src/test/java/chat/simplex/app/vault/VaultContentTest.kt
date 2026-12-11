package chat.simplex.app.vault

import chat.simplex.app.unlock.fixtureKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.security.SecureRandom

/** The section follows what a file really is, by its first bytes, the extension only as a fallback (Sascha 2026-12-10 19:46). */
class VaultContentTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private fun head(vararg parts: Any): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    for (p in parts) when (p) {
      is String -> out.write(p.toByteArray(Charsets.ISO_8859_1))
      is Int -> out.write(p)
      is ByteArray -> out.write(p)
    }
    // Some noise after the signature, as in a real file
    out.write(ByteArray(40) { (it * 7 + 3).toByte() })
    return out.toByteArray()
  }

  private fun be32(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())

  private fun ftyp(brand: String) = head(be32(24), "ftyp", brand, be32(0))

  private val jpeg = head(0xFF, 0xD8, 0xFF, 0xE0)
  private val png = head(0x89, "PNG", 0x0D, 0x0A, 0x1A, 0x0A)
  private val webp = head("RIFF", be32(1000), "WEBPVP8 ")
  private val heic = ftyp("heic")
  private val avif = ftyp("avif")
  private val gif = head("GIF89a")
  private val mp4 = ftyp("isom")
  private val mov = ftyp("qt  ")
  private val webm = head(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81)
  private val m4a = ftyp("M4A ")
  private val ogg = head("OggS", 0, 2)
  private val mp3 = head("ID3", 4, 0)
  private val wav = head("RIFF", be32(1000), "WAVEfmt ")

  @Test
  fun eachTypeIsRecognisedByItsFirstBytesWhateverItsName() {
    // The names say nothing (or something wrong): the content decides
    for ((h, kind) in listOf(
      jpeg to ContentKind.PICTURE, png to ContentKind.PICTURE, webp to ContentKind.PICTURE, heic to ContentKind.PICTURE,
      avif to ContentKind.PICTURE, gif to ContentKind.PICTURE,
      mp4 to ContentKind.VIDEO, mov to ContentKind.VIDEO, webm to ContentKind.VIDEO,
      m4a to ContentKind.AUDIO, ogg to ContentKind.AUDIO, mp3 to ContentKind.AUDIO, wav to ContentKind.AUDIO,
    )) {
      assertEquals(kind, VaultContent.kind(h, "attachment.bin"))
      assertEquals(kind, VaultContent.kind(h, "no_extension"))
    }
    // A picture named as a document is still a picture
    assertEquals(ContentKind.PICTURE, VaultContent.kind(jpeg, "report.pdf"))
  }

  @Test
  fun mkvIsVideoAndAContainerWithSoundAloneFollowsItsExtension() {
    assertEquals(ContentKind.VIDEO, VaultContent.kind(webm, "film.mkv"))
    assertEquals(ContentKind.AUDIO, VaultContent.kind(webm, "song.mka"))
    assertEquals(ContentKind.AUDIO, VaultContent.kind(mp4, "voice.m4a"))
    assertEquals(ContentKind.VIDEO, VaultContent.kind(ogg, "clip.ogv"))
  }

  @Test
  fun theExtensionIsOnlyAFallback() {
    val unknown = ByteArray(64) { 0x11 }
    assertEquals(ContentKind.PICTURE, VaultContent.kind(unknown, "photo.JPG"))
    assertEquals(ContentKind.VIDEO, VaultContent.kind(unknown, "clip.mp4"))
    assertEquals(ContentKind.AUDIO, VaultContent.kind(unknown, "note.ogg"))
    assertNull(VaultContent.kind(unknown, "data.bin"))
    assertNull(VaultContent.kind(ByteArray(0), "data"))
  }

  @Test
  fun aPictureOrVideoSentAsAFileGoesToPhotosOrVideosAndAVoiceMessageStaysOne() {
    assertEquals(VaultSection.PHOTOS to VaultItemType.PICTURE, VaultFiling.place(AttachmentKind.FILE, jpeg, "scan.bin"))
    assertEquals(VaultSection.VIDEOS to VaultItemType.VIDEO, VaultFiling.place(AttachmentKind.FILE, mp4, "clip.dat"))
    // Music and recordings sent as files go to Audio (Sascha 2026-12-10 20:50), each audio type
    for (h in listOf(ogg, mp3, m4a, wav)) assertEquals(VaultSection.AUDIO to VaultItemType.AUDIO, VaultFiling.place(AttachmentKind.FILE, h, "sound.bin"))
    assertEquals(VaultSection.AUDIO to VaultItemType.AUDIO, VaultFiling.place(AttachmentKind.FILE, ByteArray(0), "song.mp3"))
    assertEquals(VaultSection.FILES to VaultItemType.FILE, VaultFiling.place(AttachmentKind.FILE, ByteArray(64) { 0x11 }, "data.bin"))
    // What was sent as a picture or video but is something else goes by its content
    assertEquals(VaultSection.VIDEOS to VaultItemType.VIDEO, VaultFiling.place(AttachmentKind.PICTURE, mp4, "x"))
    // A voice message stays a voice message, whatever its container says
    assertEquals(VaultSection.VOICE to VaultItemType.VOICE, VaultFiling.place(AttachmentKind.VOICE, mp4, "voice.m4a"))
    assertEquals(VaultSection.VOICE to VaultItemType.VOICE, VaultFiling.place(AttachmentKind.VOICE, jpeg, "x"))
    // Recognised by nothing: how it was sent
    assertEquals(VaultSection.PHOTOS to VaultItemType.PICTURE, VaultFiling.place(AttachmentKind.PICTURE, ByteArray(0), "x"))
  }

  @Test
  fun aFiledPictureSentAsAFileLandsInPhotos() {
    val core = FakeCore()
    val store = VaultStore.open(File(tmp.root, "vault"), VaultCrypto.vaultKey(fixtureKey("root-zero-key-for-the-tests")), SecureRandom(), core.crypto)
    val content = jpeg + ByteArray(5000)
    val a = ReceivedAttachment(7L, 3L, "Anna", false, AttachmentKind.FILE, "IMG.bin", 1L, false)
    val (item, _) = VaultFiling.file(store, a, true, core.received(content))
    assertEquals(VaultSection.PHOTOS, item!!.section)
    assertEquals(VaultItemType.PICTURE, item.type)
    assertEquals("Anna", store.folder(item.folder!!)!!.name)
    assertEquals(0, store.stats().items[VaultSection.FILES])
  }

  @Test
  fun anMp3SentAsAFileLandsInAudioAndAVoiceMessageInVoiceMessages() {
    val core = FakeCore()
    val store = VaultStore.open(File(tmp.root, "vault"), VaultCrypto.vaultKey(fixtureKey("root-zero-key-for-the-tests")), SecureRandom(), core.crypto)
    val song = mp3 + ByteArray(3000)
    val (a, _) = VaultFiling.file(store, ReceivedAttachment(1L, 3L, "Anna", false, AttachmentKind.FILE, "song.bin", 1L, false), true, core.received(song))
    assertEquals(VaultSection.AUDIO, a!!.section)
    val voice = m4a + ByteArray(3000)
    val (v, _) = VaultFiling.file(store, ReceivedAttachment(2L, 3L, "Anna", false, AttachmentKind.VOICE, "voice.m4a", 1L, false), true, core.received(voice))
    assertEquals(VaultSection.VOICE, v!!.section)
    assertEquals(1, store.stats().items[VaultSection.AUDIO])
    assertEquals(1, store.stats().items[VaultSection.VOICE])
  }

  // B30: Documents (Phone addendum 4, section 2)

  private fun zipHead(firstName: String, content: String = ""): ByteArray {
    val name = firstName.toByteArray(Charsets.ISO_8859_1)
    val le16 = { n: Int -> byteArrayOf(n.toByte(), (n ushr 8).toByte()) }
    // Local file header: signature, version, flags, method 0 (stored), time, date, crc, sizes, name length, extra length
    return byteArrayOf(0x50, 0x4B, 0x03, 0x04) + le16(20) + le16(0) + le16(0) + ByteArray(4) + ByteArray(12) + le16(name.size) + le16(0) + name + content.toByteArray(Charsets.ISO_8859_1)
  }

  @Test
  fun documentsAreRecognisedByTheirFirstBytes() {
    val pdf = head("%PDF-1.7")
    val docx = zipHead("[Content_Types].xml")
    val odt = zipHead("mimetype", "application/vnd.oasis.opendocument.text")
    val epub = zipHead("mimetype", "application/epub+zip")
    val ole = head(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)
    val rtf = head("{\\rtf1\\ansi")
    for (h in listOf(pdf, docx, odt, epub, ole, rtf)) assertEquals(ContentKind.DOCUMENT, VaultContent.kind(h, "attachment.bin"))
    // Plain text only with a text name and text content
    val text = "Shopping list\nMilk, bread\n".toByteArray()
    assertEquals(ContentKind.DOCUMENT, VaultContent.kind(text, "list.txt"))
    assertEquals(ContentKind.DOCUMENT, VaultContent.kind(text, "notes.md"))
    assertEquals(ContentKind.DOCUMENT, VaultContent.kind(text, "table.csv"))
    assertNull(VaultContent.kind(text, "list.bin"))
    assertNull(VaultContent.kind(byteArrayOf(0, 1, 2, 3), "data.txt"))
    // A character cut off at the end of the first bytes is still text
    assertTrue(VaultContent.isText("Gr\u00fc\u00df".toByteArray(Charsets.UTF_8).let { it.copyOf(it.size - 1) }))
    // Wrong names: the bytes decide
    assertEquals(ContentKind.PICTURE, VaultContent.kind(jpeg, "scan.pdf"))
    assertEquals(ContentKind.DOCUMENT, VaultContent.kind(pdf, "photo.jpg"))
    assertEquals(ContentKind.DOCUMENT, VaultContent.kind(docx, "report.zip"))
    // A plain archive and an installer stay in Files
    assertNull(VaultContent.kind(zipHead("photos/a.jpg"), "photos.zip"))
    assertNull(VaultContent.kind(ole, "setup.msi"))
    // Without the bytes the name decides
    assertEquals(ContentKind.DOCUMENT, VaultContent.kind(ByteArray(0), "contract.docx"))
    assertEquals(VaultSection.DOCUMENTS to VaultItemType.DOCUMENT, VaultFiling.place(AttachmentKind.FILE, pdf, "x"))
    // Something sent as a picture that is a document goes to Documents too
    assertEquals(VaultSection.DOCUMENTS to VaultItemType.DOCUMENT, VaultFiling.place(AttachmentKind.PICTURE, pdf, "x"))
  }

  @Test
  fun aDocumentWithAStructureIsNeverShownAsPlainText() {
    // A PDF written in ASCII is text by its bytes, but it is a PDF
    val pdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n".toByteArray(Charsets.US_ASCII)
    assertTrue(VaultContent.isText(pdf))
    assertTrue(VaultContent.isFormattedDocument(pdf))
    assertTrue(VaultContent.isFormattedDocument("{\\rtf1 x}".toByteArray(Charsets.US_ASCII)))
    assertTrue(VaultContent.isFormattedDocument(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0)))
    assertTrue(VaultContent.isFormattedDocument(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())))
    // Plain text stays text
    assertFalse(VaultContent.isFormattedDocument("Notes for the lab\n".toByteArray(Charsets.UTF_8)))
    assertFalse(VaultContent.isFormattedDocument(ByteArray(0)))
  }
}
