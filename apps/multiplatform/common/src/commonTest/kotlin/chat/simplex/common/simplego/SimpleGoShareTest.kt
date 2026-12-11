package chat.simplex.common.simplego

import chat.simplex.common.model.CryptoFileArgs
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** B32: sharing an encrypted chat file through the app's own provider, decrypting in memory. Files made in the test. */
class SimpleGoShareTest {
  private val random = Random(32)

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

  private fun b64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)

  private class Made(val file: File, val args: CryptoFileArgs, val plain: ByteArray)

  private fun made(size: Int = 70_000): Made {
    val key = random.nextBytes(32)
    val nonce = random.nextBytes(24)
    val plain = random.nextBytes(size)
    val f = File.createTempFile("b32", ".bin").apply { deleteOnExit(); writeBytes(encrypt(plain, key, nonce)) }
    return Made(f, CryptoFileArgs(b64(key), b64(nonce)), plain)
  }

  @Test
  fun aTokenLeadsToItsFileUntilItExpires() {
    val m = made(10)
    val t0 = 1_000_000L
    val token = SimpleGoShare.register(m.file.path, m.args, "a.pdf", "application/pdf", now = t0)
    val e = SimpleGoShare.lookup(token, now = t0 + 1)
    assertEquals("a.pdf", e?.name)
    assertEquals("application/pdf", e?.mime)
    // The address names neither the path nor a key
    assertTrue(token.length == 32 && token.all { it in '0'..'9' || it in 'a'..'f' })
    assertTrue(!token.contains(m.args.fileKey) && !token.contains(m.file.name))
    // Expires
    assertNull(SimpleGoShare.lookup(token, now = t0 + SimpleGoShare.TTL_MS))
    assertNull(SimpleGoShare.lookup(token, now = t0 + 1))
    assertNull(SimpleGoShare.lookup("not-a-token"))
    assertNull(SimpleGoShare.lookup(null))
  }

  @Test
  fun everyShareGetsItsOwnTokenAndClearForgetsThem() {
    val m = made(10)
    val a = SimpleGoShare.register(m.file.path, m.args, "a", "text/plain")
    val b = SimpleGoShare.register(m.file.path, m.args, "a", "text/plain")
    assertNotEquals(a, b)
    SimpleGoShare.clear()
    assertNull(SimpleGoShare.lookup(a))
    assertNull(SimpleGoShare.lookup(b))
  }

  @Test
  fun theOtherAppReadsTheContentDecryptedInMemoryAtAnyOffset() {
    val m = made()
    val token = SimpleGoShare.register(m.file.path, m.args, "x.bin", "application/octet-stream")
    val e = SimpleGoShare.lookup(token)!!
    SimpleGoShare.open(e).use { r ->
      assertEquals(m.plain.size.toLong(), r.size)
      // Read it as a proxy file descriptor would: pieces at arbitrary offsets, then in order
      val out = ByteArray(m.plain.size)
      var pos = 0
      while (pos < out.size) {
        val buf = ByteArray(8192)
        val n = r.readAt(pos.toLong(), buf, 0, buf.size)
        assertTrue(n > 0)
        System.arraycopy(buf, 0, out, pos, n)
        pos += n
      }
      assertContentEquals(m.plain, out)
      val buf = ByteArray(100)
      assertEquals(100, r.readAt(12_345, buf, 0, 100))
      assertContentEquals(m.plain.copyOfRange(12_345, 12_445), buf)
    }
    // The file on storage was never changed into plain text
    assertTrue(!m.file.readBytes().copyOf(m.plain.size).contentEquals(m.plain))
  }

  @Test
  fun aChangedFileDoesNotOpen() {
    val m = made()
    val bytes = m.file.readBytes()
    bytes[100] = (bytes[100].toInt() xor 1).toByte()
    m.file.writeBytes(bytes)
    val token = SimpleGoShare.register(m.file.path, m.args, "x.bin", "application/octet-stream")
    assertFailsWith<IOException> { SimpleGoShare.open(SimpleGoShare.lookup(token)!!) }
  }
}
