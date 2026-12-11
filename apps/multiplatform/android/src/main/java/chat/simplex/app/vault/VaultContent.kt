package chat.simplex.app.vault

/** What a file really is, by its content. */
enum class ContentKind { PICTURE, VIDEO, AUDIO, DOCUMENT }

/**
 * Recognises a file by its first bytes (Sascha 2026-12-10 19:46: the Vault section follows what the file
 * really is, not how it was sent), with the file name's extension only as a fallback. Works on bytes
 * already in memory; it never reads or writes anything itself.
 *
 * Documents (B30, Phone addendum 4 section 2): PDF; Office OOXML (a ZIP whose first entry is
 * `[Content_Types].xml`); OpenDocument and EPUB (a ZIP whose first entry `mimetype` says so); old Office
 * (OLE); RTF; plain text (valid UTF-8 without NUL) named `.txt`, `.md` or `.csv`.
 */
object VaultContent {
  /** How many first bytes [kind] looks at (enough for a ZIP's first entry and the `mimetype` of OpenDocument and EPUB). */
  const val HEAD_BYTES = 512

  /** The kind by the first bytes [head], else by the extension of [fileName] (a text name only if the bytes are text), else null. */
  fun kind(head: ByteArray, fileName: String): ContentKind? {
    val ext = extension(fileName)
    return byContent(head, ext) ?: if (head.isNotEmpty() && ext in TEXT_EXTENSIONS) null else byExtension(fileName)
  }

  fun extension(fileName: String): String = fileName.substringAfterLast('.', "").lowercase()

  private fun ascii(h: ByteArray, at: Int, s: String): Boolean =
    h.size >= at + s.length && s.indices.all { h[at + it] == s[it].code.toByte() }

  private fun bytes(h: ByteArray, at: Int, vararg b: Int): Boolean =
    h.size >= at + b.size && b.indices.all { (h[at + it].toInt() and 0xff) == b[it] }

  private val PICTURE_BRANDS = setOf("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1", "avif", "avis")
  private val AUDIO_BRANDS = setOf("M4A ", "M4B ", "M4P ", "F4A ", "F4B ")
  private val AUDIO_EXTENSIONS = setOf("m4a", "m4b", "aac", "mp3", "ogg", "oga", "opus", "wav", "flac", "weba", "mka", "amr", "3ga")
  private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "3gp", "3g2", "webm", "mkv", "avi", "ogv", "ts", "mpg", "mpeg", "wmv")
  private val PICTURE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "bmp", "tif", "tiff", "dng")
  private val TEXT_EXTENSIONS = setOf("txt", "md", "csv")
  private val DOCUMENT_EXTENSIONS = setOf(
    "pdf", "doc", "docx", "docm", "dot", "dotx", "xls", "xlsx", "xlsm", "xlt", "xltx", "ppt", "pptx", "pptm", "pot", "potx",
    "odt", "ods", "odp", "odg", "ott", "ots", "otp", "epub", "rtf", "txt", "md", "csv",
  )
  /** OLE files that are not documents. */
  private val OLE_NOT_DOCUMENTS = setOf("msi", "msg", "msp", "db")

  private fun byContent(h: ByteArray, ext: String): ContentKind? = when {
    bytes(h, 0, 0xFF, 0xD8, 0xFF) -> ContentKind.PICTURE
    bytes(h, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> ContentKind.PICTURE
    ascii(h, 0, "GIF87a") || ascii(h, 0, "GIF89a") -> ContentKind.PICTURE
    ascii(h, 0, "RIFF") && ascii(h, 8, "WEBP") -> ContentKind.PICTURE
    ascii(h, 0, "RIFF") && ascii(h, 8, "WAVE") -> ContentKind.AUDIO
    ascii(h, 0, "RIFF") && ascii(h, 8, "AVI ") -> ContentKind.VIDEO
    ascii(h, 0, "II*\u0000") || ascii(h, 0, "MM\u0000*") -> ContentKind.PICTURE
    // ISO base media (MP4, MOV, 3GP, M4A, HEIC, AVIF): the brand after "ftyp"
    ascii(h, 4, "ftyp") && h.size >= 12 -> {
      val brand = String(h, 8, 4, Charsets.ISO_8859_1)
      when {
        brand.lowercase() in PICTURE_BRANDS -> ContentKind.PICTURE
        brand in AUDIO_BRANDS -> ContentKind.AUDIO
        // A generic brand (isom, mp42 ...) is also used for sound alone: the extension tells
        ext in AUDIO_EXTENSIONS -> ContentKind.AUDIO
        else -> ContentKind.VIDEO
      }
    }
    // Matroska and WebM (EBML): video, unless the extension says sound alone
    bytes(h, 0, 0x1A, 0x45, 0xDF, 0xA3) -> if (ext in AUDIO_EXTENSIONS) ContentKind.AUDIO else ContentKind.VIDEO
    // Ogg: sound, unless the extension says video
    ascii(h, 0, "OggS") -> if (ext == "ogv") ContentKind.VIDEO else ContentKind.AUDIO
    ascii(h, 0, "fLaC") || ascii(h, 0, "ID3") || ascii(h, 0, "#!AMR") -> ContentKind.AUDIO
    // MPEG audio frame sync (MP3 without a tag)
    h.size >= 2 && (h[0].toInt() and 0xff) == 0xFF && (h[1].toInt() and 0xE0) == 0xE0 && ext == "mp3" -> ContentKind.AUDIO
    ascii(h, 0, "%PDF") -> ContentKind.DOCUMENT
    ascii(h, 0, "{\\rtf") -> ContentKind.DOCUMENT
    bytes(h, 0, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1) -> if (ext in OLE_NOT_DOCUMENTS) null else ContentKind.DOCUMENT
    bytes(h, 0, 0x50, 0x4B, 0x03, 0x04) -> zipDocument(h)
    ext in TEXT_EXTENSIONS && isText(h) -> ContentKind.DOCUMENT
    else -> null
  }

  /** A ZIP by its first entry: OOXML (`[Content_Types].xml`), or OpenDocument and EPUB (`mimetype`, stored, naming the type). */
  private fun zipDocument(h: ByteArray): ContentKind? {
    if (h.size < 30) return null
    val nameLen = (h[26].toInt() and 0xff) or ((h[27].toInt() and 0xff) shl 8)
    val extraLen = (h[28].toInt() and 0xff) or ((h[29].toInt() and 0xff) shl 8)
    if (h.size < 30 + nameLen) return null
    val name = String(h, 30, nameLen, Charsets.ISO_8859_1)
    if (name == "[Content_Types].xml") return ContentKind.DOCUMENT
    if (name == "mimetype") {
      val at = 30 + nameLen + extraLen
      val type = if (h.size > at) String(h, at, minOf(h.size - at, 80), Charsets.ISO_8859_1) else ""
      if (type.startsWith("application/vnd.oasis.opendocument") || type.startsWith("application/epub+zip")) return ContentKind.DOCUMENT
    }
    return null
  }

  /**
   * A document with a structure of its own by its first bytes (PDF, RTF, OLE, ZIP): never shown as plain
   * text, even when all its bytes happen to be text (a PDF written in ASCII would show its source).
   */
  fun isFormattedDocument(h: ByteArray): Boolean =
    ascii(h, 0, "%PDF") || ascii(h, 0, "{\\rtf") ||
      bytes(h, 0, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1) || bytes(h, 0, 0x50, 0x4B, 0x03, 0x04)

  /** Valid UTF-8 without NUL; a character cut off at the end of the first bytes is allowed. */
  fun isText(h: ByteArray): Boolean {
    if (h.isEmpty()) return false
    var i = 0
    while (i < h.size) {
      val c = h[i].toInt() and 0xff
      if (c == 0) return false
      val n = when {
        c < 0x80 -> 0
        c in 0xC2..0xDF -> 1
        c in 0xE0..0xEF -> 2
        c in 0xF0..0xF4 -> 3
        else -> return false
      }
      for (k in 1..n) {
        if (i + k >= h.size) return true
        if ((h[i + k].toInt() and 0xC0) != 0x80) return false
      }
      i += n + 1
    }
    return true
  }

  private fun byExtension(fileName: String): ContentKind? = when (extension(fileName)) {
    in PICTURE_EXTENSIONS -> ContentKind.PICTURE
    in VIDEO_EXTENSIONS -> ContentKind.VIDEO
    in AUDIO_EXTENSIONS -> ContentKind.AUDIO
    in DOCUMENT_EXTENSIONS -> ContentKind.DOCUMENT
    else -> null
  }
}
