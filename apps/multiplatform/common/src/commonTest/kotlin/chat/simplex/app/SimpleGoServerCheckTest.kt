package chat.simplex.app

import chat.simplex.common.model.SimpleGoServerCheck
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which message a tap on the stopped indicators shows (Briefing B12, Task 4). */
class SimpleGoServerCheckTest {
  @Test
  fun failedCheckShowsTheServerMessage() {
    assertTrue(SimpleGoServerCheck.showsMessage(chatStopped = true, checkFailed = true))
  }

  @Test
  fun everyOtherStopKeepsTheUpstreamText() {
    assertFalse(SimpleGoServerCheck.showsMessage(chatStopped = true, checkFailed = false))
  }

  @Test
  fun runningChatNeverShowsIt() {
    assertFalse(SimpleGoServerCheck.showsMessage(chatStopped = false, checkFailed = true))
    assertFalse(SimpleGoServerCheck.showsMessage(chatStopped = false, checkFailed = false))
  }

  @Test
  fun passedCheckClearsTheFailure() {
    SimpleGoServerCheck.failed.value = true
    SimpleGoServerCheck.checked(serversInUse = true)
    assertFalse(SimpleGoServerCheck.failed.value)
  }
}
