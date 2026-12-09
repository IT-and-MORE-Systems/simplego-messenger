package chat.simplex.app.unlock

import java.io.File
import java.io.FileOutputStream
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

  /** Deletes the chip key (used only when everything is erased). */
  fun delete()
}

/** AES-256-GCM of one slot. The two slots must be interchangeable, so nothing here depends on a slot index. */
interface SlotAead {
  fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray): ByteArray

  /** The plaintext, or null if [key] does not open [ciphertext]. */
  fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray?

  /** The same with the associated data of the first file version (only read, for the migration). */
  fun openV1(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray? = open(key, nonce, ciphertext)
}

object JcaSlotAead : SlotAead {
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val TAG_BITS = 128
  private val aad = "simplego-slot-v2".toByteArray(Charsets.US_ASCII)
  private val aadV1 = "simplego-slot-v1".toByteArray(Charsets.US_ASCII)

  override fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray): ByteArray = seal(key, nonce, plaintext, aad)

  override fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray? = open(key, nonce, ciphertext, aad)

  override fun openV1(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray? = open(key, nonce, ciphertext, aadV1)

  /** Seals under the first file version's associated data (tests of the migration only). */
  fun sealV1(key: ByteArray, nonce: ByteArray, plaintext: ByteArray): ByteArray = seal(key, nonce, plaintext, aadV1)

  private fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, ad: ByteArray): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
    cipher.updateAAD(ad)
    return cipher.doFinal(plaintext)
  }

  private fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, ad: ByteArray): ByteArray? = try {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
    cipher.updateAAD(ad)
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

/**
 * What a correct calculation opens: the slot ([index], which is also the storage root it opens),
 * the database key, the flag byte of the slot and the key that opened it (for reseals while unlocked).
 * [oldFormat] is true for a slot of the first file version, which the unlock reseals in the new one.
 */
class OpenedSlot(var databaseKey: String, val kek: ByteArray, val index: Int = 0, var flag: Int = 0, val oldFormat: Boolean = false) {
  fun wipe() = kek.fill(0)
}

/**
 * The key slots file in `noBackupFilesDir`: version (1 byte), one salt, two slots of identical size.
 * Each slot is a nonce and its content sealed with AES-256-GCM under its own unlock key
 * `KEK = HKDF-SHA256(HMAC_chip(Argon2id(calculation, salt)), info = "simplego-kek-v1")`. Slot X opens
 * storage root X. An unused slot holds random bytes of the same size. The slot index is not part of the
 * associated data, so the two slots are interchangeable; nothing in the file says which one is in use.
 *
 * Content of a slot (version 2): 2 bytes length, the database key (UTF-8), zero padding, and the flag
 * byte as the last byte of [PLAIN_BYTES]. Version 1 (B24) had no flag byte and another associated
 * data; it is still read, and the slot that opens is resealed in version 2 by [migrate].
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

  /** True if the file has the form of a known version; a damaged file counts as missing. */
  fun isWellFormed(): Boolean = exists() && file.length() == FILE_BYTES.toLong() && file.inputStream().use { it.read() }.let { it == VERSION.toInt() || it == VERSION_1.toInt() }

  /** True if the file is of the first version (B24) and waits for its migration. */
  fun isOldFormat(): Boolean = isWellFormed() && file.inputStream().use { it.read() } == VERSION_1.toInt()

  /** Creates the file: a new salt, slot A under [code] with flag 0, slot B random. Replaces an existing file. */
  fun create(code: String, databaseKey: String) {
    val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
    val kek = kek(code, salt)
    try {
      val slotA = seal(kek, databaseKey, 0)
      val slotB = randomSlot()
      write(VERSION, salt, slotA, slotB)
    } finally {
      kek.fill(0)
    }
  }

  /**
   * Derives the key once and tries both slots, always both and always in the same order.
   * The slot that opens is the match (slot A first if both did, which [sealCode] never allows).
   */
  fun open(code: String): OpenedSlot? {
    val parts = read() ?: return null
    val kek = kek(code, parts.salt)
    val old = parts.version == VERSION_1
    val plainA = tryOpen(kek, parts.a, old)
    val plainB = tryOpen(kek, parts.b, old)
    val index = if (plainA != null) 0 else if (plainB != null) 1 else -1
    val plain = plainA ?: plainB
    val key = plain?.let { decode(it) }
    val flag = if (plain != null && !old) plain[PLAIN_BYTES - 1].toInt() and 0xff else 0
    plainA?.fill(0)
    plainB?.fill(0)
    if (key == null) {
      kek.fill(0)
      return null
    }
    return OpenedSlot(key, kek, index, flag, old)
  }

  /** True if [kek] opens slot [index] (no content is kept). */
  fun opensSlot(kek: ByteArray, index: Int): Boolean {
    val parts = read() ?: return false
    val plain = tryOpen(kek, parts.slot(index), parts.version == VERSION_1) ?: return false
    plain.fill(0)
    return true
  }

  /** Slot [index] gets [databaseKey] and [flag] under [kek] with a new nonce; salt and the other slot stay byte-identical. */
  fun resealSlot(index: Int, kek: ByteArray, databaseKey: String, flag: Int) {
    val parts = read() ?: throw IOException("no key slots")
    val sealed = seal(kek, databaseKey, flag)
    write(VERSION, parts.salt, if (index == 0) sealed else parts.a, if (index == 1) sealed else parts.b)
  }

  /** Slot A under [kek] with flag 0 (B24 callers). */
  fun resealA(kek: ByteArray, databaseKey: String) = resealSlot(0, kek, databaseKey, 0)

  /**
   * The first version's file in the new format: the slot that [opened] is resealed with flag 0, the
   * other slot and the salt stay byte-identical. One atomic replacement of the file, so an
   * interruption leaves either the old or the new file, and the old one migrates at the next unlock.
   */
  fun migrate(opened: OpenedSlot) {
    if (!isOldFormat()) return
    resealSlot(opened.index, opened.kek, opened.databaseKey, 0)
  }

  /**
   * Change of the calculation of the open slot [index]: the slot under the KEK of [newCode], with
   * its [flag]; salt and the other slot stay byte-identical. Refused if [newCode] opens the other
   * slot. Returns the new KEK.
   */
  fun changeCode(index: Int, newCode: String, databaseKey: String, flag: Int): ByteArray {
    val parts = read() ?: throw IOException("no key slots")
    val kek = kek(newCode, parts.salt)
    try {
      if (tryOpen(kek, parts.slot(1 - index), parts.version == VERSION_1)?.also { it.fill(0) } != null) {
        throw IllegalArgumentException("the calculation opens the other slot")
      }
      val sealed = seal(kek, databaseKey, flag)
      write(VERSION, parts.salt, if (index == 0) sealed else parts.a, if (index == 1) sealed else parts.b)
    } catch (e: Exception) {
      kek.fill(0)
      throw e
    }
    return kek
  }

  /** Change of the calculation of slot A with flag 0 (B24 callers). */
  fun changeCode(newCode: String, databaseKey: String): ByteArray = changeCode(0, newCode, databaseKey, 0)

  /**
   * Seals [databaseKey] with [flag] into slot [index] under the KEK of [code]; the other slot and
   * the salt stay byte-identical. Refused if [code] opens the other slot.
   */
  fun sealCode(index: Int, code: String, databaseKey: String, flag: Int) {
    changeCode(index, code, databaseKey, flag).fill(0)
  }

  /** The KEK of [code] under this file's salt (the caller wipes it). */
  fun kekOf(code: String): ByteArray? {
    val parts = read() ?: return null
    return kek(code, parts.salt)
  }

  /** Slot [index] gets random bytes; salt and the other slot stay byte-identical. */
  fun randomize(index: Int) {
    val parts = read() ?: throw IOException("no key slots")
    write(parts.version, parts.salt, if (index == 0) randomSlot() else parts.a, if (index == 1) randomSlot() else parts.b)
  }

  /** Overwrites the file with random bytes of its size (synced), then deletes it. */
  fun destroy(): Boolean {
    File(file.parentFile, file.name + ".tmp").delete()
    if (file.isFile) {
      try {
        FileOutputStream(file).use { out ->
          out.write(ByteArray(file.length().toInt().coerceAtLeast(FILE_BYTES)).also { random.nextBytes(it) })
          out.fd.sync()
        }
      } catch (e: Exception) {
        // The delete below still runs
      }
    }
    return !file.exists() || file.delete()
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

  private fun seal(kek: ByteArray, databaseKey: String, flag: Int): ByteArray {
    val bytes = databaseKey.toByteArray(Charsets.UTF_8)
    require(bytes.size <= PLAIN_BYTES - 3) { "database key too long" }
    require(flag in 0..255) { "flag out of range" }
    val plain = ByteArray(PLAIN_BYTES)
    plain[0] = (bytes.size shr 8).toByte()
    plain[1] = bytes.size.toByte()
    bytes.copyInto(plain, 2)
    plain[PLAIN_BYTES - 1] = flag.toByte()
    val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
    try {
      return nonce + aead.seal(kek, nonce, plain)
    } finally {
      plain.fill(0)
      bytes.fill(0)
    }
  }

  private fun randomSlot(): ByteArray = ByteArray(SLOT_BYTES).also { random.nextBytes(it) }

  private fun tryOpen(kek: ByteArray, slot: ByteArray, old: Boolean): ByteArray? {
    val nonce = slot.copyOfRange(0, NONCE_BYTES)
    val ct = slot.copyOfRange(NONCE_BYTES, slot.size)
    return if (old) aead.openV1(kek, nonce, ct) else aead.open(kek, nonce, ct)
  }

  private fun decode(plain: ByteArray): String? {
    if (plain.size != PLAIN_BYTES) return null
    val len = ((plain[0].toInt() and 0xff) shl 8) or (plain[1].toInt() and 0xff)
    if (len > PLAIN_BYTES - 2) return null
    return String(plain, 2, len, Charsets.UTF_8)
  }

  private class Parts(val version: Byte, val salt: ByteArray, val a: ByteArray, val b: ByteArray) {
    fun slot(index: Int) = if (index == 0) a else b
  }

  private fun read(): Parts? {
    if (!isWellFormed()) return null
    val bytes = file.readBytes()
    val salt = bytes.copyOfRange(1, 1 + SALT_BYTES)
    val a = bytes.copyOfRange(1 + SALT_BYTES, 1 + SALT_BYTES + SLOT_BYTES)
    val b = bytes.copyOfRange(1 + SALT_BYTES + SLOT_BYTES, FILE_BYTES)
    return Parts(bytes[0], salt, a, b)
  }

  /** Writes the whole file to a temporary file, syncs it and moves it over the old one in one atomic step. */
  private fun write(version: Byte, salt: ByteArray, a: ByteArray, b: ByteArray) {
    require(a.size == SLOT_BYTES && b.size == SLOT_BYTES)
    val tmp = File(file.parentFile, file.name + ".tmp")
    FileOutputStream(tmp).use { out ->
      out.write(byteArrayOf(version) + salt + a + b)
      out.fd.sync()
    }
    try {
      Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (e: Exception) {
      tmp.delete()
      throw IOException("cannot store the key slots")
    }
  }

  companion object {
    const val FILE_NAME = "keyslots.bin"
    const val VERSION: Byte = 2
    const val VERSION_1: Byte = 1
    const val SALT_BYTES = 16
    const val NONCE_BYTES = 12
    const val PLAIN_BYTES = 256
    const val TAG_BYTES = 16
    const val SLOT_BYTES = NONCE_BYTES + PLAIN_BYTES + TAG_BYTES
    const val FILE_BYTES = 1 + SALT_BYTES + 2 * SLOT_BYTES
    private const val HASH_BYTES = 32
    private val INFO = "simplego-kek-v1".toByteArray(Charsets.US_ASCII)

    /** Flag byte of a slot: nothing happens to the other root. */
    const val FLAG_KEEP = 0

    /** Flag byte of a slot: the other root is erased when this slot opens. */
    const val FLAG_ERASE = 1
  }
}
