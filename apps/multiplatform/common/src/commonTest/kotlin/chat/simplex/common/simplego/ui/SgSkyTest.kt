package chat.simplex.common.simplego.ui

import kotlin.math.abs
import kotlin.test.*

/** B35: the starry sky (template release 1, section 2). */
class SgSkyTest {
  private val dock = SgSky.field(480f, 92f)

  @Test
  fun theDockHasTheReleasesNumberOfStars() {
    // About 32 per 480 x 104 u
    assertEquals(28, dock.stars.size)
    assertEquals(32, SgSky.field(480f, 104f).stars.size)
    assertEquals(4, SgSky.field(20f, 20f).stars.size)
  }

  @Test
  fun theSameAreaHasTheSameStars() {
    val again = SgSky.field(480f, 92f)
    assertEquals(dock.stars.map { Triple(it.x, it.y, it.size) }, again.stars.map { Triple(it.x, it.y, it.size) })
  }

  @Test
  fun theStarsKeepTheReleasesRanges() {
    for (s in dock.stars) {
      assertTrue(s.size in 0.7f..1.3f || s.size in 1.4f..2.2f || s.size in 2.4f..3.2f, "size ${s.size}")
      assertEquals(s.size >= 2.4f, s.glows)
      assertTrue(s.color.alpha in 0.44f..0.985f, "alpha ${s.color.alpha}")
      assertTrue(s.period in 2.4f..6.4f)
      assertTrue(s.x in -6f..486f && s.y in -6f..98f)
    }
  }

  @Test
  fun theTwinkleAndTheDriftStayInTheirRange() {
    val s = dock.stars.first()
    var min = 1f
    var max = 0f
    for (i in 0..2000) {
      val t = i * 0.05f
      val a = SgSky.twinkle(s, t)
      min = minOf(min, a)
      max = maxOf(max, a)
      val d = SgSky.drift(t)
      assertTrue(d.x in -6f..6f && d.y in -3f..4f)
    }
    assertTrue(min in 0.45f..0.46f && max in 0.99f..1f, "$min to $max")
    assertEquals(-6f, SgSky.drift(0f).x, 0.001f)
    assertEquals(6f, SgSky.drift(40f).x, 0.001f)
    assertEquals(-6f, SgSky.drift(80f).x, 0.001f)
  }

  @Test
  fun aShootingStarOnlyInALargeAreaAndRarely() {
    assertNull(SgSky.field(200f, 100f).meteor, "20000 u2 is not larger than 20000 u2")
    val m = assertNotNull(dock.meteor)
    assertTrue(m.period in 18f..28f)
    val start = m.period * 2 - m.offset
    assertEquals(0f, SgSky.meteor(m, start).first)
    assertEquals(0f, SgSky.meteor(m, start + m.period * 0.77f).first)
    assertEquals(1f, SgSky.meteor(m, start + m.period * 0.80f).first, 0.01f)
    assertEquals(0f, SgSky.meteor(m, start + m.period * 0.93f).first)
    // 170 u of way by the time it is gone
    assertTrue(abs(SgSky.meteor(m, start + m.period * 0.92f).second - 170f) < 1f)
  }
}
