package chat.simplex.common.simplego.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Template release 5: the times and curves of everything that slides on Android. Nothing that slides crosses the
 * favourites bar or lies over other content; the line at the bar's right edge is the edge where content disappears
 * and comes out. Every place reads its values from here. The desktop build keeps its own.
 *
 * The contact fold keeps its own times ([chat.simplex.common.simplego.fold.SG_FOLD_OPEN_MS]) on the common curve,
 * and pulling GO sideways keeps its own spring.
 */
object SgSlide {
  /** A page comes, and goes back. */
  const val PAGE_IN_MS = 760
  const val PAGE_OUT_MS = 680
  val Curve = CubicBezierEasing(0.45f, 0.05f, 0.15f, 1f)

  /** Content goes into the favourites bar, and comes out of it. */
  const val INTO_BAR_MS = 420
  val IntoBar = CubicBezierEasing(0.7f, 0f, 0.8f, 0.35f)
  const val OUT_OF_BAR_MS = 640
  val OutOfBar = CubicBezierEasing(0.2f, 0.65f, 0.3f, 1f)

  /** A page starts to come this long after the bar has started to go: with the section row out, and when it opens first. */
  const val PAGE_AFTER_BAR_MS = 360
  const val PAGE_AFTER_BAR_ROW_MS = 460
  /** The row counts as out from this share of its height. */
  const val ROW_OUT_SHARE = 0.6f

  /** The bar comes back this far into a page's way out, and takes [OUT_OF_BAR_MS]. */
  const val BAR_BACK_AT = 0.74f

  /** The contents of a page: each one this long, this much from row to row. */
  const val CONTENT_MS = 680
  const val CONTENT_ROW_MS = 70

  /** The spring of the section row, critically damped. */
  const val SECTION_ROW_STIFFNESS = 120f
  /** The spring of the sides of the Dock. */
  const val DOCK_SIDE_STIFFNESS = 150f
  const val DOCK_SIDE_DAMPING = 0.94f

  /** An opening conversation: list and bar give way to the left by this share of the screen and keep this much light. */
  const val CONVERSATION_SHIFT = 0.3f
  const val CONVERSATION_BRIGHTNESS = 0.55f

  /** The title fades out in this share of the content's way in, and in in this share of its way out. */
  const val TITLE_OUT_SHARE = 0.8f
  const val TITLE_IN_SHARE = 0.7f

  /** The least share of a time that a movement takes which was turned round early. */
  const val TURN_LEAST = 0.35f

  /** A movement of [distance] (1 is the whole way) that takes [ms] for the whole way. */
  fun share(ms: Int, distance: Float): Int = (ms * abs(distance).coerceIn(TURN_LEAST, 1f)).roundToInt()

  /** The way into the bar for content that is [at] on it: 0 fully out, 1 inside. */
  fun intoBarMs(at: Float): Int = share(INTO_BAR_MS, 1f - at)

  /** How long the page waits for the bar: by how far the section row is out (1 = fully), less the more the bar is away. */
  fun pageWaitMs(rowOut: Float, barAway: Float): Int =
    ((if (rowOut < ROW_OUT_SHARE) PAGE_AFTER_BAR_ROW_MS else PAGE_AFTER_BAR_MS) * (1f - barAway.coerceIn(0f, 1f))).roundToInt()

  /** When the bar starts to come back on a page's way out; [shown] is how far the page was out, 0 to 1. */
  fun barBackDelayMs(shown: Float): Int = (PAGE_OUT_MS * BAR_BACK_AT * shown.coerceIn(0f, 1f)).roundToInt()
}

/** One part of a movement: to [to] in [ms], after [delayMs], on [easing]. */
data class SgStep(val to: Float, val ms: Int, val delayMs: Int = 0, val easing: Easing = LinearEasing)

/** The two parts of a level-2 page coming or going: the bar (1 is away) and the page (1 is down). */
data class SgPagePlan(val bar: SgStep, val page: SgStep)

/**
 * A level-2 page comes or goes. [rowOut] is how far the section row is out (1 = fully), [bar] how far the bar is
 * away and [page] how far the page is down, both 0 to 1. First the bar goes into the left edge, then the page comes
 * down from under the section row; back, the page leaves first and then the bar comes back.
 */
fun sgPagePlan(opening: Boolean, rowOut: Float, bar: Float, page: Float): SgPagePlan =
  if (opening) SgPagePlan(
    bar = SgStep(1f, SgSlide.share(SgSlide.INTO_BAR_MS, 1f - bar), 0, SgSlide.IntoBar),
    page = SgStep(1f, SgSlide.share(SgSlide.PAGE_IN_MS, 1f - page), SgSlide.pageWaitMs(rowOut, bar), SgSlide.Curve),
  ) else SgPagePlan(
    bar = SgStep(0f, SgSlide.share(SgSlide.OUT_OF_BAR_MS, bar), SgSlide.barBackDelayMs(page), SgSlide.OutOfBar),
    // A page that has not come yet has no way to go
    page = SgStep(0f, if (page <= 0f) 0 else SgSlide.share(SgSlide.PAGE_OUT_MS, page), 0, SgSlide.Curve),
  )
