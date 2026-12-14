package chat.simplex.common.simplego.keyboard

/** Shift (15.4): a tap for the next letter, twice within 300 ms caps lock, a tap in caps lock ends it. */
class KbShift {
  enum class State { OFF, ONCE, LOCKED }

  var state = State.OFF
    private set

  /** True while [State.ONCE] was set by the sentence start, not by a tap. */
  var automatic = false
    private set

  private var lastTap: Long? = null

  fun tap(now: Long) {
    val last = lastTap
    when {
      state == State.LOCKED -> {
        state = State.OFF
        lastTap = null
      }
      last != null && now - last <= SgKeyboardValues.CAPS_LOCK_MS -> {
        state = State.LOCKED
        lastTap = null
      }
      else -> {
        state = if (state == State.ONCE) State.OFF else State.ONCE
        lastTap = now
      }
    }
    automatic = false
  }

  /** A letter was typed: a single Shift is used up. */
  fun used() {
    if (state == State.ONCE) state = State.OFF
    automatic = false
  }

  /** The text before the cursor changed: capital at a sentence start, unless caps lock is on. */
  fun follow(sentenceStart: Boolean) {
    if (state == State.LOCKED) return
    if (sentenceStart) {
      if (state == State.OFF) {
        state = State.ONCE
        automatic = true
      }
    } else if (state == State.ONCE && automatic) {
      state = State.OFF
      automatic = false
    }
  }

  fun reset() {
    state = State.OFF
    automatic = false
    lastTap = null
  }

  val capitals: Boolean get() = state != State.OFF
}

/** The rules of typing that look at the text before the cursor. */
object KbEditing {
  /** A sentence starts at the start of the text, after a line break, or after `.`, `!` or `?` and a space. */
  fun sentenceStart(before: CharSequence): Boolean {
    if (before.isEmpty()) return true
    if (before.last() == '\n') return true
    if (before.last() != ' ') return false
    val t = before.trimEnd(' ')
    if (t.isEmpty() || t.last() == '\n') return true
    return t.last() in ".!?"
  }

  /**
   * Space twice by taps within 400 ms (15.4): the space already typed becomes ". ". Only after a word
   * (a letter or a digit before that space), so "..  " or a second press after ". " stays a space.
   */
  fun doubleSpace(before: CharSequence, sinceLastSpaceMs: Long?): Boolean {
    if (sinceLastSpaceMs == null || sinceLastSpaceMs > SgKeyboardValues.DOUBLE_SPACE_MS) return false
    if (before.length < 2 || before.last() != ' ') return false
    return before[before.length - 2].isLetterOrDigit()
  }

  /**
   * The characters one Delete removes: the last grapheme, so an emoji goes whole with its skin tone,
   * variation selector, keycap or ZWJ parts, a flag as its pair of regional indicators, a letter with its
   * combining accents. Written out here because the JVM's BreakIterator does not group emoji the same on
   * every platform.
   */
  fun graphemeLength(before: CharSequence): Int {
    val s = before.toString()
    if (s.isEmpty()) return 0
    val end = s.length
    val last = s.codePointBefore(end)
    var start = end - Character.charCount(last)
    if (isRegional(last)) {
      var n = 1
      var i = start
      while (i > 0 && isRegional(s.codePointBefore(i))) {
        n++
        i -= Character.charCount(s.codePointBefore(i))
      }
      if (n % 2 == 0 && start > 0) start -= Character.charCount(s.codePointBefore(start))
      return end - start
    }
    while (start > 0) {
      val first = s.codePointAt(start)
      val prev = s.codePointBefore(start)
      if (isExtender(first)) {
        start -= Character.charCount(prev)
      } else if (prev == ZWJ && start - 1 > 0) {
        start -= 1
        start -= Character.charCount(s.codePointBefore(start))
      } else break
    }
    return end - start
  }

  private const val ZWJ = 0x200D

  private fun isRegional(cp: Int) = cp in 0x1F1E6..0x1F1FF

  private fun isExtender(cp: Int): Boolean {
    if (cp == ZWJ || cp in 0xFE00..0xFE0F || cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F) return true
    val t = Character.getType(cp)
    return t == Character.NON_SPACING_MARK.toInt() || t == Character.ENCLOSING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()
  }

  private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '_'

  /** The characters one word delete removes: the spaces before the cursor and the word (or the run of signs) before them. */
  fun wordLength(before: CharSequence): Int {
    var i = before.length
    while (i > 0 && before[i - 1].isWhitespace()) i--
    if (i > 0 && isWordChar(before[i - 1])) {
      while (i > 0 && isWordChar(before[i - 1])) i--
    } else {
      while (i > 0 && !isWordChar(before[i - 1]) && !before[i - 1].isWhitespace()) i--
    }
    return before.length - i
  }

  /** The characters [words] word deletes remove together. */
  fun wordsLength(before: CharSequence, words: Int): Int {
    var end = before.length
    repeat(words) {
      if (end <= 0) return before.length
      end -= wordLength(before.subSequence(0, end))
    }
    return before.length - end
  }
}
