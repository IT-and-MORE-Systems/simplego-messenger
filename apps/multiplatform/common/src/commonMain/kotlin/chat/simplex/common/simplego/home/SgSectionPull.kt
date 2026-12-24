package chat.simplex.common.simplego.home

import chat.simplex.common.simplego.motion.SgSlide
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The section row under the header bar (template release 1, sections 4 and 5): how far it is out, in u, and how
 * it moves. The header is pulled or tapped; past its ends the row gives way like rubber; let go, it runs to the
 * nearer end with the spring 120 / 1.0 ([SgSlide]). No platform types: the screen gives the finger's way and the time.
 */
object SgSectionPull {
  /** The height of the section row: fully out. */
  const val HEIGHT = 104f

  /** Below this way of the finger a touch of the header is a tap. */
  const val SLOP = 4f

  /** The content behind the open row darkens to this. */
  const val DIM = 0.5f

  private const val STIFFNESS = SgSlide.SECTION_ROW_STIFFNESS
  private const val RUBBER = 0.7f

  /** How far ahead the speed of the finger is looked at when it lets go, s. */
  private const val PROJECT = 0.16f

  /** The row's place for the finger's way [dy] from where the row was at [from]. */
  fun drag(from: Float, dy: Float): Float {
    val n = from + dy
    return when {
      n < 0f -> -(-n).pow(RUBBER)
      n > HEIGHT -> HEIGHT + (n - HEIGHT).pow(RUBBER)
      else -> n
    }
  }

  /** Where the row goes when the finger lets go at [at] with [velocity] u/s. */
  fun target(at: Float, velocity: Float): Float = if (at + velocity * PROJECT > HEIGHT / 2) HEIGHT else 0f

  /** Where a tap on the header sends the row. */
  fun toggled(at: Float): Float = if (at > HEIGHT / 2) 0f else HEIGHT

  /** How open the row is, 0 to 1: the dim of the content and the turn of the chevron follow it. */
  fun progress(at: Float): Float = (at / HEIGHT).coerceIn(0f, 1f)

  /** The spring that brings the row to [target]. */
  class Spring(var at: Float, var velocity: Float, val target: Float) {
    /** One step of [dt] s; true when the row rests at its target. */
    fun step(dt: Float): Boolean {
      var left = dt.coerceIn(0f, 0.064f)
      while (left > 0f) {
        val h = minOf(left, 0.004f)
        velocity += (-STIFFNESS * (at - target) - 2 * sqrt(STIFFNESS) * velocity) * h
        at += velocity * h
        left -= h
      }
      if (abs(at - target) < 0.3f && abs(velocity) < 5f) {
        at = target
        velocity = 0f
        return true
      }
      return false
    }
  }
}
