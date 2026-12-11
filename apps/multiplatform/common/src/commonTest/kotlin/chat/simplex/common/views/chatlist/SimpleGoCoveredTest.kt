package chat.simplex.common.views.chatlist

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** B32: the chat list is out of the accessibility tree while something lies over it. */
class SimpleGoCoveredTest {
  @Test
  fun theChatListIsReadWhenNothingLiesOverIt() {
    assertFalse(SimpleGoCovered.chatList(conversationOpen = false, board = GoBoard.NONE, vaultPagesOpen = false))
  }

  @Test
  fun anOpenConversationAVaultPageOrACircleBoardCoversIt() {
    assertTrue(SimpleGoCovered.chatList(conversationOpen = true, board = GoBoard.NONE, vaultPagesOpen = false))
    assertTrue(SimpleGoCovered.chatList(conversationOpen = false, board = GoBoard.NONE, vaultPagesOpen = true))
    for (b in listOf(GoBoard.SEARCH, GoBoard.SCAN, GoBoard.LINK)) {
      assertTrue(SimpleGoCovered.chatList(conversationOpen = false, board = b, vaultPagesOpen = false))
    }
  }

  @Test
  fun theMenuAndTheSlidingBoardsMoveTheListAwayInsteadOfCoveringIt() {
    // The list is not composed once it has slid out; during the slide it is still read, which is the visible page
    assertFalse(SimpleGoCovered.chatList(conversationOpen = false, board = GoBoard.SECURITY, vaultPagesOpen = false))
    assertFalse(SimpleGoCovered.chatList(conversationOpen = false, board = GoBoard.SETTINGS, vaultPagesOpen = false))
  }
}
