package chat.simplex.common.simplego.home

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.BusinessChatType
import chat.simplex.common.model.ChatInfo

/**
 * The sections of the messenger in the order of their panels (template release 1, section 6): the first three
 * are main views, whose list fills the screen; the others open as a level-2 page from under the section row.
 */
enum class SgSection(val mainView: Boolean) {
  MESSAGES(true),
  CHANNELS(true),
  GROUPS(true),
  VAULT(false),
  APPS(false),
  SPACES(false);

  /** The side a panel comes in from when it replaces [from]: 1 from the right, -1 from the left. */
  fun directionFrom(from: SgSection): Int = if (ordinal >= from.ordinal) 1 else -1
}

/** Where the messenger is: the main view, and the level-2 page above it, if one is open. */
data class SgPlace(val main: SgSection = SgSection.MESSAGES, val page: SgSection? = null) {
  /** The start of the messenger: the private conversations, nothing above them. */
  val isHome: Boolean get() = main == SgSection.MESSAGES && page == null

  /**
   * The tiles of the section row, five with every App on. The main view on screen is never one of them: Messages
   * takes its place. [shown] says whether the App behind a tile is on.
   */
  fun tiles(shown: (SgSection) -> Boolean = { true }): List<SgSection> =
    SgSection.entries.filter { it != SgSection.MESSAGES && (it == main || shown(it)) }.map { if (it == main) SgSection.MESSAGES else it }

  /**
   * A tap on the tile of [section]: a main view comes on screen and closes the page above it; a page opens,
   * takes the place of the open one, or closes when it is open already.
   */
  fun tapped(section: SgSection): SgPlace = when {
    section.mainView -> SgPlace(section)
    page == section -> copy(page = null)
    else -> copy(page = section)
  }

  /**
   * A tap on GO leads home, with [rowOut] the section row out: what lies above the main view closes. From the Groups
   * with nothing above them it opens the menu instead, which starts with "New group" there.
   */
  fun goLeadsHome(rowOut: Boolean): Boolean = rowOut || page != null || (main != SgSection.MESSAGES && main != SgSection.GROUPS)

  /** Where the messenger is once [section] is gone: Messages instead of its view, no page instead of its page. */
  fun without(section: SgSection): SgPlace =
    SgPlace(if (main == section) SgSection.MESSAGES else main, page.takeIf { it != section })
}

/** [SgPlace] of the open messenger. In memory only; every lock puts it back to the start. */
object SgHome {
  val place = mutableStateOf(SgPlace())

  fun tap(section: SgSection) {
    place.value = place.value.tapped(section)
  }

  /** Opens [section] from elsewhere (a notification, "Show in the vault"); an open page stays open. */
  fun open(section: SgSection) {
    place.value = if (section.mainView) SgPlace(section) else place.value.copy(page = section)
  }

  /** GO leads home from everywhere. */
  fun home() {
    place.value = SgPlace()
  }

  /** The App behind [section] was switched off or removed: its view and its page close. */
  fun leave(section: SgSection) {
    place.value = place.value.without(section)
  }

  fun closePage() {
    place.value = place.value.copy(page = null)
  }

  /** Conversations by name (A to Z, case ignored) or, by default, by the last message (the list's own order). */
  fun <T> sorted(items: List<T>, byName: Boolean, name: (T) -> String): List<T> =
    if (byName) items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, name)) else items

  /**
   * The main view [chat] belongs to, or null for what is in no list: the private notes (they are the Vault's
   * "Earlier notes") and what the app cannot read. Messages holds private one-to-one conversations only, with
   * their requests and pending connections.
   */
  fun sectionOf(chat: ChatInfo): SgSection? = when (chat) {
    is ChatInfo.Direct, is ChatInfo.ContactRequest, is ChatInfo.ContactConnection -> SgSection.MESSAGES
    is ChatInfo.Group -> when {
      chat.groupInfo.isChannel -> SgSection.CHANNELS
      // A customer's conversation with a business address is private to the user, as upstream lists it
      chat.groupInfo.businessChat?.chatType == BusinessChatType.Customer -> SgSection.MESSAGES
      else -> SgSection.GROUPS
    }
    else -> null
  }
}
