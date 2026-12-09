package chat.simplex.common.views.chatlist

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When the one-time link board closes by itself and when it asks "Keep unused invitation?" (B27b). */
class SimpleGoLinkBoardRulesTest {
  private val link = ":42"

  @Test
  fun anUnusedLinkAsksOnClosing() {
    assertTrue(SimpleGoLinkBoardRules.asksToKeep(link, handedOver = false, showingConnId = link, showingUsed = false))
    assertFalse(SimpleGoLinkBoardRules.consumed(link, link))
  }

  @Test
  fun aLinkTheContactConnectedOverClosesTheBoardWithoutAQuestion() {
    // Upstream clears the shown invitation when the contact connects (replaceConnReqView)
    assertTrue(SimpleGoLinkBoardRules.consumed(link, null))
    assertFalse(SimpleGoLinkBoardRules.asksToKeep(link, handedOver = false, showingConnId = null, showingUsed = false))
  }

  @Test
  fun anotherShownInvitationMeansTheBoardsLinkIsNoLongerPending() {
    assertTrue(SimpleGoLinkBoardRules.consumed(link, ":43"))
    assertFalse(SimpleGoLinkBoardRules.asksToKeep(link, handedOver = false, showingConnId = ":43", showingUsed = false))
  }

  @Test
  fun aCopiedOrSharedLinkDoesNotAsk() {
    assertFalse(SimpleGoLinkBoardRules.asksToKeep(link, handedOver = true, showingConnId = link, showingUsed = false))
    assertFalse(SimpleGoLinkBoardRules.asksToKeep(link, handedOver = false, showingConnId = link, showingUsed = true))
    assertFalse(SimpleGoLinkBoardRules.consumed(link, link))
  }

  @Test
  fun noLinkYetNeitherClosesNorAsks() {
    assertFalse(SimpleGoLinkBoardRules.consumed(null, null))
    assertFalse(SimpleGoLinkBoardRules.asksToKeep(null, handedOver = false, showingConnId = null, showingUsed = false))
  }
}
