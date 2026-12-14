package chat.simplex.common.simplego.keyboard

/** The letter layout follows the app language (15.1). */
enum class KbLanguage { EN, DE;
  companion object {
    fun of(appLanguage: String?): KbLanguage = if (appLanguage == "de" || appLanguage?.startsWith("de-") == true) DE else EN
  }
}

enum class KbLayer { LETTERS, NUMBERS, SYMBOLS }

enum class KbKind {
  /** Types its text (a letter, a digit, a symbol, `,` or `.`). */
  CHAR,
  SHIFT,
  DELETE,
  SPACE,
  /** `123`, `ABC` or `#+=`: switches to [KbKey.target]. */
  LAYER,
  /** `ä ö ü`: the next a, o, u, s becomes ä, ö, ü, ß; from another layer it returns to the letters. */
  UMLAUT,
  /** The action key of the page. */
  ACTION,
  /** Return in a conversation: a new line. */
  RETURN,
  /** Empty room (half a key at each end of row 2). */
  SPACER,
}

/**
 * One key. [units] is its width in keys; [second] the grey character of a letter key (15.2). A key of n
 * units is n key widths plus the n-1 gaps it spans.
 */
data class KbKey(
  val kind: KbKind,
  val text: String = "",
  val units: Float = 1f,
  val second: String? = null,
  val target: KbLayer? = null,
) {
  val isLetter: Boolean get() = kind == KbKind.CHAR && text.length == 1 && text[0].isLetter()
}

/** The layouts of 15.1. */
object KbLayouts {
  private val LETTERS_EN = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
  private val LETTERS_DE = listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")

  /** The grey second characters by row and place, the same in both layouts (15.2). */
  val SECONDS: List<List<String>> = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
    listOf("@", "#", "€", "%", "&", "-", "+", "(", ")"),
    listOf("!", "?", ";", ":", "/", "'", "\""),
  )

  private val NUMBERS = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
    listOf("-", "/", ":", ";", "(", ")", "€", "&", "@", "\""),
    listOf(".", ",", "?", "!", "'", "%", "*"),
  )

  private val SYMBOLS = listOf(
    listOf("[", "]", "{", "}", "#", "^", "+", "=", "_", "~"),
    listOf("\\", "|", "<", ">", "$", "£", "`", "§", "°", "·"),
    listOf(".", ",", "?", "!", "'", "%", "*"),
  )

  fun letters(language: KbLanguage): List<String> = if (language == KbLanguage.DE) LETTERS_DE else LETTERS_EN

  /** The rows of [layer] (the bottom row included). */
  fun rows(layer: KbLayer, language: KbLanguage, conversation: Boolean): List<List<KbKey>> = when (layer) {
    KbLayer.LETTERS -> {
      val l = letters(language)
      listOf(
        l[0].mapIndexed { i, c -> KbKey(KbKind.CHAR, c.toString(), second = SECONDS[0][i]) },
        listOf(KbKey(KbKind.SPACER, units = 0.5f)) + l[1].mapIndexed { i, c -> KbKey(KbKind.CHAR, c.toString(), second = SECONDS[1][i]) } +
          KbKey(KbKind.SPACER, units = 0.5f),
        listOf(KbKey(KbKind.SHIFT, units = 1.5f)) + l[2].mapIndexed { i, c -> KbKey(KbKind.CHAR, c.toString(), second = SECONDS[2][i]) } +
          KbKey(KbKind.DELETE, units = 1.5f),
        bottom(layer, conversation),
      )
    }
    KbLayer.NUMBERS -> listOf(
      NUMBERS[0].map { KbKey(KbKind.CHAR, it) },
      NUMBERS[1].map { KbKey(KbKind.CHAR, it) },
      listOf(KbKey(KbKind.LAYER, "#+=", 1.5f, target = KbLayer.SYMBOLS)) + NUMBERS[2].map { KbKey(KbKind.CHAR, it) } + KbKey(KbKind.DELETE, units = 1.5f),
      bottom(layer, conversation),
    )
    KbLayer.SYMBOLS -> listOf(
      SYMBOLS[0].map { KbKey(KbKind.CHAR, it) },
      SYMBOLS[1].map { KbKey(KbKind.CHAR, it) },
      listOf(KbKey(KbKind.LAYER, "123", 1.5f, target = KbLayer.NUMBERS)) + SYMBOLS[2].map { KbKey(KbKind.CHAR, it) } + KbKey(KbKind.DELETE, units = 1.5f),
      bottom(layer, conversation),
    )
  }

  /**
   * The bottom row: on normal pages `123` · `ä ö ü` · space (4) · the action key (2); in a conversation
   * `123` · `,` · space (4) · `.` · return. Bottom left reads `ABC` on the numbers and symbols layers.
   */
  fun bottom(layer: KbLayer, conversation: Boolean): List<KbKey> {
    val left = if (layer == KbLayer.LETTERS) KbKey(KbKind.LAYER, "123", 1.5f, target = KbLayer.NUMBERS) else KbKey(KbKind.LAYER, "ABC", 1.5f, target = KbLayer.LETTERS)
    return if (conversation) {
      listOf(left, KbKey(KbKind.CHAR, ","), KbKey(KbKind.SPACE, units = 4f), KbKey(KbKind.CHAR, "."), KbKey(KbKind.RETURN, units = 1.5f))
    } else {
      listOf(left, KbKey(KbKind.UMLAUT, "ä ö ü", 1.5f), KbKey(KbKind.SPACE, units = 4f), KbKey(KbKind.ACTION, units = 2f))
    }
  }

  /** The widest row, in units (the rows of ten keys). */
  const val ROW_UNITS = 10f
}

/**
 * The geometry of one row in dp: [unit] is the width of one key, from the rows of ten keys; a row with
 * fewer units (the bottom row) is centred. If ten keys of [maxKeyWidth] do not fit [width], only the
 * width shrinks (B33 section 3: never the height or the text).
 */
object KbGeometry {
  fun unitWidth(width: Float, margin: Float = SgKeyboardValues.MARGIN, gap: Float = SgKeyboardValues.GAP): Float =
    ((width - 2 * margin - (KbLayouts.ROW_UNITS - 1) * gap) / KbLayouts.ROW_UNITS).coerceAtLeast(1f)

  fun keyWidth(units: Float, unit: Float, gap: Float = SgKeyboardValues.GAP): Float = units * unit + (units - 1f).coerceAtLeast(0f) * gap

  /** The left edge of every key of [row] in a keyboard [width] dp wide. */
  fun lefts(row: List<KbKey>, width: Float, margin: Float = SgKeyboardValues.MARGIN, gap: Float = SgKeyboardValues.GAP): List<Float> {
    val u = unitWidth(width, margin, gap)
    val total = row.sumOf { keyWidth(it.units, u, gap).toDouble() }.toFloat() + (row.size - 1) * gap
    var x = (width - total) / 2
    return row.map { k -> x.also { x += keyWidth(k.units, u, gap) + gap } }
  }

  /** The height of the keys (four rows), without the bottom margin. */
  fun keysHeight(conversation: Boolean): Float {
    val h = if (conversation) SgKeyboardValues.KEY_HEIGHT_CONVERSATION else SgKeyboardValues.KEY_HEIGHT
    return SgKeyboardValues.MARGIN + 4 * h + 3 * SgKeyboardValues.GAP + SgKeyboardValues.BOTTOM_MARGIN
  }
}

/** One key's accents (15.3): lower case, capitals, and the German default (an index), if any. */
data class KbAccentSet(val lower: List<String>, val upper: List<String>, val germanDefault: Int?)

object KbAccents {
  private fun set(lower: String, upper: String, de: String? = null): KbAccentSet {
    val l = lower.split(' ')
    return KbAccentSet(l, upper.split(' '), de?.let { l.indexOf(it) })
  }

  val TABLE: Map<String, KbAccentSet> = mapOf(
    "a" to set("à á â ä æ ã å ā", "À Á Â Ä Æ Ã Å Ā", "ä"),
    "e" to set("è é ê ë ē ė ę", "È É Ê Ë Ē Ė Ę"),
    "i" to set("ì í î ï ī į", "Ì Í Î Ï Ī Į"),
    "o" to set("ò ó ô ö õ ø ō œ", "Ò Ó Ô Ö Õ Ø Ō Œ", "ö"),
    "u" to set("ù ú û ü ū", "Ù Ú Û Ü Ū", "ü"),
    // ß stays ß in capitals
    "s" to set("ß ś š", "ß Ś Š", "ß"),
    "c" to set("ç ć č", "Ç Ć Č"),
    "n" to set("ñ ń", "Ñ Ń"),
    "y" to set("ÿ", "Ÿ"),
    "z" to set("ž ź ż", "Ž Ź Ż"),
    "l" to set("ł", "Ł"),
  )

  fun of(letter: String): KbAccentSet? = TABLE[letter.lowercase()]

  /** The cells the row shows for [letter], capitals or not. */
  fun cells(letter: String, capitals: Boolean): List<String>? = of(letter)?.let { if (capitals) it.upper else it.lower }

  /** The cell marked when the row appears: the German default in German, otherwise none (the one under the finger). */
  fun preset(letter: String, language: KbLanguage): Int? = if (language == KbLanguage.DE) of(letter)?.germanDefault else null

  /** The letter the `ä ö ü` key makes of [letter], or null if it has none. */
  fun umlaut(letter: String): String? = when (letter) {
    "a" -> "ä"; "o" -> "ö"; "u" -> "ü"; "s" -> "ß"
    "A" -> "Ä"; "O" -> "Ö"; "U" -> "Ü"; "S" -> "ß"
    else -> null
  }

  /** The capital of a letter; ß stays ß. */
  fun capital(letter: String): String = if (letter == "ß") "ß" else letter.uppercase()
}

/**
 * The geometry of the accent row (15.3): [count] cells of 44 x 52 dp with 2 dp gaps and 4 dp padding,
 * centred over the key at [keyCentreX], at least 6 dp from the screen edges of a screen [screenWidth] wide.
 */
object KbAccentRowGeometry {
  fun width(count: Int): Float = 2 * SgKeyboardValues.ROW_PADDING + count * SgKeyboardValues.ROW_CELL_WIDTH + (count - 1).coerceAtLeast(0) * SgKeyboardValues.ROW_GAP

  fun left(count: Int, keyCentreX: Float, screenWidth: Float): Float {
    val w = width(count)
    val edge = SgKeyboardValues.ROW_EDGE
    return (keyCentreX - w / 2).coerceAtMost(screenWidth - edge - w).coerceAtLeast(edge)
  }

  /** The centres of the cells, from the row's [left]. */
  fun cellCentres(count: Int, left: Float): List<Float> = List(count) { i ->
    left + SgKeyboardValues.ROW_PADDING + i * (SgKeyboardValues.ROW_CELL_WIDTH + SgKeyboardValues.ROW_GAP) + SgKeyboardValues.ROW_CELL_WIDTH / 2
  }

  /** The cell under [x]: the nearest, clamped to the row. */
  fun cellAt(x: Float, centres: List<Float>): Int = centres.indices.minByOrNull { kotlin.math.abs(centres[it] - x) } ?: 0
}
