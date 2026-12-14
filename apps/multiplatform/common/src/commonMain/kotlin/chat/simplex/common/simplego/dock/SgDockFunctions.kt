package chat.simplex.common.simplego.dock

import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource

/** The two sides of the Dock, right and left of GO. */
enum class DockSide { RIGHT, LEFT }

/** The glyph a quick function shows on its handle and tile (Phone handover 16.1). */
enum class QuickIcon { MOON, POWER, BELL, BELL_CROSSED, MEMORY, COUNT, SHIELD_PLUS, BIN }

/** What a tap on the closed handle does with the function it shows: run it once, or switch it on or off. */
enum class QuickTap { RUN, TOGGLE }

/**
 * A quick function the Dock's slots and GO's double tap can hold (Phone handover 16.10). The functions
 * are data: the Dock draws and runs whatever the assignment ([DockAssignment]) names, through the
 * handler the app registers for the id ([SgDock.handlers]); nothing in the Dock names a function.
 *
 * - [id]: stable, as in an app manifest later.
 * - [appId]: the App of the activation format (14.13) the function belongs to, or null for one of the
 *   messenger itself; the function is offered only while that App is present and enabled.
 * - [icon], [iconOn]: the glyph, and for a switch the glyph while it is on.
 * - [label]: the tile's name; [title], [text], [how] and [howDoubleTap] the help page (16.5);
 *   [howDoubleTap] is the "how" when GO's double tap runs this function.
 * - [offered]: false for a function that is reserved, not offered yet (it shows as a free slot).
 */
class QuickFunction(
  val id: String,
  val appId: String?,
  val icon: QuickIcon,
  val iconOn: QuickIcon = icon,
  val label: StringResource?,
  val title: StringResource?,
  val text: StringResource?,
  val how: StringResource?,
  val howDoubleTap: StringResource? = null,
  val tap: QuickTap,
  val offered: Boolean = true,
) {
  /** The "how" of the help page, with "or double tap GO" when the double tap runs this function. */
  fun howFor(doubleTap: String?): StringResource? = if (doubleTap == id && howDoubleTap != null) howDoubleTap else how
}

/** What the app has: the backend of a function in this build, and whether an App is present and enabled. */
interface QuickEnvironment {
  fun backendPresent(id: String): Boolean
  fun appEnabled(appId: String): Boolean
}

/** The registry of the quick functions (16.10). */
object QuickFunctions {
  const val STANDBY = "lock.standby"
  const val DEACTIVATED = "lock.deactivated"
  const val MUTE = "net.mute"
  const val HINT_MEMORY = "calc.hint_memory"
  const val HINT_COUNT = "calc.hint_count"
  const val PROFILE_B = "profile.b"
  const val ERASE_ALL = "erase.all"

  /** The App of the calculator disguise (activation format 14.13). */
  const val APP_INCOGNITO = "simplego.incognito"

  val all: List<QuickFunction> = listOf(
    QuickFunction(
      STANDBY, APP_INCOGNITO, QuickIcon.MOON, label = MR.strings.sx_dock_standby, title = MR.strings.sx_dock_standby_title,
      text = MR.strings.sx_dock_standby_text, how = MR.strings.sx_dock_standby_how, howDoubleTap = MR.strings.sx_dock_standby_how_go,
      tap = QuickTap.RUN,
    ),
    QuickFunction(
      DEACTIVATED, APP_INCOGNITO, QuickIcon.POWER, label = MR.strings.sx_dock_deactivated, title = MR.strings.sx_dock_deactivated_title,
      text = MR.strings.sx_dock_deactivated_text, how = MR.strings.sx_dock_deactivated_how, howDoubleTap = MR.strings.sx_dock_deactivated_how_go,
      tap = QuickTap.RUN,
    ),
    QuickFunction(
      MUTE, null, QuickIcon.BELL, iconOn = QuickIcon.BELL_CROSSED, label = MR.strings.sx_dock_mute, title = MR.strings.sx_dock_mute_title,
      text = MR.strings.sx_dock_mute_text, how = MR.strings.sx_dock_mute_how, tap = QuickTap.TOGGLE,
    ),
    QuickFunction(
      HINT_MEMORY, APP_INCOGNITO, QuickIcon.MEMORY, label = MR.strings.sx_dock_memory, title = MR.strings.sx_dock_memory_title,
      text = MR.strings.sx_dock_memory_text, how = MR.strings.sx_dock_memory_how, tap = QuickTap.TOGGLE,
    ),
    QuickFunction(
      HINT_COUNT, APP_INCOGNITO, QuickIcon.COUNT, label = MR.strings.sx_dock_count, title = MR.strings.sx_dock_count_title,
      text = MR.strings.sx_dock_count_text, how = MR.strings.sx_dock_count_how, tap = QuickTap.TOGGLE,
    ),
    // Reserved for Phone 20: their texts, the warning and the hold come from the Phone first
    QuickFunction(PROFILE_B, APP_INCOGNITO, QuickIcon.SHIELD_PLUS, label = null, title = null, text = null, how = null, tap = QuickTap.RUN, offered = false),
    QuickFunction(ERASE_ALL, null, QuickIcon.BIN, label = null, title = null, text = null, how = null, tap = QuickTap.RUN, offered = false),
  )

  private val byId = all.associateBy { it.id }

  fun byId(id: String?): QuickFunction? = id?.let { byId[it] }

  /** Offered, its backend in this build, its App present and enabled. */
  fun available(f: QuickFunction, env: QuickEnvironment): Boolean =
    f.offered && env.backendPresent(f.id) && (f.appId == null || env.appEnabled(f.appId))
}

/** The hint the calculator shows on standby (security concept 6.1, Phone handover 14.3). */
enum class CalcHint(val key: String) {
  NONE("none"), MEMORY("memory"), COUNT("count");

  companion object {
    fun of(key: String?): CalcHint? = entries.firstOrNull { it.key == key }
  }
}

/**
 * What the Dock of one profile root holds (16.10), stored in the root's sealed settings: the function
 * ids of the four slots of each side (null: a free slot), the function of GO's double tap (null: none),
 * which slot each handle shows, and the hint the calculator shows on standby. Data only: another
 * assignment moves every function to another slot without a change of code.
 */
data class DockAssignment(
  val right: List<String?>,
  val left: List<String?>,
  val doubleTap: String?,
  val rightShown: Int,
  val leftShown: Int,
  val hint: CalcHint,
) {
  init {
    require(right.size == SLOTS && left.size == SLOTS)
    require(rightShown in 0 until SLOTS && leftShown in 0 until SLOTS)
  }

  fun slots(side: DockSide): List<String?> = if (side == DockSide.RIGHT) right else left

  fun shown(side: DockSide): Int = if (side == DockSide.RIGHT) rightShown else leftShown

  fun withShown(side: DockSide, slot: Int): DockAssignment =
    if (side == DockSide.RIGHT) copy(rightShown = slot) else copy(leftShown = slot)

  /**
   * One line of text: `v=1;r=a,b,,;l=c,,,;d=a;rs=0;ls=0;h=none`. Ids hold only the characters of
   * [ID_CHARS], so the separators never occur in them.
   */
  fun encode(): String =
    "v=$VERSION;r=${right.joinToString(",") { it ?: "" }};l=${left.joinToString(",") { it ?: "" }};d=${doubleTap ?: ""};rs=$rightShown;ls=$leftShown;h=${hint.key}"

  companion object {
    const val SLOTS = 4
    private const val VERSION = 1
    private val ID_CHARS = Regex("[a-z0-9._-]{1,48}")

    /** The assignment in [text], or null if it is not one (the caller then takes the default package). */
    fun decode(text: String?): DockAssignment? {
      if (text.isNullOrEmpty()) return null
      val fields = text.split(';').mapNotNull { part ->
        val eq = part.indexOf('=')
        if (eq <= 0) null else part.substring(0, eq) to part.substring(eq + 1)
      }.toMap()
      if (fields["v"] != VERSION.toString()) return null
      val right = slots(fields["r"]) ?: return null
      val left = slots(fields["l"]) ?: return null
      val d = fields["d"] ?: return null
      val doubleTap = if (d.isEmpty()) null else d.takeIf { ID_CHARS.matches(it) } ?: return null
      val rs = fields["rs"]?.toIntOrNull()?.takeIf { it in 0 until SLOTS } ?: return null
      val ls = fields["ls"]?.toIntOrNull()?.takeIf { it in 0 until SLOTS } ?: return null
      val hint = CalcHint.of(fields["h"]) ?: return null
      return DockAssignment(right, left, doubleTap, rs, ls, hint)
    }

    private fun slots(text: String?): List<String?>? {
      val parts = text?.split(',') ?: return null
      if (parts.size != SLOTS) return null
      return parts.map { id -> if (id.isEmpty()) null else id.takeIf { ID_CHARS.matches(it) } ?: return null }
    }
  }
}

/** The ready-made packages of 16.10; "Privacy" is the default assignment. */
object DockPackages {
  val PRIVACY = DockAssignment(
    right = listOf(QuickFunctions.STANDBY, QuickFunctions.DEACTIVATED, null, null),
    left = listOf(QuickFunctions.MUTE, QuickFunctions.HINT_MEMORY, QuickFunctions.HINT_COUNT, null),
    doubleTap = QuickFunctions.STANDBY,
    rightShown = 0,
    leftShown = 0,
    hint = CalcHint.NONE,
  )

  val default: DockAssignment get() = PRIVACY
}

/**
 * The Dock as it is drawn: the [assignment] with every function that is not [available] (or not known)
 * as a free slot. The handle shows its stored slot; if that slot is free, the first slot of its side
 * that is not (none: the handle shows nothing and a tap does nothing). GO's double tap runs its
 * function if it is available, else nothing.
 */
class DockSlots(
  val assignment: DockAssignment,
  private val available: (QuickFunction) -> Boolean,
  private val lookup: (String?) -> QuickFunction? = QuickFunctions::byId,
) {
  /** The function in [slot] of [side], or null for a free slot. */
  fun slot(side: DockSide, slot: Int): QuickFunction? = lookup(assignment.slots(side)[slot])?.takeIf(available)

  fun slots(side: DockSide): List<QuickFunction?> = (0 until DockAssignment.SLOTS).map { slot(side, it) }

  /** The slot the handle of [side] shows, or null if every slot of that side is free. */
  fun shownSlot(side: DockSide): Int? {
    val stored = assignment.shown(side)
    if (slot(side, stored) != null) return stored
    return (0 until DockAssignment.SLOTS).firstOrNull { slot(side, it) != null }
  }

  fun shown(side: DockSide): QuickFunction? = shownSlot(side)?.let { slot(side, it) }

  fun doubleTap(): QuickFunction? = lookup(assignment.doubleTap)?.takeIf(available)

  /** The functions of [side] that have a help page, in slot order (free slots have none). */
  fun helpPages(side: DockSide): List<QuickFunction> = slots(side).filterNotNull().filter { it.title != null }
}

/** The hint after a tap on the handle of a hint function: that hint on, or off again (None). */
fun CalcHint.toggled(to: CalcHint): CalcHint = if (this == to) CalcHint.NONE else to
