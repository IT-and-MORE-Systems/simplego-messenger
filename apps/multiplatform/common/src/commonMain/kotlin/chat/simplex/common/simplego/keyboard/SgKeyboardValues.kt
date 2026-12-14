package chat.simplex.common.simplego.keyboard

/**
 * B33: every value of the own keyboard in one place, as the Phone has them (handover 15.1 to 15.5).
 * Phone pixels are dp 1:1 (B33 section 3); times are milliseconds. Tune here, nowhere else.
 */
object SgKeyboardValues {
  // Sizes (15.1)
  /** Key height on normal pages. */
  const val KEY_HEIGHT = 52f
  /** Key height in a conversation. */
  const val KEY_HEIGHT_CONVERSATION = 48f
  /** The gap between keys and between rows. */
  const val GAP = 6f
  const val RADIUS = 10f
  /** The keyboard's margin at the left, the right and the top. */
  const val MARGIN = 6f
  /** Below the bottom row, above the navigation area. */
  const val BOTTOM_MARGIN = 8f
  /** The key text. */
  const val KEY_TEXT = 22f
  /** The text of the special keys (Shift, 123, space, the action key). */
  const val SPECIAL_TEXT = 15f
  /** Pressed key colour. */
  const val PRESSED = 0xFF3A3A40
  /** The action key while it cannot act. */
  const val ACTION_DISABLED_ALPHA = 0.4f

  // The grey second character (15.2)
  const val SECOND_TEXT = 12f
  const val SECOND_LINE = 14f
  const val SECOND_TOP = 4f
  const val SECOND_COLOR = 0xFF8A8A92
  /** The letter sits this far below the key's centre when the key has a second character. */
  const val LETTER_BELOW_CENTRE = 6f

  // The accent row (15.3)
  const val ROW_CELL_WIDTH = 44f
  const val ROW_CELL_HEIGHT = 52f
  const val ROW_GAP = 2f
  const val ROW_PADDING = 4f
  const val ROW_RADIUS = 14f
  const val ROW_BACKGROUND = 0xFF2E2E33
  const val ROW_EDGE = 6f
  const val ROW_ABOVE_KEY = 2f
  const val ROW_TEXT = 22f
  const val ROW_RISE = 8f
  const val ROW_MAX_CELLS = 8

  // Thresholds (15.4)
  /** A slide: this much vertical travel ... */
  const val SLIDE_DP = 18f
  /** ... within this time of the press, mainly vertical. */
  const val SLIDE_MS = 250L
  /** Held still this long: the accent row. */
  const val HOLD_MS = 350L
  /** "Still" for a hold: less movement than this. */
  const val STILL_DP = 10f
  /** A slide up held still this long (less than [STILL_DP]): the capitals of the accent row. */
  const val SLIDE_UP_HOLD_MS = 200L
  /** The row's choice follows the finger once it moved this far. */
  const val ROW_FOLLOW_DP = 6f
  /** The space bar moves the cursor one character per this distance. */
  const val SPACE_STEP_DP = 12f
  /** Word delete: the first word after this distance to the left of Delete ... */
  const val DELETE_FIRST_DP = 16f
  /** ... one more word per this distance. */
  const val DELETE_NEXT_DP = 36f
  /** Shift twice within this time: caps lock. */
  const val CAPS_LOCK_MS = 300L
  /** Space twice (by taps) within this time: ". ". */
  const val DOUBLE_SPACE_MS = 400L
  /** One finger step longer than this: a new key. */
  const val NEW_KEY_STEP_DP = 40f

  // The turn (15.5)
  /** The perspective of the turn: this times the key's height. */
  const val TURN_PERSPECTIVE = 2.4f
  /** The new face moves this far up (slide up) or down (slide down). */
  const val TURN_OFFSET_DP = 6f
  /** The item spring (150 / 0.86) ... */
  const val TURN_STIFFNESS = 150f
  const val TURN_DAMPING = 0.86f
  /** ... run at this speed. */
  const val TURN_SPEED = 2.5f
  /** The turn counts as done at this time; the key may turn back. */
  const val TURN_DONE_MS = 120L
  /** The face's shadow: 0 7px 12px rgba(0,0,0,.5). */
  const val TURN_SHADOW_Y = 7f
  const val TURN_SHADOW_BLUR = 12f
  const val TURN_SHADOW_ALPHA = 0.5f
  /** The light face and its text. */
  const val TURN_FACE = 0xFFF2F2F2
  const val TURN_FACE_TEXT = 0xFF0A0A0B

  // Motion (handover 9.1)
  /** The keyboard slides up and down with the page push: 560 ms, cubic-bezier(.32,.72,0,1), scaled to its height. */
  const val SLIDE_IN_MS = 560
  val SLIDE_EASING = floatArrayOf(0.32f, 0.72f, 0f, 1f)

  // The emoji palette (handover 5.2)
  const val EMOJI_COLUMNS = 8
  const val EMOJI_TAB = 44f
  const val EMOJI_TAB_ICON = 26f
  const val EMOJI_RECENT_MAX = 32
}
