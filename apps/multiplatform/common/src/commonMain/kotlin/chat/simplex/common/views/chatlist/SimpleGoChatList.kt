package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.SimpleGoRootSwitches
import chat.simplex.common.simplego.SimpleGoVault
import chat.simplex.common.simplego.VaultArea
import chat.simplex.common.simplego.VaultOpenRequest
import chat.simplex.common.simplego.apps.SgApp
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.favourites.FavTarget
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.fold.SgFold
import chat.simplex.common.simplego.fold.SgFoldTarget
import chat.simplex.common.simplego.fold.sgFoldLines
import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.home.SgSectionPull
import chat.simplex.common.simplego.motion.SgLayer
import chat.simplex.common.simplego.text.*
import chat.simplex.common.simplego.ui.SgMenuLayer
import chat.simplex.common.simplego.ui.SgMenus
import chat.simplex.common.simplego.ui.SgWarningLayer
import chat.simplex.common.simplego.ui.SgWarnings
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.ConnectOnboardingView
import chat.simplex.common.views.newchat.shouldShowOnboarding
import chat.simplex.common.views.remote.groupsEnabled
import chat.simplex.common.views.usersettings.SimpleGoSettingsBoard
import chat.simplex.common.views.usersettings.SgSettingsPages
import chat.simplex.common.views.usersettings.SimpleGoSettingsNav
import chat.simplex.common.views.usersettings.SimpleGoSettingsPage
import chat.simplex.common.views.usersettings.simpleGoAppSettings
import chat.simplex.common.views.vault.SimpleGoVaultHome
import chat.simplex.common.views.vault.SimpleGoVaultPages
import chat.simplex.common.views.vault.VaultNav
import chat.simplex.common.views.vault.VaultPage
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The boards that open over the main screen; the menu board is separate, it can stay open below them. */
enum class GoBoard { NONE, SEARCH, SCAN, LINK, SECURITY, SETTINGS }

/**
 * B32: what a screen above hides from TalkBack. A covered screen stays composed (it is under the open
 * conversation, under a Vault page, under a board that opens as a circle), but it is not in the
 * accessibility tree: TalkBack reads the visible page only.
 */
object SimpleGoCovered {
  /** True if the chat list, with the Vault home in its tab, lies under something. */
  fun chatList(conversationOpen: Boolean, board: GoBoard, vaultPagesOpen: Boolean): Boolean =
    conversationOpen || vaultPagesOpen || board == GoBoard.SEARCH || board == GoBoard.SCAN || board == GoBoard.LINK
}

/** Takes this content out of the accessibility tree while [covered]. */
fun Modifier.simpleGoCovered(covered: Boolean): Modifier = if (covered) clearAndSetSemantics { } else this

/**
 * SimpleGo: the main screen of the approved design (Main.dc.html) on Android. The chat list with
 * the title "Gespräche" and the segmented control "Alle | Kontakte | Daten", the solid dock with
 * the round GO button, and the boards GO opens: the menu board (the whole screen moves up), the
 * security centre with its six checks, and search, QR scanner and one-time link, which open
 * as a circle from the button. There is no search field and no filter bar in the list.
 */
@Composable
fun SimpleGoChatListScreen(listState: LazyListState) {
  val palette = simpleGoPalette()
  val menuOpen = remember { mutableStateOf(false) }
  // Saveable: a change of the app language in the settings recreates the activity
  val board = rememberSaveable { mutableStateOf(GoBoard.NONE) }
  val toast = remember { SimpleGoToastState() }
  // How far the connection status bar is out: what stands above the Dock ends above it
  val bar = remember { Animatable(0f) }
  // The Dock stands on the screen's bottom edge, in Android's swipe-up zone: everything above it follows
  val bottomInset = SIMPLEGO_DOCK_BASE

  // The chat list stays composed behind an open conversation. Its Back handlers are off while a
  // conversation is open: a handler registered after the conversation's (a board or the menu that
  // changes below it) would take the Back key and close something hidden instead of the conversation.
  val conversationOpen = chatModel.chatId.value != null
  // B35: the main view and the level-2 page above it, and the section row under the header bar
  val place = SgHome.place.value
  val row = remember { SectionRowState() }
  val scope = rememberCoroutineScope()
  // An open page has the row above it, from wherever it was opened; leaving the Vault closes its pages
  LaunchedEffect(place.page) {
    if (place.page != null && !row.open) row.openRow(scope)
    if (place.page != SgSection.VAULT) VaultNav.reset()
  }
  // A conversation opened from elsewhere (a notification) is left into the view it belongs to
  val openChat = chatModel.chatId.value
  LaunchedEffect(openChat) {
    val section = openChat?.let { chatModel.getChat(it) }?.let { SgHome.sectionOf(it.chatInfo) } ?: return@LaunchedEffect
    if (section != SgHome.place.value.main) {
      row.close(scope)
      SgHome.open(section)
    }
  }
  if (!place.isHome || row.open) BackHandler(enabled = !conversationOpen) {
    when {
      place.page != null || row.open -> { SgHome.closePage(); row.close(scope) }
      else -> SgHome.home()
    }
  }
  // B35e: the open contact. What leaves the list closes it, Back too
  val foldOpen = SgFold.target.value != null && SgFold.open.value
  LaunchedEffect(conversationOpen) { if (conversationOpen) SgFold.close() }
  // Another main view or a page over it: at once, the panels move themselves
  LaunchedEffect(place) { SgFold.drop() }
  LaunchedEffect(Unit) { snapshotFlow { row.at > 0f }.filter { it }.collect { SgFold.close() } }
  if (foldOpen) BackHandler(enabled = !conversationOpen) { SgFold.close() }
  if (board.value == GoBoard.SETTINGS) BackHandler(enabled = !conversationOpen) { if (!SimpleGoSettingsNav.back()) board.value = GoBoard.NONE }
  else if (board.value != GoBoard.NONE) BackHandler(enabled = !conversationOpen) { board.value = GoBoard.NONE }
  else if (menuOpen.value) BackHandler(enabled = !conversationOpen) { menuOpen.value = false }
  // A screen opened from the menu (upstream screens) covers everything: the menu closes below it
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect {
        menuOpen.value = false
        SgFold.close()
      }
  }
  // B35e: an info page opened from a row is left like a conversation once no page is up
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value + ModalManager.end.modalCount.value }
      .filter { it == 0 }
      .collect { sgInfoPagesClosed() }
  }
  val foldNotice = SgFold.notice.value
  LaunchedEffect(foldNotice) {
    toast.show(foldNotice ?: return@LaunchedEffect, check = false)
    SgFold.notice.value = null
  }
  // The setting of the status bar belongs to the open profile root
  LaunchedEffect(Unit) { SimpleGoConnectionStatus.refreshSetting() }
  // B30: the sorting of the contacts belongs to the open profile root too
  LaunchedEffect(Unit) { SimpleGoRootSwitches.refresh() }
  // B34: and so does the Dock
  LaunchedEffect(Unit) { SgDock.refresh() }
  // B35: and which Apps are on
  LaunchedEffect(Unit) { SgApps.refresh() }
  // B35c: what the favourites bar has to say
  val favouriteNotice = SgFavourites.notice.value
  LaunchedEffect(favouriteNotice) {
    toast.show(generalGetString(favouriteNotice ?: return@LaunchedEffect), check = false)
    SgFavourites.notice.value = null
  }
  // B30: "Show in the vault" from a conversation opens the Vault tab at the item
  val openRequest = SimpleGoVault.openRequest.value
  LaunchedEffect(openRequest) {
    val r = openRequest ?: return@LaunchedEffect
    SimpleGoVault.openRequest.value = null
    menuOpen.value = false
    board.value = GoBoard.NONE
    SgHome.open(SgSection.VAULT)
    VaultNav.reset()
    when {
      r.itemId != null -> VaultNav.push(VaultPage.Item(r.itemId))
      r.folder != null && r.area != null -> VaultNav.push(VaultPage.Folder(r.area, r.folder))
      r.area != null -> VaultNav.push(VaultPage.Area(r.area))
    }
  }

  LaunchedEffect(board.value, menuOpen.value) { if (board.value != GoBoard.NONE || menuOpen.value) SgFold.drop() }

  // Release 5: the content, GO's menu and the boards are one strip. A board that opens as a circle lies over it.
  val layer = when (board.value) {
    GoBoard.SECURITY -> SgLayer.SECURITY
    GoBoard.SETTINGS -> SgLayer.SETTINGS
    else -> if (menuOpen.value) SgLayer.MENU else SgLayer.CONTENT
  }
  val lift = rememberSgLift(layer)
  val liftResting by remember { derivedStateOf { lift.resting } }
  // A filter of upstream is not shown here: it is taken back whenever the content comes back
  LaunchedEffect(layer) { if (layer == SgLayer.CONTENT) chatModel.activeChatTagFilter.value = null }

  BoxWithConstraints(Modifier.fillMaxSize().background(palette.background)) {
    // What lies above the Dock: content and board move by it, and the edge between them is one
    val away = maxHeight - (SIMPLEGO_DOCK_HEIGHT + bottomInset)
    fun Modifier.onStrip(layer: SgLayer) = sgOnStrip(lift, layer, away).sgMoving(!liftResting)

    // What moves on the strip passes below the status bar
    Box(Modifier.fillMaxSize().sgBelowStatusBarWhile { !lift.resting }) {
      // The chat list, and the pages of the Vault above its tab (B30). It stays composed under a board.
      Box(Modifier.fillMaxSize().onStrip(SgLayer.CONTENT).graphicsLayer { alpha = if (lift.index(SgLayer.CONTENT) < 0) 0f else 1f }.simpleGoCovered(lift.target != SgLayer.CONTENT)) {
        val listCovered = SimpleGoCovered.chatList(conversationOpen, board.value, VaultNav.open.isNotEmpty())
        Box(Modifier.fillMaxSize().simpleGoCovered(listCovered || SgMenus.open.value != null || SgWarnings.open.value != null)) {
          SimpleGoHomeScreen(listState, bottomInset, row, bar = { bar.value }, notice = { toast.show(it, check = false) }, covered = conversationOpen || board.value != GoBoard.NONE || menuOpen.value) { page ->
            // Only this page: Back closes the settings and leads to where it was opened
            SimpleGoSettingsNav.reset(page)
            board.value = GoBoard.SETTINGS
          }
        }
        VaultPagesAboveBar(bottomInset, { bar.value }, enabled = !conversationOpen && board.value == GoBoard.NONE && !menuOpen.value)
      }
      // The menu board
      if (lift.index(SgLayer.MENU) >= 0) Box(Modifier.fillMaxSize().onStrip(SgLayer.MENU).simpleGoCovered(lift.target != SgLayer.MENU)) {
        SimpleGoMenuBoard(
          shown = true,
          bottomInset = bottomInset,
          openBoard = { board.value = it },
          close = { menuOpen.value = false }
        )
      }
      // The security centre (B14)
      if (lift.index(SgLayer.SECURITY) >= 0) Box(Modifier.fillMaxSize().onStrip(SgLayer.SECURITY).simpleGoCovered(lift.target != SgLayer.SECURITY)) {
        SimpleGoSecurityBoard(shown = true, bottomInset = bottomInset)
      }
      // The SimpleGo settings
      if (lift.index(SgLayer.SETTINGS) >= 0) Box(Modifier.fillMaxSize().onStrip(SgLayer.SETTINGS).simpleGoCovered(lift.target != SgLayer.SETTINGS)) {
        SimpleGoSettingsBoard(shown = true, bottomInset = bottomInset) { board.value = GoBoard.NONE }
      }
    }
    // Search, scanner and one-time link open as a circle from the button
    SimpleGoRevealBoard(board.value == GoBoard.SEARCH, bottomInset) {
      SimpleGoSearchBoard(shown = it, bottomInset = bottomInset)
    }
    SimpleGoRevealBoard(board.value == GoBoard.SCAN, bottomInset) {
      SimpleGoScanBoard(shown = it, bottomInset = bottomInset, toast = toast, close = { board.value = GoBoard.NONE })
    }
    SimpleGoRevealBoard(board.value == GoBoard.LINK, bottomInset) {
      SimpleGoLinkBoard(shown = it, bottomInset = bottomInset, toast = toast, close = { if (board.value == GoBoard.LINK) board.value = GoBoard.NONE })
    }
    // The connection status bar (B28): slides up from behind the dock, never over a board or the menu
    SimpleGoConnectionBar(
      Modifier.align(Alignment.BottomCenter).padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset),
      hidden = board.value != GoBoard.NONE || menuOpen.value || conversationOpen,
      shown = bar
    )
    SimpleGoToast(toast)
    // B35b: the menu that rises out of the Dock, over everything but the Dock
    val u = simpleGoDockUnit()
    SgMenuLayer(Modifier.fillMaxSize().padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset), u)
    // B36: "Setting not saved", over the boards too
    SimpleGoNotSavedBar(Modifier.align(Alignment.BottomCenter).padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset))
    // The solid dock with the GO button, always on top
    SimpleGoDock(
      boardOpen = board.value != GoBoard.NONE,
      showChevrons = board.value == GoBoard.NONE && SgMenus.open.value == null,
      // B35e: with a contact open the side handles step back, GO is the X that closes it
      showSides = !foldOpen,
      upperClose = when {
        SgMenus.open.value != null -> ({ SgMenus.close() })
        foldOpen -> ({ SgFold.close() })
        else -> null
      },
      bottomInset = bottomInset,
    ) { action ->
      when (action) {
        // GO leads home: the row and every page close first; the Groups have the menu too
        GoAction.TOGGLE_MENU ->
          if (!menuOpen.value && place.goLeadsHome(rowOut = row.at > 1f)) {
            row.close(scope)
            SgHome.home()
          } else menuOpen.value = !menuOpen.value
        GoAction.CLOSE_BOARD -> if (!(board.value == GoBoard.SETTINGS && SimpleGoSettingsNav.back())) board.value = GoBoard.NONE
        GoAction.LOCK -> {
          menuOpen.value = false
          board.value = GoBoard.NONE
          // B34: the double tap runs what Settings > GO gives it, never what a side handle shows
          if (SgDock.enabled) SgDock.doubleTapGo() else SimpleGoLock.lockNow()
        }
        GoAction.SECURITY_CENTRE -> board.value = GoBoard.SECURITY
        GoAction.SEARCH -> board.value = GoBoard.SEARCH
        GoAction.SCAN -> board.value = GoBoard.SCAN
        GoAction.LINK -> board.value = GoBoard.LINK
        GoAction.NONE -> {}
      }
    }
    // B35b: the warning before an App is removed with everything it keeps, over the whole screen
    SgWarningLayer(u, simpleGoTopPadding(0.dp), simpleGoBottomInset(), stringResource(MR.strings.sx_settings_back))
  }
}

/** The pages of the Vault, which reach under the Dock: their lower end moves up with the bar. */
@Composable
private fun VaultPagesAboveBar(bottomInset: Dp, bar: () -> Float, enabled: Boolean) = SimpleGoVaultPages(bottomInset + BAR_HEIGHT * bar(), enabled)

/** The design's 52 dp from the top edge, but always below the status bar. */
@Composable
fun simpleGoTopPadding(top: Dp = 52.dp): Dp {
  val density = LocalDensity.current
  val statusBar = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
  return max(top, statusBar + 8.dp)
}

/**
 * Nothing of a scrolling SimpleGo page lies under the status bar (B15): the content is clipped at
 * the lower edge of the status bar, where the page's own background stays. For a page that starts
 * at the top of the screen.
 */
@Composable
fun Modifier.simpleGoBelowStatusBar(): Modifier {
  val top = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
  return drawWithContent { clipRect(top = top) { this@drawWithContent.drawContent() } }
}

/**
 * The height of Android's system gesture area or navigation bar at the bottom, the larger one
 * (Sascha, 2026-11-22), for what must stay clear of it. The Dock does not: it stands on the
 * screen's edge ([SIMPLEGO_DOCK_BASE], Sascha, 2026-12-15).
 */
@Composable
fun simpleGoBottomInset(): Dp {
  val density = LocalDensity.current
  val gestures = with(density) { WindowInsets.systemGestures.getBottom(density).toDp() }
  val bar = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
  return max(gestures, bar)
}

/** The title centred, 22 sp Space Grotesk. */
@Composable
fun SimpleGoHeader(title: String, titleSize: Float = 22f) {
  val palette = simpleGoPalette()
  Text(
    title,
    Modifier.fillMaxWidth(),
    style = simpleGoTextStyle(titleSize, palette.text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, letterSpacing = 0.2.sp, align = TextAlign.Center),
    maxLines = 2,
    overflow = TextOverflow.Ellipsis
  )
}

/**
 * The main screen of template release 1: the header bar with the section row, below it the list of the main view
 * that is on, and above that list the level-2 page. While the row is out the list darkens; the Dock does not.
 * [bar] is how far the connection status bar is out: the lists and the pages end above it. [covered]: a board, the
 * menu or a conversation lies over it, and a change of the main view or the page is then simply there.
 */
@Composable
private fun SimpleGoHomeScreen(listState: LazyListState, bottomInset: Dp, row: SectionRowState, bar: () -> Float, notice: (String) -> Unit, covered: Boolean, openSettings: (SimpleGoSettingsPage) -> Unit) {
  // Every main view has its own filter ([SgHome.sectionOf]); a filter of upstream is not shown here
  LaunchedEffect(Unit) { chatModel.activeChatTagFilter.value = null }
  val u = simpleGoDockUnit()
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val place = SgHome.place.value
  // An App that is switched off leaves the screen
  val gone = listOfNotNull(place.main, place.page).any { !SgApps.showsTile(it) }
  LaunchedEffect(gone) {
    if (gone) SgHome.place.value = SgPlace(place.main.takeIf(SgApps::showsTile) ?: SgSection.MESSAGES, place.page?.takeIf(SgApps::showsTile))
  }
  fun tap(s: SgSection) {
    SgHome.tap(s)
    if (s.mainView) row.close(scope)
  }
  fun appSettings(app: SgApp) = openSettings(simpleGoAppSettings(app.id))
  fun appInfo(app: SgApp) {
    SimpleGoSettingsNav.infoApp.value = app.id
    openSettings(SimpleGoSettingsPage.APP_INFO)
  }
  val top = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
  val header = top + u * HeaderValues.HEIGHT
  val dock = SIMPLEGO_DOCK_HEIGHT + bottomInset
  val groupsState = rememberLazyListState()
  val otherState = rememberLazyListState()
  fun stateOf(s: SgSection) = when (s) {
    SgSection.MESSAGES -> listState
    SgSection.GROUPS -> groupsState
    else -> otherState
  }
  // Release 5: the main views go into the favourites bar and come out of it
  val views = rememberSgMainViews(place, covered) { stateOf(it).requestScrollToItem(0) }
  val swap = views.swap
  val into = views.into
  // Release 5: the bar goes into the left edge before a level-2 page comes, and comes back after it went
  val (pages, plan) = rememberSgPages(place, row, covered)
  val barAway by remember { derivedStateOf { pages.bar.value > 0f } }
  val dimmed by remember { derivedStateOf { row.at > 0f } }
  // An App that is off has nothing to open but its settings
  fun openApp(app: SgApp) = if (app.section != null && SgApps.isOn(app.id)) tap(app.section) else appSettings(app)
  fun openFavourite(t: FavTarget) {
    when (t) {
      FavTarget.Chats -> {
        SgHome.home()
        row.close(scope)
      }
      FavTarget.Apps -> tap(SgSection.APPS)
      is FavTarget.App -> SgApps.byId(t.id)?.let(::openApp)
      is FavTarget.Area -> SimpleGoVault.openRequest.value = VaultOpenRequest(area = VaultArea.of(t.code))
      // B36: this page as the first one, Back and GO's X lead straight back to the list
      is FavTarget.Settings -> SgSettingsPages.byId(t.id)?.let { openSettings(it.page) }
      is FavTarget.Contact, is FavTarget.Group -> {
        val chat = t.chatId?.let { chatModel.getChat(it) } ?: return
        if (chatModel.chatId.value != chat.id) scope.launch {
          when (val info = chat.chatInfo) {
            is ChatInfo.Direct -> directChatAction(chat.remoteHostId, info.contact, chatModel)
            is ChatInfo.Group -> groupChatAction(chat.remoteHostId, info.groupInfo, chatModel)
            else -> {}
          }
        }
      }
      is FavTarget.Unknown -> {}
    }
  }
  val favouritesBar = SgFavourites.barOn()
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().padding(top = header, bottom = dock).simpleGoEndsAboveBar(bar).simpleGoCovered(place.page != null || barAway)) {
      // What goes down, as the actions of the Groups do, goes down behind the Dock's upper line
      Box(Modifier.fillMaxSize().clipToBounds()) {
        // The view that goes and the one that comes never share their state
        key(swap.shown) { SimpleGoMainView(swap.shown, stateOf(swap.shown), favouritesBar, { into.value }, moving = views.moving) }
      }
      if (favouritesBar) {
        // The same function every time: the bar is not composed again with every frame of the section row
        val openNow by rememberUpdatedState(::openFavourite)
        SimpleGoHomeFavourites(place, swap.shown, u, { into.value }, { pages.bar.value }, barAway, remember { { t: FavTarget -> SgFold.close(); openNow(t) } })
      }
    }
    if (dimmed) {
      Box(
        Modifier
          .fillMaxSize()
          .padding(top = header, bottom = dock)
          .drawBehind { drawRect(SimpleGo.Dim.copy(alpha = SgSectionPull.DIM * SgSectionPull.progress(row.at))) }
          .clearAndSetSemantics { }
          .pointerInput(Unit) { detectTapGestures { row.close(scope) } }
      )
    }
    SimpleGoLevel2(place.page, pages, plan.page.delayMs, Modifier.fillMaxSize().padding(top = header + u * HeaderValues.ROW, bottom = dock).simpleGoEndsAboveBar(bar), u) { page, entrance ->
      when (page) {
        SgSection.VAULT -> SimpleGoVaultHome(below = 0.dp, entrance = entrance)
        SgSection.APPS -> SimpleGoAppsPage(
          entrance, u,
          open = ::openApp,
          settings = ::appSettings,
          info = ::appInfo,
          notice = notice,
        )
        SgSection.SPACES -> SimpleGoSpacesPage(entrance, u) {
          SgHome.home()
          row.close(scope)
        }
        else -> {}
      }
    }
    SimpleGoHeaderBar(
      place, row, top, u,
      onSection = ::tap,
      onAppSettings = ::appSettings,
      onAppInfo = ::appInfo,
      onHeader = {
        if (SgHome.place.value.page != null) {
          SgHome.closePage()
          row.close(scope)
        } else row.springTo(scope, SgSectionPull.toggled(row.at))
      },
      title = swap.shown,
      titleAlpha = { views.titleAlpha.value }
    )
  }
}

/** The segmented control of the design: full width, a pill with 4 dp padding and gap, segments of 36 dp. */
@Composable
fun SimpleGoSegmented(options: List<String>, selected: Int?, description: String, onSelect: (Int) -> Unit) {
  val palette = simpleGoPalette()
  val pill = RoundedCornerShape(50)
  Row(
    Modifier
      .fillMaxWidth()
      .semantics { contentDescription = description }
      .selectableGroup()
      .background(palette.surface, pill)
      .padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    options.forEachIndexed { i, label ->
      val isSelected = i == selected
      Box(
        Modifier
          .weight(1f)
          .height(36.dp)
          .clip(pill)
          .background(if (isSelected) palette.goldFill else Color.Transparent)
          .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(i) },
        contentAlignment = Alignment.Center
      ) {
        Text(label, style = simpleGoTextStyle(14f, if (isSelected) palette.onGold else palette.secondaryStrong, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
      }
    }
  }
}

/**
 * One main view: its list, and under the groups the action that creates one, there without any group too. [into] is
 * how far it is gone into the favourites bar: the list goes into the bar's line, the actions row down behind the
 * Dock's upper line, as they are both on their way while [moving].
 */
@Composable
internal fun SimpleGoMainView(section: SgSection, listState: LazyListState, favouritesBar: Boolean, into: () -> Float, moving: Boolean) {
  val u = simpleGoDockUnit()
  Column(Modifier.fillMaxSize()) {
    SimpleGoBesideFavourites(favouritesBar, u, Modifier.weight(1f)) {
      Box(Modifier.fillMaxSize().sgIntoBar(if (favouritesBar) u else 0.dp, into).sgMoving(moving)) { SimpleGoMainList(section, listState, Modifier.fillMaxSize()) }
    }
    if (hasActions(section)) Box(Modifier.graphicsLayer { translationY = into() * size.height }.sgMoving(moving)) { SimpleGoGroupsActions(u, ::showNewGroupView) }
  }
}

/**
 * The favourites bar of the current chat profile. It stands still while the main views change behind it, and ends
 * above the actions of the Groups, whose way it follows. For a level-2 page it goes into the left edge ([away]).
 */
@Composable
private fun SimpleGoHomeFavourites(place: SgPlace, shown: SgSection, u: Dp, into: () -> Float, away: () -> Float, gone: Boolean, open: (FavTarget) -> Unit) {
  val items = if (chatModel.chatRunning.value == null) emptyList() else favItems()
  fun remove(item: FavItem) {
    SgFavourites.remove(item.target)
    SgFavourites.notice.value = MR.strings.sx_fav_removed
  }
  // Another chat profile has another bar: nothing of the one before moves into it
  key(chatModel.currentUser.value?.userId) {
    SimpleGoFavouritesBar(
      items, SgFavourites.active(place), u,
      Modifier
        .fillMaxHeight()
        .layout { measurable, constraints ->
          val row = if (hasActions(shown)) (u * ACTIONS_ROW).toPx() * (1f - into()) else 0f
          val height = (constraints.maxHeight - row).roundToInt()
          val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
          layout(placeable.width, constraints.maxHeight) { placeable.place(0, 0) }
        }
        .graphicsLayer { translationX = -away() * (u * (FavBarValues.WIDTH + 4f)).toPx() }
        .sgMoving(gone),
      added = SgFavourites.added.value,
      onAdded = { SgFavourites.added.value = null },
      open = { open(it.target) },
      menu = { item -> SgMenus.show(simpleGoFavouriteMenu(item, { open(item.target) }, SgFavourites::move) { remove(item) }) },
      move = SgFavourites::move,
      remove = ::remove,
    )
  }
}

/** The view of the Groups has a row of actions under its list. */
private fun hasActions(section: SgSection): Boolean = section == SgSection.GROUPS && groupsEnabled && chatModel.chatRunning.value == true

/** The list of a main view: right of the favourites bar while that is on, over the full width without it (B35c). */
@Composable
internal fun SimpleGoBesideFavourites(favouritesBar: Boolean, u: Dp, modifier: Modifier, list: @Composable () -> Unit) {
  CompositionLocalProvider(LocalSimpleGoRowLeft provides if (favouritesBar) FavBarValues.ROW_LEFT else SimpleGoRowValues.MARGIN) {
    Box(modifier.padding(start = if (favouritesBar) u * FavBarValues.WIDTH else 0.dp)) { list() }
  }
}

/** The actions row of the Groups, as on the level-2 pages, with a line to the list above it. */
@Composable
internal fun SimpleGoGroupsActions(u: Dp, newGroup: () -> Unit) {
  Box(Modifier.fillMaxWidth().drawBehind { drawRect(SimpleGo.Hairline, size = Size(size.width, u.toPx())) }) {
    SgActionsRow(listOf(SgAction(SimpleGoIcons.Plus, stringResource(MR.strings.sx_groups_new), primary = true, run = newGroup)), entrance = false, u)
  }
}

/** The list of one main view. */
@Composable
private fun SimpleGoMainList(section: SgSection, listState: LazyListState, modifier: Modifier) {
  val u = simpleGoDockUnit()
  val allChats = remember { chatModel.chats }
  Box(modifier.fillMaxWidth()) {
    when {
      chatModel.chatRunning.value == null -> SimpleGoListNote(stringResource(MR.strings.loading_chats), u)
      section == SgSection.MESSAGES && shouldShowOnboarding() -> ConnectOnboardingView()
      else -> {
        val noLink = remember { mutableStateOf(false) }
        val noLinkChats = remember { mutableStateOf<Set<String>>(emptySet()) }
        val filtered = filteredChats(noLink, noLinkChats, "", allChats.value.toList(), null)
        val chats = SgHome.sorted(filtered.filter { SgHome.sectionOf(it.chatInfo) == section }, SimpleGoRootSwitches.contactsByName.value) { it.chatInfo.chatViewName }
        SimpleGoFoldList(section, chats, listState, u)
        if (chats.isEmpty()) SimpleGoListNote(
          stringResource(
            if (section == SgSection.GROUPS) MR.strings.sx_home_no_groups else MR.strings.sx_home_no_messages
          ), u
        )
      }
    }
  }
}

/** The rows a list showed last, by their keys. */
private class SgRowsBefore<K>(var keys: List<K>? = null)

/** True if a list that stood at its very top ([atTop]) has to be put there again for its new order of rows. */
internal fun <K> sgKeepsTop(before: List<K>?, now: List<K>, atTop: Boolean): Boolean = atTop && before != null && before != now

/**
 * Keeps [listState] at its very top when the order of [keys] changes there: a LazyColumn keeps its first visible row
 * by its key, and what comes in above it would lie out of sight. Called before the list is composed.
 */
@Composable
internal fun <K> SgKeepTop(listState: LazyListState, keys: List<K>) {
  val before = remember { SgRowsBefore<K>() }
  if (before.keys == keys) return
  val atTop = Snapshot.withoutReadObservation { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
  if (sgKeepsTop(before.keys, keys, atTop)) listState.requestScrollToItem(0)
  before.keys = keys
}

/** The rows of one main view, and the fold of a contact over them (B35e). */
@Composable
internal fun SimpleGoFoldList(section: SgSection, chats: List<Chat>, listState: LazyListState, u: Dp) {
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val motion = remember { SgFoldMotion() }
  val here = SgHome.place.value.main == section
  val userId = chatModel.currentUser.value?.userId
  val target = SgFold.target.value
  val keys = chats.map { it.remoteHostId to it.id }
  val targetKey = target?.let { it.rhId to it.chatId }
  val folded = here && targetKey != null && targetKey in keys
  // A conversation that is gone, another chat profile or a stopped chat: nothing stays open
  if (here) LaunchedEffect(target, keys, userId, chatModel.chatRunning.value) {
    SgFold.check(userId) { (it.rhId to it.chatId) in keys && chatModel.chatRunning.value == true }
  }
  // Read in the effect, not in the composition: opening and closing do not compose the list again
  LaunchedEffect(folded) {
    if (!folded) motion.p.snapTo(0f)
    else snapshotFlow { SgFold.open.value }.collectLatest { open ->
      if (open) motion.p.animateTo(1f, tween(SG_FOLD_OPEN_MS, easing = SgFoldEasing))
      else {
        motion.p.animateTo(0f, tween(SG_FOLD_CLOSE_MS, easing = SgFoldEasing))
        // The list stands where it stood, also when a message moved a chat meanwhile
        SgFold.closed()
        listState.requestScrollToItem(motion.firstIndex, motion.firstOffset)
      }
    }
  }
  // While a contact is open the order stays: new messages and new contacts do not move it
  val rows = if (folded) chats.associateBy { it.remoteHostId to it.id }.let { byKey -> SgFold.order.value.mapNotNull(byKey::get) } else chats
  val targetAt = if (folded) rows.indexOfFirst { (it.remoteHostId to it.id) == targetKey } else -1
  // Release 5: a list at its very top stays there when a chat comes in above it, so that the new one is visible.
  // Scrolled down, nothing moves under the finger; with a contact open the order stays anyway
  SgKeepTop(listState, rows.map { it.remoteHostId to it.id })
  // The list reaches further down while the rows move up, so that what comes into view is drawn
  val extra = if (folded) motion.rowTop.coerceAtLeast(0) else 0
  val pad = u * 4f
  Box(Modifier.fillMaxSize().clipToBounds()) {
    CompositionLocalProvider(LocalSimpleGoChatRows provides true) {
      LazyColumn(
        Modifier.fillMaxSize().layout { measurable, constraints ->
          val placeable = measurable.measure(constraints.copy(minHeight = constraints.maxHeight + extra, maxHeight = constraints.maxHeight + extra))
          layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
        },
        listState,
        contentPadding = PaddingValues(top = pad, bottom = pad + with(density) { extra.toDp() }),
        userScrollEnabled = !folded,
      ) {
        itemsIndexed(rows, key = { _, chat -> chat.remoteHostId to chat.id }) { index, chat ->
          val key = chat.remoteHostId to chat.id
          val isTarget = folded && key == targetKey
          // The rows below make room for the lines, so that the two never lie over each other
          val below = targetAt in 0 until index
          val nextChatSelected = remember(chat.id, rows) { derivedStateOf {
            chatModel.chatId.value != null && rows.getOrNull(index + 1)?.id == chatModel.chatId.value
          } }
          val focus = remember { FocusRequester() }
          var wasOpen by remember { mutableStateOf(false) }
          // After closing, TalkBack is back on the arrow it came from; not when the list is left behind
          LaunchedEffect(isTarget) {
            if (!isTarget && wasOpen && chatModel.chatId.value == null && !ModalManager.start.hasModalsOpen() && !ModalManager.end.hasModalsOpen()) runCatching { focus.requestFocus() }
            wasOpen = isTarget
          }
          val readable = chatModel.chatRunning.value != false && !chatModel.deletedChats.value.contains(key)
          val arrow = if (readable && sgFoldLines(chat, sgFoldEnv(chat)).isNotEmpty()) SgRowArrow(
            open = isTarget && SgFold.open.value,
            turn = { if (isTarget) 180f * motion.p.value else 0f },
            focus = focus,
          ) {
            if (SgFold.target.value == null) {
              motion.firstIndex = listState.firstVisibleItemIndex
              motion.firstOffset = listState.firstVisibleItemScrollOffset
              motion.rowTop = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset ?: 0
            }
            SgFold.arrow(SgFoldTarget(chat.remoteHostId, chat.id, userId), keys)
          } else null
          Column(
            Modifier
              .graphicsLayer {
                if (folded) {
                  translationY = ((if (below) motion.panelHeight else 0) - motion.rowTop) * motion.p.value
                  if (!isTarget) {
                    alpha = 1f - motion.p.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                  }
                }
              }
              // What has faded out is not read out, until the fold is closed
              .then(if (folded && !isTarget) Modifier.clearAndSetSemantics { } else Modifier)
          ) {
            CompositionLocalProvider(LocalSimpleGoRowArrow provides arrow, LocalSimpleGoRowTaps provides (!folded || isTarget)) {
              ChatListNavLinkView(chat, nextChatSelected)
            }
            // The gap, with the soft line in its middle
            if (index < rows.lastIndex) Box(
              Modifier
                .fillMaxWidth()
                .height(u * SimpleGoRowValues.GAP)
                .graphicsLayer { if (isTarget) alpha = 1f - motion.p.value }
                .drawBehind { drawSoftLine(size.height / 2, (u * HeaderValues.PADDING).toPx(), u) }
            )
          }
        }
      }
    }
    if (folded) rows.firstOrNull { (it.remoteHostId to it.id) == targetKey }?.let { chat ->
      SimpleGoFoldPanel(chat, motion, u, pad, u * SgRowLayout(SgText.step.value).height, LocalSimpleGoRowLeft.current)
    }
  }
}

/** One line in the middle of an empty main view. */
@Composable
private fun BoxScope.SimpleGoListNote(text: String, u: Dp) {
  Text(text, Modifier.align(Alignment.Center).padding(horizontal = u * HeaderValues.PADDING), style = sgExactTextStyle(SgTextSize.PREVIEW.at(SgText.step.value), u, SimpleGo.Secondary, lineHeight = SgRowLayout.PREVIEW_LINE, align = TextAlign.Center))
}

/**
 * An element of a board that rises into place when the board is shown: from 16 dp lower and
 * invisible, after [delayMs], with the spring "item"; it leaves in 140 ms.
 */
@Composable
fun Modifier.simpleGoRise(shown: Boolean, delayMs: Int): Modifier {
  val p = remember { Animatable(0f) }
  LaunchedEffect(shown) {
    if (shown) {
      // With animations off the elements are there at once, not one after the other
      if (!sgNoMotion()) delay(delayMs.toLong())
      p.animateTo(1f, SimpleGo.item())
    } else {
      p.animateTo(0f, tween(140))
    }
  }
  val density = LocalDensity.current
  return graphicsLayer {
    translationY = (1f - p.value) * with(density) { 16.dp.toPx() }
    alpha = p.value.coerceIn(0f, 1f)
  }
}

/** A board's content fades in once, [delayMs] after it is shown, in [ms]; it leaves in 120 ms. */
@Composable
fun Modifier.simpleGoFadeIn(shown: Boolean, delayMs: Int, ms: Int): Modifier {
  val p = remember { Animatable(0f) }
  LaunchedEffect(shown) {
    if (shown) {
      if (!sgNoMotion()) delay(delayMs.toLong())
      p.animateTo(1f, tween(ms))
    } else {
      p.animateTo(0f, tween(120))
    }
  }
  return graphicsLayer { alpha = p.value }
}
