package chat.simplex.common.simplego

import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatItem
import chat.simplex.common.views.chat.ComposeContextItem
import chat.simplex.common.views.chat.ComposePreview
import chat.simplex.common.views.chat.ComposeState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * B32: which messages carry a file and are therefore asked about. On the desktop JVM only: a chat item
 * loads resource strings when its class is first used, which an Android unit test cannot do.
 */
class SimpleGoFileReachForwardTest {
  @Test
  fun aForwardedFileCountsAsAFileJustLikeAnAttachedOne() {
    val compose = ComposeState(useLinkPreviews = false)
    fun forwarding(item: ChatItem) =
      compose.copy(contextItem = ComposeContextItem.ForwardingItems(listOf(item), ChatInfo.Direct.sampleData))
    assertFalse(compose.sendsFile)
    assertTrue(compose.copy(preview = ComposePreview.VoicePreview("voice.m4a", 1000, true)).sendsFile)
    assertTrue(forwarding(ChatItem.getFileMsgContentSample()).sendsFile)
    assertFalse(forwarding(ChatItem.getSampleData()).sendsFile)
  }
}
