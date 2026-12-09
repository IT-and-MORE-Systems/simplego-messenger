package chat.simplex.app.unlock

import java.io.File
import java.security.SecureRandom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The slot format with the flag byte and the migration of a B24 slot file. */
class SlotFormatTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val code = "3141+5926"
  private val dk = "dGVzdC1kYXRhYmFzZS1rZXktMzItYnl0ZXMtbG9uZw=="
  private val file get() = File(tmp.root, "keyslots.bin")
  private val chip = FakeChip()
  private val argon = FastArgon()

  private fun slots() = KeySlots(file, chip, argon)

  /** A slot file exactly as B24 wrote it: version 1, slot A under the v1 associated data without a flag, slot B random. */
  private fun writeB24File(): ByteArray {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val kek = Hkdf.sha256(chip.hmac(argon.hash(code.toByteArray(), salt, 0, 0, 0, 32)), ByteArray(0), "simplego-kek-v1".toByteArray())
    val bytes = dk.toByteArray()
    val plain = ByteArray(KeySlots.PLAIN_BYTES)
    plain[0] = (bytes.size shr 8).toByte()
    plain[1] = bytes.size.toByte()
    bytes.copyInto(plain, 2)
    val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
    val slotA = nonce + JcaSlotAead.sealV1(kek, nonce, plain)
    val slotB = ByteArray(KeySlots.SLOT_BYTES).also { SecureRandom().nextBytes(it) }
    val raw = byteArrayOf(1) + salt + slotA + slotB
    file.writeBytes(raw)
    return raw
  }

  @Test
  fun theFlagIsSealedInTheSlotAndBothSlotsKeepOneSize() {
    val s = slots()
    s.create(code, dk)
    assertEquals(KeySlots.VERSION, s.rawFile()!![0])
    assertEquals(KeySlots.FLAG_KEEP, s.open(code)!!.flag)
    val kek = s.open(code)!!.kek
    s.resealSlot(1, kek.copyOf(), "b3RoZXI=", KeySlots.FLAG_ERASE)
    // Same key in both slots would be refused by sealCode; here only the format is checked
    assertEquals(KeySlots.FILE_BYTES, s.rawFile()!!.size)
    val a = s.rawFile()!!.copyOfRange(17, 17 + KeySlots.SLOT_BYTES)
    val b = s.rawFile()!!.copyOfRange(17 + KeySlots.SLOT_BYTES, KeySlots.FILE_BYTES)
    assertEquals(a.size, b.size)
    assertTrue(s.opensSlot(kek, 1))
  }

  @Test
  fun aB24FileOpensAndIsMigratedAtTheUnlockWithSlotBAndTheSaltKept() {
    val raw = writeB24File()
    val s = slots()
    assertTrue(s.isWellFormed())
    assertTrue(s.isOldFormat())
    val record = SlotCodeRecord(s, EmergencyCalculationTest.NoLegacy, {}, { dk })
    assertTrue(record.verify(code))
    // Only the check: nothing written before "="
    assertArrayEquals(raw, file.readBytes())
    val opened = record.completeUnlock(dk)!!
    assertEquals(0, opened.index)
    val after = file.readBytes()
    assertEquals(KeySlots.VERSION, after[0])
    assertEquals(raw.size, after.size)
    assertArrayEquals("salt", raw.copyOfRange(1, 17), after.copyOfRange(1, 17))
    assertArrayEquals("slot B", raw.copyOfRange(17 + KeySlots.SLOT_BYTES, raw.size), after.copyOfRange(17 + KeySlots.SLOT_BYTES, after.size))
    val again = s.open(code)!!
    assertEquals(dk, again.databaseKey)
    assertEquals(KeySlots.FLAG_KEEP, again.flag)
    assertFalse(again.oldFormat)
  }

  @Test
  fun aMigrationInterruptedBeforeTheUnlockOrInTheWriteRepeatsAtTheNextUnlock() {
    val raw = writeB24File()
    val s = slots()
    // Interrupted after the check, before "=": the file is untouched
    var record = SlotCodeRecord(s, EmergencyCalculationTest.NoLegacy, {}, { dk })
    assertTrue(record.verify(code))
    record.discard()
    assertArrayEquals(raw, file.readBytes())
    // Interrupted in the write: a half written temporary file beside the old file
    File(tmp.root, "keyslots.bin.tmp").writeBytes(ByteArray(100))
    assertTrue(s.isOldFormat())
    record = SlotCodeRecord(s, EmergencyCalculationTest.NoLegacy, {}, { dk })
    assertTrue(record.verify(code))
    assertNotNull(record.completeUnlock(dk))
    assertFalse(s.isOldFormat())
    assertFalse(File(tmp.root, "keyslots.bin.tmp").exists())
    assertEquals(dk, s.open(code)!!.databaseKey)
  }

  @Test
  fun aWrongCalculationOnAB24FileOpensNothingAndMigratesNothing() {
    val raw = writeB24File()
    val record = SlotCodeRecord(slots(), EmergencyCalculationTest.NoLegacy, {}, { dk })
    assertFalse(record.verify("2718+2818"))
    assertNull(record.completeUnlock(dk))
    assertArrayEquals(raw, file.readBytes())
  }

  @Test
  fun aDatabaseKeyChangeInTheSecondRootResealsSlotBOnly() {
    val s = slots()
    s.create(code, dk)
    s.sealCode(1, "2718*2818", "c2Vjb25k", KeySlots.FLAG_ERASE)
    val a = s.rawFile()!!.copyOfRange(17, 17 + KeySlots.SLOT_BYTES)
    val record = SlotCodeRecord(s, EmergencyCalculationTest.NoLegacy, {}, { null })
    assertTrue(record.verify("2718*2818"))
    record.completeUnlock(null)
    assertTrue(record.databaseKeyChanged("bmV3"))
    assertArrayEquals(a, s.rawFile()!!.copyOfRange(17, 17 + KeySlots.SLOT_BYTES))
    val opened = s.open("2718*2818")!!
    assertEquals("bmV3", opened.databaseKey)
    assertEquals(KeySlots.FLAG_ERASE, opened.flag)
  }

  @Test
  fun destroyLeavesNoSlotFile() {
    val s = slots()
    s.create(code, dk)
    assertTrue(s.destroy())
    assertFalse(file.exists())
    assertNull(s.open(code))
  }
}
