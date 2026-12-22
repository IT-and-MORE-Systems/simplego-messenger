package chat.simplex.common.views.usersettings

import chat.simplex.common.simplego.apps.SgApps
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Back in the settings leads to where a page was opened (B35b). */
class SimpleGoSettingsNavTest {
  @AfterTest
  fun reset() = SimpleGoSettingsNav.reset()

  @Test
  fun fromTheAppsPageBackClosesTheSettings() {
    for (page in listOf(SimpleGoSettingsPage.APP_INFO, simpleGoAppSettings(SgApps.GROUPS), simpleGoAppSettings(SgApps.TOR))) {
      SimpleGoSettingsNav.reset(page)
      assertEquals(page, SimpleGoSettingsNav.top)
      assertEquals(false, SimpleGoSettingsNav.back())
    }
  }

  @Test
  fun aPageAboveItLeadsBackToItFirst() {
    SimpleGoSettingsNav.reset(SimpleGoSettingsPage.INCOGNITO)
    SimpleGoSettingsNav.push(SimpleGoSettingsPage.CODE_HINT)
    assertEquals(true, SimpleGoSettingsNav.back())
    assertEquals(SimpleGoSettingsPage.INCOGNITO, SimpleGoSettingsNav.top)
    assertEquals(false, SimpleGoSettingsNav.back())
  }

  @Test
  fun fromSettingsAppsBackLeadsToSettingsApps() {
    SimpleGoSettingsNav.reset()
    SimpleGoSettingsNav.push(SimpleGoSettingsPage.APPS)
    SimpleGoSettingsNav.push(simpleGoAppSettings(SgApps.VAULT))
    assertEquals(true, SimpleGoSettingsNav.back())
    assertEquals(SimpleGoSettingsPage.APPS, SimpleGoSettingsNav.top)
    assertEquals(true, SimpleGoSettingsNav.back())
    assertEquals(SimpleGoSettingsPage.MAIN, SimpleGoSettingsNav.top)
    assertEquals(false, SimpleGoSettingsNav.back())
  }
}
