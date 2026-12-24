package chat.simplex.common.simplego.motion

import chat.simplex.common.simplego.SimpleGoLockReset
import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.views.chatlist.SgPageState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Template release 5: what a lock in the middle of a movement leaves. */
class SgSlideLockTest {
  @Test
  fun aLockInTheMiddleLeavesNothingBehind() {
    // The messenger is where a movement started from
    SgHome.place.value = SgPlace(SgSection.GROUPS, SgSection.VAULT)
    SimpleGoLockReset.apply { }
    assertEquals(SgPlace(), SgHome.place.value)
    // The screen keeps its movements in its composition and starts again: the view is out, the title full,
    // nothing is away or offset
    val swap = SgBarSwap(SgHome.place.value.main)
    assertEquals(SgSection.MESSAGES, swap.shown)
    assertEquals(SgSwapPhase.REST, swap.phase)
    val lift = SgLift(SgLayer.CONTENT)
    assertTrue(lift.resting)
    assertEquals(0f, lift.offset(SgLayer.CONTENT))
    val pages = SgPageState(SgHome.place.value.page != null)
    assertEquals(0f, pages.bar.value)
    assertEquals(0f, pages.page.value)
  }
}
