package chat.simplex.app

import chat.simplex.common.simplego.SimpleGoFeatureSet
import chat.simplex.common.views.helpers.simpleGoRefusesLink
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which links a platform refuses to open: only SimpleX and Flux sites, only without SimpleX's services. */
class SimpleGoRefusedLinkTest : PlatformTest() {
  @Test
  fun thePhoneRefusesSimplexAndFluxSitesOnly() {
    val phone = SimpleGoFeatureSet.PHONE
    for (uri in listOf("https://simplex.chat/docs/", "https://smp4.simplex.im/a#abc", "https://runonflux.com", "https://xftp1.simplexonflux.com/")) {
      assertTrue(simpleGoRefusesLink(uri, phone), uri)
    }
    for (uri in listOf("https://example.com/page", "https://github.com/simplex-chat/simplex-chat", "tel:+491234", "mailto:chat@simplex.chat")) {
      assertFalse(simpleGoRefusesLink(uri, phone), uri)
    }
  }

  @Test
  fun theDesktopRefusesNoLink() {
    for (uri in listOf("https://simplex.chat/docs/", "https://runonflux.com", "https://example.com/page")) {
      assertFalse(simpleGoRefusesLink(uri, SimpleGoFeatureSet.DESKTOP), uri)
    }
  }
}
