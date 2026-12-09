package chat.simplex.app

import chat.simplex.common.simplego.SimpleGoFeatureSet
import chat.simplex.common.simplego.SimpleGoFeatures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** The phone (B21b): every function of the feature set is off. */
class SimpleGoFeaturesPhoneTest : PlatformTest() {
  @Test
  fun thePhoneSwitchesEveryFunctionOff() {
    assertEquals(SimpleGoFeatureSet.PHONE, SimpleGoFeatures.current)
    assertFalse(SimpleGoFeatures.linkPreviews)
    assertFalse(SimpleGoFeatures.allLanguages)
    assertFalse(SimpleGoFeatures.themeBuilder)
    assertFalse(SimpleGoFeatures.simplexServices)
    assertFalse(SimpleGoFeatures.useFromDesktop)
  }

  @Test
  fun aStoredOtherLanguageFallsBackToEnglishOnThePhone() {
    assertEquals("en", SimpleGoFeatures.appLanguage("fr"))
    assertEquals("de", SimpleGoFeatures.appLanguage("de"))
    assertNull(SimpleGoFeatures.appLanguage(null))
  }
}
