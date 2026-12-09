package chat.simplex.app.unlock

import java.io.File
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A software chip: HMAC-SHA256 under a key that never leaves the object. */
class FakeChip(seed: Byte = 1) : Chip {
  private val key = ByteArray(32) { seed }
  var calls = 0
  override val kind: String = "tee"

  override fun hmac(input: ByteArray): ByteArray {
    calls++
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    return mac.doFinal(input)
  }

  override fun delete() {}
}

/** Fast stand-in for Argon2id in these tests (the real function is checked in [UnlockCodeTest]). */
class FastArgon : Argon2idFunction {
  var calls = 0
  override fun hash(password: ByteArray, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int, length: Int): ByteArray {
    calls++
    return MessageDigest.getInstance("SHA-256").digest(salt + password).copyOf(length)
  }
}

/** Counts every attempt to open a slot. */
class CountingAead : SlotAead {
  var opens = 0
  var seals = 0
  override fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray): ByteArray {
    seals++
    return JcaSlotAead.seal(key, nonce, plaintext)
  }

  override fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray? {
    opens++
    return JcaSlotAead.open(key, nonce, ciphertext)
  }
}

class KeySlotsTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val code = "3141+5926"
  private val dk = "dGVzdC1kYXRhYmFzZS1rZXktMzItYnl0ZXMtbG9uZw=="

  private fun slots(file: File = File(tmp.root, "keyslots.bin"), chip: Chip = FakeChip(), argon: Argon2idFunction = FastArgon(), aead: SlotAead = JcaSlotAead) =
    KeySlots(file, chip, argon, aead)

  @Test
  fun theFileHasTheDocumentedFormatAndTwoSlotsOfTheSameSize() {
    val s = slots()
    s.create(code, dk)
    val raw = s.rawFile()!!
    assertEquals(KeySlots.FILE_BYTES, raw.size)
    assertEquals(1 + 16 + 2 * KeySlots.SLOT_BYTES, raw.size)
    assertEquals(KeySlots.VERSION, raw[0])
    assertEquals(KeySlots.NONCE_BYTES + KeySlots.PLAIN_BYTES + KeySlots.TAG_BYTES, KeySlots.SLOT_BYTES)
    assertTrue(s.isWellFormed())
  }

  @Test
  fun aCorrectCalculationOpensSlotA() {
    val s = slots()
    s.create(code, dk)
    val opened = s.open(code)
    assertNotNull(opened)
    assertEquals(dk, opened!!.databaseKey)
    assertEquals(32, opened.kek.size)
  }

  @Test
  fun aWrongCalculationOpensNothingAndChangesNothing() {
    val s = slots()
    s.create(code, dk)
    val before = s.rawFile()
    assertNull(s.open("2718+2818"))
    assertNull(s.open("123456+654321"))
    assertArrayEquals(before, s.rawFile())
  }

  @Test
  fun bothSlotsAreAlwaysTriedForRightAndWrongCalculations() {
    val aead = CountingAead()
    val argon = FastArgon()
    val chip = FakeChip()
    val s = slots(aead = aead, argon = argon, chip = chip)
    s.create(code, dk)
    argon.calls = 0
    chip.calls = 0
    aead.opens = 0
    s.open(code)
    assertEquals("right: two attempts", 2, aead.opens)
    s.open("2718+2818")
    assertEquals("wrong: two more", 4, aead.opens)
    assertEquals("one Argon2id run per candidate", 2, argon.calls)
    assertEquals("one chip operation per candidate", 2, chip.calls)
  }

  @Test
  fun theSlotsAreInterchangeable() {
    // Swapping the two slots in the file gives a file that only the same key opens, from slot B's place
    val s = slots()
    s.create(code, dk)
    val raw = s.rawFile()!!
    val a = raw.copyOfRange(17, 17 + KeySlots.SLOT_BYTES)
    val b = raw.copyOfRange(17 + KeySlots.SLOT_BYTES, raw.size)
    val swapped = raw.copyOfRange(0, 17) + b + a
    File(tmp.root, "keyslots.bin").writeBytes(swapped)
    // Slot A is now random bytes: nothing opens in A, and the match sits in B, which opens root 1 since B25
    val fromB = s.open(code)
    assertNotNull(fromB)
    assertEquals(1, fromB!!.index)
    assertEquals(dk, fromB.databaseKey)
    // The same bytes with the slot index not part of the data: the sealed slot opens under its key from any place
    val aead = JcaSlotAead
    val kekOpened = slots().also { File(tmp.root, "keyslots.bin").writeBytes(raw) }.open(code)!!
    assertNotNull(aead.open(kekOpened.kek, a.copyOfRange(0, 12), a.copyOfRange(12, a.size)))
  }

  @Test
  fun theChipIsPartOfTheKey() {
    val s = slots(chip = FakeChip(1))
    s.create(code, dk)
    val otherPhone = slots(chip = FakeChip(2))
    assertNull("a copy of the file on another phone opens nothing", otherPhone.open(code))
  }

  @Test
  fun changeOfTheCalculationResealsSlotAOnlyAndKeepsSlotBAndTheSalt() {
    val s = slots()
    s.create(code, dk)
    val before = s.rawFile()!!
    val kek = s.changeCode("2718+2818", dk)
    val after = s.rawFile()!!
    val a = 17
    val b = 17 + KeySlots.SLOT_BYTES
    assertArrayEquals("salt", before.copyOfRange(1, 17), after.copyOfRange(1, 17))
    assertArrayEquals("slot B is byte-identical", before.copyOfRange(b, before.size), after.copyOfRange(b, after.size))
    assertFalse("slot A has a new nonce and ciphertext", before.copyOfRange(a, b).contentEquals(after.copyOfRange(a, b)))
    assertEquals(32, kek.size)
    assertNull("the old calculation opens nothing", s.open(code))
    assertEquals(dk, s.open("2718+2818")!!.databaseKey)
  }

  @Test
  fun resealGivesANewNonceAndKeepsSaltAndSlotB() {
    val s = slots()
    s.create(code, dk)
    val before = s.rawFile()!!
    val opened = s.open(code)!!
    s.resealA(opened.kek, "bmV3LWtleQ==")
    val after = s.rawFile()!!
    assertFalse(before.copyOfRange(17, 29).contentEquals(after.copyOfRange(17, 29)))
    assertArrayEquals(before.copyOfRange(17 + KeySlots.SLOT_BYTES, before.size), after.copyOfRange(17 + KeySlots.SLOT_BYTES, after.size))
    assertEquals("bmV3LWtleQ==", s.open(code)!!.databaseKey)
    assertEquals(before.size, after.size)
  }

  @Test
  fun aDamagedFileCountsAsMissing() {
    val s = slots()
    s.create(code, dk)
    File(tmp.root, "keyslots.bin").appendBytes(byteArrayOf(1))
    assertFalse(s.isWellFormed())
    assertNull(s.open(code))
  }

  @Test
  fun hkdfMatchesRfc5869TestCase1() {
    val ikm = ByteArray(22) { 0x0b }
    val salt = ByteArray(13) { it.toByte() }
    val info = ByteArray(10) { (0xf0 + it).toByte() }
    // The first 32 bytes of the RFC 5869 output (one block)
    val okm = Hkdf.sha256(ikm, salt, info, 32)
    val hex = okm.joinToString("") { "%02x".format(it) }
    assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf", hex)
  }

  @Test
  fun aKeyThatIsTooLongIsRefusedNotTruncated() {
    val s = slots()
    val long = "x".repeat(300)
    try {
      s.create(code, long)
      throw AssertionError("expected a refusal")
    } catch (e: IllegalArgumentException) {
      assertFalse(File(tmp.root, "keyslots.bin").exists())
    }
  }
}
