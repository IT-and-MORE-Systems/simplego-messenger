package chat.simplex.common.views.vault

import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.simplego.keyboard.SgEmojiSmiley
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.*
import chat.simplex.common.simplego.ui.SgMenus
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.SIMPLEGO_DOCK_HEIGHT
import chat.simplex.common.views.chatlist.sgEntrance
import chat.simplex.common.views.chatlist.simpleGoDockUnit
import chat.simplex.common.simplego.motion.SgSlide
import chat.simplex.common.views.chatlist.simpleGoBelowStatusBar
import chat.simplex.common.views.chatlist.simpleGoCovered
import chat.simplex.common.views.chatlist.simpleGoVaultAreaMenu
import chat.simplex.common.views.helpers.generalGetString
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// Navigation

/** A page of the Vault above its home (which is the Vault tab of the chat list). */
sealed class VaultPage {
  data class Area(val area: VaultArea) : VaultPage()
  data class Folder(val area: VaultArea, val folder: Long) : VaultPage()
  data class Item(val id: Long) : VaultPage()
  data class View(val id: Long) : VaultPage()
  data class Note(val id: Long?, val folder: Long?) : VaultPage()
  data object Located : VaultPage()
  data class Target(val ids: List<Long>, val area: VaultArea, val copy: Boolean, val after: () -> Unit = {}) : VaultPage()
}

/** A question of the Vault: a title, a line, an optional text field, the confirming button. */
class VaultDialog(
  val title: String,
  val message: String? = null,
  val input: String? = null,
  val confirm: String,
  val destructive: Boolean = false,
  /** A second, red action below the buttons (the folder's "Delete folder"). */
  val extra: Pair<String, () -> Unit>? = null,
  val onConfirm: (String) -> Unit,
)

/**
 * Where the Vault is: the pages pushed above the home, a question, a short note. In memory only; reset
 * when the Vault tab is left or the messenger locks.
 */
object VaultNav {
  class Entry(val page: VaultPage, val key: Int) {
    val leaving = mutableStateOf(false)
  }

  val entries = mutableStateListOf<Entry>()
  val dialog = mutableStateOf<VaultDialog?>(null)
  val toast = mutableStateOf<String?>(null)
  private var nextKey = 0

  /** The pages that are open (not leaving). */
  val open: List<Entry> get() = entries.filter { !it.leaving.value }

  val isOpen: Boolean get() = open.isNotEmpty() || dialog.value != null

  fun push(page: VaultPage) {
    entries.add(Entry(page, nextKey++))
  }

  /** One step back: the question first, then the top page; false when only the home is left. */
  fun back(): Boolean {
    if (dialog.value != null) {
      dialog.value = null
      return true
    }
    val top = open.lastOrNull() ?: return false
    top.leaving.value = true
    return true
  }

  /** Closes the pages down to and including the first one that matches [predicate]. */
  fun popTo(predicate: (VaultPage) -> Boolean) {
    val i = entries.indexOfFirst { !it.leaving.value && predicate(it.page) }
    if (i < 0) return
    entries.drop(i).forEach { it.leaving.value = true }
  }

  fun reset() {
    entries.clear()
    dialog.value = null
    toast.value = null
  }

  fun removeGone(e: Entry) {
    entries.remove(e)
  }

  fun say(text: String) {
    toast.value = text
  }
}

/**
 * The pages of the Vault over the chat list: each comes in from the right in 560 ms
 * (cubic-bezier(.32,.72,0,1)) over the page below, which gives way by a third and darkens; back is
 * the reverse. Above them a question and a short note. Ends above the dock.
 */
@Composable
fun SimpleGoVaultPages(bottomInset: Dp, enabled: Boolean) {
  // A closed Vault (hard lock, erase, another root) leaves no page open
  val closings = SimpleGoVault.closings.value
  LaunchedEffect(closings) { if (closings > 0) VaultNav.reset() }
  if (VaultNav.isOpen) BackHandler(enabled = enabled) { VaultNav.back() }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = maxWidth
    val entries = VaultNav.entries.toList()
    // A question over the pages covers them too
    val questionOpen = VaultNav.dialog.value != null
    entries.forEachIndexed { i, e ->
      key(e.key) {
        val coveredBy = entries.drop(i + 1).any { !it.leaving.value }
        VaultPushLayer(e, coveredBy, coveredBy || questionOpen, width) {
          VaultPageContent(e.page, bottomInset)
        }
      }
    }
    SimpleGoVaultOverlays(bottomInset)
  }
}

/** The question and the short note of the Vault. */
@Composable
fun SimpleGoVaultOverlays(bottomInset: Dp) {
  VaultDialogLayer()
  VaultToastLayer(bottomInset)
}

@Composable
private fun VaultPushLayer(e: VaultNav.Entry, covered: Boolean, hiddenFromReaders: Boolean, width: Dp, content: @Composable () -> Unit) {
  val enter = remember { Animatable(0f) }
  val cover = remember { Animatable(0f) }
  val leaving = e.leaving.value
  // Release 5: a page comes in 760 ms and goes in 680, the one that gives way with it, on the common curve
  LaunchedEffect(leaving) {
    if (leaving) {
      enter.animateTo(0f, tween(SgSlide.PAGE_OUT_MS, easing = SgSlide.Curve))
      VaultNav.removeGone(e)
    } else enter.animateTo(1f, tween(SgSlide.PAGE_IN_MS, easing = SgSlide.Curve))
  }
  LaunchedEffect(covered) { cover.animateTo(if (covered) 1f else 0f, tween(if (covered) SgSlide.PAGE_IN_MS else SgSlide.PAGE_OUT_MS, easing = SgSlide.Curve)) }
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
      // A page takes every touch: nothing below it reacts
      .pointerInput(Unit) { detectTapGestures { } }
  ) {
    // B32: a page with another page above it is not read by TalkBack
    Box(Modifier.fillMaxSize().simpleGoCovered(hiddenFromReaders)) { content() }
    if (cover.value > 0f) Box(Modifier.matchParentSize().background(SimpleGo.Background.copy(alpha = 0.92f * cover.value)))
  }
}

@Composable
private fun VaultPageContent(page: VaultPage, bottomInset: Dp) {
  when (page) {
    is VaultPage.Area -> VaultListPage(page.area, null, bottomInset)
    is VaultPage.Folder -> VaultListPage(page.area, page.folder, bottomInset)
    is VaultPage.Item -> VaultItemPage(page.id, bottomInset)
    is VaultPage.View -> VaultViewerPage(page.id)
    is VaultPage.Note -> VaultNotePage(page.id, page.folder, bottomInset)
    is VaultPage.Located -> VaultLocatedPage(bottomInset)
    is VaultPage.Target -> VaultTargetPage(page, bottomInset)
  }
}

/** Opens an item: notes in their editor, everything else on its file page. */
internal fun openEntry(e: VaultEntry) {
  if (e.kind == VaultKind.NOTE) VaultNav.push(VaultPage.Note(e.id, e.folder)) else VaultNav.push(VaultPage.Item(e.id))
}

/** Reloads [block] after every change of the Vault. */
@Composable
internal fun <T> vaultState(vararg keys: Any?, block: SimpleGoVaultBackend.() -> T): State<T?> {
  val changes = SimpleGoVault.changes.value
  return produceState<T?>(null, changes, *keys) { value = SimpleGoVault.io(block) }
}

// The home (the Vault tab of the chat list)

/**
 * The Vault home of Vault8-B: the grid of seven areas and a free slot (2 x 4, rows 76, gap 12, 16 from
 * the edges), the location card and the legend, then "Recently added". Shown in the level-2 frame of the
 * main screen (B35); [below] is what lies over its lower end.
 */
@Composable
fun SimpleGoVaultHome(below: Dp, entrance: Boolean = false) {
  if (!SimpleGoVault.enabled) return
  val u = simpleGoDockUnit()
  val home by vaultState { home() }
  val h = home
  BoxWithConstraints(Modifier.fillMaxSize()) {
  val nameSize = vaultTileNameSize(maxWidth)
  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = below + 16.dp)
  ) {
    val areas = VaultArea.entries
    val cells: List<VaultArea?> = areas + listOf(null)
    // Release 5: the contents of the page come row by row, both columns together, when the page comes
    var next = 0
    fun row(): Int = next++
    cells.chunked(2).forEachIndexed { r, pair ->
      if (r > 0) Spacer(Modifier.height(12.dp))
      val at = row()
      Row(Modifier.fillMaxWidth().height(76.dp).vaultComesIn(entrance, at, u), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        pair.forEach { a ->
          val m = Modifier.weight(1f).fillMaxHeight()
          if (a == null) VaultFreeSlotTile(m, nameSize) else VaultAreaTile(a, h?.counts?.get(a), m, nameSize, menu = { SgMenus.show(simpleGoVaultAreaMenu(a) { VaultNav.push(VaultPage.Area(a)) }) }) { VaultNav.push(VaultPage.Area(a)) }
        }
      }
    }
    val located = h?.located.orEmpty()
    if (located.isNotEmpty()) {
      Spacer(Modifier.height(14.dp))
      Box(Modifier.vaultComesIn(entrance, row(), u)) { VaultLocationCard(located) { VaultNav.push(VaultPage.Located) } }
    }
    Spacer(Modifier.height(14.dp))
    Box(Modifier.vaultComesIn(entrance, row(), u)) { VaultLegend() }
    val recent = h?.recent.orEmpty()
    if (recent.isNotEmpty()) {
      Spacer(Modifier.height(18.dp))
      val at = row()
      Box(Modifier.vaultComesIn(entrance, at, u)) { VaultCaption(stringResource(MR.strings.sx_vault_recent)) }
      VaultCard {
        recent.forEachIndexed { i, e ->
          if (i > 0) VaultRowDivider(78.dp)
          Box(Modifier.vaultComesIn(entrance, at + 1 + i, u)) {
            VaultItemRow(e, selecting = false, selected = false, showFolder = null, onLongClick = { openEntry(e) }) { openEntry(e) }
          }
        }
      }
    }
  }
  }
}

/** A row of the Vault's home rises into place when the home comes with its page, the [row]th after the first (release 5). */
@Composable
private fun Modifier.vaultComesIn(entrance: Boolean, row: Int, u: Dp): Modifier =
  sgEntrance(entrance, delayMs = 130 + row * SgSlide.CONTENT_ROW_MS, from = 14f, u)

/**
 * The size of the names on the tiles: 15 as on the Phone, one size for every tile. On a screen narrower
 * than the Phone's 480 px the longest name ("Sprachnachrichten") would be cut at 15; then every name gets
 * the largest size at which the longest one fits on one line (B30: px become dp, adapted).
 */
@Composable
private fun vaultTileNameSize(width: Dp): Float {
  val measurer = androidx.compose.ui.text.rememberTextMeasurer()
  val density = LocalDensity.current
  val names = VaultArea.entries.map { stringResource(areaName(it)) } + stringResource(MR.strings.sx_vault_free_slot)
  return remember(width, names, density) {
    // Tile: (width - 2 x 16 - 12) / 2; inside: border 2 x 2, padding 2 x 12, Leuchtring 40, gap 10
    val available = with(density) { (((width - 44.dp) / 2) - 4.dp - 24.dp - 40.dp - 10.dp).toPx() }
    val widest = names.maxOf { measurer.measure(it, simpleGoTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, softWrap = false).size.width }
    if (widest <= available) 15f else (kotlin.math.floor(15f * available / widest * 2f) / 2f).coerceAtLeast(11f)
  }
}

/** A tile of the home: the Leuchtring 40, 10 dp, the name (15, 600, one line) and the count (13, #B4B4BB), centred on the tile's middle. A long press opens its [menu]. */
@Composable
private fun VaultAreaTile(a: VaultArea, count: Int?, modifier: Modifier, nameSize: Float, menu: () -> Unit, onClick: () -> Unit) {
  val name = stringResource(areaName(a))
  Row(
    modifier
      .clip(RoundedCornerShape(22.dp))
      .background(VaultColors.Tile)
      .border(2.dp, VaultColors.TileBorder, RoundedCornerShape(22.dp))
      .combinedClickable(role = Role.Button, onLongClickLabel = stringResource(MR.strings.sx_fav_menu), onLongClick = menu, onClick = onClick)
      .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Leuchtring(VaultIcons.area(a), 40.dp, 18.dp)
    Column(verticalArrangement = Arrangement.Center) {
      Text(name, style = simpleGoTextStyle(nameSize, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / nameSize), maxLines = 1, softWrap = false)
      Text(if (count == null) " " else areaCount(a, count), style = simpleGoTextStyle(13f, VaultColors.Count, lineHeight = 17f / 13f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun VaultFreeSlotTile(modifier: Modifier, nameSize: Float) {
  Row(
    modifier
      .clip(RoundedCornerShape(22.dp))
      .background(VaultColors.Tile)
      .border(2.dp, VaultColors.TileBorder, RoundedCornerShape(22.dp))
      .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    VaultFreeSlotIcon(40.dp)
    Text(stringResource(MR.strings.sx_vault_free_slot), style = simpleGoTextStyle(nameSize, VaultColors.FreeSlotText, FontWeight.SemiBold, lineHeight = 20f / nameSize), maxLines = 1)
  }
}

/** The red card when items show where they were made. */
@Composable
private fun VaultLocationCard(located: List<VaultEntry>, onClick: () -> Unit) {
  val n = located.size
  val pictures = located.all { it.kind == VaultKind.PICTURE }
  val title = when {
    pictures && n == 1 -> stringResource(MR.strings.sx_vault_location_card_photo_one)
    pictures -> stringResource(MR.strings.sx_vault_location_card_photos).format(n)
    n == 1 -> stringResource(MR.strings.sx_vault_location_card_item_one)
    else -> stringResource(MR.strings.sx_vault_location_card_items).format(n)
  }
  val shape = RoundedCornerShape(18.dp)
  Row(
    Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(Brush.verticalGradient(listOf(VaultColors.LocationCardTop, VaultColors.Tile)))
      .border(1.5.dp, VaultColors.LocationCardBorder, shape)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    VaultShield(VaultMarkKind.LOCATION, 24.dp)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = simpleGoTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 21f / 16f))
      Text(stringResource(MR.strings.sx_vault_location_card_hint), style = simpleGoTextStyle(14f, VaultColors.Count, lineHeight = 19f / 14f))
    }
  }
}

@Composable
private fun VaultLegend() {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
    listOf(
      VaultMarkKind.CLEAN to MR.strings.sx_vault_legend_clean,
      VaultMarkKind.META to MR.strings.sx_vault_legend_metadata,
      VaultMarkKind.LOCATION to MR.strings.sx_vault_legend_location,
    ).forEachIndexed { i, (m, s) ->
      if (i > 0) Spacer(Modifier.width(18.dp))
      VaultShield(m, 16.dp)
      Spacer(Modifier.width(6.dp))
      Text(stringResource(s), style = simpleGoTextStyle(13f, VaultColors.Count, lineHeight = 17f / 13f))
    }
  }
}

// Areas and folders

/** Choosing several: the chosen items and folders of one page. */
private class Selection {
  val on = mutableStateOf(false)
  val ids = mutableStateListOf<Long>()

  fun toggle(id: Long) {
    if (id in ids) ids.remove(id) else ids.add(id)
  }

  fun start(id: Long?) {
    on.value = true
    if (id != null && id !in ids) ids.add(id)
  }

  fun stop() {
    on.value = false
    ids.clear()
  }
}

/**
 * An area page (VaultArea) or a folder page (VaultFolder): "From contacts" and "My folders" at the top
 * of an area, the folders inside a folder, then the items as thumbnails or a detail list (the view of
 * the area, remembered per area and profile). "Select" or a long press chooses several (VaultSelect).
 */
@Composable
private fun VaultListPage(area: VaultArea, folder: Long?, bottomInset: Dp) {
  val listing by vaultState(area, folder) { list(area, folder) }
  val folderInfo by vaultState(folder) { folder?.let { folder(it) } }
  val gridSetting by vaultState(area) { gridView(area) }
  val grid = area != VaultArea.NOTES && (gridSetting ?: area.thumbnailsByDefault)
  val selection = remember(area, folder) { Selection() }
  val scope = rememberCoroutineScope()
  if (selection.on.value) BackHandler { selection.stop() }
  val all = listing?.let { l -> l.folders.map { it.id } + l.items.map { it.id } }.orEmpty()

  Column(Modifier.fillMaxSize().simpleGoBelowStatusBar()) {
    val title = if (folder == null) stringResource(areaName(area)) else folderInfo?.name ?: ""
    val subtitle = if (folder == null) null else folderInfo?.let {
      stringResource(areaName(area)) + " · " + stringResource(if (it.fromContact) MR.strings.sx_vault_from_the_chat else MR.strings.sx_vault_my_folder)
    }
    VaultHeader(
      title, back = { if (selection.on.value) selection.stop() else VaultNav.back() }, subtitle = subtitle,
      endButtons = (if (area != VaultArea.NOTES) 1 else 0) + (if (folder != null) 1 else 0),
    ) {
      Row {
        if (area != VaultArea.NOTES) {
          VaultHeaderButton(
            if (grid) VaultIcons.ListView else VaultIcons.Grid,
            stringResource(if (grid) MR.strings.sx_vault_show_list else MR.strings.sx_vault_show_grid)
          ) { scope.launch { SimpleGoVault.change { setGridView(area, !grid) } } }
        }
        if (folder != null && folderInfo != null) {
          VaultHeaderButton(VaultIcons.More, stringResource(MR.strings.sx_vault_folder_actions)) { folderActions(folderInfo!!) }
        }
      }
    }
    if (selection.on.value) {
      Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 14.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(MR.strings.sx_vault_selected).format(selection.ids.size), Modifier.weight(1f), style = simpleGoTextStyle(15f, VaultColors.Count, FontWeight.Medium))
        VaultTextButton(stringResource(if (selection.ids.size == all.size && all.isNotEmpty()) MR.strings.sx_vault_select_none else MR.strings.sx_vault_select_all)) {
          if (selection.ids.size == all.size) selection.ids.clear() else {
            selection.ids.clear()
            selection.ids.addAll(all)
          }
        }
      }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
      val l = listing
      if (l != null) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
          if (area == VaultArea.NOTES && folder == null) earlierNotes()
          val contactFolders = l.folders.filter { it.fromContact }
          val ownFolders = l.folders.filter { !it.fromContact }
          fun folderGroup(caption: Int, list: List<VaultFolderEntry>) {
            if (list.isEmpty()) return
            item(key = "cap$caption") { VaultCaption(generalGetString(if (caption == 0) MR.strings.sx_vault_from_contacts else MR.strings.sx_vault_my_folders)) }
            item(key = "card$caption") {
              VaultCard {
                list.forEachIndexed { i, f ->
                  if (i > 0) VaultRowDivider(78.dp)
                  VaultRow(
                    f.name, areaCount(area, f.count),
                    leading = {
                      if (selection.on.value) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                          VaultCheck(f.id in selection.ids)
                          VaultFolderDisc(f)
                        }
                      } else VaultFolderDisc(f)
                    },
                    modifier = Modifier.vaultRowIn(i, "f${f.id}"),
                    chevron = !selection.on.value,
                    onLongClick = { selection.start(f.id) },
                  ) { if (selection.on.value) selection.toggle(f.id) else VaultNav.push(VaultPage.Folder(area, f.id)) }
                }
              }
            }
            item(key = "gap$caption") { Spacer(Modifier.height(16.dp)) }
          }
          if (folder == null) {
            folderGroup(0, contactFolders)
            folderGroup(1, ownFolders)
          } else folderGroup(1, l.folders)
          if (l.items.isNotEmpty()) {
            if (folder == null) {
              item(key = "loose") { VaultCaption(stringResource(MR.strings.sx_vault_not_in_folder).format(l.items.size)) }
              itemsBlock(l.items, grid, selection, "a")
            } else {
              // Inside a folder: by date (VaultFolder)
              l.items.groupBy { dateGroup(it.receivedAt) }.toSortedMap().forEach { (g, items) ->
                item(key = "date$g") { VaultCaption(generalGetString(dateGroupName(g))) }
                itemsBlock(items, grid, selection, "d$g")
              }
            }
          }
          // Notes: "New folder" is a row of the list, the plate below is "New note"
          if (area == VaultArea.NOTES && !selection.on.value) {
            item(key = "newfolder") {
              VaultCard(Modifier.padding(bottom = 16.dp)) {
                VaultRow(
                  stringResource(MR.strings.sx_vault_new_folder), null,
                  leading = { Leuchtring(VaultIcons.Plus, 44.dp, 20.dp) }, chevron = false,
                ) { newFolder(area, folder) }
              }
            }
          }
          if (l.items.isEmpty() && l.folders.isEmpty() && area != VaultArea.NOTES) {
            item(key = "empty") {
              Text(
                stringResource(MR.strings.sx_vault_empty), Modifier.fillMaxWidth().padding(top = 48.dp),
                style = simpleGoTextStyle(15f, VaultColors.Header, align = TextAlign.Center)
              )
            }
          }
        }
      }
    }
    // The bottom: Select and New folder (New note in Notes), or the bar of choosing several
    Box(Modifier.fillMaxWidth().padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset)) {
      if (selection.on.value) {
        VaultSelectionBar(area, selection.ids.toList(), listing?.items.orEmpty()) { selection.stop() }
      } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          VaultPill(stringResource(MR.strings.sx_vault_select), filled = false, modifier = Modifier.weight(1f), enabled = all.isNotEmpty()) { selection.start(null) }
          if (area == VaultArea.NOTES) {
            VaultPill(stringResource(MR.strings.sx_vault_new_note), filled = true, modifier = Modifier.weight(1.2f), icon = VaultIcons.Plus) { VaultNav.push(VaultPage.Note(null, folder)) }
          } else {
            VaultPill(stringResource(MR.strings.sx_vault_new_folder), filled = true, modifier = Modifier.weight(1.2f), icon = VaultIcons.Plus) { newFolder(area, folder) }
          }
        }
      }
    }
  }
}

private fun LazyListScope.itemsBlock(items: List<VaultEntry>, grid: Boolean, selection: Selection, prefix: String) {
  if (grid) {
    items.chunked(3).forEachIndexed { r, row ->
      item(key = "$prefix-row$r-${row.first().id}") {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).vaultRowIn(r, "$prefix$r${row.first().id}"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          row.forEach { e ->
            VaultItemTile(e, selection.on.value, e.id in selection.ids, Modifier.weight(1f), onLongClick = { selection.start(e.id) }) {
              if (selection.on.value) selection.toggle(e.id) else openEntry(e)
            }
          }
          repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  } else {
    item(key = "$prefix-list") {
      VaultCard(Modifier.padding(bottom = 16.dp)) {
        items.forEachIndexed { i, e ->
          if (i > 0) VaultRowDivider(78.dp)
          Box(Modifier.vaultRowIn(i, "$prefix${e.id}")) {
            VaultItemRow(e, selection.on.value, e.id in selection.ids, onLongClick = { selection.start(e.id) }) {
              if (selection.on.value) selection.toggle(e.id) else openEntry(e)
            }
          }
        }
      }
    }
  }
}

/** 0 today, 1 yesterday, 2 the last seven days, 3 earlier. */
private fun dateGroup(ms: Long): Int {
  val zone = ZoneId.systemDefault()
  val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
  val today = LocalDate.now(zone)
  return when {
    !d.isBefore(today) -> 0
    d == today.minusDays(1) -> 1
    d.isAfter(today.minusDays(8)) -> 2
    else -> 3
  }
}

private fun dateGroupName(g: Int) = when (g) {
  0 -> MR.strings.sx_vault_group_today
  1 -> MR.strings.sx_vault_group_yesterday
  2 -> MR.strings.sx_vault_group_last_week
  else -> MR.strings.sx_vault_group_earlier
}

private fun newFolder(area: VaultArea, parent: Long?) {
  VaultNav.dialog.value = VaultDialog(
    title = generalGetString(MR.strings.sx_vault_new_folder),
    input = "",
    confirm = generalGetString(MR.strings.sx_vault_create),
  ) { name ->
    if (name.isNotBlank()) vaultLaunch { SimpleGoVault.change { mkdir(area, parent, name.trim()) }.onFailure { failed() } }
  }
}

/** The folder's actions: rename it, or delete it with everything in it after a question. */
private fun folderActions(f: VaultFolderEntry) {
  VaultNav.dialog.value = VaultDialog(
    title = generalGetString(MR.strings.sx_vault_rename_folder),
    input = f.name,
    confirm = generalGetString(MR.strings.sx_vault_rename),
    extra = generalGetString(MR.strings.sx_vault_delete_folder) to {
      VaultNav.dialog.value = VaultDialog(
        title = generalGetString(MR.strings.sx_vault_delete_folder_question).format(f.name),
        message = if (f.count > 0) generalGetString(MR.strings.sx_vault_delete_folder_hint).format(f.count) else null,
        confirm = generalGetString(MR.strings.sx_vault_delete),
        destructive = true,
      ) {
        vaultLaunch {
          SimpleGoVault.change { delete(f.id) }.onFailure { failed() }.onSuccess { VaultNav.popTo { it is VaultPage.Folder && it.folder == f.id } }
        }
      }
    },
  ) { name ->
    if (name.isNotBlank() && name != f.name) vaultLaunch { SimpleGoVault.change { rename(f.id, name.trim()) }.onFailure { failed() } }
  }
}

internal fun failed() = VaultNav.say(generalGetString(MR.strings.sx_vault_failed))

private val vaultScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

internal fun vaultLaunch(block: suspend () -> Unit) {
  vaultScope.launch { block() }
}

/** The bar of choosing several (VaultSelect): Move, Copy, Clean, Delete, four equal fields. */
@Composable
private fun VaultSelectionBar(area: VaultArea, ids: List<Long>, items: List<VaultEntry>, done: () -> Unit) {
  val itemIds = items.map { it.id }.toSet()
  val onlyItems = ids.isNotEmpty() && ids.all { it in itemIds }
  Column(Modifier.fillMaxWidth().background(VaultColors.Tile.copy(alpha = 0.96f))) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(VaultColors.Divider))
    Row(Modifier.fillMaxWidth().height(104.dp), verticalAlignment = Alignment.CenterVertically) {
      val enabled = ids.isNotEmpty()
      VaultAction(VaultIcons.Move, stringResource(MR.strings.sx_vault_move), Modifier.weight(1f), enabled = enabled) {
        VaultNav.push(VaultPage.Target(ids, area, copy = false, after = done))
      }
      VaultBarLine()
      VaultAction(VaultIcons.Copy, stringResource(MR.strings.sx_vault_copy), Modifier.weight(1f), enabled = enabled) {
        VaultNav.push(VaultPage.Target(ids, area, copy = true, after = done))
      }
      VaultBarLine()
      VaultAction(VaultIcons.Clean, stringResource(MR.strings.sx_vault_clean), Modifier.weight(1f), enabled = onlyItems && area != VaultArea.NOTES) {
        cleanAll(ids, done)
      }
      VaultBarLine()
      VaultAction(VaultIcons.Delete, stringResource(MR.strings.sx_vault_delete), Modifier.weight(1f), enabled = enabled) {
        VaultNav.dialog.value = VaultDialog(
          title = generalGetString(MR.strings.sx_vault_delete_question).format(ids.size),
          message = generalGetString(MR.strings.sx_vault_delete_hint),
          confirm = generalGetString(MR.strings.sx_vault_delete),
          destructive = true,
        ) {
          vaultLaunch {
            var failures = 0
            ids.forEach { id -> SimpleGoVault.change { delete(id) }.onFailure { failures++ } }
            if (failures > 0) failed()
            done()
          }
        }
      }
    }
  }
}

@Composable
private fun VaultBarLine() {
  Box(Modifier.width(1.dp).height(56.dp).background(VaultColors.Divider))
}

/** Clean on every chosen item, then one summary ("12 cleaned · 2 had nothing · 1 cannot be cleaned yet"). */
internal fun cleanAll(ids: List<Long>, done: () -> Unit) {
  VaultNav.say(generalGetString(MR.strings.sx_vault_cleaning).format(ids.size))
  vaultLaunch {
    val outcomes = ids.map { id -> SimpleGoVault.change { clean(id) }.getOrNull() }
    val c = vaultCleanCounts(outcomes)
    VaultNav.say(cleanSummary(c.cleaned, c.nothing, c.notPossible))
    done()
  }
}

/** The counts of one summary after Clean; a failed item counts as not possible. */
internal data class VaultCleanCounts(val cleaned: Int, val nothing: Int, val notPossible: Int)

internal fun vaultCleanCounts(outcomes: List<VaultCleanOutcome?>) = VaultCleanCounts(
  outcomes.count { it == VaultCleanOutcome.CLEANED },
  outcomes.count { it == VaultCleanOutcome.NOTHING },
  outcomes.count { it != VaultCleanOutcome.CLEANED && it != VaultCleanOutcome.NOTHING },
)

/** The folders that cannot be the target of moving or copying [ids]: those folders themselves and every folder below them. */
internal fun vaultTargetExcluded(folders: List<VaultFolderEntry>, ids: Collection<Long>): Set<Long> {
  val out = HashSet<Long>(ids)
  var grew = true
  while (grew) {
    grew = false
    folders.forEach { f -> if (f.parent != null && f.parent in out && out.add(f.id)) grew = true }
  }
  return out
}

internal fun cleanSummary(cleaned: Int, nothing: Int, notPossible: Int): String = listOfNotNull(
  if (cleaned > 0) generalGetString(MR.strings.sx_vault_summary_cleaned).format(cleaned) else null,
  if (nothing > 0) generalGetString(MR.strings.sx_vault_summary_nothing).format(nothing) else null,
  if (notPossible > 0) generalGetString(MR.strings.sx_vault_summary_not_possible).format(notPossible) else null,
).joinToString(" · ")

// Earlier notes (the private notes conversation, read only)

/**
 * The content of the old private notes conversation at the top of Notes, read only (B30): its texts and
 * the names of its attachments, newest first. Nothing is moved.
 */
private fun LazyListScope.earlierNotes() {
  item(key = "earlier") { EarlierNotes() }
}

@Composable
private fun EarlierNotes() {
  val notes = produceState<List<ChatItem>?>(null) {
    val folder = chatModel.chats.value.firstOrNull { it.chatInfo is ChatInfo.Local }
    value = if (folder == null) emptyList() else runCatching {
      val info = folder.chatInfo as ChatInfo.Local
      chatModel.controller.apiGetChat(folder.remoteHostId, ChatType.Local, info.apiId, null, pagination = ChatPagination.Last(200))?.first?.chatItems
        ?.filter { it.content.msgContent != null }?.reversed()
    }.getOrNull().orEmpty()
  }.value ?: return
  if (notes.isEmpty()) return
  Column {
    VaultCaption(stringResource(MR.strings.sx_vault_earlier_notes))
    VaultCard {
      notes.forEachIndexed { i, ci ->
        if (i > 0) VaultRowDivider(16.dp)
        val file = ci.file
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          if (file != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              SimpleGoIconView(VaultIcons.File, 16.dp, SimpleGo.Gold)
              Text(file.fileName, style = simpleGoTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
          if (ci.content.text.isNotEmpty()) Text(ci.content.text, style = simpleGoTextStyle(15f, SimpleGo.Text, lineHeight = 21f / 15f), maxLines = 6, overflow = TextOverflow.Ellipsis)
          Text(vaultDate(ci.meta.itemTs.toEpochMilliseconds()), style = simpleGoTextStyle(13f, VaultColors.Count))
        }
      }
    }
    Text(stringResource(MR.strings.sx_vault_earlier_notes_hint), Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 16.dp), style = simpleGoTextStyle(13f, VaultColors.Header, lineHeight = 18f / 13f))
  }
}

// The file page

/**
 * The file page (FileDetail, Vault6-Metadata 3): the picture or type icon, name, type and size; from,
 * received, in the vault, the disappearing mark; METADATA IN THIS FILE with "Remove metadata"; the
 * actions Move, Copy, Rename, Clean, Delete. A type the app cannot show says so in one line.
 */
@Composable
private fun VaultItemPage(id: Long, bottomInset: Dp) {
  val entry by vaultState(id) { entry(id) }
  val e = entry
  val place by vaultState(id, e?.folder) { e?.folder?.let { folder(it) } }
  val meta = remember(id) { mutableStateOf<VaultMetadata?>(null) }
  val metaRead = remember(id) { mutableStateOf(false) }
  val changes = SimpleGoVault.changes.value
  LaunchedEffect(id, changes, e?.size) {
    meta.value = SimpleGoVault.io { metadata(id) }
    metaRead.value = true
  }
  val playable by vaultState(id) { playable(id) }
  Column(Modifier.fillMaxSize().simpleGoBelowStatusBar()) {
    VaultHeader(if (e == null) "" else vaultName(e), back = { VaultNav.back() })
    if (e == null) return@Column
    Column(
      Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      val picture = vaultPicture(e, 480)
      val canOpen = e.kind == VaultKind.PICTURE || playable == true || e.kind == VaultKind.DOCUMENT || e.kind == VaultKind.NOTE
      Box(
        Modifier.size(if (picture != null) 160.dp else 104.dp).clip(RoundedCornerShape(24.dp))
          .then(if (picture != null) Modifier else Modifier.simpleGoGlow(18.dp, SimpleGo.Gold.copy(alpha = 0.18f), RoundedCornerShape(24.dp)).background(SimpleGo.DiscTop.copy(alpha = 0.8f)))
          .clickable(enabled = canOpen, role = Role.Button) { VaultNav.push(VaultPage.View(id)) },
        contentAlignment = Alignment.Center
      ) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else SimpleGoIconView(VaultIcons.kind(e.kind), 48.dp, SimpleGo.Gold)
        if (e.kind == VaultKind.VIDEO && picture != null) VaultPlayMark(Modifier.align(Alignment.Center), 40.dp)
        VaultShield(e.mark, 24.dp, Modifier.align(Alignment.BottomEnd).padding(6.dp))
      }
      Text(vaultName(e), style = simpleGoTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 26f / 20f, align = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text("${vaultType(e)} · ${vaultSize(e.size)}", style = simpleGoTextStyle(14f, VaultColors.Count, FontWeight.Medium, align = TextAlign.Center))
      if (canOpen) VaultPill(stringResource(MR.strings.sx_vault_open), filled = false, icon = VaultIcons.Play.takeIf { playable == true }) { VaultNav.push(VaultPage.View(id)) }
      VaultCard {
        val from = vaultContactName(e.contactId) ?: place?.takeIf { it.fromContact }?.name
        if (from != null) {
          VaultDetailRow(stringResource(MR.strings.sx_vault_from), from)
          VaultRowDivider()
        }
        VaultDetailRow(stringResource(MR.strings.sx_vault_received), vaultDate(e.receivedAt))
        VaultRowDivider()
        VaultDetailRow(stringResource(MR.strings.sx_vault_in_the_vault), stringResource(areaName(e.area)) + (place?.let { " / ${it.name}" } ?: ""))
        if (e.disappearing) {
          VaultRowDivider()
          Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VaultTimerSign(18.dp)
            Text(stringResource(MR.strings.sx_vault_disappearing), style = simpleGoTextStyle(15f, SimpleGo.Text, FontWeight.Medium))
          }
        }
      }
      if (e.kind != VaultKind.NOTE) VaultMetadataSection(e, meta.value, metaRead.value)
      if (!canOpen) {
        Text(stringResource(MR.strings.sx_vault_cannot_show), Modifier.fillMaxWidth(), style = simpleGoTextStyle(14f, VaultColors.Count, lineHeight = 20f / 14f, align = TextAlign.Center))
      }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 8.dp)) {
    val labels = listOfNotNull(
      stringResource(MR.strings.sx_vault_move), stringResource(MR.strings.sx_vault_copy), stringResource(MR.strings.sx_vault_rename),
      if (e.kind != VaultKind.NOTE) stringResource(MR.strings.sx_vault_clean) else null, stringResource(MR.strings.sx_vault_delete),
    )
    // Every label on one line, one size for all (German "Verschieben", "Umbenennen" in five columns)
    val labelSize = vaultFitSize(labels, maxWidth / labels.size - 6.dp, 14f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
      VaultAction(VaultIcons.Move, stringResource(MR.strings.sx_vault_move), Modifier.weight(1f), labelSize = labelSize) { VaultNav.push(VaultPage.Target(listOf(id), e.area, copy = false)) }
      VaultAction(VaultIcons.Copy, stringResource(MR.strings.sx_vault_copy), Modifier.weight(1f), labelSize = labelSize) { VaultNav.push(VaultPage.Target(listOf(id), e.area, copy = true)) }
      VaultAction(VaultIcons.Rename, stringResource(MR.strings.sx_vault_rename), Modifier.weight(1f), labelSize = labelSize) {
        VaultNav.dialog.value = VaultDialog(generalGetString(MR.strings.sx_vault_rename), input = e.name, confirm = generalGetString(MR.strings.sx_vault_rename)) { name ->
          if (name.isNotBlank() && name != e.name) vaultLaunch { SimpleGoVault.change { rename(id, name.trim()) }.onFailure { failed() } }
        }
      }
      if (e.kind != VaultKind.NOTE) VaultAction(VaultIcons.Clean, stringResource(MR.strings.sx_vault_clean), Modifier.weight(1f), labelSize = labelSize) { cleanAll(listOf(id)) {} }
      VaultAction(VaultIcons.Delete, stringResource(MR.strings.sx_vault_delete), Modifier.weight(1f), red = true, labelSize = labelSize) {
        VaultNav.dialog.value = VaultDialog(
          generalGetString(MR.strings.sx_vault_delete_question).format(1), generalGetString(MR.strings.sx_vault_delete_hint),
          confirm = generalGetString(MR.strings.sx_vault_delete), destructive = true,
        ) {
          vaultLaunch {
            SimpleGoVault.change { delete(id) }.onFailure { failed() }.onSuccess { VaultNav.back() }
          }
        }
      }
    }
    }
  }
}

@Composable
private fun VaultDetailRow(label: String, value: String, valueColor: Color = SimpleGo.Text) {
  Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = simpleGoTextStyle(15f, VaultColors.Header))
    Spacer(Modifier.width(16.dp))
    Text(value, Modifier.weight(1f), style = simpleGoTextStyle(15f, valueColor, FontWeight.SemiBold, align = TextAlign.End), maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}

/** METADATA IN THIS FILE: one row per detail found (a location in red), then "Remove metadata", or the honest line. */
@Composable
private fun VaultMetadataSection(e: VaultEntry, meta: VaultMetadata?, read: Boolean) {
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
      stringResource(MR.strings.sx_vault_metadata_title).uppercase(vaultLocale()),
      Modifier.padding(top = 8.dp),
      style = simpleGoTextStyle(13f, SimpleGo.Gold, FontWeight.SemiBold, letterSpacing = androidx.compose.ui.unit.TextUnit(0.12f, androidx.compose.ui.unit.TextUnitType.Em))
    )
    when {
      !read -> Text(stringResource(MR.strings.sx_vault_metadata_reading), style = simpleGoTextStyle(14f, VaultColors.Count))
      meta == null -> Text(stringResource(MR.strings.sx_vault_metadata_too_large), style = simpleGoTextStyle(14f, VaultColors.Count, lineHeight = 20f / 14f))
      !meta.readable -> Text(stringResource(MR.strings.sx_vault_metadata_unreadable), style = simpleGoTextStyle(14f, VaultColors.Count, lineHeight = 20f / 14f))
      meta.fields.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VaultShield(VaultMarkKind.CLEAN, 20.dp)
        Text(stringResource(MR.strings.sx_vault_metadata_none), style = simpleGoTextStyle(15f, SimpleGo.Text))
      }
      else -> {
        VaultCard {
          meta.fields.forEachIndexed { i, f ->
            if (i > 0) VaultRowDivider()
            // B32: GPS fields that are all zero were blanked by the system; no number is shown as a place
            VaultDetailRow(
              stringResource(metaKindName(f.kind)),
              if (f.kind == VaultMetaKind.LOCATION_REMOVED) stringResource(MR.strings.sx_vault_location_removed) else f.value,
              if (f.kind == VaultMetaKind.LOCATION) VaultColors.Location else SimpleGo.Text
            )
          }
          val o = meta.orientation
          if (o != null && o != 1) {
            VaultRowDivider()
            VaultDetailRow(stringResource(MR.strings.sx_vault_meta_orientation), stringResource(MR.strings.sx_vault_meta_orientation_kept))
          }
        }
        if (meta.cleanable) {
          Text(stringResource(MR.strings.sx_vault_metadata_remove_hint), style = simpleGoTextStyle(14f, VaultColors.Count, lineHeight = 20f / 14f))
          VaultPill(stringResource(MR.strings.sx_vault_remove_metadata), filled = true, modifier = Modifier.fillMaxWidth(), icon = VaultIcons.Clean) { cleanAll(listOf(e.id)) {} }
        } else {
          Text(stringResource(MR.strings.sx_vault_metadata_not_possible), style = simpleGoTextStyle(14f, VaultColors.Count, lineHeight = 20f / 14f))
        }
      }
    }
  }
}

// The viewer

/**
 * Shows an item: a picture full screen on black (fitted, pinch and double tap to zoom), a video or a
 * sound in the player (from memory or a decrypting reader), a text document as text, every other type
 * with one honest line. Nothing decrypted is written anywhere.
 */
@Composable
private fun VaultViewerPage(id: Long) {
  val entry by vaultState(id) { entry(id) }
  val e = entry
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    if (e != null) {
      when (e.kind) {
        VaultKind.PICTURE -> VaultZoomPicture(e)
        VaultKind.VIDEO, VaultKind.AUDIO, VaultKind.VOICE -> {
          val playable by vaultState(id) { playable(id) }
          Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            when (playable) {
              true -> SimpleGoVault.backend?.Player(id, video = e.kind == VaultKind.VIDEO, modifier = Modifier.fillMaxWidth())
              false -> VaultHonestLine(stringResource(MR.strings.sx_vault_cannot_play))
              null -> {}
            }
          }
        }
        VaultKind.DOCUMENT -> {
          val text by vaultState(id) { text(id) }
          val t = text
          if (t != null) {
            Text(
              t, Modifier.fillMaxSize().simpleGoBelowStatusBar().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 120.dp, bottom = 40.dp),
              style = simpleGoTextStyle(15f, SimpleGo.Text, lineHeight = 22f / 15f)
            )
          } else VaultHonestLine(stringResource(MR.strings.sx_vault_cannot_open_document))
        }
        else -> VaultHonestLine(stringResource(MR.strings.sx_vault_cannot_show))
      }
    }
    // The header over the picture
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))) {
      VaultHeader(
        e?.let { vaultContactName(it.contactId) ?: vaultName(it) } ?: "",
        back = { VaultNav.back() },
        subtitle = e?.let { vaultDate(it.receivedAt) }
      )
    }
  }
}

@Composable
private fun VaultHonestLine(text: String) {
  Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
    Text(text, style = simpleGoTextStyle(15f, VaultColors.Count, lineHeight = 22f / 15f, align = TextAlign.Center))
  }
}

@Composable
private fun VaultZoomPicture(e: VaultEntry) {
  val picture = vaultPicture(e, 2048)
  val scale = remember { mutableStateOf(1f) }
  val offset = remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
  Box(
    Modifier
      .fillMaxSize()
      .pointerInput(e.id) {
        detectTapGestures(onDoubleTap = { p ->
          if (scale.value > 1.05f) {
            scale.value = 1f
            offset.value = androidx.compose.ui.geometry.Offset.Zero
          } else {
            scale.value = 2.5f
            offset.value = (androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f) - p) * 1.5f
          }
        })
      }
      .pointerInput(e.id) {
        detectTransformGestures { _, pan, zoom, _ ->
          val s = (scale.value * zoom).coerceIn(1f, 4f)
          scale.value = s
          offset.value = if (s <= 1f) androidx.compose.ui.geometry.Offset.Zero else offset.value + pan
        }
      },
    contentAlignment = Alignment.Center
  ) {
    if (picture != null) {
      Image(
        picture, e.name,
        Modifier.fillMaxSize().graphicsLayer {
          scaleX = scale.value
          scaleY = scale.value
          translationX = offset.value.x
          translationY = offset.value.y
        },
        contentScale = ContentScale.Fit
      )
    }
  }
}

// Notes

/** A text note: written and edited here, saved in the Vault (its text is encrypted like every item). */
@Composable
private fun VaultNotePage(id: Long?, folder: Long?, bottomInset: Dp) {
  val loaded = remember(id) { mutableStateOf(id == null) }
  val text = remember(id) { mutableStateOf("") }
  val original = remember(id) { mutableStateOf("") }
  LaunchedEffect(id) {
    if (id != null) {
      val t = SimpleGoVault.io { noteText(id) } ?: ""
      text.value = t
      original.value = t
      loaded.value = true
    }
  }
  fun save() {
    val t = text.value
    if (t == original.value || t.isBlank()) return
    val name = t.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(60) ?: generalGetString(MR.strings.sx_vault_kind_note)
    original.value = t
    vaultLaunch {
      if (id == null) SimpleGoVault.change { createNote(folder, name, t) }.onFailure { failed() }
      else SimpleGoVault.change { editNote(id, t); rename(id, name) }.onFailure { failed() }
    }
  }
  Column(Modifier.fillMaxSize().simpleGoBelowStatusBar()) {
    VaultHeader(stringResource(MR.strings.sx_vault_kind_note), back = { save(); VaultNav.back() })
    if (loaded.value) {
      // B33: the smiley at the start of the note (Android)
      val noteFocus = remember { FocusRequester() }
      Row(Modifier.weight(1f).fillMaxWidth()) {
        SgEmojiSmiley(focus = { noteFocus.requestFocus() }, modifier = Modifier.padding(start = 8.dp, top = 14.dp))
        BasicTextField(
          text.value, { text.value = it },
          Modifier.weight(1f).fillMaxHeight().padding(if (SgTyping.enabled) PaddingValues(start = 4.dp, top = 20.dp, end = 20.dp, bottom = 20.dp) else PaddingValues(20.dp)).focusRequester(noteFocus),
          textStyle = simpleGoTextStyle(16f, SimpleGo.Text, lineHeight = 23f / 16f),
          cursorBrush = SolidColor(SimpleGo.Gold),
          decorationBox = { inner ->
            if (text.value.isEmpty()) Text(stringResource(MR.strings.sx_vault_note_hint), style = simpleGoTextStyle(16f, VaultColors.Header))
            inner()
          }
        )
      }
      // B33: Save stays above the keyboard while it is open (the keyboard covers the dock)
      val density = LocalDensity.current
      val keyboard = with(density) { WindowInsets.ime.getBottom(density).toDp() }
      VaultPill(
        stringResource(MR.strings.sx_vault_save), filled = true,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = maxOf(SIMPLEGO_DOCK_HEIGHT + bottomInset, keyboard) + 12.dp),
        enabled = text.value != original.value && text.value.isNotBlank()
      ) {
        save()
        VaultNav.back()
      }
    } else Spacer(Modifier.weight(1f))
  }
}

// The items that show a location

@Composable
private fun VaultLocatedPage(bottomInset: Dp) {
  val home by vaultState { home() }
  val located = home?.located.orEmpty()
  val selection = remember { Selection() }
  // Ready to select all and clean
  LaunchedEffect(located.map { it.id }) {
    if (!selection.on.value && located.isNotEmpty()) {
      selection.on.value = true
      selection.ids.clear()
      selection.ids.addAll(located.map { it.id })
    }
  }
  Column(Modifier.fillMaxSize().simpleGoBelowStatusBar()) {
    VaultHeader(stringResource(MR.strings.sx_vault_located_title), back = { VaultNav.back() })
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 14.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(stringResource(MR.strings.sx_vault_selected).format(selection.ids.size), Modifier.weight(1f), style = simpleGoTextStyle(15f, VaultColors.Count, FontWeight.Medium))
      VaultTextButton(stringResource(if (selection.ids.size == located.size && located.isNotEmpty()) MR.strings.sx_vault_select_none else MR.strings.sx_vault_select_all)) {
        if (selection.ids.size == located.size) selection.ids.clear() else {
          selection.ids.clear()
          selection.ids.addAll(located.map { it.id })
        }
      }
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
      if (located.isEmpty() && home != null) item { VaultHonestLine(stringResource(MR.strings.sx_vault_located_none)) }
      else item {
        VaultCard {
          located.forEachIndexed { i, e ->
            if (i > 0) VaultRowDivider(78.dp)
            Box(Modifier.vaultRowIn(i, "loc${e.id}")) {
              VaultItemRow(e, true, e.id in selection.ids, showFolder = stringResource(areaName(e.area)), onLongClick = { selection.toggle(e.id) }) { selection.toggle(e.id) }
            }
          }
        }
      }
    }
    Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 12.dp)) {
      VaultPill(stringResource(MR.strings.sx_vault_remove_location), filled = true, modifier = Modifier.fillMaxWidth(), icon = VaultIcons.Clean, enabled = selection.ids.isNotEmpty()) {
        cleanAll(selection.ids.toList()) {}
      }
    }
  }
}

// Move and copy

/**
 * The target of a move or copy (VaultMove): the top of the area, "My folders" with "New folder", "From
 * contacts"; only folders of the same area (the store refuses others). The chosen one is outlined in
 * gold; the plate below moves or copies there.
 */
@Composable
private fun VaultTargetPage(t: VaultPage.Target, bottomInset: Dp) {
  val folders by vaultState(t.area) { folders(t.area) }
  // Not into itself or below it
  val excluded = remember(folders) { vaultTargetExcluded(folders.orEmpty(), t.ids) }
  val chosen = remember { mutableStateOf<Long?>(-1L) }
  val n = t.ids.size
  val what = areaCount(t.area, n)
  Column(Modifier.fillMaxSize().simpleGoBelowStatusBar()) {
    VaultHeader(stringResource(if (t.copy) MR.strings.sx_vault_copy_what else MR.strings.sx_vault_move_what).format(what), back = { VaultNav.back() })
    val all = folders.orEmpty().filter { it.id !in excluded }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
      item {
        VaultCard {
          TargetRow(stringResource(areaName(t.area)), stringResource(MR.strings.sx_vault_no_folder), null, chosen.value == null) { chosen.value = null }
        }
        Spacer(Modifier.height(16.dp))
      }
      val own = all.filter { !it.fromContact }
      item {
        VaultCaption(stringResource(MR.strings.sx_vault_my_folders))
        VaultCard {
          ordered(own).forEachIndexed { i, (f, depth) ->
            if (i > 0) VaultRowDivider(78.dp)
            TargetRow(f.name, areaCount(t.area, f.count), f, chosen.value == f.id, depth) { chosen.value = f.id }
          }
          if (own.isNotEmpty()) VaultRowDivider(78.dp)
          VaultRow(
            stringResource(MR.strings.sx_vault_new_folder), stringResource(MR.strings.sx_vault_in_my_folders),
            leading = { Leuchtring(VaultIcons.Plus, 44.dp, 20.dp) }, chevron = false,
          ) { newFolder(t.area, null) }
        }
        Spacer(Modifier.height(16.dp))
      }
      val contacts = all.filter { it.fromContact }
      if (contacts.isNotEmpty()) item {
        VaultCaption(stringResource(MR.strings.sx_vault_from_contacts))
        VaultCard {
          contacts.forEachIndexed { i, f ->
            if (i > 0) VaultRowDivider(78.dp)
            TargetRow(f.name, stringResource(MR.strings.sx_vault_from_the_chat) + " · " + areaCount(t.area, f.count), f, chosen.value == f.id) { chosen.value = f.id }
          }
        }
      }
    }
    val target = chosen.value
    val targetName = when (target) {
      -1L -> null
      null -> stringResource(areaName(t.area))
      else -> folders?.firstOrNull { it.id == target }?.name
    }
    VaultPill(
      if (targetName == null) stringResource(if (t.copy) MR.strings.sx_vault_copy else MR.strings.sx_vault_move)
      else stringResource(if (t.copy) MR.strings.sx_vault_copy_to else MR.strings.sx_vault_move_to).format(targetName),
      filled = true,
      modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 12.dp),
      enabled = targetName != null
    ) {
      val to = chosen.value
      vaultLaunch {
        var failures = 0
        t.ids.forEach { id -> SimpleGoVault.change { if (t.copy) copy(id, to, t.area) else move(id, to, t.area) }.onFailure { failures++ } }
        if (failures > 0) failed() else VaultNav.say(generalGetString(if (t.copy) MR.strings.sx_vault_copied else MR.strings.sx_vault_moved))
        t.after()
        VaultNav.back()
      }
    }
  }
}

/** Own folders in tree order with their depth. */
private fun ordered(folders: List<VaultFolderEntry>): List<Pair<VaultFolderEntry, Int>> {
  val out = ArrayList<Pair<VaultFolderEntry, Int>>()
  val ids = folders.map { it.id }.toSet()
  fun add(parent: Long?, depth: Int) {
    folders.filter { it.parent == parent || (depth == 0 && parent == null && it.parent != null && it.parent !in ids) }.sortedBy { it.name.lowercase() }.forEach { f ->
      if (out.none { it.first.id == f.id }) {
        out += f to depth
        add(f.id, depth + 1)
      }
    }
  }
  add(null, 0)
  return out
}

@Composable
private fun TargetRow(title: String, subtitle: String, f: VaultFolderEntry?, chosen: Boolean, depth: Int = 0, onClick: () -> Unit) {
  val shape = RoundedCornerShape(20.dp)
  Box(
    Modifier.fillMaxWidth().padding(4.dp).clip(shape)
      .then(if (chosen) Modifier.background(SimpleGo.DiscTop.copy(alpha = 0.6f)).border(2.dp, SimpleGo.Gold, shape) else Modifier)
  ) {
    VaultRow(
      title, subtitle,
      leading = {
        Row {
          if (depth > 0) Spacer(Modifier.width((16 * depth).dp))
          if (f != null) VaultFolderDisc(f) else Leuchtring(VaultIcons.Vault, 44.dp, 20.dp)
        }
      },
      chevron = false,
      onClick = onClick,
    )
  }
}

// The question and the note

@Composable
private fun VaultDialogLayer() {
  val d = VaultNav.dialog.value ?: return
  val input = remember(d) { mutableStateOf(d.input ?: "") }
  Box(
    Modifier.fillMaxSize().background(VaultColors.Scrim).pointerInput(d) { detectTapGestures { VaultNav.dialog.value = null } },
    contentAlignment = Alignment.Center
  ) {
    Column(
      Modifier.padding(horizontal = 28.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(VaultColors.Tile)
        .pointerInput(Unit) { detectTapGestures { } }.padding(22.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Text(d.title, style = simpleGoTextStyle(18f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 24f / 18f))
      if (d.message != null) Text(d.message, style = simpleGoTextStyle(14f, VaultColors.Count, lineHeight = 20f / 14f))
      if (d.input != null) {
        // The field takes the focus at once, so the keyboard opens with the dialog.
        val focus = remember(d) { FocusRequester() }
        LaunchedEffect(d) { focus.requestFocus() }
        // B33: the smiley at the start of the field (Android): folder and note names
        Row(
          Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SimpleGo.Background).padding(start = if (SgTyping.enabled) 4.dp else 0.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          SgEmojiSmiley(focus = { focus.requestFocus() })
          BasicTextField(
            input.value, { input.value = it },
            Modifier.weight(1f).padding(14.dp).focusRequester(focus),
            textStyle = simpleGoTextStyle(16f, SimpleGo.Text),
            cursorBrush = SolidColor(SimpleGo.Gold),
            singleLine = true
          )
        }
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VaultPill(stringResource(MR.strings.sx_vault_cancel), filled = false, modifier = Modifier.weight(1f)) { VaultNav.dialog.value = null }
        val confirmModifier = Modifier.weight(1f)
        if (d.destructive) {
          Box(
            confirmModifier.height(56.dp).clip(RoundedCornerShape(28.dp)).background(VaultColors.Location)
              .clickable(role = Role.Button) { VaultNav.dialog.value = null; d.onConfirm(input.value) },
            contentAlignment = Alignment.Center
          ) {
            Text(d.confirm, style = simpleGoTextStyle(17f, SimpleGo.Background, FontWeight.SemiBold))
          }
        } else {
          VaultPill(d.confirm, filled = true, modifier = confirmModifier, enabled = d.input == null || input.value.isNotBlank()) {
            VaultNav.dialog.value = null
            d.onConfirm(input.value)
          }
        }
      }
      val extra = d.extra
      if (extra != null) {
        Text(
          extra.first,
          Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { extra.second() }.padding(vertical = 12.dp),
          style = simpleGoTextStyle(16f, VaultColors.Location, FontWeight.SemiBold, align = TextAlign.Center)
        )
      }
    }
  }
}

@Composable
private fun VaultToastLayer(bottomInset: Dp) {
  val text = VaultNav.toast.value ?: return
  LaunchedEffect(text) {
    delay(3500)
    if (VaultNav.toast.value == text) VaultNav.toast.value = null
  }
  Box(Modifier.fillMaxSize().padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 120.dp, start = 24.dp, end = 24.dp), contentAlignment = Alignment.BottomCenter) {
    Text(
      text,
      Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xF0232326)).border(1.dp, SimpleGo.Gold.copy(alpha = 0.3f), RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
      style = simpleGoTextStyle(15f, SimpleGo.Text, FontWeight.Medium, align = TextAlign.Center)
    )
  }
}
