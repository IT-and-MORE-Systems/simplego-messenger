package chat.simplex.common.simplego.motion

import chat.simplex.common.simplego.dock.DockValues
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.home.SgSectionPull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Template release 5: the values, which movement follows on which tap, and what a lock leaves. */
class SgSlideTest {
  @Test
  fun theValuesOfTheRelease() {
    assertEquals(760, SgSlide.PAGE_IN_MS)
    assertEquals(680, SgSlide.PAGE_OUT_MS)
    assertEquals(420, SgSlide.INTO_BAR_MS)
    assertEquals(640, SgSlide.OUT_OF_BAR_MS)
    assertEquals(360, SgSlide.PAGE_AFTER_BAR_MS)
    assertEquals(460, SgSlide.PAGE_AFTER_BAR_ROW_MS)
    assertEquals(0.74f, SgSlide.BAR_BACK_AT)
    assertEquals(680, SgSlide.CONTENT_MS)
    assertEquals(70, SgSlide.CONTENT_ROW_MS)
    assertEquals(0.3f, SgSlide.CONVERSATION_SHIFT)
    assertEquals(0.55f, SgSlide.CONVERSATION_BRIGHTNESS)
    // The section row and the sides of the Dock run on the springs of the release
    assertEquals(120f, SgSlide.SECTION_ROW_STIFFNESS)
    assertEquals(150f, DockValues.SPRING_STIFFNESS)
    assertEquals(0.94f, DockValues.SPRING_DAMPING_RATIO)
    // The row still rests where it is sent, only later than before
    val spring = SgSectionPull.Spring(0f, 0f, SgSectionPull.HEIGHT)
    var frames = 0
    while (!spring.step(1f / 60f) && frames < 200) frames++
    assertEquals(SgSectionPull.HEIGHT, spring.at)
    assertTrue(frames in 30..150, "the row rests after $frames frames")
  }

  @Test
  fun aTurnedRoundMovementTakesWhatIsLeft() {
    assertEquals(420, SgSlide.intoBarMs(0f))
    assertEquals(210, SgSlide.intoBarMs(0.5f))
    // Never less than 35 % of the time
    assertEquals(147, SgSlide.intoBarMs(0.95f))
    assertEquals(266, SgSlide.share(760, 0.1f))
    assertEquals(760, SgSlide.share(760, 2f))
  }

  @Test
  fun thePageWaitsForTheBar() {
    assertEquals(360, SgSlide.pageWaitMs(rowOut = 1f, barAway = 0f))
    assertEquals(360, SgSlide.pageWaitMs(rowOut = 0.6f, barAway = 0f))
    assertEquals(460, SgSlide.pageWaitMs(rowOut = 0.59f, barAway = 0f))
    assertEquals(460, SgSlide.pageWaitMs(rowOut = 0f, barAway = 0f))
    // A bar that is away already is not waited for
    assertEquals(0, SgSlide.pageWaitMs(rowOut = 1f, barAway = 1f))
    assertEquals(503, SgSlide.barBackDelayMs(1f))
    assertEquals(0, SgSlide.barBackDelayMs(0f))
  }

  @Test
  fun aPageComesAfterTheBarAndLeavesBeforeIt() {
    val coming = sgPagePlan(opening = true, rowOut = 1f, bar = 0f, page = 0f)
    assertEquals(SgStep(1f, 420, 0, SgSlide.IntoBar), coming.bar)
    assertEquals(SgStep(1f, 760, 360, SgSlide.Curve), coming.page)
    // Without the row out it waits longer
    assertEquals(460, sgPagePlan(true, rowOut = 0f, bar = 0f, page = 0f).page.delayMs)
    val going = sgPagePlan(opening = false, rowOut = 1f, bar = 1f, page = 1f)
    assertEquals(SgStep(0f, 680, 0, SgSlide.Curve), going.page)
    assertEquals(SgStep(0f, 640, 503, SgSlide.OutOfBar), going.bar)
  }

  @Test
  fun aTapWhileThePageComesOrGoes() {
    // Closed before it had come: there is no way to go and the bar comes back at once
    val early = sgPagePlan(opening = false, rowOut = 1f, bar = 0.5f, page = 0f)
    assertEquals(0, early.page.ms)
    assertEquals(0, early.bar.delayMs)
    // Closed half way down: the page goes what is left of its way
    val half = sgPagePlan(opening = false, rowOut = 1f, bar = 1f, page = 0.5f)
    assertEquals(340, half.page.ms)
    assertEquals(252, half.bar.delayMs)
    // Opened again while it goes and the bar is still away: it comes at once from where it is
    val again = sgPagePlan(opening = true, rowOut = 1f, bar = 1f, page = 0.5f)
    assertEquals(0, again.page.delayMs)
    assertEquals(380, again.page.ms)
    assertEquals(147, again.bar.ms)
  }

  private val messages = SgSection.MESSAGES
  private val groups = SgSection.GROUPS
  private val channels = SgSection.CHANNELS

  @Test
  fun theOldContentGoesInBeforeTheNewComesOut() {
    val swap = SgBarSwap(messages)
    swap.choose(groups)
    assertEquals(SgSwapPhase.INTO_BAR, swap.phase)
    // Until it is gone, the old view is the one on screen
    assertEquals(messages, swap.shown)
    swap.inBar()
    assertEquals(groups, swap.shown)
    assertEquals(SgSwapPhase.OUT_OF_BAR, swap.phase)
    swap.out()
    assertEquals(SgSwapPhase.REST, swap.phase)
    swap.choose(groups)
    assertEquals(SgSwapPhase.REST, swap.phase)
  }

  @Test
  fun aTapWhileTheOldContentGoesIn() {
    val swap = SgBarSwap(messages)
    swap.choose(groups)
    // The newest choice comes out afterwards
    swap.choose(channels)
    assertEquals(SgSwapPhase.INTO_BAR, swap.phase)
    assertEquals(messages, swap.shown)
    swap.inBar()
    assertEquals(channels, swap.shown)
    // Also the one that went in comes out again when it was chosen last
    val back = SgBarSwap(messages)
    back.choose(groups)
    back.choose(messages)
    assertEquals(SgSwapPhase.INTO_BAR, back.phase)
    back.inBar()
    assertEquals(messages, back.shown)
  }

  @Test
  fun aTapWhileTheNewContentComesOut() {
    val swap = SgBarSwap(messages)
    swap.choose(groups)
    swap.inBar()
    // The same again: it is coming already
    swap.choose(groups)
    assertEquals(SgSwapPhase.OUT_OF_BAR, swap.phase)
    // Another one: it turns round where it is and the next one follows
    swap.choose(messages)
    assertEquals(SgSwapPhase.INTO_BAR, swap.phase)
    assertEquals(groups, swap.shown)
    swap.inBar()
    assertEquals(messages, swap.shown)
  }

  @Test
  fun underSomethingTheViewIsSimplyThere() {
    val swap = SgBarSwap(messages)
    swap.choose(groups)
    swap.snap(channels)
    assertEquals(channels, swap.shown)
    assertEquals(channels, swap.wanted)
    assertEquals(SgSwapPhase.REST, swap.phase)
    // What was left of the movement changes nothing
    swap.inBar()
    swap.out()
    assertEquals(channels, swap.shown)
    assertEquals(SgSwapPhase.REST, swap.phase)
  }

  @Test
  fun theMenuComesUpBelowTheContent() {
    val lift = SgLift(SgLayer.CONTENT)
    assertTrue(lift.resting)
    assertEquals(0f, lift.offset(SgLayer.CONTENT))
    lift.go(SgLayer.MENU)
    assertEquals(listOf(SgLayer.CONTENT, SgLayer.MENU), lift.strip)
    assertEquals(0f, lift.offset(SgLayer.CONTENT))
    assertEquals(1f, lift.offset(SgLayer.MENU))
    assertEquals(760, lift.durationMs())
    // Half way the content and the menu share one edge
    lift.camera = 0.5f
    assertEquals(-0.5f, lift.offset(SgLayer.CONTENT))
    assertEquals(0.5f, lift.offset(SgLayer.MENU))
    lift.camera = 1f
    lift.arrived()
    assertEquals(listOf(SgLayer.MENU), lift.strip)
    assertEquals(0f, lift.offset(SgLayer.MENU))
    // Out of sight above
    assertEquals(-1f, lift.offset(SgLayer.CONTENT))
    lift.go(SgLayer.CONTENT)
    assertEquals(680, lift.durationMs())
    assertEquals(0f, lift.offset(SgLayer.MENU))
    assertEquals(-1f, lift.offset(SgLayer.CONTENT))
  }

  @Test
  fun fromTheMenuToSettingsAndBackToTheList() {
    val lift = SgLift(SgLayer.MENU)
    // The tile closes the menu's state; the menu still goes up and the settings follow it
    lift.go(SgLayer.SETTINGS)
    assertEquals(listOf(SgLayer.MENU, SgLayer.SETTINGS), lift.strip)
    assertEquals(760, lift.durationMs())
    lift.camera = 1f
    lift.arrived()
    // Back to the list: the settings go down and the content comes down from above them
    lift.go(SgLayer.CONTENT)
    assertEquals(listOf(SgLayer.CONTENT, SgLayer.SETTINGS), lift.strip)
    assertEquals(0f, lift.offset(SgLayer.SETTINGS))
    assertEquals(-1f, lift.offset(SgLayer.CONTENT))
    assertEquals(680, lift.durationMs())
  }

  @Test
  fun aTapWhileTheBoardComes() {
    val lift = SgLift(SgLayer.CONTENT)
    lift.go(SgLayer.SECURITY)
    lift.camera = 0.4f
    // Back before it has arrived: the same edge runs back from where it is
    lift.go(SgLayer.CONTENT)
    assertEquals(SgSlide.share(680, 0.4f), lift.durationMs())
    assertEquals(-0.4f, lift.offset(SgLayer.CONTENT))
    assertEquals(0.6f, lift.offset(SgLayer.SECURITY))
    // The menu on the way down to it: it is added at the end of the strip
    val menu = SgLift(SgLayer.CONTENT)
    menu.go(SgLayer.MENU)
    menu.camera = 0.5f
    menu.go(SgLayer.SECURITY)
    assertEquals(listOf(SgLayer.CONTENT, SgLayer.MENU, SgLayer.SECURITY), menu.strip)
    assertEquals(0.5f, menu.offset(SgLayer.MENU))
    assertEquals(1.5f, menu.offset(SgLayer.SECURITY))
  }
}
