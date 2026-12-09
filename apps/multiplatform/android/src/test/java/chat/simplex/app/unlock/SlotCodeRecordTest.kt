package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SlotCodeRecordTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val code = "3141+5926"
  private val other = "2718+2818"
  private val dk = "dGVzdC1kYXRhYmFzZS1rZXktMzItYnl0ZXMtbG9uZw=="

  // Stands in for the Keystore cipher of the old record
  private class FakeCipher : RecordCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = byteArrayOf(7) + plaintext.map { (it.toInt() xor 0x5a).toByte() }
    override fun decrypt(ciphertext: ByteArray): ByteArray {
      require(ciphertext[0] == 7.toByte())
      return ciphertext.drop(1).map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
    }
  }

  private val argon = FastArgon()
  private val aead = CountingAead()
  private val slotsFile get() = File(tmp.root, "keyslots.bin")
  private val legacyFile get() = File(tmp.root, "unlock_code.bin")
  private var keyDeletes = 0
  private val logs = mutableListOf<String>()
  private var inUse: String? = dk

  private fun legacy() = UnlockCodeStore(legacyFile, FakeCipher(), UnlockCodeHasher(argon2 = BcArgon2id, memoryKiB = 64, iterations = 1))

  private fun record(): SlotCodeRecord =
    SlotCodeRecord(KeySlots(slotsFile, FakeChip(), argon, aead), legacy(), legacyCleanup = { keyDeletes++ }, databaseKey = { inUse }, log = { logs += it })

  @Test
  fun aNewInstallationCreatesTheSlotsAtSetupAndCheckFindsThem() {
    val r = record()
    assertFalse(r.hasCode())
    r.setCode(code)
    assertTrue(slotsFile.isFile)
    assertTrue(r.hasCode())
    assertFalse(r.verify(other))
    assertTrue(r.verify(code))
    assertEquals(dk, r.completeUnlock(dk)!!.databaseKey)
  }

  @Test
  fun aWrongCalculationChangesNothingAndBothSlotsAreTried() {
    val r = record()
    r.setCode(code)
    val before = slotsFile.readBytes()
    aead.opens = 0
    assertFalse(r.verify(other))
    assertEquals(2, aead.opens)
    assertTrue(before.contentEquals(slotsFile.readBytes()))
    assertNull(r.completeUnlock(dk))
  }

  @Test
  fun migrationOfTheOldRecordAtTheFirstCorrectCalculation() {
    legacy().setCode(code)
    assertTrue(legacyFile.isFile)
    val r = record()
    assertTrue(r.hasCode())
    assertFalse("a wrong calculation migrates nothing", r.verify(other))
    assertFalse(slotsFile.exists())
    assertTrue(r.verify(code))
    assertTrue("the slots exist", slotsFile.isFile)
    assertFalse("the old record is gone", legacyFile.exists())
    assertTrue("and its Keystore key", keyDeletes >= 1)
    assertEquals(dk, r.completeUnlock(dk)!!.databaseKey)
    // after the migration only the chip path checks
    assertTrue(record().verify(code))
    assertFalse(record().verify(other))
  }

  @Test
  fun migrationInterruptedAfterTheSlotsWereWritten() {
    // The slots exist, the old record and its key are still there
    legacy().setCode(code)
    KeySlots(slotsFile, FakeChip(), argon, aead).create(code, dk)
    val r = record()
    assertTrue(r.verify(code))
    assertFalse(legacyFile.exists())
    assertTrue(keyDeletes >= 1)
    assertEquals(dk, r.completeUnlock(dk)!!.databaseKey)
  }

  @Test
  fun migrationInterruptedAfterTheOldRecordWasDeletedButNotItsKey() {
    KeySlots(slotsFile, FakeChip(), argon, aead).create(code, dk)
    val r = record()
    assertTrue(r.verify(code))
    assertTrue("the leftover key is deleted at the next correct calculation", keyDeletes >= 1)
  }

  @Test
  fun migrationInterruptedWhileTheSlotsWereWritten() {
    // A half written temporary file next to the old record: the next run starts clean
    legacy().setCode(code)
    File(tmp.root, "keyslots.bin.tmp").writeBytes(ByteArray(40))
    val r = record()
    assertTrue(r.verify(code))
    assertTrue(slotsFile.isFile)
    assertFalse(legacyFile.exists())
    assertEquals(dk, r.completeUnlock(dk)!!.databaseKey)
  }

  @Test
  fun aDamagedSlotsFileWithTheOldRecordMigratesAgain() {
    legacy().setCode(code)
    slotsFile.writeBytes(ByteArray(10))
    val r = record()
    assertTrue(r.verify(code))
    assertTrue(KeySlots(slotsFile, FakeChip(), argon, aead).isWellFormed())
    assertEquals(dk, r.completeUnlock(dk)!!.databaseKey)
  }

  @Test
  fun withoutADatabaseKeyTheOldRecordStaysAndTheUnlockStillWorks() {
    inUse = null
    legacy().setCode(code)
    val r = record()
    assertTrue(r.verify(code))
    assertFalse(slotsFile.exists())
    assertTrue("the old record stays for a later run", legacyFile.isFile)
    assertNull(r.completeUnlock(null))
  }

  @Test
  fun aKeyThatDiffersFromTheSlotIsResealedAndReported() {
    val r = record()
    r.setCode(code)
    r.endSession()
    assertTrue(r.verify(code))
    val opened = r.completeUnlock("YW5vdGhlci1rZXk=")!!
    assertEquals("YW5vdGhlci1rZXk=", opened.databaseKey)
    assertTrue(logs.any { it.contains("resealed") })
    assertTrue(logs.none { it.contains("YW5vdGhlci1rZXk") || it.contains(dk) })
    r.endSession()
    assertTrue(r.verify(code))
    assertEquals("YW5vdGhlci1rZXk=", r.completeUnlock("YW5vdGhlci1rZXk=")!!.databaseKey)
  }

  @Test
  fun changeOfTheCalculationKeepsSlotBAndTheOldCalculationOpensNothing() {
    val r = record()
    r.setCode(code)
    assertTrue(r.verify(code))
    r.completeUnlock(dk)
    val before = slotsFile.readBytes()
    r.setCode(other)
    val after = slotsFile.readBytes()
    val b = 17 + KeySlots.SLOT_BYTES
    assertTrue(before.copyOfRange(b, before.size).contentEquals(after.copyOfRange(b, after.size)))
    assertFalse(r.verify(code))
    assertTrue(r.verify(other))
    assertEquals(dk, r.completeUnlock(dk)!!.databaseKey)
  }

  @Test
  fun aChangedDatabaseKeyReSealsSlotAInTheSameStep() {
    val r = record()
    r.setCode(code)
    assertTrue(r.verify(code))
    r.completeUnlock(dk)
    assertTrue(r.databaseKeyChanged("bmV3LWRiLWtleQ=="))
    r.endSession()
    assertTrue(r.verify(code))
    assertEquals("bmV3LWRiLWtleQ==", r.completeUnlock(null)!!.databaseKey)
  }

  @Test
  fun aDatabaseKeyChangeWithoutASessionIsReportedNotSilentlyLost() {
    val r = record()
    r.setCode(code)
    r.endSession()
    assertFalse(r.databaseKeyChanged("bmV3LWRiLWtleQ=="))
    assertTrue(logs.any { it.contains("no session key") })
  }

  @Test
  fun secretsDoNotStayAfterTheSessionEnds() {
    val r = record()
    r.setCode(code)
    assertTrue(r.verify(code))
    r.discard()
    assertNull(r.completeUnlock(dk))
    assertTrue(r.verify(code))
    assertNotNull(r.completeUnlock(dk))
    r.endSession()
    assertFalse(r.sessionHoldsKey(dk))
  }
}
