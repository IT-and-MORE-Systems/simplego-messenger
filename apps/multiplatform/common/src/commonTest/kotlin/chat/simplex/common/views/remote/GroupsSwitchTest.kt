package chat.simplex.common.views.remote

import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.Contact
import chat.simplex.common.model.GroupInfo
import chat.simplex.common.model.GroupMember
import chat.simplex.common.model.GroupMemberRole
import chat.simplex.common.model.GroupMemberStatus
import chat.simplex.common.model.NoteFolder
import chat.simplex.common.platform.appPlatform
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Groups are the Groups App on Android, and off on the desktop as before (B35b). These tests run on both, so
 * what is expected of the phone is written with [android].
 */
class GroupsSwitchTest {
  private val android = appPlatform.isAndroid
  private val group = ChatInfo.Group(GroupInfo.sampleData, null)

  @BeforeTest
  fun on() {
    SgApps.enabled = true
  }

  @AfterTest
  fun reset() {
    SgApps.reset()
    SgApps.enabled = false
  }

  private fun load(state: SgAppState) = SgApps.load(SgAppsRecord(mapOf(SgApps.GROUPS to state)))

  @Test
  fun groupsFollowTheirApp() {
    for (state in listOf(SgAppState.ACTIVE, SgAppState.INSTALLED, SgAppState.ABSENT)) {
      load(state)
      val on = state == SgAppState.ACTIVE
      assertEquals(android && on, groupsEnabled, "$state")
      assertEquals(android && on, groupEnabled(GroupInfo.sampleData), "$state")
      assertEquals(android && !on, appBehindIsOff(group), "$state")
      assertEquals(android && !on, silencedByApps(group, groupInvitation = false), "$state: nothing says that something arrived")
      assertEquals(android && !on, silencedByApps(ChatInfo.Direct(Contact.sampleData), groupInvitation = true), "$state: an invitation comes in a private conversation")
    }
  }

  @Test
  fun whileNothingIsKnownGroupsAreOff() {
    SgApps.reset()
    assertFalse(groupsEnabled)
    assertEquals(android, silencedByApps(group, groupInvitation = false))
  }

  @Test
  fun privateConversationsAreNeverSilenced() {
    load(SgAppState.ABSENT)
    val direct = ChatInfo.Direct(Contact.sampleData)
    assertFalse(appBehindIsOff(direct))
    assertFalse(silencedByApps(direct, groupInvitation = false))
  }

  @Test
  fun theNotesFollowTheVault() {
    val notes = ChatInfo.Local(NoteFolder.sampleData)
    load(SgAppState.ACTIVE)
    assertFalse(appBehindIsOff(notes))
    SgApps.load(SgAppsRecord(mapOf(SgApps.VAULT to SgAppState.ABSENT)))
    assertEquals(android, appBehindIsOff(notes))
  }

  @Test
  fun aGroupLosesItsOwnerOnlyIfSomebodyStaysAndNobodyElseOwnsIt() {
    fun member(id: Long, role: GroupMemberRole, status: GroupMemberStatus = GroupMemberStatus.MemComplete) =
      GroupMember.sampleData.copy(groupMemberId = id, memberRole = role, memberStatus = status)
    val me = member(1, GroupMemberRole.Owner, GroupMemberStatus.MemCreator)
    val admin = member(2, GroupMemberRole.Admin)
    assertTrue(losesItsOwner(me, listOf(me, admin)))
    assertFalse(losesItsOwner(me, listOf(me, admin, member(3, GroupMemberRole.Owner))), "another owner stays")
    assertTrue(losesItsOwner(me, listOf(admin, member(3, GroupMemberRole.Owner, GroupMemberStatus.MemLeft))), "the other owner left before")
    assertTrue(losesItsOwner(me, listOf(admin, member(3, GroupMemberRole.Owner, GroupMemberStatus.MemInvited))), "the other owner never joined")
    assertFalse(losesItsOwner(me, listOf(me)), "nobody is left behind")
    assertFalse(losesItsOwner(me, listOf(member(2, GroupMemberRole.Member, GroupMemberStatus.MemRemoved))))
    assertFalse(losesItsOwner(member(1, GroupMemberRole.Admin), listOf(admin)), "never owned")
    assertFalse(losesItsOwner(member(1, GroupMemberRole.Owner, GroupMemberStatus.MemLeft), listOf(admin)), "left before")
    assertTrue(losesItsOwner(me, null), "unknown says rather too much")
  }

  @Test
  fun channelsBusinessChatsAndJoiningByItselfStayOff() {
    assertFalse(CHANNELS_ENABLED)
    assertFalse(BUSINESS_CHATS_ENABLED)
    assertFalse(GROUP_INVITATIONS_AUTO_ACCEPT)
  }
}
