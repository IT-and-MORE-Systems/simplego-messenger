package chat.simplex.app

import android.os.Looper
import androidx.compose.ui.platform.UriHandler
import chat.simplex.common.views.chat.item.safeOpenUri
import chat.simplex.common.views.helpers.AlertManager
import chat.simplex.common.views.helpers.openUriCatching
import org.robolectric.Shadows.shadowOf
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The phone (B21b): "Open" on a link to a SimpleX or Flux site opens nothing and shows the alert
 * "This link cannot be opened in SimpleGo."; any other link opens as before.
 */
class SimpleGoRefusedLinkPhoneTest : PlatformTest() {
  private class Recorder : UriHandler {
    val opened = ArrayList<String>()
    override fun openUri(uri: String) {
      opened += uri
    }
  }

  private fun idleMain() = shadowOf(Looper.getMainLooper()).idle()

  @AfterTest
  fun closeAlerts() {
    while (AlertManager.shared.hasAlertsShown()) AlertManager.shared.hideAlert()
  }

  @Test
  fun openOnAMessageLinkToASimplexSiteShowsTheAlertAndOpensNothing() {
    val handler = Recorder()
    // As the "Open" button of the "Open web link?" alert: the action, then hideAlert of that alert
    AlertManager.shared.showAlertMsg("Open web link?")
    safeOpenUri("https://simplex.chat/docs/", handler)
    AlertManager.shared.hideAlert()
    idleMain()
    assertTrue(handler.opened.isEmpty())
    assertTrue(AlertManager.shared.hasAlertsShown(), "the alert stays after the first one is hidden")
    AlertManager.shared.hideAlert()
    assertFalse(AlertManager.shared.hasAlertsShown(), "exactly one alert")
  }

  @Test
  fun openUriCatchingRefusesAFluxSiteTheSameWay() {
    val handler = Recorder()
    handler.openUriCatching("https://runonflux.com")
    idleMain()
    assertTrue(handler.opened.isEmpty())
    assertTrue(AlertManager.shared.hasAlertsShown())
  }

  @Test
  fun anyOtherLinkOpensWithoutAnAlert() {
    val handler = Recorder()
    safeOpenUri("https://example.com/page", handler)
    handler.openUriCatching("https://github.com/IT-and-MORE-Systems/simplego-messenger")
    idleMain()
    assertEquals(listOf("https://example.com/page", "https://github.com/IT-and-MORE-Systems/simplego-messenger"), handler.opened)
    assertFalse(AlertManager.shared.hasAlertsShown())
  }
}
