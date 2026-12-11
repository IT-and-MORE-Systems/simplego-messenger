package chat.simplex.app.vault

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Small test files for the metadata tests, made here (B30): a 16 x 12 gradient JPEG (encoded once by the
 * JDK's ImageIO, which Android unit tests cannot load, and kept here as text), a PNG built with zlib, and a
 * lab location near 0° N, 0° E (not a real place). No real photo is used.
 */
object VaultMetaTestFiles {
  private const val JPEG_BASE64 = "/9j/4AAQSkZJRgABAgAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAAMABADASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwDz+x8N9Pk/SuksfDfT5P0rq7Gxg4+SuksbGDj5K8PFZrMyyHOqmh//2Q=="

  fun plainJpeg(): ByteArray = Base64.getDecoder().decode(JPEG_BASE64)

  private fun be16(n: Int) = byteArrayOf((n ushr 8).toByte(), n.toByte())
  private fun be32(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
  private fun ascii(s: String) = s.toByteArray(Charsets.ISO_8859_1)

  fun pngChunk(type: String, data: ByteArray): ByteArray {
    val crc = CRC32().apply { update(ascii(type)); update(data) }.value.toInt()
    return be32(data.size) + ascii(type) + data + be32(crc)
  }

  /** A 16 x 12 RGB PNG: IHDR, one IDAT of the deflated rows (filter 0), IEND. */
  fun plainPng(): ByteArray {
    val w = 16
    val h = 12
    val raw = ByteArrayOutputStream()
    for (y in 0 until h) {
      raw.write(0)
      for (x in 0 until w) { raw.write(x * 15); raw.write(y * 20); raw.write(0x40) }
    }
    val d = Deflater()
    d.setInput(raw.toByteArray())
    d.finish()
    val buf = ByteArray(4096)
    val n = d.deflate(buf)
    d.end()
    val ihdr = be32(w) + be32(h) + byteArrayOf(8, 2, 0, 0, 0)
    return byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + pngChunk("IHDR", ihdr) + pngChunk("IDAT", buf.copyOf(n)) + pngChunk("IEND", ByteArray(0))
  }

  /** The decoded rows of a PNG (its IDAT data inflated): what a decoder turns into pixels. */
  fun pngRaw(png: ByteArray): ByteArray {
    val idat = ByteArrayOutputStream()
    var i = 8
    while (i + 12 <= png.size) {
      val len = ((png[i].toInt() and 0xff) shl 24) or ((png[i + 1].toInt() and 0xff) shl 16) or ((png[i + 2].toInt() and 0xff) shl 8) or (png[i + 3].toInt() and 0xff)
      if (String(png, i + 4, 4, Charsets.ISO_8859_1) == "IDAT") idat.write(png, i + 8, len)
      i += 12 + len
    }
    val inf = Inflater()
    inf.setInput(idat.toByteArray())
    val out = ByteArray(64 * 1024)
    val n = inf.inflate(out)
    inf.end()
    return out.copyOf(n)
  }

  /**
   * What a JPEG decoder turns into pixels: every segment except APPn and comments (quantisation and
   * Huffman tables, the frame, the scan header) and the scan data. Equal input, equal pixels.
   */
  fun jpegDecoderInput(b: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    var i = 2
    while (i + 4 <= b.size) {
      val m = b[i + 1].toInt() and 0xff
      val len = ((b[i + 2].toInt() and 0xff) shl 8) or (b[i + 3].toInt() and 0xff)
      if (m == 0xDA) {
        out.write(b, i, b.size - i)
        break
      }
      if (m !in 0xE0..0xEF && m != 0xFE) out.write(b, i, 2 + len)
      i += 2 + len
    }
    return out.toByteArray()
  }

  /** The plain JPEG with an EXIF segment: camera, date, serial number and a GPS position near 0° N, 0° E. */
  fun jpegWithLocation(): ByteArray {
    val plain = plainJpeg()
    // TIFF: IFD0 (Make, Model, DateTime, SN via EXIF, GPS pointer), EXIF IFD (serial), GPS IFD
    val out = ByteArrayOutputStream()
    out.write(ascii("MM")); out.write(be16(42)); out.write(be32(8))
    val ifd0At = 8
    val ifd0Size = 2 + 5 * 12 + 4
    val exifAt = ifd0At + ifd0Size
    val exifSize = 2 + 1 * 12 + 4
    val gpsAt = exifAt + exifSize
    val gpsSize = 2 + 4 * 12 + 4
    var data = gpsAt + gpsSize
    val dataOut = ByteArrayOutputStream()
    fun entry(tag: Int, type: Int, count: Int, value: ByteArray) {
      out.write(be16(tag)); out.write(be16(type)); out.write(be32(count))
      if (value.size <= 4) out.write(value + ByteArray(4 - value.size)) else { out.write(be32(data)); dataOut.write(value); data += value.size }
    }
    out.write(be16(5))
    entry(0x010F, 2, 7, ascii("LabCam\u0000"))
    entry(0x0110, 2, 7, ascii("Test 1\u0000"))
    entry(0x0132, 2, 20, ascii("2026:12:11 10:00:00\u0000"))
    entry(0x8769, 4, 1, be32(exifAt))
    entry(0x8825, 4, 1, be32(gpsAt))
    out.write(be32(0))
    out.write(be16(1))
    entry(0xA431, 2, 9, ascii("SN-LAB-1\u0000"))
    out.write(be32(0))
    out.write(be16(4))
    entry(1, 2, 2, ascii("N\u0000"))
    entry(2, 5, 3, be32(0) + be32(1) + be32(30) + be32(1) + be32(0) + be32(1))
    entry(3, 2, 2, ascii("E\u0000"))
    entry(4, 5, 3, be32(0) + be32(1) + be32(15) + be32(1) + be32(0) + be32(1))
    out.write(be32(0))
    out.write(dataOut.toByteArray())
    val payload = ascii("Exif\u0000\u0000") + out.toByteArray()
    val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte()) + be16(payload.size + 2) + payload
    return plain.copyOfRange(0, 2) + app1 + plain.copyOfRange(2, plain.size)
  }
}
