package chat.simplex.common.helpers

import android.app.Activity
import android.content.res.Configuration
import chat.simplex.common.model.SharedPreference
import chat.simplex.common.platform.androidAppContext
import chat.simplex.common.platform.defaultLocale
import chat.simplex.common.simplego.SimpleGoFeatures
import java.util.*

fun Activity.saveAppLocale(pref: SharedPreference<String?>, languageCode: String? = null) {
  //  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
  //    val localeManager = SimplexApp.context.getSystemService(LocaleManager::class.java)
  //    localeManager.applicationLocales = LocaleList(Locale.forLanguageTag(languageCode ?: return))
  //  } else {
  pref.set(languageCode)
  if (languageCode == null) {
    applyLocale(defaultLocale)
  }
  recreate()
  //  }
}

fun Activity.applyAppLocale(pref: SharedPreference<String?>) {
  //  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
  // SimpleGo: a stored language the app does not have (the phone: English and German only) falls back to English
  val stored = pref.get()
  val lang = SimpleGoFeatures.appLanguage(stored)
  if (lang != stored) pref.set(lang)
  if (lang == null) return
  applyLocale(Locale.forLanguageTag(lang))
  //  }
}

private fun Activity.applyLocale(locale: Locale) {
  Locale.setDefault(locale)
  val appConf = Configuration(androidAppContext.resources.configuration).apply { setLocale(locale) }
  val activityConf = Configuration(resources.configuration).apply { setLocale(locale) }
  androidAppContext = androidAppContext.createConfigurationContext(appConf)
  @Suppress("DEPRECATION")
  resources.updateConfiguration(activityConf, resources.displayMetrics)
}
