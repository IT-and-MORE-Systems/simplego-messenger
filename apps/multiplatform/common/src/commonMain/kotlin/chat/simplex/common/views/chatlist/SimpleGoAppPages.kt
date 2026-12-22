package chat.simplex.common.views.chatlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.GroupInfo
import chat.simplex.common.platform.appVersionInfo
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.SimpleGoVault
import chat.simplex.common.simplego.apps.SgApp
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.favourites.FavTarget
import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.simplego.ui.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.AlertManager
import chat.simplex.common.views.helpers.generalGetString
import chat.simplex.common.views.helpers.withBGApi
import chat.simplex.common.views.remote.groupsLeftWithoutOwner
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Who publishes the Apps that come with the messenger. */
const val SIMPLEGO_PUBLISHER = "SimpleGo"

/** The version of the Apps that come with the messenger: they are part of its build. */
val simpleGoAppVersion: String get() = appVersionInfo.first.replace('-', ' ')

@Composable
private fun simpleGoAppState(state: SgAppState): String = stringResource(
  when (state) {
    SgAppState.ACTIVE -> MR.strings.sx_apps_state_active
    SgAppState.REQUIRED -> MR.strings.sx_apps_state_required
    SgAppState.INSTALLED -> MR.strings.sx_apps_state_off
    SgAppState.ABSENT -> MR.strings.sx_apps_state_removed
  }
)

/** The state of [app] in words: an App that is removed but not all gone yet says so. */
@Composable
fun simpleGoAppState(app: SgApp): String =
  if (SgApps.isRemoving(app.id)) stringResource(MR.strings.sx_apps_state_removing) else simpleGoAppState(SgApps.state(app.id))

/** Bytes for the summary row: whole MB, from 1000 MB on GB with one digit. */
internal fun storageSummary(bytes: Long, label: String): SgSummary {
  val mb = bytes / 1_000_000.0
  return if (mb < 999.5) SgSummary(mb.roundToInt(), label, "MB") else SgSummary((mb / 100).roundToInt(), label, "GB", decimals = 1)
}

/**
 * Asks before an App is switched off or removed, with what is true for that App. Switched off, an App keeps all it
 * has; removing it deletes everything in it, the files of the Vault or the groups, which this phone leaves: that is a
 * warning over the whole screen, not a question.
 */
fun askToSwitchAppOff(app: SgApp, state: SgAppState) {
  val remove = state == SgAppState.ABSENT
  if (remove && SgApps.isRemoving(app.id)) return
  val title = String.format(generalGetString(if (remove) MR.strings.sx_apps_remove_title else MR.strings.sx_apps_deactivate_title), generalGetString(app.name))
  if (remove) {
    fun warn(text: String) {
      SgWarnings.open.value = SgWarning(title, text, generalGetString(MR.strings.sx_apps_remove)) { SgApps.set(app.id, state) }
    }
    if (app.id == SgApps.VAULT) warn(generalGetString(MR.strings.sx_apps_remove_vault_text))
    else withBGApi {
      val ownerless = groupsLeftWithoutOwner()
      withContext(Dispatchers.Main) { warn(removeGroupsText(ownerless)) }
    }
    return
  }
  AlertManager.shared.showAlertDialog(
    title = title,
    text = generalGetString(
      when {
        app.id == SgApps.VAULT -> MR.strings.sx_apps_vault_off_text
        else -> MR.strings.sx_apps_groups_off_text
      }
    ),
    confirmText = generalGetString(MR.strings.sx_apps_deactivate),
    onConfirm = { SgApps.set(app.id, state) },
  )
}

/** What removing the Groups does, and with [ownerless] groups what becomes of those. */
private fun removeGroupsText(ownerless: Int): String {
  val text = generalGetString(MR.strings.sx_apps_groups_remove_text)
  return when (ownerless) {
    0 -> text
    1 -> text + "\n\n" + generalGetString(MR.strings.sx_apps_groups_ownerless_one)
    else -> text + "\n\n" + String.format(generalGetString(MR.strings.sx_apps_groups_ownerless), ownerless)
  }
}

/**
 * The menu of an App, from a long press on its cell or its tile. An App that is off has nothing to open; one that
 * is required can be neither switched off nor removed.
 */
fun simpleGoAppMenu(app: SgApp, open: () -> Unit, settings: () -> Unit, info: () -> Unit) = SgMenu(title = { stringResource(app.name) }) {
  val on = SgApps.isOn(app.id)
  buildList {
    if (on) add(SgMenuEntry("open", app.icon, stringResource(MR.strings.sx_apps_open), opens = true, run = open))
    add(SgMenuEntry("settings", SimpleGoDesignIcons.Settings, stringResource(MR.strings.sx_apps_settings), opens = true, run = settings))
    add(SgMenuEntry("info", SimpleGoIcons.Info, stringResource(MR.strings.sx_apps_info), opens = true, run = info))
    // The bar shows an App while it is on
    if (on) simpleGoFavouriteEntry(FavTarget.App(app.id))?.let(::add)
    if (SgApps.canSwitch(app.id)) {
      if (on) add(SgMenuEntry("off", SimpleGoDesignIcons.Power, stringResource(MR.strings.sx_apps_deactivate)) { askToSwitchAppOff(app, SgAppState.INSTALLED) })
      else add(SgMenuEntry("on", SimpleGoDesignIcons.Power, stringResource(MR.strings.sx_apps_activate)) { SgApps.set(app.id, SgAppState.ACTIVE) })
      add(SgMenuEntry("remove", SimpleGoDesignIcons.Trash, stringResource(MR.strings.sx_apps_remove), danger = true) { askToSwitchAppOff(app, SgAppState.ABSENT) })
    }
  }
}

/** "Manage": the order of the Apps page, and the settings of each App on it. */
private fun manageMenu(settings: (SgApp) -> Unit) = SgMenu({ stringResource(MR.strings.sx_apps_manage) }, { stringResource(MR.strings.sx_apps_manage_text) }) {
  listOf(SgMenuEntry("order", SimpleGoDesignIcons.Lists, stringResource(MR.strings.sx_apps_order), opens = true) { SgMenus.show(orderMenu()) }) +
    SgApps.installed().map { app ->
      SgMenuEntry(app.id, app.icon, String.format(stringResource(MR.strings.sx_apps_settings_of), stringResource(app.name)), opens = true) { settings(app) }
    }
}

/** "Order": a tap puts an App first; the menu stays, so that the next tap can follow. */
private fun orderMenu() = SgMenu({ stringResource(MR.strings.sx_apps_order) }, { stringResource(MR.strings.sx_apps_order_text) }) {
  SgApps.installed().map { app -> SgMenuEntry(app.id, app.icon, stringResource(app.name), keepsOpen = true) { SgApps.putFirst(app.id) } }
}

/**
 * The Apps page: every App on this phone in the user's order with its state and its switch. A tap on the cell
 * opens the App; one without a view of its own opens its settings. A long press opens its menu. "Updates" and
 * "Store" say that they are to come: [notice] shows it.
 */
@Composable
fun SimpleGoAppsPage(entrance: Boolean, u: Dp, open: (SgApp) -> Unit, settings: (SgApp) -> Unit, info: (SgApp) -> Unit, notice: (String) -> Unit) {
  val apps = SgApps.installed()
  val storage by produceState<Long?>(null) {
    value = withContext(Dispatchers.IO) { SgApps.installed().sumOf { app -> runCatching { SgApps.storage(app.id) }.getOrNull() ?: 0L } }
  }
  Column(Modifier.fillMaxSize()) {
    key(storage != null) {
      SgSummaryRow(
        listOf(
          SgSummary(apps.size, stringResource(MR.strings.sx_apps_installed)),
          SgSummary(apps.count { SgApps.state(it.id) == SgAppState.ACTIVE }, stringResource(MR.strings.sx_apps_active)),
          storageSummary(storage ?: 0L, stringResource(MR.strings.sx_apps_storage)),
        ), entrance, u
      )
    }
    SgCellGrid(
      apps.map { app ->
        val state = SgApps.state(app.id)
        val name = stringResource(app.name)
        SgCell(
          key = app.id,
          icon = app.icon,
          name = name,
          // The number only: with "alpha" behind it the publisher does not fit; the settings show all of it
          technical = "v${simpleGoAppVersion.substringBefore(' ')} · $SIMPLEGO_PUBLISHER",
          status = simpleGoAppState(app),
          statusColor = when (state) {
            SgAppState.ACTIVE -> SimpleGo.Active
            SgAppState.REQUIRED -> SimpleGo.GoldTop
            else -> SimpleGo.Secondary
          },
          off = !state.on,
          trailing = { SgSwitch(name, on = state.on, locked = state == SgAppState.REQUIRED, u) { SgApps.set(app.id, if (it) SgAppState.ACTIVE else SgAppState.INSTALLED) } },
          modifier = Modifier.sgTap(
            stringResource(MR.strings.sx_apps_open), stringResource(MR.strings.sx_home_app_menu),
            onHold = { SgMenus.show(simpleGoAppMenu(app, open = { open(app) }, settings = { settings(app) }, info = { info(app) })) }
          ) { open(app) },
        )
      }, entrance, u
    )
    val soon = stringResource(MR.strings.sx_apps_coming_soon)
    SgActionsRow(
      listOf(
        SgAction(SimpleGoDesignIcons.Globe, stringResource(MR.strings.sx_apps_updates)) { notice(soon) },
        SgAction(SimpleGoDesignIcons.Store, stringResource(MR.strings.sx_apps_store), primary = true) { notice(soon) },
        SgAction(SimpleGoDesignIcons.Apps, stringResource(MR.strings.sx_apps_manage)) { SgMenus.show(manageMenu(settings)) },
      ), entrance, u
    )
  }
}

/** The switch of the Phone canvas at 40 x 24 u; [locked] with a lock, and nothing to tap. */
@Composable
fun SgSwitch(name: String, on: Boolean, locked: Boolean, u: Dp, onChange: (Boolean) -> Unit) {
  val x by animateFloatAsState(if (on) 19f else 3f, tween(280, easing = SimpleGoPageEasing), label = "knob")
  val track by animateColorAsState(if (locked) SimpleGo.GoldDim else if (on) SimpleGo.Gold else SimpleGo.SwitchOff, tween(250), label = "track")
  val knob by animateColorAsState(if (on) SimpleGo.OnGold else SimpleGo.Secondary, tween(250), label = "knobColor")
  val required = stringResource(MR.strings.sx_apps_state_required)
  Box(
    Modifier
      .semantics {
        contentDescription = name
        if (locked) {
          stateDescription = required
          disabled()
        }
      }
      .then(if (locked) Modifier else Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange))
      // The finger gets more than the 24 u of the switch
      .padding(vertical = u * 12f)
      .size(u * 40f, u * 24f)
  ) {
    Canvas(Modifier.matchParentSize()) {
      val px = u.toPx()
      drawRoundRect(track, cornerRadius = CornerRadius(12f * px))
      drawCircle(knob, 9f * px, Offset((x + 9f) * px, 12f * px))
    }
    if (locked) SimpleGoIconView(SimpleGoDesignIcons.AppLock, u * 11f, SimpleGo.GoldTop, Modifier.padding(start = u * 22.5f, top = u * 6.5f))
  }
}

/**
 * The Spaces page: the one Space the messenger has, "Everything", with its real numbers. "Edit", "New Space" and
 * "Order" are not here: this build has no backend for them.
 */
@Composable
fun SimpleGoSpacesPage(entrance: Boolean, u: Dp, openEverything: () -> Unit) {
  val chats = chatModel.chats.value.filter { !it.chatInfo.chatDeleted && !it.chatInfo.contactCard && SgHome.sectionOf(it.chatInfo) != null }
  val unread = chats.sumOf { it.chatStats.unreadCount }
  val changes = SimpleGoVault.changes.value
  val files by produceState<Int?>(null, changes) { value = SimpleGoVault.io { home().counts.values.sum() } ?: 0 }
  Column(Modifier.fillMaxSize()) {
    key(files != null) {
      SgSummaryRow(
        listOf(
          SgSummary(1, stringResource(MR.strings.sx_home_spaces)),
          SgSummary(unread, stringResource(MR.strings.sx_spaces_unread)),
          SgSummary(files ?: 0, stringResource(MR.strings.sx_spaces_files)),
        ), entrance, u
      )
    }
    SgCellGrid(
      listOf(
        SgCell(
          key = "everything",
          icon = SimpleGoDesignIcons.Layers,
          name = stringResource(MR.strings.sx_spaces_everything),
          technical = String.format(stringResource(MR.strings.sx_spaces_counts), chats.size, files ?: 0),
          status = stringResource(MR.strings.sx_spaces_current),
          statusColor = SimpleGo.Glint,
          dot = SimpleGo.Gold,
          current = true,
          trailing = { SgCellBadge(unread, u) },
          modifier = Modifier.sgTap(stringResource(MR.strings.sx_apps_open), onTap = openEverything),
        )
      ), entrance, u
    )
  }
}

/** The number after the name of a group. */
fun simpleGoMemberCount(g: GroupInfo): String? {
  val n = g.groupSummary.currentMembers
  return when {
    n <= 0 -> null
    n == 1L -> generalGetString(MR.strings.sx_home_member_one)
    else -> String.format(generalGetString(MR.strings.sx_home_members), n)
  }
}
