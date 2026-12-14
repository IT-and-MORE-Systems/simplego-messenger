package chat.simplex.app.unlock

import android.app.Application
import chat.simplex.common.simplego.dock.CalcHint
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** B34: the M rule and the count of the calculator's hint (security concept 6.1, 6.2, 12.7). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StandbyHintsTest {
  @After
  fun tearDown() = StandbyHints.unlocked()

  @Test
  fun theRealMemoryAlwaysShowsItsM() {
    assertTrue(CalculatorHintRules.showsMemory(stored = true, hint = CalcHint.NONE, waiting = 0, active = false))
    assertTrue(CalculatorHintRules.showsMemory(stored = true, hint = CalcHint.MEMORY, waiting = 3, active = true))
    assertFalse(CalculatorHintRules.showsMemory(stored = false, hint = CalcHint.NONE, waiting = 3, active = true))
  }

  @Test
  fun theMemoryHintShowsOnlyInStandbyWithAWaitingMessage() {
    assertTrue(CalculatorHintRules.showsMemory(stored = false, hint = CalcHint.MEMORY, waiting = 1, active = true))
    assertFalse("no message waits", CalculatorHintRules.showsMemory(stored = false, hint = CalcHint.MEMORY, waiting = 0, active = true))
    assertFalse("muted or deactivated", CalculatorHintRules.showsMemory(stored = false, hint = CalcHint.MEMORY, waiting = 2, active = false))
    assertFalse("the count hint is chosen", CalculatorHintRules.showsMemory(stored = false, hint = CalcHint.COUNT, waiting = 2, active = true))
  }

  @Test
  fun theCountShowsOnlyWhileNoBracketIsOpen() {
    assertEquals(3, CalculatorHintRules.openBracketsShown(open = 0, hint = CalcHint.COUNT, waiting = 3, active = true))
    assertEquals("the formula's own brackets win", 1, CalculatorHintRules.openBracketsShown(open = 1, hint = CalcHint.COUNT, waiting = 3, active = true))
    assertEquals(2, CalculatorHintRules.openBracketsShown(open = 2, hint = CalcHint.NONE, waiting = 0, active = false))
    assertEquals(0, CalculatorHintRules.openBracketsShown(open = 0, hint = CalcHint.COUNT, waiting = 0, active = true))
    assertEquals(0, CalculatorHintRules.openBracketsShown(open = 0, hint = CalcHint.COUNT, waiting = 5, active = false))
    assertEquals(0, CalculatorHintRules.openBracketsShown(open = 0, hint = CalcHint.MEMORY, waiting = 5, active = true))
    assertEquals(CalculatorHintRules.MAX_COUNT, CalculatorHintRules.openBracketsShown(open = 0, hint = CalcHint.COUNT, waiting = 250, active = true))
  }

  @Test
  fun theCountStartsAtTheLockAndOnlyInStandby() {
    StandbyHints.locked(CalcHint.COUNT, muted = false, deactivated = false)
    assertEquals(0, StandbyHints.openBracketsShown(0))
    StandbyHints.messageReceived(locked = true)
    StandbyHints.messageReceived(locked = true)
    StandbyHints.messageReceived(locked = false)
    assertEquals("a message while the messenger is open does not count", 2, StandbyHints.openBracketsShown(0))
    // A new lock starts again from 0
    StandbyHints.locked(CalcHint.COUNT, muted = false, deactivated = false)
    assertEquals(0, StandbyHints.openBracketsShown(0))
  }

  @Test
  fun theHintGoesWhenTheMessengerIsOpened() {
    StandbyHints.locked(CalcHint.MEMORY, muted = false, deactivated = false)
    StandbyHints.messageReceived(locked = true)
    assertTrue(StandbyHints.showsMemory(false))
    StandbyHints.unlocked()
    assertFalse(StandbyHints.showsMemory(false))
    StandbyHints.messageReceived(locked = true)
    assertFalse("unlocked, nothing counts until the next lock", StandbyHints.showsMemory(false))
  }

  @Test
  fun mutedOrDeactivatedNothingIsCounted() {
    StandbyHints.locked(CalcHint.COUNT, muted = true, deactivated = false)
    StandbyHints.messageReceived(locked = true)
    assertEquals(0, StandbyHints.openBracketsShown(0))
    StandbyHints.locked(CalcHint.MEMORY, muted = false, deactivated = true)
    StandbyHints.messageReceived(locked = true)
    assertFalse(StandbyHints.showsMemory(false))
  }

  @Test
  fun aNewProcessInStandbyTakesTheHintOver() {
    StandbyHints.started(CalcHint.MEMORY, muted = false)
    StandbyHints.messageReceived(locked = true)
    assertTrue(StandbyHints.showsMemory(false))
    // Already in Standby: a second start report changes nothing (the count stays)
    StandbyHints.started(CalcHint.COUNT, muted = false)
    assertTrue(StandbyHints.showsMemory(false))
  }
}
