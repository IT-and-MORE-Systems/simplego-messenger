package chat.simplex.common.views.chatlist

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The land of the globe in GO (B34, Phone handover 16.9) as a map of 144 x 72 cells (2.5 degrees each, row 0
 * at the north). Our own drawing: coarse outlines of the continents and the larger islands, written by hand
 * for this map (no third-party map data), rasterised once: a cell is land if its centre lies in a land
 * outline and in no sea outline (the larger inland seas and bays).
 */
object SimpleGoWorldMap {
  const val WIDTH = 144
  const val HEIGHT = 72

  // Outlines as longitude, latitude pairs in degrees
  private val LAND: List<FloatArray> = listOf(
    // North America
    f(-168, 66, -162, 70, -156, 71, -140, 70, -128, 70, -115, 68, -95, 72, -80, 70, -75, 68, -64, 60, -56, 52, -66, 45, -70, 42, -76, 38,
      -76, 35, -81, 31, -80, 25, -82, 27, -84, 30, -90, 29, -97, 27, -97, 22, -95, 18, -91, 19, -87, 21, -88, 16, -84, 15, -83, 10,
      -79, 9, -77, 8, -80, 7, -85, 10, -88, 13, -92, 14, -97, 16, -105, 20, -106, 23, -110, 23, -112, 29, -115, 31, -117, 32, -121, 35,
      -124, 40, -124, 46, -125, 49, -131, 54, -137, 58, -145, 60, -152, 59, -158, 57, -163, 55, -158, 59, -165, 62, -168, 66),
    // Greenland
    f(-73, 78, -60, 82, -30, 83, -20, 80, -18, 75, -22, 70, -32, 68, -42, 60, -48, 61, -53, 66, -55, 71, -60, 76, -73, 78),
    // Arctic Canada
    f(-90, 71, -80, 74, -70, 71, -62, 66, -68, 62, -78, 64, -90, 71),
    f(-120, 75, -100, 79, -75, 83, -62, 82, -75, 78, -90, 76, -105, 74, -120, 75),
    f(-125, 72, -115, 73, -105, 70, -115, 69, -125, 72),
    // Cuba
    f(-85, 22, -80, 23, -74, 20, -78, 20, -85, 22),
    // South America
    f(-80, 9, -75, 11, -71, 12, -63, 11, -60, 8, -52, 5, -50, 0, -44, -2, -35, -5, -35, -9, -39, -15, -41, -22, -48, -26, -53, -34,
      -58, -38, -62, -39, -65, -42, -66, -47, -69, -52, -72, -54, -75, -50, -74, -42, -73, -37, -71, -30, -70, -20, -76, -14, -80, -6,
      -81, -2, -80, 1, -78, 4, -77, 7, -80, 9),
    // Africa
    f(-17, 21, -17, 15, -16, 11, -12, 7, -8, 4, -3, 5, 4, 6, 9, 4, 10, 1, 12, -5, 13, -12, 12, -18, 15, -27, 18, -34, 20, -35, 26, -34,
      31, -29, 35, -24, 35, -18, 40, -15, 40, -10, 39, -5, 41, 0, 44, 4, 51, 11, 48, 11, 43, 12, 39, 17, 37, 21, 35, 24, 33, 30, 29, 31,
      20, 32, 19, 30, 15, 32, 11, 34, 10, 37, 3, 37, -2, 35, -6, 36, -10, 31, -13, 27, -17, 21),
    // Madagascar
    f(44, -25, 47, -25, 50, -15, 49, -12, 44, -17, 44, -25),
    // Europe and Asia
    f(-9, 37, -9, 43, -2, 43.5f, -1, 46, -4.5f, 48, -1, 49.5f, 2, 51, 5, 53, 8, 54, 9, 57, 11, 56, 10.5f, 54.5f, 14, 54, 19, 54.5f,
      21, 55, 22, 57.5f, 24, 58, 29, 60, 30, 63, 33, 66, 40, 66, 44, 68, 54, 68, 60, 69, 68, 72, 73, 72, 80, 73, 87, 75, 98, 77,
      105, 78, 113, 74, 128, 72, 140, 72, 150, 71, 160, 70, 170, 70, 180, 68, 180, 65, 177, 63, 170, 60, 163, 60, 160, 54, 156, 51,
      155, 57, 150, 59, 143, 59, 137, 54, 141, 48, 135, 43, 129, 41, 129, 35, 126, 35, 126, 37.5f, 124, 40, 121, 40.5f, 118, 39,
      121, 37, 119, 35, 121, 32, 122, 30, 119, 25, 114, 22, 110, 21, 109, 18, 109, 12, 106, 9, 105, 9, 103, 10, 100, 13, 100, 10,
      100, 7, 103, 2, 104, 1.5f, 101, 3, 98, 8, 98, 14, 97, 17, 94, 17, 94, 20, 92, 22, 89, 22, 86, 20, 82, 17, 80, 13, 80, 10, 78, 8,
      76, 9, 74, 15, 73, 19, 72, 21, 70, 22, 67, 24, 62, 25, 57, 26, 56, 24, 59, 22, 57, 19, 55, 17, 52, 16, 48, 14, 45, 13, 43, 13,
      42, 16, 39, 21, 35, 28, 34, 30, 34, 32, 36, 36, 32, 36.5f, 28, 36.5f, 27, 38, 26, 40, 23, 40, 24, 38, 22, 36.5f, 21, 38, 19, 40,
      16, 38, 12, 42, 9, 44, 7, 43.5f, 3, 43, 0, 40, -1, 37, -5, 36, -9, 37),
    // Chukotka, east of 180 degrees
    f(-180, 65, -180, 69, -175, 67, -172, 65, -180, 65),
    // Scandinavia
    f(5, 58, 6, 62, 12, 66, 16, 69, 22, 70, 28, 71, 30, 69, 28, 66, 25, 65, 21, 64, 18, 62, 17, 58, 14, 56, 11, 58, 8, 58, 5, 58),
    // Britain, Ireland, Iceland
    f(-5, 50, 1, 51, 2, 53, -1, 55, -2, 58, -6, 58, -5, 55, -3, 54, -5, 52, -5, 50),
    f(-10, 52, -6, 52, -6, 55, -8, 55, -10, 54, -10, 52),
    f(-24, 64, -14, 64, -14, 66, -23, 66, -24, 64),
    // Japan, the Philippines, Sumatra, Java, Borneo, New Guinea
    f(130, 31, 135, 34, 140, 35, 141, 38, 142, 43, 145, 44, 141, 45, 140, 41, 138, 37, 133, 35, 130, 33, 130, 31),
    f(120, 18, 122, 18, 124, 13, 126, 7, 122, 7, 120, 12, 120, 18),
    f(95, 5, 98, 4, 106, -6, 104, -6, 100, -1, 95, 5),
    f(106, -6, 114, -7, 114, -8.5f, 106, -7.5f, 106, -6),
    f(109, 1, 111, -3, 116, -4, 119, 1, 117, 7, 113, 4, 109, 1),
    f(131, -1, 141, -3, 147, -6, 150, -10, 143, -9, 138, -8, 132, -4, 131, -1),
    // Australia, New Zealand
    f(114, -22, 114, -26, 115, -34, 118, -35, 123, -34, 130, -32, 135, -34, 138, -35, 140, -38, 146, -39, 150, -37, 153, -32, 153, -25,
      150, -22, 146, -19, 145, -15, 142, -11, 141, -17, 136, -15, 136, -12, 132, -11, 129, -15, 126, -14, 122, -17, 114, -22),
    f(172, -34, 178, -38, 175, -42, 172, -35, 172, -34),
    f(174, -41, 171, -46, 167, -46, 170, -43, 174, -41),
    // Antarctica
    f(-180, -90, 180, -90, 180, -72, 150, -69, 110, -66, 70, -68, 30, -69, 0, -70, -30, -75, -58, -74, -60, -64, -66, -67, -75, -72,
      -100, -73, -130, -74, -160, -78, -180, -78, -180, -90),
  )

  private val SEA: List<FloatArray> = listOf(
    // Hudson Bay, the Black Sea, the Caspian Sea
    f(-95, 60, -88, 57, -80, 55, -79, 52, -77, 56, -78, 62, -87, 64, -94, 63, -95, 60),
    f(28, 42, 41, 41, 41, 44, 36, 47, 30, 46, 28, 42),
    f(47, 37, 53, 37, 54, 41, 53, 46, 49, 47, 47, 43, 47, 37),
  )

  private fun f(vararg v: Number): FloatArray = FloatArray(v.size) { v[it].toFloat() }

  /** Even-odd test of the point ([lon], [lat]) against [poly]. */
  private fun inside(poly: FloatArray, lon: Float, lat: Float): Boolean {
    var c = false
    val n = poly.size / 2
    var j = n - 1
    for (i in 0 until n) {
      val xi = poly[2 * i]
      val yi = poly[2 * i + 1]
      val xj = poly[2 * j]
      val yj = poly[2 * j + 1]
      if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) c = !c
      j = i
    }
    return c
  }

  /** The map: true for land, row by row from the north, column by column from 180 degrees west. */
  val land: BooleanArray by lazy {
    BooleanArray(WIDTH * HEIGHT) { k ->
      val lon = -180f + (k % WIDTH + 0.5f) * 360f / WIDTH
      val lat = 90f - (k / WIDTH + 0.5f) * 180f / HEIGHT
      LAND.any { inside(it, lon, lat) } && SEA.none { inside(it, lon, lat) }
    }
  }

  fun isLand(column: Int, row: Int): Boolean = land[row * WIDTH + column]
}

/**
 * The globe in GO while it connects (16.9): the land cells of [SimpleGoWorldMap] on a sphere, one turn in
 * 12 s, the axis tilted by -0.18 rad. The cells are prepared once; a frame only turns them and draws the
 * ones on the front in one call (points), those near the edge a little fainter.
 */
class SimpleGoGlobe {
  private val count: Int
  private val cosLat: FloatArray
  private val sinLat: FloatArray
  private val cosLon: FloatArray
  private val sinLon: FloatArray
  private val front = FloatArray(SimpleGoWorldMap.WIDTH * SimpleGoWorldMap.HEIGHT * 2)
  private val edge = FloatArray(SimpleGoWorldMap.WIDTH * SimpleGoWorldMap.HEIGHT * 2)
  private val paint = Paint().apply { strokeCap = StrokeCap.Round; isAntiAlias = true }

  init {
    val cells = SimpleGoWorldMap.land.indices.filter { SimpleGoWorldMap.land[it] }
    count = cells.size
    cosLat = FloatArray(count)
    sinLat = FloatArray(count)
    cosLon = FloatArray(count)
    sinLon = FloatArray(count)
    cells.forEachIndexed { i, k ->
      val lon = (-180.0 + (k % SimpleGoWorldMap.WIDTH + 0.5) * 360.0 / SimpleGoWorldMap.WIDTH) * PI / 180
      val lat = (90.0 - (k / SimpleGoWorldMap.WIDTH + 0.5) * 180.0 / SimpleGoWorldMap.HEIGHT) * PI / 180
      cosLat[i] = cos(lat).toFloat()
      sinLat[i] = sin(lat).toFloat()
      cosLon[i] = cos(lon).toFloat()
      sinLon[i] = sin(lon).toFloat()
    }
  }

  /** Draws the globe of [radius] px at [center]: [ground] the disc, [landColor] the land, turned by [angle] rad. */
  fun DrawScope.draw(center: Offset, radius: Float, angle: Float, landColor: Color, ground: Color, alpha: Float) {
    if (alpha <= 0f) return
    drawCircle(ground, radius, center, alpha = alpha)
    val ct = cos(angle)
    val st = sin(angle)
    val ca = cos(TILT)
    val sa = sin(TILT)
    var nf = 0
    var ne = 0
    for (i in 0 until count) {
      // Turned about the axis: the longitude plus the angle
      val sl = sinLon[i] * ct + cosLon[i] * st
      val cl = cosLon[i] * ct - sinLon[i] * st
      val z = cosLat[i] * cl
      if (z <= 0f) continue
      val x = cosLat[i] * sl
      val y = sinLat[i]
      // The axis tilted in the plane of the screen
      val sx = x * ca - y * sa
      val sy = x * sa + y * ca
      val px = center.x + radius * sx
      val py = center.y - radius * sy
      if (z < EDGE) {
        edge[ne++] = px
        edge[ne++] = py
      } else {
        front[nf++] = px
        front[nf++] = py
      }
    }
    val dot = radius * CELL
    drawIntoCanvas { canvas ->
      paint.strokeWidth = dot
      paint.color = landColor.copy(alpha = landColor.alpha * alpha * EDGE_ALPHA)
      if (ne > 0) canvas.drawRawPoints(PointMode.Points, edge.copyOf(ne), paint)
      paint.color = landColor.copy(alpha = landColor.alpha * alpha)
      if (nf > 0) canvas.drawRawPoints(PointMode.Points, front.copyOf(nf), paint)
    }
  }

  companion object {
    /** The axis' tilt (16.9). */
    const val TILT = -0.18f

    /** One turn in 12 s (16.9). */
    const val TURN_MS = 12_000f

    /** A cell's dot: a little more than its 2.5 degrees on the sphere, so that land reads as land. */
    private const val CELL = 0.06f
    private const val EDGE = 0.3f
    private const val EDGE_ALPHA = 0.6f

    fun angle(sinceStartMs: Float): Float = (2 * PI * (sinceStartMs / TURN_MS)).toFloat()
  }
}
