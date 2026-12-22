package chat.simplex.common.simplego.favourites

import chat.simplex.common.model.*
import chat.simplex.common.simplego.VaultArea
import chat.simplex.common.simplego.apps.SgApps
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The favourites bar and the core's conversations (B35c). On the desktop: a chat of the model needs its resources. */
class SgFavouritesChatsTest {
  private val contact = FavTarget.Contact(7)
  private val group = FavTarget.Group(9)
  private val vault = FavTarget.App(SgApps.VAULT)
  private val groups = FavTarget.App(SgApps.GROUPS)
  private val photos = FavTarget.Area(VaultArea.entries.first().code)

  private fun direct(id: Long, favourite: Boolean = false) = Chat.sampleData.copy(
    chatInfo = ChatInfo.Direct(Contact.sampleData.copy(contactId = id, chatSettings = Contact.sampleData.chatSettings.copy(favorite = favourite)))
  )

  private fun groupChat(id: Long, favourite: Boolean = false, status: GroupMemberStatus = GroupMemberStatus.MemConnected) = Chat.sampleData.copy(
    chatInfo = ChatInfo.Group(
      GroupInfo.sampleData.copy(
        groupId = id,
        membership = GroupInfo.sampleData.membership.copy(memberStatus = status),
        chatSettings = GroupInfo.sampleData.chatSettings.copy(favorite = favourite)
      ),
      groupChatScope = null
    )
  )

  @Test
  fun whatHappenedWhileLockedIsMadeUpFor() {
    val f = Favourites(taken = true, entries = listOf(FavTarget.Chats, contact, group, groups, photos))
    val chats = listOf(direct(7), groupChat(1))
    assertEquals(listOf(FavTarget.Chats, contact, groups, photos), SgFavourites.settled(f, chats).entries)
    // A list that says nothing about what is gone
    assertEquals(f, SgFavourites.settled(f, emptyList()))
  }

  @Test
  fun theMarkedConversationsAreTakenOverOnce() {
    val chats = listOf(groupChat(9, favourite = true), direct(7, favourite = true), direct(8), groupChat(3, favourite = true, status = GroupMemberStatus.MemInvited))
    val once = SgFavourites.settled(Favourites.first { true }, chats)
    assertEquals(listOf(FavTarget.Chats, vault, FavTarget.Apps, group, contact), once.entries, "after the first three, in the order of the list")
    assertTrue(once.taken)
    // Taken out of the bar it stays out, although SimpleX's mark is still there; a later mark changes nothing
    val without = once.without(contact)
    assertEquals(without, SgFavourites.settled(without, chats + direct(11, favourite = true)))
  }

  @Test
  fun whatCanBeAdded() {
    assertEquals(contact, SgFavourites.of(direct(7).chatInfo))
    assertEquals(group, SgFavourites.of(groupChat(9).chatInfo))
    assertEquals(group, SgFavourites.of(groupChat(9, status = GroupMemberStatus.MemLeft).chatInfo))
    assertNull(SgFavourites.of(groupChat(9, status = GroupMemberStatus.MemInvited).chatInfo), "an open invitation")
    assertNull(SgFavourites.of(ChatInfo.ContactRequest.sampleData), "a request")
    assertNull(SgFavourites.of(ChatInfo.Local.sampleData), "the notes")
  }
}
