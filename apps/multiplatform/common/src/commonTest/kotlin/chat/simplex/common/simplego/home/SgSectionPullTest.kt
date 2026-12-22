package chat.simplex.common.simplego.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The section row's pull (template release 1, sections 4 and 5). */
class SgSectionPullTest {
  @Test
  fun followsTheFingerAndGivesWayAtBothEnds() {
    assertEquals(40f, SgSectionPull.drag(0f, 40f))
    assertEquals(64f, SgSectionPull.drag(104f, -40f))
    val above = SgSectionPull.drag(104f, 50f)
    assertTrue(above > 104f && above < 104f + 50f)
    val below = SgSectionPull.drag(0f, -50f)
    assertTrue(below < 0f && below > -50f)
  }

  @Test
  fun letGoItGoesToTheNearerEndOrWhereItWasThrown() {
    assertEquals(0f, SgSectionPull.target(40f, 0f))
    assertEquals(104f, SgSectionPull.target(60f, 0f))
    assertEquals(104f, SgSectionPull.target(20f, 400f))
    assertEquals(0f, SgSectionPull.target(90f, -400f))
  }

  @Test
  fun aTapToggles() {
    assertEquals(104f, SgSectionPull.toggled(0f))
    assertEquals(0f, SgSectionPull.toggled(104f))
  }

  @Test
  fun theSpringRestsAtItsTargetWithoutPassingIt() {
    val s = SgSectionPull.Spring(0f, 0f, 104f)
    var highest = 0f
    var steps = 0
    while (!s.step(1f / 120f)) {
      highest = maxOf(highest, s.at)
      assertTrue(++steps < 240, "the row never comes to rest")
    }
    assertEquals(104f, s.at)
    assertTrue(highest <= 104.3f, "damping 1.0 does not swing over: $highest")
  }

  @Test
  fun theDimFollowsTheRowAndStaysInItsLimits() {
    assertEquals(0f, SgSectionPull.progress(-3f))
    assertEquals(0.5f, SgSectionPull.progress(52f))
    assertEquals(1f, SgSectionPull.progress(120f))
  }
}
