package chat.simplex.common.simplego.text

/**
 * The four steps of the text size (template release 2, section 3). [code] is the step in the root's sealed
 * record; 0 there means that the user has not chosen one.
 */
enum class SgTextStep(val code: Int) {
  SMALL(1), NORMAL(2), LARGE(3), EXTRA_LARGE(4);

  /** The two steps with the row of the large sizes: the name has the first line, the time the second. */
  val large: Boolean get() = this == LARGE || this == EXTRA_LARGE

  /** What every text outside the table is multiplied by: the step's name size over the one of Normal. */
  val factor: Float get() = SgTextSize.LIST_NAME.at(this) / SgTextSize.LIST_NAME.at(NORMAL)

  companion object {
    /** The step the user chose, or null for "not chosen" and for a code this build does not know. */
    fun byCode(code: Int): SgTextStep? = entries.firstOrNull { it.code == code }

    /**
     * The step in force (Sascha, 2026-12-22): the user's own choice once there is one; until then it follows
     * Android's font size [systemFontScale], up to 1.0 Normal, below 1.3 Large, from 1.3 Extra large. Small is
     * never taken by itself.
     */
    fun inForce(chosen: SgTextStep?, systemFontScale: Float): SgTextStep = when {
      chosen != null -> chosen
      systemFontScale <= 1f -> NORMAL
      systemFontScale < 1.3f -> LARGE
      else -> EXTRA_LARGE
    }
  }
}

/**
 * The table "Phone, Android, in u" of template release 2, section 3: the one place these sizes stand. What the
 * preview derives from a size of the table is in [SgDerivedSize].
 */
enum class SgTextSize(private val small: Float, private val normal: Float, private val large: Float, private val extraLarge: Float) {
  LIST_NAME(16f, 19f, 22f, 25f),
  PREVIEW(14f, 17f, 19f, 22f),
  TIME(12f, 14f, 16f, 18f),
  ROW_HEIGHT(64f, 76f, 88f, 100f),
  PORTRAIT(38f, 46f, 52f, 58f),
  /** For the bubbles of B39; until then the message text follows the step's factor. */
  MESSAGE(15f, 18f, 21f, 24f),
  /** For the bubbles of B39, as [MESSAGE]. */
  BUBBLE_INFO(11f, 13f, 15f, 16f),
  HEADER_TITLE(24f, 25f, 27f, 29f),
  CONNECTION(12f, 13f, 14f, 15f),
  TILE_LABEL(13f, 14f, 15f, 16f),
  CELL_NAME(15f, 17f, 19f, 20f),
  CELL_STATUS(12f, 13f, 15f, 16f),
  /** One line below an open contact (release 3). */
  FOLD_LINE(46f, 50f, 54f, 58f);

  fun at(step: SgTextStep): Float = when (step) {
    SgTextStep.SMALL -> small
    SgTextStep.NORMAL -> normal
    SgTextStep.LARGE -> large
    SgTextStep.EXTRA_LARGE -> extraLarge
  }
}

/** The sizes the preview of release 2 derives from the table, in u. */
object SgDerivedSize {
  /** The unread badge of a row: its height and least width. */
  fun badge(step: SgTextStep): Float = SgTextSize.TIME.at(step) + 9f

  fun badgeText(step: SgTextStep): Float = maxOf(12f, SgTextSize.TIME.at(step) - 1f)

  /** The number of members after the name of a group. */
  fun memberCount(step: SgTextStep): Float = maxOf(11f, SgTextSize.TIME.at(step) - 2f)

  /** The second line at the right of the header ("End-to-end encrypted"). */
  fun encryptionLine(step: SgTextStep): Float = SgTextSize.CONNECTION.at(step) - 1f

  /** The technical line of a cell. */
  fun cellTechnical(step: SgTextStep): Float = SgTextSize.CELL_STATUS.at(step) - 1f

  /** The labels of the actions row. */
  fun action(step: SgTextStep): Float = SgTextSize.CELL_STATUS.at(step) + 2f
}

/**
 * Where the parts of one row stand, in u from the row's top left (the preview's rules for ".crow" and, since
 * release 3, ".fo"). A "right" is a distance from the row's right edge.
 */
class SgRowLayout(private val step: SgTextStep) {
  val height: Float = SgTextSize.ROW_HEIGHT.at(step)
  val portrait: Float = SgTextSize.PORTRAIT.at(step)
  private val name = SgTextSize.LIST_NAME.at(step)
  private val middle = height / 2

  val portraitTop: Float = (height - portrait) / 2
  val textLeft: Float = PORTRAIT_LEFT + portrait + 14f
  val nameTop: Float = middle - name * NAME_LINE
  val previewTop: Float = middle + 1f

  /** Beside the name; with the large steps on the second line. */
  val timeTop: Float = if (step.large) middle + 3f else middle - name * 1.2f

  /**
   * The arrow that folds a contact open: with the small steps under the time, centred on the preview line; with
   * the large steps at the end of the name's line, centred on it, the time stays on the second one.
   */
  val arrowTop: Float =
    (if (step.large) middle - name * NAME_LINE / 2 else middle + 1f + SgTextSize.PREVIEW.at(step) * PREVIEW_LINE / 2) - ARROW / 2

  /** The time stands at the end of the name's line with the small steps, at the end of the second one with the large. */
  val timeOnSecondLine: Boolean = step.large

  /** Where the name's line ends: before the time, or with the large steps before the [arrow] if there is one. */
  fun nameRight(arrow: Boolean): Float = if (step.large && arrow) ARROW_RIGHT + ARROW + NAME_GAP else RIGHT

  /** What keeps the preview clear of the time with the large steps, and of the [arrow] with the small ones. */
  fun previewRight(arrow: Boolean): Float = when {
    step.large -> SgTextSize.TIME.at(step) * 5f + 14f
    arrow -> ARROW_CLEAR
    else -> RIGHT
  }

  companion object {
    const val PORTRAIT_LEFT = 8f
    const val RIGHT = 9f
    /** The arrow of a row: its size, its distance from the row's right edge and its tap area at that edge. */
    const val ARROW = 22f
    const val ARROW_RIGHT = 8f
    const val ARROW_AREA = 56f
    /** With the small steps the preview ends this far before the row's right edge, clear of the arrow. */
    const val ARROW_CLEAR = 44f
    /** Between the name and the badge of the new messages behind it. */
    const val BADGE_GAP = 9f
    /** Between the name and what stands at the end of its line. */
    const val NAME_GAP = 6f
    const val NAME_LINE = 1.32f
    const val PREVIEW_LINE = 1.35f
    const val TIME_LINE = 1.4f
  }
}

/** A name is not cut: it steps its own size down until it fits, to [LEAST] of it. Only below that it ends with three dots. */
object SgFit {
  const val LEAST = 0.75f

  /** One step, as a part of the full size: half a pixel of the preview's 25. */
  private const val STEP = 0.02f

  /** The largest size from [size] down to its [LEAST] at which the text [fits]; the least one if it fits at none. */
  fun size(size: Float, fits: (Float) -> Boolean): Float {
    var k = 1f
    while (k > LEAST) {
      if (fits(size * k)) return size * k
      k -= STEP
    }
    return size * LEAST
  }
}
