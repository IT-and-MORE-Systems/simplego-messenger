package chat.simplex.common.simplego.dock

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * GO opens sideways (template release 1, section 11): GO keeps its place, and an extension grows out of the
 * circle towards the side the finger goes. The math alone, in u ([DockValues.SCREEN_UNITS]); a travel is
 * signed, > 0 to the right. The finger's way less the [DEAD_ZONE] is the travel.
 */
object GoOpening {
  /** The first 6 u only decide the direction and count as zero. */
  const val DEAD_ZONE = 6f
  /** Past this travel GO is armed: releasing opens the scanner or the link. */
  const val ARMED_AT = 70f
  const val GROWTH = 1.25f
  /** Beyond [ARMED_AT] the travel counts as a rubber band, 70 + (travel - 70)^0.6. */
  const val RUBBER_EXPONENT = 0.6f
  /** The extension: at most 104 u beyond the circle's rim, 32 u high inside the rim, its end round. */
  const val MAX_LENGTH = 104f
  const val HEIGHT = 32f
  /** Below this nothing of the extension is drawn. */
  const val MIN_LENGTH = 0.5f

  /** The word fades in between 70 and 92 u of the extension; it sits 6 u short of the extension's length. */
  const val LABEL_FADE_START = 70f
  const val LABEL_FADE_END = 92f
  const val LABEL_SHORTER = 6f
  const val LABEL_OVERLAP = 2f
  const val LABEL_SIZE = 14f
  const val LABEL_GAP = 6f
  const val LABEL_ICON = 16f

  /** The handle on the opening side slides out 60 u, at 100 u of travel; its chevrons are gone after 36 u. */
  const val HANDLE_OUT = 60f
  const val HANDLE_TRAVEL = 100f
  const val CHEVRON_FADE = 36f

  /** The glow past the threshold, "0 0 10 at 0.5"; before it is GO's own. */
  const val ARMED_GLOW = 10f
  const val ARMED_GLOW_ALPHA = 0.5f

  const val SPRING_STIFFNESS = 320f
  const val SPRING_DAMPING_RATIO = 0.72f
  const val SPRING_REST_DISTANCE = 0.5f
  const val SPRING_REST_SPEED = 10f

  /** The travel of a finger that went [dx]: zero within the dead zone, then continuous. */
  fun travel(dx: Float): Float = when {
    dx > DEAD_ZONE -> dx - DEAD_ZONE
    dx < -DEAD_ZONE -> dx + DEAD_ZONE
    else -> 0f
  }

  /** How far the extension reaches beyond the circle's rim. */
  fun length(travel: Float): Float {
    val a = abs(travel)
    val d = if (a <= ARMED_AT) a else ARMED_AT + (a - ARMED_AT).pow(RUBBER_EXPONENT)
    return min(d * GROWTH, MAX_LENGTH)
  }

  fun armed(travel: Float): Boolean = abs(travel) > ARMED_AT

  /** The opacity of the word and its icon at an extension of [length]: never shown cut. */
  fun labelAlpha(length: Float): Float = ((length - LABEL_FADE_START) / (LABEL_FADE_END - LABEL_FADE_START)).coerceIn(0f, 1f)

  /** The width the word is centred in. */
  fun labelWidth(length: Float): Float = max(0f, length - LABEL_SHORTER)

  /** The size a word of [natural] u is drawn at, so that it is never cut: 1, or less if it is wider than the visible extension. */
  fun labelScale(natural: Float, length: Float): Float =
    if (natural <= 0f) 1f else min(1f, labelWidth(length) / natural)

  /** How far the handle of the [right] (or left) side has slid out past the screen's edge, signed. */
  fun handleShift(travel: Float, right: Boolean): Float {
    if (travel == 0f || (travel > 0f) != right) return 0f
    val q = min(1f, abs(travel) / HANDLE_TRAVEL)
    return if (right) HANDLE_OUT * q else -HANDLE_OUT * q
  }

  /** The opacity of the chevrons on the [right] (or left) side. */
  fun chevronAlpha(travel: Float, right: Boolean): Float =
    if (travel == 0f || (travel > 0f) != right) 1f else max(0f, 1f - abs(travel) / CHEVRON_FADE)
}

/**
 * The spring back of GO's opening: stiffness 320, damping ratio 0.72, from the travel at the release without
 * speed. It never passes the circle: at zero it stops there. Four steps per frame, a frame at most 32 ms.
 */
class GoOpeningSpring(from: Float) {
  private val positive = from > 0f
  private val damping = 2f * GoOpening.SPRING_DAMPING_RATIO * sqrt(GoOpening.SPRING_STIFFNESS)

  var travel = from
    private set
  private var velocity = 0f

  /** One frame of [dtS] seconds; true once GO is closed (then the travel is exactly 0). */
  fun step(dtS: Float): Boolean {
    val h = dtS.coerceIn(0f, DockValues.SPRING_MAX_FRAME_S) / DockValues.SPRING_SUBSTEPS
    repeat(DockValues.SPRING_SUBSTEPS) {
      velocity += (-GoOpening.SPRING_STIFFNESS * travel - damping * velocity) * h
      travel += velocity * h
      if (if (positive) travel <= 0f else travel >= 0f) {
        travel = 0f
        return true
      }
    }
    if (abs(travel) < GoOpening.SPRING_REST_DISTANCE && abs(velocity) < GoOpening.SPRING_REST_SPEED) {
      travel = 0f
      return true
    }
    return false
  }
}
