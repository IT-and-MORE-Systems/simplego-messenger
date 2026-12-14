package chat.simplex.app.unlock

import chat.simplex.app.vault.Vault
import chat.simplex.common.simplego.keyboard.SgEmojiRecent

/**
 * B33: what the own keyboard keeps per profile root, never in plain preferences: the switch "Vibrate on
 * key press" in the root's sealed record ([RootState.typingHapticsOff], on by default) and the Recent
 * emojis in the root's sealed typing file ([ProfileRoots.readRecent]). [session] is null while locked.
 */
class TypingSettings(private val roots: ProfileRoots, private val session: () -> OpenRoot?) {
  val haptics: Vault.RootSwitch get() = Vault.RootSwitch(
    roots, session, { true }, { !it.typingHapticsOff }, { st, on -> st.copy(typingHapticsOff = !on) },
  )

  /** The Recent emojis of the open root, newest first; empty while locked. */
  fun recent(): List<String> = synchronized(roots) {
    val s = session() ?: return emptyList()
    roots.readRecent(s.index, s.databaseKey)
  }

  /** Puts [emoji] first in the open root's Recent and returns the new list, or null while locked. */
  fun addRecent(emoji: String): List<String>? = synchronized(roots) {
    val s = session() ?: return null
    val next = SgEmojiRecent.add(roots.readRecent(s.index, s.databaseKey), emoji)
    roots.writeRecent(s.index, s.databaseKey, next)
    next
  }
}
