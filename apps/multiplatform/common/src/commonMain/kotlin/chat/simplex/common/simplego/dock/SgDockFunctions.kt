package chat.simplex.common.simplego.dock

import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource

/** The two sides of the Dock, right and left of GO. */
enum class DockSide { RIGHT, LEFT }

/** The glyph a quick function shows on its handle and tile (Phone handover 16.1). */
enum class QuickIcon { MOON, LOCK, POWER, BELL, BELL_CROSSED, MEMORY, COUNT, SHIELD_PLUS, BIN }

/** What a tap on the closed handle does with the function it shows: run it once, or switch it on or off. */
enum class QuickTap { RUN, TOGGLE }

/**
 * A quick function the Dock's slots and GO's double tap can hold (Phone handover 16.10). The functions
 * are data: the Dock draws and runs whatever the assignment ([DockAssignment]) names, through the
 * handler the app registers for the id ([SgDock.handlers]); nothing in the Dock names a function.
 *
 * - [id]: stable, the token of the activation format (14.15, 14.16): "<app>/<name>" for a function of an
 *   App, "host/<name>" for one of the messenger itself; a free slot is "free".
 * - [appId]: the App of the activation format (14.13) the function belongs to, or null for one of the
 *   messenger itself; the function is offered only while that App is present and enabled.
 * - [icon], [iconOn]: the glyph, and for a switch the glyph while it is on.
 * - [label]: the tile's name; [title], [text], [how] and [howDoubleTap] the help page (16.5); both "how"
 *   have a place for the button of the side the function is on (B35b: no text takes one assignment for
 *   granted), and [howDoubleTap] is the one when GO's double tap runs this function too.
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
  /** The App of the calculator disguise (activation format 14.13). */
  const val APP_INCOGNITO = SgApps.INCOGNITO

  /** The owner of the functions of the messenger itself in the tokens. */
  const val HOST = "host"

  const val STANDBY = "$APP_INCOGNITO/standby"
  const val DEACTIVATE = "$APP_INCOGNITO/deactivate"

  /** Locks at once like [STANDBY], without a hint of the calculator: where a double tap goes whose App is off. */
  const val LOCK = "$HOST/lock"
  const val MUTE = "$HOST/mute"
  const val HINT_MEMORY = "$APP_INCOGNITO/hint_memory"
  const val HINT_COUNT = "$APP_INCOGNITO/hint_count"
  const val PROFILE_B = "$APP_INCOGNITO/profile_b"
  const val ERASE_ALL = "$HOST/erase_all"

  /** The token of a free slot (and of no double tap); never the id of a function. */
  const val FREE = "free"

  /** The form of a function's token: "<owner>/<name>", lower case. */
  val TOKEN = Regex("[a-z0-9][a-z0-9.-]{0,31}/[a-z0-9][a-z0-9_]{0,31}")

  /** Names of format 14.15 that changed; a stored assignment with one of them is read and stored again. */
  val RENAMED: Map<String, String> = mapOf("$APP_INCOGNITO/deactivated" to DEACTIVATE)

  /** The tokens before format 14.15 (B34 before the push), for the migration of a stored assignment. */
  val LEGACY: Map<String, String> = mapOf(
    "lock.standby" to STANDBY,
    "lock.deactivated" to DEACTIVATE,
    "net.mute" to MUTE,
    "calc.hint_memory" to HINT_MEMORY,
    "calc.hint_count" to HINT_COUNT,
    "profile.b" to PROFILE_B,
    "erase.all" to ERASE_ALL,
  )

  val all: List<QuickFunction> = listOf(
    QuickFunction(
      STANDBY, APP_INCOGNITO, QuickIcon.MOON, label = MR.strings.sx_dock_standby, title = MR.strings.sx_dock_standby_title,
      text = MR.strings.sx_dock_standby_text, how = MR.strings.sx_dock_standby_how, howDoubleTap = MR.strings.sx_dock_standby_how_go,
      tap = QuickTap.RUN,
    ),
    QuickFunction(
      DEACTIVATE, APP_INCOGNITO, QuickIcon.POWER, label = MR.strings.sx_dock_deactivated, title = MR.strings.sx_dock_deactivated_title,
      text = MR.strings.sx_dock_deactivated_text, how = MR.strings.sx_dock_deactivated_how, howDoubleTap = MR.strings.sx_dock_deactivated_how_go,
      tap = QuickTap.RUN,
    ),
    QuickFunction(
      LOCK, null, QuickIcon.LOCK, label = MR.strings.sx_dock_lock, title = MR.strings.sx_dock_lock,
      text = MR.strings.sx_dock_lock_text, how = MR.strings.sx_dock_standby_how, howDoubleTap = MR.strings.sx_dock_standby_how_go,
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
    f.offered && env.backendPresent(f.id) && !appOff(f, env)

  /** The App [f] belongs to is not on this phone or switched off. */
  fun appOff(f: QuickFunction, env: QuickEnvironment): Boolean = f.appId != null && !env.appEnabled(f.appId)
}

/** The hint the calculator shows on standby (security concept 6.1, Phone handover 14.3). */
enum class CalcHint(val key: String) {
  NONE("none"), MEMORY("memory"), COUNT("count");

  companion object {
    fun of(key: String?): CalcHint? = entries.firstOrNull { it.key == key }
  }
}

/**
 * What the Dock of one profile root holds (16.10), stored in the root's sealed settings: the package it
 * comes from, the function tokens of the four slots of each side (null: a free slot), the function of GO's
 * double tap (null: none), which slot each handle shows (0 to 3 here, slot1 to slot4 in the stored keys),
 * and the hint the calculator shows on standby. Data only: another assignment moves every function to
 * another slot without a change of code.
 */
data class DockAssignment(
  val right: List<String?>,
  val left: List<String?>,
  val doubleTap: String?,
  val rightShown: Int,
  val leftShown: Int,
  val hint: CalcHint,
  val packageId: String = DockPackages.PRIVACY_ID,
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
   * The stored keys, one `key=value` per line (B22a): dock.package, dock.right.slot1 to dock.right.slot4,
   * dock.left.slot1 to dock.left.slot4 (a token or "free"), dock.double_tap (a token or "free"),
   * dock.right.shown and dock.left.shown (1 to 4), calc.hint (none, memory or count).
   */
  fun encode(): String {
    val lines = mutableListOf("$KEY_PACKAGE=$packageId")
    right.forEachIndexed { i, id -> lines += "${slotKey(DockSide.RIGHT, i)}=${id ?: QuickFunctions.FREE}" }
    left.forEachIndexed { i, id -> lines += "${slotKey(DockSide.LEFT, i)}=${id ?: QuickFunctions.FREE}" }
    lines += "$KEY_DOUBLE_TAP=${doubleTap ?: QuickFunctions.FREE}"
    lines += "$KEY_RIGHT_SHOWN=${rightShown + 1}"
    lines += "$KEY_LEFT_SHOWN=${leftShown + 1}"
    lines += "$KEY_HINT=${hint.key}"
    return lines.joinToString("\n")
  }

  companion object {
    const val SLOTS = 4
    const val KEY_PACKAGE = "dock.package"
    const val KEY_DOUBLE_TAP = "dock.double_tap"
    const val KEY_RIGHT_SHOWN = "dock.right.shown"
    const val KEY_LEFT_SHOWN = "dock.left.shown"
    const val KEY_HINT = "calc.hint"

    /** dock.right.slot1 to dock.right.slot4, dock.left.slot1 to dock.left.slot4. */
    fun slotKey(side: DockSide, slot: Int): String = "dock.${if (side == DockSide.RIGHT) "right" else "left"}.slot${slot + 1}"

    private val KEYS: Set<String> =
      setOf(KEY_PACKAGE, KEY_DOUBLE_TAP, KEY_RIGHT_SHOWN, KEY_LEFT_SHOWN, KEY_HINT) +
        DockSide.entries.flatMap { side -> (0 until SLOTS).map { slotKey(side, it) } }

    /** True if [text] is in the form before format 14.15; [decode] reads it. */
    fun isLegacy(text: String?): Boolean = text != null && text.startsWith(LEGACY_PREFIX)

    /** True if [text] is in the old form or names a function by an old name; the caller stores what [decode] read. */
    fun isOutdated(text: String?): Boolean =
      isLegacy(text) || text != null && text.split('\n').any { it.substringAfter('=', "") in QuickFunctions.RENAMED }

    /** The assignment in [text], or null if it is not one (the caller then takes the default package). */
    fun decode(text: String?): DockAssignment? {
      if (text.isNullOrEmpty()) return null
      if (isLegacy(text)) return decodeLegacy(text)
      val fields = mutableMapOf<String, String>()
      for (line in text.split('\n')) {
        val eq = line.indexOf('=')
        if (eq <= 0) return null
        val key = line.substring(0, eq)
        if (key !in KEYS || fields.put(key, line.substring(eq + 1)) != null) return null
      }
      if (fields.keys != KEYS) return null
      val pkg = fields.getValue(KEY_PACKAGE).takeIf { it in DockPackages.IDS } ?: return null
      val right = (0 until SLOTS).map { slot(fields.getValue(slotKey(DockSide.RIGHT, it))) ?: return null }
      val left = (0 until SLOTS).map { slot(fields.getValue(slotKey(DockSide.LEFT, it))) ?: return null }
      val doubleTap = slot(fields.getValue(KEY_DOUBLE_TAP)) ?: return null
      val rs = shown(fields.getValue(KEY_RIGHT_SHOWN)) ?: return null
      val ls = shown(fields.getValue(KEY_LEFT_SHOWN)) ?: return null
      val hint = CalcHint.of(fields.getValue(KEY_HINT)) ?: return null
      return DockAssignment(right.map { it.id }, left.map { it.id }, doubleTap.id, rs, ls, hint, pkg)
    }

    // A slot's token: Slot(null) for "free", null for a value that is not a token
    private class Slot(val id: String?)

    private fun slot(value: String): Slot? = when {
      value == QuickFunctions.FREE -> Slot(null)
      QuickFunctions.TOKEN.matches(value) -> Slot(QuickFunctions.RENAMED[value] ?: value)
      else -> null
    }

    private fun shown(value: String): Int? = value.toIntOrNull()?.takeIf { it in 1..SLOTS }?.minus(1)

    // The form before format 14.15: `v=1;r=a,b,,;l=c,,,;d=a;rs=0;ls=0;h=none` with the old tokens
    private const val LEGACY_PREFIX = "v=1;"
    private val LEGACY_ID = Regex("[a-z0-9._-]{1,48}")

    private fun decodeLegacy(text: String): DockAssignment? {
      val fields = text.split(';').mapNotNull { part ->
        val eq = part.indexOf('=')
        if (eq <= 0) null else part.substring(0, eq) to part.substring(eq + 1)
      }.toMap()
      val right = legacySlots(fields["r"]) ?: return null
      val left = legacySlots(fields["l"]) ?: return null
      val d = fields["d"] ?: return null
      val doubleTap = if (d.isEmpty()) null else (legacyId(d) ?: return null).takeIf { it != QuickFunctions.FREE }
      val rs = fields["rs"]?.toIntOrNull()?.takeIf { it in 0 until SLOTS } ?: return null
      val ls = fields["ls"]?.toIntOrNull()?.takeIf { it in 0 until SLOTS } ?: return null
      val hint = CalcHint.of(fields["h"]) ?: return null
      return DockAssignment(right, left, doubleTap, rs, ls, hint, DockPackages.PRIVACY_ID)
    }

    // An old token as its new one; an old token this build does not know stays a free slot
    private fun legacyId(id: String): String? = if (LEGACY_ID.matches(id)) QuickFunctions.LEGACY[id] ?: QuickFunctions.FREE else null

    private fun legacySlots(text: String?): List<String?>? {
      val parts = text?.split(',') ?: return null
      if (parts.size != SLOTS) return null
      return parts.map { id -> if (id.isEmpty()) null else (legacyId(id) ?: return null).takeIf { it != QuickFunctions.FREE } }
    }
  }
}

/** The ready-made packages of 16.10; "Privacy" is the default assignment. */
object DockPackages {
  /** The values of dock.package; "privacy" is the only package today. */
  const val PRIVACY_ID = "privacy"
  val IDS: Set<String> = setOf(PRIVACY_ID)

  val PRIVACY = DockAssignment(
    right = listOf(QuickFunctions.STANDBY, QuickFunctions.DEACTIVATE, null, null),
    left = listOf(QuickFunctions.MUTE, QuickFunctions.HINT_MEMORY, QuickFunctions.HINT_COUNT, null),
    doubleTap = QuickFunctions.STANDBY,
    rightShown = 0,
    leftShown = 0,
    hint = CalcHint.NONE,
    packageId = PRIVACY_ID,
  )

  val default: DockAssignment get() = PRIVACY
}

/**
 * The Dock as it is drawn: the [assignment] with every function that is not [available] (or not known)
 * as a free slot. The handle shows its stored slot; if that slot is free, the first slot of its side
 * that is not (none: the handle shows nothing and a tap does nothing). GO's double tap runs its
 * function if it is available. If the App of that function is off ([appOff]), the double tap locks
 * ([QuickFunctions.LOCK]): whoever is used to locking with it is never left in the open. Without a function
 * it does nothing.
 */
class DockSlots(
  val assignment: DockAssignment,
  private val available: (QuickFunction) -> Boolean,
  private val appOff: (QuickFunction) -> Boolean = { false },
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

  fun doubleTap(): QuickFunction? {
    val f = lookup(assignment.doubleTap) ?: return null
    return if (available(f)) f else if (appOff(f)) lookup(QuickFunctions.LOCK)?.takeIf(available) else null
  }

  /** The side the hints of the calculator are chosen on, or null if neither or both have one. */
  fun hintSide(): DockSide? =
    DockSide.entries.filter { side -> slots(side).any { it?.id == QuickFunctions.HINT_MEMORY || it?.id == QuickFunctions.HINT_COUNT } }.singleOrNull()

  /** The functions of [side] that have a help page, in slot order (free slots have none). */
  fun helpPages(side: DockSide): List<QuickFunction> = slots(side).filterNotNull().filter { it.title != null }
}

/** The hint after a tap on the handle of a hint function: that hint on, or off again (None). */
fun CalcHint.toggled(to: CalcHint): CalcHint = if (this == to) CalcHint.NONE else to
