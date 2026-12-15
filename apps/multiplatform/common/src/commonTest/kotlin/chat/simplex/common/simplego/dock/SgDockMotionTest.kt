package chat.simplex.common.simplego.dock

import androidx.compose.ui.unit.dp
import chat.simplex.common.views.chatlist.SIMPLEGO_DOCK_BASE
import chat.simplex.common.views.chatlist.goCentreFromBottom
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.*

/** B34: the slide of the Dock (Phone handover 16.3): rubber band, release decision, spring, the frame values. */
class SgDockMotionTest {
  /** The screen is 480 u wide (1 u = its width / 480): the travel is 430 u. */
  private val travel = DockValues.travel(DockValues.SCREEN_UNITS)

  @Test
  fun widthsFollowTheScreen() {
    assertEquals(430f, DockValues.travel(480f), "the Phone's 480 px panel: 430 u")
    assertEquals(104f, DockValues.tileWidth(480f))
    assertEquals(361.43f, DockValues.travel(411.43f), 0.001f)
    assertEquals(86.8575f, DockValues.tileWidth(411.43f), 0.001f)
  }

  @Test
  fun theFingerMovesOneToOneAndBeyondTheEndARubberBand() {
    val (lo, hi) = DockSlide.range(DockSide.RIGHT, travel)
    assertEquals(-100f, DockSlide.rubberBand(-100f, lo, hi))
    assertEquals(-travel - 40f.pow(0.7f), DockSlide.rubberBand(-travel - 40f, lo, hi), 0.001f)
    assertEquals(20f.pow(0.7f), DockSlide.rubberBand(20f, lo, hi), 0.001f, "pulled the wrong way: the band too")
    val (llo, lhi) = DockSlide.range(DockSide.LEFT, travel)
    assertEquals(travel + 10f.pow(0.7f), DockSlide.rubberBand(travel + 10f, llo, lhi), 0.001f)
  }

  @Test
  fun theReleaseGoesByTheProjectedPosition() {
    // Slow past half the travel: open; short of it: closed
    assertEquals(-travel, DockSlide.releaseTarget(-travel * 0.55f, 0f, travel, DockSide.RIGHT))
    assertEquals(0f, DockSlide.releaseTarget(-travel * 0.45f, 0f, travel, DockSide.RIGHT))
    // A fling from a short drag opens: 40 u + 1200 u/s * 0.16 s = 232 > 215
    assertEquals(-travel, DockSlide.releaseTarget(-40f, -1200f, travel, DockSide.RIGHT))
    // A fling back from far open closes
    assertEquals(0f, DockSlide.releaseTarget(-travel * 0.9f, 1500f, travel, DockSide.RIGHT))
    assertEquals(travel, DockSlide.releaseTarget(travel * 0.6f, 0f, travel, DockSide.LEFT))
  }

  @Test
  fun theSpeedIsSmoothedAndARestedFingerHasNone() {
    val v = DockVelocity()
    v.reset(0)
    v.move(-10f, 10) // -1000 dp/s, smoothed to -200
    assertEquals(-200f, v.speed, 0.01f)
    v.move(-10f, 20)
    assertEquals(-360f, v.speed, 0.01f)
    assertEquals(-360f, v.atRelease(100), "90 ms is not yet a rest")
    assertEquals(0f, v.atRelease(111), "more than 90 ms still: speed 0")
  }

  @Test
  fun theSpringComesToRestExactlyAtItsTarget() {
    val s = DockSpring(position = -200f, velocity = -800f, target = -travel)
    var frames = 0
    while (!s.step(1f / 60f)) {
      frames++
      assertTrue(frames < 600, "rests within 10 s")
    }
    assertEquals(-travel, s.position)
    assertEquals(0f, s.velocity)
    // Underdamped a little (0.86): it may pass the target, but not by much
    val o = DockSpring(position = 0f, velocity = 0f, target = 100f)
    var max = 0f
    repeat(240) { o.step(1f / 60f); max = maxOf(max, o.position) }
    assertTrue(max in 100f..103f, "overshoot $max")
    assertTrue(o.atRest)
  }

  @Test
  fun aLongFrameCountsAtMost32ms() {
    val a = DockSpring(0f, 0f, 100f)
    val b = DockSpring(0f, 0f, 100f)
    a.step(0.5f)
    b.step(0.032f)
    assertEquals(b.position, a.position)
  }

  @Test
  fun theDockIsGoWithThePhonesSpacing() {
  }

  @Test
  fun everythingSitsOnTheDocksCentreLine() {
    // The design system in u (request 183, ui.dock): Dock 104, GO 72 with 16 above and 16 below, the
    // handles 76 x 52 with their top at 26, icon box 24, tile 104, ring 50, closing surface 64, globe 46, rim 2.5
    assertEquals(480f, DockValues.SCREEN_UNITS)
    assertEquals(104f, DockValues.DOCK_HEIGHT)
    assertEquals(72f, DockValues.GO_SIZE)
    assertEquals(16f, DockValues.GO_ABOVE)
    assertEquals(16f, DockValues.GO_BELOW)
    assertEquals(76f, DockValues.HANDLE_BOX)
    assertEquals(52f, DockValues.HANDLE_HEIGHT)
    assertEquals(26f, DockValues.HANDLE_TOP)
    assertEquals(24f, DockValues.ICON_BOX)
    assertEquals(104f, DockValues.TILE_HEIGHT)
    assertEquals(50f, DockValues.TILE_RING)
    assertEquals(64f, DockValues.CLOSE_WIDTH)
    assertEquals(46f, DockValues.GLOBE_SIZE)
    assertEquals(2.5f, DockValues.GO_RIM)
    assertEquals(430f, travel)
    assertEquals(104f, DockValues.tileWidth(DockValues.SCREEN_UNITS))
    // The token glow-go: 0 0 18 at 0.35
    assertEquals(18f, DockValues.GO_GLOW)
    assertEquals(0.35f, DockValues.GO_GLOW_ALPHA)
    // One line: the Dock's exact vertical centre, equal space above and below GO; the handles on it
    assertEquals(DockValues.DOCK_HEIGHT / 2f, DockValues.GO_LINE)
    assertEquals(DockValues.GO_ABOVE, DockValues.GO_BELOW)
    assertEquals(DockValues.GO_LINE, DockValues.HANDLE_TOP + DockValues.HANDLE_HEIGHT / 2f)
    assertEquals(DockValues.HANDLE_TOP, DockValues.DOCK_HEIGHT - DockValues.HANDLE_TOP - DockValues.HANDLE_HEIGHT)
  }

  @Test
  fun theDockStandsOnTheScreensEdge() {
    // The Dock reaches into the swipe-up zone; GO's centre is the Dock's centre, 52 u above the screen's edge
    assertEquals(0.dp, SIMPLEGO_DOCK_BASE)
    assertEquals(52.dp, goCentreFromBottom(SIMPLEGO_DOCK_BASE, 1.dp))
    assertEquals(DockValues.DOCK_HEIGHT - DockValues.GO_LINE, goCentreFromBottom(SIMPLEGO_DOCK_BASE, 1.dp).value)
    // At the Pixel 6's 411.43 dp (1 u = 0.857 dp): 44.57 dp
    assertEquals(52f * 411.43f / 480f, goCentreFromBottom(SIMPLEGO_DOCK_BASE, (411.43f / 480f).dp).value, 0.001f)
  }

  @Test
  fun theHandleBecomesTheClosingSurface() {
    val rest = DockHandleShape.at(0f, DockSide.RIGHT)
    assertEquals(76f, rest.width)
    assertEquals(26f, rest.top)
    assertEquals(52f, rest.height)
    assertEquals(26f, rest.radius)
    assertEquals(1f, rest.pillAlpha)
    assertEquals(0f, rest.closeAlpha)
    assertEquals(29.7f, rest.iconX, 0.001f)
    assertEquals(1f, rest.iconAlpha)
    assertEquals(0f, rest.crossAlpha)
    assertEquals(46.3f, DockHandleShape.at(0f, DockSide.LEFT).iconX, 0.001f)
    // The icon is in the middle of the handle once the whole pill is in view
    assertEquals(38f, DockHandleShape.at(0.22f, DockSide.RIGHT).iconX, 0.001f)
    assertEquals(38f, DockHandleShape.at(0.22f, DockSide.LEFT).iconX, 0.001f)
    // Before 0.55 nothing of the shape changes
    assertEquals(76f, DockHandleShape.at(0.55f, DockSide.RIGHT).width)
    val open = DockHandleShape.at(1f, DockSide.RIGHT)
    assertEquals(64f, open.width)
    assertEquals(0f, open.top)
    assertEquals(104f, open.height)
    assertEquals(0f, open.radius)
    assertEquals(0f, open.pillAlpha)
    assertEquals(1f, open.closeAlpha)
    assertEquals(32f, open.iconX, 0.001f)
    assertEquals(0f, open.iconAlpha)
    assertEquals(1f, open.crossAlpha)
    assertEquals(open, DockHandleShape.at(1.08f, DockSide.RIGHT), "the rubber band does not deform it further")
  }

  @Test
  fun theMiddleFadesBySmoothstep() {
    assertEquals(1f, DockSlide.middleAlpha(0f))
    assertEquals(0.5f, DockSlide.middleAlpha(0.225f), 0.0001f)
    assertEquals(0f, DockSlide.middleAlpha(0.45f))
    assertEquals(0f, DockSlide.middleAlpha(1f))
  }

  @Test
  fun theTilesComeOneAfterTheOther() {
    assertEquals(0f, DockTileState.at(0.18f, 0, 1f).alpha)
    assertEquals(0f, DockTileState.at(0.28f, 1, 1f).alpha)
    val first = DockTileState.at(0.4f, 0, 1f)
    val second = DockTileState.at(0.4f, 1, 1f)
    assertTrue(first.alpha > second.alpha, "the tile next to the handle first")
    val done = DockTileState.at(1f, 3, -1f)
    assertEquals(1f, done.alpha)
    assertEquals(0f, abs(done.shift))
    assertEquals(1f, done.scale)
    val start = DockTileState.at(0f, 2, -1f)
    assertEquals(-28f, start.shift, "the left tiles come from the left")
    assertEquals(0.9f, start.scale)
  }

  @Test
  fun eachSideHasItsOwnProgress() {
    assertEquals(0.5f, DockSlide.progress(-travel / 2, travel, DockSide.RIGHT), 0.0001f)
    assertEquals(0f, DockSlide.progress(-travel / 2, travel, DockSide.LEFT))
    assertEquals(1.08f, DockSlide.progress(travel * 2, travel), "clamped")
  }
}
