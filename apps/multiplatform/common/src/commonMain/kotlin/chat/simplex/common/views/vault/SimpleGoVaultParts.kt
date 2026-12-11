package chat.simplex.common.views.vault

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import chat.simplex.common.platform.chatModel
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.simplego.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.ui.theme.SimpleGoDesignIcons.circle
import chat.simplex.common.ui.theme.SimpleGoDesignIcons.rect
import chat.simplex.common.views.chatlist.simpleGoTopPadding
import chat.simplex.common.views.helpers.generalGetString
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Colours of the Vault design (Vault8-B, Vault6-Metadata, addendum 3 and 4)

internal object VaultColors {
  val Tile = Color(0xFF161618)
  val TileBorder = Color(0xFF1E1E21)
  val Count = Color(0xFFB4B4BB)
  val Header = Color(0xFF9C9CA3)
  val FreeSlotRing = Color(0xFF3A3A40)
  val FreeSlotText = Color(0xFF5C5C62)
  val Clean = Color(0xFF4CC377)
  val Meta = Color(0xFFF2A23A)
  val Location = Color(0xFFF2645A)
  val Unknown = Color(0xFF8A8A92)
  val LocationCardBorder = Color(0xFF5A2B28)
  val LocationCardTop = Color(0xFF1F1414)
  val Chevron = Color(0xFF5C5C62)
  val CheckOff = Color(0xFF5C5C62)
  val Divider = Color(0xFF1E1E21)
  val Scrim = Color(0xB3000000)
}

/** The Apple push of the design: 560 ms, cubic-bezier(.32, .72, 0, 1). */
internal val VaultPushEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

// Icons of the Vault (line icons of the design files, arc flags written apart)

internal object VaultIcons {
  val Photos = SimpleGoIcons.Gallery
  val Videos = SimpleGoIcon(1.8f, listOf(rect(3f, 6f, 13f, 12f, 2f), "M16 10.5l5-3v9l-5-3z"))
  val Audio = SimpleGoIcon(1.8f, listOf("M9 18V5.5l11-2V16", circle(6.5f, 18f, 2.5f), circle(17.5f, 16f, 2.5f)))
  val Voice = SimpleGoIcon(1.8f, listOf("M12 3a3 3 0 0 1 3 3v6a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z", "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"))
  val Document = SimpleGoIcon(1.8f, listOf("M6 3h9l4 4v14H6z", "M14 3v5h5", "M9 12h6M9 15.5h6M9 8.5h2"))
  val File = SimpleGoIcon(1.8f, listOf("M6 3h9l4 4v14H6z", "M14 3v5h5"))
  val Notes = SimpleGoIcon(1.8f, listOf("M4 20h4l10.5-10.5a2.1 2.1 0 0 0-4-4L4 16z", "M13.5 6.5l4 4"))
  val Folder = SimpleGoIcon(1.8f, listOf("M3.5 7.5a2 2 0 0 1 2-2h4l2 2.5h7a2 2 0 0 1 2 2v7.5a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z"))
  val FolderSmall = SimpleGoIcon(2.2f, Folder.paths)
  val Move = SimpleGoIcon(1.8f, listOf(Folder.paths[0], "M9 13.5h6M12.5 11l2.5 2.5-2.5 2.5"))
  val Copy = SimpleGoIcon(1.8f, listOf(rect(8.5f, 8.5f, 11f, 11f, 2f), "M15.5 8.5V6a1.5 1.5 0 0 0-1.5-1.5H6A1.5 1.5 0 0 0 4.5 6v8A1.5 1.5 0 0 0 6 15.5h2.5"))
  val Rename = Notes
  val Delete = SimpleGoIcon(1.8f, listOf("M4 7h16M9 7V4h6v3M6.5 7l1 13h9l1-13", "M10 11v5M14 11v5"))
  val Clean = SimpleGoDesignIcons.ShieldCheck
  val Grid = SimpleGoIcon(1.8f, listOf(rect(4f, 4f, 7f, 7f, 1.5f), rect(13f, 4f, 7f, 7f, 1.5f), rect(4f, 13f, 7f, 7f, 1.5f), rect(13f, 13f, 7f, 7f, 1.5f)))
  val ListView = SimpleGoIcon(1.8f, listOf("M9 6h11M9 12h11M9 18h11", "M4.5 6h.01M4.5 12h.01M4.5 18h.01"))
  val Timer = SimpleGoIcon(1.8f, listOf(circle(12f, 13.5f, 7.5f), "M12 9.5v4l2.5 2", "M10 2.5h4"))
  val Plus = SimpleGoIcon(2.4f, listOf("M12 5v14M5 12h14"))
  val More = SimpleGoIcon(3f, listOf("M6 12h.01M12 12h.01M18 12h.01"))
  val Info = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M12 11v5M12 8h.01"))
  val Vault = SimpleGoDesignIcons.Vault
  val Check = SimpleGoIcon(3f, listOf("M5 12.5l4.5 4.5L19 7.5"))
  val Play = SimpleGoIcons.Play
  // The shield of the marks and the glyphs drawn on it
  val Shield = SimpleGoIcon(1.6f, listOf("M12 2.5l8 3.2v5.8c0 4.9-3.4 8.9-8 10.3-4.6-1.4-8-5.4-8-10.3V5.7z"), filled = setOf(0))
  val GlyphTick = SimpleGoIcon(2.4f, listOf("M8.6 12.2l2.3 2.3 4.4-4.7"))
  val GlyphAlert = SimpleGoIcon(2.4f, listOf("M12 7.8v4.6M12 15.7h.01"))
  val GlyphPin = SimpleGoIcon(2.1f, listOf("M12 17s-3.6-3.3-3.6-6a3.6 3.6 0 0 1 7.2 0c0 2.7-3.6 6-3.6 6z", circle(12f, 11f, 1f)))
  val GlyphQuestion = SimpleGoIcon(2.2f, listOf("M9.8 9.6a2.3 2.3 0 1 1 3.2 2.1c-.6.3-1 .8-1 1.4v.4", "M12 16.2h.01"))

  fun area(a: VaultArea): SimpleGoIcon = when (a) {
    VaultArea.PHOTOS -> Photos
    VaultArea.VIDEOS -> Videos
    VaultArea.AUDIO -> Audio
    VaultArea.VOICE -> Voice
    VaultArea.DOCUMENTS -> Document
    VaultArea.FILES -> File
    VaultArea.NOTES -> Notes
  }

  fun kind(k: VaultKind): SimpleGoIcon = when (k) {
    VaultKind.PICTURE -> Photos
    VaultKind.VIDEO -> Videos
    VaultKind.AUDIO -> Audio
    VaultKind.VOICE -> Voice
    VaultKind.DOCUMENT -> Document
    VaultKind.FILE -> File
    VaultKind.NOTE -> Notes
  }
}

// Texts

internal fun areaName(a: VaultArea): StringResource = when (a) {
  VaultArea.PHOTOS -> MR.strings.sx_vault_area_photos
  VaultArea.VIDEOS -> MR.strings.sx_vault_area_videos
  VaultArea.AUDIO -> MR.strings.sx_vault_area_audio
  VaultArea.VOICE -> MR.strings.sx_vault_area_voice
  VaultArea.DOCUMENTS -> MR.strings.sx_vault_area_documents
  VaultArea.FILES -> MR.strings.sx_vault_area_files
  VaultArea.NOTES -> MR.strings.sx_vault_area_notes
}

/** "128 photos", "1 photo": the count line of a tile or folder in the words of its area. */
internal fun areaCount(a: VaultArea, n: Int): String {
  val (one, other) = when (a) {
    VaultArea.PHOTOS -> MR.strings.sx_vault_count_photos_one to MR.strings.sx_vault_count_photos
    VaultArea.VIDEOS -> MR.strings.sx_vault_count_videos_one to MR.strings.sx_vault_count_videos
    VaultArea.AUDIO, VaultArea.FILES -> MR.strings.sx_vault_count_files_one to MR.strings.sx_vault_count_files
    VaultArea.VOICE -> MR.strings.sx_vault_count_voice_one to MR.strings.sx_vault_count_voice
    VaultArea.DOCUMENTS -> MR.strings.sx_vault_count_documents_one to MR.strings.sx_vault_count_documents
    VaultArea.NOTES -> MR.strings.sx_vault_count_notes_one to MR.strings.sx_vault_count_notes
  }
  return if (n == 1) generalGetString(one) else generalGetString(other).format(n)
}

internal fun metaKindName(k: VaultMetaKind): StringResource = when (k) {
  VaultMetaKind.LOCATION -> MR.strings.sx_vault_meta_location
  VaultMetaKind.LOCATION_REMOVED -> MR.strings.sx_vault_meta_location
  VaultMetaKind.DATE -> MR.strings.sx_vault_meta_date
  VaultMetaKind.CAMERA -> MR.strings.sx_vault_meta_camera
  VaultMetaKind.SERIAL -> MR.strings.sx_vault_meta_serial
  VaultMetaKind.SOFTWARE -> MR.strings.sx_vault_meta_software
  VaultMetaKind.AUTHOR -> MR.strings.sx_vault_meta_author
  VaultMetaKind.COPYRIGHT -> MR.strings.sx_vault_meta_copyright
  VaultMetaKind.COMMENT -> MR.strings.sx_vault_meta_comment
  VaultMetaKind.TITLE -> MR.strings.sx_vault_meta_title
  VaultMetaKind.THUMBNAIL -> MR.strings.sx_vault_meta_thumbnail
  VaultMetaKind.XMP -> MR.strings.sx_vault_meta_xmp
  VaultMetaKind.IPTC -> MR.strings.sx_vault_meta_iptc
  VaultMetaKind.MAKER_NOTES -> MR.strings.sx_vault_meta_maker_notes
  VaultMetaKind.PROPERTIES -> MR.strings.sx_vault_meta_properties
  VaultMetaKind.TAGS -> MR.strings.sx_vault_meta_tags
}

/** The app's language for numbers and dates: English or German, as the Vault's strings say. */
internal fun vaultLocale(): Locale = if (generalGetString(MR.strings.sx_vault_locale) == "de") Locale.GERMAN else Locale.ENGLISH

/** Sizes in short form: "245 KB", "3.4 MB" ("3,4 MB" in German). */
internal fun vaultSize(bytes: Long): String {
  val locale = vaultLocale()
  fun one(v: Double, unit: String) = if (v >= 10) "%.0f %s".format(locale, v, unit) else "%.1f %s".format(locale, v, unit)
  return when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024 -> "%d KB".format(locale, (bytes + 512) / 1024)
    bytes < 1024L * 1024 * 1024 -> one(bytes / (1024.0 * 1024), "MB")
    else -> one(bytes / (1024.0 * 1024 * 1024), "GB")
  }
}

/** "Today, 09:14", "Yesterday, 18:42", "8 Dec 2026" (German: "Heute", "Gestern", "8. Dez. 2026"). */
internal fun vaultDate(ms: Long, withTime: Boolean = true): String {
  val locale = vaultLocale()
  val zone = ZoneId.systemDefault()
  val t = Instant.ofEpochMilli(ms).atZone(zone)
  val today = LocalDate.now(zone)
  val time = t.format(DateTimeFormatter.ofPattern("HH:mm", locale))
  return when (t.toLocalDate()) {
    today -> generalGetString(MR.strings.sx_vault_today) + if (withTime) ", $time" else ""
    today.minusDays(1) -> generalGetString(MR.strings.sx_vault_yesterday) + if (withTime) ", $time" else ""
    else -> t.format(DateTimeFormatter.ofPattern(if (locale == Locale.GERMAN) "d. MMM yyyy" else "d MMM yyyy", locale))
  }
}

/** The type line of an item: the file's extension in capitals ("JPEG", "PDF"), else the kind. */
internal fun vaultType(e: VaultEntry): String {
  val ext = e.name.substringAfterLast('.', "").uppercase()
  if (ext.isNotEmpty() && ext.length <= 5) return if (ext == "JPG") "JPEG" else ext
  return generalGetString(
    when (e.kind) {
      VaultKind.PICTURE -> MR.strings.sx_vault_kind_picture
      VaultKind.VIDEO -> MR.strings.sx_vault_kind_video
      VaultKind.VOICE -> MR.strings.sx_vault_kind_voice
      VaultKind.AUDIO -> MR.strings.sx_vault_kind_audio
      VaultKind.NOTE -> MR.strings.sx_vault_kind_note
      VaultKind.DOCUMENT -> MR.strings.sx_vault_kind_document
      VaultKind.FILE -> MR.strings.sx_vault_kind_file
    }
  )
}

/** The display name of an item: a voice message or a picture without a file name gets a readable one. */
internal fun vaultName(e: VaultEntry): String = when {
  e.kind == VaultKind.VOICE && (e.name == "voice" || e.name.startsWith("voice_")) -> generalGetString(MR.strings.sx_vault_kind_voice)
  else -> e.name
}

/** The name of the contact with [contactId] in the open profile, if it is still known. */
internal fun vaultContactName(contactId: Long?): String? {
  if (contactId == null) return null
  return chatModel.chats.value.firstNotNullOfOrNull { c -> (c.chatInfo as? ChatInfo.Direct)?.contact?.takeIf { it.contactId == contactId }?.displayName }
}

// The shield of a mark

/** The 22 dp shield of an item's metadata mark with a soft glow: green tick, amber "!", red pin, grey "?". */
@Composable
internal fun VaultShield(mark: VaultMarkKind, size: Dp = 22.dp, modifier: Modifier = Modifier) {
  val color = when (mark) {
    VaultMarkKind.CLEAN -> VaultColors.Clean
    VaultMarkKind.META -> VaultColors.Meta
    VaultMarkKind.LOCATION -> VaultColors.Location
    VaultMarkKind.UNKNOWN -> VaultColors.Unknown
  }
  val glyph = when (mark) {
    VaultMarkKind.CLEAN -> VaultIcons.GlyphTick
    VaultMarkKind.META -> VaultIcons.GlyphAlert
    VaultMarkKind.LOCATION -> VaultIcons.GlyphPin
    VaultMarkKind.UNKNOWN -> VaultIcons.GlyphQuestion
  }
  val description = stringResource(
    when (mark) {
      VaultMarkKind.CLEAN -> MR.strings.sx_vault_legend_clean
      VaultMarkKind.META -> MR.strings.sx_vault_legend_metadata
      VaultMarkKind.LOCATION -> MR.strings.sx_vault_legend_location
      VaultMarkKind.UNKNOWN -> MR.strings.sx_vault_legend_unknown
    }
  )
  Box(
    modifier.size(size).simpleGoGlow(6.dp, color.copy(alpha = 0.45f), RoundedCornerShape(size / 3)).semantics { contentDescription = description },
    contentAlignment = Alignment.Center
  ) {
    SimpleGoIconView(VaultIcons.Shield, size, color)
    SimpleGoIconView(glyph, size, SimpleGo.Background)
  }
}

/** The small timer sign of an item from a disappearing message. */
@Composable
internal fun VaultTimerSign(size: Dp = 16.dp, modifier: Modifier = Modifier) {
  val description = stringResource(MR.strings.sx_vault_disappearing)
  Box(modifier.size(size).semantics { contentDescription = description }) {
    SimpleGoIconView(VaultIcons.Timer, size, SimpleGo.Gold)
  }
}

// Motion

/**
 * A list row comes in as the Phone's standard (B30 section 2): alternating from the left and the right by
 * 60 dp, 40 ms apart, fading in 200 ms, on the spring 150 / 0.86. Once per [key].
 */
@Composable
internal fun Modifier.vaultRowIn(index: Int, key: Any): Modifier {
  val p = remember(key) { Animatable(0f) }
  val alpha = remember(key) { Animatable(0f) }
  LaunchedEffect(key) {
    delay(40L * index.coerceAtMost(12))
    kotlinx.coroutines.coroutineScope {
      launch { alpha.animateTo(1f, tween(200)) }
      p.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 150f))
    }
  }
  val density = LocalDensity.current
  val side = if (index % 2 == 0) -1f else 1f
  return graphicsLayer {
    translationX = (1f - p.value) * side * with(density) { 60.dp.toPx() }
    this.alpha = alpha.value
  }
}

// Building blocks

/** The header of a Vault page: the glowing back chevron at the left, the centred title (and a subtitle), [end] at the right. */
@Composable
internal fun VaultHeader(title: String, back: (() -> Unit)?, subtitle: String? = null, endButtons: Int = 1, end: (@Composable () -> Unit)? = null) {
  Column(Modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().padding(top = simpleGoTopPadding(40.dp)).height(56.dp)) {
      // The title stays centred and clear of the back chevron and of the buttons at the right (60 dp each)
      val side = 8.dp + 60.dp * maxOf(1, endButtons) + 4.dp
      Column(Modifier.align(Alignment.Center).padding(horizontal = side), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = simpleGoTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 26f / 20f, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, style = simpleGoTextStyle(13f, VaultColors.Header, lineHeight = 17f / 13f, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (back != null) {
        val description = stringResource(MR.strings.sx_settings_back)
        Box(
          Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(48.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClick = back).semantics { contentDescription = description },
          contentAlignment = Alignment.Center
        ) {
          GlowingLineIcon(SimpleGoDesignIcons.Back, 30.dp, SimpleGo.Gold)
        }
      }
      if (end != null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) { end() }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(VaultColors.Divider))
  }
}

/** A round header button of 44 dp with a 60 dp tap area (the view switch, the folder's actions). */
@Composable
internal fun VaultHeaderButton(icon: SimpleGoIcon, description: String, onClick: () -> Unit) {
  Box(
    Modifier.size(60.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = description },
    contentAlignment = Alignment.Center
  ) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(VaultColors.Tile), contentAlignment = Alignment.Center) {
      SimpleGoIconView(icon, 20.dp, SimpleGo.Gold)
    }
  }
}

/** A text button of the header ("Cancel", "All"). */
@Composable
internal fun VaultTextButton(text: String, onClick: () -> Unit) {
  Text(
    text,
    Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
    style = simpleGoTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold)
  )
}

/** The caption above a group ("FROM CONTACTS"), 13 dp, spaced capitals. */
@Composable
internal fun VaultCaption(text: String, modifier: Modifier = Modifier) {
  Text(
    text.uppercase(vaultLocale()),
    modifier.padding(start = 4.dp, top = 6.dp, bottom = 8.dp),
    style = simpleGoTextStyle(13f, VaultColors.Header, FontWeight.SemiBold, lineHeight = 17f / 13f, letterSpacing = androidx.compose.ui.unit.TextUnit(0.08f, androidx.compose.ui.unit.TextUnitType.Em))
  )
}

/** A card of rows (radius 22, #161618), rows separated by a 1 dp line. */
@Composable
internal fun VaultCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(VaultColors.Tile), content = content)
}

@Composable
internal fun VaultRowDivider(start: Dp = 0.dp) {
  Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(VaultColors.Divider))
}

/** The folder disc of a row: a contact's initial with a folder badge, or a folder in a rounded square. */
@Composable
internal fun VaultFolderDisc(f: VaultFolderEntry) {
  if (f.fromContact) {
    Box(Modifier.size(48.dp)) {
      Box(Modifier.size(44.dp).simpleGoDisc(), contentAlignment = Alignment.Center) {
        Text(f.name.take(1).uppercase(), style = simpleGoTextStyle(18f, SimpleGo.Gold, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center))
      }
      Box(
        Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(SimpleGo.Background).border(2.dp, SimpleGo.Background, CircleShape),
        contentAlignment = Alignment.Center
      ) {
        SimpleGoIconView(VaultIcons.FolderSmall, 13.dp, SimpleGo.Gold)
      }
    }
  } else {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(SimpleGo.DiscTop.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
      SimpleGoIconView(VaultIcons.Folder, 22.dp, SimpleGo.Gold)
    }
  }
}

/** A row of a card: [leading], a title and a line below it, an optional [trailing] and the chevron. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VaultRow(
  title: String,
  subtitle: String?,
  leading: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  chevron: Boolean = true,
  titleColor: Color = SimpleGo.Text,
  trailing: (@Composable () -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  onClick: (() -> Unit)?,
) {
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = 72.dp)
      .then(if (onClick != null || onLongClick != null) Modifier.combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = { onClick?.invoke() }) else Modifier)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    leading()
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(title, style = simpleGoTextStyle(16f, titleColor, FontWeight.SemiBold, lineHeight = 22f / 16f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (!subtitle.isNullOrEmpty()) Text(subtitle, style = simpleGoTextStyle(14f, VaultColors.Count, FontWeight.Medium, lineHeight = 19f / 14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    trailing?.invoke()
    if (chevron) SimpleGoIconView(SimpleGoDesignIcons.ChevronRight, 18.dp, VaultColors.Chevron)
  }
}

/** The 48 dp thumbnail of an item (a picture or the frame of a video), else its type icon; the mark at the bottom right. */
@Composable
internal fun VaultThumb(e: VaultEntry, size: Dp = 48.dp, mark: Boolean = true) {
  Box(Modifier.size(size + 4.dp)) {
    val picture = vaultPicture(e, 160)
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(SimpleGo.DiscTop.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
      if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      else SimpleGoIconView(VaultIcons.kind(e.kind), size / 2, SimpleGo.Gold)
      if (e.kind == VaultKind.VIDEO && picture != null) VaultPlayMark(Modifier.align(Alignment.Center))
    }
    if (mark && e.kind != VaultKind.NOTE) VaultShield(e.mark, 18.dp, Modifier.align(Alignment.BottomEnd))
  }
}

/** The small play mark on the picture of a video. */
@Composable
internal fun VaultPlayMark(modifier: Modifier = Modifier, size: Dp = 26.dp) {
  Box(modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
    SimpleGoIconView(VaultIcons.Play, size * 0.5f, Color.White)
  }
}

/** The picture of an item, decoded in memory off the main thread; null while it loads or for other kinds. */
@Composable
internal fun vaultPicture(e: VaultEntry, maxPx: Int): ImageBitmap? {
  if (e.kind != VaultKind.PICTURE && e.kind != VaultKind.VIDEO) return null
  val changes = SimpleGoVault.changes.value
  val state = produceState<ImageBitmap?>(null, e.id, e.size, e.mark, maxPx, changes) {
    value = SimpleGoVault.io { picture(e.id, maxPx) }
  }
  return state.value
}

/** The round 26 dp check box of choosing several: gold with a dark tick when chosen, a grey ring when not. */
@Composable
internal fun VaultCheck(on: Boolean, modifier: Modifier = Modifier) {
  val scale by animateFloatAsState(if (on) 1f else 0.85f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "check")
  Box(
    modifier.size(26.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
      .then(if (on) Modifier.background(Brush.linearGradient(listOf(Color(0xFFE2C25A), Color(0xFFBE9A2C)))) else Modifier.border(2.dp, VaultColors.CheckOff, CircleShape)),
    contentAlignment = Alignment.Center
  ) {
    if (on) SimpleGoIconView(VaultIcons.Check, 15.dp, SimpleGo.Background)
  }
}

/** A detail row of an item (rows 72): thumbnail or icon, name, type · size · date, the timer sign. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VaultItemRow(e: VaultEntry, selecting: Boolean, selected: Boolean, showFolder: String? = null, onLongClick: () -> Unit, onClick: () -> Unit) {
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 72.dp)
      .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    if (selecting) VaultCheck(selected)
    VaultThumb(e)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(vaultName(e), Modifier.weight(1f, fill = false), style = simpleGoTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 22f / 16f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (e.disappearing) VaultTimerSign()
      }
      val line = listOfNotNull(if (e.kind == VaultKind.NOTE) null else vaultType(e), vaultSize(e.size), vaultDate(e.receivedAt), showFolder).joinToString(" · ")
      Text(line, style = simpleGoTextStyle(14f, VaultColors.Count, FontWeight.Medium, lineHeight = 19f / 14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/** A tile of the thumbnail grid: the picture (videos with the play mark), else the type icon with the name and size; the mark at the bottom right. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VaultItemTile(e: VaultEntry, selecting: Boolean, selected: Boolean, modifier: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
  val picture = vaultPicture(e, 320)
  val shape = RoundedCornerShape(14.dp)
  Box(
    modifier
      .aspectRatio(1f)
      .clip(shape)
      .background(VaultColors.Tile)
      .then(if (selected) Modifier.border(2.dp, SimpleGo.Gold, shape) else Modifier)
      .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
      .semantics { contentDescription = e.name }
  ) {
    if (picture != null) {
      Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      if (e.kind == VaultKind.VIDEO) VaultPlayMark(Modifier.align(Alignment.Center), 34.dp)
    } else {
      Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        SimpleGoIconView(VaultIcons.kind(e.kind), 26.dp, SimpleGo.Gold)
        Text(vaultName(e), style = simpleGoTextStyle(13f, SimpleGo.Text, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(vaultSize(e.size), style = simpleGoTextStyle(13f, VaultColors.Count, align = TextAlign.Center), maxLines = 1)
      }
    }
    if (e.disappearing) VaultTimerSign(18.dp, Modifier.align(Alignment.TopStart).padding(6.dp))
    if (selecting) VaultCheck(selected, Modifier.align(Alignment.TopEnd).padding(6.dp))
    if (e.kind != VaultKind.NOTE) VaultShield(e.mark, 22.dp, Modifier.align(Alignment.BottomEnd).padding(5.dp))
  }
}

/** A pill of the bottom of a page: gold ([filled]) or outlined, 56 dp high. */
@Composable
internal fun VaultPill(text: String, filled: Boolean, modifier: Modifier = Modifier, icon: SimpleGoIcon? = null, enabled: Boolean = true, onClick: () -> Unit) {
  val shape = RoundedCornerShape(28.dp)
  Row(
    modifier
      .height(56.dp)
      .then(if (filled) Modifier.simpleGoGlow(16.dp, SimpleGo.Gold.copy(alpha = if (enabled) 0.3f else 0.1f), shape) else Modifier)
      .clip(shape)
      .then(if (filled) Modifier.background(if (enabled) SimpleGo.Gold else SimpleGo.Gold.copy(alpha = 0.4f)) else Modifier.border(2.dp, SimpleGo.Gold.copy(alpha = 0.35f), shape))
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .padding(horizontal = 18.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically
  ) {
    if (icon != null) {
      SimpleGoIconView(icon, 20.dp, if (filled) SimpleGo.Background else SimpleGo.Gold)
      Spacer(Modifier.width(8.dp))
    }
    Text(text, style = simpleGoTextStyle(17f, if (filled) SimpleGo.Background else SimpleGo.Gold, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** An action of the file page and the selection bar: a Leuchtring with its label below. */
@Composable
internal fun VaultAction(icon: SimpleGoIcon, label: String, modifier: Modifier = Modifier, red: Boolean = false, enabled: Boolean = true, labelSize: Float = 14f, onClick: () -> Unit) {
  Column(
    modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 8.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Leuchtring(icon, 46.dp, 22.dp)
    Text(label, style = simpleGoTextStyle(labelSize, if (red) VaultColors.Location else SimpleGo.Text, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1, softWrap = false)
  }
}

/**
 * One size for a group of labels side by side: [base] where the longest fits into [width], else the
 * largest size (in half steps, at least 11) at which it does. The same size for every label of the group.
 */
@Composable
internal fun vaultFitSize(labels: List<String>, width: Dp, base: Float, weight: FontWeight = FontWeight.SemiBold): Float {
  val measurer = androidx.compose.ui.text.rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(labels, width, density, base) {
    val available = with(density) { width.toPx() }
    val widest = labels.maxOfOrNull { measurer.measure(it, simpleGoTextStyle(base, SimpleGo.Text, weight), maxLines = 1, softWrap = false).size.width } ?: 0
    if (widest <= available || widest == 0) base else (kotlin.math.floor(base * available / widest * 2f) / 2f).coerceAtLeast(11f)
  }
}

/** The free slot of the grid: a dashed circle and "Free slot", not tappable. */
@Composable
internal fun VaultFreeSlotIcon(size: Dp = 40.dp) {
  Canvas(Modifier.size(size)) {
    val w = 2.dp.toPx()
    drawCircle(VaultColors.FreeSlotRing, radius = this.size.minDimension / 2 - w / 2, center = Offset(this.size.width / 2, this.size.height / 2), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
  }
}
