package chat.simplex.common.simplego

import org.bouncycastle.crypto.engines.XSalsa20Engine
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Base64

/**
 * Random access to a file encrypted by the core's local file encryption (B30: playing a video without a
 * decrypted file). The core (simplexmq Crypto.File.writeFile, Crypto.Lazy.sbInit_) encrypts a file in one
 * stream: XSalsa20 built as a cascade, initialize(key, 16 zero bytes + nonce[0..8]) then
 * derive(nonce[8..24]), which is standard XSalsa20 with the key HSalsa20(file key, 16 zero bytes) and the
 * file's 24-byte nonce; the first 32 bytes of the keystream are the Poly1305 key, the content is XORed with
 * the keystream from byte 32 on, and the 16-byte Poly1305 tag of the whole ciphertext follows it. Layout of
 * [dataLength] bytes in [file]: ciphertext (dataLength - 16 bytes) then the tag; anything after
 * [dataLength] (the Vault's zero padding) is not read.
 *
 * [verify] checks the tag in one streaming pass (nothing is decrypted for it). Only then [readAt]
 * decrypts the requested range in memory: XSalsa20 is a stream cipher, so the keystream is taken from any
 * offset. Nothing decrypted is ever written. Not thread-safe; a player reads from one thread at a time
 * ([readAt] is synchronized).
 */
class SimpleGoCryptoFileReader(file: File, key: ByteArray, nonce: ByteArray, private val dataLength: Long) : Closeable {
  private val raf = RandomAccessFile(file, "r")
  /** The XSalsa20 key of the stream: HSalsa20(file key, 16 zero bytes), as the core's cascade. */
  private val key = if (key.size == KEY_BYTES) hsalsa20(key, ByteArray(16)) else key.copyOf()
  private val nonce = nonce.copyOf()
  private val engine = XSalsa20Engine()
  private var verified = false

  /** The length of the content. */
  val size: Long = dataLength - TAG_BYTES

  init {
    if (this.key.size != KEY_BYTES || this.nonce.size != NONCE_BYTES || dataLength < TAG_BYTES || raf.length() < dataLength) {
      close()
      throw IOException("not a file of the core's local encryption")
    }
  }

  private fun keystreamAt(position: Long) {
    engine.init(false, ParametersWithIV(KeyParameter(key), nonce))
    engine.seekTo(position)
  }

  /** Checks the Poly1305 tag over the whole ciphertext in one pass; true if it matches. */
  @Synchronized
  fun verify(): Boolean {
    keystreamAt(0)
    val polyKey = ByteArray(32)
    engine.processBytes(ByteArray(32), 0, 32, polyKey, 0)
    val mac = Poly1305()
    mac.init(KeyParameter(polyKey))
    polyKey.fill(0)
    val buf = ByteArray(256 * 1024)
    raf.seek(0)
    var left = size
    while (left > 0) {
      val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
      if (n < 0) throw IOException("the file ended early")
      mac.update(buf, 0, n)
      left -= n
    }
    val tag = ByteArray(TAG_BYTES.toInt())
    mac.doFinal(tag, 0)
    val stored = ByteArray(TAG_BYTES.toInt())
    raf.seek(size)
    raf.readFully(stored)
    verified = MessageDigest.isEqual(tag, stored)
    return verified
  }

  /** The tag of this very file was checked before ([SimpleGoCryptoStreams] remembers it per file, length and time). */
  @Synchronized
  internal fun markVerified() {
    verified = true
  }

  /** Up to [len] bytes of the content from [position], decrypted in memory into [buf]; -1 at the end. Only after [verify]. */
  @Synchronized
  fun readAt(position: Long, buf: ByteArray, off: Int, len: Int): Int {
    if (!verified) throw IOException("the tag was not checked")
    if (position < 0 || position >= size) return -1
    val n = minOf(len.toLong(), size - position).toInt()
    if (n == 0) return 0
    raf.seek(position)
    raf.readFully(buf, off, n)
    keystreamAt(32 + position)
    engine.processBytes(buf, off, n, buf, off)
    return n
  }

  @Synchronized
  override fun close() {
    key.fill(0)
    nonce.fill(0)
    verified = false
    runCatching { raf.close() }
  }

  companion object {
    const val KEY_BYTES = 32
    const val NONCE_BYTES = 24
    const val TAG_BYTES = 16L

    private const val SIGMA = "expand 32-byte k"

    private fun le32(b: ByteArray, i: Int): Int =
      (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)

    /** HSalsa20 (20 rounds) of [key] and a 16-byte [input]: the core of Salsa20 without the final addition, words 0, 5, 10, 15, 6, 7, 8, 9. */
    fun hsalsa20(key: ByteArray, input: ByteArray): ByteArray {
      val sigma = SIGMA.toByteArray(Charsets.US_ASCII)
      val st = IntArray(16)
      st[0] = le32(sigma, 0); st[5] = le32(sigma, 4); st[10] = le32(sigma, 8); st[15] = le32(sigma, 12)
      for (k in 0 until 4) { st[1 + k] = le32(key, 4 * k); st[11 + k] = le32(key, 16 + 4 * k) }
      for (k in 0 until 4) st[6 + k] = le32(input, 4 * k)
      val out = IntArray(16)
      org.bouncycastle.crypto.engines.Salsa20Engine.salsaCore(20, st, out)
      val words = intArrayOf(0, 5, 10, 15, 6, 7, 8, 9).map { out[it] - st[it] }
      val r = ByteArray(32)
      words.forEachIndexed { k, w -> for (j in 0 until 4) r[4 * k + j] = (w ushr (8 * j)).toByte() }
      st.fill(0)
      out.fill(0)
      return r
    }

    /** A key or nonce of the core's file arguments (base64url as the core writes it, or base64; padding optional). */
    fun decodeArg(s: String): ByteArray = Base64.getDecoder().decode(s.trim().replace('-', '+').replace('_', '/').trimEnd('='))
  }
}
