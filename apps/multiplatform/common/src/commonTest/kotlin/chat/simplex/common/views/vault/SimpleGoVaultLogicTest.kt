package chat.simplex.common.views.vault

import chat.simplex.common.simplego.VaultArea
import chat.simplex.common.simplego.VaultCleanOutcome
import chat.simplex.common.simplego.VaultFolderEntry
import chat.simplex.common.simplego.VaultKind
import chat.simplex.common.simplego.VaultMarkKind
import chat.simplex.common.simplego.VaultMetaKind
import chat.simplex.common.views.chatlist.ActiveFilter
import chat.simplex.common.views.chatlist.PresetTagKind
import chat.simplex.common.views.chatlist.SimpleGoChatTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** B30: choosing several (the targets of a move, the summary of Clean), the areas, the segments and the sorting of the chat list. */
class SimpleGoVaultLogicTest {
  private fun folder(id: Long, parent: Long?) = VaultFolderEntry(id, VaultArea.PHOTOS, parent, "f$id", false, 0)

  @Test
  fun aFolderCannotMoveIntoItselfOrBelowIt() {
    val folders = listOf(folder(1, null), folder(2, 1), folder(3, 2), folder(4, null), folder(5, 4))
    assertEquals(setOf(1L, 2L, 3L), vaultTargetExcluded(folders, listOf(1L)))
    assertEquals(setOf(2L, 3L, 5L), vaultTargetExcluded(folders, listOf(2L, 5L)))
    // Items only: every folder is a target
    assertEquals(setOf(10L, 11L), vaultTargetExcluded(folders, listOf(10L, 11L)))
  }

  @Test
  fun cleanGivesOneSummaryAndAFailureCountsAsNotPossible() {
    val c = vaultCleanCounts(
      List(12) { VaultCleanOutcome.CLEANED } + List(2) { VaultCleanOutcome.NOTHING } + listOf(VaultCleanOutcome.NOT_POSSIBLE, null)
    )
    assertEquals(VaultCleanCounts(12, 2, 2), c)
  }

  @Test
  fun theHomeHasSevenAreasInTheOrderOfTheGrid() {
    assertEquals(
      listOf(VaultArea.PHOTOS, VaultArea.VIDEOS, VaultArea.AUDIO, VaultArea.VOICE, VaultArea.DOCUMENTS, VaultArea.FILES, VaultArea.NOTES),
      VaultArea.entries
    )
    // The store's section codes
    assertEquals(listOf(0, 1, 5, 4, 6, 3, 2), VaultArea.entries.map { it.code })
    // Thumbnails by default in Photos and Videos, a detail list in the others
    assertEquals(setOf(VaultArea.PHOTOS, VaultArea.VIDEOS), VaultArea.entries.filter { it.thumbnailsByDefault }.toSet())
    assertEquals(VaultKind.DOCUMENT, VaultKind.of(6))
    assertEquals(VaultMarkKind.LOCATION, VaultMarkKind.of(3))
    assertEquals(VaultMarkKind.UNKNOWN, VaultMarkKind.of(9))
    assertEquals(listOf(VaultMetaKind.LOCATION, VaultMetaKind.CAMERA), VaultMetaKind.of(0b101))
  }

  @Test
  fun theSegmentsAreContactsUnreadAndVault() {
    assertEquals(listOf("CONTACTS", "UNREAD", "VAULT"), SimpleGoChatTab.Tab.entries.map { it.name })
    assertEquals(ActiveFilter.PresetTag(PresetTagKind.CONTACTS), SimpleGoChatTab.Tab.CONTACTS.filter)
    assertEquals(ActiveFilter.Unread, SimpleGoChatTab.Tab.UNREAD.filter)
    assertEquals(null, SimpleGoChatTab.Tab.VAULT.filter)
  }

  @Test
  fun contactsAreSortedByTheLastMessageOrByName() {
    // The list's own order is the order of the last message
    val list = listOf(1 to "carol", 2 to "Anna", 3 to "ben")
    assertEquals(listOf(1, 2, 3), SimpleGoChatTab.sorted(list, byName = false) { it.second }.map { it.first })
    // A to Z, case ignored
    assertEquals(listOf("Anna", "ben", "carol"), SimpleGoChatTab.sorted(list, byName = true) { it.second }.map { it.second })
    assertTrue(SimpleGoChatTab.sorted(emptyList<Pair<Int, String>>(), true) { it.second }.isEmpty())
  }
}
