package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.ConnectOnboardingView
import chat.simplex.common.views.newchat.shouldShowOnboarding
import chat.simplex.common.views.usersettings.SimpleGoSettingsBoard
import chat.simplex.common.views.usersettings.SimpleGoSettingsNav
import chat.simplex.common.views.vault.SimpleGoVaultHome
import chat.simplex.common.views.vault.SimpleGoVaultPages
import chat.simplex.common.views.vault.VaultNav
import chat.simplex.common.views.vault.VaultPage
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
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
  // The Dock stands on the screen's bottom edge, in Android's swipe-up zone: everything above it follows
  val bottomInset = SIMPLEGO_DOCK_BASE

  // The chat list stays composed behind an open conversation. Its Back handlers are off while a
  // conversation is open: a handler registered after the conversation's (a board or the menu that
  // changes below it) would take the Back key and close something hidden instead of the conversation.
  val conversationOpen = chatModel.chatId.value != null
  if (board.value == GoBoard.SETTINGS) BackHandler(enabled = !conversationOpen) { if (!SimpleGoSettingsNav.back()) board.value = GoBoard.NONE }
  else if (board.value != GoBoard.NONE) BackHandler(enabled = !conversationOpen) { board.value = GoBoard.NONE }
  else if (menuOpen.value) BackHandler(enabled = !conversationOpen) { menuOpen.value = false }
  // A screen opened from the menu (upstream screens) covers everything: the menu closes below it
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect { menuOpen.value = false }
  }
  // The setting of the status bar belongs to the open profile root
  LaunchedEffect(Unit) { SimpleGoConnectionStatus.refreshSetting() }
  // B30: the sorting of the contacts belongs to the open profile root too
  LaunchedEffect(Unit) { SimpleGoRootSwitches.refresh() }
  // B34: and so does the Dock
  LaunchedEffect(Unit) { SgDock.refresh() }
  // B30: "Show in the vault" from a conversation opens the Vault tab at the item
  val openRequest = SimpleGoVault.openRequest.value
  LaunchedEffect(openRequest) {
    val r = openRequest ?: return@LaunchedEffect
    SimpleGoVault.openRequest.value = null
    menuOpen.value = false
    board.value = GoBoard.NONE
    SimpleGoChatTab.select(SimpleGoChatTab.Tab.VAULT)
    VaultNav.reset()
    when {
      r.itemId != null -> VaultNav.push(VaultPage.Item(r.itemId))
      r.folder != null && r.area != null -> VaultNav.push(VaultPage.Folder(r.area, r.folder))
      r.area != null -> VaultNav.push(VaultPage.Area(r.area))
    }
  }

  BoxWithConstraints(Modifier.fillMaxSize().background(palette.background)) {
    val height = maxHeight
    val sec = board.value == GoBoard.SECURITY
    val settings = board.value == GoBoard.SETTINGS
    val listY by animateDpAsState(if (menuOpen.value || sec || settings) -height else 0.dp, SimpleGo.stage(), label = "listY")
    val menuY by animateDpAsState(
      when {
        (sec || settings) && menuOpen.value -> -height
        menuOpen.value -> 0.dp
        else -> height
      },
      SimpleGo.stage(), label = "menuY"
    )
    val secY by animateDpAsState(if (sec) 0.dp else height, SimpleGo.stage(), label = "secY")
    val settingsY by animateDpAsState(if (settings) 0.dp else height, SimpleGo.stage(), label = "settingsY")
    val density = LocalDensity.current

    // The chat list, and the pages of the Vault above its tab (B30)
    Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { listY.roundToPx() }) }) {
      if (listY > -height) {
        val listCovered = SimpleGoCovered.chatList(conversationOpen, board.value, VaultNav.open.isNotEmpty())
        Box(Modifier.fillMaxSize().simpleGoCovered(listCovered)) { SimpleGoChatList(listState, bottomInset) }
        SimpleGoVaultPages(bottomInset, enabled = !conversationOpen && board.value == GoBoard.NONE && !menuOpen.value)
      }
    }
    // The menu board
    Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { menuY.roundToPx() }) }) {
      if (menuY < height && menuY > -height) {
        SimpleGoMenuBoard(
          shown = menuOpen.value && !sec,
          bottomInset = bottomInset,
          openBoard = { board.value = it },
          close = { menuOpen.value = false }
        )
      }
    }
    // The security centre (B14)
    Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { secY.roundToPx() }) }) {
      if (secY < height) SimpleGoSecurityBoard(shown = sec, bottomInset = bottomInset)
    }
    // The SimpleGo settings
    Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { settingsY.roundToPx() }) }) {
      if (settingsY < height) SimpleGoSettingsBoard(shown = settings, bottomInset = bottomInset)
    }
    // Search, scanner and one-time link open as a circle from the button
    SimpleGoRevealBoard(board.value == GoBoard.SEARCH, GoReveal.CENTRE, bottomInset) {
      SimpleGoSearchBoard(shown = it, bottomInset = bottomInset)
    }
    SimpleGoRevealBoard(board.value == GoBoard.SCAN, GoReveal.RIGHT, bottomInset) {
      SimpleGoScanBoard(shown = it, bottomInset = bottomInset, toast = toast, close = { board.value = GoBoard.NONE })
    }
    SimpleGoRevealBoard(board.value == GoBoard.LINK, GoReveal.LEFT, bottomInset) {
      SimpleGoLinkBoard(shown = it, bottomInset = bottomInset, toast = toast, close = { if (board.value == GoBoard.LINK) board.value = GoBoard.NONE })
    }
    // The connection status bar (B28): slides up from behind the dock, never over a board or the menu
    SimpleGoConnectionBar(
      Modifier.align(Alignment.BottomCenter).padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset),
      hidden = board.value != GoBoard.NONE || menuOpen.value || conversationOpen
    )
    SimpleGoToast(toast)
    // The solid dock with the GO button, always on top
    SimpleGoDock(
      boardOpen = board.value != GoBoard.NONE,
      showChevrons = board.value == GoBoard.NONE,
      bottomInset = bottomInset,
    ) { action ->
      when (action) {
        GoAction.TOGGLE_MENU -> menuOpen.value = !menuOpen.value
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
  }
}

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
 * The three segments of the chat list (B30, Phone handover 14.5): Contacts · Unread · Vault. Contacts and
 * Unread set upstream's filter; Vault shows the Vault home in place of the list. "All" and the row of the
 * private notes conversation are gone from the list.
 */
object SimpleGoChatTab {
  enum class Tab(val filter: ActiveFilter?) {
    CONTACTS(ActiveFilter.PresetTag(PresetTagKind.CONTACTS)),
    UNREAD(ActiveFilter.Unread),
    VAULT(null);
  }

  val tab = mutableStateOf(Tab.CONTACTS)

  fun select(t: Tab) {
    if (t != Tab.VAULT) VaultNav.reset()
    tab.value = t
    if (t.filter != null) chatModel.activeChatTagFilter.value = t.filter
  }

  /** Contacts sorted by name (A-Z, case ignored) or, by default, by the last message (the order of the list). */
  fun <T> sorted(items: List<T>, byName: Boolean, name: (T) -> String): List<T> =
    if (byName) items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, name)) else items
}

@Composable
private fun SimpleGoChatList(listState: LazyListState, bottomInset: Dp) {
  // The list starts on Contacts; another filter of upstream (a list of the user) is not shown here
  LaunchedEffect(Unit) {
    val t = SimpleGoChatTab.tab.value
    if (t.filter != null && chatModel.activeChatTagFilter.value != t.filter) chatModel.activeChatTagFilter.value = t.filter
  }
  val vault = SimpleGoChatTab.tab.value == SimpleGoChatTab.Tab.VAULT && SimpleGoVault.enabled
  Column(
    Modifier
      .fillMaxSize()
      .padding(top = simpleGoTopPadding()),
    verticalArrangement = Arrangement.spacedBy(20.dp)
  ) {
    Box(Modifier.padding(horizontal = 20.dp)) { SimpleGoHeader(stringResource(MR.strings.sx_chats_title)) }
    Box(Modifier.padding(horizontal = 20.dp)) { SimpleGoChatFilter() }
    if (vault) {
      // The Vault home: 16 dp from the edges, its own space above the dock
      Box(Modifier.weight(1f).fillMaxWidth()) { SimpleGoVaultHome(bottomInset) }
    } else {
      // The list ends above the dock
      Box(Modifier.weight(1f).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset)) {
        SimpleGoChatListContent(listState)
      }
    }
  }
}

@Composable
private fun SimpleGoChatFilter() {
  val tabs = SimpleGoChatTab.Tab.entries.filter { it != SimpleGoChatTab.Tab.VAULT || SimpleGoVault.enabled }
  SimpleGoSegmented(
    options = tabs.map {
      stringResource(
        when (it) {
          SimpleGoChatTab.Tab.CONTACTS -> MR.strings.sx_chats_filter_contacts
          SimpleGoChatTab.Tab.UNREAD -> MR.strings.sx_chats_filter_unread
          SimpleGoChatTab.Tab.VAULT -> MR.strings.sx_chats_filter_data
        }
      )
    },
    selected = tabs.indexOf(SimpleGoChatTab.tab.value).takeIf { it >= 0 },
    description = stringResource(MR.strings.sx_chats_filter)
  ) { i ->
    SimpleGoChatTab.select(tabs[i])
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

@Composable
private fun BoxScope.SimpleGoChatListContent(listState: LazyListState) {
  val palette = simpleGoPalette()
  val allChats = remember { chatModel.chats }
  val activeFilter = remember { chatModel.activeChatTagFilter }
  when {
    chatModel.chatRunning.value == null ->
      Text(stringResource(MR.strings.loading_chats), Modifier.align(Alignment.Center), style = simpleGoTextStyle(14f, palette.secondary, align = TextAlign.Center))
    shouldShowOnboarding() -> ConnectOnboardingView()
    else -> {
      val noLink = remember { mutableStateOf(false) }
      val noLinkChats = remember { mutableStateOf<Set<String>>(emptySet()) }
      val filtered = filteredChats(noLink, noLinkChats, "", allChats.value.toList(), activeFilter.value)
      // B30: the private notes conversation is not a row of the list; it shows as "Earlier notes" in the Vault
      val chats = SimpleGoChatTab.sorted(filtered.filter { it.chatInfo !is ChatInfo.Local }, SimpleGoRootSwitches.contactsByName.value) { it.chatInfo.chatViewName }
      CompositionLocalProvider(LocalSimpleGoChatRows provides true) {
        LazyColumn(Modifier.fillMaxSize(), listState) {
          itemsIndexed(chats, key = { _, chat -> chat.remoteHostId to chat.id }) { index, chat ->
            val nextChatSelected = remember(chat.id, chats) { derivedStateOf {
              chatModel.chatId.value != null && chats.getOrNull(index + 1)?.id == chatModel.chatId.value
            } }
            ChatListNavLinkView(chat, nextChatSelected)
          }
        }
      }
      if (chats.isEmpty()) {
        val text = when (val f = activeFilter.value) {
          null -> stringResource(if (allChats.value.isEmpty()) MR.strings.you_have_no_chats else MR.strings.no_chats)
          is ActiveFilter.Unread -> stringResource(MR.strings.sx_chats_no_unread)
          is ActiveFilter.UserTag -> String.format(stringResource(MR.strings.no_chats_in_list), f.tag.chatTagText)
          else -> stringResource(MR.strings.no_filtered_chats)
        }
        Text(text, Modifier.align(Alignment.Center), style = simpleGoTextStyle(14f, palette.secondary, align = TextAlign.Center))
      }
    }
  }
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
      delay(delayMs.toLong())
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
      delay(delayMs.toLong())
      p.animateTo(1f, tween(ms))
    } else {
      p.animateTo(0f, tween(120))
    }
  }
  return graphicsLayer { alpha = p.value }
}
