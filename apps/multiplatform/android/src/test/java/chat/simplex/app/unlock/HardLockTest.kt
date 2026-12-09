package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardLockTest {
  private class Env(val known: Boolean = true, val closes: Boolean = true) : HardLockEnv {
    val steps = mutableListOf<String>()
    var storeClosed = false
    var copyDeletedWhileStoreOpen = false
    override fun slotsKnownGood(): Boolean = known.also { steps += "check" }
    override fun stopCoreAndCloseStore(): Boolean {
      steps += "stopCore"
      storeClosed = closes
      return closes
    }

    override fun setKeystoreCopyGoneFlag() {
      steps += "flag"
    }

    override fun deleteKeystoreCopy() {
      steps += "deleteCopy"
      if (!storeClosed) copyDeletedWhileStoreOpen = true
    }

    override fun stopServiceAndWork() {
      steps += "stopService"
    }

    override fun endProcess(foreground: Boolean) {
      steps += if (foreground) "endForeground" else "endBackground"
    }

    override fun log(text: String) {}
  }

  @Test
  fun theStepsRunInTheOrderOfTheBriefing() {
    val env = Env()
    assertEquals(HardLockMachine.Result.DONE, HardLockMachine(env).run(foreground = true))
    assertEquals(listOf("check", "stopCore", "flag", "deleteCopy", "stopService", "endForeground"), env.steps)
    assertFalse(env.copyDeletedWhileStoreOpen)
  }

  @Test
  fun fromTheBackgroundTheProcessEndsSilently() {
    val env = Env()
    HardLockMachine(env).run(foreground = false)
    assertEquals("endBackground", env.steps.last())
  }

  @Test
  fun theKeystoreCopyIsNeverDeletedWhenTheStoreIsNotClosed() {
    val env = Env(closes = false)
    assertEquals(HardLockMachine.Result.STORE_NOT_CLOSED, HardLockMachine(env).run(true))
    assertEquals(listOf("check", "stopCore"), env.steps)
  }

  @Test
  fun theKeystoreCopyIsNeverDeletedBeforeTheSlotsAreKnownGood() {
    val env = Env(known = false)
    assertEquals(HardLockMachine.Result.NO_SLOTS, HardLockMachine(env).run(true))
    assertEquals(listOf("check"), env.steps)
  }

  @Test
  fun nothingStartsTheCoreWhileHardLockedAndTheKeyReturnsOnlyThroughTheCalculation() {
    assertTrue(HardLock.isLocked(keystoreCopyGone = true, keyInProcess = false))
    assertFalse(HardLock.isLocked(keystoreCopyGone = false, keyInProcess = false))
    assertFalse("this process got the key back", HardLock.isLocked(keystoreCopyGone = true, keyInProcess = true))
  }

  private class Flags(override var mode: LockMode, override var keystoreCopyGone: Boolean = true) : LockFlags

  private class KeyEnv : KeyReturnEnv {
    val calls = mutableListOf<String>()
    override fun writeKeystoreCopy(key: String) {
      calls += "copy"
    }

    override fun keyInProcess() {
      calls += "key"
    }

    override fun startCore(key: String) {
      calls += "core"
    }
  }

  @Test
  fun softModeWritesTheKeystoreCopyBackAfterAnUnlock() {
    val flags = Flags(LockMode.SOFT)
    val env = KeyEnv()
    assertTrue(KeyReturn(flags, env).run(OpenedSlot("k", ByteArray(32))))
    assertEquals(listOf("copy", "key", "core"), env.calls)
    assertFalse(flags.keystoreCopyGone)
  }

  @Test
  fun hardModeDoesNotWriteTheKeystoreCopyBack() {
    val flags = Flags(LockMode.HARD)
    val env = KeyEnv()
    assertTrue(KeyReturn(flags, env).run(OpenedSlot("k", ByteArray(32))))
    assertEquals(listOf("key", "core"), env.calls)
    assertTrue(flags.keystoreCopyGone)
  }

  @Test
  fun withoutTheKeyNothingStartsAndNothingIsWritten() {
    val flags = Flags(LockMode.SOFT)
    val env = KeyEnv()
    assertFalse(KeyReturn(flags, env).run(null))
    assertTrue(env.calls.isEmpty())
    assertTrue(flags.keystoreCopyGone)
  }

  private class MemFlags(override var mode: LockMode = LockMode.SOFT, override var keystoreCopyGone: Boolean = false) : LockFlags

  private fun entry(enabled: Boolean, flags: LockFlags = MemFlags(), onHardLock: () -> Unit = {}) =
    LockTestEntry(enabled, flags, onHardLock, hardLocked = { false }, chipKind = { "tee" }, slotsOk = { true }, keystoreCopyPresent = { true }, oldRecordPresent = { false })

  @Test
  fun theTestEntryAnswersInDebugAndStagingBuilds() {
    assertTrue(LockTestEntry.enabled("debug"))
    assertTrue(LockTestEntry.enabled("staging"))
    val flags = MemFlags()
    var locked = 0
    val e = entry(true, flags) { locked++ }
    assertEquals("ok", e.handle("lockmode", "hard"))
    assertEquals(LockMode.HARD, flags.mode)
    assertEquals("ok", e.handle("lockmode", "soft"))
    assertEquals(LockMode.SOFT, flags.mode)
    assertEquals("ok", e.handle("hardlock", null))
    assertEquals(1, locked)
    assertTrue(e.handle("lockmode", "other")!!.startsWith("error"))
    val status = e.status()
    assertEquals(listOf("lock_mode", "hard_locked", "chip", "slots", "keystore_copy", "old_record"), status.keys.toList())
    assertEquals("soft", status["lock_mode"])
    assertEquals("no", status["hard_locked"])
    assertEquals("tee", status["chip"])
    assertEquals("ok", status["slots"])
    assertEquals("present", status["keystore_copy"])
    assertEquals("gone", status["old_record"])
  }

  @Test
  fun aReleaseBuildHasNoTestMethodAndReportsNoTestKey() {
    assertFalse(LockTestEntry.enabled("release"))
    assertFalse(LockTestEntry.enabled(""))
    val flags = MemFlags()
    var locked = 0
    val e = entry(false, flags) { locked++ }
    assertNull(e.handle("lockmode", "hard"))
    assertNull(e.handle("hardlock", null))
    assertEquals(0, locked)
    assertEquals(LockMode.SOFT, flags.mode)
    assertTrue(e.status().isEmpty())
  }
}
