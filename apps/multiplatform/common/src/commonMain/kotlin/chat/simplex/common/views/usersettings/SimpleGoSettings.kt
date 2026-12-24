package chat.simplex.common.views.usersettings

import chat.simplex.common.simplego.text.SgFitText
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.BuildConfigCommon
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.SimpleGoFeatures
import chat.simplex.common.simplego.SimpleGoRootSwitches
import chat.simplex.common.simplego.SimpleGoVaultSetting
import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.simplego.motion.SgSlide
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.dock.QuickFunctions
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.SimpleGoRoute
import chat.simplex.common.views.chatlist.simpleGoTopPadding
import chat.simplex.common.views.chatlist.simpleGoBelowStatusBar
import chat.simplex.common.views.chatlist.SIMPLEGO_DOCK_HEIGHT
import chat.simplex.common.views.helpers.ModalManager
import chat.simplex.common.views.helpers.openUriCatching
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import chat.simplex.common.views.chatlist.SIMPLEGO_PUBLISHER
import chat.simplex.common.views.chatlist.countText
import chat.simplex.common.views.chatlist.storageSummary
import chat.simplex.common.views.chatlist.simpleGoAppState
import chat.simplex.common.views.chatlist.simpleGoAppVersion
import kotlin.math.hypot
import kotlin.math.max

/** The pages of the SimpleGo settings; [MAIN] is below the others. */
enum class SimpleGoSettingsPage { MAIN, APPS, INCOGNITO, TOR, GROUPS, VAULT, APP_INFO, ABOUT, CODE_HINT, CODE_DONE, TYPING, GO }

/** The settings page of an App: the same one from its menu and from Settings > Apps. */
fun simpleGoAppSettings(id: String): SimpleGoSettingsPage = when (id) {
  SgApps.INCOGNITO -> SimpleGoSettingsPage.INCOGNITO
  SgApps.TOR -> SimpleGoSettingsPage.TOR
  SgApps.GROUPS -> SimpleGoSettingsPage.GROUPS
  SgApps.VAULT -> SimpleGoSettingsPage.VAULT
  else -> SimpleGoSettingsPage.APPS
}

enum class SimpleGoSettingsSheet { NONE, THEME, LANGUAGE, CONTACT_SORT }

/**
 * Where the settings are: the stack of pages and an open sheet. In memory, reset whenever the
 * settings open; GO and back close a sheet first, then a page, then the settings. The first page is
 * [SimpleGoSettingsPage.MAIN] from the menu, and the page of an App from the Apps page.
 */
object SimpleGoSettingsNav {
  val stack = mutableStateListOf(SimpleGoSettingsPage.MAIN)
  val sheet = mutableStateOf(SimpleGoSettingsSheet.NONE)

  /** The App that [SimpleGoSettingsPage.APP_INFO] is about. */
  val infoApp = mutableStateOf(SgApps.VAULT)

  val top: SimpleGoSettingsPage get() = stack.last()

  fun reset(first: SimpleGoSettingsPage = SimpleGoSettingsPage.MAIN) {
    stack.clear()
    stack.add(first)
    sheet.value = SimpleGoSettingsSheet.NONE
  }

  fun push(page: SimpleGoSettingsPage) {
    if (top != page) stack.add(page)
  }

  /** One step back; false when the first page is shown without a sheet: the settings close. */
  fun back(): Boolean {
    if (sheet.value != SimpleGoSettingsSheet.NONE) {
      sheet.value = SimpleGoSettingsSheet.NONE
      return true
    }
    // The calculator is about to take over or hands back: nothing to go back to
    if (SimpleGoCodeChange.phase.value != SimpleGoCodeChange.Phase.IDLE) return true
    if (stack.size <= 1) return false
    // From the done page back to the settings, not to the hint page
    if (top == SimpleGoSettingsPage.CODE_DONE) stack.remove(SimpleGoSettingsPage.CODE_HINT)
    stack.removeAt(stack.lastIndex)
    return true
  }
}

private val RowDivider = Color(0xFF232326)
private val Chevron = Color(0xFF5C5C62)
private val Footnote = Color(0xFF7C7C84)
private val SwitchOff = Color(0xFF2A2A2D)
private val RadioOff = Color(0xFF3A3A3E)
private val CheckButtonBorder = Color(0xFF3A321C)
private val PlateTop = Color(0xFFE2C25A)
private val PlateBottom = Color(0xFFBE9A2C)

private fun <T> knobSpring(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 600f)

/**
 * The SimpleGo settings (Einstellungen14.dc.html, "Stand B14") on Android, from the menu tile
 * "Einstellungen": the main page, the Tor page, About SimpleGo, the sheets for the theme and the
 * language, and the hint and done pages of the code change (Rechnercode.dc.html). Every row is
 * backed by a real setting or state; the read-only rows show what is in force.
 */
@Composable
fun SimpleGoSettingsBoard(shown: Boolean, bottomInset: Dp, close: () -> Unit) {
  val back = { if (!SimpleGoSettingsNav.back()) close() }
  // The last Tor result is the one of the security centre; without one, checks 1 and 2 run
  LaunchedEffect(shown) {
    if (shown && SimpleGoSecurityCentre.results.value[SecurityCheck.TOR] == null) SimpleGoSecurityCentre.runTor()
  }
  BoxWithConstraints(Modifier.fillMaxSize().background(SimpleGo.Background)) {
    val width = maxWidth
    val stack = SimpleGoSettingsNav.stack
    for (page in SimpleGoSettingsPage.entries) {
      PushLayer(page, stack, width) { pageShown ->
        when (page) {
          SimpleGoSettingsPage.MAIN -> MainPage(shown, bottomInset)
          SimpleGoSettingsPage.APPS -> AppsSettingsPage(bottomInset, back)
          SimpleGoSettingsPage.INCOGNITO -> IncognitoSettingsPage(bottomInset, back)
          SimpleGoSettingsPage.TOR -> TorPage(pageShown, bottomInset, back)
          SimpleGoSettingsPage.GROUPS -> GroupsSettingsPage(bottomInset, back)
          SimpleGoSettingsPage.VAULT -> VaultSettingsPage(pageShown, bottomInset, back)
          SimpleGoSettingsPage.APP_INFO -> AppInfoPage(pageShown, bottomInset, back)
          SimpleGoSettingsPage.ABOUT -> AboutPage(bottomInset, back)
          SimpleGoSettingsPage.CODE_HINT -> CodeHintPage(bottomInset, back)
          SimpleGoSettingsPage.CODE_DONE -> CodeDonePage(bottomInset, back)
          SimpleGoSettingsPage.TYPING -> TypingPage(pageShown, bottomInset, back)
          SimpleGoSettingsPage.GO -> GoPage(bottomInset, back)
        }
      }
    }
    SheetLayer(bottomInset)
    CodeChangeCircle()
  }
}

/**
 * One page of the push: it comes in from the right over the page below, which gives way to the
 * left at a third of the distance and darkens; back is the exact reverse.
 */
@Composable
private fun PushLayer(page: SimpleGoSettingsPage, stack: List<SimpleGoSettingsPage>, width: Dp, content: @Composable (shown: Boolean) -> Unit) {
  val inStack = page in stack
  val covered = inStack && stack.last() != page
  val enter = remember { Animatable(if (inStack) 1f else 0f) }
  val cover = remember { Animatable(if (covered) 1f else 0f) }
  // Release 5: a page comes in 760 ms and goes in 680, the one that gives way with it, on the common curve
  LaunchedEffect(inStack) { enter.animateTo(if (inStack) 1f else 0f, tween(if (inStack) SgSlide.PAGE_IN_MS else SgSlide.PAGE_OUT_MS, easing = SgSlide.Curve)) }
  LaunchedEffect(covered) { cover.animateTo(if (covered) 1f else 0f, tween(if (covered) SgSlide.PAGE_IN_MS else SgSlide.PAGE_OUT_MS, easing = SgSlide.Curve)) }
  if (enter.value <= 0f && !inStack) return
  val density = LocalDensity.current
  Box(
    Modifier
      .fillMaxSize()
      .graphicsLayer {
        val w = with(density) { width.toPx() }
        translationX = w * (1f - enter.value) - 0.3f * w * cover.value
        shadowElevation = if (enter.value < 1f) 24f else 0f
      }
      .background(SimpleGo.Background)
  ) {
    content(inStack && !covered)
    // The darkening of a page that gives way
    if (cover.value > 0f) Box(Modifier.matchParentSize().background(SimpleGo.Background.copy(alpha = 0.92f * cover.value)))
  }
}

// The main page

@Composable
private fun MainPage(shown: Boolean, bottomInset: Dp) {
  val ntf = rememberSimpleGoNotificationsSwitch()
  val theme = remember { ChatController.appPrefs.currentTheme.state }.value
  val language = remember { ChatController.appPrefs.appLanguage.state }.value
  // "Contacts sorted by" is the open root's (B30): read again each time the settings appear
  LaunchedEffect(shown) { if (shown) SimpleGoRootSwitches.refresh() }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_start_settings), back = null) {
    ProfileRow()
    // B35: every App has its settings page here; Tor, the calculator's code and the Vault moved there
    if (SgApps.enabled) {
      Section(null) {
        SettingsRow(SimpleGoDesignIcons.Apps, stringResource(MR.strings.sx_home_apps), "", chevron = true) { SimpleGoSettingsNav.push(SimpleGoSettingsPage.APPS) }
      }
    }
    Section(stringResource(MR.strings.sx_settings_section_security)) {
      SettingsRow(SimpleGoIcons.Lock, stringResource(MR.strings.sx_security_lock_title), stringResource(MR.strings.sx_settings_lock_immediately))
    }
    Section(stringResource(MR.strings.sx_settings_section_notifications)) {
      SwitchRow(SimpleGoIcons.Bell, stringResource(MR.strings.sx_security_ntf_title), ntf.on) { ntf.set(!ntf.on) }
      SettingsDivider()
      SettingsRow(SimpleGoIcons.Eye, stringResource(MR.strings.sx_settings_display), stringResource(MR.strings.sx_settings_display_calculator_only))
    }
    Section(stringResource(MR.strings.sx_settings_section_display)) {
      // B34: Settings > GO (Phone handover 16.6), with the switch "Connection status" moved there
      if (SgDock.enabled || SimpleGoConnectionStatus.enabled) {
        SettingsRow(GoIcon, stringResource(MR.strings.sx_settings_go), "", chevron = true, subtitle = stringResource(MR.strings.sx_settings_go_subtitle)) {
          SimpleGoSettingsNav.push(SimpleGoSettingsPage.GO)
        }
        SettingsDivider()
      }
      SettingsRow(SimpleGoIcons.Moon, stringResource(MR.strings.sx_settings_theme), themeLabel(themeMode(theme)), chevron = true) { SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.THEME }
      SettingsDivider()
      SettingsRow(SimpleGoIcons.Globe, stringResource(MR.strings.sx_settings_language), languageLabel(SimpleGoFeatures.appLanguage(language)), chevron = true) { SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.LANGUAGE }
      if (SimpleGoRootSwitches.enabled) {
        SettingsDivider()
        SettingsRow(SimpleGoDesignIcons.Lists, stringResource(MR.strings.sx_settings_contacts_sorted), contactSortLabel(SimpleGoRootSwitches.contactsByName.value), chevron = true) {
          SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.CONTACT_SORT
        }
      }
      // B35c: the favourites bar of the open root
      if (SgFavourites.enabled) {
        val on = SgFavourites.barOn()
        SettingsDivider()
        SwitchRow(SimpleGoDesignIcons.Star, stringResource(MR.strings.sx_settings_favourites), on, subtitle = stringResource(MR.strings.sx_settings_favourites_text)) { SgFavourites.setOn(!on) }
      }
      // B33: the own keyboard (Android only)
      if (SgTyping.enabled) {
        SettingsDivider()
        SettingsRow(TypingIcon, stringResource(MR.strings.sx_settings_typing), "", chevron = true) { SimpleGoSettingsNav.push(SimpleGoSettingsPage.TYPING) }
      }
    }
    Section(stringResource(MR.strings.sx_settings_section_about)) {
      SettingsRow(SimpleGoIcons.Info, stringResource(MR.strings.sx_settings_about), SIMPLEGO_VERSION, chevron = true) { SimpleGoSettingsNav.push(SimpleGoSettingsPage.ABOUT) }
    }
  }
}

// Settings > Apps and the settings page of each App (B35)

/** Every App this build carries with its state; a tap opens its settings page. */
@Composable
private fun AppsSettingsPage(bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(Unit) { SgApps.refresh() }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_home_apps), back = back) {
    SettingsCard {
      SgApps.carried().forEachIndexed { i, app ->
        if (i > 0) SettingsDivider()
        SettingsRow(app.icon, stringResource(app.name), simpleGoAppState(app), chevron = true, subtitle = "$simpleGoAppVersion · $SIMPLEGO_PUBLISHER") {
          SimpleGoSettingsNav.push(simpleGoAppSettings(app.id))
        }
      }
    }
  }
}

/** What the settings of an App that can be switched start with: its switch. */
@Composable
private fun AppSwitch(id: String) {
  val app = SgApps.byId(id) ?: return
  if (!SgApps.canSwitch(id)) return
  val on = SgApps.isOn(id)
  SettingsCard {
    // Its removal is not finished: until then there is nothing to switch
    if (SgApps.isRemoving(id)) ValueRow(stringResource(MR.strings.sx_apps_state), stringResource(MR.strings.sx_apps_state_removing))
    else SwitchRow(app.icon, stringResource(MR.strings.sx_apps_in_use), on) { SgApps.set(id, if (on) SgAppState.INSTALLED else SgAppState.ACTIVE) }
  }
}

/** "App info" from the menu of an App: what it is, not what can be set. */
@Composable
private fun AppInfoPage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  val app = SgApps.byId(SimpleGoSettingsNav.infoApp.value) ?: return
  val state = SgApps.state(app.id)
  val storage by produceState<Long?>(null, app.id, shown, state) {
    value = if (shown) withContext(Dispatchers.IO) { runCatching { SgApps.storage(app.id) }.getOrNull() } else null
  }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_apps_info), back = back) {
    SettingsCard {
      ValueRow(stringResource(MR.strings.sx_apps_name), stringResource(app.name))
      SettingsDivider(start = 16.dp)
      ValueRow(stringResource(MR.strings.sx_apps_version), simpleGoAppVersion)
      SettingsDivider(start = 16.dp)
      ValueRow(stringResource(MR.strings.sx_apps_publisher), SIMPLEGO_PUBLISHER)
      SettingsDivider(start = 16.dp)
      ValueRow(stringResource(MR.strings.sx_apps_state), simpleGoAppState(app))
      SettingsDivider(start = 16.dp)
      // Only the Vault keeps files of its own; the others are part of the messenger and its database
      ValueRow(stringResource(MR.strings.sx_apps_storage), storage?.let { b -> storageSummary(b, "").let { "${countText(it.value, it.decimals)} ${it.unit}" } } ?: stringResource(MR.strings.sx_apps_storage_none))
    }
  }
}

/** Incognito: the code of the calculator. The hints are switched where they are used, in the Dock. */
@Composable
private fun IncognitoSettingsPage(bottomInset: Dp, back: () -> Unit) {
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_app_incognito), back = back) {
    Section(stringResource(MR.strings.sx_settings_section_security)) {
      SettingsRow(SimpleGoIcons.Calculator, stringResource(MR.strings.sx_settings_change_code), "", chevron = true) {
        SimpleGoCodeChange.succeeded.value = false
        SimpleGoSettingsNav.push(SimpleGoSettingsPage.CODE_HINT)
      }
    }
  }
}

/** Groups: its switch; upstream has no defaults for groups to set here. */
@Composable
private fun GroupsSettingsPage(bottomInset: Dp, back: () -> Unit) {
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_home_groups), back = back) { AppSwitch(SgApps.GROUPS) }
}

/** The Vault: the copy of received files (B29) and the metadata switch (B30), the open root's. */
@Composable
private fun VaultSettingsPage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(shown) {
    if (shown) {
      SimpleGoVaultSetting.refresh()
      SimpleGoRootSwitches.refresh()
    }
  }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_vault), back = back) {
    AppSwitch(SgApps.VAULT)
    if (SimpleGoVaultSetting.enabled) {
      Section(stringResource(MR.strings.sx_settings_section_storage)) {
        val copyOn = SimpleGoVaultSetting.on.value
        SwitchRow(SimpleGoIcons.ActSave, stringResource(MR.strings.sx_settings_vault_copy), copyOn) { SimpleGoVaultSetting.set(!copyOn) }
        if (SimpleGoRootSwitches.enabled) {
          SettingsDivider()
          val cleanOn = SimpleGoRootSwitches.metaClean.value
          SwitchRow(SimpleGoIcons.ShieldCheck, stringResource(MR.strings.sx_settings_meta_clean), cleanOn, subtitle = stringResource(MR.strings.sx_settings_meta_clean_subtitle)) {
            SimpleGoRootSwitches.setMetaClean(!cleanOn)
          }
        }
      }
    }
  }
}

private class TorStatus(val text: String, val color: Color)

// Settings > GO (B34)

/** GO between its chevrons. */
private val GoIcon = SimpleGoIcon(1.8f, listOf(SimpleGoDesignIcons.circle(12f, 12f, 5.5f), "M5.5 9L3 12l2.5 3", "M18.5 9l2.5 3-2.5 3"))

/** The functions GO's double tap can run here (16.6): Standby (the default) and Deactivated, as far as they are available. */
private val DOUBLE_TAP_CHOICES = listOf(QuickFunctions.STANDBY, QuickFunctions.DEACTIVATE)

/**
 * Settings > GO (Phone handover 16.6): what GO's double tap runs (stored in the open root's Dock
 * assignment; the automatic lock does the same) and the switch "Connection status", moved here from the
 * appearance section with its key and stored value. "Position of GO" has no backend on Android (the
 * conversation has no Dock), so it is not shown.
 */
@Composable
private fun GoPage(bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(Unit) { SgDock.refresh() }
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_go), back = back) {
    if (SgDock.enabled) {
      val choices = DOUBLE_TAP_CHOICES.mapNotNull { QuickFunctions.byId(it) }.filter { QuickFunctions.available(it, SgDock.environment) }
      val current = SgDock.assignment.value.doubleTap
      if (choices.isNotEmpty()) {
        Section(stringResource(MR.strings.sx_settings_go_double_tap).uppercase(), footnote = stringResource(MR.strings.sx_settings_go_double_tap_note)) {
          choices.forEachIndexed { i, fn ->
            if (i > 0) SettingsDivider(start = 16.dp)
            val on = current == fn.id
            Row(
              Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clickable(role = Role.RadioButton) { if (!on) SgDock.setDoubleTap(fn.id) }
                .padding(horizontal = 16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Text(fn.label?.let { stringResource(it) } ?: fn.id, Modifier.weight(1f), style = simpleGoTextStyle(16f, SimpleGo.Text))
              RadioMark(on)
            }
          }
        }
      }
    }
    if (SimpleGoConnectionStatus.enabled) {
      Section(null, footnote = stringResource(MR.strings.sx_settings_connection_status_note)) {
        val statusOn = SimpleGoConnectionStatus.barSetting.value
        SwitchRow(
          SimpleGoIcons.Signal,
          stringResource(MR.strings.sx_settings_connection_status),
          statusOn,
          subtitle = stringResource(MR.strings.sx_settings_connection_status_subtitle)
        ) { SimpleGoConnectionStatus.setBarSetting(!statusOn) }
      }
    }
  }
}

// The Typing page (B33)

/** A keyboard: the key outline with keys and a space bar. */
private val TypingIcon = SimpleGoIcon(1.8f, listOf("M4 6h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z", "M7 10h.01M10 10h.01M13 10h.01M16 10h.01M7 13.5h.01M17 13.5h.01M9.5 14h5"))

/** The nine rows of "Gestures and shortcuts" (Phone handover 15.6, the ninth with the Android line). */
private val TYPING_ROWS = listOf(
  MR.strings.sx_typing_tap_title to MR.strings.sx_typing_tap_line,
  MR.strings.sx_typing_up_title to MR.strings.sx_typing_up_line,
  MR.strings.sx_typing_down_title to MR.strings.sx_typing_down_line,
  MR.strings.sx_typing_hold_title to MR.strings.sx_typing_hold_line,
  MR.strings.sx_typing_space_title to MR.strings.sx_typing_space_line,
  MR.strings.sx_typing_delete_title to MR.strings.sx_typing_delete_line,
  MR.strings.sx_typing_shift_title to MR.strings.sx_typing_shift_line,
  MR.strings.sx_typing_stop_title to MR.strings.sx_typing_stop_line,
  MR.strings.sx_typing_smiley_title to MR.strings.sx_typing_smiley_line,
)

/**
 * Settings > Typing: the guide to the keyboard's gestures and shortcuts, and the switch "Vibrate on key
 * press" of the open profile root. The rows come in one by one (Phone handover 9.3).
 */
@Composable
private fun TypingPage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  LaunchedEffect(shown) { if (shown) SgTyping.refresh() }
  // A tap ends the rows' movement at once (and still works)
  var settled by remember { mutableStateOf(false) }
  Box(
    Modifier.fillMaxSize().pointerInput(Unit) {
      awaitPointerEventScope {
        while (true) {
          awaitPointerEvent(PointerEventPass.Initial)
          settled = true
        }
      }
    }
  ) {
    PageColumn(bottomInset, title = stringResource(MR.strings.sx_typing_title), back = back) {
      Section(stringResource(MR.strings.sx_typing_section_gestures)) {
        TYPING_ROWS.forEachIndexed { i, (title, line) ->
          if (i > 0) SettingsDivider(start = 14.dp)
          Column(
            Modifier.fillMaxWidth().rowIn(i, shown, settled).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
          ) {
            Text(stringResource(title), style = simpleGoTextStyle(16f, SimpleGo.Text, lineHeight = 20f / 16f))
            Text(stringResource(line), style = simpleGoTextStyle(14f, SimpleGo.Secondary, lineHeight = 19f / 14f))
          }
        }
      }
      Section(stringResource(MR.strings.sx_typing_section_keyboard)) {
        val on = SgTyping.haptics.value
        Box(Modifier.rowIn(TYPING_ROWS.size, shown, settled)) {
          SwitchRow(TypingIcon, stringResource(MR.strings.sx_typing_haptics), on) { SgTyping.setHaptics(!on) }
        }
      }
    }
  }
}

/**
 * A row comes in as every list of the Phone (handover 9.3): alternating from the left and the right by
 * 60 dp, 40 ms apart, fading in 200 ms, at most 400 ms each, on the spring 150 / 0.86. [settled] ends it at once.
 */
@Composable
private fun Modifier.rowIn(index: Int, shown: Boolean, settled: Boolean): Modifier {
  val p = remember { Animatable(0f) }
  val alpha = remember { Animatable(0f) }
  LaunchedEffect(shown, settled) {
    if (!shown) return@LaunchedEffect
    if (settled) {
      p.snapTo(1f)
      alpha.snapTo(1f)
      return@LaunchedEffect
    }
    delay(40L * index)
    kotlinx.coroutines.coroutineScope {
      launch { alpha.animateTo(1f, tween(200)) }
      kotlinx.coroutines.withTimeoutOrNull(400) { p.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 150f)) }
      p.snapTo(1f)
    }
  }
  val density = LocalDensity.current
  val side = if (index % 2 == 0) 1f else -1f
  return graphicsLayer {
    translationX = (1f - p.value) * side * with(density) { 60.dp.toPx() }
    this.alpha = alpha.value
  }
}

/** "Wird geprüft …" while checks 1 and 2 run, else the last result of check 1. */
@Composable
private fun torStatus(): TorStatus {
  val running = SimpleGoSecurityCentre.runningTor.value
  val result = SimpleGoSecurityCentre.results.value[SecurityCheck.TOR]
  return when {
    running || result == null -> TorStatus(stringResource(MR.strings.sx_security_checking), SimpleGo.Secondary)
    result.passed -> TorStatus(stringResource(MR.strings.sx_settings_tor_connected), SimpleGo.Secondary)
    else -> TorStatus(stringResource(MR.strings.sx_settings_tor_no_connection), SimpleGo.Warning)
  }
}

@Composable
private fun ProfileRow() {
  val user = remember { chatModel.currentUser }.value ?: return
  val stopped = chatModel.chatRunning.value == false
  Row(
    Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(enabled = !stopped, role = Role.Button) {
        ModalManager.start.showCustomModal { closeModal -> UserProfileView(chatModel, closeModal) }
      }
      .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Box(
      Modifier.size(56.dp).clip(CircleShape).background(SimpleGo.DiscTop).border(2.dp, SimpleGo.Gold, CircleShape),
      contentAlignment = Alignment.Center
    ) {
      Text(user.displayName.take(1).uppercase(), style = simpleGoTextStyle(22f, SimpleGo.Gold, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(user.displayName, style = simpleGoTextStyle(18f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(stringResource(MR.strings.sx_settings_edit_profile), style = simpleGoTextStyle(13f, SimpleGo.Secondary))
    }
  }
}

private enum class ThemeMode { SYSTEM, LIGHT, DARK }

private fun themeMode(theme: String?): ThemeMode = when (theme) {
  null, DefaultTheme.SYSTEM_THEME_NAME -> ThemeMode.SYSTEM
  DefaultTheme.LIGHT.themeName -> ThemeMode.LIGHT
  else -> ThemeMode.DARK
}

/** The existing theme setting, as the colour mode of the appearance settings sets it. */
private fun applyThemeMode(mode: ThemeMode) {
  ThemeManager.applyTheme(
    when (mode) {
      ThemeMode.SYSTEM -> DefaultTheme.SYSTEM_THEME_NAME
      ThemeMode.LIGHT -> DefaultTheme.LIGHT.themeName
      ThemeMode.DARK -> ChatController.appPrefs.systemDarkTheme.get() ?: DefaultTheme.DARK.themeName
    }
  )
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
  when (mode) {
    ThemeMode.SYSTEM -> MR.strings.sx_settings_theme_system
    ThemeMode.LIGHT -> MR.strings.sx_settings_theme_light
    ThemeMode.DARK -> MR.strings.sx_settings_theme_dark
  }
)

/**
 * The choices of the language sheet: like the phone (no app language stored), English and German,
 * the two languages of SimpleGo. A stored other language counts as English ([SimpleGoFeatures.appLanguage]).
 */
@Composable
private fun languageLabel(code: String?): String = when (code) {
  null -> stringResource(MR.strings.sx_settings_language_system)
  "de" -> "Deutsch"
  else -> "English"
}

// The Tor page

@Composable
private fun TorPage(shown: Boolean, bottomInset: Dp, back: () -> Unit) {
  val tor = torStatus()
  val running = SimpleGoSecurityCentre.runningTor.value
  val results = SimpleGoSecurityCentre.results.value
  val bad = results[SecurityCheck.TOR]?.passed == false || results[SecurityCheck.SERVERS]?.passed == false
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_tor), back = back) {
    // The route plays after the page has arrived
    SimpleGoRoute(Modifier, shown, running, bad, delayMs = 800)
    Section(stringResource(MR.strings.sx_settings_section_connection)) {
      SettingsRow(SimpleGoIcons.Tor, stringResource(MR.strings.sx_settings_tor_status), tor.text, tor.color)
      SettingsDivider()
      SettingsRow(SimpleGoIcons.Layers, stringResource(MR.strings.sx_settings_tor_service), "Orbot")
      SettingsDivider()
      // The network mode, moved here from the main page (B35): shown, not a choice
      val torOnly = remember { SimpleGoSettingsHooks.torOnly() }
      if (torOnly) {
        SettingsRow(SimpleGoIcons.Mode, stringResource(MR.strings.sx_security_mode_title), stringResource(MR.strings.sx_settings_tor_only), valueIcon = SimpleGoIcons.Lock)
      } else {
        SettingsRow(SimpleGoIcons.Mode, stringResource(MR.strings.sx_security_mode_title), stringResource(MR.strings.sx_security_not_as_intended), SimpleGo.Warning)
      }
    }
    Text(
      stringResource(MR.strings.sx_settings_tor_hint),
      Modifier.fillMaxWidth(),
      style = simpleGoTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f, align = TextAlign.Center)
    )
    Box(
      Modifier
        .fillMaxWidth()
        .height(52.dp)
        .clip(RoundedCornerShape(14.dp))
        .border(2.dp, CheckButtonBorder, RoundedCornerShape(14.dp))
        .clickable(enabled = !running, role = Role.Button) { SimpleGoSecurityCentre.runTor() },
      contentAlignment = Alignment.Center
    ) {
      Text(
        stringResource(if (running) MR.strings.sx_security_checking else MR.strings.sx_settings_tor_check),
        style = simpleGoTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold, align = TextAlign.Center),
        maxLines = 1
      )
    }
  }
}

// About SimpleGo

@Composable
private fun AboutPage(bottomInset: Dp, back: () -> Unit) {
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_about), back = back, topGap = 8.dp) {
    Column(
      Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
      SimpleGoMark(88.dp)
      SimpleGoWordmark(30.dp)
    }
    SettingsCard {
      ValueRow(stringResource(MR.strings.sx_settings_about_version), SIMPLEGO_VERSION)
      SettingsDivider(start = 16.dp)
      ValueRow(stringResource(MR.strings.sx_settings_about_base), "SimpleX Chat " + BuildConfigCommon.SIMPLEX_VERSION_NAME)
      SettingsDivider(start = 16.dp)
      ValueRow(stringResource(MR.strings.sx_settings_about_license), "AGPL-3.0")
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      val style = simpleGoTextStyle(13f, SimpleGo.Secondary, lineHeight = 19f / 13f, align = TextAlign.Center)
      Text(stringResource(MR.strings.about_app_license_notice), Modifier.fillMaxWidth(), style = style)
      // The public repository of the source code; a tap opens it in the browser
      val uriHandler = LocalUriHandler.current
      Text(
        stringResource(MR.strings.about_app_source_code),
        Modifier.fillMaxWidth().clickable { uriHandler.openUriCatching("https://github.com/IT-and-MORE-Systems/simplego-messenger") },
        style = style.copy(color = SimpleGo.Gold)
      )
      Text(stringResource(MR.strings.about_app_third_party_notice), Modifier.fillMaxWidth(), style = style)
    }
  }
}

@Composable
private fun ValueRow(title: String, value: String) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Text(title, Modifier.weight(1f), style = simpleGoTextStyle(16f, SimpleGo.Text))
    Text(value, style = simpleGoTextStyle(15f, SimpleGo.Secondary), maxLines = 1)
  }
}

// The code change: hint page and done page

/** Where the plate is, in the board's coordinates: the circle of the calculator opens from there. */
private val platePosition = mutableStateOf(Offset.Zero)

@Composable
private fun CodeHintPage(bottomInset: Dp, back: () -> Unit) {
  CodePane(bottomInset, back = back, plate = stringResource(MR.strings.sx_code_change_open), onPlate = {
    if (SimpleGoCodeChange.phase.value == SimpleGoCodeChange.Phase.IDLE) SimpleGoCodeChange.phase.value = SimpleGoCodeChange.Phase.OPENING
  }) {
    Leuchtring(KeyIcon, 72.dp, iconSize = 32.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
    PaneTitle(stringResource(MR.strings.sx_code_change_title))
    PaneText(stringResource(MR.strings.sx_code_change_text))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SimpleGo.Surface)) {
      StepRow(1, stringResource(MR.strings.sx_code_change_step1), stringResource(MR.strings.sx_code_change_step1_text))
      SettingsDivider(start = 70.dp)
      StepRow(2, stringResource(MR.strings.sx_code_change_step2), stringResource(MR.strings.sx_code_change_step2_text))
      SettingsDivider(start = 70.dp)
      StepRow(3, stringResource(MR.strings.sx_code_change_step3), stringResource(MR.strings.sx_code_change_step3_text))
    }
  }
}

@Composable
private fun CodeDonePage(bottomInset: Dp, back: () -> Unit) {
  CodePane(bottomInset, back = null, plate = stringResource(MR.strings.sx_code_change_done), onPlate = back) {
    Leuchtring(SimpleGoDesignIcons.Check, 96.dp, iconSize = 40.dp, modifier = Modifier.align(Alignment.CenterHorizontally).simpleGoGlow(26.dp, SimpleGo.Gold.copy(alpha = 0.3f)))
    Spacer(Modifier.height(6.dp))
    PaneTitle(stringResource(MR.strings.sx_code_change_done_title))
    PaneText(stringResource(MR.strings.sx_code_change_done_text))
  }
}

private val KeyIcon = SimpleGoIcon(1.8f, listOf(SimpleGoDesignIcons.circle(8f, 14f, 4f), "M11 11l8-8M16 6l2 2M14 8l2 2"))
private val PlateArrow = SimpleGoIcon(2.4f, listOf("M5 12h13M13 6l6 6-6 6"))

/**
 * A pane of Rechnercode.dc.html: the two soft gold lights at the top, the content centred
 * between 112 dp and the plate, the back chevron, and the plate 40 dp above the dock.
 */
@Composable
private fun CodePane(bottomInset: Dp, back: (() -> Unit)?, plate: String, onPlate: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  Box(
    Modifier
      .fillMaxSize()
      .drawBehind {
        for (x in listOf(0.22f, 0.78f)) {
          drawRect(
            Brush.radialGradient(
              listOf(SimpleGo.Gold.copy(alpha = 0.09f), SimpleGo.Gold.copy(alpha = 0f)),
              center = Offset(size.width * x, size.height * 0.16f),
              radius = size.width * 0.7f
            )
          )
        }
      }
  ) {
    Column(
      Modifier
        .fillMaxSize()
        .simpleGoBelowStatusBar()
        .verticalScroll(rememberScrollState())
        .padding(start = 24.dp, end = 24.dp, top = 112.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 98.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
      content = content
    )
    if (back != null) BackButton(back)
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(start = 24.dp, end = 24.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 20.dp)
        .fillMaxWidth()
        .height(58.dp)
        .onGloballyPositioned { platePosition.value = it.boundsInRoot().center }
        .simpleGoGlow(24.dp, SimpleGo.Gold.copy(alpha = 0.22f), CircleShape)
        .clip(CircleShape)
        .background(Brush.verticalGradient(0f to PlateTop, 0.55f to SimpleGo.Gold, 1f to PlateBottom))
        .clickable(role = Role.Button, onClick = onPlate)
        .padding(horizontal = 22.dp),
      contentAlignment = Alignment.Center
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(plate, style = simpleGoTextStyle(17f, SimpleGo.OnGold, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
        SimpleGoIconView(PlateArrow, 18.dp, SimpleGo.OnGold)
      }
    }
  }
}

@Composable
private fun PaneTitle(text: String) {
  Text(text, Modifier.fillMaxWidth(), style = simpleGoTextStyle(28f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 34f / 28f, align = TextAlign.Center))
}

@Composable
private fun PaneText(text: String) {
  Text(text, Modifier.fillMaxWidth(), style = simpleGoTextStyle(15f, SimpleGo.Secondary, lineHeight = 22f / 15f, align = TextAlign.Center))
}

@Composable
private fun StepRow(n: Int, title: String, text: String) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Box(Modifier.size(40.dp).simpleGoGlow(14.dp, SimpleGo.Gold.copy(alpha = 0.25f)).simpleGoDisc().border(2.dp, SimpleGo.Gold, CircleShape), contentAlignment = Alignment.Center) {
      Text(
        n.toString(),
        style = simpleGoTextStyle(18f, SimpleGo.GoldLight, FontWeight.Bold, SpaceGrotesk, align = TextAlign.Center)
          .copy(shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.8f), blurRadius = 20f))
      )
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = simpleGoTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 21f / 16f))
      Text(text, style = simpleGoTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f))
    }
  }
}

/**
 * The calculator opens as a circle from the plate (620 ms, cubic-bezier(.65, 0, .35, 1)) in the
 * light ground of its setup mode, then takes over; when it hands back, the circle closes into
 * the plate (520 ms) over the hint page, or over the done page after a new code was set.
 */
@Composable
private fun CodeChangeCircle() {
  val phase = SimpleGoCodeChange.phase.value
  val p = remember { Animatable(0f) }
  LaunchedEffect(phase) {
    when (phase) {
      SimpleGoCodeChange.Phase.OPENING -> {
        p.animateTo(1f, tween(620, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
        SimpleGoCodeChange.calculatorShown()
      }
      SimpleGoCodeChange.Phase.IN_CALCULATOR -> p.snapTo(1f)
      SimpleGoCodeChange.Phase.CLOSING -> {
        if (SimpleGoCodeChange.succeeded.value && SimpleGoSettingsNav.top == SimpleGoSettingsPage.CODE_HINT) {
          SimpleGoSettingsNav.stack.add(SimpleGoSettingsPage.CODE_DONE)
        }
        p.snapTo(1f)
        p.animateTo(0f, tween(520, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
        SimpleGoCodeChange.closed()
      }
      SimpleGoCodeChange.Phase.IDLE -> p.snapTo(0f)
    }
  }
  if (p.value <= 0f) return
  val centre = platePosition.value
  Box(
    Modifier
      .fillMaxSize()
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
      .drawBehind {
        val far = max(max(hypot(centre.x, centre.y), hypot(size.width - centre.x, centre.y)), max(hypot(centre.x, size.height - centre.y), hypot(size.width - centre.x, size.height - centre.y)))
        drawCircle(Color.White, radius = far * p.value, center = centre)
      }
  )
}

// Sheets

@Composable
private fun SheetLayer(bottomInset: Dp) {
  val sheet = SimpleGoSettingsNav.sheet.value
  val dim by animateFloatAsState(if (sheet != SimpleGoSettingsSheet.NONE) 1f else 0f, tween(220), label = "dim")
  if (dim > 0f) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { alpha = dim }
        .background(Color(0x99050506))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.NONE }
    )
  }
  val theme = remember { ChatController.appPrefs.currentTheme.state }.value
  val language = remember { ChatController.appPrefs.appLanguage.state }.value
  val setLanguage = rememberSimpleGoLanguageSetter()
  ChoiceSheet(
    sheet == SimpleGoSettingsSheet.THEME, bottomInset, stringResource(MR.strings.sx_settings_theme),
    ThemeMode.entries.map { it to themeLabel(it) }, themeMode(theme)
  ) { applyThemeMode(it) }
  ChoiceSheet(
    sheet == SimpleGoSettingsSheet.LANGUAGE, bottomInset, stringResource(MR.strings.sx_settings_language),
    listOf<String?>(null, "en", "de").map { it to languageLabel(it) }, SimpleGoFeatures.appLanguage(language)
  ) { if (it != SimpleGoFeatures.appLanguage(language)) setLanguage(it) }
  ChoiceSheet(
    sheet == SimpleGoSettingsSheet.CONTACT_SORT, bottomInset, stringResource(MR.strings.sx_settings_contacts_sorted),
    listOf(false, true).map { it to contactSortLabel(it) }, SimpleGoRootSwitches.contactsByName.value
  ) { if (it != SimpleGoRootSwitches.contactsByName.value) SimpleGoRootSwitches.setContactsByName(it) }
}

/** "Last message" (by default) or "Name (A-Z)". */
@Composable
private fun contactSortLabel(byName: Boolean): String = stringResource(if (byName) MR.strings.sx_settings_sort_name else MR.strings.sx_settings_sort_last_message)

private class Picked<T>(val value: T)

/**
 * A sheet of the design: it slides up 40 dp and fades in with the stage spring just above the dock,
 * a title and the options with a round mark; a choice closes it after 280 ms.
 */
@Composable
private fun <T> ChoiceSheet(open: Boolean, bottomInset: Dp, title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
  val p by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 1f, stiffness = 260f), label = "sheet")
  if (p <= 0.001f && !open) return
  // The choice in a box: an option may be null (the language of the phone)
  var picked by remember(open) { mutableStateOf<Picked<T>?>(null) }
  LaunchedEffect(picked) {
    val choice = picked ?: return@LaunchedEffect
    delay(280)
    SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.NONE
    // After the sheet is closed: a new language recreates the activity, which would end this effect
    onPick(choice.value)
  }
  val density = LocalDensity.current
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    Column(
      Modifier
        // Above the dock, which is drawn over every board (in the design it overlaps the dock's edge by 12 px)
        .padding(start = 12.dp, end = 12.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 12.dp)
        .fillMaxWidth()
        .graphicsLayer {
          translationY = (1f - p) * with(density) { 40.dp.toPx() }
          alpha = p.coerceIn(0f, 1f)
        }
        .clip(RoundedCornerShape(24.dp))
        .background(SimpleGo.Sheet)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        .padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(title, Modifier.fillMaxWidth(), style = simpleGoTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f, align = TextAlign.Center))
      Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SimpleGo.Surface)) {
        options.forEachIndexed { i, (value, label) ->
          if (i > 0) SettingsDivider(start = 16.dp)
          val on = picked.let { if (it != null) it.value else selected } == value
          Row(
            Modifier
              .fillMaxWidth()
              .heightIn(min = 54.dp)
              .clickable(enabled = picked == null, role = Role.RadioButton) { picked = Picked(value) }
              .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Text(label, Modifier.weight(1f), style = simpleGoTextStyle(16f, SimpleGo.Text))
            RadioMark(on)
          }
        }
      }
    }
  }
}

@Composable
private fun RadioMark(on: Boolean) {
  val bg by animateColorAsState(if (on) SimpleGo.Gold else Color.Transparent, tween(200), label = "radioBg")
  val border by animateColorAsState(if (on) SimpleGo.Gold else RadioOff, tween(200), label = "radioBorder")
  val scale by animateFloatAsState(if (on) 1f else 0.4f, knobSpring(), label = "radioScale")
  val alpha by animateFloatAsState(if (on) 1f else 0f, tween(160), label = "radioAlpha")
  Box(
    Modifier
      .size(24.dp)
      .then(if (on) Modifier.simpleGoGlow(10.dp, SimpleGo.Gold.copy(alpha = 0.5f)) else Modifier)
      .clip(CircleShape)
      .background(bg)
      .border(2.dp, border, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    SimpleGoIconView(SimpleGoIcons.CheckSmall, 14.dp, SimpleGo.OnGold, Modifier.graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha })
  }
}

// Building blocks

/** Where the line of the title and the back chevron starts: 48 dp in the design, and never higher than the status bar allows the title. */
@Composable
private fun headerLineTop(): Dp = simpleGoTopPadding(56.dp) - 8.dp

/** The height of that line; both stand in its middle, whatever the text size is. */
private val HEADER_LINE = 44.dp

/** A page: the title (with the back chevron on subpages), the content below, above the dock. */
@Composable
internal fun PageColumn(bottomInset: Dp, title: String, back: (() -> Unit)?, topGap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
  Box(Modifier.fillMaxSize()) {
    Column(
      Modifier
        .fillMaxSize()
        .simpleGoBelowStatusBar()
        .verticalScroll(rememberScrollState())
        .padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset)
    ) {
      Box(Modifier.fillMaxWidth().padding(top = headerLineTop(), bottom = 8.dp).height(HEADER_LINE), contentAlignment = Alignment.Center) {
        Text(title, Modifier.fillMaxWidth().padding(horizontal = 60.dp), style = simpleGoTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, align = TextAlign.Center), maxLines = 1)
      }
      Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = topGap, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        content = content
      )
    }
    if (back != null) BackButton(back)
  }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
  val description = stringResource(MR.strings.sx_settings_back)
  Box(
    Modifier
      .padding(start = 10.dp, top = headerLineTop())
      .size(HEADER_LINE)
      .clip(CircleShape)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center
  ) {
    SimpleGoIconView(SimpleGoIcons.BackChevron, 20.dp, SimpleGo.Gold)
  }
}

@Composable
private fun Section(title: String?, footnote: String? = null, content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (title != null) Text(title, Modifier.padding(start = 14.dp), style = simpleGoTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, letterSpacing = androidx.compose.ui.unit.TextUnit(0.05f, androidx.compose.ui.unit.TextUnitType.Em)))
    SettingsCard(content)
    // A note under the card (ConnSetting.dc.html: 13 px, a step dimmer than the secondary text)
    if (footnote != null) Text(footnote, Modifier.padding(horizontal = 14.dp), style = simpleGoTextStyle(13f, Footnote, lineHeight = 18f / 13f))
  }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SimpleGo.Surface), content = content)
}

@Composable
private fun SettingsDivider(start: Dp = 58.dp) {
  Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(RowDivider))
}

@Composable
private fun RowIcon(icon: SimpleGoIcon) {
  Box(
    Modifier
      .size(34.dp)
      .simpleGoGlow(10.dp, SimpleGo.Gold.copy(alpha = 0.22f))
      .simpleGoDisc()
      .border(2.dp, SimpleGo.Gold, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    GlowingLineIcon(icon, 18.dp, SimpleGo.GoldLight)
  }
}

@Composable
private fun SettingsRow(
  icon: SimpleGoIcon,
  title: String,
  value: String,
  valueColor: Color = SimpleGo.Secondary,
  chevron: Boolean = false,
  valueIcon: SimpleGoIcon? = null,
  subtitle: String? = null,
  onClick: (() -> Unit)? = null,
) {
  val color by animateColorAsState(valueColor, tween(300), label = "rowValue")
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
      .padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    RowIcon(icon)
    TitleBesideValue(
      Modifier.weight(1f),
      title = {
        if (subtitle == null) {
          Text(title, Modifier.padding(vertical = 8.dp), style = simpleGoTextStyle(16f, SimpleGo.Text))
        } else {
          Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = simpleGoTextStyle(16f, SimpleGo.Text, lineHeight = 20f / 16f))
            Text(subtitle, style = simpleGoTextStyle(14f, SimpleGo.Secondary, lineHeight = 19f / 14f))
          }
        }
      },
      value = {
        if (value.isNotEmpty() || valueIcon != null) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (valueIcon != null) SimpleGoIconView(valueIcon, 14.dp, SimpleGo.Gold)
            SgFitText(value, style = simpleGoTextStyle(15f, color), maxLines = 2)
          }
        }
      }
    )
    if (chevron) SimpleGoIconView(SimpleGoIcons.RowChevron, 14.dp, Chevron)
  }
}

/**
 * The title of a row with its value at the right. The value gives way (two lines, then smaller) before the title
 * would break inside a word (B35e: "Über SimpleGo" beside the version).
 */
@Composable
private fun TitleBesideValue(modifier: Modifier, title: @Composable () -> Unit, value: @Composable () -> Unit) {
  Layout(contents = listOf(title, value), modifier = modifier) { (titles, values), constraints ->
    val gap = if (values.isEmpty()) 0 else 12.dp.roundToPx()
    val longestWord = titles.first().minIntrinsicWidth(constraints.maxHeight)
    val room = (constraints.maxWidth - longestWord - gap).coerceAtLeast(constraints.maxWidth / 3)
    val v = values.firstOrNull()?.measure(Constraints(maxWidth = room))
    val t = titles.first().measure(Constraints(maxWidth = (constraints.maxWidth - (v?.width ?: 0) - gap).coerceAtLeast(0)))
    val height = maxOf(t.height, v?.height ?: 0)
    layout(constraints.maxWidth, height) {
      t.placeRelative(0, (height - t.height) / 2)
      v?.placeRelative(constraints.maxWidth - v.width, (height - v.height) / 2)
    }
  }
}

@Composable
private fun SwitchRow(icon: SimpleGoIcon, title: String, on: Boolean, subtitle: String? = null, onToggle: () -> Unit) {
  val bg by animateColorAsState(if (on) SimpleGo.Gold else SwitchOff, tween(220), label = "switchBg")
  val x by animateDpAsState(if (on) 20.dp else 0.dp, knobSpring(), label = "switchKnob")
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .clickable(role = Role.Switch, onClick = onToggle)
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    RowIcon(icon)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(title, style = simpleGoTextStyle(16f, SimpleGo.Text, lineHeight = 20f / 16f))
      // The design's row subtitle: 14 px in the secondary text colour
      if (subtitle != null) Text(subtitle, style = simpleGoTextStyle(14f, SimpleGo.Secondary, lineHeight = 19f / 14f))
    }
    Box(Modifier.size(51.dp, 31.dp).clip(RoundedCornerShape(16.dp)).background(bg)) {
      Box(
        Modifier
          .padding(start = 2.dp + x, top = 2.dp)
          .size(27.dp)
          .simpleGoGlow(6.dp, Color.Black.copy(alpha = 0.35f))
          .clip(CircleShape)
          .background(SimpleGo.Text)
      )
    }
  }
}
