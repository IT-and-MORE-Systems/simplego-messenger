package chat.simplex.common.simplego.keyboard

import kotlin.math.abs

/**
 * The gestures on one letter key (handover 6.1, 15.4), from a touch trace in dp and milliseconds:
 * tap the letter; slide up the capital; slide down the grey character; hold the accent row; slide up
 * and hold still the capitals of the accent row. Pure: the keyboard feeds it the finger's samples and
 * the time ([tick]), and draws what it reports.
 */
class KbPress(
  val key: KbKey,
  private val t0: Long,
  private val x0: Float,
  private val y0: Float,
  private val language: KbLanguage,
) {
  enum class Phase {
    /** Down, nothing recognised yet: a tap so far. */
    PRESSED,
    /** A slide up: the capital. */
    UP,
    /** A slide down: the grey character. */
    DOWN,
    /** The accent row in lower case (hold). */
    ROW,
    /** The accent row in capitals (slide up and hold). */
    ROW_CAPS,
  }

  /** What one sample changed, for the drawing. */
  enum class Change { NONE, TURN_UP, TURN_DOWN, ROW_SHOWN, SELECTION, NEW_KEY }

  var phase = Phase.PRESSED
    private set

  /** The cell chosen in the accent row. */
  var selection = 0
    private set

  /** The cells of the row while it is shown. */
  var cells: List<String> = emptyList()
    private set

  private var lastX = x0
  private var lastY = y0
  private var stillX = x0
  private var stillY = y0
  private var stillSince = t0
  private var rowAnchorX = 0f
  private var following = false
  private var centres: List<Float> = emptyList()

  private val accents: KbAccentSet? = if (key.isLetter) KbAccents.of(key.text) else null

  /**
   * The geometry of the row once the keyboard has placed it: the centres of its cells in the same
   * coordinates as the samples. Until then the selection stays where it was set.
   */
  fun placeRow(cellCentres: List<Float>) {
    centres = cellCentres
    if (!following && preset() == null && centres.isNotEmpty()) selection = KbAccentRowGeometry.cellAt(lastX, centres)
  }

  private fun preset(): Int? = if (phase == Phase.ROW || phase == Phase.ROW_CAPS) KbAccents.preset(key.text, language) else null

  /** A sample of the finger at [t]. */
  fun move(t: Long, x: Float, y: Float): Change {
    val step = kotlin.math.hypot(x - lastX, y - lastY)
    lastX = x
    lastY = y
    if (kotlin.math.hypot(x - stillX, y - stillY) >= SgKeyboardValues.STILL_DP) {
      stillX = x
      stillY = y
      stillSince = t
    }
    when (phase) {
      Phase.PRESSED -> {
        // Fast typing on one finger trace: a long step is the next key
        if (step > SgKeyboardValues.NEW_KEY_STEP_DP) return Change.NEW_KEY
        val dx = x - x0
        val dy = y - y0
        if (t - t0 <= SgKeyboardValues.SLIDE_MS && abs(dy) >= SgKeyboardValues.SLIDE_DP && abs(dy) > abs(dx)) {
          if (dy < 0 && key.isLetter) {
            phase = Phase.UP
            return Change.TURN_UP
          }
          if (key.second != null) {
            phase = Phase.DOWN
            return Change.TURN_DOWN
          }
        }
        return tick(t)
      }
      Phase.ROW, Phase.ROW_CAPS -> {
        if (!following && abs(x - rowAnchorX) >= SgKeyboardValues.ROW_FOLLOW_DP) following = true
        if (following && centres.isNotEmpty()) {
          val s = KbAccentRowGeometry.cellAt(x, centres)
          if (s != selection) {
            selection = s
            return Change.SELECTION
          }
        }
        return Change.NONE
      }
      else -> return tick(t)
    }
  }

  /** The time passes without a sample: holds are recognised here. */
  fun tick(t: Long): Change {
    val still = t - stillSince
    when (phase) {
      Phase.PRESSED -> if (t - t0 >= SgKeyboardValues.HOLD_MS && still >= SgKeyboardValues.HOLD_MS && accents != null) return showRow(Phase.ROW)
      Phase.UP -> if (still >= SgKeyboardValues.SLIDE_UP_HOLD_MS && accents != null) return showRow(Phase.ROW_CAPS)
      else -> {}
    }
    return Change.NONE
  }

  private fun showRow(p: Phase): Change {
    phase = p
    cells = KbAccents.cells(key.text, p == Phase.ROW_CAPS) ?: emptyList()
    rowAnchorX = lastX
    following = false
    selection = preset() ?: 0
    return Change.ROW_SHOWN
  }

  /** The milliseconds until [tick] may recognise something, or null if nothing is pending. */
  fun nextTick(t: Long): Long? = when {
    accents == null -> null
    phase == Phase.PRESSED -> (maxOf(t0, stillSince) + SgKeyboardValues.HOLD_MS - t).coerceAtLeast(0)
    phase == Phase.UP -> (stillSince + SgKeyboardValues.SLIDE_UP_HOLD_MS - t).coerceAtLeast(0)
    else -> null
  }

  /** What lifting the finger types, before Shift is applied to a plain tap ([Result.shiftable]). */
  fun release(): Result = when (phase) {
    Phase.PRESSED -> Result(key.text, shiftable = true)
    Phase.UP -> Result(KbAccents.capital(key.text), shiftable = false)
    Phase.DOWN -> Result(key.second ?: key.text, shiftable = false)
    Phase.ROW, Phase.ROW_CAPS -> Result(cells.getOrNull(selection) ?: key.text, shiftable = phase == Phase.ROW)
  }

  data class Result(val text: String, val shiftable: Boolean)
}

/** The space bar moves the cursor one character per 12 dp (15.4). */
class KbSpaceDrag(private val x0: Float) {
  private var applied = 0

  /** True once the cursor has moved: lifting types no space. */
  var moved = false
    private set

  /** The steps to move now (negative: left) for the finger at [x]. */
  fun stepsAt(x: Float): Int {
    val total = ((x - x0) / SgKeyboardValues.SPACE_STEP_DP).toInt()
    val d = total - applied
    applied = total
    if (d != 0) moved = true
    return d
  }
}

/** Sliding left from Delete deletes words: the first after 16 dp, one more per 36 dp (15.4). Never undone. */
class KbDeleteDrag(private val x0: Float) {
  private var applied = 0

  var moved = false
    private set

  /** The words to delete now for the finger at [x]. */
  fun wordsAt(x: Float): Int {
    val total = words(x0 - x)
    val d = (total - applied).coerceAtLeast(0)
    applied = maxOf(applied, total)
    if (d > 0) moved = true
    return d
  }

  companion object {
    fun words(leftDp: Float): Int =
      if (leftDp < SgKeyboardValues.DELETE_FIRST_DP) 0 else 1 + ((leftDp - SgKeyboardValues.DELETE_FIRST_DP) / SgKeyboardValues.DELETE_NEXT_DP).toInt()
  }
}
