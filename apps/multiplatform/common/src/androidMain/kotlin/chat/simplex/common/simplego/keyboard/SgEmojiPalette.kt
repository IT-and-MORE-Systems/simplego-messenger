package chat.simplex.common.simplego.keyboard

import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.graphics.Paint
import android.icu.lang.UCharacter
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.SimpleGoIconView
import chat.simplex.common.ui.theme.simpleGoTextStyle
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** The emojis the system's emoji font can draw (nothing greyed out, no empty boxes), checked once. */
internal object SgEmojiSupport {
  @Volatile
  private var cache: Map<SgEmojiCategory, List<SgEmoji>>? = null

  fun table(): Map<SgEmojiCategory, List<SgEmoji>> = cache ?: run {
    val paint = Paint()
    SgEmojis.table.mapValues { (_, list) -> list.filter { paint.hasGlyph(it.text) } }.also { cache = it }
  }

  /** The spoken name of an emoji: the system's Unicode name; for a flag, the country's name in the app language. */
  fun name(emoji: String, locale: Locale): String {
    val cps = emoji.codePoints().toArray()
    if (cps.size == 2 && cps.all { it in 0x1F1E6..0x1F1FF }) {
      val code = String(charArrayOf('A' + (cps[0] - 0x1F1E6), 'A' + (cps[1] - 0x1F1E6)))
      val country = Locale("", code).getDisplayCountry(locale)
      if (country.isNotEmpty() && country != code) return country
    }
    return cps.filter { it != 0x200D && it != 0xFE0F && it != 0x20E3 }
      .mapNotNull { cp -> runCatching { UCharacter.getName(cp) }.getOrNull() }
      .joinToString(", ") { it.lowercase(locale) }
      .ifEmpty { emoji }
  }
}

private val SECTION_TITLES: Map<SgEmojiCategory, StringResource> = mapOf(
  SgEmojiCategory.RECENT to MR.strings.sx_emoji_recent,
  SgEmojiCategory.FACES to MR.strings.sx_emoji_faces,
  SgEmojiCategory.HANDS to MR.strings.sx_emoji_hands,
  SgEmojiCategory.HEARTS to MR.strings.sx_emoji_hearts,
  SgEmojiCategory.CELEBRATIONS to MR.strings.sx_emoji_celebrations,
  SgEmojiCategory.ANIMALS to MR.strings.sx_emoji_animals,
  SgEmojiCategory.FOOD to MR.strings.sx_emoji_food,
  SgEmojiCategory.SPORT to MR.strings.sx_emoji_sport,
  SgEmojiCategory.FLAGS to MR.strings.sx_emoji_flags,
)

/** The five skin tones of a long-pressed emoji, shown like the accent row. */
private class ToneRow(val base: String, val tones: List<String>, val anchorX: Float, val anchorY: Float, width: Float) {
  val left = KbAccentRowGeometry.left(tones.size, anchorX, width)
  fun at(x: Float): Int = KbAccentRowGeometry.cellAt(x, KbAccentRowGeometry.cellCentres(tones.size, left))
  var selection by mutableStateOf(-1)
}

/**
 * The emoji palette (handover 5.2) in the keyboard's place and height: sections with titles in the accent
 * colour, eight columns; the tab row of the eight categories in the same eight columns, 44 dp tap circles
 * with 26 dp icons, the active one ringed; flags as a ninth section; `ABC` back to the letters and Delete.
 */
@Composable
internal fun SgEmojiPalette(height: Float, width: Float, colors: KbColors, locale: Locale) {
  val scope = rememberCoroutineScope()
  val recent by SgTyping.recent
  var table by remember { mutableStateOf<Map<SgEmojiCategory, List<SgEmoji>>?>(null) }
  LaunchedEffect(Unit) {
    SgTyping.refresh()
    table = withContext(Dispatchers.Default) { SgEmojiSupport.table() }
  }
  val sections = SgEmojiCategory.entries
  val grid = rememberLazyGridState()
  val density = LocalDensity.current
  // The first grid index of each section (its title)
  val starts = remember(table, recent) {
    var i = 0
    sections.associateWith { c ->
      val start = i
      i += 1 + (if (c == SgEmojiCategory.RECENT) maxOf(recent.size, 1) else table?.get(c)?.size ?: 0)
      start
    }
  }
  val active by remember(starts) {
    derivedStateOf {
      val first = grid.firstVisibleItemIndex
      sections.filter { it.tab }.lastOrNull { (starts[it] ?: 0) <= first } ?: SgEmojiCategory.RECENT
    }
  }
  var toneRow by remember { mutableStateOf<ToneRow?>(null) }
  val tabsHeight = SgKeyboardValues.EMOJI_TAB + 4f
  val bottomHeight = 40f
  val cell = width / SgKeyboardValues.EMOJI_COLUMNS

  Box(Modifier.fillMaxWidth().height(height.dp).background(colors.ground)) {
    Column(Modifier.fillMaxSize()) {
      LazyVerticalGrid(
        columns = GridCells.Fixed(SgKeyboardValues.EMOJI_COLUMNS),
        state = grid,
        modifier = Modifier.fillMaxWidth().weight(1f)
      ) {
        for (c in sections) {
          item(key = "title-${c.name}", span = { GridItemSpan(maxLineSpan) }) {
            Text(
              stringResource(SECTION_TITLES.getValue(c)),
              Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
              style = simpleGoTextStyle(12f, colors.action, FontWeight.SemiBold, letterSpacing = 0.4.sp)
            )
          }
          if (c == SgEmojiCategory.RECENT) {
            if (recent.isEmpty()) {
              item(key = "recent-empty", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                  stringResource(MR.strings.sx_emoji_recent_empty),
                  Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                  style = simpleGoTextStyle(13f, colors.second)
                )
              }
            } else {
              items(recent.size, key = { "r-" + recent[it] }) { i ->
                EmojiCell(SgEmoji(recent[i], false), cell, width, locale, colors) { toneRow = it }
              }
            }
          } else {
            val list = table?.get(c) ?: emptyList()
            items(list.size, key = { "${c.name}-$it" }) { i ->
              EmojiCell(list[i], cell, width, locale, colors) { toneRow = it }
            }
          }
        }
      }
      // The tabs in the same eight columns
      Row(Modifier.fillMaxWidth().height(tabsHeight.dp), verticalAlignment = Alignment.CenterVertically) {
        for (c in sections.filter { it.tab }) {
          val on = c == active
          val label = stringResource(SECTION_TITLES.getValue(c))
          Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
              Modifier
                .size(SgKeyboardValues.EMOJI_TAB.dp)
                .clip(CircleShape)
                .then(if (on) Modifier.border(2.dp, colors.action, CircleShape) else Modifier)
                .clearAndSetSemantics {
                  contentDescription = label
                  if (on) selected = true
                  onClick(label) { scope.launch { grid.scrollToItem(starts[c] ?: 0) }; true }
                }
                .pointerInput(c, starts) { detectTapGesturesCompat { scope.launch { SgKeyboard.tick(); grid.scrollToItem(starts[c] ?: 0) } } },
              contentAlignment = Alignment.Center
            ) {
              Text(SgEmojis.tabIcon.getValue(c), style = simpleGoTextStyle(SgKeyboardValues.EMOJI_TAB_ICON * 0.8f, colors.text, align = TextAlign.Center), maxLines = 1)
            }
          }
        }
      }
      // ABC back to the letters, Delete
      Row(
        Modifier.fillMaxWidth().height(bottomHeight.dp).padding(horizontal = SgKeyboardValues.MARGIN.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        val abc = stringResource(MR.strings.sx_kb_letters)
        PaletteKey("ABC", abc, colors) {
          SgKeyboard.palette.value = false
          SgKeyboard.layer.value = KbLayer.LETTERS
        }
        val del = stringResource(MR.strings.sx_kb_delete)
        PaletteKey(null, del, colors) { SgKeyboard.delete() }
      }
    }
    toneRow?.let { tr -> ToneRowView(tr, colors) { toneRow = null } }
  }
}

@Composable
private fun PaletteKey(text: String?, spoken: String, colors: KbColors, onTap: () -> Unit) {
  Box(
    Modifier
      .fillMaxHeight()
      .width(72.dp)
      .clip(RoundedCornerShape(SgKeyboardValues.RADIUS.dp))
      .background(colors.special)
      .clearAndSetSemantics {
        contentDescription = spoken
        onClick(spoken) { onTap(); true }
      }
      .pointerInput(Unit) { detectTapGesturesCompat { SgKeyboard.tick(); onTap() } },
    contentAlignment = Alignment.Center
  ) {
    if (text != null) Text(text, style = simpleGoTextStyle(SgKeyboardValues.SPECIAL_TEXT, colors.text, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
    else SimpleGoIconView(KbIcons.Delete, 22.dp, colors.text)
  }
}

/**
 * One emoji: a tap types it; a long press on an emoji with skin tones shows the five tones in a row
 * (like the accent row), the finger chooses, lifting types the choice. A drag before the long press is
 * left to the grid, which scrolls.
 */
@Composable
private fun EmojiCell(e: SgEmoji, cell: Float, width: Float, locale: Locale, colors: KbColors, onTones: (ToneRow?) -> Unit) {
  val name = remember(e.text, locale) { SgEmojiSupport.name(e.text, locale) }
  val tonesLabel = stringResource(MR.strings.sx_kb_skin_tones)
  var origin by remember { mutableStateOf(Offset.Zero) }
  val density = LocalDensity.current
  Box(
    Modifier
      .height((cell * 0.86f).dp)
      .onGloballyPositioned { origin = it.positionInParent() }
      .clearAndSetSemantics {
        contentDescription = name
        onClick(name) { SgKeyboard.typeEmoji(e.text); true }
        if (e.toned) customActions = listOf(CustomAccessibilityAction(tonesLabel) {
          onTones(ToneRow(e.text, SgEmojis.tones(e.text), origin.x / density.density + cell / 2, origin.y / density.density, width).also { it.selection = 0 })
          true
        })
      }
      .pointerInput(e) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          SgKeyboard.tick()
          val t0 = SystemClock.uptimeMillis()
          var row: ToneRow? = null
          var moved = false
          while (true) {
            val wait = if (row == null && e.toned) (SgKeyboardValues.HOLD_MS - (SystemClock.uptimeMillis() - t0)).coerceAtLeast(1) else null
            val ev = if (wait != null) withTimeoutOrNull(wait) { awaitPointerEvent() } else awaitPointerEvent()
            if (ev == null) {
              if (!moved) {
                val r = ToneRow(e.text, SgEmojis.tones(e.text), origin.x / density.density + cell / 2, origin.y / density.density, width)
                row = r
                onTones(r)
              }
              continue
            }
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (row != null) {
              c.consume()
              val x = origin.x / density.density + c.position.x / density.density
              row.selection = row.at(x)
              if (c.changedToUpIgnoreConsumed()) {
                row.tones.getOrNull(row.selection)?.let { SgKeyboard.typeEmoji(it) }
                onTones(null)
                break
              }
            } else {
              if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
              if (c.isConsumed) break
              if (c.changedToUpIgnoreConsumed()) {
                if (!moved) SgKeyboard.typeEmoji(e.text)
                break
              }
            }
          }
        }
      },
    contentAlignment = Alignment.Center
  ) {
    Text(e.text, style = simpleGoTextStyle(26f, colors.text, align = TextAlign.Center), maxLines = 1)
  }
}

@Composable
private fun ToneRowView(row: ToneRow, colors: KbColors, close: () -> Unit) {
  val left = row.left
  val height = SgKeyboardValues.ROW_CELL_HEIGHT + 2 * SgKeyboardValues.ROW_PADDING
  val top = (row.anchorY - SgKeyboardValues.ROW_ABOVE_KEY - height).coerceAtLeast(0f)
  val rise = remember { Animatable(0f) }
  LaunchedEffect(row) { rise.animateTo(1f, tween(140)) }
  val density = LocalDensity.current
  val closeLabel = stringResource(MR.strings.sx_kb_accents_close)
  Row(
    Modifier
      .offset(left.dp, top.dp)
      .graphicsLayer {
        translationY = (1f - rise.value) * SgKeyboardValues.ROW_RISE * density.density
        alpha = rise.value
      }
      .clip(RoundedCornerShape(SgKeyboardValues.ROW_RADIUS.dp))
      .background(colors.row)
      .padding(SgKeyboardValues.ROW_PADDING.dp)
      .semantics { customActions = listOf(CustomAccessibilityAction(closeLabel) { close(); true }) },
    horizontalArrangement = Arrangement.spacedBy(SgKeyboardValues.ROW_GAP.dp)
  ) {
    row.tones.forEachIndexed { i, tone ->
      val chosen = i == row.selection
      val name = remember(tone) { SgEmojiSupport.name(tone, Locale.getDefault()) }
      Box(
        Modifier
          .size(SgKeyboardValues.ROW_CELL_WIDTH.dp, SgKeyboardValues.ROW_CELL_HEIGHT.dp)
          .clip(RoundedCornerShape(SgKeyboardValues.RADIUS.dp))
          .background(if (chosen) colors.action else Color.Transparent)
          .clearAndSetSemantics {
            contentDescription = name
            onClick(name) { SgKeyboard.typeEmoji(tone); close(); true }
          }
          .pointerInput(tone) { detectTapGesturesCompat { SgKeyboard.typeEmoji(tone); close() } },
        contentAlignment = Alignment.Center
      ) {
        Text(tone, style = simpleGoTextStyle(24f, colors.rowText, align = TextAlign.Center), maxLines = 1)
      }
    }
  }
}

/** A tap without the press feedback of clickable (the keyboard gives its own tick). */
private suspend fun PointerInputScope.detectTapGesturesCompat(onTap: () -> Unit) {
  awaitEachGesture {
    val down = awaitFirstDown()
    val up = waitForUpOrCancellation()
    if (up != null && (up.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
      up.consume()
      onTap()
    }
  }
}
