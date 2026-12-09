package chat.simplex.common.simplego

/**
 * SimpleGo: the functions of the shared code that one platform switches off. Each value is set by
 * the platform ([simpleGoPlatformFeatures]): the phone switches them off, the desktop keeps
 * upstream's behaviour. A function that is off is off where it does its work, not only hidden:
 * every entry point and its backend check the same value.
 */
data class SimpleGoFeatureSet(
  /** Fetching a preview of a link while a message is typed or sent; a received preview is always shown. */
  val linkPreviews: Boolean,
  /** Every language of upstream; without it only English and German (see [SimpleGoFeatures.appLanguage]). */
  val allLanguages: Boolean,
  /** Colour pickers, wallpapers, custom and imported themes, theme export and per-chat or per-profile themes. */
  val themeBuilder: Boolean,
  /** Server operators and their conditions, the SimpleX directory, business chats, "what's new" and links to SimpleX's sites. */
  val simplexServices: Boolean,
  /** "Use from desktop": linking this device to a desktop app as its remote controller. */
  val useFromDesktop: Boolean,
) {
  companion object {
    /** The phone: every function of this set is off. */
    val PHONE = SimpleGoFeatureSet(linkPreviews = false, allLanguages = false, themeBuilder = false, simplexServices = false, useFromDesktop = false)

    /** The desktop: upstream's behaviour, unchanged. */
    val DESKTOP = SimpleGoFeatureSet(linkPreviews = true, allLanguages = true, themeBuilder = true, simplexServices = true, useFromDesktop = true)
  }
}

/** The feature set of this platform. */
internal expect fun simpleGoPlatformFeatures(): SimpleGoFeatureSet

object SimpleGoFeatures {
  val current: SimpleGoFeatureSet = simpleGoPlatformFeatures()

  val linkPreviews: Boolean get() = current.linkPreviews
  val allLanguages: Boolean get() = current.allLanguages
  val themeBuilder: Boolean get() = current.themeBuilder
  val simplexServices: Boolean get() = current.simplexServices
  val useFromDesktop: Boolean get() = current.useFromDesktop

  /** The languages of a platform without [SimpleGoFeatureSet.allLanguages]. */
  val LANGUAGES = listOf("en", "de")

  /**
   * The app language in force for a stored [appLanguage] (null is the system default, which stays).
   * Without all languages a stored German is German, any other stored language falls back to English.
   */
  fun appLanguage(appLanguage: String?, features: SimpleGoFeatureSet = current): String? = when {
    features.allLanguages || appLanguage == null -> appLanguage
    appLanguage == "de" || appLanguage.startsWith("de-") -> "de"
    else -> "en"
  }

  /**
   * True when [uri] goes to a host of SimpleX Chat or of Flux, the operator preset in upstream:
   * simplex.chat, simplex.im, runonflux.com and simplexonflux.com with their subdomains. Without [SimpleGoFeatureSet.simplexServices]
   * the app opens none of them by itself (help texts, conditions, directory, release notes).
   */
  fun isSimplexServiceHost(uri: String): Boolean {
    val host = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#:@]*@)?([^/?#:]+)").find(uri)?.groupValues?.get(2)?.lowercase() ?: return false
    return SERVICE_DOMAINS.any { host == it || host.endsWith(".$it") }
  }

  private val SERVICE_DOMAINS = listOf("simplex.chat", "simplex.im", "runonflux.com", "simplexonflux.com")
}
