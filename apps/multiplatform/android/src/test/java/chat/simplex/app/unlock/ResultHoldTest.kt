package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The hold of a code candidate's result on "=" (B29, Sascha 2026-12-10 20:50). */
class ResultHoldTest {
  private val h = ResultHold.HOLD_MS

  @Test
  fun aCheckDoneBeforeEqualsGivesTheFixedHold() {
    val hold = ResultHold()
    hold.checkDone(1_000)
    assertNull("nothing before =", hold.decisionAt())
    hold.equalsPressed(5_000)
    assertEquals(5_000 + h, hold.decisionAt())
  }

  @Test
  fun aCheckStillRunningAtEqualsDecidesWhenItEndsButNeverBeforeTheHold() {
    val hold = ResultHold()
    hold.equalsPressed(5_000)
    assertNull("waits for the check", hold.decisionAt())
    hold.checkDone(5_100)
    assertEquals("the hold is the minimum", 5_000 + h, hold.decisionAt())
    val slow = ResultHold()
    slow.equalsPressed(5_000)
    slow.checkDone(5_000 + h + 150)
    assertEquals("a longer check decides", 5_000 + h + 150, slow.decisionAt())
  }

  @Test
  fun rightAndWrongCandidatesAreHeldAlike() {
    // The hold does not know the outcome: the same times give the same decision time
    for (checkAt in listOf(4_000L, 5_050L, 5_000L + h + 40)) {
      val right = ResultHold().apply { checkDone(checkAt); equalsPressed(5_000) }
      val wrong = ResultHold().apply { checkDone(checkAt); equalsPressed(5_000) }
      assertEquals(right.decisionAt(), wrong.decisionAt())
    }
  }

  @Test
  fun aNewCandidateStartsAgainAndOnlyTheFirstEndOfTheCheckCounts() {
    val hold = ResultHold()
    hold.checkDone(1_000)
    hold.checkDone(9_000)
    hold.equalsPressed(2_000)
    assertEquals(2_000 + h, hold.decisionAt())
    hold.reset()
    assertNull(hold.decisionAt())
    hold.equalsPressed(3_000)
    assertNull(hold.decisionAt())
  }

  @Test
  fun theHoldCoversAnOrdinaryCheck() {
    // The check on the Pixel 6 takes 190 to 240 ms (B24): the hold is longer
    assertEquals(true, ResultHold.HOLD_MS > 240)
  }
}
