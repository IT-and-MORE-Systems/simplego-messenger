package chat.simplex.app

import chat.simplex.common.model.ChatController.appPrefs
import chat.simplex.common.ui.theme.CurrentColors
import chat.simplex.common.ui.theme.DefaultTheme
import chat.simplex.common.ui.theme.ThemeManager
import kotlin.test.Test
import kotlin.test.assertEquals

class ThemeStateTest {
  // The SimpleGo settings show appPrefs.currentTheme.state: ThemeManager must update that state
  @Test
  fun applyThemeUpdatesTheStoredValueAndTheState() {
    val theme = appPrefs.currentTheme.get()!!
    try {
      for (name in listOf(DefaultTheme.LIGHT.themeName, DefaultTheme.DARK.themeName, DefaultTheme.SYSTEM_THEME_NAME, DefaultTheme.LIGHT.themeName)) {
        ThemeManager.applyTheme(name)
        assertEquals(name, appPrefs.currentTheme.get())
        assertEquals(name, appPrefs.currentTheme.state.value)
        assertEquals(name, CurrentColors.value.name)
      }
    } finally {
      ThemeManager.applyTheme(theme)
    }
  }
}
