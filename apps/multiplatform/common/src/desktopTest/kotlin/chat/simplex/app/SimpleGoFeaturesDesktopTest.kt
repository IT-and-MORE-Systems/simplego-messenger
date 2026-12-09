package chat.simplex.app

import chat.simplex.common.simplego.SimpleGoFeatureSet
import chat.simplex.common.simplego.SimpleGoFeatures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The desktop keeps upstream's behaviour: every function of the feature set is on. */
class SimpleGoFeaturesDesktopTest {
  @Test
  fun theDesktopKeepsEveryFunction() {
    assertEquals(SimpleGoFeatureSet.DESKTOP, SimpleGoFeatures.current)
    assertTrue(SimpleGoFeatures.linkPreviews)
    assertTrue(SimpleGoFeatures.allLanguages)
    assertTrue(SimpleGoFeatures.themeBuilder)
    assertTrue(SimpleGoFeatures.simplexServices)
    assertTrue(SimpleGoFeatures.useFromDesktop)
  }

  @Test
  fun theDesktopKeepsAStoredLanguage() {
    assertEquals("fr", SimpleGoFeatures.appLanguage("fr"))
    assertEquals("zh-CN", SimpleGoFeatures.appLanguage("zh-CN"))
  }
}
