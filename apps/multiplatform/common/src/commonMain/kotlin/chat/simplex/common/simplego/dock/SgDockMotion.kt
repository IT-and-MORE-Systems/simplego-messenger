package chat.simplex.common.simplego.dock

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Every value of the Dock's look and motion (Phone handover 16.1 to 16.5), in one place. Sizes are in u of
 * the design system (request 183): 1 u is the screen's width / 480, so a Phone pixel is 1 u and the screen
 * is 480 u wide; the travel is 480 - 50 = 430 u, a tile (480 - 64) / 4 = 104 u. Times in ms, speeds in u/s.
 * The help pages (16.5) are full screens and stay in dp.
 */
object DockValues {
  // Geometry (16.1, 16.4)
  /** The design system's unit (request 183): 1 u is the screen's width / 480, measured at runtime. */
  const val SCREEN_UNITS = 480f
  /** GO: 72 u, 16 u below the Dock's top line and 16 u above the screen's edge, so that it sits in the Dock's exact vertical centre (ui.dock, Sascha 12:28). */
  const val GO_SIZE = 72f
  const val GO_ABOVE = 16f
  const val GO_BELOW = 16f
  /** The Dock from the screen's bottom edge: 16 + 72 + 16 = 104 u. */
  const val DOCK_HEIGHT = GO_ABOVE + GO_SIZE + GO_BELOW
  /**
   * The Dock's centre line, 52 u from its top and from the screen's edge: GO, the word GO, the chevrons, both
   * handles and their icons share it.
   */
  const val GO_LINE = GO_ABOVE + GO_SIZE / 2f
  /** GO's rim and the globe in GO (46 u, 13 u from the rim on every side). */
  const val GO_RIM = 2.5f
  const val GLOBE_SIZE = 46f
  /** GO's glow at rest, the token glow-go: "0 0 18 at 0.35" in u. */
  const val GO_GLOW = 18f
  const val GO_GLOW_ALPHA = 0.35f
  const val HANDLE_BOX = 76f
  const val HANDLE_VISIBLE = 50f
  const val HANDLE_HEIGHT = 52f
  const val HANDLE_TOP = GO_LINE - HANDLE_HEIGHT / 2f
  const val HANDLE_RADIUS = 26f
  const val HANDLE_TOUCH_EXTRA = 8f
  const val HANDLE_BORDER = 2f
  const val HANDLE_GLOW = 14f
  const val HANDLE_GLOW_ALPHA = 0.28f
  const val ICON_BOX = 24f
  /** The icon's centre from the left edge of the right handle's box at rest; the left handle mirrored. */
  const val ICON_REST_RIGHT = 29.7f
  const val ICON_REST_LEFT = 46.3f
  const val ICON_OFF_ALPHA = 0.38f
  const val CLOSE_WIDTH = 64f
  const val CLOSE_X_SIZE = 24f
  const val CLOSE_X_STROKE = 2.4f
  const val TILE_HEIGHT = DOCK_HEIGHT
  const val TILE_RING = 50f
  const val TILE_RING_BORDER = 2f
  const val TILE_RING_GLOW = 12f
  const val TILE_RING_GLOW_ALPHA = 0.28f
  const val TILE_CHOSEN_GLOW = 18f
  const val TILE_CHOSEN_GLOW_ALPHA = 0.55f
  const val TILE_LABEL_GAP = 7f
  const val TILE_LABEL_SIZE = 13f
  const val TILE_LABEL_LINE = 16f
  const val TILE_DIVIDER_INSET = 18f

  // The slide (16.3)
  const val P_MAX = 1.08f
  const val RUBBER_EXPONENT = 0.7f
  const val VELOCITY_OLD = 0.8f
  const val VELOCITY_NEW = 0.2f
  const val REST_MS = 90L
  const val PROJECT_S = 0.16f
  const val SPRING_STIFFNESS = 260f
  const val SPRING_DAMPING_RATIO = 0.86f
  const val SPRING_REST_DISTANCE = 0.3f
  const val SPRING_REST_SPEED = 8f
  const val SPRING_SUBSTEPS = 4
  const val SPRING_MAX_FRAME_S = 0.032f
  const val PARALLAX = 0.3f
  const val MIDDLE_FADE_END = 0.45f
  const val HIDDEN_BELOW = 0.01f
  const val MORPH_START = 0.55f
  const val ICON_MOVE_END = 0.22f
  const val ICON_FADE_START = 0.7f
  const val TILE_START = 0.18f
  const val TILE_STEP = 0.1f
  const val TILE_SPAN = 0.42f
  const val TILE_SHIFT = 28f
  const val TILE_SCALE_FROM = 0.9f

  // Behaviour (16.2, 16.5)
  const val TAP_SLOP = 4f
  const val SLIDE_IN_MS = 520
  const val HELP_HOLD_MS = 2000L
  const val HELP_SLIDE_MS = 450
  const val HELP_DOTS_MS = 250

  // Help pages (16.5)
  const val HELP_HEAD = 76f
  const val HELP_CLOSE = 60f
  const val HELP_RING = 96f
  const val HELP_ICON_SCALE = 1.7f
  const val HELP_DOTS_ROW = 64f

  fun travel(screenWidth: Float): Float = screenWidth - HANDLE_VISIBLE

  fun tileWidth(screenWidth: Float): Float = (screenWidth - CLOSE_WIDTH) / 4f
}

/** The math of the slide (16.3); everything follows from the offset: > 0 the left side open, < 0 the right side. */
object DockSlide {
  fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

  /** The smoothstep of the device: t*t*(3-2t) with t = clamp((v-a)/(b-a)). */
  fun smooth(a: Float, b: Float, v: Float): Float {
    val t = clamp01((v - a) / (b - a))
    return t * t * (3f - 2f * t)
  }

  /** How far a side is open, 0 to [DockValues.P_MAX]. */
  fun progress(off: Float, travel: Float): Float = (abs(off) / travel).coerceIn(0f, DockValues.P_MAX)

  /** The progress of [side] alone (the other side's progress is 0). */
  fun progress(off: Float, travel: Float, side: DockSide): Float =
    if ((side == DockSide.RIGHT && off < 0f) || (side == DockSide.LEFT && off > 0f)) progress(off, travel) else 0f

  /** The finger 1:1 between [lo] and [hi], beyond them the rubber band end + sign * |over|^0.7. */
  fun rubberBand(v: Float, lo: Float, hi: Float): Float = when {
    v < lo -> lo - (lo - v).pow(DockValues.RUBBER_EXPONENT)
    v > hi -> hi + (v - hi).pow(DockValues.RUBBER_EXPONENT)
    else -> v
  }

  /** The range a drag of [side] moves in: the right side towards negative offsets, the left towards positive. */
  fun range(side: DockSide, travel: Float): Pair<Float, Float> = if (side == DockSide.RIGHT) -travel to 0f else 0f to travel

  /** The open offset of [side]. */
  fun openOffset(side: DockSide, travel: Float): Float = if (side == DockSide.RIGHT) -travel else travel

  /**
   * Where a released drag of [side] goes: open if the position projected 0.16 s ahead, |off + speed * 0.16|,
   * is more than half the travel, else closed.
   */
  fun releaseTarget(off: Float, velocity: Float, travel: Float, side: DockSide): Float {
    val projected = abs(off + velocity * DockValues.PROJECT_S)
    return if (projected > travel * 0.5f) openOffset(side, travel) else 0f
  }

  /** The middle layer (GO and the chevrons) and the side that is not open: their opacity. */
  fun middleAlpha(p: Float): Float = 1f - smooth(0f, DockValues.MIDDLE_FADE_END, p)
}

/**
 * The finger's speed (dp/s), smoothed 0.8 old, 0.2 new; a finger that rested more than 90 ms before the
 * release has the speed 0. [move] takes each move with its time in ms.
 */
class DockVelocity {
  var speed = 0f
    private set
  private var lastAt: Long? = null

  fun reset(now: Long) {
    speed = 0f
    lastAt = now
  }

  fun move(dx: Float, now: Long) {
    val last = lastAt
    lastAt = now
    if (last == null) return
    val dt = max(1L, now - last)
    speed = DockValues.VELOCITY_OLD * speed + DockValues.VELOCITY_NEW * (dx / (dt / 1000f))
  }

  /** The speed for the release at [now]. */
  fun atRelease(now: Long): Float {
    val last = lastAt ?: return 0f
    return if (now - last > DockValues.REST_MS) 0f else speed
  }
}

/**
 * The spring of the release: stiffness 260, damping ratio 0.86, starting with the finger's speed; it rests
 * when within 0.3 dp of the target and slower than 8 dp/s. Integrated as on the device, in four steps per
 * frame, a frame counting at most 32 ms.
 */
class DockSpring(var position: Float, var velocity: Float, var target: Float) {
  private val damping = 2f * DockValues.SPRING_DAMPING_RATIO * sqrt(DockValues.SPRING_STIFFNESS)

  val atRest: Boolean
    get() = abs(position - target) < DockValues.SPRING_REST_DISTANCE && abs(velocity) < DockValues.SPRING_REST_SPEED

  /** One frame of [dtS] seconds; true once at rest (then exactly at the target). */
  fun step(dtS: Float): Boolean {
    val dt = min(DockValues.SPRING_MAX_FRAME_S, max(0f, dtS))
    val h = dt / DockValues.SPRING_SUBSTEPS
    repeat(DockValues.SPRING_SUBSTEPS) {
      velocity += (-DockValues.SPRING_STIFFNESS * (position - target) - damping * velocity) * h
      position += velocity * h
    }
    if (atRest) {
      position = target
      velocity = 0f
      return true
    }
    return false
  }
}

/** The shape of a handle at progress [p] (16.3), in dp within the Dock; x relative to the handle's own box. */
data class DockHandleShape(
  val width: Float,
  val top: Float,
  val height: Float,
  val radius: Float,
  /** The pill (rest look) and the closing surface: their opacity. */
  val pillAlpha: Float,
  val closeAlpha: Float,
  /** The icon's centre from the box's left edge, and its opacity. */
  val iconX: Float,
  val iconAlpha: Float,
  /** The red X in the middle of the closing surface: its opacity. */
  val crossAlpha: Float,
) {
  companion object {
    fun at(p: Float, side: DockSide): DockHandleShape {
      val q = min(p, 1f)
      val m = DockSlide.smooth(DockValues.MORPH_START, 1f, q)
      val w = DockValues.HANDLE_BOX + (DockValues.CLOSE_WIDTH - DockValues.HANDLE_BOX) * m
      val c = DockSlide.smooth(0f, DockValues.ICON_MOVE_END, q)
      val restX = if (side == DockSide.RIGHT) DockValues.ICON_REST_RIGHT else DockValues.ICON_REST_LEFT
      val xo = DockSlide.smooth(DockValues.ICON_FADE_START, 1f, q)
      return DockHandleShape(
        width = w,
        top = DockValues.HANDLE_TOP * (1f - m),
        height = DockValues.HANDLE_HEIGHT + (DockValues.DOCK_HEIGHT - DockValues.HANDLE_HEIGHT) * m,
        radius = DockValues.HANDLE_RADIUS * (1f - m),
        pillAlpha = 1f - m,
        closeAlpha = m,
        iconX = restX + (w / 2f - restX) * c,
        iconAlpha = 1f - xo,
        crossAlpha = xo,
      )
    }
  }
}

/** A tile while its side opens (16.3): the tile next to the handle (k = 0) comes first. */
data class DockTileState(val alpha: Float, val shift: Float, val scale: Float) {
  companion object {
    /** [outward] is +1 for the right side (the tiles come from the right), -1 for the left. */
    fun at(p: Float, k: Int, outward: Float): DockTileState {
      val t = DockSlide.clamp01((p - DockValues.TILE_START - DockValues.TILE_STEP * k) / DockValues.TILE_SPAN)
      val e = 1f - (1f - t).pow(3)
      return DockTileState(e, (1f - e) * DockValues.TILE_SHIFT * sign(outward), DockValues.TILE_SCALE_FROM + (1f - DockValues.TILE_SCALE_FROM) * e)
    }
  }
}
