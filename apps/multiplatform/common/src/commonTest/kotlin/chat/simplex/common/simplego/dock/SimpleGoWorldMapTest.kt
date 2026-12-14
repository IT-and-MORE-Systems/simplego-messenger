package chat.simplex.common.simplego.dock

import chat.simplex.common.views.chatlist.SimpleGoGlobe
import chat.simplex.common.views.chatlist.SimpleGoWorldMap
import kotlin.math.PI
import kotlin.test.*

/** B34: the globe's own map (144 x 72) and its turn (Phone handover 16.9). */
class SimpleGoWorldMapTest {
  private fun at(lon: Float, lat: Float): Boolean {
    val column = ((lon + 180f) / 2.5f).toInt().coerceIn(0, SimpleGoWorldMap.WIDTH - 1)
    val row = ((90f - lat) / 2.5f).toInt().coerceIn(0, SimpleGoWorldMap.HEIGHT - 1)
    return SimpleGoWorldMap.isLand(column, row)
  }

  @Test
  fun theMapHasItsSize() {
    assertEquals(144 * 72, SimpleGoWorldMap.land.size)
  }

  @Test
  fun landIsLandAndTheSeaIsSea() {
    assertTrue(at(20f, 5f), "Africa")
    assertTrue(at(-100f, 45f), "North America")
    assertTrue(at(-60f, -10f), "South America")
    assertTrue(at(90f, 55f), "Asia")
    assertTrue(at(135f, -25f), "Australia")
    assertTrue(at(0f, -85f), "Antarctica")
    assertFalse(at(-150f, 0f), "Pacific")
    assertFalse(at(-30f, 30f), "Atlantic")
    assertFalse(at(75f, -20f), "Indian Ocean")
    assertFalse(at(-86f, 60f), "Hudson Bay")
    assertFalse(at(51f, 42f), "Caspian Sea")
  }

  @Test
  fun aboutAThirdIsLand() {
    val share = SimpleGoWorldMap.land.count { it }.toFloat() / SimpleGoWorldMap.land.size
    assertTrue(share in 0.25f..0.45f, "land share $share")
  }

  @Test
  fun oneTurnIn12Seconds() {
    assertEquals(0f, SimpleGoGlobe.angle(0f))
    assertEquals((PI).toFloat(), SimpleGoGlobe.angle(6000f), 0.0001f)
    assertEquals((2 * PI).toFloat(), SimpleGoGlobe.angle(12000f), 0.0001f)
    assertEquals(-0.18f, SimpleGoGlobe.TILT)
  }
}
