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

class EmergencyCalculationTest {
  @get:Rule
  val tmp = TemporaryFolder()

  // Calculations of the code format that are not lab codes
  private val normal = "3141+5926"
  private val emergency = "2718*2818"
  private val key0 = fixtureKey("root-zero-key-for-the-tests")

  private val dbs = FakeDatabases()
  private val aead = CountingAead()
  private val slotsFile get() = File(tmp.root, "keyslots.bin")
  private val slots by lazy { KeySlots(slotsFile, FakeChip(), FastArgon(), aead) }
  private val roots by lazy { ProfileRoots(tmp.root, dbs) }
  private var open: OpenRoot? = null

  private fun emergencyFns() = EmergencyCalculation(slots, roots, session = { open })

  /** An installation after the setup: slot A under the normal calculation, root 0 used, root 1 unused. */
  private fun setUp() {
    roots.createUsed(0, key0, "First")
    roots.createUnused(1)
    slots.create(normal, key0)
    open = OpenRoot(0, key0)
  }

  private fun slotA() = slotsFile.readBytes().copyOfRange(17, 17 + KeySlots.SLOT_BYTES)
  private fun slotB() = slotsFile.readBytes().copyOfRange(17 + KeySlots.SLOT_BYTES, KeySlots.FILE_BYTES)

  @Test
  fun setSealsANewKeyIntoSlotBAndCreatesTheSecondProfile() {
    setUp()
    val before = slotsFile.readBytes()
    val e = emergencyFns()
    assertEquals("not set", e.status())
    assertEquals("ok", e.set(emergency, "Second", EmergencyCalculation.Effect.KEEP) { "c2Vjb25kLXJvb3Qta2V5LWZvci10ZXN0cw==" })
    assertEquals("set keep", e.status())
    // Slot A and the salt are byte-identical, slot B changed, the file has the same size
    assertArrayEquals(before.copyOfRange(0, 17 + KeySlots.SLOT_BYTES).copyOfRange(1, 17), slotsFile.readBytes().copyOfRange(1, 17))
    assertArrayEquals(before.copyOfRange(17, 17 + KeySlots.SLOT_BYTES), slotA())
    assertFalse(before.copyOfRange(17 + KeySlots.SLOT_BYTES, before.size).contentEquals(slotB()))
    assertEquals(KeySlots.FILE_BYTES, slotsFile.readBytes().size)
    // The emergency calculation opens root 1 with the new key and the user, never root 0
    val opened = slots.open(emergency)!!
    assertEquals(1, opened.index)
    assertEquals(KeySlots.FLAG_KEEP, opened.flag)
    assertEquals("c2Vjb25kLXJvb3Qta2V5LWZvci10ZXN0cw==", opened.databaseKey)
    assertEquals("c2Vjb25kLXJvb3Qta2V5LWZvci10ZXN0cw==", dbs.keys[roots.prefix(1)])
    assertEquals("Second", dbs.users[roots.prefix(1)])
    // The normal calculation still opens root 0
    assertEquals(0, slots.open(normal)!!.index)
    // Root 1's own record says nothing is set there
    assertEquals(RootState(), roots.readState(1, opened.databaseKey))
  }

  @Test
  fun theEmergencyCalculationMustDifferAndHaveTheFormAndANameIsNeeded() {
    setUp()
    val e = emergencyFns()
    val before = slotsFile.readBytes()
    assertEquals(EmergencyCalculation.ERROR_SAME, e.set(normal, "Second", EmergencyCalculation.Effect.KEEP) { "a2V5" })
    assertEquals(EmergencyCalculation.ERROR_FORMAT, e.set("12+3", "Second", EmergencyCalculation.Effect.KEEP) { "a2V5" })
    assertEquals(EmergencyCalculation.ERROR_NAME, e.set(emergency, " ", EmergencyCalculation.Effect.KEEP) { "a2V5" })
    assertArrayEquals(before, slotsFile.readBytes())
    assertEquals("not set", e.status())
  }

  @Test
  fun changingTheEffectNeedsTheEmergencyCalculationAndResealsOnlySlotB() {
    setUp()
    val e = emergencyFns()
    e.set(emergency, "Second", EmergencyCalculation.Effect.KEEP) { fixtureKey("second-key") }
    val a = slotA()
    assertEquals(EmergencyCalculation.ERROR_NOT_EMERGENCY, e.setEffect(normal, EmergencyCalculation.Effect.ERASE))
    assertEquals(EmergencyCalculation.ERROR_NOT_EMERGENCY, e.setEffect("1111+2222", EmergencyCalculation.Effect.ERASE))
    assertEquals("set keep", e.status())
    assertEquals("ok", e.setEffect(emergency, EmergencyCalculation.Effect.ERASE))
    assertEquals("set erase", e.status())
    assertArrayEquals(a, slotA())
    assertEquals(KeySlots.FLAG_ERASE, slots.open(emergency)!!.flag)
    assertEquals(fixtureKey("second-key"), slots.open(emergency)!!.databaseKey)
  }

  @Test
  fun removeGivesSlotBRandomBytesAndRootOneAFreshUnusedSet() {
    setUp()
    val e = emergencyFns()
    e.set(emergency, "Second", EmergencyCalculation.Effect.ERASE) { fixtureKey("second-key") }
    val a = slotA()
    val namesBefore = tmp.root.list()!!.sorted()
    assertEquals("ok", e.remove())
    assertEquals("not set", e.status())
    assertNull("the emergency calculation opens nothing", slots.open(emergency))
    assertArrayEquals(a, slotA())
    assertNull(roots.readState(1, fixtureKey("second-key")))
    assertNull(dbs.users[roots.prefix(1)])
    assertEquals(namesBefore, tmp.root.list()!!.sorted())
    assertEquals(EmergencyCalculation.ERROR_NOT_SET, e.remove())
    // Set again after a remove works
    assertEquals("ok", e.set(emergency, "Third", EmergencyCalculation.Effect.KEEP) { "dGhpcmQta2V5" })
  }

  @Test
  fun aSecondSetIsRefusedUntilRemoved() {
    setUp()
    val e = emergencyFns()
    e.set(emergency, "Second", EmergencyCalculation.Effect.KEEP) { fixtureKey("second-key") }
    assertEquals(EmergencyCalculation.ERROR_ALREADY_SET, e.set("5555+6666", "Other", EmergencyCalculation.Effect.KEEP) { "a2V5" })
  }

  @Test
  fun changingTheNormalCalculationLeavesSlotBByteIdentical() {
    setUp()
    emergencyFns().set(emergency, "Second", EmergencyCalculation.Effect.KEEP) { fixtureKey("second-key") }
    val b = slotB()
    val record = SlotCodeRecord(slots, NoLegacy, {}, { key0 })
    assertTrue(record.verify(normal))
    record.completeUnlock(key0)
    record.setCode("1234*5678")
    assertArrayEquals(b, slotB())
    assertEquals(0, slots.open("1234*5678")!!.index)
    assertEquals(1, slots.open(emergency)!!.index)
    // A new normal calculation that is the emergency calculation is refused, nothing changes
    val before = slotsFile.readBytes()
    try {
      record.setCode(emergency)
      throw AssertionError("expected a refusal")
    } catch (e: IllegalArgumentException) {
      assertArrayEquals(before, slotsFile.readBytes())
    }
  }

  @Test
  fun insideTheSecondProfileNothingIsSetAndEverythingIsRefused() {
    setUp()
    emergencyFns().set(emergency, "Second", EmergencyCalculation.Effect.KEEP) { fixtureKey("second-key") }
    open = OpenRoot(1, fixtureKey("second-key"))
    val e = emergencyFns()
    val before = slotsFile.readBytes()
    assertEquals("not set", e.status())
    assertEquals(EmergencyCalculation.ERROR_NOT_AVAILABLE, e.set("5555+6666", "X", EmergencyCalculation.Effect.KEEP) { "a2V5" })
    assertEquals(EmergencyCalculation.ERROR_NOT_SET, e.setEffect(emergency, EmergencyCalculation.Effect.ERASE))
    assertEquals(EmergencyCalculation.ERROR_NOT_SET, e.remove())
    assertArrayEquals(before, slotsFile.readBytes())
  }

  @Test
  fun theSecondProfileChangesItsOwnCalculationInSlotBOnly() {
    setUp()
    emergencyFns().set(emergency, "Second", EmergencyCalculation.Effect.ERASE) { fixtureKey("second-key") }
    val a = slotA()
    val record = SlotCodeRecord(slots, NoLegacy, {}, { null })
    assertTrue(record.verify(emergency))
    assertEquals(1, record.completeUnlock(null)!!.index)
    // The normal calculation is not the current one inside root 1
    assertFalse(record.verifyCurrent(normal))
    assertTrue(record.verifyCurrent(emergency))
    record.setCode("9876+5432")
    assertArrayEquals(a, slotA())
    val opened = slots.open("9876+5432")!!
    assertEquals(1, opened.index)
    assertEquals("the flag stays", KeySlots.FLAG_ERASE, opened.flag)
  }

  @Test
  fun whileLockedEverythingIsRefused() {
    setUp()
    open = null
    val e = emergencyFns()
    assertEquals(EmergencyCalculation.ERROR_LOCKED, e.status())
    assertEquals(EmergencyCalculation.ERROR_LOCKED, e.set(emergency, "Second", EmergencyCalculation.Effect.KEEP) { "a2V5" })
    assertEquals(EmergencyCalculation.ERROR_LOCKED, e.setEffect(emergency, EmergencyCalculation.Effect.ERASE))
    assertEquals(EmergencyCalculation.ERROR_LOCKED, e.remove())
  }

  @Test
  fun bothSlotsAreAlwaysTriedForEveryCalculation() {
    setUp()
    emergencyFns().set(emergency, "Second", EmergencyCalculation.Effect.KEEP) { fixtureKey("second-key") }
    listOf(normal, emergency, "1111+2222").forEach {
      aead.opens = 0
      slots.open(it)
      assertEquals(2, aead.opens)
    }
  }

  @Test
  fun bothSlotsAndTheFileKeepOneSize() {
    setUp()
    val size = slotsFile.length()
    emergencyFns().set(emergency, "Second", EmergencyCalculation.Effect.ERASE) { fixtureKey("second-key") }
    assertEquals(size, slotsFile.length())
    emergencyFns().remove()
    assertEquals(size, slotsFile.length())
  }

  /** No old record (installations after the migration). */
  object NoLegacy : CodeRecord {
    override fun hasCode() = false
    override fun verify(normalized: String) = false
    override fun setCode(normalized: String) {}
    override fun clear() = true
  }
}

class EraseEffectTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val normal = "3141+5926"
  private val emergency = "2718*2818"
  private val key0 = fixtureKey("root-zero-key-for-the-tests")
  private val key1 = fixtureKey("second-key")
  private val dbs = FakeDatabases()
  private val slotsFile get() = File(tmp.root, "keyslots.bin")
  private val slots by lazy { KeySlots(slotsFile, FakeChip(), FastArgon()) }
  private val roots by lazy { ProfileRoots(tmp.root, dbs) }

  private fun setUp(effect: EmergencyCalculation.Effect = EmergencyCalculation.Effect.ERASE) {
    roots.createUsed(0, key0, "First")
    roots.createUnused(1)
    slots.create(normal, key0)
    File(roots.directories(0)[0], "photo.jpg").writeBytes(byteArrayOf(1, 2, 3))
    EmergencyCalculation(slots, roots, session = { OpenRoot(0, key0) }).set(emergency, "Second", effect) { key1 }
  }

  /** Records the order of the first step and checks the slot at the moment the copy goes. */
  private inner class Env : RootMaintenance.FirstStepEnv {
    val steps = mutableListOf<String>()
    override fun setCopyGoneFlag() {
      steps += "flag"
      assertNull("slot A is random before the copy goes", slots.open(normal))
    }

    override fun removeKeystoreCopy() {
      steps += "copy"
    }
  }

  @Test
  fun theUnlockPlanErasesFirstAndOpensAfter() {
    assertEquals(listOf(UnlockPlan.Step.ERASE_OTHER_FIRST, UnlockPlan.Step.OPEN_ROOT), UnlockPlan.steps(1, KeySlots.FLAG_ERASE, 0, false))
    assertEquals(listOf(UnlockPlan.Step.ERASE_OTHER_FIRST, UnlockPlan.Step.OPEN_ROOT), UnlockPlan.steps(1, KeySlots.FLAG_ERASE, 0, true))
    assertEquals(listOf(UnlockPlan.Step.OPEN_ROOT), UnlockPlan.steps(1, KeySlots.FLAG_KEEP, 0, false))
    assertEquals(listOf(UnlockPlan.Step.OPEN_ROOT), UnlockPlan.steps(0, KeySlots.FLAG_KEEP, 1, false))
    assertEquals(listOf(UnlockPlan.Step.OPEN_ROOT), UnlockPlan.steps(0, KeySlots.FLAG_KEEP, 0, true))
    assertEquals(listOf(UnlockPlan.Step.KEEP_RUNNING), UnlockPlan.steps(0, KeySlots.FLAG_KEEP, 0, false))
  }

  @Test
  fun stepOneOverwritesSlotAAndRemovesTheCopyBeforeTheRecordAndBeforeTheOpen() {
    setUp()
    val opened = slots.open(emergency)!!
    assertEquals(KeySlots.FLAG_ERASE, opened.flag)
    val env = Env()
    RootMaintenance(roots, slots).eraseOtherFirst(opened, env)
    assertEquals(listOf("flag", "copy"), env.steps)
    assertNull("the normal calculation opens nothing any more", slots.open(normal))
    assertEquals(1, slots.open(emergency)!!.index)
    assertTrue(roots.readState(1, key1)!!.eraseOther)
    // Root 0's files are still there until the background step
    assertTrue(roots.hasDatabase(0))
  }

  @Test
  fun theBackgroundStepLeavesTheShapeOfAnInstallationWithoutAnEmergencyCalculation() {
    setUp()
    val names = tmp.root.list()!!.sorted()
    val opened = slots.open(emergency)!!
    RootMaintenance(roots, slots).eraseOtherFirst(opened, Env())
    var reset = 0
    assertEquals(RootMaintenance.Outcome.OTHER_ERASED, RootMaintenance(roots, slots).afterOpen(1, key1) { reset++ })
    assertEquals(1, reset)
    assertFalse(File(roots.directories(0)[0], "photo.jpg").exists())
    assertNull(roots.readState(0, key0))
    assertNull(dbs.users[roots.prefix(0)])
    assertTrue(roots.bothComplete())
    assertEquals(names, tmp.root.list()!!.sorted())
    assertEquals(RootState(), roots.readState(1, key1))
    // Nothing more to do at the next opening
    assertEquals(RootMaintenance.Outcome.OTHER_PRESENT, RootMaintenance(roots, slots).afterOpen(1, key1))
  }

  @Test
  fun interruptedAfterStepOneTheNextEmergencyOpeningRepeatsIt() {
    setUp()
    val opened = slots.open(emergency)!!
    // Killed after slot A was overwritten, before the record said so: the flag of slot B still says erase
    slots.randomize(0)
    assertFalse(roots.readState(1, key1)!!.eraseOther)
    val again = slots.open(emergency)!!
    assertEquals(KeySlots.FLAG_ERASE, again.flag)
    assertEquals(UnlockPlan.Step.ERASE_OTHER_FIRST, UnlockPlan.steps(again.index, again.flag, 0, true).first())
    RootMaintenance(roots, slots).eraseOtherFirst(again, Env())
    assertEquals(RootMaintenance.Outcome.OTHER_ERASED, RootMaintenance(roots, slots).afterOpen(1, key1))
    assertNull(slots.open(normal))
    opened.wipe()
  }

  @Test
  fun interruptedAfterTheRecordTheNextStartFinishesIt() {
    setUp()
    RootMaintenance(roots, slots).eraseOtherFirst(slots.open(emergency)!!, Env())
    // Process killed here: a new start with the key of root 1 (soft mode) finishes the erase without an unlock
    assertEquals(RootMaintenance.Outcome.OTHER_ERASED, RootMaintenance(roots, slots).afterOpen(1, key1))
    assertFalse(File(roots.directories(0)[0], "photo.jpg").exists())
  }

  @Test
  fun interruptedInTheMiddleOfTheBackgroundStepTheNextStartFinishesIt() {
    setUp()
    RootMaintenance(roots, slots).eraseOtherFirst(slots.open(emergency)!!, Env())
    // Killed while root 0 was being deleted: some of its files are gone, the record still says erase
    roots.databaseFiles(0)[0].delete()
    roots.directories(0)[0].deleteRecursively()
    assertEquals(RootMaintenance.Outcome.OTHER_ERASED, RootMaintenance(roots, slots).afterOpen(1, key1))
    assertTrue(roots.bothComplete())
    assertFalse(roots.readState(1, key1)!!.eraseOther)
  }

  @Test
  fun effectKeepLeavesRootZeroAsItIs() {
    setUp(EmergencyCalculation.Effect.KEEP)
    val opened = slots.open(emergency)!!
    assertEquals(listOf(UnlockPlan.Step.OPEN_ROOT), UnlockPlan.steps(opened.index, opened.flag, 0, false))
    assertEquals(RootMaintenance.Outcome.OTHER_PRESENT, RootMaintenance(roots, slots).afterOpen(1, key1))
    assertTrue(File(roots.directories(0)[0], "photo.jpg").exists())
    assertEquals(0, slots.open(normal)!!.index)
  }
}
