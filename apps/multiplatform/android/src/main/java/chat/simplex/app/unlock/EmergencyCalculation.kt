package chat.simplex.app.unlock

import chat.simplex.common.simplego.unlock.CalculatorCode

/** What an open session gives the emergency functions: its slot (root) and that root's database key. */
class OpenRoot(val index: Int, val databaseKey: String)

/**
 * Setting, changing and removing the emergency calculation from inside an open root. The emergency
 * calculation lives in the other slot and opens the other root. Only the root of slot 0 can hold one:
 * the root of slot 1 reports "not set" and refuses, because with two slots it could only take the slot
 * of the root that opened it, and every answer about that slot would tell something about it.
 *
 * Whether one is set, and its effect, is kept in the open root's sealed record ([RootState]) and in
 * the flag of the emergency slot; nothing else says it. Results are short texts without any value.
 */
class EmergencyCalculation(
  private val slots: KeySlots,
  private val roots: ProfileRoots,
  /** The open session, null while locked. */
  private val session: () -> OpenRoot?,
  private val log: (String) -> Unit = {},
) {
  enum class Effect(val value: String, val flag: Int) {
    KEEP("keep", KeySlots.FLAG_KEEP), ERASE("erase", KeySlots.FLAG_ERASE);

    companion object {
      fun of(value: String?): Effect? = values().firstOrNull { it.value == value }
      fun ofFlag(flag: Int): Effect = values().firstOrNull { it.flag == flag } ?: KEEP
    }
  }

  /** "set keep", "set erase", "not set", or an error. */
  @Synchronized
  fun status(): String {
    val s = session() ?: return ERROR_LOCKED
    if (s.index != HOLDER) return NOT_SET
    val state = roots.readState(s.index, s.databaseKey) ?: return NOT_SET
    return if (state.emergencySet) "set ${Effect.ofFlag(state.effect).value}" else NOT_SET
  }

  /**
   * Sets the emergency calculation [code] with a new profile named [name] and [effect]: a new random
   * database key is sealed into the other slot under the KEK of [code], the other root gets a new
   * database set with that key and the user, and the open root records it.
   */
  @Synchronized
  fun set(code: String, name: String, effect: Effect, newKey: () -> String): String {
    val s = session() ?: return ERROR_LOCKED
    if (s.index != HOLDER) return ERROR_NOT_AVAILABLE
    if (!CalculatorCode.isValid(code)) return ERROR_FORMAT
    if (name.isBlank()) return ERROR_NAME
    val state = roots.readState(s.index, s.databaseKey) ?: RootState()
    if (state.emergencySet) return ERROR_ALREADY_SET
    val other = 1 - s.index
    val kek = slots.kekOf(code) ?: return ERROR_SLOTS
    try {
      if (slots.opensSlot(kek, s.index)) return ERROR_SAME
      val key = newKey()
      if (!roots.createUsed(other, key, name.trim())) {
        log("emergency: the profile could not be created")
        return ERROR_PROFILE
      }
      slots.resealSlot(other, kek, key, effect.flag)
      roots.writeState(s.index, s.databaseKey, state.copy(emergencySet = true, effect = effect.flag))
      log("emergency: set")
      return OK
    } catch (e: Exception) {
      log("emergency: set failed: ${e.javaClass.simpleName}")
      return ERROR_STORE
    } finally {
      kek.fill(0)
    }
  }

  /** Changes the effect: the emergency slot is resealed with the new flag, which needs [code], the emergency calculation. */
  @Synchronized
  fun setEffect(code: String, effect: Effect): String {
    val s = session() ?: return ERROR_LOCKED
    if (s.index != HOLDER) return ERROR_NOT_SET
    val state = roots.readState(s.index, s.databaseKey) ?: RootState()
    if (!state.emergencySet) return ERROR_NOT_SET
    if (!CalculatorCode.isValid(code)) return ERROR_FORMAT
    val opened = slots.open(code) ?: return ERROR_NOT_EMERGENCY
    try {
      if (opened.index != 1 - s.index) return ERROR_NOT_EMERGENCY
      slots.resealSlot(opened.index, opened.kek, opened.databaseKey, effect.flag)
      roots.writeState(s.index, s.databaseKey, state.copy(effect = effect.flag))
      log("emergency: effect changed")
      return OK
    } catch (e: Exception) {
      log("emergency: effect change failed: ${e.javaClass.simpleName}")
      return ERROR_STORE
    } finally {
      opened.wipe()
    }
  }

  /** Removes it: the emergency slot gets random bytes, the other root becomes an unused root again. */
  @Synchronized
  fun remove(): String {
    val s = session() ?: return ERROR_LOCKED
    if (s.index != HOLDER) return ERROR_NOT_SET
    val state = roots.readState(s.index, s.databaseKey) ?: RootState()
    if (!state.emergencySet) return ERROR_NOT_SET
    return try {
      val other = 1 - s.index
      slots.randomize(other)
      roots.createUnused(other)
      roots.writeState(s.index, s.databaseKey, state.copy(emergencySet = false, effect = KeySlots.FLAG_KEEP))
      log("emergency: removed")
      OK
    } catch (e: Exception) {
      log("emergency: remove failed: ${e.javaClass.simpleName}")
      ERROR_STORE
    }
  }

  companion object {
    /** The slot whose root may hold an emergency calculation (in the other slot). */
    const val HOLDER = 0

    const val OK = "ok"
    const val NOT_SET = "not set"
    const val ERROR_LOCKED = "error: locked"
    const val ERROR_NOT_AVAILABLE = "error: not available"
    const val ERROR_NOT_SET = "error: not set"
    const val ERROR_ALREADY_SET = "error: already set, remove it first"
    const val ERROR_FORMAT = "error: the calculation must have the form of a calculator code"
    const val ERROR_NAME = "error: a profile name is needed"
    const val ERROR_SAME = "error: the same as the current calculation"
    const val ERROR_NOT_EMERGENCY = "error: not the emergency calculation"
    const val ERROR_SLOTS = "error: no key slots"
    const val ERROR_PROFILE = "error: the profile could not be created"
    const val ERROR_STORE = "error: could not be stored"
  }
}
