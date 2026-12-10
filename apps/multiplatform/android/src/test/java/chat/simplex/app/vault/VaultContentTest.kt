package chat.simplex.app.vault

import chat.simplex.app.unlock.fixtureKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
