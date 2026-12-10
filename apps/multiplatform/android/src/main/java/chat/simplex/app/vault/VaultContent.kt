package chat.simplex.app.vault

/** What a file really is, by its content. */
enum class ContentKind { PICTURE, VIDEO, AUDIO }

/**
 * Recognises a file by its first bytes (Sascha 2026-12-10 19:46: the Vault section follows what the file
 * really is, not how it was sent), with the file name's extension only as a fallback. Works on bytes
 * already in memory; it never reads or writes anything itself.
 */
object VaultContent {
  /** How many first bytes [kind] looks at. */
  const val HEAD_BYTES = 64

  /** The kind by the first bytes [head], else by the extension of [fileName], else null. */
  fun kind(head: ByteArray, fileName: String): ContentKind? = byContent(head, extension(fileName)) ?: byExtension(fileName)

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
    else -> null
  }

  private fun byExtension(fileName: String): ContentKind? = when (extension(fileName)) {
    in PICTURE_EXTENSIONS -> ContentKind.PICTURE
    in VIDEO_EXTENSIONS -> ContentKind.VIDEO
    in AUDIO_EXTENSIONS -> ContentKind.AUDIO
    else -> null
  }
}
