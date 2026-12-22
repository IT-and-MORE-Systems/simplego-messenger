package chat.simplex.common.simplego.dock

import chat.simplex.common.views.chatlist.GoAction
import chat.simplex.common.views.chatlist.GoGestures
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.*

/** B35: GO opens sideways (template release 1, section 11): dead zone, length, fade, threshold, spring. */
class SgGoOpeningTest {
  @Test
  fun theFirstSixUnitsOnlyDecideTheDirection() {
    assertEquals(0f, GoOpening.travel(6f))
    assertEquals(0f, GoOpening.travel(-6f))
    assertEquals(0f, GoOpening.travel(3f))
    // Continuous after it, no jump and no flicker to the other side
    assertEquals(0.5f, GoOpening.travel(6.5f), 0.0001f)
    assertEquals(-0.5f, GoOpening.travel(-6.5f), 0.0001f)
    assertEquals(94f, GoOpening.travel(100f))
  }

  @Test
  fun theExtensionGrowsFromNothingToAtMost104() {
    assertEquals(0f, GoOpening.length(0f))
    assertEquals(12.5f, GoOpening.length(10f), 0.0001f)
    assertEquals(12.5f, GoOpening.length(-10f), 0.0001f, "the same to both sides")
    assertEquals(87.5f, GoOpening.length(70f), 0.0001f)
    // Beyond 70 u the rubber band: 70 + (travel - 70)^0.6
    assertEquals((70f + 20f.pow(0.6f)) * 1.25f, GoOpening.length(90f), 0.0001f)
    assertEquals(104f, GoOpening.length(400f))
    var last = -1f
    for (t in 0..200) {
      val l = GoOpening.length(t.toFloat())
      assertTrue(l >= last, "grows with the finger at $t")
      last = l
    }
  }

  @Test
  fun theWordFadesInBetween70And92() {
    assertEquals(0f, GoOpening.labelAlpha(0f))
    assertEquals(0f, GoOpening.labelAlpha(70f))
    assertEquals(0.5f, GoOpening.labelAlpha(81f), 0.0001f)
    assertEquals(1f, GoOpening.labelAlpha(92f))
    assertEquals(1f, GoOpening.labelAlpha(104f))
    assertEquals(98f, GoOpening.labelWidth(104f))
    assertEquals(0f, GoOpening.labelWidth(4f))
  }

  @Test
  fun theWordIsNeverCut() {
    // Scan QR 79 u, Create link 95 u, QR scannen 103 u, Link erzeugen 118 u, each with its icon and gap
    for (natural in listOf(79f, 95f, 103f, 118f)) {
      for (l in 71..104) {
        val drawn = natural * GoOpening.labelScale(natural, l.toFloat())
        assertTrue(drawn <= GoOpening.labelWidth(l.toFloat()) + 0.001f, "$natural u at $l")
      }
    }
    assertEquals(1f, GoOpening.labelScale(95f, 104f), "Create link at its full size once GO is open")
    assertEquals(1f, GoOpening.labelScale(79f, 92f), "Scan QR at its full size once it has faded in")
  }

  @Test
  fun armedOnlyPast70() {
    assertFalse(GoOpening.armed(70f))
    assertTrue(GoOpening.armed(70.1f))
    assertTrue(GoOpening.armed(-70.1f))
  }

  /** What the release does agrees with what is drawn: the gesture's threshold is the armed one. */
  @Test
  fun aReleaseOpensExactlyWhenArmed() {
    fun release(dx: Float): GoAction {
      val g = GoGestures(slopDp = GoOpening.DEAD_ZONE, sideDp = GoOpening.DEAD_ZONE + GoOpening.ARMED_AT)
      g.down(0, boardOpen = false)
      g.move(dx, 0f)
      assertEquals(GoOpening.armed(GoOpening.travel(dx)), GoOpening.armed(GoOpening.travel(g.dragX)))
      return g.up(500, boardOpen = false)
    }
    assertEquals(GoAction.NONE, release(76f))
    assertEquals(GoAction.SCAN, release(76.5f))
    assertEquals(GoAction.NONE, release(-76f))
    assertEquals(GoAction.LINK, release(-76.5f))
    // 5 u is still a tap
    assertEquals(GoAction.TOGGLE_MENU, release(5f))
  }

  @Test
  fun onlyTheOpeningSideClears() {
    assertEquals(0f, GoOpening.handleShift(0f, right = true))
    assertEquals(30f, GoOpening.handleShift(50f, right = true), 0.0001f)
    assertEquals(60f, GoOpening.handleShift(100f, right = true))
    assertEquals(60f, GoOpening.handleShift(180f, right = true))
    assertEquals(0f, GoOpening.handleShift(100f, right = false))
    assertEquals(-60f, GoOpening.handleShift(-100f, right = false))
    assertEquals(0f, GoOpening.handleShift(-100f, right = true))
    // At full travel nothing of a handle, its glow included, is left on the screen
    assertTrue(GoOpening.HANDLE_OUT > DockValues.HANDLE_VISIBLE + DockValues.HANDLE_GLOW)
    assertEquals(0.5f, GoOpening.chevronAlpha(18f, right = true), 0.0001f)
    assertEquals(0f, GoOpening.chevronAlpha(36f, right = true))
    assertEquals(1f, GoOpening.chevronAlpha(36f, right = false))
    assertEquals(0f, GoOpening.chevronAlpha(-90f, right = false))
    assertEquals(1f, GoOpening.chevronAlpha(-90f, right = true))
  }

  @Test
  fun theSpringClosesWithoutPassingTheCircle() {
    for (from in listOf(120f, -120f, 30f, -2f)) {
      for (frame in listOf(1f / 60f, 1f / 90f, 1f / 120f)) {
        val s = GoOpeningSpring(from)
        var frames = 0
        var last = abs(from)
        while (!s.step(frame)) {
          frames++
          assertTrue(s.travel * from >= 0f, "never to the other side")
          assertTrue(abs(s.travel) <= last, "never further out again")
          last = abs(s.travel)
          assertTrue(frames * frame < 1f, "closed within a second")
        }
        assertEquals(0f, s.travel)
      }
    }
  }

  @Test
  fun aLongFrameCountsAtMost32ms() {
    val a = GoOpeningSpring(100f)
    val b = GoOpeningSpring(100f)
    a.step(0.5f)
    b.step(0.032f)
    assertEquals(b.travel, a.travel)
  }
}
