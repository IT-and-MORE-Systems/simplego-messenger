package chat.simplex.common.simplego

import org.bouncycastle.crypto.engines.XSalsa20Engine
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import java.io.File
import java.io.IOException
import java.util.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * B30: the range reader of the core's local file encryption. The files are made here as secretbox in one
 * stream (XSalsa20, the Poly1305 key from the first 32 bytes of the keystream, the tag after the
 * ciphertext); that this is the core's format is checked on the device against the core itself
 * (test entry vault_stream).
 */
class SimpleGoCryptoFileReaderTest {
  private val random = Random(30)

  /** The core's file encryption as simplexmq writes it: XSalsa20 keyed with HSalsa20(key, 0^16), Poly1305 key from the first 32 bytes, tail tag. */
  private fun encrypt(plain: ByteArray, key: ByteArray, nonce: ByteArray): ByteArray {
    val engine = XSalsa20Engine()
    engine.init(true, ParametersWithIV(KeyParameter(SimpleGoCryptoFileReader.hsalsa20(key, ByteArray(16))), nonce))
    val polyKey = ByteArray(32)
    engine.processBytes(ByteArray(32), 0, 32, polyKey, 0)
    val cipher = ByteArray(plain.size)
    engine.processBytes(plain, 0, plain.size, cipher, 0)
    val mac = Poly1305()
    mac.init(KeyParameter(polyKey))
    mac.update(cipher, 0, cipher.size)
    val tag = ByteArray(16)
    mac.doFinal(tag, 0)
    return cipher + tag
  }

  private fun file(bytes: ByteArray): File = File.createTempFile("b30", ".bin").apply { deleteOnExit(); writeBytes(bytes) }

  @Test
  fun anyRangeDecryptsAfterTheTagWasChecked() {
    val key = random.nextBytes(32)
    val nonce = random.nextBytes(24)
    val plain = random.nextBytes(300_001)
    // The Vault's zero padding after the core's file is not read
    val f = file(encrypt(plain, key, nonce) + ByteArray(4096))
    SimpleGoCryptoFileReader(f, key, nonce, plain.size + 16L).use { r ->
      assertEquals(plain.size.toLong(), r.size)
      assertFailsWith<IOException> { r.readAt(0, ByteArray(10), 0, 10) }
      assertTrue(r.verify())
      for (pos in listOf(0, 1, 31, 32, 63, 64, 65, 1000, 65_536, 299_990, 300_000)) {
        val buf = ByteArray(5000)
        val n = r.readAt(pos.toLong(), buf, 0, buf.size)
        assertEquals(minOf(5000, plain.size - pos), n)
        assertContentEquals(plain.copyOfRange(pos, pos + n), buf.copyOf(n))
      }
      assertEquals(-1, r.readAt(plain.size.toLong(), ByteArray(4), 0, 4))
    }
  }

  @Test
  fun aChangedFileOrAWrongKeyFailsTheTag() {
    val key = random.nextBytes(32)
    val nonce = random.nextBytes(24)
    val enc = encrypt(random.nextBytes(1000), key, nonce)
    val changed = enc.copyOf().also { it[500] = (it[500].toInt() xor 1).toByte() }
    SimpleGoCryptoFileReader(file(changed), key, nonce, enc.size.toLong()).use { assertFalse(it.verify()) }
    SimpleGoCryptoFileReader(file(enc), random.nextBytes(32), nonce, enc.size.toLong()).use { assertFalse(it.verify()) }
    // A file shorter than its length or arguments of the wrong size are refused
    assertFailsWith<IOException> { SimpleGoCryptoFileReader(file(enc), key, nonce, enc.size + 1L) }
    assertFailsWith<IOException> { SimpleGoCryptoFileReader(file(enc), key.copyOf(16), nonce, enc.size.toLong()) }
  }

  /**
   * HSalsa20 against the published NaCl test vector (crypto_box beforenm in "Cryptography in NaCl",
   * section 9: the shared secret of Alice and Bob gives this first key).
   */
  @Test
  fun hsalsa20MatchesTheNaclVector() {
    fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val shared = hex("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")
    val k = SimpleGoCryptoFileReader.hsalsa20(shared, ByteArray(16))
    assertContentEquals(hex("1b27556473e985d462cd51197a9a46c76009549eac6474f206c4ee0844f68389"), k)
  }

  @Test
  fun theArgumentsAreReadInBothBase64Forms() {
    val k = random.nextBytes(32)
    assertContentEquals(k, SimpleGoCryptoFileReader.decodeArg(Base64.getEncoder().encodeToString(k)))
    assertContentEquals(k, SimpleGoCryptoFileReader.decodeArg(Base64.getUrlEncoder().withoutPadding().encodeToString(k)))
  }
}
