package chat.simplex.app.vault

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * A stand-in for the core's local file encryption in the unit tests (the native core is not loaded
 * there): the content XORed with a SHA-256 keystream of key, nonce and counter, followed by a 16-byte
 * tag (HMAC-SHA256, cut) that [crypto] checks, as the core checks its tag. [reads] counts decryptions.
 */
class FakeCore {
  var reads = 0

  val crypto = CoreFileCrypto { path, key, nonce ->
    reads++
    decrypt(File(path).readBytes(), key, nonce)
  }

  fun encrypt(plain: ByteArray, key: String, nonce: String): ByteArray {
    val body = xor(plain, key, nonce)
    return body + tag(body, key)
  }

  fun decrypt(file: ByteArray, key: String, nonce: String): ByteArray {
    if (file.size < 16) throw IOException("too short")
    val body = file.copyOfRange(0, file.size - 16)
    if (!MessageDigest.isEqual(tag(body, key), file.copyOfRange(file.size - 16, file.size))) throw IOException("bad tag")
    return xor(body, key, nonce)
  }

  /** A received file as the Vault's glue gives it, from the fake-encrypted bytes. */
  fun received(plain: ByteArray, key: String = "file-key", nonce: String = "file-nonce", headBytes: Int = VaultContent.HEAD_BYTES): ReceivedFile {
    val enc = encrypt(plain, key, nonce)
    return ReceivedFile(true, plain.size.toLong(), enc.size.toLong(), key.toByteArray(), nonce.toByteArray(), plain.copyOf(minOf(plain.size, headBytes))) { ByteArrayInputStream(enc) }
  }

  private fun xor(data: ByteArray, key: String, nonce: String): ByteArray {
    val out = ByteArray(data.size)
    var counter = 0
    var off = 0
    while (off < data.size) {
      val block = MessageDigest.getInstance("SHA-256").digest("$key|$nonce|${counter++}".toByteArray())
      for (k in block.indices) {
        if (off + k >= data.size) break
        out[off + k] = (data[off + k].toInt() xor block[k].toInt()).toByte()
      }
      off += block.size
    }
    return out
  }

  private fun tag(body: ByteArray, key: String): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key.toByteArray(), "HmacSHA256"))
    return mac.doFinal(body).copyOf(16)
  }
}
