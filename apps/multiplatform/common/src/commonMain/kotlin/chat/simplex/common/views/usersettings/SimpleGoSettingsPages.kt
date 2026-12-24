package chat.simplex.common.views.usersettings

import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.simplego.settings.SgAutoLock
import chat.simplex.common.simplego.settings.SgStorage
import chat.simplex.common.simplego.settings.SgTextSizeSetting
import chat.simplex.common.ui.theme.SimpleGoDesignIcons
import chat.simplex.common.ui.theme.SimpleGoIcon
import chat.simplex.common.ui.theme.SimpleGoIcons
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource

/**
 * A settings page that can be in the favourites bar (B36). [id] is what the bar stores: a fixed text of its own,
 * never derived from the order of an enum, so that an entry keeps meaning the same page. [app]: the page is the
 * settings of this App and follows it. [available]: this build has the page.
 */
internal class SettingsFavourite(
  val id: String,
  val page: SimpleGoSettingsPage,
  val name: StringResource,
  val icon: SimpleGoIcon,
  val app: String? = null,
  val available: () -> Boolean = { true },
)

/** Every settings page with a back chevron that has a star: all but App info and the pages of the calculation change. */
internal object SgSettingsPages {
  val all: List<SettingsFavourite> by lazy {
    listOf(
      SettingsFavourite("apps", SimpleGoSettingsPage.APPS, MR.strings.sx_home_apps, SimpleGoDesignIcons.Apps) { SgApps.enabled },
      SettingsFavourite("incognito", SimpleGoSettingsPage.INCOGNITO, MR.strings.sx_app_incognito, SimpleGoDesignIcons.Incognito, app = SgApps.INCOGNITO),
      SettingsFavourite("tor", SimpleGoSettingsPage.TOR, MR.strings.sx_settings_tor, SimpleGoIcons.Tor, app = SgApps.TOR),
      SettingsFavourite("groups", SimpleGoSettingsPage.GROUPS, MR.strings.sx_home_groups, SimpleGoDesignIcons.Groups, app = SgApps.GROUPS),
      SettingsFavourite("vault", SimpleGoSettingsPage.VAULT, MR.strings.sx_vault, SimpleGoDesignIcons.Vault, app = SgApps.VAULT),
      SettingsFavourite("about", SimpleGoSettingsPage.ABOUT, MR.strings.sx_settings_about, SimpleGoIcons.Info),
      SettingsFavourite("typing", SimpleGoSettingsPage.TYPING, MR.strings.sx_typing_title, TypingIcon) { SgTyping.enabled },
      SettingsFavourite("go", SimpleGoSettingsPage.GO, MR.strings.sx_settings_go, GoIcon) { goPageShown() },
      SettingsFavourite("relays", SimpleGoSettingsPage.RELAYS, MR.strings.sx_settings_relays, SimpleGoIcons.Server),
      SettingsFavourite("lock", SimpleGoSettingsPage.LOCK, MR.strings.sx_security_lock_title, SimpleGoIcons.Lock) { SgAutoLock.enabled },
      SettingsFavourite("files", SimpleGoSettingsPage.FILES, MR.strings.sx_settings_files, SimpleGoIcons.File) { filesPageShown() },
      SettingsFavourite("notifications", SimpleGoSettingsPage.NOTIFICATIONS, MR.strings.sx_security_ntf_title, SimpleGoIcons.Bell),
      SettingsFavourite("appearance", SimpleGoSettingsPage.APPEARANCE, MR.strings.sx_settings_appearance, SimpleGoIcons.Eye),
      SettingsFavourite("textsize", SimpleGoSettingsPage.TEXT_SIZE, MR.strings.sx_settings_text_size, TextSizeIcon) { SgTextSizeSetting.enabled },
      SettingsFavourite("language", SimpleGoSettingsPage.LANGUAGE, MR.strings.sx_settings_display_language, SimpleGoIcons.Globe),
      SettingsFavourite("storage", SimpleGoSettingsPage.STORAGE, MR.strings.sx_settings_storage, SimpleGoIcons.Layers) { SgStorage.enabled },
    )
  }

  fun byId(id: String): SettingsFavourite? = all.firstOrNull { it.id == id }

  fun of(page: SimpleGoSettingsPage): SettingsFavourite? = all.firstOrNull { it.page == page }
}
