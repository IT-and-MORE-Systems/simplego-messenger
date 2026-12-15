package chat.simplex.common.ui.theme

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import kotlin.math.sqrt
import kotlin.test.*

/**
 * The glows are the CSS ones, exact: box-shadow "0 0 22px rgba(212,175,55,0.3)" is the shape blurred with a
 * Gaussian of standard deviation 11, outside the shape; a drop-shadow blurs what is drawn.
 */
class SimpleGoGlowTest {
  @Test
  fun theGlowOfGoFallsOffAsTheCssBoxShadow() {
    // The coverage of the blurred 64 dp disc outside its edge (numerical integral, independent of the Bessel form)
    val expected = listOf(0f to 0.43034f, 4f to 0.29853f, 11f to 0.12505f, 22f to 0.01648f, 33f to 0.00091f)
    for ((d, c) in expected) assertEquals(c, blurredDiscCoverage(32f, 11f, d), 0.0005f, "at $d dp")
    // As the alpha of the reference: 0.3 x the coverage at 4, 11 and 22 dp from the ring
    assertEquals(0.090f, 0.3f * blurredDiscCoverage(32f, 11f, 4f), 0.001f)
    assertEquals(0.038f, 0.3f * blurredDiscCoverage(32f, 11f, 11f), 0.001f)
    assertEquals(0.005f, 0.3f * blurredDiscCoverage(32f, 11f, 22f), 0.001f)
  }

  @Test
  fun theGlowHasNoEdge() {
    // It falls off steadily from the ring to nothing at 3 standard deviations, in px as in dp
    var last = 1f
    for (i in 0..66) {
      val c = blurredDiscCoverage(84f, 28.875f, i * 2.625f * 0.5f)
      assertTrue(c < last, "step $i")
      last = c
    }
    assertTrue(last < 0.001f)
    assertEquals(blurredDiscCoverage(32f, 11f, 4f), blurredDiscCoverage(84f, 28.875f, 10.5f), 0.0005f)
  }

  @Test
  fun aRectangleIsTheProductOfItsBlurredEdges() {
    val r = RoundRect(0f, 0f, 100f, 60f)
    for ((x, y) in listOf(-4f to -4f, 50f to -8f, 104f to 30f, 120f to 70f)) {
      assertEquals(edgeProfile(0f, 100f, 10f, x) * edgeProfile(0f, 60f, 10f, y), blurredRoundRectAt(r, 10f, x, y), 0.0001f)
    }
  }

  @Test
  fun roundCornersTakeOffTheirBlurredCutOuts() {
    // A rounded rectangle with the radius of its half is the disc: the same glow as the disc's profile
    val disc = RoundRect(0f, 0f, 64f, 64f, CornerRadius(32f))
    for (d in listOf(2f, 4f, 11f, 22f)) {
      val diag = 32f + (32f + d) / sqrt(2f)
      assertEquals(blurredDiscCoverage(32f, 11f, d), blurredRoundRectAt(disc, 11f, diag, diag), 0.002f, "diagonal at $d dp")
      assertEquals(blurredDiscCoverage(32f, 11f, d), blurredRoundRectAt(disc, 11f, 32f, -d), 0.002f, "above at $d dp")
    }
    // The handle's pill (76 x 52, radius 26, glow 14 px: sigma 7): above the middle of a long pill it is the blurred band
    val pill = RoundRect(0f, 0f, 400f, 52f, CornerRadius(26f))
    for (d in listOf(4f, 8f, 14f)) assertEquals(edgeProfile(0f, 52f, 7f, -d), blurredRoundRectAt(pill, 7f, 200f, -d), 0.0005f)
  }

  @Test
  fun aDropShadowBlursWhatIsDrawn() {
    // One lit pixel spreads into the kernel, which adds up to the pixel
    val w = 61
    val one = FloatArray(w * w).also { it[30 * w + 30] = 1f }
    assertEquals(1f, gaussianBlurAlpha(one, w, w, 5f).sum(), 0.001f)
    // A disc of radius 30 px, drawn with a 1 px soft edge and blurred with 8 px: the profile of the blurred disc
    val n = 160
    val disc = FloatArray(n * n) { i ->
      val x = i % n + 0.5f - 80f
      val y = i / n + 0.5f - 80f
      (30f - sqrt(x * x + y * y) + 0.5f).coerceIn(0f, 1f)
    }
    val blurred = gaussianBlurAlpha(disc, n, n, 8f)
    for (d in listOf(4, 8, 16)) {
      val px = 80 + 30 + d
      assertEquals(blurredDiscCoverage(30f, 8f, d + 0.5f), blurred[80 * n + px], 0.01f, "at $d px")
    }
  }
}
