package chat.simplex.common.views.vault

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.simpleGoBelowStatusBar
import chat.simplex.common.views.chatlist.simpleGoBottomInset
import chat.simplex.common.views.helpers.generalGetString
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * The Vault in the conversation (B30 section 3, ConvFiles and ConvFileSheet): the line under a filed
 * attachment, the sheet a hold on an attachment opens, and the folder picker of "Save in the vault" and
 * "Save to another folder".
 */
object SimpleGoVaultChat {
  /** The sheet of one attachment: its chat and item, "Delete from this chat" and the message's other actions. */
  class Sheet(val chat: ChatInfo, val item: ChatItem, val delete: () -> Unit, val more: () -> Unit, val details: () -> Unit)

  val sheet = mutableStateOf<Sheet?>(null)

  /** Saving the attachment of [item] by hand into a folder of [area]. */
  class Saving(val chat: ChatInfo, val item: ChatItem, val area: VaultArea)

  val saving = mutableStateOf<Saving?>(null)

  /** The chat item whose message actions were asked for from the sheet ("More"): its hold opens the action list once. */
  var moreFor: Long? = null

  /** True if a hold on [item] opens the sheet: an attachment that is on this device or already in the Vault. */
  fun handles(item: ChatItem): Boolean {
    if (!SimpleGoVault.enabled) return false
    if (moreFor == item.id) return false
    val f = item.file ?: return false
    return when (item.content.msgContent) {
      is MsgContent.MCImage, is MsgContent.MCVideo, is MsgContent.MCVoice, is MsgContent.MCFile -> f.loaded
      else -> false
    }
  }

  fun reset() {
    sheet.value = null
    saving.value = null
    moreFor = null
  }

  /** Leaves the conversation and shows the item on its file page in the Vault. */
  fun showInVault(itemId: Long) {
    reset()
    SimpleGoVault.openRequest.value = VaultOpenRequest(itemId = itemId)
    chatModel.chatId.value = null
  }
}

/** "In the vault: Photos / Anna" under a filed attachment, also for a disappearing one while the message lives. A tap shows it in the Vault. */
@Composable
fun SimpleGoVaultLine(item: ChatItem, alignEnd: Boolean) {
  if (!SimpleGoVault.enabled || item.file == null) return
  val changes = SimpleGoVault.changes.value
  val place = produceState<VaultPlace?>(null, item.id, item.file?.loaded, changes) {
    value = SimpleGoVault.io { place(item.id) }
  }.value ?: return
  val text = stringResource(MR.strings.sx_vault_in_the_vault_line).format(placeText(place))
  Row(
    Modifier
      // The line never widens the bubble's column: it takes no width and hangs from the bubble's edge
      .layout { m, c ->
        val p = m.measure(c.copy(minWidth = 0))
        layout(0, p.height) { p.place(if (alignEnd) -p.width else 0, 0) }
      }
      .padding(start = if (alignEnd) 0.dp else 10.dp, end = if (alignEnd) 10.dp else 0.dp, top = 4.dp, bottom = 2.dp)
      .clip(RoundedCornerShape(8.dp))
      .clickable(role = Role.Button) { SimpleGoVaultChat.showInVault(place.itemId) }
      .padding(horizontal = 4.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    SimpleGoIconView(VaultIcons.Vault, 15.dp, SimpleGo.Gold)
    Text(text, style = simpleGoTextStyle(13f, SimpleGo.Gold.copy(alpha = 0.9f), FontWeight.Medium, lineHeight = 17f / 13f), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

private fun placeText(p: VaultPlace): String = generalGetString(areaName(p.area)) + (p.folderName?.let { " / $it" } ?: "")

/**
 * The sheet of a held attachment (ConvFileSheet): Show in the vault (or Save in the vault when it is not
 * filed), Save to another folder, Details, Delete from this chat with the line that the copy in the vault
 * stays, the message's other actions, and Cancel.
 */
@Composable
fun SimpleGoVaultFileSheet() {
  val s = SimpleGoVaultChat.sheet.value
  val saving = SimpleGoVaultChat.saving.value
  if (saving != null) SimpleGoVaultSaveChooser(saving)
  else if (s != null) FileSheet(s)
  // The questions and notes of the Vault, also over the conversation
  SimpleGoVaultOverlays(simpleGoBottomInset())
}

@Composable
private fun FileSheet(s: SimpleGoVaultChat.Sheet) {
  BackHandler { SimpleGoVaultChat.sheet.value = null }
  val changes = SimpleGoVault.changes.value
  val place = produceState<VaultPlace?>(null, s.item.id, changes) { value = SimpleGoVault.io { place(s.item.id) } }.value
  val suggested = produceState<VaultArea?>(null, s.item.id) { value = SimpleGoVault.io { suggestedArea(s.chat, s.item) } }.value
  val rise = remember(s) { Animatable(0f) }
  LaunchedEffect(s) { rise.animateTo(1f, SimpleGo.stage()) }
  val density = LocalDensity.current
  val close = { SimpleGoVaultChat.sheet.value = null }
  Box(
    Modifier.fillMaxSize().background(VaultColors.Scrim.copy(alpha = 0.6f * rise.value)).pointerInput(s) { detectTapGestures { close() } },
    contentAlignment = Alignment.BottomCenter
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        .graphicsLayer { translationY = (1f - rise.value) * with(density) { 420.dp.toPx() } }
        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
        .background(VaultColors.Tile)
        .pointerInput(Unit) { detectTapGestures { } }
        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp + simpleGoBottomInset()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Box(Modifier.size(40.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(VaultColors.FreeSlotRing))
      val file = s.item.file
      val name = file?.fileName ?: ""
      Text(name, style = simpleGoTextStyle(18f, SimpleGo.Text, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
      val from = (s.chat as? ChatInfo.Direct)?.contact?.displayName
      val line = listOfNotNull(
        name.substringAfterLast('.', "").uppercase().takeIf { it.isNotEmpty() && it.length <= 5 }?.let { if (it == "JPG") "JPEG" else it },
        file?.fileSize?.let { vaultSize(it) },
        if (s.item.chatDir.sent || from == null) null else stringResource(MR.strings.sx_vault_from_name).format(from),
      ).joinToString(" · ")
      Text(line, style = simpleGoTextStyle(14f, VaultColors.Count, FontWeight.Medium, align = TextAlign.Center), maxLines = 1)
      VaultCard {
        if (place != null) {
          SheetRow(VaultIcons.Vault, stringResource(MR.strings.sx_vault_show_in_vault), placeText(place)) { SimpleGoVaultChat.showInVault(place.itemId) }
          VaultRowDivider(78.dp)
          SheetRow(VaultIcons.Folder, stringResource(MR.strings.sx_vault_save_other_folder), stringResource(MR.strings.sx_vault_pick_folder_in).format(generalGetString(areaName(place.area)))) {
            SimpleGoVaultChat.saving.value = SimpleGoVaultChat.Saving(s.chat, s.item, place.area)
          }
        } else if (suggested != null) {
          SheetRow(VaultIcons.Vault, stringResource(MR.strings.sx_vault_save_in_vault), stringResource(MR.strings.sx_vault_pick_folder_in).format(generalGetString(areaName(suggested)))) {
            SimpleGoVaultChat.saving.value = SimpleGoVaultChat.Saving(s.chat, s.item, suggested)
          }
        }
        if (place != null || suggested != null) VaultRowDivider(78.dp)
        SheetRow(VaultIcons.Info, stringResource(MR.strings.sx_vault_details), stringResource(MR.strings.sx_vault_details_hint)) {
          if (place != null) SimpleGoVaultChat.showInVault(place.itemId) else { close(); s.details() }
        }
      }
      VaultCard {
        SheetRow(VaultIcons.Delete, stringResource(MR.strings.sx_vault_delete_from_chat), stringResource(if (place != null) MR.strings.sx_vault_delete_from_chat_hint else MR.strings.sx_vault_delete_from_chat_not_filed), chevron = false) {
          close()
          s.delete()
        }
        VaultRowDivider(78.dp)
        SheetRow(VaultIcons.More, stringResource(MR.strings.sx_vault_more_actions), stringResource(MR.strings.sx_vault_more_actions_hint)) {
          close()
          s.more()
        }
      }
      VaultPill(stringResource(MR.strings.sx_vault_cancel), filled = false, modifier = Modifier.fillMaxWidth()) { close() }
    }
  }
}

@Composable
private fun SheetRow(icon: SimpleGoIcon, title: String, subtitle: String, chevron: Boolean = true, onClick: () -> Unit) {
  VaultRow(title, subtitle, leading = { Leuchtring(icon, 44.dp, 20.dp) }, chevron = chevron, onClick = onClick)
}

/**
 * The folder picker of "Save in the vault" and "Save to another folder": the top of the matching area,
 * its own folders and its contacts' folders; the plate saves a new copy there.
 */
@Composable
private fun SimpleGoVaultSaveChooser(s: SimpleGoVaultChat.Saving) {
  BackHandler { SimpleGoVaultChat.saving.value = null }
  val changes = SimpleGoVault.changes.value
  val folders = produceState<List<VaultFolderEntry>?>(null, s.area, changes) { value = SimpleGoVault.io { folders(s.area) } }.value
  val chosen = remember(s) { mutableStateOf<Long?>(null) }
  val busy = remember(s) { mutableStateOf(false) }
  Column(
    Modifier.fillMaxSize().background(SimpleGo.Background).simpleGoBelowStatusBar().pointerInput(s) { detectTapGestures { } }
  ) {
    VaultHeader(stringResource(MR.strings.sx_vault_save_in_area).format(generalGetString(areaName(s.area))), back = { SimpleGoVaultChat.saving.value = null })
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
      item {
        VaultCard {
          ChooserRow(stringResource(areaName(s.area)), stringResource(MR.strings.sx_vault_no_folder), null, chosen.value == null) { chosen.value = null }
        }
        Spacer(Modifier.height(16.dp))
      }
      val own = folders.orEmpty().filter { !it.fromContact }.sortedBy { it.name.lowercase() }
      val contacts = folders.orEmpty().filter { it.fromContact }.sortedBy { it.name.lowercase() }
      item {
        VaultCaption(stringResource(MR.strings.sx_vault_my_folders))
        VaultCard {
          own.forEachIndexed { i, f ->
            if (i > 0) VaultRowDivider(78.dp)
            ChooserRow(f.name, areaCount(s.area, f.count), f, chosen.value == f.id) { chosen.value = f.id }
          }
          if (own.isNotEmpty()) VaultRowDivider(78.dp)
          VaultRow(
            stringResource(MR.strings.sx_vault_new_folder), stringResource(MR.strings.sx_vault_in_my_folders),
            leading = { Leuchtring(VaultIcons.Plus, 44.dp, 20.dp) }, chevron = false,
          ) {
            VaultNav.dialog.value = VaultDialog(generalGetString(MR.strings.sx_vault_new_folder), input = "", confirm = generalGetString(MR.strings.sx_vault_create)) { name ->
              if (name.isNotBlank()) vaultLaunch { SimpleGoVault.change { mkdir(s.area, null, name.trim()) }.onSuccess { chosen.value = it }.onFailure { failed() } }
            }
          }
        }
        Spacer(Modifier.height(16.dp))
      }
      if (contacts.isNotEmpty()) item {
        VaultCaption(stringResource(MR.strings.sx_vault_from_contacts))
        VaultCard {
          contacts.forEachIndexed { i, f ->
            if (i > 0) VaultRowDivider(78.dp)
            ChooserRow(f.name, stringResource(MR.strings.sx_vault_from_the_chat) + " · " + areaCount(s.area, f.count), f, chosen.value == f.id) { chosen.value = f.id }
          }
        }
      }
    }
    val target = chosen.value
    val targetName = if (target == null) stringResource(areaName(s.area)) else folders?.firstOrNull { it.id == target }?.name ?: ""
    VaultPill(
      stringResource(MR.strings.sx_vault_save_to).format(targetName), filled = true,
      modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp + simpleGoBottomInset()),
      enabled = !busy.value
    ) {
      busy.value = true
      vaultLaunch {
        SimpleGoVault.change { saveFromChat(s.chat, s.item, s.area, target) }
          .onSuccess { VaultNav.say(generalGetString(MR.strings.sx_vault_saved)) }
          .onFailure { failed() }
        busy.value = false
        SimpleGoVaultChat.saving.value = null
        SimpleGoVaultChat.sheet.value = null
      }
    }
  }
}

@Composable
private fun ChooserRow(title: String, subtitle: String, f: VaultFolderEntry?, chosen: Boolean, onClick: () -> Unit) {
  val shape = RoundedCornerShape(20.dp)
  Box(
    Modifier.fillMaxWidth().padding(4.dp).clip(shape)
      .then(if (chosen) Modifier.background(SimpleGo.DiscTop.copy(alpha = 0.6f)).border(2.dp, SimpleGo.Gold, shape) else Modifier)
  ) {
    VaultRow(title, subtitle, leading = { if (f != null) VaultFolderDisc(f) else Leuchtring(VaultIcons.Vault, 44.dp, 20.dp) }, chevron = false, onClick = onClick)
  }
}
