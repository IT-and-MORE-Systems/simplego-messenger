package chat.simplex.app.setup

import chat.simplex.common.model.SharedPreference
import org.junit.Assert.assertEquals
import org.junit.Test

/** B36: the setup assistant starts in English; after the setup nothing stored means the phone's language. */
class SetupLanguageTest {
  private class Store(var value: String?) {
    val pref = SharedPreference({ value }, { value = it })
  }

  @Test
  fun beforeTheSetupNothingStoredIsEnglish() {
    assertEquals(SetupLanguage.ENGLISH, SetupLanguage.of(null))
    assertEquals(SetupLanguage.GERMAN, SetupLanguage.of("de"))
    assertEquals(SetupLanguage.ENGLISH, SetupLanguage.of("en"))
    assertEquals(SetupLanguage.ENGLISH, SetupLanguage.of("fr"))
  }

  @Test
  fun afterTheSetupNothingStoredFollowsThePhone() {
    assertEquals(SetupLanguage.GERMAN, SetupLanguage.of(null, phone = "de"))
    assertEquals(SetupLanguage.ENGLISH, SetupLanguage.of(null, phone = "en"))
    assertEquals(SetupLanguage.ENGLISH, SetupLanguage.of(null, phone = "fr"))
    // A choice stays, whatever the phone speaks
    assertEquals(SetupLanguage.ENGLISH, SetupLanguage.of("en", phone = "de"))
    assertEquals(SetupLanguage.GERMAN, SetupLanguage.of("de", phone = "en"))
  }

  @Test
  fun theCommitStoresEnglishOnlyWhereNothingIsStored() {
    val fresh = Store(null)
    SetupLanguage.storeDefault(fresh.pref)
    assertEquals("en", fresh.value)
    // A choice of the assistant keeps its effect
    val german = Store("de")
    SetupLanguage.storeDefault(german.pref)
    assertEquals("de", german.value)
  }

  @Test
  fun englishStandsFirstInTheChoice() {
    assertEquals(listOf("en" to "English", "de" to "Deutsch"), SetupLanguage.CHOICES)
  }
}
