package chat.simplex.common.views.usersettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.simplego.SimpleGoFeatures
import chat.simplex.common.simplego.SimpleGoRootSwitches
import chat.simplex.common.simplego.SimpleGoVaultSetting
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.simplego.settings.SgAutoLock
import chat.simplex.common.simplego.settings.SgSettingSave
import chat.simplex.common.simplego.settings.SgStorage
import chat.simplex.common.simplego.settings.SgTextSizeSetting
import chat.simplex.common.simplego.text.SgFitText
import chat.simplex.common.simplego.text.SgText
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.formatBytes
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * Settings (B36): the same menu as on the Phone. The first page has the profile, the card "Apps" and three
 * groups; every row says its state in its second line and opens a page. The pages of this file are those of
 * Lock, Files, Notifications, Appearance, Display and language, Storage and Relays.
 */

/** A large and a small "A". */
internal val TextSizeIcon = SimpleGoIcon(1.8f, listOf("M3 19l5-14 5 14M4.8 14h6.4", "M14.5 19l3-8.5 3 8.5M15.6 16h3.8"))

/** One row of the first page: its icon, its title, its state and what it opens. */
internal class SettingsMenuRow(
  val icon: SimpleGoIcon,
  val title: String,
  val line: String,
  val page: SimpleGoSettingsPage,
  val lineColor: Color = SimpleGo.Secondary,
)

/** A group of the first page with its rows; a group without rows is not shown. */
internal class SettingsMenuGroup(val title: String?, val rows: List<SettingsMenuRow>)

/** The card "Apps" and the three groups with the rows of what this build has and the open root keeps. */
@Composable
internal fun settingsMenu(notifications: Boolean): List<SettingsMenuGroup> {
  val tor = torStatus()
  val relays = relaysLine()
  val apps = if (SgApps.enabled) {
    SettingsMenuRow(SimpleGoDesignIcons.Apps, stringResource(MR.strings.sx_home_apps), String.format(stringResource(MR.strings.sx_settings_apps_active), activeApps()), SimpleGoSettingsPage.APPS)
  } else null
  val connection = listOf(
    SettingsMenuRow(SimpleGoIcons.Tor, stringResource(MR.strings.sx_settings_tor), tor.text, SimpleGoSettingsPage.TOR, tor.color),
    SettingsMenuRow(SimpleGoIcons.Server, stringResource(MR.strings.sx_settings_relays), relays, SimpleGoSettingsPage.RELAYS),
  )
  val privacy = listOfNotNull(
    if (SgAutoLock.enabled) {
      SettingsMenuRow(SimpleGoIcons.Lock, stringResource(MR.strings.sx_security_lock_title), autoLockName(SgAutoLock.hard.value || SgAutoLock.deactivated.value), SimpleGoSettingsPage.LOCK)
    } else null,
    if (filesPageShown()) {
      SettingsMenuRow(
        SimpleGoIcons.File, stringResource(MR.strings.sx_settings_files),
        stringResource(if (SimpleGoRootSwitches.metaClean.value) MR.strings.sx_settings_files_removed else MR.strings.sx_settings_files_kept),
        SimpleGoSettingsPage.FILES,
      )
    } else null,
    if (goPageShown()) SettingsMenuRow(GoIcon, stringResource(MR.strings.sx_settings_go), goLine(), SimpleGoSettingsPage.GO) else null,
    SettingsMenuRow(
      SimpleGoIcons.Bell, stringResource(MR.strings.sx_security_ntf_title),
      stringResource(if (notifications) MR.strings.sx_settings_on else MR.strings.sx_settings_off),
      SimpleGoSettingsPage.NOTIFICATIONS,
    ),
  )
  val device = listOfNotNull(
    SettingsMenuRow(SimpleGoIcons.Eye, stringResource(MR.strings.sx_settings_appearance), textSizeLine(), SimpleGoSettingsPage.APPEARANCE),
    if (SgTyping.enabled) {
      SettingsMenuRow(TypingIcon, stringResource(MR.strings.sx_settings_typing), stringResource(MR.strings.sx_settings_typing_line), SimpleGoSettingsPage.TYPING)
    } else null,
    SettingsMenuRow(
      SimpleGoIcons.Globe, stringResource(MR.strings.sx_settings_display_language),
      languageLabel(SimpleGoFeatures.appLanguage(remember { ChatController.appPrefs.appLanguage.state }.value)),
      SimpleGoSettingsPage.LANGUAGE,
    ),
    if (SgStorage.enabled) {
      val size = SgStorage.history.value
      SettingsMenuRow(
        SimpleGoIcons.Layers, stringResource(MR.strings.sx_settings_storage),
        if (size == null) stringResource(MR.strings.sx_settings_storage_history) else String.format(stringResource(MR.strings.sx_settings_storage_line), formatBytes(size)),
        SimpleGoSettingsPage.STORAGE,
      )
    } else null,
    SettingsMenuRow(SimpleGoIcons.Info, stringResource(MR.strings.sx_settings_about_row), stringResource(MR.strings.sx_settings_about_line), SimpleGoSettingsPage.ABOUT),
  )
  return listOf(
    SettingsMenuGroup(null, listOfNotNull(apps)),
    SettingsMenuGroup(stringResource(MR.strings.sx_settings_section_connection), connection),
    SettingsMenuGroup(stringResource(MR.strings.sx_settings_section_privacy), privacy),
    SettingsMenuGroup(stringResource(MR.strings.sx_settings_section_device), device),
  ).filter { it.rows.isNotEmpty() }
}

@Composable
internal fun MainPage(shown: Boolean, bottomInset: Dp) {
  val ntf = rememberSimpleGoNotificationsSwitch()
  // What the second lines say belongs to the open root: read again each time the settings appear
  LaunchedEffect(shown) {
    if (shown) {
      SimpleGoRootSwitches.refresh()
      SgAutoLock.refresh()
      SgStorage.refresh()
    }
  }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_start_settings), back = null) {
    ProfileRow()
    for (group in settingsMenu(ntf.on)) {
      Section(group.title) {
        group.rows.forEachIndexed { i, row ->
          if (i > 0) SettingsDivider()
          SettingsRow(row.icon, row.title, "", chevron = true, subtitle = row.line, subtitleColor = row.lineColor) {
            SimpleGoSettingsNav.push(row.page)
          }
        }
      }
    }
  }
}

/** The Apps in the state "Active", for "%d active": the number the Apps page shows; a required App reads "Required". */
private fun activeApps(): Int = SgApps.carried().count { SgApps.state(it.id) == SgAppState.ACTIVE }

/** Settings > GO exists with the Dock or the connection status. */
internal fun goPageShown(): Boolean = SgDock.enabled || SimpleGoConnectionStatus.enabled

/**
 * The switch "Remove metadata" does something while the Vault files what arrives: also with the Vault switched off,
 * not once it was removed.
 */
internal fun vaultFiles(): Boolean = !SgApps.enabled || SgApps.state(SgApps.VAULT) != SgAppState.ABSENT

internal fun filesPageShown(): Boolean = SimpleGoRootSwitches.enabled && vaultFiles()

/** "Double tap: …" with the function that GO's double tap really runs. */
@Composable
internal fun goLine(): String {
  if (!SgDock.enabled) return stringResource(MR.strings.sx_settings_connection_status)
  val fn = SgDock.slots().doubleTap() ?: return stringResource(MR.strings.sx_settings_go_double_tap_off)
  return String.format(stringResource(MR.strings.sx_settings_go_double_tap_state), fn.label?.let { stringResource(it) } ?: fn.id)
}

@Composable
internal fun textSizeLine(): String = String.format(stringResource(MR.strings.sx_settings_text_size_state), textStepName(SgText.step.value))

@Composable
internal fun autoLockName(deactivated: Boolean): String = stringResource(if (deactivated) MR.strings.sx_dock_deactivated else MR.strings.sx_dock_standby)

/** The second line of Relays on the first page: the count of the last check, the same as the security centre's. */
@Composable
internal fun relaysLine(): String {
  val running = SimpleGoSecurityCentre.runningTor.value
  val result = SimpleGoSecurityCentre.results.value[SecurityCheck.SERVERS] as? SecurityResult.Servers
  return when {
    running || result == null -> stringResource(MR.strings.sx_settings_relays_checking)
    SimpleGoSecurityCentre.torReady.value == false -> stringResource(MR.strings.sx_settings_relays_cant_check)
    else -> String.format(stringResource(MR.strings.sx_security_servers_count), result.reachable, result.total)
  }
}

// Lock

/** A line that is only shown: a title with its second line, no icon, nothing to tap. */
@Composable
internal fun InfoRow(title: String, line: String) {
  Column(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
  ) {
    Text(title, style = simpleGoTextStyle(16f, SimpleGo.Text, lineHeight = 20f / 16f))
    Text(line, style = simpleGoTextStyle(14f, SimpleGo.Secondary, lineHeight = 19f / 14f))
  }
}

/** A choice with a round mark, its title and, if it has one, a second line. */
@Composable
internal fun ChoiceRow(title: String, selected: Boolean, line: String? = null, onClick: () -> Unit) {
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 54.dp)
      .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(title, style = simpleGoTextStyle(16f, SimpleGo.Text, lineHeight = 20f / 16f))
      if (line != null) Text(line, style = simpleGoTextStyle(14f, SimpleGo.Secondary, lineHeight = 19f / 14f))
    }
    RadioMark(selected)
  }
}

/**
 * Settings > Lock: what the automatic lock does, and "Lock now". The page says nothing about GO or the Dock:
 * the value is its own.
 */
@Composable
internal fun LockPage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(shown) { if (shown) SgAutoLock.refresh() }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_security_lock_title), back = back) {
    Section(stringResource(MR.strings.sx_lock_section)) {
      InfoRow(stringResource(MR.strings.sx_lock_when), stringResource(MR.strings.sx_security_lock_ok))
      SettingsDivider(start = 16.dp)
      if (SgAutoLock.hard.value) {
        // Hard mode: every lock is Deactivated, there is nothing to choose
        InfoRow(autoLockName(true), stringResource(MR.strings.sx_lock_deactivated_line))
      } else {
        val deactivated = SgAutoLock.deactivated.value
        ChoiceRow(autoLockName(false), !deactivated, stringResource(MR.strings.sx_lock_standby_line)) { SgAutoLock.set(false) }
        SettingsDivider(start = 16.dp)
        ChoiceRow(autoLockName(true), deactivated, stringResource(MR.strings.sx_lock_deactivated_line)) { SgAutoLock.set(true) }
      }
    }
    SettingsCard {
      SettingsRow(SimpleGoIcons.Lock, stringResource(MR.strings.sx_lock_now), "") { SgAutoLock.lockNow() }
    }
  }
}

// Files

@Composable
internal fun FilesPage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(shown) { if (shown) SimpleGoRootSwitches.refresh() }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_files), back = back) {
    // Removed, the Vault files nothing and there is nothing to clean
    if (filesPageShown()) {
      Section(stringResource(MR.strings.sx_files_section)) {
        val on = SimpleGoRootSwitches.metaClean.value
        SwitchRow(SimpleGoIcons.ShieldCheck, stringResource(MR.strings.sx_files_remove), on, subtitle = stringResource(MR.strings.sx_settings_meta_clean_subtitle)) {
          SimpleGoRootSwitches.setMetaClean(!on)
        }
      }
    }
  }
}

// Notifications

@Composable
internal fun NotificationsPage(bottomInset: Dp, back: () -> Unit) {
  val ntf = rememberSimpleGoNotificationsSwitch()
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_security_ntf_title), back = back) {
    SettingsCard {
      SwitchRow(SimpleGoIcons.Bell, stringResource(MR.strings.sx_security_ntf_title), ntf.on) { ntf.set(!ntf.on) }
      SettingsDivider()
      // What a notification shows: there is only one way here
      InfoRow(stringResource(MR.strings.sx_settings_display), stringResource(MR.strings.sx_settings_display_calculator_only))
    }
  }
}

// Appearance

@Composable
internal fun AppearancePage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(shown) { if (shown) SimpleGoRootSwitches.refresh() }
  val theme = remember { ChatController.appPrefs.currentTheme.state }.value
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_appearance), back = back) {
    SettingsCard {
      if (SgTextSizeSetting.enabled) {
        SettingsRow(TextSizeIcon, stringResource(MR.strings.sx_settings_text_size), "", chevron = true, subtitle = textStepName(SgText.step.value)) {
          SimpleGoSettingsNav.push(SimpleGoSettingsPage.TEXT_SIZE)
        }
        SettingsDivider()
      }
      if (goPageShown()) {
        SettingsRow(GoIcon, stringResource(MR.strings.sx_settings_go), "", chevron = true, subtitle = goLine()) {
          SimpleGoSettingsNav.push(SimpleGoSettingsPage.GO)
        }
        SettingsDivider()
      }
      if (SimpleGoRootSwitches.enabled) {
        SettingsRow(SimpleGoDesignIcons.Lists, stringResource(MR.strings.sx_settings_contacts_sorted), "", chevron = true, subtitle = contactSortLabel(SimpleGoRootSwitches.contactsByName.value)) {
          SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.CONTACT_SORT
        }
        SettingsDivider()
      }
      // B35c: the favourites bar of the open root
      if (SgFavourites.enabled) {
        val on = SgFavourites.barOn()
        SwitchRow(SimpleGoDesignIcons.Star, stringResource(MR.strings.sx_settings_favourites), on, subtitle = stringResource(MR.strings.sx_settings_favourites_text)) { SgFavourites.setOn(!on) }
        SettingsDivider()
      }
      SettingsRow(SimpleGoIcons.Moon, stringResource(MR.strings.sx_settings_theme), "", chevron = true, subtitle = themeLabel(themeMode(theme))) {
        SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.THEME
      }
    }
  }
}

// Display and language

@Composable
internal fun LanguagePage(bottomInset: Dp, back: () -> Unit) {
  val language = SimpleGoFeatures.appLanguage(remember { ChatController.appPrefs.appLanguage.state }.value)
  val setLanguage = rememberSimpleGoLanguageSetter()
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_display_language), back = back) {
    Section(stringResource(MR.strings.sx_settings_section_language)) {
      val choices = listOf<String?>("en", "de", null)
      choices.forEachIndexed { i, code ->
        if (i > 0) SettingsDivider(start = 16.dp)
        ChoiceRow(languageLabel(code), language == code) {
          // A new language makes the activity anew; the settings stay where they are
          if (code != language) SgSettingSave.apply("language", { setLanguage(code) }) { ChatController.appPrefs.appLanguage.get() == code }
        }
      }
    }
  }
}

// Storage

@Composable
internal fun StoragePage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(shown) {
    if (shown) {
      SgStorage.refresh()
      SimpleGoVaultSetting.refresh()
    }
  }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_storage), back = back) {
    SettingsCard {
      val size = SgStorage.history.value
      InfoRow(
        stringResource(MR.strings.sx_settings_storage_history),
        if (size == null) "…" else String.format(stringResource(MR.strings.sx_settings_storage_encrypted), formatBytes(size)),
      )
    }
    // Removed, the Vault takes no copies: there is nothing to switch then
    if (SimpleGoVaultSetting.enabled && vaultFiles()) {
      SettingsCard {
        val on = SimpleGoVaultSetting.on.value
        SwitchRow(SimpleGoIcons.ActSave, stringResource(MR.strings.sx_settings_vault_copy), on, subtitle = stringResource(MR.strings.sx_settings_vault_copy_line)) {
          SimpleGoVaultSetting.set(!on)
        }
      }
    }
  }
}

// Relays

/**
 * A relay: its number, its host and, at the right, its state. The state is as wide as its longest word, so that
 * it breaks only between words; the host, one word, steps its size down before it is cut.
 */
@Composable
private fun RelayRow(title: String, host: String, state: String, color: Color) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    RowIcon(SimpleGoIcons.Server)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(title, style = simpleGoTextStyle(16f, SimpleGo.Text, lineHeight = 20f / 16f))
      SgFitText(host, style = simpleGoTextStyle(14f, SimpleGo.Secondary, lineHeight = 19f / 14f))
    }
    Text(state, Modifier.width(IntrinsicSize.Min), style = simpleGoTextStyle(15f, color, align = TextAlign.End))
  }
}

/**
 * Settings > Relays: every relay the open profile uses with its state, never more of its address than its
 * shortened host. The rows cannot be tapped.
 */
@Composable
internal fun RelaysPage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(shown) { if (shown) SimpleGoSecurityCentre.runTor() }
  val relays = SimpleGoSecurityCentre.relays.value
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_relays), back = back) {
    for ((files, title) in listOf(false to MR.strings.sx_relays_message, true to MR.strings.sx_relays_file)) {
      val rows = relays.filter { it.files == files }
      if (rows.isEmpty()) continue
      Section(stringResource(title)) {
        rows.forEachIndexed { i, relay ->
          if (i > 0) SettingsDivider()
          val (state, color) = when (relay.state) {
            SimpleGoRelayState.CHECKING -> MR.strings.sx_relay_checking to SimpleGo.Secondary
            SimpleGoRelayState.REACHABLE -> MR.strings.sx_relay_reachable to SimpleGo.Gold
            SimpleGoRelayState.NOT_REACHABLE -> MR.strings.sx_security_servers_none to SimpleGo.Warning
            SimpleGoRelayState.CANT_CHECK -> MR.strings.sx_relay_cant_check to SimpleGo.Secondary
          }
          RelayRow(String.format(stringResource(MR.strings.sx_relay_n), i + 1), relay.host, stringResource(state), color)
        }
      }
    }
    Text(
      stringResource(MR.strings.sx_relays_note),
      Modifier.fillMaxWidth().padding(horizontal = 14.dp),
      style = simpleGoTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f)
    )
  }
}
