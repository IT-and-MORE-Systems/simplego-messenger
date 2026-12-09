package chat.simplex.app.unlock

import chat.simplex.common.simplego.unlock.CalculatorCode
import java.io.IOException

/** What the unlock hook, the code change and the setup need from the place that keeps the calculation. */
interface CodeRecord {
  fun hasCode(): Boolean

  /** True only if [normalized] is the stored calculation. */
  fun verify(normalized: String): Boolean

  /** Stores [normalized] as the calculation; throws if it cannot be stored. */
  fun setCode(normalized: String)

  /** Deletes the record. True if none is left. */
  fun clear(): Boolean
}

/**
 * The unlock calculation, kept as the key slots ([KeySlots]) instead of an Argon2id record: no
 * stored value allows checking a calculation without the chip. One Argon2id run and one chip
 * operation per candidate, both slots always tried.
 *
 * An installation that still has the old record ([legacy]) is migrated at the first correct
 * calculation: the old record confirms it once, the slots are created from the database key in
 * use ([databaseKey]), opened again as a check, and only then the old record and its Keystore key
 * go ([legacyCleanup]). Every step can be repeated; if the process dies in the middle, the next
 * correct calculation finishes it.
 *
 * Secrets stay in memory only: [verify] keeps what a correct calculation opened until the unlock
 * is completed ([completeUnlock]) or dropped ([discard]); the session key is kept while the
 * messenger is unlocked, so that a change of the database key or of the calculation can reseal the
 * slot that was opened (slot X opens storage root X, see [ProfileRoots]).
 * [log] gets short texts without any value.
 */
class SlotCodeRecord(
  private val slots: KeySlots,
  private val legacy: CodeRecord,
  private val legacyCleanup: () -> Unit,
  private val databaseKey: () -> String?,
  private val log: (String) -> Unit = {},
  /** Durations of the check, without any result or value; null in a release build. */
  private val timing: ((String) -> Unit)? = null,
) : CodeRecord {
  private var candidate: OpenedSlot? = null
  private var session: OpenedSlot? = null

  @Synchronized
  override fun hasCode(): Boolean = slots.isWellFormed() || legacy.hasCode()

  /** This unlock's key is the one in use ([inUse], null if there is no Keystore copy) and its slot holds it. */
  @Synchronized
  fun sessionHoldsKey(inUse: String?): Boolean {
    val s = session ?: return false
    return slots.isWellFormed() && (inUse.isNullOrEmpty() || inUse == s.databaseKey)
  }

  /** The slots exist and are well formed. */
  fun slotsOk(): Boolean = slots.isWellFormed()

  /** The slot (root) that the last correct calculation opened, before the unlock completed it. */
  @Synchronized
  fun candidateRoot(): Int? = candidate?.index

  /** The slot (root) of this unlock's session, null while locked. */
  @Synchronized
  fun sessionRoot(): Int? = session?.index

  /** The database key of this unlock's session, null while locked. */
  @Synchronized
  fun sessionKey(): String? = session?.databaseKey

  /**
   * The current calculation of the open root, for the code change: true only if [normalized] opens
   * the slot of this session (a calculation that opens the other slot is not the current one here).
   */
  @Synchronized
  fun verifyCurrent(normalized: String): Boolean {
    val root = session?.index ?: return verify(normalized)
    if (!verify(normalized)) return false
    if (candidate?.index == root) return true
    discard()
    return false
  }

  /** The flag of the session's slot is set to [flag] (resealed under the session key); false without a session. */
  @Synchronized
  fun resealSessionFlag(flag: Int): Boolean {
    val s = session ?: return false
    return try {
      slots.resealSlot(s.index, s.kek, s.databaseKey, flag)
      s.flag = flag
      true
    } catch (e: Exception) {
      log("key slots: the flag could not be resealed")
      false
    }
  }

  @Synchronized
  override fun verify(normalized: String): Boolean {
    candidate?.wipe()
    candidate = null
    if (!CalculatorCode.isValid(normalized)) return false
    if (slots.isWellFormed()) {
      val t0 = System.nanoTime()
      val opened = slots.open(normalized)
      timing?.invoke("slots check took ${(System.nanoTime() - t0) / 1_000_000} ms")
      if (opened != null) {
        candidate = opened
        legacyCleanup()
        legacy.clear()
        return true
      }
      // Only while a migration was interrupted can the old record still confirm the calculation
      if (!legacy.hasCode() || !legacy.verify(normalized)) return false
      return migrate(normalized)
    }
    if (!legacy.hasCode()) return false
    val t0 = System.nanoTime()
    val confirmed = legacy.verify(normalized)
    timing?.invoke("old record check took ${(System.nanoTime() - t0) / 1_000_000} ms")
    if (confirmed) return migrate(normalized)
    return false
  }

  private fun migrate(code: String): Boolean {
    val key = databaseKey()
    if (key.isNullOrEmpty()) {
      log("key slots: migration waits, no database key in use")
      return true
    }
    try {
      val t0 = System.nanoTime()
      slots.create(code, key)
      val check = slots.open(code)
      timing?.invoke("migration (create and check) took ${(System.nanoTime() - t0) / 1_000_000} ms")
      if (check == null || check.databaseKey != key) {
        check?.wipe()
        slots.delete()
        log("key slots: migration check failed, old record kept")
        return true
      }
      candidate = check
      legacy.clear()
      legacyCleanup()
      log("key slots: migrated")
    } catch (e: Exception) {
      slots.delete()
      log("key slots: migration failed, old record kept")
    }
    return true
  }

  /**
   * The unlock after a correct [verify]: returns what it opened, with the database key in use
   * ([inUse], null if there is none to compare) checked against it; if they differ, the open slot is
   * resealed to the one in use and the log says so. The result is kept as the session key.
   */
  @Synchronized
  fun completeUnlock(inUse: String?): OpenedSlot? {
    val opened = candidate ?: return null
    candidate = null
    // A slot file of the first version is written in the new format at its first unlock
    if (opened.oldFormat) {
      try {
        slots.migrate(opened)
        log("key slots: migrated to the format with the flag byte")
      } catch (e: Exception) {
        log("key slots: migration to the format with the flag byte failed, it repeats at the next unlock")
      }
    }
    if (!inUse.isNullOrEmpty() && inUse != opened.databaseKey) {
      try {
        slots.resealSlot(opened.index, opened.kek, inUse, opened.flag)
        opened.databaseKey = inUse
        log("key slots: the open slot was resealed, the database key in use differed")
      } catch (e: Exception) {
        log("key slots: the open slot could not be resealed")
      }
    }
    session?.wipe()
    session = opened
    return opened
  }

  /** The calculation was typed but "=" never came, or the messenger locked: nothing stays in memory. */
  @Synchronized
  fun discard() {
    candidate?.wipe()
    candidate = null
  }

  /** The messenger locked: the session key goes. */
  @Synchronized
  fun endSession() {
    discard()
    session?.wipe()
    session = null
  }

  /**
   * A database key of the running messenger changed (passphrase change, new database): the open slot is
   * resealed under the session key in the same step. True if the slots hold the new key afterwards.
   */
  @Synchronized
  fun databaseKeyChanged(newKey: String): Boolean {
    val s = session
    if (s == null || !slots.isWellFormed()) {
      log("key slots: database key changed, no session key to reseal")
      return false
    }
    return try {
      slots.resealSlot(s.index, s.kek, newKey, s.flag)
      s.databaseKey = newKey
      log("key slots: the open slot was resealed, the database key changed")
      true
    } catch (e: Exception) {
      log("key slots: the open slot could not be resealed after a database key change")
      false
    }
  }

  /**
   * Setup (first calculation) and change of the calculation of the open root: only the session's
   * slot is resealed, with its flag; the other slot stays byte-identical. A calculation that opens
   * the other slot is refused.
   */
  @Synchronized
  override fun setCode(normalized: String) {
    require(CalculatorCode.isValid(normalized)) { "invalid code" }
    val key = session?.databaseKey ?: databaseKey()
    if (key.isNullOrEmpty()) throw IOException("no database key to keep")
    if (slots.isWellFormed()) {
      val index = session?.index ?: 0
      val flag = session?.flag ?: KeySlots.FLAG_KEEP
      val kek = slots.changeCode(index, normalized, key, flag)
      session?.wipe()
      session = OpenedSlot(key, kek, index, flag)
    } else {
      slots.create(normalized, key)
      val check = slots.open(normalized)
      if (check == null || check.databaseKey != key) {
        check?.wipe()
        slots.delete()
        throw IOException("cannot store the key slots")
      }
      session?.wipe()
      session = check
    }
    legacy.clear()
    legacyCleanup()
  }

  @Synchronized
  override fun clear(): Boolean {
    endSession()
    return slots.delete() && legacy.clear()
  }
}
