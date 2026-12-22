package chat.simplex.common.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.platform.argbImageBitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The glows of SimpleGo, as the design's CSS draws them, at the full resolution of the device. Nothing
 * here draws a picture smaller than its place on the screen or scales one up:
 *
 * - simpleGoGlow / drawSimpleGoGlow: "box-shadow: 0 <offsetY> <blur> <color>" of an element's shape, the
 *   shape blurred with a Gaussian of standard deviation blur / 2 (the CSS formula), outside the shape only,
 *   falling off to transparent at 3 standard deviations. A circle is a radial gradient of the exact profile
 *   of the blurred disc. Any other rounded rectangle (a pill, a card, a bubble) is the blurred rectangle,
 *   which is exact as the product of two profiles and drawn by the GPU, with the blurred cut-outs of its
 *   round corners taken off near the corners, computed for every device pixel there and drawn 1:1.
 * - drawShapeGlow / SimpleGoGlowIcon: "drop-shadow(0 0 <sigma> <color>)" of a drawn glyph (a line icon, a
 *   letter, a chevron): what is drawn, rasterised at the device's resolution and blurred there with a
 *   Gaussian of standard deviation sigma (Chrome takes a drop-shadow's length as the standard deviation,
 *   measured on the reference), drawn 1:1.
 */

/** A glow around [shape] as CSS "box-shadow: 0 [offsetY] [radius] [color]", behind the content, outside the bounds. */
fun Modifier.simpleGoGlow(radius: Dp, color: Color, shape: Shape = CircleShape, offsetY: Dp = 0.dp): Modifier =
  drawBehind { drawSimpleGoGlow(radius.toPx(), color, shape, offsetY.toPx()) }

/** CSS "box-shadow: 0 [offsetY] [blur] [color]" of [shape] at this scope's size, [blur] and [offsetY] in px. */
fun DrawScope.drawSimpleGoGlow(blur: Float, color: Color, shape: Shape, offsetY: Float = 0f) {
  val sigma = blur / 2f
  if (sigma <= 0f || color.alpha <= 0f || size.width <= 0f || size.height <= 0f) return
  val outline = shape.createOutline(size, layoutDirection, this)
  val box = when (outline) {
    is Outline.Rounded -> outline.roundRect
    is Outline.Rectangle -> RoundRect(outline.rect)
    is Outline.Generic -> RoundRect(outline.path.getBounds())
  }
  // The shadow is not drawn under the element itself
  clipPath(Path().apply { addOutline(outline) }, ClipOp.Difference) {
    val glow = box.moved(Offset(0f, offsetY))
    if (glow.isRound()) drawDiscGlow(Offset(glow.left + glow.width / 2, glow.top + glow.height / 2), glow.width / 2, sigma, color)
    else drawRoundRectGlow(glow, sigma, color)
  }
}

/** CSS "box-shadow: 0 0 [blur] [color]" of a disc of [radius] px around [centre], also under the disc. */
fun DrawScope.drawSimpleGoDiscGlow(centre: Offset, radius: Float, blur: Float, color: Color) {
  if (blur > 0f && color.alpha > 0f && radius > 0f) drawDiscGlow(centre, radius, blur / 2f, color)
}

/**
 * CSS "box-shadow: 0 0 [blur] [color]" of the union of a disc and a pill that grows out of it: the disc of
 * [radius] px around [centre], the pill [height] px high on the same line, its round end at [end] px, to the
 * right. Not drawn under the [union] itself. The two blurred shapes joined as 1 - (1 - a)(1 - b), which is
 * the blurred corner where two straight edges meet. Only the pill's end is a picture, the same one for every
 * length and moved in whole pixels, so nothing is computed while it grows.
 */
fun DrawScope.drawSimpleGoOpenedGlow(centre: Offset, radius: Float, height: Float, end: Float, blur: Float, color: Color, union: Path) {
  val sigma = blur / 2f
  if (sigma <= 0f || color.alpha <= 0f) return
  val reach = GLOW_REACH * sigma
  val top = centre.y - height / 2f
  val oy = floor(top)
  val right = end.roundToInt().toFloat()
  // A pill long enough that its left end does not reach the picture of its right one
  val long = ceil(2f * (height + 2f * reach)) + 8f
  val pill = RoundRect(0f, top - oy, long, top - oy + height, CornerRadius(height / 2f))
  val patches = GlowCache.corners(pill, sigma).filter { it.x > long / 2f }
  val full = Rect(centre.x - radius - reach, centre.y - radius - reach, right + reach, centre.y + radius + reach)
  clipPath(union, ClipOp.Difference) {
    drawContext.canvas.saveLayer(full, Paint())
    drawDiscGlow(centre, radius, sigma, Color.White)
    val from = right - long + (patches.minOfOrNull { it.x } ?: long)
    if (from > centre.x) {
      val vertical = rampStops(top, top + height, sigma) { y -> edgeProfile(top, top + height, sigma, y) }
      drawRect(
        Brush.verticalGradient(*vertical.withColor(Color.White), startY = top - reach, endY = top + height + reach),
        Offset(centre.x, top - reach), Size(from - centre.x, height + 2 * reach)
      )
    }
    for (p in patches) drawImage(p.image, topLeft = Offset(right - long + p.x, oy + p.y))
    drawRect(color, full.topLeft, full.size, blendMode = BlendMode.SrcIn)
    drawContext.canvas.restore()
  }
}

/** The glow ends at 3 standard deviations, where it is below 1/700 of its colour. */
private const val GLOW_REACH = 3f
private const val DISC_STOPS = 64
private const val RAMP_STOPS = 48

private fun RoundRect.moved(o: Offset): RoundRect =
  RoundRect(left + o.x, top + o.y, right + o.x, bottom + o.y, topLeftCornerRadius, topRightCornerRadius, bottomRightCornerRadius, bottomLeftCornerRadius)

private fun RoundRect.isRound(): Boolean {
  val r = width / 2
  return abs(width - height) < 0.5f &&
    min(min(topLeftCornerRadius.x, topLeftCornerRadius.y), min(topRightCornerRadius.x, topRightCornerRadius.y)) >= r - 0.5f &&
    min(min(bottomLeftCornerRadius.x, bottomLeftCornerRadius.y), min(bottomRightCornerRadius.x, bottomRightCornerRadius.y)) >= r - 0.5f
}

/** The blurred disc of radius [r] around [c]: a radial gradient of its exact profile, drawn by the GPU. */
private fun DrawScope.drawDiscGlow(c: Offset, r: Float, sigma: Float, color: Color) {
  val reach = GLOW_REACH * sigma
  val outer = r + reach
  val profile = GlowCache.disc(r, sigma)
  val stops = Array(DISC_STOPS + 2) { i ->
    if (i == 0) 0f to color.copy(alpha = color.alpha * profile[0])
    else (r + reach * (i - 1) / DISC_STOPS) / outer to color.copy(alpha = color.alpha * profile[i - 1])
  }
  drawCircle(Brush.radialGradient(*stops, center = c, radius = outer), radius = outer, center = c)
}

/**
 * The blurred rounded rectangle: the blurred rectangle (the product of its two blurred edges, exact) by
 * the GPU, and near each round corner, where the blurred cut-out of the corner is taken off, a picture of
 * the exact value at every device pixel, drawn 1:1 in its place.
 */
private fun DrawScope.drawRoundRectGlow(rr: RoundRect, sigma: Float, color: Color) {
  val reach = GLOW_REACH * sigma
  val ox = floor(rr.left)
  val oy = floor(rr.top)
  val patches = GlowCache.corners(rr.moved(Offset(-ox, -oy)), sigma)
  val full = Rect(rr.left - reach, rr.top - reach, rr.right + reach, rr.bottom + reach)
  val white = Color.White
  // The rectangle, outside the corner pictures
  drawContext.canvas.saveLayer(full, Paint())
  val holes = Path().apply { for (p in patches) addRect(Rect(Offset(ox + p.x, oy + p.y), Size(p.w.toFloat(), p.h.toFloat()))) }
  clipPath(holes, ClipOp.Difference) {
    val vertical = rampStops(rr.top, rr.bottom, sigma) { y -> edgeProfile(rr.top, rr.bottom, sigma, y) }
    val horizontal = rampStops(rr.left, rr.right, sigma) { x -> edgeProfile(rr.left, rr.right, sigma, x) }
    drawRect(Brush.verticalGradient(*vertical.withColor(white), startY = full.top, endY = full.bottom), full.topLeft, full.size)
    drawRect(Brush.horizontalGradient(*horizontal.withColor(white), startX = full.left, endX = full.right), full.topLeft, full.size, blendMode = BlendMode.DstIn)
    drawRect(color, full.topLeft, full.size, blendMode = BlendMode.SrcIn)
  }
  drawContext.canvas.restore()
  // The corners
  val tint = ColorFilter.tint(color, BlendMode.SrcIn)
  for (p in patches) drawImage(p.image, topLeft = Offset(ox + p.x, oy + p.y), colorFilter = tint)
}

/** The gradient stops (position 0 to 1 over [a] - reach .. [b] + reach) of a blurred edge pair. */
private fun rampStops(a: Float, b: Float, sigma: Float, f: (Float) -> Float): List<Pair<Float, Float>> {
  val reach = GLOW_REACH * sigma
  val start = a - reach
  val len = b - a + 2 * reach
  val xs = ArrayList<Float>()
  if (b - a <= 2 * reach) {
    for (i in 0..2 * RAMP_STOPS) xs.add(start + len * i / (2 * RAMP_STOPS))
  } else {
    for (i in 0..RAMP_STOPS) xs.add(a - reach + 2 * reach * i / RAMP_STOPS)
    for (i in 0..RAMP_STOPS) xs.add(b - reach + 2 * reach * i / RAMP_STOPS)
  }
  return xs.map { x -> (x - start) / len to f(x) }
}

private fun List<Pair<Float, Float>>.withColor(c: Color): Array<Pair<Float, Color>> =
  Array(size) { i -> this[i].first to c.copy(alpha = this[i].second.coerceIn(0f, 1f)) }

/** How much of the band [a]..[b] covers [x] once blurred with [sigma]. */
internal fun edgeProfile(a: Float, b: Float, sigma: Float, x: Float): Float =
  (normalCdf((b - x) / sigma) - normalCdf((a - x) / sigma)).toFloat()

/**
 * One corner's cut-out: between the edge and the round corner, from [y0] to [y1], sampled at the heights [ys]
 * with the weights [ws] (the corner's angle in equal steps, so that the sharp end of the round edge at the
 * straight one is followed).
 */
private class CornerCut(val y0: Float, val y1: Float, val ys: FloatArray, val xa: FloatArray, val xb: FloatArray, val ws: FloatArray) {
  fun zone(reach: Float, left: Boolean, rr: RoundRect, rx: Float): Rect =
    if (left) Rect(rr.left - reach, y0 - reach, rr.left + rx + reach, y1 + reach)
    else Rect(rr.right - rx - reach, y0 - reach, rr.right + reach, y1 + reach)
}

/** The four corners' cut-outs of [rr] (those with a radius). */
private fun cornerCuts(rr: RoundRect, sigma: Float): List<Pair<CornerCut, Rect>> {
  val reach = GLOW_REACH * sigma
  val out = ArrayList<Pair<CornerCut, Rect>>()
  fun add(rx: Float, ry: Float, left: Boolean, top: Boolean) {
    if (rx <= 0f || ry <= 0f) return
    // The angle a from the straight edge (0) to the end of the round one (90 degrees): the height
    // ry (1 - cos a) from the straight edge, the round edge rx (1 - sin a) in from the side
    val k = ceil(1.5708f * ry / (sigma / 3f)).toInt().coerceIn(6, 160)
    val y0 = if (top) rr.top else rr.bottom - ry
    val step = 1.5707964f / k
    val ys = FloatArray(k)
    val xa = FloatArray(k)
    val xb = FloatArray(k)
    val ws = FloatArray(k)
    for (i in 0 until k) {
      val a = (i + 0.5f) * step
      val h = ry * (1f - cos(a))
      ys[i] = if (top) rr.top + h else rr.bottom - h
      ws[i] = ry * sin(a) * step
      val inset = rx * (1f - sin(a))
      if (left) { xa[i] = rr.left; xb[i] = rr.left + inset } else { xa[i] = rr.right - inset; xb[i] = rr.right }
    }
    val cut = CornerCut(y0, y0 + ry, ys, xa, xb, ws)
    out.add(cut to cut.zone(reach, left, rr, rx))
  }
  add(rr.topLeftCornerRadius.x, rr.topLeftCornerRadius.y, left = true, top = true)
  add(rr.topRightCornerRadius.x, rr.topRightCornerRadius.y, left = false, top = true)
  add(rr.bottomLeftCornerRadius.x, rr.bottomLeftCornerRadius.y, left = true, top = false)
  add(rr.bottomRightCornerRadius.x, rr.bottomRightCornerRadius.y, left = false, top = false)
  return out
}

/** The blurred rounded rectangle [rr] at ([x], [y]), 0 to 1: the blurred rectangle less the blurred corner cut-outs. */
internal fun blurredRoundRectAt(rr: RoundRect, sigma: Float, x: Float, y: Float): Float {
  var v = edgeProfile(rr.left, rr.right, sigma, x) * edgeProfile(rr.top, rr.bottom, sigma, y)
  for ((cut, _) in cornerCuts(rr, sigma)) {
    var c = 0.0
    for (k in cut.ys.indices) c += gauss(y - cut.ys[k], sigma) * cut.ws[k] * (normalCdf((cut.xb[k] - x) / sigma) - normalCdf((cut.xa[k] - x) / sigma))
    v -= c.toFloat()
  }
  return v.coerceIn(0f, 1f)
}

/** A picture of the exact glow near the corners, [x], [y] its place in px relative to the shape's whole-pixel origin. */
private class GlowPatch(val image: ImageBitmap, val x: Float, val y: Float, val w: Int, val h: Int)

/** The corner pictures of [rr] (its origin within its first pixel): the corner zones on whole pixels, joined where they overlap. */
private fun cornerPatches(rr: RoundRect, sigma: Float): List<GlowPatch> {
  val cuts = cornerCuts(rr, sigma)
  if (cuts.isEmpty()) return emptyList()
  // The zones on whole pixels, overlapping ones joined
  val zones = cuts.map { (_, z) -> Rect(floor(z.left), floor(z.top), ceil(z.right), ceil(z.bottom)) }.toMutableList()
  var joined = true
  while (joined) {
    joined = false
    loop@ for (i in zones.indices) for (j in i + 1 until zones.size) {
      if (zones[i].overlaps(zones[j])) {
        val u = Rect(min(zones[i].left, zones[j].left), min(zones[i].top, zones[j].top), max(zones[i].right, zones[j].right), max(zones[i].bottom, zones[j].bottom))
        zones.removeAt(j)
        zones[i] = u
        joined = true
        break@loop
      }
    }
  }
  return zones.map { z ->
    val w = z.width.roundToInt()
    val h = z.height.roundToInt()
    val rx = FloatArray(w) { i -> edgeProfile(rr.left, rr.right, sigma, z.left + i + 0.5f) }
    val ry = FloatArray(h) { j -> edgeProfile(rr.top, rr.bottom, sigma, z.top + j + 0.5f) }
    val v = FloatArray(w * h)
    for (j in 0 until h) for (i in 0 until w) v[j * w + i] = rx[i] * ry[j]
    for ((cut, zone) in cuts) {
      if (!zone.overlaps(z)) continue
      val k = cut.ys.size
      val a = Array(k) { n -> FloatArray(w) { i -> val x = z.left + i + 0.5f; (normalCdf((cut.xb[n] - x) / sigma) - normalCdf((cut.xa[n] - x) / sigma)).toFloat() } }
      val g = Array(k) { n -> FloatArray(h) { j -> (gauss(z.top + j + 0.5f - cut.ys[n], sigma) * cut.ws[n]).toFloat() } }
      for (j in 0 until h) {
        val row = j * w
        for (n in 0 until k) {
          val gj = g[n][j]
          if (gj < 1e-7f) continue
          val an = a[n]
          for (i in 0 until w) v[row + i] -= gj * an[i]
        }
      }
    }
    GlowPatch(argbImageBitmap(w, h, alphaPixels(v)), z.left, z.top, w, h)
  }
}

/** White pixels with [alpha] (0 to 1) as their alpha. */
private fun alphaPixels(alpha: FloatArray): IntArray = IntArray(alpha.size) { i ->
  val a = (alpha[i].coerceIn(0f, 1f) * 255f).roundToInt()
  (a shl 24) or 0xFFFFFF
}

/**
 * How much of a disc of radius [r] covers a point [distance] outside its edge once blurred with a Gaussian
 * of [sigma], 0 to 1: the integral over the disc of the 2D Gaussian, in polar form with the modified Bessel
 * function I0 (scaled, so that nothing overflows). Any unit, the same for all three.
 */
internal fun blurredDiscCoverage(r: Float, sigma: Float, distance: Float): Float {
  val s2 = sigma.toDouble() * sigma
  val p = r.toDouble() + distance
  val n = 96
  var sum = 0.0
  for (k in 0 until n) {
    val rho = r * (k + 0.5) / n
    sum += rho / s2 * exp(-(p - rho) * (p - rho) / (2 * s2)) * besselI0Scaled(p * rho / s2)
  }
  return (sum * r / n).toFloat().coerceIn(0f, 1f)
}

/** I0(x) e^-x for x >= 0 (Abramowitz and Stegun 9.8.1 and 9.8.2, error below 2e-7). */
private fun besselI0Scaled(x: Double): Double =
  if (x < 3.75) {
    val y = (x / 3.75) * (x / 3.75)
    (1.0 + y * (3.5156229 + y * (3.0899424 + y * (1.2067492 + y * (0.2659732 + y * (0.0360768 + y * 0.0045813)))))) * exp(-x)
  } else {
    val y = 3.75 / x
    (0.39894228 + y * (0.01328592 + y * (0.00225319 + y * (-0.00157565 + y * (0.00916281 + y * (-0.02057706 + y * (0.02635537 + y * (-0.01647633 + y * 0.00392377)))))))) / sqrt(x)
  }

private fun gauss(t: Float, sigma: Float): Double = exp(-(t.toDouble() * t) / (2.0 * sigma * sigma)) / (sigma * 2.5066282746310002)

private fun normalCdf(z: Float): Double = 0.5 * (1.0 + erf(z / 1.4142135623730951))

// Abramowitz and Stegun 7.1.26, error below 1.5e-7
private fun erf(x: Double): Double {
  val t = 1.0 / (1.0 + 0.3275911 * abs(x))
  val y = 1.0 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x)
  return if (x >= 0) y else -y
}

/**
 * CSS "drop-shadow(0 0 [sigma] [color])" of what [draw] draws at this scope's size: rasterised at the
 * device's resolution, its alpha blurred there with a Gaussian of standard deviation [sigma] (px), drawn
 * 1:1 under it. [key] names the drawing (with this size it is kept for the next frames).
 */
fun DrawScope.drawShapeGlow(key: Any, sigma: Float, color: Color, draw: DrawScope.() -> Unit) {
  if (sigma <= 0f || color.alpha <= 0f || size.width <= 0f || size.height <= 0f) return
  val glow = GlowCache.shape(key, size, sigma, this, draw)
  drawImage(glow.image, topLeft = Offset(-glow.margin.toFloat(), -glow.margin.toFloat()), colorFilter = ColorFilter.tint(color, BlendMode.SrcIn))
}

private class ShapeGlow(val image: ImageBitmap, val margin: Int)

/** The alpha of [w] x [h] pixels blurred with a Gaussian of [sigma] px, an exact kernel of 3 sigma each side, in two passes. */
internal fun gaussianBlurAlpha(src: FloatArray, w: Int, h: Int, sigma: Float): FloatArray {
  val r = ceil(GLOW_REACH * sigma).toInt()
  val kernel = FloatArray(2 * r + 1) { i -> exp(-((i - r) * (i - r)) / (2f * sigma * sigma)) }
  val total = kernel.sum()
  for (i in kernel.indices) kernel[i] /= total
  val across = FloatArray(w * h)
  for (y in 0 until h) for (x in 0 until w) {
    var acc = 0f
    val lo = max(-r, -x)
    val hi = min(r, w - 1 - x)
    for (i in lo..hi) acc += src[y * w + x + i] * kernel[i + r]
    across[y * w + x] = acc
  }
  val out = FloatArray(w * h)
  for (y in 0 until h) for (x in 0 until w) {
    var acc = 0f
    val lo = max(-r, -y)
    val hi = min(r, h - 1 - y)
    for (i in lo..hi) acc += across[(y + i) * w + x] * kernel[i + r]
    out[y * w + x] = acc
  }
  return out
}

/** The glows computed, kept for the next frames (the last ones drawn). */
private object GlowCache {
  private const val MAX = 64
  private val discs = object : LinkedHashMap<Long, FloatArray>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, FloatArray>?) = size > MAX
  }
  private val rects = object : LinkedHashMap<List<Int>, List<GlowPatch>>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<Int>, List<GlowPatch>>?) = size > MAX
  }
  private val shapes = object : LinkedHashMap<List<Any>, ShapeGlow>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<Any>, ShapeGlow>?) = size > MAX
  }

  private fun q(v: Float): Int = (v * 64f).roundToInt()

  /** The disc's coverage at the distances reach * i / DISC_STOPS from its edge; the last one 0. */
  fun disc(r: Float, sigma: Float): FloatArray {
    val key = q(r).toLong() * 1_000_003L + q(sigma)
    return discs.getOrPut(key) {
      FloatArray(DISC_STOPS + 1) { i -> if (i == DISC_STOPS) 0f else blurredDiscCoverage(r, sigma, GLOW_REACH * sigma * i / DISC_STOPS) }
    }
  }

  /** The corner pictures of [rr], whose origin lies within its first pixel. */
  fun corners(rr: RoundRect, sigma: Float): List<GlowPatch> {
    val key = listOf(
      q(rr.left), q(rr.top), q(rr.width), q(rr.height), q(sigma),
      q(rr.topLeftCornerRadius.x), q(rr.topLeftCornerRadius.y), q(rr.topRightCornerRadius.x), q(rr.topRightCornerRadius.y),
      q(rr.bottomLeftCornerRadius.x), q(rr.bottomLeftCornerRadius.y), q(rr.bottomRightCornerRadius.x), q(rr.bottomRightCornerRadius.y),
    )
    return rects.getOrPut(key) { cornerPatches(rr, sigma) }
  }

  fun shape(key: Any, size: Size, sigma: Float, scope: DrawScope, draw: DrawScope.() -> Unit): ShapeGlow {
    val k = listOf(key, q(size.width), q(size.height), q(sigma), q(scope.density))
    return shapes.getOrPut(k) {
      val m = ceil(GLOW_REACH * sigma).toInt()
      val w = ceil(size.width).toInt() + 2 * m
      val h = ceil(size.height).toInt() + 2 * m
      val picture = ImageBitmap(w, h)
      val canvas = androidx.compose.ui.graphics.Canvas(picture)
      canvas.translate(m.toFloat(), m.toFloat())
      CanvasDrawScope().draw(Density(scope.density, scope.fontScale), scope.layoutDirection, canvas, size, draw)
      val pixels = IntArray(w * h)
      picture.readPixels(pixels, 0, 0, w, h)
      val alpha = FloatArray(w * h) { i -> (pixels[i] ushr 24) / 255f }
      ShapeGlow(argbImageBitmap(w, h, alphaPixels(gaussianBlurAlpha(alpha, w, h, sigma))), m)
    }
  }
}

/**
 * A line icon in [color] with the design's glow, CSS "drop-shadow(0 0 [sigma] [glow])", at the device's
 * resolution ([drawShapeGlow]).
 */
@Composable
fun SimpleGoGlowIcon(icon: SimpleGoIcon, size: Dp, color: Color, glow: Color, sigma: Dp, modifier: Modifier = Modifier) {
  val paths = remember(icon) { icon.paths.map { PathParser().parsePathString(it).toPath() } }
  Canvas(modifier.size(size)) {
    val s = this.size.width / icon.viewport
    val stroke = Stroke(icon.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val drawIcon: DrawScope.(Color) -> Unit = { c ->
      scale(s, s, pivot = Offset.Zero) {
        paths.forEachIndexed { i, p ->
          if (icon.filled.contains(i)) drawPath(p, c)
          drawPath(p, c, style = stroke)
        }
      }
    }
    drawShapeGlow(icon, sigma.toPx(), glow) { drawIcon(Color.White) }
    drawIcon(color)
  }
}
