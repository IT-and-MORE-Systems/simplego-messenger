package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerEraseTest {
  /** A phone in memory: keys, files, a marker, the core and the connection. */
  private class FakeEnv(var core: Boolean = true, var online: Boolean = true) : MessengerEraseEnv {
    /** The phone's clock; step 2 moves it by [queueWaitMs], as the wait for the servers would. */
    var now = 1_000L
    var queueWaitMs = 0L
    var queueLimitMs: Long? = null
    val steps = mutableListOf<String>()
    var marker = false
    var keys = 3
    var files = 10
    /** Rows of the calculator's history open in this process (the wrong calculations). */
    var historyRows = 4
    var historyErasable = true
    var queues = MessengerErase.QueueResult.CONFIRMED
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
      queueLimitMs = limitMs
      step("queues")
      now += queueWaitMs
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
    assertEquals(MessengerErase.QUEUES_CONFIRMED, r.step2)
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
    val slow = FakeEnv().apply { queues = MessengerErase.QueueResult.NOT_CONFIRMED }
    assertEquals(MessengerErase.QUEUES_NOT_CONFIRMED, MessengerEraseMachine(slow).run().step2)
    assertEquals(MessengerErase.VERIFIED, MessengerEraseMachine(slow).run().step4)
  }

  private fun machine(env: FakeEnv) = MessengerEraseMachine(env, clock = { env.now })

  @Test
  fun stepThreeWaitsUntilStepTwoHasEndedAndItsTimeIsKept() {
    // Step 1 stays first and immediate; step 3 (the store closes) only after the wait of step 2
    val env = FakeEnv().apply { queueWaitMs = 4_200 }
    val r = machine(env).run()
    assertEquals(listOf("marker", "keys", "queues", "stop", "history", "data", "unmark"), env.steps)
    assertEquals(4_200L, r.step2Ms)
  }

  @Test
  fun stepTwoHasThreeResultsAndStepsThreeAndFourFollowEachOfThem() {
    val confirmed = FakeEnv().apply { queues = MessengerErase.QueueResult.CONFIRMED }
    val notConfirmed = FakeEnv().apply { queues = MessengerErase.QueueResult.NOT_CONFIRMED; queueWaitMs = MessengerErase.QUEUE_LIMIT_MS }
    val offline = FakeEnv(online = false)
    val expected = listOf(MessengerErase.QUEUES_CONFIRMED, MessengerErase.QUEUES_NOT_CONFIRMED, MessengerErase.QUEUES_NO_CONNECTION)
    listOf(confirmed, notConfirmed, offline).zip(expected).forEach { (env, step2) ->
      val r = machine(env).run()
      assertEquals(step2, r.step2)
      assertEquals(MessengerErase.DATA_REMOVED, r.step3)
      assertEquals(MessengerErase.VERIFIED, r.step4)
      assertTrue("stop" in env.steps && "data" in env.steps)
      assertFalse(env.marker)
    }
  }

  @Test
  fun theLimitIsFifteenSecondsInTotalAndReachesStepTwo() {
    assertEquals(15_000L, MessengerErase.QUEUE_LIMIT_MS)
    val env = FakeEnv()
    machine(env).run()
    assertEquals(MessengerErase.QUEUE_LIMIT_MS, env.queueLimitMs)
  }

  @Test
  fun withoutAConnectionStepTwoDoesNotWait() {
    val env = FakeEnv(online = false).apply { queueWaitMs = MessengerErase.QUEUE_LIMIT_MS }
    val r = machine(env).run()
    assertFalse("queues" in env.steps)
    assertEquals(0L, r.step2Ms)
    assertEquals(MessengerErase.QUEUES_NO_CONNECTION, r.step2)
  }

  @Test
  fun behindAVpnWithNoNetworkUnderItThereIsNoConnection() {
    val vpn = MessengerErase.NetworkState(vpn = true, internet = true, validated = true)
    val wifi = MessengerErase.NetworkState(vpn = false, internet = true, validated = true)
    // Airplane mode with Orbot: the VPN is still the active, validated network, but nothing is under it
    assertFalse(MessengerErase.online(vpn, listOf(vpn)))
    assertTrue(MessengerErase.online(vpn, listOf(vpn, wifi)))
    assertFalse(MessengerErase.online(vpn, listOf(vpn, wifi.copy(validated = false))))
    assertTrue(MessengerErase.online(wifi, listOf(wifi)))
    assertFalse(MessengerErase.online(wifi.copy(validated = false), listOf(wifi)))
    assertFalse(MessengerErase.online(null, listOf(wifi)))
  }

  @Test
  fun interruptedDuringTheWaitOfStepTwoTheNextStartCompletesStepsThreeAndFour() {
    val env = FakeEnv().apply { stopAfter = "queues" }
    try {
      machine(env).run()
      throw AssertionError("expected the interruption")
    } catch (e: Killed) {}
    assertTrue(env.marker)
    assertEquals(0, env.keys)
    assertEquals(10, env.files)
    val next = FakeEnv(core = false).apply { marker = true; keys = env.keys; files = env.files }
    val r = machine(next).resume()!!
    assertEquals(MessengerErase.QUEUES_INTERRUPTED, r.step2)
    assertEquals(MessengerErase.DATA_REMOVED, r.step3)
    assertEquals(MessengerErase.VERIFIED, r.step4)
    assertFalse(next.marker)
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

class QueueDeletionTest {
  /** The core's event source: one listener at a time, as SimpleGoCoreEvents. */
  private class Events {
    @Volatile var listener: ((Long) -> Unit)? = null
    var installs = 0
    fun listen(l: ((Long) -> Unit)?) {
      if (l != null) installs++
      listener = l
    }
    fun send(agentUserId: Long) = listener?.invoke(agentUserId)
  }

  @Test
  fun confirmedWhenTheAgentHasConfirmedEveryUser() {
    val events = Events()
    val r = QueueDeletion(events::listen, requestDeletion = {
      // One confirmation comes before the request has even answered, one afterwards
      events.send(1)
      Thread { Thread.sleep(50); events.send(2) }.start()
      2
    }).run(5_000)
    assertEquals(MessengerErase.QueueResult.CONFIRMED, r)
    assertNull("the listener is removed again", events.listener)
  }

  @Test
  fun notConfirmedWhenAConfirmationIsMissingAtTheLimitAndNoLongerThanThat() {
    val events = Events()
    val start = System.nanoTime()
    val r = QueueDeletion(events::listen, requestDeletion = { events.send(1); 2 }).run(300)
    val ms = (System.nanoTime() - start) / 1_000_000
    assertEquals(MessengerErase.QueueResult.NOT_CONFIRMED, r)
    assertTrue("waited $ms ms", ms in 300..2_000)
    assertNull(events.listener)
  }

  @Test
  fun aRequestThatDoesNotAnswerWithinTheLimitIsNotConfirmed() {
    val events = Events()
    val r = QueueDeletion(events::listen, requestDeletion = { kotlinx.coroutines.delay(10_000); 1 }).run(200)
    assertEquals(MessengerErase.QueueResult.NOT_CONFIRMED, r)
  }

  @Test
  fun aRefusedRequestFailsAtOnce() {
    val events = Events()
    val start = System.nanoTime()
    val r = QueueDeletion(events::listen, requestDeletion = { throw Exception("refused") }).run(5_000)
    assertEquals(MessengerErase.QueueResult.FAILED, r)
    assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
    assertNull(events.listener)
  }

  @Test
  fun theListenerIsInPlaceBeforeTheRequest() {
    val events = Events()
    QueueDeletion(events::listen, requestDeletion = {
      assertEquals(1, events.installs)
      assertTrue(events.listener != null)
      0
    }).run(1_000)
  }
}

class EraseProcessEndTest {
  private val calls = mutableListOf<String>()

  private fun end(inFront: Boolean) = EraseProcessEnd(
    inFront = { calls += "front?"; inFront },
    restart = { calls += "restart" },
    kill = { calls += "kill" },
    sleep = { calls += "sleep $it" },
  )

  @Test
  fun fromTheForegroundTheProcessRestartsIntoTheCalculator() {
    end(true).end()
    assertEquals(listOf("sleep ${MessengerErase.PROCESS_END_DELAY_MS}", "front?", "restart"), calls)
  }

  @Test
  fun fromTheBackgroundTheProcessEnds() {
    end(false).end()
    assertEquals(listOf("sleep ${MessengerErase.PROCESS_END_DELAY_MS}", "front?", "kill"), calls)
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
      EraseTestResults.write(dir, MessengerErase.Results(MessengerErase.KEYS_DESTROYED, MessengerErase.QUEUES_CONFIRMED, MessengerErase.DATA_REMOVED, MessengerErase.VERIFIED))
      val read = EraseTestResults.read(dir)!!
      assertEquals(MessengerErase.KEYS_DESTROYED, read.step1)
      assertEquals(MessengerErase.QUEUES_CONFIRMED, read.step2)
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
