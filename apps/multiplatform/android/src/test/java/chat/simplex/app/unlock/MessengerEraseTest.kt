package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerEraseTest {
  /** A phone in memory: keys, files, a marker, the core and the connection. */
  private class FakeEnv(var core: Boolean = true, var online: Boolean = true) : MessengerEraseEnv {
    val steps = mutableListOf<String>()
    var marker = false
    var keys = 3
    var files = 10
    /** Rows of the calculator's history open in this process (the wrong calculations). */
    var historyRows = 4
    var historyErasable = true
    var queues = MessengerErase.QueueResult.REQUESTED
    var stopAfter: String? = null

    private fun step(name: String) {
      steps += name
      if (stopAfter == name) throw Killed()
    }

    override fun writeMarker() {
      marker = true
      step("marker")
    }

    override fun markerExists() = marker
    override fun deleteMarker() {
      marker = false
      step("unmark")
    }

    override fun destroyKeys(): Boolean {
      keys = 0
      step("keys")
      return true
    }

    override fun coreRunning() = core
    override fun connected() = online
    override fun deleteServerQueues(limitMs: Long): MessengerErase.QueueResult {
      step("queues")
      return queues
    }

    override fun stopCore() {
      core = false
      step("stop")
    }

    override fun eraseCalculatorHistory(): Boolean {
      if (historyErasable) historyRows = 0
      step("history")
      return historyErasable
    }

    override fun deleteData(): Boolean {
      files = 0
      step("data")
      return true
    }

    override fun remaining(): List<String> = (if (keys > 0) listOf("$keys key aliases") else emptyList()) + List(files) { "file$it" }
  }

  private class Killed : RuntimeException()

  @Test
  fun theFourStepsRunInOrderWithAResultEach() {
    val env = FakeEnv()
    val r = MessengerEraseMachine(env).run()
    assertEquals(listOf("marker", "keys", "queues", "stop", "history", "data", "unmark"), env.steps)
    assertEquals(MessengerErase.KEYS_DESTROYED, r.step1)
    assertEquals(MessengerErase.QUEUES_REQUESTED, r.step2)
    assertEquals(MessengerErase.DATA_REMOVED, r.step3)
    assertEquals(MessengerErase.VERIFIED, r.step4)
    assertFalse(env.marker)
  }

  @Test
  fun withoutAConnectionOrACoreTheQueuesAreSkippedAndSaidSo() {
    assertEquals(MessengerErase.QUEUES_NO_CONNECTION, MessengerEraseMachine(FakeEnv(online = false)).run().step2)
    val noCore = FakeEnv(core = false)
    val r = MessengerEraseMachine(noCore).run()
    assertEquals(MessengerErase.QUEUES_NO_CORE, r.step2)
    assertFalse("queues" in noCore.steps)
    val slow = FakeEnv().apply { queues = MessengerErase.QueueResult.TIMEOUT }
    assertEquals(MessengerErase.QUEUES_TIMEOUT, MessengerEraseMachine(slow).run().step2)
    assertEquals(MessengerErase.VERIFIED, MessengerEraseMachine(slow).run().step4)
  }

  @Test
  fun theKeysGoBeforeTheServersAndTheData() {
    val env = FakeEnv()
    MessengerEraseMachine(env).run()
    assertTrue(env.steps.indexOf("keys") < env.steps.indexOf("queues"))
    assertTrue(env.steps.indexOf("keys") < env.steps.indexOf("data"))
    assertTrue("the marker exists before the keys go", env.steps.indexOf("marker") < env.steps.indexOf("keys"))
  }

  @Test
  fun interruptedAfterStepOneTheNextStartCompletesStepsThreeAndFour() {
    val env = FakeEnv().apply { stopAfter = "keys" }
    try {
      MessengerEraseMachine(env).run()
      throw AssertionError("expected the interruption")
    } catch (e: Killed) {}
    assertTrue(env.marker)
    assertEquals(10, env.files)
    // The next start: no core (it has no key any more)
    val next = FakeEnv(core = false).apply { marker = true; keys = env.keys; files = env.files }
    val r = MessengerEraseMachine(next).resume()!!
    assertEquals(MessengerErase.KEYS_DESTROYED, r.step1)
    assertEquals(MessengerErase.QUEUES_INTERRUPTED, r.step2)
    assertEquals(MessengerErase.DATA_REMOVED, r.step3)
    assertEquals(MessengerErase.VERIFIED, r.step4)
    assertFalse(next.marker)
    assertFalse("queues" in next.steps)
  }

  @Test
  fun theCalculatorHistoryIsErasedInTheProcessBeforeItsFileGoes() {
    // The wrong calculations: the open history of the running calculator first, then every file (Expressions.db with them)
    val env = FakeEnv()
    val r = MessengerEraseMachine(env).run()
    assertEquals(0, env.historyRows)
    assertTrue(env.steps.indexOf("stop") < env.steps.indexOf("history"))
    assertTrue(env.steps.indexOf("history") < env.steps.indexOf("data"))
    assertEquals(MessengerErase.DATA_REMOVED, r.step3)
    // Also when an interrupted erase is completed at a new start
    val next = FakeEnv(core = false).apply { marker = true }
    MessengerEraseMachine(next).resume()
    assertTrue(next.steps.indexOf("history") in 0 until next.steps.indexOf("data"))
  }

  @Test
  fun aHistoryThatCouldNotBeErasedIsReported() {
    val env = FakeEnv().apply { historyErasable = false }
    val r = MessengerEraseMachine(env).run()
    assertEquals(MessengerErase.DATA_LEFT, r.step3)
    assertEquals(4, env.historyRows)
  }

  @Test
  fun aStartWithoutAnInterruptedEraseDoesNothing() {
    val env = FakeEnv()
    assertNull(MessengerEraseMachine(env).resume())
    assertTrue(env.steps.isEmpty())
    assertEquals(10, env.files)
  }

  @Test
  fun whatIsLeftIsReportedNotHidden() {
    val env = object : MessengerEraseEnv by FakeEnv() {
      override fun remaining() = listOf("databases/leftover")
    }
    val r = MessengerEraseMachine(env).run()
    assertTrue(r.step4.startsWith(MessengerErase.VERIFY_FAILED))
    assertEquals(listOf("databases/leftover"), r.left)
  }
}

class ProfileTestEntryTest {
  private var unlocked = true
  private var erased = 0
  private val results = MessengerErase.Results("a", "b", "c", "d")

  private fun entry(enabled: Boolean) = ProfileTestEntry(
    enabled = enabled,
    unlocked = { unlocked },
    emergencySet = { c, n, e -> "set ${c.length} $n ${e.value}" },
    emergencyEffect = { _, e -> "effect ${e.value}" },
    emergencyRemove = { "removed" },
    emergencyStatus = { "not set" },
    eraseMessenger = { erased++; results },
    openRoot = { 1 },
    rootsOk = { true },
    lastErase = { if (erased > 0) results else null },
    listing = { listOf("x 1", "y/") },
  )

  @Test
  fun debugAndStagingAnswerAndTheProfileMethodsRefuseWhileLocked() {
    val e = entry(true)
    assertEquals("set 9 N keep", e.handle("emergency_set", mapOf("calc" to "2718*2818", "name" to "N", "effect" to "keep")))
    assertEquals(ProfileTestEntry.ERROR_EFFECT, e.handle("emergency_set", mapOf("calc" to "2718*2818", "name" to "N", "effect" to "x")))
    assertEquals("effect erase", e.handle("emergency_effect", mapOf("calc" to "2718*2818", "effect" to "erase")))
    assertEquals("removed", e.handle("emergency_remove", emptyMap()))
    assertEquals(mapOf("root" to "1", "roots" to "ok", "emergency" to "not set"), e.status())
    unlocked = false
    assertEquals(EmergencyCalculation.ERROR_LOCKED, e.handle("emergency_set", mapOf("calc" to "2718*2818", "name" to "N", "effect" to "keep")))
    assertEquals(EmergencyCalculation.ERROR_LOCKED, e.handle("emergency_effect", mapOf("calc" to "2718*2818", "effect" to "erase")))
    assertEquals(EmergencyCalculation.ERROR_LOCKED, e.handle("emergency_remove", emptyMap()))
    assertEquals(mapOf("root" to "1", "roots" to "ok"), e.status())
    assertEquals("a; b; c; d", e.handle("erase_messenger", emptyMap()))
    assertEquals("d", e.status()["erase_step4"])
    assertEquals("x 1\ny/", e.handle("storage_listing", emptyMap()))
    assertNull(e.handle("unknown", emptyMap()))
  }

  @Test
  fun aReleaseBuildHasNoneOfTheMethodsAndNoneOfTheKeys() {
    val e = entry(false)
    listOf("emergency_set", "emergency_effect", "emergency_remove", "erase_messenger", "storage_listing").forEach {
      assertNull(e.handle(it, mapOf("calc" to "2718*2818", "name" to "N", "effect" to "keep")))
    }
    assertEquals(0, erased)
    assertTrue(e.status().isEmpty())
    assertFalse(LockTestEntry.enabled("release"))
  }

  @Test
  fun theEraseResultsOutliveTheProcessInTheTestFile() {
    val dir = java.nio.file.Files.createTempDirectory("erase").toFile()
    try {
      assertNull(EraseTestResults.read(dir))
      EraseTestResults.write(dir, MessengerErase.Results(MessengerErase.KEYS_DESTROYED, MessengerErase.QUEUES_REQUESTED, MessengerErase.DATA_REMOVED, MessengerErase.VERIFIED))
      val read = EraseTestResults.read(dir)!!
      assertEquals(MessengerErase.KEYS_DESTROYED, read.step1)
      assertEquals(MessengerErase.QUEUES_REQUESTED, read.step2)
      assertEquals(MessengerErase.DATA_REMOVED, read.step3)
      assertEquals(MessengerErase.VERIFIED, read.step4)
      // A damaged file gives no results instead of wrong ones
      java.io.File(dir, EraseTestResults.FILE_NAME).writeText("one line")
      assertNull(EraseTestResults.read(dir))
    } finally {
      dir.deleteRecursively()
    }
  }
}
