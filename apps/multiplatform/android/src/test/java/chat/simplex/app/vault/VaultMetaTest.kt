package chat.simplex.app.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * B30 section 4: the metadata reader per type, the mark, and the removal that keeps the content byte for
 * byte. Every test file is made here ([VaultMetaTestFiles], synthetic containers), with a lab location
 * near 0° N, 0° E (not a real place). No real photo is used. Equal decoder input means equal pixels.
 */
class VaultMetaTest {
  private val random = SecureRandom()

  // Builders

  private fun be16(n: Int) = byteArrayOf((n ushr 8).toByte(), n.toByte())
  private fun be32(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
  private fun le32(n: Int) = byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte())
  private fun ascii(s: String) = s.toByteArray(Charsets.ISO_8859_1)

  /** A TIFF structure (big endian) with camera, date, orientation, a GPS position and an embedded thumbnail. */
  private fun tiff(gps: Boolean = true, orientation: Int = 6, gpsZero: Boolean = false): ByteArray {
    class E(val tag: Int, val type: Int, val count: Int, val data: ByteArray)
    fun asciiE(tag: Int, s: String) = E(tag, 2, s.length + 1, ascii(s) + 0)
    fun shortE(tag: Int, v: Int) = E(tag, 3, 1, be16(v) + byteArrayOf(0, 0))
    fun longE(tag: Int, v: Int) = E(tag, 4, 1, be32(v))
    fun rationals(tag: Int, vararg v: Pair<Int, Int>) = E(tag, 5, v.size, v.fold(ByteArray(0)) { acc, (a, b) -> acc + be32(a) + be32(b) })
    // Layout: header 8, IFD0, EXIF IFD, GPS IFD, IFD1, then the data area
    val out = ByteArrayOutputStream()
    val ifds = ArrayList<List<E>>()
    val ifd0 = mutableListOf(asciiE(0x010F, "LabCam"), asciiE(0x0110, "Test 1"), shortE(0x0112, orientation), asciiE(0x0132, "2026:12:11 10:00:00"), longE(0x8769, 0))
    if (gps) ifd0 += longE(0x8825, 0)
    val exif = listOf(asciiE(0x9003, "2026:12:11 10:00:00"), asciiE(0xA431, "SN-LAB-1"))
    val gpsIfd = if (gpsZero) {
      // What Android leaves when an app reads a photo without the location permission: the tags, all zero
      listOf(asciiE(1, "N"), rationals(2, 0 to 1, 0 to 1, 0 to 1), asciiE(3, "E"), rationals(4, 0 to 1, 0 to 1, 0 to 1))
    } else {
      listOf(asciiE(1, "N"), rationals(2, 0 to 1, 30 to 1, 0 to 1), asciiE(3, "E"), rationals(4, 0 to 1, 15 to 1, 0 to 1))
    }
    val ifd1 = listOf(longE(0x0201, 0), longE(0x0202, 4))
    ifds += ifd0; ifds += exif; if (gps) ifds += gpsIfd; ifds += ifd1
    val sizes = ifds.map { 2 + it.size * 12 + 4 }
    val starts = sizes.runningFold(8) { acc, s -> acc + s }
    var data = starts.last()
    val dataOut = ByteArrayOutputStream()
    // Pointers: EXIF IFD and GPS IFD
    val exifAt = starts[1]
    val gpsAt = if (gps) starts[2] else 0
    out.write(ascii("MM")); out.write(be16(42)); out.write(be32(8))
    ifds.forEachIndexed { k, list ->
      out.write(be16(list.size))
      for (e in list) {
        out.write(be16(e.tag)); out.write(be16(e.type)); out.write(be32(e.count))
        val value = when (e.tag) {
          0x8769 -> be32(exifAt)
          0x8825 -> be32(gpsAt)
          else -> e.data
        }
        if (value.size <= 4) out.write(value + ByteArray(4 - value.size)) else {
          out.write(be32(data)); dataOut.write(value); data += value.size
        }
      }
      // IFD0 links to IFD1
      val next = if (k == 0) starts[ifds.size - 1] else 0
      out.write(be32(next))
    }
    out.write(dataOut.toByteArray())
    return out.toByteArray()
  }

  private fun segment(marker: Int, payload: ByteArray) = byteArrayOf(0xFF.toByte(), marker.toByte()) + be16(payload.size + 2) + payload

  /** A JPEG with EXIF (GPS, camera, date, serial, thumbnail), XMP, IPTC and a comment after JFIF's APP0. */
  private fun jpegWithEverything(): ByteArray {
    val plain = VaultMetaTestFiles.plainJpeg()
    // SOI, then APP0 (its length at bytes 4 and 5)
    val app0End = 4 + ((plain[4].toInt() and 0xff) shl 8 or (plain[5].toInt() and 0xff))
    val meta = segment(0xE1, ascii("Exif\u0000\u0000") + tiff()) +
      segment(0xE1, ascii("http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta><xmp:CreatorTool>LabTool</xmp:CreatorTool></x:xmpmeta>")) +
      segment(0xED, ascii("Photoshop 3.0\u00008BIM")) +
      segment(0xFE, ascii("lab comment"))
    return plain.copyOfRange(0, app0End) + meta + plain.copyOfRange(app0End, plain.size)
  }

  private fun indexOf(b: ByteArray, vararg sig: Int): Int = (0..b.size - sig.size).first { i -> sig.indices.all { (b[i + it].toInt() and 0xff) == sig[it] } }

  private fun kinds(r: MetaReport) = MetaKind.of(r.kinds).toSet()

  private fun cleaned(b: ByteArray): ByteArray {
    val r = VaultMeta.clean(b)
    assertTrue("expected a cleaned file, got $r", r is CleanResult.Cleaned)
    return (r as CleanResult.Cleaned).bytes
  }

  // JPEG

  @Test
  fun aJpegShowsItsLocationAndEveryKindOfMetadata() {
    val r = VaultMeta.read(jpegWithEverything())
    assertTrue(r.readable)
    assertTrue(r.cleanable)
    assertEquals(VaultMark.LOCATION, r.mark)
    assertTrue(kinds(r).containsAll(listOf(MetaKind.LOCATION, MetaKind.CAMERA, MetaKind.DATE, MetaKind.SERIAL, MetaKind.THUMBNAIL, MetaKind.XMP, MetaKind.SOFTWARE, MetaKind.IPTC, MetaKind.COMMENT)))
    assertEquals(6, r.orientation)
    // The value is read for the screen
    assertEquals("0.5000° N, 0.2500° E", r.fields.first { it.kind == MetaKind.LOCATION }.value)
  }

  @Test
  fun cleaningAJpegKeepsItsPixelsAndScanDataAndItsOrientation() {
    val original = jpegWithEverything()
    val before = original.copyOf()
    val clean = cleaned(original)
    // The original in memory is untouched
    assertArrayEquals(before, original)
    val after = VaultMeta.read(clean)
    assertTrue(after.readable)
    assertTrue(after.fields.isEmpty())
    assertEquals(VaultMark.CLEAN, after.mark)
    // The picture stays upright: the orientation is the single remaining tag
    assertEquals(6, after.orientation)
    // Content byte for byte: the scan data from SOS on, the decoded pixels, the content hash
    val sos = indexOf(original, 0xFF, 0xDA)
    assertArrayEquals(original.copyOfRange(sos, original.size), clean.copyOfRange(indexOf(clean, 0xFF, 0xDA), clean.size))
    assertArrayEquals(VaultMetaTestFiles.jpegDecoderInput(original), VaultMetaTestFiles.jpegDecoderInput(clean))
    assertArrayEquals(VaultMeta.contentHash(original), VaultMeta.contentHash(clean))
    assertTrue(clean.size < original.size)
    // JFIF's APP0 stays first
    assertEquals(0xE0, clean[3].toInt() and 0xff)
  }

  @Test
  fun aPlainJpegIsCleanAndHasNothingToRemove() {
    val plain = VaultMetaTestFiles.plainJpeg()
    val r = VaultMeta.read(plain)
    assertEquals(VaultMark.CLEAN, r.mark)
    assertTrue(VaultMeta.clean(plain) is CleanResult.NothingFound)
  }

  @Test
  fun aJpegWithMetadataButNoLocationIsMarkedAmber() {
    val plain = VaultMetaTestFiles.plainJpeg()
    val withExif = plain.copyOfRange(0, 2) + segment(0xE1, ascii("Exif\u0000\u0000") + tiff(gps = false, orientation = 1)) + plain.copyOfRange(2, plain.size)
    val r = VaultMeta.read(withExif)
    assertEquals(VaultMark.META, r.mark)
    assertFalse(MetaKind.LOCATION in kinds(r))
    // Upright: no tag needs to remain
    val clean = cleaned(withExif)
    assertEquals(null, VaultMeta.read(clean).orientation)
    assertArrayEquals(plain, clean)
  }

  @Test
  fun gpsFieldsThatAreAllZeroAreNotALocationButAreMetadata() {
    val plain = VaultMetaTestFiles.plainJpeg()
    val zeroed = plain.copyOfRange(0, 2) + segment(0xE1, ascii("Exif\u0000\u0000") + tiff(gpsZero = true)) + plain.copyOfRange(2, plain.size)
    val r = VaultMeta.read(zeroed)
    assertTrue(r.readable)
    // Amber (metadata), not red (location)
    assertEquals(VaultMark.META, r.mark)
    assertFalse(MetaKind.LOCATION in kinds(r))
    assertTrue(MetaKind.LOCATION_REMOVED in kinds(r))
    // No number that reads like a place is handed to the screen
    assertTrue(r.fields.none { it.value.contains("°") })
    assertEquals(MetaKind.LOCATION_REMOVED.bit, 15)
    // The tags are still metadata: cleaning removes them
    val clean = cleaned(zeroed)
    assertEquals(VaultMark.CLEAN, VaultMeta.read(clean).mark)
    // A real place next to it is still red
    val real = plain.copyOfRange(0, 2) + segment(0xE1, ascii("Exif\u0000\u0000") + tiff()) + plain.copyOfRange(2, plain.size)
    assertEquals(VaultMark.LOCATION, VaultMeta.read(real).mark)
  }

  @Test
  fun onlyAPositionWithEveryNumberZeroCountsAsBlanked() {
    assertTrue(VaultMeta.blanked(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 0.0)))
    assertFalse(VaultMeta.blanked(listOf(0.0, 30.0, 0.0), listOf(0.0, 0.0, 0.0)))
    assertFalse(VaultMeta.blanked(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 0.5)))
  }

  @Test
  fun aBrokenFileIsNotReadableAndStaysAsItIs() {
    val broken = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0x40, 0x00, 1, 2, 3)
    val copy = broken.copyOf()
    val r = VaultMeta.read(broken)
    assertFalse(r.readable)
    assertEquals(VaultMark.UNKNOWN, r.mark)
    assertTrue(VaultMeta.clean(broken) is CleanResult.NotPossible)
    assertArrayEquals(copy, broken)
    // Something unknown is grey, never green
    assertEquals(VaultMark.UNKNOWN, VaultMeta.read(ByteArray(200).also { random.nextBytes(it); it[0] = 7 }).mark)
  }

  // PNG

  private fun chunk(type: String, data: ByteArray): ByteArray = VaultMetaTestFiles.pngChunk(type, data)

  @Test
  fun aPngLosesItsTextTimeAndExifButKeepsItsImageData() {
    val plain = VaultMetaTestFiles.plainPng()
    val ihdrEnd = 8 + 25
    val meta = chunk("tEXt", ascii("Author\u0000Lab Author")) + chunk("tIME", byteArrayOf(0x07, 0xEA.toByte(), 12, 11, 10, 0, 0)) + chunk("eXIf", tiff())
    val png = plain.copyOfRange(0, ihdrEnd) + meta + plain.copyOfRange(ihdrEnd, plain.size)
    val r = VaultMeta.read(png)
    assertEquals(VaultMark.LOCATION, r.mark)
    assertTrue(kinds(r).containsAll(listOf(MetaKind.AUTHOR, MetaKind.DATE, MetaKind.CAMERA, MetaKind.LOCATION)))
    val clean = cleaned(png)
    assertArrayEquals(plain, clean)
    assertArrayEquals(VaultMetaTestFiles.pngRaw(png), VaultMetaTestFiles.pngRaw(clean))
    assertEquals(VaultMark.CLEAN, VaultMeta.read(clean).mark)
  }

  // WebP

  private fun riff(type: String, data: ByteArray) = ascii(type) + le32(data.size) + data + if (data.size % 2 == 1) byteArrayOf(0) else ByteArray(0)

  @Test
  fun aWebpLosesItsExifAndXmpChunksAndFlags() {
    val vp8x = byteArrayOf(0x0C, 0, 0, 0, 31, 0, 0, 23, 0, 0)
    val image = ByteArray(33).also { random.nextBytes(it) }
    val body = ascii("WEBP") + riff("VP8X", vp8x) + riff("VP8L", image) + riff("EXIF", tiff()) + riff("XMP ", ascii("<x:xmpmeta>LabTool</x:xmpmeta>"))
    val webp = ascii("RIFF") + le32(body.size) + body
    val r = VaultMeta.read(webp)
    assertEquals(VaultMark.LOCATION, r.mark)
    assertTrue(MetaKind.XMP in kinds(r))
    val clean = cleaned(webp)
    assertEquals(VaultMark.CLEAN, VaultMeta.read(clean).mark)
    // The RIFF size, the flags, the image chunk byte for byte
    assertEquals(clean.size - 8, (clean[4].toInt() and 0xff) or ((clean[5].toInt() and 0xff) shl 8) or ((clean[6].toInt() and 0xff) shl 16))
    assertEquals(0, clean[20].toInt() and 0x0C)
    val at = indexOf(clean, 'V'.code, 'P'.code, '8'.code, 'L'.code)
    assertArrayEquals(image, clean.copyOfRange(at + 8, at + 8 + image.size))
    assertArrayEquals(VaultMeta.contentHash(webp), VaultMeta.contentHash(clean))
  }

  // GIF

  @Test
  fun aGifLosesItsCommentAndXmpButKeepsItsPicture() {
    val header = ascii("GIF89a") + byteArrayOf(1, 0, 1, 0, 0x80.toByte(), 0, 0) + byteArrayOf(0, 0, 0, -1, -1, -1)
    val comment = byteArrayOf(0x21, 0xFE.toByte(), 5) + ascii("hello") + 0
    val xmp = byteArrayOf(0x21, 0xFF.toByte(), 11) + ascii("XMP DataXMP") + byteArrayOf(3) + ascii("abc") + 0
    val image = byteArrayOf(0x2C, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 0x01, 0)
    val gif = header + comment + xmp + image + 0x3B
    val r = VaultMeta.read(gif)
    assertEquals(VaultMark.META, r.mark)
    assertTrue(kinds(r).containsAll(listOf(MetaKind.COMMENT, MetaKind.XMP)))
    val clean = cleaned(gif)
    assertArrayEquals(header + image + 0x3B, clean)
  }

  // MP4 / MOV

  private fun box(type: String, vararg parts: ByteArray): ByteArray {
    val data = parts.fold(ByteArray(0)) { acc, p -> acc + p }
    return be32(data.size + 8) + ascii(type) + data
  }

  /** A header box of version 0 with its creation and modification times. */
  private fun timed(type: String, rest: Int) = box(type, byteArrayOf(0, 0, 0, 0), be32(0x7A1B2C3D), be32(0x7A1B2C3E), ByteArray(rest))

  @Test
  fun anMp4LosesItsLocationAndTimesAndKeepsEveryOffset() {
    val media = ByteArray(2000).also { random.nextBytes(it) }
    val udta = box("udta", box("©xyz", be16(18), be16(0x15C7), ascii("+00.5000+000.2500/")), box("©mak", be16(6), be16(0), ascii("LabCam")))
    val moov = box("moov", timed("mvhd", 88), box("trak", timed("tkhd", 72), box("mdia", timed("mdhd", 8))), udta)
    val mp4 = box("ftyp", ascii("isom"), be32(0x200), ascii("isomiso2mp41")) + moov + box("mdat", media)
    val r = VaultMeta.read(mp4)
    assertEquals(VaultMark.LOCATION, r.mark)
    assertTrue(kinds(r).containsAll(listOf(MetaKind.LOCATION, MetaKind.DATE, MetaKind.CAMERA)))
    val clean = cleaned(mp4)
    // The same length: every chunk offset stays valid; the media byte for byte
    assertEquals(mp4.size, clean.size)
    assertArrayEquals(media, clean.copyOfRange(clean.size - media.size, clean.size))
    assertArrayEquals(VaultMeta.contentHash(mp4), VaultMeta.contentHash(clean))
    val after = VaultMeta.read(clean)
    assertTrue(after.readable)
    assertTrue(after.fields.isEmpty())
    // No trace of the location in the bytes
    assertEquals(-1, String(clean, Charsets.ISO_8859_1).indexOf("+00.5000"))
  }

  // MP3

  @Test
  fun anMp3LosesItsTagsAndKeepsItsFrames() {
    fun frame(id: String, data: ByteArray) = ascii(id) + be32(data.size) + byteArrayOf(0, 0) + data
    val frames = frame("TIT2", byteArrayOf(0) + ascii("Lab Song")) + frame("TPE1", byteArrayOf(0) + ascii("Lab Artist")) + frame("APIC", byteArrayOf(0) + ascii("image/png\u0000") + byteArrayOf(3, 0) + ByteArray(10))
    val size = frames.size
    val tag = ascii("ID3") + byteArrayOf(3, 0, 0) + byteArrayOf((size ushr 21 and 0x7f).toByte(), (size ushr 14 and 0x7f).toByte(), (size ushr 7 and 0x7f).toByte(), (size and 0x7f).toByte()) + frames
    val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64) + ByteArray(400).also { random.nextBytes(it) }
    val v1 = ascii("TAG") + ByteArray(125)
    val mp3 = tag + audio + v1
    val r = VaultMeta.read(mp3)
    assertEquals(VaultMark.META, r.mark)
    assertTrue(kinds(r).containsAll(listOf(MetaKind.TITLE, MetaKind.AUTHOR, MetaKind.THUMBNAIL, MetaKind.TAGS)))
    val clean = cleaned(mp3)
    assertArrayEquals(audio, clean)
    assertArrayEquals(VaultMeta.contentHash(mp3), VaultMeta.contentHash(clean))
  }

  // Read only: PDF, Office, HEIC

  @Test
  fun aPdfShowsItsPropertiesAndSaysItCannotBeCleanedYet() {
    val pdf = ascii("%PDF-1.4\n1 0 obj\n<< /Author (Lab Author) /Producer (LabPDF) /CreationDate (D:20261211) >>\nendobj\n%%EOF\n")
    val r = VaultMeta.read(pdf)
    assertEquals(VaultMark.META, r.mark)
    assertTrue(kinds(r).containsAll(listOf(MetaKind.AUTHOR, MetaKind.SOFTWARE, MetaKind.DATE)))
    assertFalse(r.cleanable)
    assertTrue(VaultMeta.clean(pdf) is CleanResult.NotPossible)
    // Properties hidden in compressed object streams: not "clean", never green
    assertEquals(VaultMark.UNKNOWN, VaultMeta.read(ascii("%PDF-1.7\n1 0 obj\n<< /Type /ObjStm /Filter /FlateDecode >>\nendobj\n")).mark)
  }

  private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
    ZipOutputStream(bytes).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
  }.toByteArray()

  @Test
  fun anOfficeDocumentShowsItsAuthorsAndCommentAuthors() {
    val docx = zip(
      "[Content_Types].xml" to "<Types/>",
      "docProps/core.xml" to "<cp:coreProperties><dc:creator>Lab Author</dc:creator><dcterms:created>2026-12-11</dcterms:created></cp:coreProperties>",
      "docProps/app.xml" to "<Properties><Application>LabOffice</Application><Company>Lab Ltd</Company></Properties>",
      "word/comments.xml" to "<w:comments><w:comment w:author=\"Reviewer\"/></w:comments>",
    )
    val r = VaultMeta.read(docx)
    assertEquals("Office", r.format)
    assertEquals(VaultMark.META, r.mark)
    assertTrue(kinds(r).containsAll(listOf(MetaKind.AUTHOR, MetaKind.DATE, MetaKind.SOFTWARE, MetaKind.PROPERTIES)))
    assertTrue(r.fields.any { it.value == "Reviewer" })
    assertTrue(VaultMeta.clean(docx) is CleanResult.NotPossible)
    // A plain ZIP archive is not read for metadata
    assertEquals(VaultMark.UNKNOWN, VaultMeta.read(zip("a.txt" to "x")).mark)
  }

  @Test
  fun aHeicShowsItsLocationAndCannotBeCleanedYet() {
    val heic = box("ftyp", ascii("heic"), be32(0), ascii("mif1heic")) + box("meta", ByteArray(20)) + box("mdat", be32(6), ascii("Exif\u0000\u0000"), tiff(), ByteArray(100))
    val r = VaultMeta.read(heic)
    assertEquals(VaultMark.LOCATION, r.mark)
    assertFalse(r.cleanable)
    assertTrue(VaultMeta.clean(heic) is CleanResult.NotPossible)
  }

  @Test
  fun onlyKindsReachTheIndexAsBits() {
    val r = VaultMeta.read(jpegWithEverything())
    val bits = r.kinds
    assertEquals(kinds(r), MetaKind.of(bits).toSet())
    assertNotNull(r.fields.firstOrNull { it.kind == MetaKind.CAMERA })
  }
}
