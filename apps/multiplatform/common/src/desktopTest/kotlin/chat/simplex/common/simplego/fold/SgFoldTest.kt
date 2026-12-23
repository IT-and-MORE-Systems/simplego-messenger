package chat.simplex.common.simplego.fold

import chat.simplex.common.model.*
import chat.simplex.common.simplego.fold.SgFoldAct.*
import chat.simplex.res.*
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The contact that folds open by its arrow (B35e): its lines, the ways of deleting and what closes it. */
class SgFoldTest {
  @AfterTest
  fun reset() {
    SgFold.forget()
  }

  private val env = SgFoldEnv(barOn = true, inBar = false, addressShortLinkSet = false, canJoin = true)

  private fun chat(info: ChatInfo, unread: Int = 0, marked: Boolean = false, reports: Int = 0) =
    Chat(remoteHostId = null, chatInfo = info, chatItems = listOf(), chatStats = Chat.ChatStats(unreadCount = unread, unreadChat = marked, reportsCount = reports))

  private fun direct(contact: Contact = Contact.sampleData) = ChatInfo.Direct(contact)

  private fun group(status: GroupMemberStatus, role: GroupMemberRole = GroupMemberRole.Member, relays: Boolean = false) =
    ChatInfo.Group(GroupInfo.sampleData.copy(useRelays = relays, membership = GroupMember.sampleData.copy(memberStatus = status, memberRole = role)), groupChatScope = null)

  private fun acts(chat: Chat, e: SgFoldEnv = env) = sgFoldLines(chat, e).map { it.act }

  private val direct = Contact.sampleData.copy(activeConn = Connection.sampleData.copy(connStatus = ConnStatus.Ready))

  // A contact

  @Test
  fun aConnectedContactHasItsLinesInTheOrderOfTheBriefing() {
    assertEquals(listOf(FAVOURITE, READ, MUTE, INFO, CODE, CLEAR, DELETE_CONTACT), acts(chat(direct(direct))))
  }

  @Test
  fun theFavouriteNeedsTheBarAndSaysWhetherTheContactIsIn() {
    val c = chat(direct(direct))
    assertFalse(FAVOURITE in acts(c, env.copy(barOn = false)))
    val out = sgFoldLines(c, env).first { it.act == FAVOURITE }
    assertEquals(MR.strings.sx_fav_add, out.label)
    assertFalse(out.on)
    val inBar = sgFoldLines(c, env.copy(inBar = true)).first { it.act == FAVOURITE }
    assertEquals(MR.strings.sx_fav_remove, inBar.label)
    assertTrue(inBar.on)
  }

  @Test
  fun readAndMuteSayWhatTheyWouldDo() {
    fun line(c: Chat, act: SgFoldAct) = sgFoldLines(c, env).first { it.act == act }
    assertEquals(MR.strings.sx_fold_mark_unread, line(chat(direct(direct)), READ).label)
    assertEquals(MR.strings.sx_fold_mark_read, line(chat(direct(direct), unread = 3), READ).label)
    assertEquals(MR.strings.sx_fold_mark_read, line(chat(direct(direct), marked = true), READ).label)
    val unmuted = line(chat(direct(direct)), MUTE)
    assertEquals(MR.strings.mute_chat, unmuted.label)
    assertFalse(unmuted.on)
    val muted = line(chat(direct(direct.copy(chatSettings = direct.chatSettings.copy(enableNtfs = MsgFilter.None)))), MUTE)
    assertEquals(MR.strings.unmute_chat, muted.label)
    assertTrue(muted.on)
  }

  @Test
  fun aContactThatIsNotConnectedHasItsPageAndItsDeleting() {
    assertEquals(listOf(INFO, DELETE_CONTACT), acts(chat(direct(Contact.sampleData.copy(activeConn = null)))))
  }

  @Test
  fun onlyTheLastLineOfAContactIsRed() {
    assertEquals(listOf(DELETE_CONTACT), sgFoldLines(chat(direct(direct)), env).filter { it.red }.map { it.act })
  }

  // Requests and pending links

  @Test
  fun aContactRequestIsAcceptedOrRejected() {
    val request = chat(ChatInfo.ContactRequest(UserContactRequest.sampleData))
    assertEquals(listOf(ACCEPT, ACCEPT_INCOGNITO, REJECT), acts(request))
    assertEquals(listOf(ACCEPT, REJECT), acts(request, env.copy(addressShortLinkSet = true)))
    val contact = Contact.sampleData.copy(activeConn = null, contactRequestId = 4)
    assertEquals(listOf(ACCEPT, ACCEPT_INCOGNITO, REJECT), acts(chat(direct(contact))))
  }

  @Test
  fun aContactFromAGroupThatAsksToConnectHasNoIncognitoAndOnlyDeletingOnceTheInvitationIsInvalid() {
    val invitation = GroupDirectInvitation("", fromGroupId_ = 1, fromGroupMemberId_ = 2, fromGroupMemberConnId_ = 3, groupDirectInvStartedConnection = false)
    val asking = Contact.sampleData.copy(activeConn = null, groupDirectInv = invitation)
    assertEquals(listOf(ACCEPT, REJECT), acts(chat(direct(asking))))
    val gone = asking.copy(groupDirectInv = invitation.copy(fromGroupMemberId_ = null))
    assertEquals(listOf(DELETE_CONTACT), acts(chat(direct(gone))))
  }

  @Test
  fun aPendingLinkIsNamedOrDeleted() {
    val c = chat(ChatInfo.ContactConnection(PendingContactConnection.getSampleData()))
    assertEquals(listOf(SET_NAME, DELETE_CONNECTION), acts(c))
    assertTrue(sgFoldLines(c, env).last().red)
  }

  // Groups

  @Test
  fun anInvitationToAGroupIsJoinedOrDeleted() {
    val invited = chat(group(GroupMemberStatus.MemInvited))
    assertEquals(listOf(JOIN, DELETE_GROUP), acts(invited))
    assertEquals(listOf(DELETE_GROUP), acts(invited, env.copy(canJoin = false)))
    assertEquals(listOf(DELETE_GROUP), acts(invited, env.copy(joining = true)))
  }

  @Test
  fun anAcceptedInvitationIsLeftAndDeletedByTheOwner() {
    assertEquals(listOf(LEAVE), acts(chat(group(GroupMemberStatus.MemAccepted))))
    assertEquals(listOf(LEAVE, DELETE_GROUP), acts(chat(group(GroupMemberStatus.MemAccepted, GroupMemberRole.Owner))))
  }

  @Test
  fun aMemberHasTheLinesOfTheMenu() {
    val member = chat(group(GroupMemberStatus.MemComplete))
    assertEquals(listOf(FAVOURITE, READ, MUTE, INFO, CLEAR, LEAVE), acts(member))
    val owner = chat(group(GroupMemberStatus.MemComplete, GroupMemberRole.Owner), reports = 2)
    assertEquals(listOf(FAVOURITE, READ, MUTE, INFO, ARCHIVE_REPORTS, CLEAR, LEAVE, DELETE_GROUP), acts(owner))
    // Leave stands above Delete
    assertEquals(listOf(LEAVE, DELETE_GROUP), sgFoldLines(owner, env).filter { it.red }.map { it.act })
    // A member without the right to moderate archives nothing
    assertFalse(ARCHIVE_REPORTS in acts(chat(group(GroupMemberStatus.MemComplete), reports = 2)))
  }

  @Test
  fun aGroupThatWasLeftIsDeletedAndNotLeft() {
    assertEquals(listOf(FAVOURITE, READ, MUTE, INFO, CLEAR, DELETE_GROUP), acts(chat(group(GroupMemberStatus.MemLeft))))
  }

  @Test
  fun aGroupIsMutedInThreeSteps() {
    fun mute(filter: MsgFilter): SgFoldLine {
      val g = group(GroupMemberStatus.MemComplete).let { it.copy(groupInfo = it.groupInfo.copy(chatSettings = it.groupInfo.chatSettings.copy(enableNtfs = filter))) }
      return sgFoldLines(chat(g), env).first { it.act == MUTE }
    }
    // All -> mentions -> none -> all, with the words of the menu of a group (which has mentions)
    assertEquals(MsgFilter.All.nextMode(true).text(true), mute(MsgFilter.All).label)
    assertEquals(MsgFilter.Mentions.nextMode(true).text(true), mute(MsgFilter.Mentions).label)
    assertEquals(MsgFilter.None.nextMode(true).text(true), mute(MsgFilter.None).label)
    assertFalse(mute(MsgFilter.All).on)
    assertTrue(mute(MsgFilter.Mentions).on)
  }

  @Test
  fun aChannelAndABusinessChatSayTheirWords() {
    val channel = chat(group(GroupMemberStatus.MemComplete, relays = true))
    val lines = sgFoldLines(channel, env)
    assertEquals(MR.strings.sx_fold_channel_info, lines.first { it.act == INFO }.label)
    assertEquals(MR.strings.button_leave_channel, lines.first { it.act == LEAVE }.label)
    val business = group(GroupMemberStatus.MemComplete).let { it.copy(groupInfo = it.groupInfo.copy(businessChat = BusinessChatInfo(BusinessChatType.Business, "b", "c"))) }
    val words = sgFoldLines(chat(business), env)
    assertEquals(MR.strings.sx_fold_chat_info, words.first { it.act == INFO }.label)
    assertEquals(MR.strings.button_leave_chat, words.first { it.act == LEAVE }.label)
  }

  @Test
  fun whatCannotBeReadHasNoLines() {
    assertEquals(emptyList(), acts(chat(ChatInfo.InvalidJSON("x"))))
  }

  // Questions

  @Test
  fun theWaysOfDeletingFollowTheStateOfTheContact() {
    assertEquals(SgAsk.Ways, sgDeleteStart(direct, chatDeleted = false))
    assertEquals(SgAsk.Notify(SgDeleteWay.CONTACT_AND_CHAT), sgDeleteStart(direct, chatDeleted = true))
    assertEquals(SgAsk.Line(DELETE_CONTACT), sgDeleteStart(direct.copy(activeConn = null), chatDeleted = false))
    assertEquals(SgAsk.Line(DELETE_CONTACT), sgDeleteStart(direct.copy(contactStatus = ContactStatus.Deleted), chatDeleted = false))
  }

  @Test
  fun onlyDeletingTheChatAsksOnce() {
    assertEquals(SgAsk.OnlyChat, sgDeleteWay(SgDeleteWay.ONLY_CHAT))
    assertEquals(SgAsk.Notify(SgDeleteWay.CONTACT_KEEP_CHAT), sgDeleteWay(SgDeleteWay.CONTACT_KEEP_CHAT))
    assertEquals(SgAsk.Notify(SgDeleteWay.CONTACT_AND_CHAT), sgDeleteWay(SgDeleteWay.CONTACT_AND_CHAT))
  }

  @Test
  fun everyWayDeletesWhatTheDialogsDelete() {
    assertTrue(sgDeleteMode(SgDeleteWay.ONLY_CHAT, notify = false) is ChatDeleteMode.Messages)
    for (notify in listOf(true, false)) {
      val keep = sgDeleteMode(SgDeleteWay.CONTACT_KEEP_CHAT, notify)
      assertTrue(keep is ChatDeleteMode.Entity && keep.notify == notify)
      val all = sgDeleteMode(SgDeleteWay.CONTACT_AND_CHAT, notify)
      assertTrue(all is ChatDeleteMode.Full && all.notify == notify)
    }
  }

  @Test
  fun theLinesThatAskHaveTheirWords() {
    assertEquals(MR.strings.sx_fold_q_clear to MR.strings.sx_fold_clear, sgQuestion(CLEAR, forAll = false))
    assertEquals(MR.strings.sx_fold_q_reject to MR.strings.reject_contact_button, sgQuestion(REJECT, forAll = false))
    assertEquals(MR.strings.sx_fold_q_delete to MR.strings.delete_verb, sgQuestion(DELETE_CONNECTION, forAll = false))
    assertEquals(MR.strings.sx_fold_q_archive to MR.strings.sx_fold_archive, sgQuestion(ARCHIVE_REPORTS, forAll = false))
    assertEquals(MR.strings.sx_fold_q_leave to MR.strings.leave_group_button, sgQuestion(LEAVE, forAll = false))
    assertEquals(MR.strings.sx_fold_q_delete to MR.strings.delete_verb, sgQuestion(DELETE_GROUP, forAll = false))
    assertEquals(MR.strings.sx_fold_q_delete_all to MR.strings.delete_verb, sgQuestion(DELETE_GROUP, forAll = true))
    assertEquals(MR.strings.sx_fold_q_delete_name to MR.strings.delete_verb, sgQuestion(DELETE_CONTACT, forAll = false))
    assertEquals(listOf(REJECT, DELETE_CONNECTION, ARCHIVE_REPORTS, CLEAR, LEAVE, DELETE_GROUP), SgFoldAct.entries.filter(::sgAsks))
  }

  // One at a time, and what closes it

  private fun target(id: String, user: Long = 1) = SgFoldTarget(null, id, user)
  private val rows = listOf<Pair<Long?, String>>(null to "@1", null to "@2")

  @Test
  fun onlyOneContactIsOpenAtATime() {
    SgFold.arrow(target("@1"), rows)
    assertTrue(SgFold.isOpen(target("@1")))
    assertEquals(rows, SgFold.order.value)
    SgFold.arrow(target("@2"), rows)
    assertTrue(SgFold.isOpen(target("@1")), "the other arrow does nothing while one is open")
  }

  @Test
  fun theArrowTurnsTheMovementRound() {
    SgFold.arrow(target("@1"), rows)
    SgFold.arrow(target("@1"), rows)
    assertFalse(SgFold.open.value)
    assertEquals(target("@1"), SgFold.target.value, "it stays until the movement back has ended")
    SgFold.arrow(target("@2"), rows)
    assertEquals(target("@1"), SgFold.target.value)
    SgFold.arrow(target("@1"), rows)
    assertTrue(SgFold.open.value, "a tap during the way back opens it again")
  }

  @Test
  fun closingDropsEveryQuestionAndEndsWithTheMovement() {
    SgFold.arrow(target("@1"), rows)
    SgFold.ask.value = SgAsk.Ways
    SgFold.close()
    assertNull(SgFold.ask.value)
    SgFold.closed()
    assertNull(SgFold.target.value)
    assertTrue(SgFold.order.value.isEmpty())
  }

  @Test
  fun aChatThatIsGoneOrAnotherProfileClosesItAtOnce() {
    SgFold.arrow(target("@1"), rows)
    SgFold.check(1) { true }
    assertTrue(SgFold.isOpen(target("@1")))
    SgFold.check(1) { false }
    assertNull(SgFold.target.value)
    SgFold.arrow(target("@1"), rows)
    SgFold.check(2) { true }
    assertNull(SgFold.target.value, "another chat profile")
  }

  @Test
  fun afterALockNothingIsLeftAlsoInTheMiddleOfTheMovement() {
    SgFold.arrow(target("@1"), rows)
    SgFold.ask.value = SgAsk.OnlyChat
    SgFold.joining.value = "#1"
    SgFold.notice.value = "gone"
    SgFold.infoPageChatId.value = "#1"
    SgFold.openedForPage = true
    SgFold.searchOnOpen = "@1"
    SgFold.forget()
    assertNull(SgFold.target.value)
    assertFalse(SgFold.open.value)
    assertNull(SgFold.ask.value)
    assertNull(SgFold.joining.value)
    assertNull(SgFold.notice.value)
    assertNull(SgFold.infoPageChatId.value)
    assertFalse(SgFold.openedForPage)
    assertNull(SgFold.searchOnOpen)
    assertTrue(SgFold.order.value.isEmpty())
  }

  @Test
  fun aPageOpenedFromARowStandsForTheOpenConversation() {
    assertNull(SgFold.pageChatId(null))
    SgFold.infoPageChatId.value = "#3"
    assertEquals("#3", SgFold.pageChatId(null))
    assertEquals("@5", SgFold.pageChatId("@5"), "an open conversation counts first")
  }

  // What the line "left the group" brings (section 7)

  @Test
  fun theLineOfSomebodyLeavingKeepsTheNewerGroup() {
    val old = group(GroupMemberStatus.MemComplete)
    val now = old.copy(groupInfo = old.groupInfo.copy(groupSummary = GroupSummary(1), membership = old.groupInfo.membership.copy(memberStatus = GroupMemberStatus.MemLeft)))
    fun item(content: CIContent) = ChatItem.getSampleData().copy(content = content)
    val ownLeft = item(CIContent.SndGroupEventContent(SndGroupEvent.UserLeft()))
    val otherLeft = item(CIContent.RcvGroupEventContent(RcvGroupEvent.MemberLeft()))
    val message = item(CIContent.SndMsgContent(MsgContent.MCText("hi")))
    for (left in listOf(ownLeft, otherLeft)) {
      val kept = sgNewerGroup(old, left) { now } as ChatInfo.Group
      assertEquals(now.groupInfo, kept.groupInfo)
      assertEquals(old, sgNewerGroup(old, left) { null }, "a group the model has not is taken as it comes")
    }
    assertEquals(old, sgNewerGroup(old, message) { now }, "every other line brings the group it carries")
  }
}
