package chat.simplex.app.unlock

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A non-exportable HMAC-SHA256 key in the security chip. Without this phone, no guess can be checked. */
interface Chip {
  /** Where the key lives: "strongbox" or "tee". */
  val kind: String

  /** HMAC-SHA256 of [input] under the chip key; the key is created on first use. */
  fun hmac(input: ByteArray): ByteArray

  /** Deletes the chip key (used only when everything is erased; no caller in this briefing). */
  fun delete()
}

/** AES-256-GCM of one slot. The two slots must be interchangeable, so nothing here depends on a slot index. */
interface SlotAead {
  fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray): ByteArray

  /** The plaintext, or null if [key] does not open [ciphertext]. */
  fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray?
}

object JcaSlotAead : SlotAead {
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val TAG_BITS = 128
  private val aad = "simplego-slot-v1".toByteArray(Charsets.US_ASCII)

  override fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
    cipher.updateAAD(aad)
    return cipher.doFinal(plaintext)
  }

  override fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray? = try {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
    cipher.updateAAD(aad)
    cipher.doFinal(ciphertext)
  } catch (e: Exception) {
    null
  }
}

/** HKDF (RFC 5869) with HMAC-SHA256, one output block of at most 32 bytes. */
object Hkdf {
  fun sha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int = 32): ByteArray {
    require(length in 1..32)
    val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
    val okm = hmac(prk, info + byteArrayOf(1))
    prk.fill(0)
    return okm.copyOf(length).also { okm.fill(0) }
  }

  private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    return mac.doFinal(data)
  }
}

/** What a correct calculation opens: the database key and the key that opened it (for reseals while unlocked). */
class OpenedSlot(var databaseKey: String, val kek: ByteArray) {
  fun wipe() = kek.fill(0)
}

/**
 * The key slots file in `noBackupFilesDir`: version (1 byte), one salt, two slots of identical size.
 * Each slot is a nonce and the database key sealed with AES-256-GCM under its own unlock key
 * `KEK = HKDF-SHA256(HMAC_chip(Argon2id(calculation, salt)), info = "simplego-kek-v1")`. Slot A holds
 * the database key under the user's calculation, slot B random bytes of the same size (for the
 * emergency calculation of a later briefing). The slot index is not part of the associated data, so
 * the two slots are interchangeable; nothing in the file says which one is in use.
 *
 * Plaintext of a slot: 2 bytes length, the key (UTF-8), zero padding up to [PLAIN_BYTES].
 */
class KeySlots(
  private val file: File,
  private val chip: Chip,
  private val argon2: Argon2idFunction = NativeArgon2id,
  private val aead: SlotAead = JcaSlotAead,
  private val random: SecureRandom = SecureRandom(),
  private val memoryKiB: Int = UnlockCodeHasher.MEMORY_KIB,
  private val iterations: Int = UnlockCodeHasher.ITERATIONS,
  private val parallelism: Int = UnlockCodeHasher.PARALLELISM,
  /** Durations of the two parts of a derivation, never a value; null in release. */
  private val timing: ((String) -> Unit)? = null,
) {
  fun exists(): Boolean = file.isFile

  /** True if the file has the form of this version; a damaged file counts as missing. */
  fun isWellFormed(): Boolean = exists() && file.length() == FILE_BYTES.toLong() && file.inputStream().use { it.read() } == VERSION.toInt()

  /** Creates the file: a new salt, slot A under [code], slot B random. Replaces an existing file. */
  fun create(code: String, databaseKey: String) {
    val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
    val kek = kek(code, salt)
    try {
      val slotA = seal(kek, databaseKey)
      val slotB = ByteArray(SLOT_BYTES).also { random.nextBytes(it) }
      write(salt, slotA, slotB)
    } finally {
      kek.fill(0)
    }
  }

  /**
   * Derives the key once and tries both slots, always both and always in the same order.
   * A slot that opens is the match; only slot A is the user's calculation for now.
   */
  fun open(code: String): OpenedSlot? {
    val (salt, a, b) = read() ?: return null
    val kek = kek(code, salt)
    val plainA = tryOpen(kek, a)
    val plainB = tryOpen(kek, b)
    val key = plainA?.let { decode(it) }
    plainA?.fill(0)
    plainB?.fill(0)
    if (key == null) {
      kek.fill(0)
      return null
    }
    return OpenedSlot(key, kek)
  }

  /** Slot A gets [databaseKey] under [kek] with a new nonce; salt and slot B stay byte-identical. */
  fun resealA(kek: ByteArray, databaseKey: String) {
    val (salt, _, b) = read() ?: throw IOException("no key slots")
    write(salt, seal(kek, databaseKey), b)
  }

  /** Change of the calculation: slot A under the KEK of [newCode]; salt and slot B stay byte-identical. */
  fun changeCode(newCode: String, databaseKey: String): ByteArray {
    val (salt, _, b) = read() ?: throw IOException("no key slots")
    val kek = kek(newCode, salt)
    try {
      write(salt, seal(kek, databaseKey), b)
    } catch (e: Exception) {
      kek.fill(0)
      throw e
    }
    return kek
  }

  fun delete(): Boolean {
    File(file.parentFile, file.name + ".tmp").delete()
    return !file.exists() || file.delete()
  }

  /** The raw slot bytes (tests only; nothing secret that the file does not hold anyway). */
  internal fun rawFile(): ByteArray? = if (file.isFile) file.readBytes() else null

  private fun kek(code: String, salt: ByteArray): ByteArray {
    val password = code.toByteArray(Charsets.US_ASCII)
    val t0 = System.nanoTime()
    val hash = try {
      argon2.hash(password, salt, memoryKiB, iterations, parallelism, HASH_BYTES)
    } finally {
      password.fill(0)
    }
    val t1 = System.nanoTime()
    val mac = try {
      chip.hmac(hash)
    } finally {
      hash.fill(0)
    }
    timing?.invoke("argon2id ${(t1 - t0) / 1_000_000} ms, chip ${(System.nanoTime() - t1) / 1_000_000} ms")
    return Hkdf.sha256(mac, ByteArray(0), INFO).also { mac.fill(0) }
  }

  private fun seal(kek: ByteArray, databaseKey: String): ByteArray {
    val bytes = databaseKey.toByteArray(Charsets.UTF_8)
    require(bytes.size <= PLAIN_BYTES - 2) { "database key too long" }
    val plain = ByteArray(PLAIN_BYTES)
    plain[0] = (bytes.size shr 8).toByte()
    plain[1] = bytes.size.toByte()
    bytes.copyInto(plain, 2)
    val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
    try {
      return nonce + aead.seal(kek, nonce, plain)
    } finally {
      plain.fill(0)
      bytes.fill(0)
    }
  }

  private fun tryOpen(kek: ByteArray, slot: ByteArray): ByteArray? =
    aead.open(kek, slot.copyOfRange(0, NONCE_BYTES), slot.copyOfRange(NONCE_BYTES, slot.size))

  private fun decode(plain: ByteArray): String? {
    if (plain.size != PLAIN_BYTES) return null
    val len = ((plain[0].toInt() and 0xff) shl 8) or (plain[1].toInt() and 0xff)
    if (len > PLAIN_BYTES - 2) return null
    return String(plain, 2, len, Charsets.UTF_8)
  }

  private data class Parts(val salt: ByteArray, val a: ByteArray, val b: ByteArray)

  private fun read(): Parts? {
    if (!isWellFormed()) return null
    val bytes = file.readBytes()
    val salt = bytes.copyOfRange(1, 1 + SALT_BYTES)
    val a = bytes.copyOfRange(1 + SALT_BYTES, 1 + SALT_BYTES + SLOT_BYTES)
    val b = bytes.copyOfRange(1 + SALT_BYTES + SLOT_BYTES, FILE_BYTES)
    return Parts(salt, a, b)
  }

  private fun write(salt: ByteArray, a: ByteArray, b: ByteArray) {
    require(a.size == SLOT_BYTES && b.size == SLOT_BYTES)
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeBytes(byteArrayOf(VERSION) + salt + a + b)
    try {
      Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (e: Exception) {
      tmp.delete()
      throw IOException("cannot store the key slots")
    }
  }

  companion object {
    const val FILE_NAME = "keyslots.bin"
    const val VERSION: Byte = 1
    const val SALT_BYTES = 16
    const val NONCE_BYTES = 12
    const val PLAIN_BYTES = 256
    const val TAG_BYTES = 16
    const val SLOT_BYTES = NONCE_BYTES + PLAIN_BYTES + TAG_BYTES
    const val FILE_BYTES = 1 + SALT_BYTES + 2 * SLOT_BYTES
    private const val HASH_BYTES = 32
    private val INFO = "simplego-kek-v1".toByteArray(Charsets.US_ASCII)
  }
}
