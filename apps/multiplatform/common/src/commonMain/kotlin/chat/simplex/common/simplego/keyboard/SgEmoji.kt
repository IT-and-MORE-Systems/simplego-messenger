package chat.simplex.common.simplego.keyboard

/** The palette's sections (handover 5.2): eight tabs, flags as a ninth section without a tab. */
enum class SgEmojiCategory(val tab: Boolean) {
  RECENT(true), FACES(true), HANDS(true), HEARTS(true), CELEBRATIONS(true), ANIMALS(true), FOOD(true), SPORT(true), FLAGS(false);
}

/** One emoji of the table; [toned]: it has the five skin tones. */
data class SgEmoji(val text: String, val toned: Boolean)

object SgEmojis {
  private fun parse(s: String): List<SgEmoji> = s.split(' ').filter { it.isNotEmpty() }.map {
    if (it.endsWith("~")) SgEmoji(it.dropLast(1), true) else SgEmoji(it, false)
  }

  /** The table, by section; [SgEmojiCategory.RECENT] is per profile root and not in here. */
  val table: Map<SgEmojiCategory, List<SgEmoji>> by lazy {
    mapOf(
      SgEmojiCategory.FACES to parse(SgEmojiData.FACES),
      SgEmojiCategory.HANDS to parse(SgEmojiData.HANDS),
      SgEmojiCategory.HEARTS to parse(SgEmojiData.HEARTS),
      SgEmojiCategory.CELEBRATIONS to parse(SgEmojiData.CELEBRATIONS),
      SgEmojiCategory.ANIMALS to parse(SgEmojiData.ANIMALS),
      SgEmojiCategory.FOOD to parse(SgEmojiData.FOOD),
      SgEmojiCategory.SPORT to parse(SgEmojiData.SPORT),
      SgEmojiCategory.FLAGS to parse(SgEmojiData.FLAGS),
    )
  }

  /** The tab icon of each section: an emoji of its own. */
  val tabIcon: Map<SgEmojiCategory, String> = mapOf(
    SgEmojiCategory.RECENT to "\uD83D\uDD52",
    SgEmojiCategory.FACES to "\uD83D\uDE00",
    SgEmojiCategory.HANDS to "\uD83D\uDC4B",
    SgEmojiCategory.HEARTS to "\u2764\uFE0F",
    SgEmojiCategory.CELEBRATIONS to "\uD83C\uDF89",
    SgEmojiCategory.ANIMALS to "\uD83D\uDC36",
    SgEmojiCategory.FOOD to "\uD83C\uDF54",
    SgEmojiCategory.SPORT to "\u26BD",
    SgEmojiCategory.FLAGS to "\uD83C\uDFC1",
  )

  /** The five skin tone modifiers, light to dark. */
  val TONES = listOf("\uD83C\uDFFB", "\uD83C\uDFFC", "\uD83C\uDFFD", "\uD83C\uDFFE", "\uD83C\uDFFF")

  /** The five tones of [emoji] (the base without its variation selector, then the modifier). */
  fun tones(emoji: String): List<String> {
    val base = emoji.replace("\uFE0F", "")
    return TONES.map { base + it }
  }
}

/** "Recent" (handover 5.2): the newest first, each emoji once, at most 32. */
object SgEmojiRecent {
  fun add(recent: List<String>, emoji: String, max: Int = SgKeyboardValues.EMOJI_RECENT_MAX): List<String> =
    (listOf(emoji) + recent.filter { it != emoji }).take(max)
}
