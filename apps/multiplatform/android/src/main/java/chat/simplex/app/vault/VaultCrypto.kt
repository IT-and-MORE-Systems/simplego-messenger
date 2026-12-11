package chat.simplex.app.vault

import chat.simplex.app.unlock.Hkdf
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The cryptography of the Vault, from the platform's JCA (AES-256-GCM, HMAC-SHA256 for HKDF); no
 * primitive of its own.
 *
 * - Vault key: HKDF-SHA256(database key of the root, info "simplego-vault-v1"), 32 bytes.
 * - Index: AES-256-GCM under the vault key, a fresh random 96-bit nonce per write, associated data
 *   "simplego-vault-index-v1". The sealed file is padded to steps of [INDEX_STEP] bytes.
 * - Blobs: each item has its own random 256-bit key and 56-bit nonce prefix (both only in the index).
 *   The content is cut into chunks of [CHUNK_PLAIN] bytes, each sealed with AES-256-GCM to
 *   [CHUNK_BYTES] on disk; the nonce of a chunk is the prefix, the chunk index (32 bits) and a last-chunk
 *   flag byte, so chunks cannot be reordered, dropped or cut off unnoticed. Zero padding after the content
 *   fills the blob to [paddedChunks]; the content's length is in the index.
 */
object VaultCrypto {
  const val KEY_BYTES = 32
  const val PREFIX_BYTES = 7
  const val NONCE_BYTES = 12
  const val TAG_BYTES = 16
  const val CHUNK_BYTES = 64 * 1024
  const val CHUNK_PLAIN = CHUNK_BYTES - TAG_BYTES
  const val INDEX_STEP = 16 * 1024
  private const val MIB_CHUNKS = (1024 * 1024) / CHUNK_BYTES

  private val VAULT_INFO = "simplego-vault-v1".toByteArray(Charsets.US_ASCII)
  private val INDEX_AD = "simplego-vault-index-v1".toByteArray(Charsets.US_ASCII)
  private val BLOB_AD = "simplego-vault-blob-v1".toByteArray(Charsets.US_ASCII)
  private const val TRANSFORMATION = "AES/GCM/NoPadding"

  fun vaultKey(databaseKey: String): ByteArray {
    val ikm = databaseKey.toByteArray(Charsets.UTF_8)
    return Hkdf.sha256(ikm, ByteArray(0), VAULT_INFO).also { ikm.fill(0) }
  }

  // The index

  /** The sealed index: nonce, AES-GCM of (length, content, zero padding), tag; a multiple of [INDEX_STEP]. */
  fun sealIndex(vaultKey: ByteArray, content: ByteArray, random: SecureRandom): ByteArray {
    val overhead = NONCE_BYTES + TAG_BYTES + 4
    val total = ((content.size + overhead + INDEX_STEP - 1) / INDEX_STEP) * INDEX_STEP
    val plain = ByteArray(total - NONCE_BYTES - TAG_BYTES)
    plain[0] = (content.size ushr 24).toByte()
    plain[1] = (content.size ushr 16).toByte()
    plain[2] = (content.size ushr 8).toByte()
    plain[3] = content.size.toByte()
    System.arraycopy(content, 0, plain, 4, content.size)
    val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
    try {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(vaultKey, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
      cipher.updateAAD(INDEX_AD)
      return nonce + cipher.doFinal(plain)
    } finally {
      plain.fill(0)
    }
  }

  /** The content of a sealed index, or null if [vaultKey] does not open it or it was changed. */
  fun openIndex(vaultKey: ByteArray, sealed: ByteArray): ByteArray? {
    if (sealed.size < INDEX_STEP || sealed.size % INDEX_STEP != 0) return null
    val plain = try {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(vaultKey, "AES"), GCMParameterSpec(TAG_BYTES * 8, sealed, 0, NONCE_BYTES))
      cipher.updateAAD(INDEX_AD)
      cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
    } catch (e: Exception) {
      return null
    }
    try {
      val len = ((plain[0].toInt() and 0xff) shl 24) or ((plain[1].toInt() and 0xff) shl 16) or
        ((plain[2].toInt() and 0xff) shl 8) or (plain[3].toInt() and 0xff)
      if (len < 0 || len > plain.size - 4) return null
      return plain.copyOfRange(4, 4 + len)
    } finally {
      plain.fill(0)
    }
  }

  // Blobs

  /** Chunks of a blob for [size] bytes of content: the next 64 KiB below 1 MiB, then the next 1 MiB. */
  fun paddedChunks(size: Long): Long {
    val needed = maxOf(1L, (size + CHUNK_PLAIN - 1) / CHUNK_PLAIN)
    return if (needed < MIB_CHUNKS) needed else ((needed + MIB_CHUNKS - 1) / MIB_CHUNKS) * MIB_CHUNKS
  }

  /** The size of the blob on disk for [size] bytes of content. */
  fun blobBytes(size: Long): Long = paddedChunks(size) * CHUNK_BYTES

  /**
   * The size of a blob that holds [length] bytes as they are (a core-encrypted file) followed by zero
   * padding: the next 64 KiB below 1 MiB (at least 64 KiB), then the next 1 MiB, the same steps as above.
   */
  fun paddedLength(length: Long): Long {
    val k = CHUNK_BYTES.toLong()
    val m = MIB_CHUNKS * k
    return if (length < m) maxOf(k, (length + k - 1) / k * k) else (length + m - 1) / m * m
  }

  private fun chunkNonce(prefix: ByteArray, index: Long, last: Boolean): ByteArray {
    val n = ByteArray(NONCE_BYTES)
    System.arraycopy(prefix, 0, n, 0, PREFIX_BYTES)
    n[7] = (index ushr 24).toByte()
    n[8] = (index ushr 16).toByte()
    n[9] = (index ushr 8).toByte()
    n[10] = index.toByte()
    n[11] = if (last) 1 else 0
    return n
  }

  /**
   * Writes [size] bytes read from [source] as a blob to [out]: every chunk sealed, the padding included.
   * Throws if [source] ends early or holds more than [size] bytes, or as soon as [aborted] is true.
   */
  fun writeBlob(key: ByteArray, prefix: ByteArray, size: Long, source: InputStream, out: OutputStream, aborted: () -> Boolean = { false }) {
    val chunks = paddedChunks(size)
    val plain = ByteArray(CHUNK_PLAIN)
    val sealed = ByteArray(CHUNK_BYTES)
    val spec = SecretKeySpec(key, "AES")
    val cipher = Cipher.getInstance(TRANSFORMATION)
    var left = size
    try {
      for (c in 0 until chunks) {
        if (aborted()) throw IOException("the vault closed")
        val take = minOf(left, CHUNK_PLAIN.toLong()).toInt()
        readFully(source, plain, take)
        if (take < CHUNK_PLAIN) plain.fill(0, take, CHUNK_PLAIN)
        left -= take
        cipher.init(Cipher.ENCRYPT_MODE, spec, GCMParameterSpec(TAG_BYTES * 8, chunkNonce(prefix, c, c == chunks - 1)))
        cipher.updateAAD(BLOB_AD)
        val n = cipher.doFinal(plain, 0, CHUNK_PLAIN, sealed, 0)
        if (n != CHUNK_BYTES) throw IOException("chunk size")
        out.write(sealed)
      }
      if (source.read() != -1) throw IOException("the source is longer than its size")
    } finally {
      plain.fill(0)
    }
  }

  private fun readFully(source: InputStream, buf: ByteArray, len: Int) {
    var off = 0
    while (off < len) {
      val n = source.read(buf, off, len - off)
      if (n < 0) throw EOFException("the source ended early")
      off += n
    }
  }

  /**
   * The content of a blob as a stream: [size] bytes, decrypted chunk by chunk. Every chunk is checked,
   * the padding included, before the stream ends; a changed, missing, reordered or cut blob throws.
   * [blobLength] is the length of the blob on disk.
   */
  class BlobInputStream(
    private val source: InputStream,
    key: ByteArray,
    prefix: ByteArray,
    private val size: Long,
    blobLength: Long,
  ) : InputStream() {
    private val key = key.copyOf()
    private val prefix = prefix.copyOf()
    private val chunks = paddedChunks(size)
    private val cipher = Cipher.getInstance(TRANSFORMATION)
    private val sealed = ByteArray(CHUNK_BYTES)
    private val plain = ByteArray(CHUNK_PLAIN)
    private var chunk = 0L
    private var pos = 0
    private var avail = 0
    private var delivered = 0L
    private var verifiedToEnd = false

    init {
      if (blobLength != chunks * CHUNK_BYTES) throw IOException("the blob has the wrong length")
    }

    private fun nextChunk() {
      if (chunk >= chunks) throw IOException("no chunk left")
      readFully(source, sealed, CHUNK_BYTES)
      try {
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, chunkNonce(prefix, chunk, chunk == chunks - 1)))
        cipher.updateAAD(BLOB_AD)
        cipher.doFinal(sealed, 0, CHUNK_BYTES, plain, 0)
      } catch (e: Exception) {
        throw IOException("a chunk of the blob does not open")
      }
      chunk++
      pos = 0
      avail = CHUNK_PLAIN
    }

    private fun finish() {
      if (verifiedToEnd) return
      while (chunk < chunks) nextChunk()
      if (source.read() != -1) throw IOException("the blob is longer than its chunks")
      verifiedToEnd = true
      plain.fill(0)
    }

    override fun read(): Int {
      val one = ByteArray(1)
      return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (len == 0) return 0
      if (delivered >= size) {
        finish()
        return -1
      }
      if (pos >= avail) nextChunk()
      val n = minOf(len.toLong(), (avail - pos).toLong(), size - delivered).toInt()
      System.arraycopy(plain, pos, b, off, n)
      pos += n
      delivered += n
      return n
    }

    override fun close() {
      plain.fill(0)
      key.fill(0)
      prefix.fill(0)
      source.close()
    }
  }

  /**
   * Random access to the content of a blob (B30: a player seeks in a video or a sound): [readAt] decrypts
   * only the chunk that holds a position, checks its tag (which binds its index and the last-chunk flag)
   * and keeps that one chunk in memory. The blob's length is checked when it opens, so a cut blob is
   * refused. Nothing is written anywhere.
   */
  class BlobReader(file: File, key: ByteArray, prefix: ByteArray, val size: Long) : Closeable {
    private val raf = RandomAccessFile(file, "r")
    private val key = key.copyOf()
    private val prefix = prefix.copyOf()
    private val chunks = paddedChunks(size)
    private val cipher = Cipher.getInstance(TRANSFORMATION)
    private val sealed = ByteArray(CHUNK_BYTES)
    private val plain = ByteArray(CHUNK_PLAIN)
    private var loaded = -1L

    init {
      if (raf.length() != chunks * CHUNK_BYTES) {
        raf.close()
        throw IOException("the blob has the wrong length")
      }
    }

    private fun load(c: Long) {
      raf.seek(c * CHUNK_BYTES)
      raf.readFully(sealed)
      try {
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, chunkNonce(prefix, c, c == chunks - 1)))
        cipher.updateAAD(BLOB_AD)
        cipher.doFinal(sealed, 0, CHUNK_BYTES, plain, 0)
      } catch (e: Exception) {
        loaded = -1
        plain.fill(0)
        throw IOException("a chunk of the blob does not open")
      }
      loaded = c
    }

    /** Up to [len] bytes of the content from [position] into [buf]; -1 at the end. */
    @Synchronized
    fun readAt(position: Long, buf: ByteArray, off: Int, len: Int): Int {
      if (position < 0 || position >= size) return -1
      if (len == 0) return 0
      val c = position / CHUNK_PLAIN
      if (c != loaded) load(c)
      val inChunk = (position % CHUNK_PLAIN).toInt()
      val n = minOf(len.toLong(), (CHUNK_PLAIN - inChunk).toLong(), size - position).toInt()
      System.arraycopy(plain, inChunk, buf, off, n)
      return n
    }

    @Synchronized
    override fun close() {
      plain.fill(0)
      key.fill(0)
      prefix.fill(0)
      loaded = -1
      raf.close()
    }
  }
}
