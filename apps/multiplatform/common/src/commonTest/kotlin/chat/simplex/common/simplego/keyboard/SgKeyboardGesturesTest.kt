package chat.simplex.common.simplego.keyboard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** B33: the gestures of one key, from touch traces (dp, ms), with the values of handover 15.4. */
class SgKeyboardGesturesTest {
  private val a = KbKey(KbKind.CHAR, "a", second = "@")
  private val q = KbKey(KbKind.CHAR, "q", second = "1")
  private val s = KbKey(KbKind.CHAR, "s", second = "#")
  private val e = KbKey(KbKind.CHAR, "e", second = "3")
  private val w = KbKey(KbKind.CHAR, "w", second = "2")
  private val one = KbKey(KbKind.CHAR, "1")

  private fun press(key: KbKey, lang: KbLanguage = KbLanguage.EN) = KbPress(key, 1000L, 100f, 100f, lang)

  @Test
  fun aTapTypesTheLetterAndTakesShift() {
    val p = press(q)
    assertEquals(KbPress.Change.NONE, p.move(1050, 102f, 101f))
    assertEquals(KbPress.Result("q", shiftable = true), p.release())
  }

  @Test
  fun aSlideUpOf18DpWithin250MsIsTheCapital() {
    val p = press(q)
    assertEquals(KbPress.Change.NONE, p.move(1100, 101f, 83f))
    assertEquals(KbPress.Change.TURN_UP, p.move(1200, 102f, 82f))
    assertEquals(KbPress.Phase.UP, p.phase)
    assertEquals(KbPress.Result("Q", shiftable = false), p.release())
  }

  @Test
  fun aSlideDownIsTheGreyCharacter() {
    val p = press(a)
    assertEquals(KbPress.Change.TURN_DOWN, p.move(1150, 100f, 119f))
    assertEquals(KbPress.Result("@", shiftable = false), p.release())
  }

  @Test
  fun aSlideAfter250MsIsNoSlide() {
    val p = press(q)
    p.move(1100, 100f, 95f)
    assertEquals(KbPress.Change.NONE, p.move(1251, 100f, 80f))
    assertEquals(KbPress.Phase.PRESSED, p.phase)
    assertEquals("q", p.release().text)
  }

  @Test
  fun aSlideMustBeMainlyVertical() {
    val p = press(q)
    assertEquals(KbPress.Change.NONE, p.move(1100, 125f, 80f))
    assertEquals(KbPress.Phase.PRESSED, p.phase)
  }

  @Test
  fun aSlideOnADigitKeyTypesTheDigit() {
    val p = press(one)
    assertEquals(KbPress.Change.NONE, p.move(1100, 100f, 70f))
    assertEquals("1", p.release().text)
  }

  @Test
  fun holding350MsStillShowsTheAccentRow() {
    val p = press(e)
    assertEquals(KbPress.Change.NONE, p.tick(1349))
    assertEquals(KbPress.Change.ROW_SHOWN, p.tick(1350))
    assertEquals(KbPress.Phase.ROW, p.phase)
    assertEquals(listOf("\u00E8", "\u00E9", "\u00EA", "\u00EB", "\u0113", "\u0117", "\u0119"), p.cells)
  }

  @Test
  fun aKeyWithoutAccentsTypesItsLetterAfterAHold() {
    val p = press(q)
    assertNull(p.nextTick(1000))
    assertEquals(KbPress.Change.NONE, p.tick(2000))
    assertEquals("q", p.release().text)
  }

  @Test
  fun movingRestartsTheHold() {
    val p = press(e)
    p.move(1200, 111f, 100f)
    assertEquals(KbPress.Change.NONE, p.tick(1400))
    assertEquals(KbPress.Change.ROW_SHOWN, p.tick(1550))
  }

  @Test
  fun aSlideUpHeld200MsStillShowsTheCapitals() {
    val p = press(a)
    assertEquals(KbPress.Change.TURN_UP, p.move(1100, 100f, 80f))
    assertEquals(KbPress.Change.NONE, p.tick(1299))
    assertEquals(KbPress.Change.ROW_SHOWN, p.tick(1300))
    assertEquals(KbPress.Phase.ROW_CAPS, p.phase)
    assertEquals(KbAccents.cells("a", true), p.cells)
    // English: the cell under the finger
    p.placeRow(KbAccentRowGeometry.cellCentres(8, 0f))
    assertEquals(KbAccentRowGeometry.cellAt(100f, KbAccentRowGeometry.cellCentres(8, 0f)), p.selection)
    assertFalse(p.release().shiftable)
  }

  @Test
  fun theRowsChoiceFollowsTheFingerAfter6Dp() {
    val p = press(e)
    p.tick(1400)
    val centres = KbAccentRowGeometry.cellCentres(7, 30f)
    p.placeRow(centres)
    val start = p.selection
    // 5 dp: not yet
    assertEquals(KbPress.Change.NONE, p.move(1450, 95f, 100f))
    assertEquals(start, p.selection)
    // far to the left: the first cell
    assertEquals(KbPress.Change.SELECTION, p.move(1500, 20f, 100f))
    assertEquals(0, p.selection)
    assertEquals("\u00E8", p.release().text)
  }

  @Test
  fun germanMarksItsDefaults() {
    for ((k, expected) in listOf("a" to "\u00E4", "o" to "\u00F6", "u" to "\u00FC", "s" to "\u00DF")) {
      val p = press(KbKey(KbKind.CHAR, k), KbLanguage.DE)
      p.tick(1400)
      p.placeRow(KbAccentRowGeometry.cellCentres(p.cells.size, 0f))
      assertEquals(expected, p.cells[p.selection], k)
    }
    // e has no German default: the cell under the finger
    val p = press(e, KbLanguage.DE)
    p.tick(1400)
    val centres = KbAccentRowGeometry.cellCentres(7, 90f)
    p.placeRow(centres)
    assertEquals(KbAccentRowGeometry.cellAt(100f, centres), p.selection)
  }

  @Test
  fun englishMarksNoDefault() {
    val p = press(a, KbLanguage.EN)
    p.tick(1400)
    val centres = KbAccentRowGeometry.cellCentres(8, 200f)
    p.placeRow(centres)
    assertEquals(0, p.selection)
    assertEquals("\u00E0", p.release().text)
  }

  @Test
  fun sharpSStaysSharpSInCapitals() {
    assertEquals("\u00DF", KbAccents.cells("s", true)!![0])
    assertEquals("\u00DF", KbAccents.capital("\u00DF"))
    assertEquals("\u00DF", KbAccents.umlaut("S"))
    val p = press(s, KbLanguage.DE)
    p.move(1100, 100f, 80f)
    p.tick(1300)
    p.placeRow(KbAccentRowGeometry.cellCentres(3, 0f))
    assertEquals("\u00DF", p.release().text)
  }

  @Test
  fun aStepLongerThan40DpIsANewKey() {
    val p = press(q)
    assertEquals(KbPress.Change.NONE, p.move(1030, 139f, 100f))
    assertEquals(KbPress.Change.NEW_KEY, p.move(1040, 180f, 100f))
    val r = press(w)
    assertEquals(KbPress.Change.NONE, r.move(1030, 140f, 100f))
  }

  @Test
  fun theNextTickIsTheHoldTime() {
    val p = press(e)
    assertEquals(350L, p.nextTick(1000))
    p.move(1100, 100f, 80f)
    assertEquals(200L, p.nextTick(1100))
  }

  @Test
  fun theSpaceBarMovesOneCharacterPer12Dp() {
    val d = KbSpaceDrag(100f)
    assertEquals(0, d.stepsAt(111f))
    assertFalse(d.moved)
    assertEquals(1, d.stepsAt(112f))
    assertEquals(2, d.stepsAt(136f))
    assertEquals(-3, d.stepsAt(100f))
    assertEquals(-1, d.stepsAt(88f))
    assertTrue(d.moved)
  }

  @Test
  fun deleteDeletesTheFirstWordAfter16DpThenOnePer36Dp() {
    assertEquals(0, KbDeleteDrag.words(15.9f))
    assertEquals(1, KbDeleteDrag.words(16f))
    assertEquals(1, KbDeleteDrag.words(51.9f))
    assertEquals(2, KbDeleteDrag.words(52f))
    assertEquals(3, KbDeleteDrag.words(88f))
    val d = KbDeleteDrag(300f)
    assertEquals(0, d.wordsAt(290f))
    assertEquals(1, d.wordsAt(280f))
    assertEquals(1, d.wordsAt(240f))
    // Back to the right undoes nothing
    assertEquals(0, d.wordsAt(299f))
    assertEquals(0, d.wordsAt(250f))
    assertEquals(1, d.wordsAt(210f))
  }

  @Test
  fun theValuesAreTheOnesOfTheHandover() {
    assertEquals(18f, SgKeyboardValues.SLIDE_DP)
    assertEquals(250L, SgKeyboardValues.SLIDE_MS)
    assertEquals(350L, SgKeyboardValues.HOLD_MS)
    assertEquals(200L, SgKeyboardValues.SLIDE_UP_HOLD_MS)
    assertEquals(6f, SgKeyboardValues.ROW_FOLLOW_DP)
    assertEquals(12f, SgKeyboardValues.SPACE_STEP_DP)
    assertEquals(300L, SgKeyboardValues.CAPS_LOCK_MS)
    assertEquals(400L, SgKeyboardValues.DOUBLE_SPACE_MS)
    assertEquals(40f, SgKeyboardValues.NEW_KEY_STEP_DP)
    assertEquals(52f, SgKeyboardValues.KEY_HEIGHT)
    assertEquals(48f, SgKeyboardValues.KEY_HEIGHT_CONVERSATION)
  }
}
