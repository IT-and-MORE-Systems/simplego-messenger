package chat.simplex.common.views.newchat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The scanner asks for the camera once; later the button is the way to allow it (B27b). */
class SimpleGoCameraPermissionTest {
  @Test
  fun theFirstOpenAsks() {
    assertTrue(SimpleGoCameraPermission.asksOnOpen(granted = false, askedBefore = false))
  }

  @Test
  fun laterOpensDoNotAskAfterARefusal() {
    assertFalse(SimpleGoCameraPermission.asksOnOpen(granted = false, askedBefore = true))
    assertFalse(SimpleGoCameraPermission.asksOnOpen(granted = true, askedBefore = false))
  }

  @Test
  fun theButtonAsksWhileAndroidStillShowsItsQuestionOtherwiseItOpensTheSettings() {
    assertEquals(SimpleGoCameraPermission.Allow.ASK, SimpleGoCameraPermission.allowAction(askedBefore = false, rationale = false))
    assertEquals(SimpleGoCameraPermission.Allow.ASK, SimpleGoCameraPermission.allowAction(askedBefore = true, rationale = true))
    assertEquals(SimpleGoCameraPermission.Allow.SETTINGS, SimpleGoCameraPermission.allowAction(askedBefore = true, rationale = false))
  }
}
