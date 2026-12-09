package chat.simplex.common.views.chatlist

import chat.simplex.common.model.MsgContent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The chat list preview of a picture without a caption is "Photo", not its file name (B27b). */
class SimpleGoPreviewTextTest {
  @Test
  fun aPictureWithoutACaptionIsAPhoto() {
    assertTrue(simpleGoUncaptionedPhoto(MsgContent.MCImage("", "")))
    assertTrue(simpleGoUncaptionedPhoto(MsgContent.MCImage("  ", "")))
  }

  @Test
  fun aCaptionedPictureShowsItsCaption() {
    assertFalse(simpleGoUncaptionedPhoto(MsgContent.MCImage("Holiday", "")))
  }

  @Test
  fun voiceMessagesFilesAndTextKeepUpstreamsPreview() {
    assertFalse(simpleGoUncaptionedPhoto(MsgContent.MCVoice("", 5)))
    assertFalse(simpleGoUncaptionedPhoto(MsgContent.MCFile("")))
    assertFalse(simpleGoUncaptionedPhoto(MsgContent.MCVideo("", "", 5)))
    assertFalse(simpleGoUncaptionedPhoto(MsgContent.MCText("hello")))
    assertFalse(simpleGoUncaptionedPhoto(null))
  }
}
