package chat.simplex.app

import chat.simplex.common.simplego.SimpleGoFeatureSet
import chat.simplex.common.simplego.SimpleGoFeatures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rules of the feature set that do not depend on the platform. */
class SimpleGoFeaturesTest {
  @Test
  fun thePhoneSetIsAllOffTheDesktopSetAllOn() {
    val phone = SimpleGoFeatureSet.PHONE
    val desktop = SimpleGoFeatureSet.DESKTOP
    assertEquals(listOf(false, false, false, false, false), listOf(phone.linkPreviews, phone.allLanguages, phone.themeBuilder, phone.simplexServices, phone.useFromDesktop))
    assertEquals(listOf(true, true, true, true, true), listOf(desktop.linkPreviews, desktop.allLanguages, desktop.themeBuilder, desktop.simplexServices, desktop.useFromDesktop))
  }

  @Test
  fun withoutAllLanguagesOnlyEnglishAndGermanRemain() {
    val phone = SimpleGoFeatureSet.PHONE
    assertNull(SimpleGoFeatures.appLanguage(null, phone), "the system default stays the system default")
    assertEquals("en", SimpleGoFeatures.appLanguage("en", phone))
    assertEquals("de", SimpleGoFeatures.appLanguage("de", phone))
    assertEquals("de", SimpleGoFeatures.appLanguage("de-AT", phone))
    for (other in listOf("fr", "ru", "zh-CN", "pt-BR", "", "deu")) {
      assertEquals("en", SimpleGoFeatures.appLanguage(other, phone), other)
    }
  }

  @Test
  fun withAllLanguagesTheStoredLanguageStays() {
    val desktop = SimpleGoFeatureSet.DESKTOP
    for (stored in listOf(null, "en", "de", "fr", "zh-CN")) {
      assertEquals(stored, SimpleGoFeatures.appLanguage(stored, desktop))
    }
  }

  @Test
  fun theHostsOfSimplexAndFluxAreRecognised() {
    for (uri in listOf(
      "https://simplex.chat", "https://simplex.chat/docs/server.html", "https://www.simplex.chat/", "HTTPS://SIMPLEX.CHAT/x",
      "https://smp4.simplex.im/a#abc", "https://runonflux.com", "https://xftp1.simplexonflux.com/", "http://user@simplex.chat:443/x",
    )) assertTrue(SimpleGoFeatures.isSimplexServiceHost(uri), uri)
    for (uri in listOf(
      "https://github.com/simplex-chat/simplex-chat", "https://notsimplex.chat/", "https://simplex.chat.example.com/",
      "https://example.com/?u=https://simplex.chat", "simplex:/contact#abc", "mailto:chat@simplex.chat", "",
    )) assertFalse(SimpleGoFeatures.isSimplexServiceHost(uri), uri)
  }
}
