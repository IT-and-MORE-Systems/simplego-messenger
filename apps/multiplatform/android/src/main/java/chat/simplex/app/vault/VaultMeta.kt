package chat.simplex.app.vault

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The kinds of identifying details a file can carry (B30 section 4, Phone addendum 4, 3.1). Only the kind
 * is stored in the Vault's index ([VaultMeta.kindBits]); the values are read in memory, shown on screen
 * and never stored or logged.
 */
enum class MetaKind(val bit: Int) {
  LOCATION(0), DATE(1), CAMERA(2), SERIAL(3), SOFTWARE(4), AUTHOR(5), COPYRIGHT(6), COMMENT(7),
  TITLE(8), THUMBNAIL(9), XMP(10), IPTC(11), MAKER_NOTES(12), PROPERTIES(13), TAGS(14),
  /** GPS fields that are present but all zero: Android blanks them when an app reads a photo without the location permission. Not a location. */
  LOCATION_REMOVED(15);

  companion object {
    fun of(bits: Int): List<MetaKind> = entries.filter { bits and (1 shl it.bit) != 0 }
  }
}

/** The mark of an item, stored in the index: nothing read yet (or a type that cannot be read), clean, metadata, a location. */
object VaultMark {
  const val UNKNOWN = 0
  const val CLEAN = 1
  const val META = 2
  const val LOCATION = 3
}

/** One detail found: its kind and its value, for the screen only. */
class MetaField(val kind: MetaKind, val value: String)

/**
 * What [VaultMeta.read] found in a file: [readable] false for a type the phone cannot read yet (grey
 * mark, never green for something unchecked). [cleanable]: [VaultMeta.clean] can remove what was found.
 * [orientation] is the picture's EXIF orientation, which a cleaning keeps (not identifying).
 */
class MetaReport(val format: String, val readable: Boolean, val fields: List<MetaField>, val cleanable: Boolean, val orientation: Int? = null) {
  val kinds: Int get() = fields.fold(0) { acc, f -> acc or (1 shl f.kind.bit) }

  val mark: Int
    get() = when {
      !readable -> VaultMark.UNKNOWN
      fields.any { it.kind == MetaKind.LOCATION } -> VaultMark.LOCATION
      fields.isNotEmpty() -> VaultMark.META
      else -> VaultMark.CLEAN
    }
}

/** The result of a cleaning. */
sealed class CleanResult {
  /** The cleaned file; its content (pixels, streams) is unchanged byte for byte. */
  class Cleaned(val bytes: ByteArray) : CleanResult()

  /** Nothing identifying was found: the file stays as it is. */
  object NothingFound : CleanResult()

  /** This type cannot be cleaned yet (or the file could not be parsed): the file stays as it is. */
  class NotPossible(val format: String) : CleanResult()
}

/**
 * Reads and removes metadata (B30 section 4). Works only on bytes in memory; it never reads or writes a
 * file and never logs a value. Removal keeps the content byte for byte (JPEG segments and scan data, PNG
 * and WebP image chunks, GIF image data, MP4 media and sample tables, MP3 frames): it only drops or blanks
 * the metadata. Where a type cannot be cleaned, it says so.
 *
 * Read: JPEG (EXIF with GPS and the thumbnail, XMP, IPTC, comments, maker notes), PNG (text chunks, eXIf,
 * tIME), WebP (EXIF, XMP), GIF (comments, XMP), HEIC/HEIF/AVIF (EXIF and XMP), MP4/MOV/M4A (udta, meta,
 * XMP, creation times), MP3 (ID3), PDF (document information and XMP, where not compressed), OOXML and
 * OpenDocument (document properties, comment authors).
 *
 * Cleaned: JPEG, PNG, WebP, GIF, MP4/MOV/M4A, MP3. Not yet: HEIC/AVIF, PDF, Office and OpenDocument.
 */
object VaultMeta {
  /** The largest item whose metadata is read (and cleaned) in memory, the Vault's read limit. */
  const val LIMIT = VaultStore.CORE_READ_LIMIT

  fun kindBits(kinds: Collection<MetaKind>): Int = kinds.fold(0) { acc, k -> acc or (1 shl k.bit) }

  fun read(b: ByteArray): MetaReport = try {
    when (format(b)) {
      Format.JPEG -> readJpeg(b)
      Format.PNG -> readPng(b)
      Format.WEBP -> readWebp(b)
      Format.GIF -> readGif(b)
      Format.HEIF -> readHeif(b)
      Format.ISO -> readIso(b)
      Format.MP3 -> readMp3(b)
      Format.PDF -> readPdf(b)
      Format.ZIP -> readZip(b)
      Format.OTHER -> MetaReport("other", false, emptyList(), false)
    }
  } catch (e: Exception) {
    MetaReport(format(b).name.lowercase(), false, emptyList(), false)
  }

  /** Removes what [read] finds, if this type can be cleaned. Never throws; on any doubt the file stays as it is. */
  fun clean(b: ByteArray): CleanResult {
    val f = format(b)
    val report = read(b)
    if (!report.cleanable) return CleanResult.NotPossible(report.format)
    if (report.fields.isEmpty()) return CleanResult.NothingFound
    val out = try {
      when (f) {
        Format.JPEG -> cleanJpeg(b, report.orientation)
        Format.PNG -> cleanPng(b)
        Format.WEBP -> cleanWebp(b)
        Format.GIF -> cleanGif(b)
        Format.ISO -> cleanIso(b)
        Format.MP3 -> cleanMp3(b)
        else -> null
      }
    } catch (e: Exception) {
      null
    } ?: return CleanResult.NotPossible(report.format)
    // Proof before it is used: the content is unchanged and nothing identifying is left
    val after = read(out)
    if (!after.readable || after.fields.isNotEmpty() || !contentHash(b).contentEquals(contentHash(out))) {
      out.fill(0)
      return CleanResult.NotPossible(report.format)
    }
    return CleanResult.Cleaned(out)
  }

  /**
   * SHA-256 of the content parts of a file, without its metadata: JPEG segments other than APPn and
   * comments with the scan data, PNG and WebP chunks other than metadata, GIF image blocks, the MP4 boxes
   * other than metadata, MP3 audio after the tags. Equal before and after a cleaning. For any other type
   * the whole file.
   */
  fun contentHash(b: ByteArray): ByteArray {
    val md = MessageDigest.getInstance("SHA-256")
    try {
      when (format(b)) {
        Format.JPEG -> jpegSegments(b).filter { !it.isMeta && !it.isApp }.forEach { md.update(b, it.start, it.end - it.start) }
        Format.PNG -> pngChunks(b).filter { it.type !in PNG_META }.forEach { md.update(b, it.start, it.end - it.start) }
        Format.WEBP -> riffChunks(b).filter { it.type !in WEBP_META && it.type != "VP8X" }.forEach { md.update(b, it.start, it.end - it.start) }
        Format.GIF -> gifBlocks(b).filter { !it.meta }.forEach { md.update(b, it.start, it.end - it.start) }
        Format.ISO -> isoContent(b, md)
        Format.MP3 -> mp3Audio(b).let { (s, e) -> md.update(b, s, e - s) }
        else -> md.update(b)
      }
    } catch (e: Exception) {
      md.reset()
      md.update(b)
    }
    return md.digest()
  }

  // Formats

  private enum class Format { JPEG, PNG, WEBP, GIF, HEIF, ISO, MP3, PDF, ZIP, OTHER }

  private fun format(b: ByteArray): Format = when {
    at(b, 0, 0xFF, 0xD8, 0xFF) -> Format.JPEG
    at(b, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> Format.PNG
    ascii(b, 0, "RIFF") && ascii(b, 8, "WEBP") -> Format.WEBP
    ascii(b, 0, "GIF87a") || ascii(b, 0, "GIF89a") -> Format.GIF
    ascii(b, 4, "ftyp") && b.size >= 12 -> if (String(b, 8, 4, Charsets.ISO_8859_1).lowercase() in HEIF_BRANDS) Format.HEIF else Format.ISO
    ascii(b, 4, "moov") || ascii(b, 4, "mdat") || ascii(b, 4, "wide") || ascii(b, 4, "free") -> Format.ISO
    ascii(b, 0, "ID3") -> Format.MP3
    b.size >= 2 && (b[0].toInt() and 0xff) == 0xFF && (b[1].toInt() and 0xE0) == 0xE0 -> Format.MP3
    ascii(b, 0, "%PDF") -> Format.PDF
    at(b, 0, 0x50, 0x4B, 0x03, 0x04) -> Format.ZIP
    else -> Format.OTHER
  }

  private val HEIF_BRANDS = setOf("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1", "avif", "avis")

  private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xff
  private fun be16(b: ByteArray, i: Int): Int = (u8(b, i) shl 8) or u8(b, i + 1)
  private fun be32(b: ByteArray, i: Int): Long = (be16(b, i).toLong() shl 16) or be16(b, i + 2).toLong()
  private fun be64(b: ByteArray, i: Int): Long = (be32(b, i) shl 32) or be32(b, i + 4)
  private fun le32(b: ByteArray, i: Int): Long = (u8(b, i).toLong()) or (u8(b, i + 1).toLong() shl 8) or (u8(b, i + 2).toLong() shl 16) or (u8(b, i + 3).toLong() shl 24)

  private fun at(b: ByteArray, i: Int, vararg v: Int): Boolean = b.size >= i + v.size && v.indices.all { u8(b, i + it) == v[it] }
  private fun ascii(b: ByteArray, i: Int, s: String): Boolean = b.size >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
  private fun latin(b: ByteArray, s: Int, e: Int): String = String(b, s, (e - s).coerceAtLeast(0), Charsets.ISO_8859_1)

  private fun clip(s: String): String {
    val t = s.replace(Regex("[\\u0000-\\u001f]"), " ").trim()
    return if (t.length > 120) t.take(117) + "..." else t
  }

  // TIFF (EXIF in JPEG, PNG, WebP, HEIC)

  private class Tiff(val b: ByteArray, val base: Int, val end: Int) {
    val le = b[base] == 'I'.code.toByte()

    fun u16(o: Int): Int {
      val i = base + o
      require(o >= 0 && i + 2 <= end)
      return if (le) (u8(b, i) or (u8(b, i + 1) shl 8)) else be16(b, i)
    }

    fun u32(o: Int): Long {
      val i = base + o
      require(o >= 0 && i + 4 <= end)
      return if (le) le32(b, i) else be32(b, i)
    }

    class Entry(val tag: Int, val type: Int, val count: Long, val field: Int)

    fun ifd(o: Int): Pair<List<Entry>, Int> {
      val n = u16(o)
      require(n in 0..1000)
      val list = (0 until n).map { k ->
        val e = o + 2 + k * 12
        Entry(u16(e), u16(e + 2), u32(e + 4), e + 8)
      }
      return list to u32(o + 2 + n * 12).toInt()
    }

    private fun size(type: Int): Int = when (type) {
      1, 2, 6, 7 -> 1
      3, 8 -> 2
      4, 9, 11 -> 4
      5, 10, 12 -> 8
      else -> 1
    }

    fun dataAt(e: Entry): Int {
      val len = e.count * size(e.type)
      return if (len <= 4) e.field else u32(e.field).toInt()
    }

    fun ascii(e: Entry): String {
      val s = dataAt(e)
      val len = e.count.toInt().coerceIn(0, 4096)
      require(s >= 0 && base + s + len <= end)
      // UserComment (type 7) starts with an 8-byte character code
      val from = if (e.type == 7 && len >= 8) base + s + 8 else base + s
      return clip(String(b, from, base + s + len - from, Charsets.UTF_8).trimEnd('\u0000'))
    }

    fun rationals(e: Entry): List<Double> {
      val s = dataAt(e)
      return (0 until e.count.toInt().coerceIn(0, 16)).map { k ->
        val d = u32(s + k * 8 + 4)
        if (d == 0L) 0.0 else u32(s + k * 8).toDouble() / d
      }
    }

    fun long(e: Entry): Long = if (e.type == 3) u16(e.field).toLong() else u32(e.field)
  }

  /**
   * The fields of the TIFF structure at [base] (EXIF): IFD0 with its EXIF and GPS directories, and IFD1
   * (the embedded thumbnail). Returns the fields and the orientation.
   */
  private fun readTiff(b: ByteArray, base: Int, end: Int): Pair<List<MetaField>, Int?> {
    val t = Tiff(b, base, end)
    require(ascii(b, base, "II") || ascii(b, base, "MM"))
    require(t.u16(2) == 42)
    val fields = ArrayList<MetaField>()
    var orientation: Int? = null
    var make = ""
    var model = ""
    val (ifd0, next) = t.ifd(t.u32(4).toInt())
    var exif: Int? = null
    var gps: Int? = null
    for (e in ifd0) when (e.tag) {
      0x010F -> make = t.ascii(e)
      0x0110 -> model = t.ascii(e)
      0x0131 -> fields += MetaField(MetaKind.SOFTWARE, t.ascii(e))
      0x0132 -> fields += MetaField(MetaKind.DATE, t.ascii(e))
      0x013B -> fields += MetaField(MetaKind.AUTHOR, t.ascii(e))
      0x8298 -> fields += MetaField(MetaKind.COPYRIGHT, t.ascii(e))
      0x010E -> fields += MetaField(MetaKind.TITLE, t.ascii(e))
      0x0112 -> orientation = t.long(e).toInt()
      0x8769 -> exif = t.long(e).toInt()
      0x8825 -> gps = t.long(e).toInt()
      0x83BB -> fields += MetaField(MetaKind.IPTC, "IPTC")
      0x02BC -> fields += MetaField(MetaKind.XMP, "XMP")
    }
    exif?.let { o ->
      for (e in t.ifd(o).first) when (e.tag) {
        0x9003, 0x9004 -> fields += MetaField(MetaKind.DATE, t.ascii(e))
        0x9286 -> t.ascii(e).takeIf { it.isNotBlank() }?.let { fields += MetaField(MetaKind.COMMENT, it) }
        0x927C -> fields += MetaField(MetaKind.MAKER_NOTES, "${e.count} bytes")
        0xA430 -> fields += MetaField(MetaKind.AUTHOR, t.ascii(e))
        0xA431, 0xA435 -> fields += MetaField(MetaKind.SERIAL, t.ascii(e))
        0xA433, 0xA434 -> fields += MetaField(MetaKind.CAMERA, t.ascii(e))
      }
    }
    if (make.isNotBlank() || model.isNotBlank()) fields += MetaField(MetaKind.CAMERA, listOf(make, model).filter { it.isNotBlank() }.joinToString(" "))
    gps?.let { o ->
      val entries = t.ifd(o).first
      val lat = entries.firstOrNull { it.tag == 2 }?.let { t.rationals(it) }
      val lon = entries.firstOrNull { it.tag == 4 }?.let { t.rationals(it) }
      val latRef = entries.firstOrNull { it.tag == 1 }?.let { t.ascii(it) } ?: "N"
      val lonRef = entries.firstOrNull { it.tag == 3 }?.let { t.ascii(it) } ?: "E"
      if (lat != null && lon != null && lat.size >= 3 && lon.size >= 3) {
        // Present but all zero: the system blanked them, there is no place in the file
        if (blanked(lat, lon)) fields += MetaField(MetaKind.LOCATION_REMOVED, "removed")
        else fields += MetaField(MetaKind.LOCATION, "${degrees(lat)}° ${latRef.take(1)}, ${degrees(lon)}° ${lonRef.take(1)}")
      } else if (entries.isNotEmpty()) {
        fields += MetaField(MetaKind.LOCATION, "GPS")
      }
    }
    if (next > 0) {
      val ifd1 = try { t.ifd(next).first } catch (e: Exception) { emptyList() }
      if (ifd1.any { it.tag == 0x0201 || it.tag == 0x0111 }) fields += MetaField(MetaKind.THUMBNAIL, "thumbnail")
    }
    return fields.filter { it.value.isNotBlank() } to orientation
  }

  /** True if every number of the latitude and the longitude is zero. */
  internal fun blanked(lat: List<Double>, lon: List<Double>): Boolean = lat.all { it == 0.0 } && lon.all { it == 0.0 }

  private fun degrees(r: List<Double>): String = "%.4f".format(java.util.Locale.ROOT, r[0] + r[1] / 60 + r[2] / 3600)

  /** A TIFF structure with only IFD0 and its orientation tag (what a cleaned picture keeps). */
  private fun orientationOnlyTiff(orientation: Int): ByteArray {
    val o = ByteArrayOutputStream()
    o.write("MM".toByteArray(Charsets.ISO_8859_1))
    o.write(byteArrayOf(0, 42, 0, 0, 0, 8))
    o.write(byteArrayOf(0, 1))
    o.write(byteArrayOf(0x01, 0x12, 0, 3, 0, 0, 0, 1, (orientation ushr 8).toByte(), orientation.toByte(), 0, 0))
    o.write(byteArrayOf(0, 0, 0, 0))
    return o.toByteArray()
  }

  private fun xmpFields(s: String): List<MetaField> {
    val fields = ArrayList<MetaField>()
    fields += MetaField(MetaKind.XMP, "XMP")
    if (s.contains("exif:GPSLatitude") || s.contains("GPSLatitude")) fields += MetaField(MetaKind.LOCATION, "GPS (XMP)")
    Regex("(?:dc:creator|tiff:Artist)[^>]*>\\s*(?:<rdf:Seq>\\s*<rdf:li[^>]*>)?([^<]+)").find(s)?.let { fields += MetaField(MetaKind.AUTHOR, clip(it.groupValues[1])) }
    Regex("xmp:CreatorTool=\"([^\"]+)\"|<xmp:CreatorTool>([^<]+)").find(s)?.let { fields += MetaField(MetaKind.SOFTWARE, clip(it.groupValues.drop(1).first { g -> g.isNotEmpty() })) }
    Regex("(?:xmp:CreateDate|photoshop:DateCreated|exif:DateTimeOriginal)=\"([^\"]+)\"|<(?:xmp:CreateDate|photoshop:DateCreated)>([^<]+)").find(s)?.let { fields += MetaField(MetaKind.DATE, clip(it.groupValues.drop(1).first { g -> g.isNotEmpty() })) }
    return fields
  }

  // JPEG

  private class Segment(val marker: Int, val start: Int, val end: Int, val dataStart: Int) {
    val isApp get() = marker in 0xE0..0xEF
    /** Metadata: APP1 (EXIF, XMP), APP3 to APP13 (IPTC and other makers' data), comments. APP0 (JFIF), APP2 (ICC, MPF) and APP14 (Adobe colour) stay. */
    val isMeta get() = marker == 0xE1 || marker in 0xE3..0xED || marker == 0xFE
  }

  /** The segments up to and including SOS with its scan data to the end (the last "segment" holds the rest of the file). */
  private fun jpegSegments(b: ByteArray): List<Segment> {
    val list = ArrayList<Segment>()
    list += Segment(0xD8, 0, 2, 2)
    var i = 2
    while (i + 4 <= b.size) {
      require(u8(b, i) == 0xFF)
      var m = u8(b, i + 1)
      while (m == 0xFF && i + 2 < b.size) {
        i++
        m = u8(b, i + 1)
      }
      if (m == 0xD9) {
        list += Segment(m, i, b.size, b.size)
        return list
      }
      val len = be16(b, i + 2)
      require(len >= 2 && i + 2 + len <= b.size)
      if (m == 0xDA) {
        // SOS: the scan data and everything after it (further scans, EOI, a trailer) are content
        list += Segment(m, i, b.size, i + 4)
        return list
      }
      list += Segment(m, i, i + 2 + len, i + 4)
      i += 2 + len
    }
    throw IllegalArgumentException("no scan")
  }

  private fun readJpeg(b: ByteArray): MetaReport {
    val fields = ArrayList<MetaField>()
    var orientation: Int? = null
    for (s in jpegSegments(b)) {
      if (s.marker == 0xE1 && ascii(b, s.dataStart, "Exif\u0000\u0000")) {
        val (f, o) = readTiff(b, s.dataStart + 6, s.end)
        fields += f
        orientation = o
      } else if (s.marker == 0xE1 && ascii(b, s.dataStart, "http://ns.adobe.com/xap/1.0/")) {
        fields += xmpFields(latin(b, s.dataStart, s.end))
      } else if (s.marker == 0xE1) {
        fields += MetaField(MetaKind.XMP, "APP1")
      } else if (s.marker == 0xED) {
        fields += MetaField(MetaKind.IPTC, "IPTC")
      } else if (s.marker == 0xFE) {
        fields += MetaField(MetaKind.COMMENT, clip(String(b, s.dataStart, s.end - s.dataStart, Charsets.UTF_8)))
      } else if (s.isMeta) {
        fields += MetaField(MetaKind.MAKER_NOTES, "APP${s.marker - 0xE0}")
      }
    }
    return MetaReport("JPEG", true, fields.distinctBy { it.kind to it.value }, true, orientation)
  }

  private fun cleanJpeg(b: ByteArray, orientation: Int?): ByteArray {
    val out = ByteArrayOutputStream(b.size)
    val segments = jpegSegments(b)
    out.write(b, 0, 2)
    val kept = segments.drop(1).filter { !it.isMeta }
    // JFIF's APP0 stays first; a picture that is not upright keeps its orientation as the single remaining tag after it
    val app0 = kept.takeWhile { it.marker == 0xE0 }
    app0.forEach { out.write(b, it.start, it.end - it.start) }
    if (orientation != null && orientation != 1) {
      val tiff = orientationOnlyTiff(orientation)
      val len = 2 + 6 + tiff.size
      out.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (len ushr 8).toByte(), len.toByte()))
      out.write("Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1))
      out.write(tiff)
    }
    kept.drop(app0.size).forEach { out.write(b, it.start, it.end - it.start) }
    return out.toByteArray()
  }

  // PNG

  private class Chunk(val type: String, val start: Int, val end: Int, val dataStart: Int, val dataEnd: Int)

  private val PNG_META = setOf("tEXt", "zTXt", "iTXt", "eXIf", "tIME")

  private fun pngChunks(b: ByteArray): List<Chunk> {
    val list = ArrayList<Chunk>()
    list += Chunk("sig", 0, 8, 8, 8)
    var i = 8
    while (i + 12 <= b.size) {
      val len = be32(b, i)
      require(len in 0..(b.size - i - 12).toLong())
      val type = latin(b, i + 4, i + 8)
      val end = i + 12 + len.toInt()
      list += Chunk(type, i, end, i + 8, i + 8 + len.toInt())
      i = end
      if (type == "IEND") break
    }
    if (i < b.size) list += Chunk("trailer", i, b.size, i, b.size)
    return list
  }

  private fun readPng(b: ByteArray): MetaReport {
    val fields = ArrayList<MetaField>()
    for (c in pngChunks(b)) when (c.type) {
      "tEXt", "zTXt", "iTXt" -> {
        val zero = (c.dataStart until c.dataEnd).firstOrNull { b[it].toInt() == 0 } ?: c.dataEnd
        val keyword = latin(b, c.dataStart, zero)
        val value = if (c.type == "tEXt") clip(latin(b, minOf(zero + 1, c.dataEnd), c.dataEnd)) else ""
        fields += when (keyword.lowercase()) {
          "author" -> MetaField(MetaKind.AUTHOR, value.ifEmpty { keyword })
          "software" -> MetaField(MetaKind.SOFTWARE, value.ifEmpty { keyword })
          "creation time" -> MetaField(MetaKind.DATE, value.ifEmpty { keyword })
          "copyright" -> MetaField(MetaKind.COPYRIGHT, value.ifEmpty { keyword })
          "title" -> MetaField(MetaKind.TITLE, value.ifEmpty { keyword })
          "xml:com.adobe.xmp" -> MetaField(MetaKind.XMP, "XMP")
          "comment", "description" -> MetaField(MetaKind.COMMENT, value.ifEmpty { keyword })
          else -> MetaField(MetaKind.PROPERTIES, clip(keyword))
        }
        if (keyword == "XML:com.adobe.xmp") fields += xmpFields(latin(b, c.dataStart, c.dataEnd)).filter { it.kind != MetaKind.XMP }
      }
      "eXIf" -> {
        val base = if (ascii(b, c.dataStart, "Exif\u0000\u0000")) c.dataStart + 6 else c.dataStart
        fields += readTiff(b, base, c.dataEnd).first
      }
      "tIME" -> if (c.dataEnd - c.dataStart >= 7) {
        fields += MetaField(MetaKind.DATE, "%04d-%02d-%02d %02d:%02d".format(be16(b, c.dataStart), u8(b, c.dataStart + 2), u8(b, c.dataStart + 3), u8(b, c.dataStart + 4), u8(b, c.dataStart + 5)))
      }
    }
    return MetaReport("PNG", true, fields.distinctBy { it.kind to it.value }, true)
  }

  private fun cleanPng(b: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(b.size)
    pngChunks(b).filter { it.type !in PNG_META }.forEach { out.write(b, it.start, it.end - it.start) }
    return out.toByteArray()
  }

  // WebP (RIFF)

  private val WEBP_META = setOf("EXIF", "XMP ")

  private fun riffChunks(b: ByteArray): List<Chunk> {
    val list = ArrayList<Chunk>()
    var i = 12
    val end = minOf(b.size.toLong(), 8 + le32(b, 4)).toInt()
    while (i + 8 <= end) {
      val len = le32(b, i + 4)
      require(len in 0..(end - i - 8).toLong())
      val padded = i + 8 + len.toInt() + (len.toInt() and 1)
      list += Chunk(latin(b, i, i + 4), i, minOf(padded, end), i + 8, i + 8 + len.toInt())
      i = padded
    }
    return list
  }

  private fun readWebp(b: ByteArray): MetaReport {
    val fields = ArrayList<MetaField>()
    for (c in riffChunks(b)) when (c.type) {
      "EXIF" -> {
        val base = if (ascii(b, c.dataStart, "Exif\u0000\u0000")) c.dataStart + 6 else c.dataStart
        fields += readTiff(b, base, c.dataEnd).first
      }
      "XMP " -> fields += xmpFields(latin(b, c.dataStart, c.dataEnd))
    }
    return MetaReport("WebP", true, fields.distinctBy { it.kind to it.value }, true)
  }

  private fun cleanWebp(b: ByteArray): ByteArray {
    val body = ByteArrayOutputStream(b.size)
    for (c in riffChunks(b)) {
      if (c.type in WEBP_META) continue
      if (c.type == "VP8X") {
        val copy = b.copyOfRange(c.start, c.end)
        // The flags of the extended header: EXIF (0x08) and XMP (0x04) no longer present
        copy[8] = (copy[8].toInt() and 0x08.inv() and 0x04.inv()).toByte()
        body.write(copy)
      } else body.write(b, c.start, c.end - c.start)
    }
    val size = body.size() + 4
    val out = ByteArrayOutputStream(size + 8)
    out.write("RIFF".toByteArray(Charsets.ISO_8859_1))
    out.write(byteArrayOf(size.toByte(), (size ushr 8).toByte(), (size ushr 16).toByte(), (size ushr 24).toByte()))
    out.write("WEBP".toByteArray(Charsets.ISO_8859_1))
    body.writeTo(out)
    return out.toByteArray()
  }

  // GIF

  private class GifBlock(val start: Int, val end: Int, val meta: Boolean, val comment: Boolean)

  private fun subBlocksEnd(b: ByteArray, from: Int): Int {
    var i = from
    while (true) {
      require(i < b.size)
      val n = u8(b, i)
      i += 1 + n
      if (n == 0) return i
    }
  }

  private fun gifBlocks(b: ByteArray): List<GifBlock> {
    val list = ArrayList<GifBlock>()
    val flags = u8(b, 10)
    var i = 13 + if (flags and 0x80 != 0) 3 * (1 shl ((flags and 7) + 1)) else 0
    require(i <= b.size)
    list += GifBlock(0, i, false, false)
    while (i < b.size) {
      when (u8(b, i)) {
        0x3B -> {
          list += GifBlock(i, b.size, false, false)
          return list
        }
        0x2C -> {
          val f = u8(b, i + 9)
          val data = i + 10 + if (f and 0x80 != 0) 3 * (1 shl ((f and 7) + 1)) else 0
          val end = subBlocksEnd(b, data + 1)
          list += GifBlock(i, end, false, false)
          i = end
        }
        0x21 -> {
          val label = u8(b, i + 1)
          val end = subBlocksEnd(b, i + 2)
          val app = label == 0xFF && ascii(b, i + 2, "\u000bXMP DataXMP")
          list += GifBlock(i, end, label == 0xFE || app, label == 0xFE)
          i = end
        }
        else -> throw IllegalArgumentException("bad block")
      }
    }
    return list
  }

  private fun readGif(b: ByteArray): MetaReport {
    val fields = gifBlocks(b).filter { it.meta }.map { if (it.comment) MetaField(MetaKind.COMMENT, "comment") else MetaField(MetaKind.XMP, "XMP") }
    return MetaReport("GIF", true, fields.distinctBy { it.kind }, true)
  }

  private fun cleanGif(b: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(b.size)
    gifBlocks(b).filter { !it.meta }.forEach { out.write(b, it.start, it.end - it.start) }
    return out.toByteArray()
  }

  // HEIC, HEIF, AVIF: read only

  private fun readHeif(b: ByteArray): MetaReport {
    val fields = ArrayList<MetaField>()
    // The Exif item is "Exif\0\0" (after a 4-byte offset) followed by a TIFF header
    var i = 0
    while (i + 10 < b.size) {
      if (ascii(b, i, "Exif\u0000\u0000") && (ascii(b, i + 6, "II*\u0000") || ascii(b, i + 6, "MM\u0000*"))) {
        try {
          fields += readTiff(b, i + 6, b.size).first
          break
        } catch (e: Exception) { }
      }
      i++
    }
    // XMP lies in the metadata at the start
    val text = String(b, 0, minOf(b.size, SCAN_BYTES), Charsets.ISO_8859_1)
    val x = text.indexOf("<x:xmpmeta")
    if (x >= 0) fields += xmpFields(text.substring(x, minOf(text.length, x + 64 * 1024)))
    return MetaReport("HEIF", true, fields.distinctBy { it.kind to it.value }, false)
  }

  // ISO base media (MP4, MOV, M4A, 3GP)

  private class Box(val type: String, val start: Int, val end: Int, val dataStart: Int)

  private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> {
    val list = ArrayList<Box>()
    var i = from
    while (i + 8 <= to) {
      var size = be32(b, i)
      var header = 8
      if (size == 1L) {
        require(i + 16 <= to)
        size = be64(b, i + 8)
        header = 16
      } else if (size == 0L) size = (to - i).toLong()
      require(size >= header && i + size <= to)
      list += Box(latin(b, i + 4, i + 8), i, i + size.toInt(), i + header)
      i += size.toInt()
    }
    return list
  }

  private val ISO_CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "edts", "dinf")
  private const val XMP_UUID = "be7acfcb97a942e89c71999491e3afac"

  /** Metadata boxes: udta and meta anywhere in moov or at the top, and the XMP uuid box. */
  private fun isMetaBox(b: ByteArray, x: Box): Boolean =
    x.type == "udta" || x.type == "meta" || (x.type == "uuid" && x.end - x.start >= 24 && b.copyOfRange(x.dataStart, x.dataStart + 16).joinToString("") { "%02x".format(it) } == XMP_UUID)

  /** Walks the box tree: [onBox] for every box with its depth. */
  private fun walk(b: ByteArray, from: Int, to: Int, depth: Int, onBox: (Box, Int) -> Unit) {
    for (x in boxes(b, from, to)) {
      onBox(x, depth)
      if (x.type in ISO_CONTAINERS) walk(b, x.dataStart, x.end, depth + 1, onBox)
    }
  }

  private fun readIso(b: ByteArray): MetaReport {
    val fields = ArrayList<MetaField>()
    walk(b, 0, b.size, 0) { x, _ ->
      when {
        x.type == "mvhd" || x.type == "tkhd" || x.type == "mdhd" -> {
          val version = u8(b, x.dataStart)
          val created = if (version == 1) be64(b, x.dataStart + 4) else be32(b, x.dataStart + 4)
          if (created != 0L) fields += MetaField(MetaKind.DATE, isoDate(created))
        }
        isMetaBox(b, x) -> fields += isoMetaFields(b, x)
      }
    }
    return MetaReport("MP4", true, fields.distinctBy { it.kind to it.value }, true)
  }

  private fun isoDate(secondsSince1904: Long): String {
    val epoch = secondsSince1904 - 2082844800L
    return java.time.Instant.ofEpochSecond(epoch).toString().replace('T', ' ').removeSuffix("Z")
  }

  /** What a metadata box holds, by the atoms and keys named in it (a scan of its bytes; values only where they are plain). */
  private fun isoMetaFields(b: ByteArray, x: Box): List<MetaField> {
    if (x.type == "uuid") return listOf(MetaField(MetaKind.XMP, "XMP")) + xmpFields(latin(b, x.dataStart, x.end)).filter { it.kind != MetaKind.XMP }
    val s = latin(b, x.dataStart, x.end)
    val fields = ArrayList<MetaField>()
    fun atom(name: String) = s.indexOf(name)
    fun valueAfter(at: Int): String {
      // QuickTime user data text: size(2) language(2) text; iTunes: data box with 8 bytes of type and locale
      val dataAt = s.indexOf("data", at)
      val raw = if (dataAt in at..at + 16) s.substring(minOf(s.length, dataAt + 12), minOf(s.length, dataAt + 12 + 80)) else s.substring(minOf(s.length, at + 8), minOf(s.length, at + 8 + 80))
      return clip(raw.takeWhile { it.code in 0x20..0x7e || it.code >= 0xa0 })
    }
    val xyz = atom("©xyz")
    if (xyz >= 0) fields += MetaField(MetaKind.LOCATION, valueAfter(xyz).ifBlank { "GPS" })
    val iso = atom("location.ISO6709")
    if (iso >= 0) fields += MetaField(MetaKind.LOCATION, "GPS")
    for ((name, kind) in listOf("©mak" to MetaKind.CAMERA, "©mod" to MetaKind.CAMERA, "©swr" to MetaKind.SOFTWARE, "©too" to MetaKind.SOFTWARE,
      "©day" to MetaKind.DATE, "©nam" to MetaKind.TITLE, "©ART" to MetaKind.AUTHOR, "©aut" to MetaKind.AUTHOR, "©cmt" to MetaKind.COMMENT,
      "©alb" to MetaKind.TAGS, "covr" to MetaKind.THUMBNAIL)) {
      val at = atom(name)
      if (at >= 0) fields += MetaField(kind, if (kind == MetaKind.THUMBNAIL) "cover" else valueAfter(at).ifBlank { kind.name.lowercase() })
    }
    for ((key, kind) in listOf("quicktime.make" to MetaKind.CAMERA, "quicktime.model" to MetaKind.CAMERA, "quicktime.software" to MetaKind.SOFTWARE, "quicktime.creationdate" to MetaKind.DATE)) {
      if (s.contains(key)) fields += MetaField(kind, key.substringAfter('.'))
    }
    if (fields.isEmpty() && x.end - x.dataStart > 8) fields += MetaField(MetaKind.PROPERTIES, x.type)
    return fields
  }

  /** The cleaned copy: metadata boxes become `free` boxes of the same size (zeroed), creation and modification times zero. Every offset stays valid. */
  private fun cleanIso(b: ByteArray): ByteArray {
    val out = b.copyOf()
    walk(b, 0, b.size, 0) { x, _ ->
      when {
        x.type == "mvhd" || x.type == "tkhd" || x.type == "mdhd" -> {
          val version = u8(b, x.dataStart)
          val n = if (version == 1) 16 else 8
          out.fill(0, x.dataStart + 4, x.dataStart + 4 + n)
        }
        isMetaBox(b, x) -> {
          // The type is at bytes 4 to 7 of the box, also with a 64-bit size (which stays at bytes 8 to 15)
          "free".forEachIndexed { k, c -> out[x.start + 4 + k] = c.code.toByte() }
          out.fill(0, x.dataStart, x.end)
        }
      }
    }
    return out
  }

  /** The content of an ISO file for [contentHash]: every box except metadata boxes, `free` boxes and the times in the headers. */
  private fun isoContent(b: ByteArray, md: MessageDigest) {
    walk(b, 0, b.size, 0) { x, _ ->
      when {
        x.type in ISO_CONTAINERS || x.type == "free" || x.type == "skip" || isMetaBox(b, x) -> {}
        x.type == "mvhd" || x.type == "tkhd" || x.type == "mdhd" -> {
          val version = u8(b, x.dataStart)
          val skipEnd = x.dataStart + 4 + if (version == 1) 16 else 8
          md.update(b, x.dataStart, 4)
          md.update(b, skipEnd, x.end - skipEnd)
        }
        else -> md.update(b, x.start, x.end - x.start)
      }
    }
  }

  // MP3 (ID3)

  private fun syncsafe(b: ByteArray, i: Int): Int = (u8(b, i) shl 21) or (u8(b, i + 1) shl 14) or (u8(b, i + 2) shl 7) or u8(b, i + 3)

  /** The audio of an MP3: after the ID3v2 tag, before an ID3v1 tag. */
  private fun mp3Audio(b: ByteArray): Pair<Int, Int> {
    var s = 0
    while (ascii(b, s, "ID3") && s + 10 <= b.size) {
      val footer = u8(b, s + 5) and 0x10 != 0
      s += 10 + syncsafe(b, s + 6) + if (footer) 10 else 0
      require(s <= b.size)
    }
    val e = if (b.size - s >= 128 && ascii(b, b.size - 128, "TAG")) b.size - 128 else b.size
    return s to e
  }

  private fun readMp3(b: ByteArray): MetaReport {
    val fields = ArrayList<MetaField>()
    if (ascii(b, 0, "ID3")) {
      val major = u8(b, 3)
      val end = minOf(b.size, 10 + syncsafe(b, 6))
      var i = 10
      if (u8(b, 5) and 0x40 != 0 && i + 4 <= end) i += if (major == 4) syncsafe(b, i) else (be32(b, i).toInt() + 4)
      while (i + 10 <= end) {
        val id = latin(b, i, i + 4)
        if (!id.all { it.isLetterOrDigit() }) break
        val size = if (major == 4) syncsafe(b, i + 4) else be32(b, i + 4).toInt()
        if (size < 0 || i + 10 + size > end) break
        val data = i + 10
        fun text(): String {
          if (size < 2) return ""
          val enc = u8(b, data)
          val cs = when (enc) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
          return clip(String(b, data + 1, size - 1, cs).trimEnd('\u0000'))
        }
        when (id) {
          "TIT2" -> fields += MetaField(MetaKind.TITLE, text())
          "TPE1", "TPE2", "TCOM", "TEXT" -> fields += MetaField(MetaKind.AUTHOR, text())
          "TALB", "TCON", "TRCK" -> fields += MetaField(MetaKind.TAGS, text())
          "TDRC", "TYER", "TDAT", "TDEN" -> fields += MetaField(MetaKind.DATE, text())
          "TSSE", "TENC" -> fields += MetaField(MetaKind.SOFTWARE, text())
          "TCOP" -> fields += MetaField(MetaKind.COPYRIGHT, text())
          "COMM", "USLT" -> fields += MetaField(MetaKind.COMMENT, "comment")
          "APIC" -> fields += MetaField(MetaKind.THUMBNAIL, "cover")
          else -> fields += MetaField(MetaKind.PROPERTIES, id)
        }
        i += 10 + size
      }
      if (fields.isEmpty()) fields += MetaField(MetaKind.TAGS, "ID3")
    }
    if (b.size >= 128 && ascii(b, b.size - 128, "TAG")) fields += MetaField(MetaKind.TAGS, "ID3v1")
    return MetaReport("MP3", true, fields.filter { it.value.isNotBlank() }.distinctBy { it.kind to it.value }, true)
  }

  private fun cleanMp3(b: ByteArray): ByteArray {
    val (s, e) = mp3Audio(b)
    return b.copyOfRange(s, e)
  }

  // PDF: read only

  /** How much of the start and of the end of a large file is searched for text metadata. */
  private const val SCAN_BYTES = 8 * 1024 * 1024

  private fun readPdf(b: ByteArray): MetaReport {
    // The document information and XMP are near the start or in the trailer at the end
    val whole = b.size <= 2 * SCAN_BYTES
    val s = if (whole) String(b, Charsets.ISO_8859_1)
    else String(b, 0, SCAN_BYTES, Charsets.ISO_8859_1) + String(b, b.size - SCAN_BYTES, SCAN_BYTES, Charsets.ISO_8859_1)
    val fields = ArrayList<MetaField>()
    for ((key, kind) in listOf("/Author" to MetaKind.AUTHOR, "/Creator" to MetaKind.SOFTWARE, "/Producer" to MetaKind.SOFTWARE, "/Title" to MetaKind.TITLE,
      "/Subject" to MetaKind.TITLE, "/Keywords" to MetaKind.TAGS, "/CreationDate" to MetaKind.DATE, "/ModDate" to MetaKind.DATE)) {
      var at = s.indexOf(key)
      while (at >= 0) {
        val after = s.substring(at + key.length, minOf(s.length, at + key.length + 200)).trimStart()
        val value = when {
          after.startsWith("(") -> after.drop(1).takeWhile { it != ')' }
          after.startsWith("<") && !after.startsWith("<<") -> pdfHex(after.drop(1).takeWhile { it != '>' })
          else -> null
        }
        if (value != null && value.isNotBlank()) {
          fields += MetaField(kind, clip(value))
          break
        }
        at = s.indexOf(key, at + 1)
      }
    }
    val x = s.indexOf("<x:xmpmeta")
    if (x >= 0) fields += xmpFields(s.substring(x, minOf(s.length, x + 64 * 1024)))
    // Properties in compressed object streams cannot be seen without inflating them: then not "clean"
    val hidden = fields.isEmpty() && (s.contains("/ObjStm") || !whole)
    return MetaReport("PDF", !hidden, fields.distinctBy { it.kind to it.value }, false)
  }

  private fun pdfHex(h: String): String {
    val clean = h.filter { it.isLetterOrDigit() }
    val bytes = ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    return if (bytes.size >= 2 && u8(bytes, 0) == 0xFE && u8(bytes, 1) == 0xFF) String(bytes, Charsets.UTF_16BE) else String(bytes, Charsets.ISO_8859_1)
  }

  // OOXML, OpenDocument, EPUB: read only

  private fun readZip(b: ByteArray): MetaReport {
    val fields = ArrayList<MetaField>()
    var kind = "ZIP"
    ZipInputStream(ByteArrayInputStream(b)).use { z ->
      while (true) {
        val e = z.nextEntry ?: break
        val name = e.name
        val interesting = name == "docProps/core.xml" || name == "docProps/app.xml" || name == "docProps/custom.xml" || name == "meta.xml" ||
          name.endsWith("comments.xml") || name.endsWith(".opf") || name == "mimetype" || name == "[Content_Types].xml"
        if (!interesting) continue
        val text = String(z.readNBytes(1024 * 1024), Charsets.UTF_8)
        when {
          name == "[Content_Types].xml" -> kind = "Office"
          name == "mimetype" -> kind = if (text.contains("epub")) "EPUB" else "OpenDocument"
          name == "docProps/core.xml" -> {
            xmlValue(text, "dc:creator")?.let { fields += MetaField(MetaKind.AUTHOR, it) }
            xmlValue(text, "cp:lastModifiedBy")?.let { fields += MetaField(MetaKind.AUTHOR, it) }
            xmlValue(text, "dcterms:created")?.let { fields += MetaField(MetaKind.DATE, it) }
            xmlValue(text, "dcterms:modified")?.let { fields += MetaField(MetaKind.DATE, it) }
            xmlValue(text, "dc:title")?.let { fields += MetaField(MetaKind.TITLE, it) }
            xmlValue(text, "dc:subject")?.let { fields += MetaField(MetaKind.TITLE, it) }
            xmlValue(text, "cp:keywords")?.let { fields += MetaField(MetaKind.TAGS, it) }
            xmlValue(text, "dc:description")?.let { fields += MetaField(MetaKind.COMMENT, it) }
          }
          name == "docProps/app.xml" -> {
            xmlValue(text, "Company")?.let { fields += MetaField(MetaKind.PROPERTIES, it) }
            xmlValue(text, "Manager")?.let { fields += MetaField(MetaKind.AUTHOR, it) }
            xmlValue(text, "Application")?.let { fields += MetaField(MetaKind.SOFTWARE, it) }
          }
          name == "docProps/custom.xml" -> if (text.contains("<property")) fields += MetaField(MetaKind.PROPERTIES, "custom")
          name == "meta.xml" -> {
            xmlValue(text, "meta:initial-creator")?.let { fields += MetaField(MetaKind.AUTHOR, it) }
            xmlValue(text, "dc:creator")?.let { fields += MetaField(MetaKind.AUTHOR, it) }
            xmlValue(text, "meta:creation-date")?.let { fields += MetaField(MetaKind.DATE, it) }
            xmlValue(text, "dc:date")?.let { fields += MetaField(MetaKind.DATE, it) }
            xmlValue(text, "meta:generator")?.let { fields += MetaField(MetaKind.SOFTWARE, it) }
          }
          name.endsWith("comments.xml") -> Regex("w:author=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.distinct().take(5).forEach { fields += MetaField(MetaKind.AUTHOR, clip(it)) }
          name.endsWith(".opf") -> {
            xmlValue(text, "dc:creator")?.let { fields += MetaField(MetaKind.AUTHOR, it) }
            xmlValue(text, "dc:date")?.let { fields += MetaField(MetaKind.DATE, it) }
          }
        }
      }
    }
    // A plain ZIP archive (not a document) is not read for metadata
    val readable = kind != "ZIP"
    return MetaReport(kind, readable, fields.filter { it.value.isNotBlank() }.distinctBy { it.kind to it.value }, false)
  }

  private fun xmlValue(text: String, tag: String): String? =
    Regex("<$tag(?:\\s[^>]*)?>([^<]*)</$tag>").find(text)?.groupValues?.get(1)?.let { clip(it) }?.takeIf { it.isNotBlank() }
}
