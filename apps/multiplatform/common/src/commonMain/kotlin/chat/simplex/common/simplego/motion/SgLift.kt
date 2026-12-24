package chat.simplex.common.simplego.motion

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * What can lie on the screen above the Dock, from the top of the strip to its bottom: the content (list, bar,
 * section row, pages), GO's menu, and the security centre or the settings below it.
 */
enum class SgLayer(val depth: Int) {
  CONTENT(0),
  MENU(1),
  SECURITY(2),
  SETTINGS(2),
}

/**
 * The content, GO's menu and the boards as one strip (template release 5): the content moves up and away while
 * the board comes up directly below it, one edge, no gap and no overlap; back the same way. The strip holds only
 * what is on the way, so that from the menu to Settings the menu goes up and Settings follows, and from Settings
 * back to the list the list comes down on its own. [camera] is the strip's position in screen heights: the layer at
 * index [camera] is the one on screen.
 *
 * The screen animates [camera] to [index] of [target] and calls [arrived]. It keeps this in its composition, so that
 * a lock leaves nothing behind.
 */
@Stable
class SgLift(initial: SgLayer) {
  var strip by mutableStateOf(listOf(initial))
    private set

  var target by mutableStateOf(initial)
    private set

  var camera by mutableFloatStateOf(0f)

  fun index(layer: SgLayer): Int = strip.indexOf(layer)

  /** Nothing moves. */
  val resting: Boolean get() = camera == index(target).toFloat()

  fun go(to: SgLayer) {
    if (to == target) return
    if (to !in strip) {
      val at = strip.indexOfFirst { it.depth > to.depth }.let { if (it < 0) strip.size else it }
      strip = strip.toMutableList().apply { add(at, to) }
      // What is put above the screen does not move it
      if (at <= camera) camera += 1f
    }
    target = to
  }

  /** The way is over: only the layer on screen is left. */
  fun arrived() {
    strip = listOf(target)
    camera = 0f
  }

  /**
   * How far [layer] lies below the screen, in screen heights; above it the number is negative. A layer that is not
   * on the way is out of sight above or below, by its depth.
   */
  fun offset(layer: SgLayer): Float {
    val i = index(layer)
    if (i < 0) return if (layer.depth < strip.first().depth) -1f else 1f
    return i - camera
  }

  /** The time of the way ahead: a page comes in 760 ms and goes in 680, a turned-round one for what is left. */
  fun durationMs(): Int {
    val distance = index(target) - camera
    return SgSlide.share(if (distance > 0) SgSlide.PAGE_IN_MS else SgSlide.PAGE_OUT_MS, abs(distance))
  }
}
