package chat.simplex.common.simplego.keyboard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** B33: Shift, caps lock, double space, the sentence start, deleting, the layouts and Recent. */
class SgKeyboardEditingTest {
  @Test
  fun shiftTwiceWithin300MsIsCapsLock() {
    val s = KbShift()
    s.tap(1000)
    assertEquals(KbShift.State.ONCE, s.state)
    s.tap(1300)
    assertEquals(KbShift.State.LOCKED, s.state)
    s.used()
    assertEquals(KbShift.State.LOCKED, s.state)
    s.tap(2000)
    assertEquals(KbShift.State.OFF, s.state)
  }

  @Test
  fun shiftTwiceSlowerIsOnAndOff() {
    val s = KbShift()
    s.tap(1000)
    s.tap(1301)
    assertEquals(KbShift.State.OFF, s.state)
    s.tap(2000)
    assertEquals(KbShift.State.ONCE, s.state)
    s.used()
    assertEquals(KbShift.State.OFF, s.state)
  }

  @Test
  fun theSentenceStartGivesOneCapital() {
    val s = KbShift()
    s.follow(KbEditing.sentenceStart(""))
    assertTrue(s.capitals)
    assertTrue(s.automatic)
    s.used()
    s.follow(KbEditing.sentenceStart("K"))
    assertFalse(s.capitals)
    // A tap on an automatic capital turns it off
    s.follow(true)
    s.tap(5000)
    assertFalse(s.capitals)
    // Caps lock is not touched by the text
    s.tap(5100)
    assertEquals(KbShift.State.LOCKED, s.state)
    s.follow(false)
    assertEquals(KbShift.State.LOCKED, s.state)
  }

  @Test
  fun sentenceStarts() {
    assertTrue(KbEditing.sentenceStart(""))
    assertTrue(KbEditing.sentenceStart("Hallo. "))
    assertTrue(KbEditing.sentenceStart("Wirklich?  "))
    assertTrue(KbEditing.sentenceStart("Ja!\n"))
    assertTrue(KbEditing.sentenceStart("   "))
    assertFalse(KbEditing.sentenceStart("Hallo."))
    assertFalse(KbEditing.sentenceStart("Kaffee, "))
    assertFalse(KbEditing.sentenceStart("alle"))
  }

  @Test
  fun spaceTwiceWithin400MsIsAFullStop() {
    assertTrue(KbEditing.doubleSpace("Kaffee ", 400))
    assertFalse(KbEditing.doubleSpace("Kaffee ", 401))
    assertFalse(KbEditing.doubleSpace("Kaffee ", null))
    assertFalse(KbEditing.doubleSpace("Kaffee. ", 100))
    assertFalse(KbEditing.doubleSpace(" ", 100))
    assertTrue(KbEditing.doubleSpace("2 ", 100))
  }

  @Test
  fun noDoubleTapForCapitals() {
    // Double letters stay small: nothing in Shift reacts to two taps on a letter
    val s = KbShift()
    s.follow(false)
    s.used()
    s.used()
    assertFalse(s.capitals)
  }

  @Test
  fun deleteRemovesAWholeGrapheme() {
    assertEquals(1, KbEditing.graphemeLength("abc"))
    assertEquals(0, KbEditing.graphemeLength(""))
    // A thumbs up with a skin tone is one grapheme of four chars
    assertEquals(4, KbEditing.graphemeLength("a\uD83D\uDC4D\uD83C\uDFFD"))
    // A flag: two regional indicators
    assertEquals(4, KbEditing.graphemeLength("x\uD83C\uDDE9\uD83C\uDDEA"))
    // e with a combining accent
    assertEquals(2, KbEditing.graphemeLength("cafe\u0301"))
    // A family (ZWJ sequence), a heart on fire, a keycap, two flags in a row
    assertEquals(8, KbEditing.graphemeLength("a\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"))
    assertEquals(5, KbEditing.graphemeLength("\u2764\uFE0F\u200D\uD83D\uDD25"))
    assertEquals(3, KbEditing.graphemeLength("1\uFE0F\u20E3"))
    assertEquals(4, KbEditing.graphemeLength("\uD83C\uDDE9\uD83C\uDDEA\uD83C\uDDE9\uD83C\uDDEA"))
    assertEquals(2, KbEditing.graphemeLength("\uD83C\uDDE9\uD83C\uDDEA\uD83C\uDDE9"))
  }

  @Test
  fun wordDeleteCounts() {
    val t = "Kaffee, alle 2 "
    assertEquals(2, KbEditing.wordLength(t))
    assertEquals("Kaffee, alle ", t.dropLast(KbEditing.wordsLength(t, 1)))
    assertEquals("Kaffee, ", t.dropLast(KbEditing.wordsLength(t, 2)))
    assertEquals("Kaffee", t.dropLast(KbEditing.wordsLength(t, 3)))
    assertEquals("", t.dropLast(KbEditing.wordsLength(t, 4)))
    assertEquals(t.length, KbEditing.wordsLength(t, 9))
  }

  @Test
  fun theLayoutsOfTheHandover() {
    val en = KbLayouts.rows(KbLayer.LETTERS, KbLanguage.EN, conversation = false)
    val de = KbLayouts.rows(KbLayer.LETTERS, KbLanguage.DE, conversation = false)
    assertEquals("qwertyuiop", en[0].joinToString("") { it.text })
    assertEquals("qwertzuiop", de[0].joinToString("") { it.text })
    assertEquals("yxcvbnm", de[2].filter { it.kind == KbKind.CHAR }.joinToString("") { it.text })
    // Row 2: half a key at each end; row 3: Shift and Delete 1.5 keys
    assertEquals(listOf(0.5f, 0.5f), listOf(en[1].first().units, en[1].last().units))
    assertEquals(KbKind.SHIFT to 1.5f, en[2].first().kind to en[2].first().units)
    assertEquals(KbKind.DELETE to 1.5f, en[2].last().kind to en[2].last().units)
    for (r in en.take(3)) assertEquals(10f, r.sumOf { it.units.toDouble() }.toFloat())
    // The grey characters
    assertEquals("1234567890", en[0].joinToString("") { it.second!! })
    assertEquals("@#\u20AC%&-+()", en[1].mapNotNull { it.second }.joinToString(""))
    assertEquals("!?;:/'\"", en[2].mapNotNull { it.second }.joinToString(""))
    // Bottom rows
    assertEquals(listOf(KbKind.LAYER, KbKind.UMLAUT, KbKind.SPACE, KbKind.ACTION), en[3].map { it.kind })
    assertEquals(listOf(1.5f, 1.5f, 4f, 2f), en[3].map { it.units })
    val conv = KbLayouts.rows(KbLayer.LETTERS, KbLanguage.EN, conversation = true)[3]
    assertEquals(listOf("123", ",", "", ".", ""), conv.map { it.text })
    assertEquals(KbKind.RETURN, conv.last().kind)
    val nums = KbLayouts.rows(KbLayer.NUMBERS, KbLanguage.EN, conversation = false)
    assertEquals("-/:;()\u20AC&@\"", nums[1].joinToString("") { it.text })
    assertEquals("#+=", nums[2].first().text)
    assertEquals("ABC", nums[3].first().text)
    val syms = KbLayouts.rows(KbLayer.SYMBOLS, KbLanguage.EN, conversation = false)
    assertEquals("[]{}#^+=_~", syms[0].joinToString("") { it.text })
    assertEquals("\\|<>$\u00A3`\u00A7\u00B0\u00B7", syms[1].joinToString("") { it.text })
    assertEquals("123", syms[2].first().text)
  }

  @Test
  fun aNarrowScreenShrinksOnlyTheWidth() {
    val u = KbGeometry.unitWidth(360f)
    assertEquals((360f - 12f - 54f) / 10f, u)
    val lefts = KbGeometry.lefts(KbLayouts.rows(KbLayer.LETTERS, KbLanguage.EN, false)[0], 360f)
    assertEquals(6f, lefts.first(), 0.01f)
    // The bottom row (nine units) is centred
    val bottom = KbLayouts.rows(KbLayer.LETTERS, KbLanguage.EN, false)[3]
    val bl = KbGeometry.lefts(bottom, 360f)
    val right = bl.last() + KbGeometry.keyWidth(bottom.last().units, u)
    assertEquals(bl.first(), 360f - right, 0.01f)
    assertEquals(SgKeyboardValues.MARGIN + 4 * 52f + 3 * 6f + SgKeyboardValues.BOTTOM_MARGIN, KbGeometry.keysHeight(false))
  }

  @Test
  fun theAccentRowStaysOnScreen() {
    val count = 8
    val w = KbAccentRowGeometry.width(count)
    assertEquals(8f + 8 * 44f + 7 * 2f, w)
    assertEquals(6f, KbAccentRowGeometry.left(count, 10f, 400f))
    assertEquals(400f - 6f - w, KbAccentRowGeometry.left(count, 395f, 400f))
    assertEquals(200f - w / 2, KbAccentRowGeometry.left(count, 200f, 400f))
    assertTrue(KbAccents.TABLE.values.all { it.lower.size <= SgKeyboardValues.ROW_MAX_CELLS && it.lower.size == it.upper.size })
  }

  @Test
  fun theUmlautKey() {
    assertEquals("\u00E4", KbAccents.umlaut("a"))
    assertEquals("\u00DC", KbAccents.umlaut("U"))
    assertEquals("\u00DF", KbAccents.umlaut("s"))
    assertEquals(null, KbAccents.umlaut("e"))
  }

  @Test
  fun recentIsNewestFirstOnceEachAtMost32() {
    var r = emptyList<String>()
    for (i in 0 until 40) r = SgEmojiRecent.add(r, "e$i")
    assertEquals(32, r.size)
    assertEquals("e39", r.first())
    assertEquals("e8", r.last())
    r = SgEmojiRecent.add(r, "e20")
    assertEquals("e20", r.first())
    assertEquals(32, r.size)
    assertEquals(1, r.count { it == "e20" })
  }

  @Test
  fun theEmojiTableHasEverySection() {
    for (c in SgEmojiCategory.entries.filter { it != SgEmojiCategory.RECENT }) assertTrue(SgEmojis.table[c]!!.isNotEmpty(), c.name)
    assertEquals(8, SgEmojiCategory.entries.count { it.tab })
    val thumbs = SgEmojis.table[SgEmojiCategory.HANDS]!!.first { it.text == "\uD83D\uDC4D" }
    assertTrue(thumbs.toned)
    assertEquals("\uD83D\uDC4D\uD83C\uDFFB", SgEmojis.tones(thumbs.text).first())
    assertTrue(SgEmojis.table[SgEmojiCategory.FLAGS]!!.any { it.text == "\uD83C\uDDE9\uD83C\uDDEA" })
  }
}
