package chat.simplex.common.simplego.keyboard

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.launch

/** The colours of the keyboard, from the theme of the profile (B33 section 3). */
internal class KbColors(
  val ground: Color,
  val key: Color,
  val special: Color,
  val pressed: Color,
  val text: Color,
  val second: Color,
  val action: Color,
  val onAction: Color,
  val row: Color,
  val rowText: Color,
  val face: Color,
  val faceText: Color,
)

@Composable
internal fun kbColors(): KbColors {
  val palette = simpleGoPalette()
  val dark = isInDarkTheme()
  return KbColors(
    ground = if (dark) Color(0xFF0A0A0B) else Color(0xFFE4E4E7),
    key = if (dark) Color(0xFF1C1C1F) else Color(0xFFFFFFFF),
    special = if (dark) Color(0xFF2A2A2E) else Color(0xFFC9C9CE),
    pressed = if (dark) Color(SgKeyboardValues.PRESSED) else Color(0xFFB4B4BA),
    text = palette.text,
    second = Color(SgKeyboardValues.SECOND_COLOR),
    action = palette.goldFill,
    onAction = palette.onGold,
    row = if (dark) Color(SgKeyboardValues.ROW_BACKGROUND) else Color(0xFFF2F2F3),
    rowText = palette.text,
    face = Color(SgKeyboardValues.TURN_FACE),
    faceText = Color(SgKeyboardValues.TURN_FACE_TEXT),
  )
}

/** One key's place in dp. */
internal class KbPlace(val row: Int, val index: Int, val key: KbKey, val left: Float, val top: Float, val width: Float, val height: Float) {
  val centreX get() = left + width / 2
  fun contains(x: Float, y: Float, slack: Float) = x >= left - slack && x < left + width + slack && y >= top - slack && y < top + height + slack
}

internal fun kbPlaces(rows: List<List<KbKey>>, width: Float, keyHeight: Float): List<KbPlace> {
  val out = ArrayList<KbPlace>()
  val u = KbGeometry.unitWidth(width)
  rows.forEachIndexed { r, row ->
    val lefts = KbGeometry.lefts(row, width)
    val top = SgKeyboardValues.MARGIN + r * (keyHeight + SgKeyboardValues.GAP)
    row.forEachIndexed { i, k -> out += KbPlace(r, i, k, lefts[i], top, KbGeometry.keyWidth(k.units, u), keyHeight) }
  }
  return out
}

/** The key under the finger: its row by height, then the nearest key of that row (spacers belong to their neighbours). */
internal fun kbKeyAt(places: List<KbPlace>, x: Float, y: Float, keyHeight: Float): KbPlace? {
  val r = ((y - SgKeyboardValues.MARGIN + SgKeyboardValues.GAP / 2) / (keyHeight + SgKeyboardValues.GAP)).toInt().coerceIn(0, 3)
  return places.filter { it.row == r && it.key.kind != KbKind.SPACER }.minByOrNull { p ->
    when {
      x < p.left -> p.left - x
      x > p.left + p.width -> x - p.left - p.width
      else -> 0f
    }
  }
}

/** The card turn of a key (15.5): up shows the capital, down the grey character. */
private class Turn(val place: KbPlace, val up: Boolean, val face: String, val started: Long) {
  val progress = Animatable(0f)
}

/** The accent row as it is shown (15.3). */
private class ShownRow(val place: KbPlace, val cells: List<String>, val left: Float) {
  var selection by mutableStateOf(0)
  val rise = Animatable(0f)
}

/** What one finger holds. */
private sealed class Active {
  class Letter(var press: KbPress, var place: KbPlace) : Active()
  class Space(val drag: KbSpaceDrag, val place: KbPlace) : Active()
  class Delete(val drag: KbDeleteDrag, val place: KbPlace) : Active()
  class Plain(val place: KbPlace) : Active()
}

/** The keys of the keyboard, [width] dp wide, with their gestures, the turn and the accent row. */
@Composable
internal fun SgKeyboardKeys(width: Float, conversation: Boolean, language: KbLanguage, actionLabel: String, colors: KbColors) {
  val layer by SgKeyboard.layer
  val keyHeight = if (conversation) SgKeyboardValues.KEY_HEIGHT_CONVERSATION else SgKeyboardValues.KEY_HEIGHT
  val rows = remember(layer, language, conversation) { KbLayouts.rows(layer, language, conversation) }
  val places = remember(rows, width) { kbPlaces(rows, width, keyHeight) }
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val pressed = remember { mutableStateMapOf<Long, KbPlace>() }
  var turn by remember { mutableStateOf<Turn?>(null) }
  var shownRow by remember { mutableStateOf<ShownRow?>(null) }
  val totalHeight = KbGeometry.keysHeight(conversation)

  fun startTurn(place: KbPlace, up: Boolean, face: String) {
    val t = Turn(place, up, face, SystemClock.uptimeMillis())
    turn = t
    scope.launch {
      t.progress.animateTo(
        1f,
        spring(
          dampingRatio = SgKeyboardValues.TURN_DAMPING,
          stiffness = SgKeyboardValues.TURN_STIFFNESS * SgKeyboardValues.TURN_SPEED * SgKeyboardValues.TURN_SPEED
        )
      )
    }
  }

  fun endTurn() {
    val t = turn ?: return
    scope.launch {
      val wait = SgKeyboardValues.TURN_DONE_MS - (SystemClock.uptimeMillis() - t.started)
      if (wait > 0) kotlinx.coroutines.delay(wait)
      t.progress.animateTo(0f, spring(dampingRatio = SgKeyboardValues.TURN_DAMPING, stiffness = SgKeyboardValues.TURN_STIFFNESS * SgKeyboardValues.TURN_SPEED * SgKeyboardValues.TURN_SPEED))
      if (turn === t) turn = null
    }
  }

  fun showRow(press: KbPress, place: KbPlace) {
    val left = KbAccentRowGeometry.left(press.cells.size, place.centreX, width)
    press.placeRow(KbAccentRowGeometry.cellCentres(press.cells.size, left))
    val r = ShownRow(place, press.cells, left)
    r.selection = press.selection
    shownRow = r
    turn = null
    scope.launch { r.rise.animateTo(1f, tween(140)) }
  }

  val actives = remember { HashMap<Long, Active>() }

  fun finish(id: Long, a: Active) {
    actives.remove(id)
    pressed.remove(id)
    when (a) {
      is Active.Letter -> {
        val r = a.press.release()
        if (a.press.phase == KbPress.Phase.ROW || a.press.phase == KbPress.Phase.ROW_CAPS) shownRow = null
        SgKeyboard.typeLetter(r)
        endTurn()
      }
      is Active.Space -> if (!a.drag.moved) SgKeyboard.tap(a.place.key)
      is Active.Delete -> if (!a.drag.moved) SgKeyboard.tap(a.place.key)
      is Active.Plain -> SgKeyboard.tap(a.place.key)
    }
  }

  fun begin(id: Long, x: Float, y: Float, t: Long) {
    SgKeyboard.refresh()
    // A new finger: what the others held is typed first
    for ((other, a) in actives.toList()) finish(other, a)
    val place = kbKeyAt(places, x, y, keyHeight) ?: return
    SgKeyboard.tick()
    pressed[id] = place
    actives[id] = when {
      place.key.isLetter -> Active.Letter(KbPress(place.key, t, x, y, language), place)
      place.key.kind == KbKind.SPACE -> Active.Space(KbSpaceDrag(x), place)
      place.key.kind == KbKind.DELETE -> Active.Delete(KbDeleteDrag(x), place)
      else -> Active.Plain(place)
    }
  }

  fun handle(id: Long, a: Active, change: KbPress.Change, x: Float, y: Float, t: Long) {
    if (a !is Active.Letter) return
    when (change) {
      KbPress.Change.TURN_UP -> startTurn(a.place, true, KbAccents.capital(a.place.key.text))
      KbPress.Change.TURN_DOWN -> startTurn(a.place, false, a.place.key.second ?: "")
      KbPress.Change.ROW_SHOWN -> showRow(a.press, a.place)
      KbPress.Change.SELECTION -> shownRow?.selection = a.press.selection
      KbPress.Change.NEW_KEY -> {
        finish(id, a)
        begin(id, x, y, t)
      }
      KbPress.Change.NONE -> {}
    }
  }

  Box(
    Modifier
      .fillMaxWidth()
      .height(totalHeight.dp)
      .background(colors.ground)
      .onGloballyPositioned { c ->
        SgKeyboardAccess.keys = keys@{
          if (!c.isAttached) return@keys emptyList()
          val o = c.positionInWindow()
          places.filter { it.key.kind != KbKind.SPACER }.map { p ->
            Rect(o.x + p.left * density.density, o.y + p.top * density.density, o.x + (p.left + p.width) * density.density, o.y + (p.top + p.height) * density.density) to p.key
          }
        }
      }
      .pointerInput(places, language) {
        awaitPointerEventScope {
          while (true) {
            val now0 = SystemClock.uptimeMillis()
            val wait = actives.values.mapNotNull { (it as? Active.Letter)?.press?.nextTick(now0) }.minOrNull()
            val event = if (wait != null) withTimeoutOrNull(maxOf(wait, 1L)) { awaitPointerEvent() } else awaitPointerEvent()
            if (event == null) {
              val now = SystemClock.uptimeMillis()
              for ((id, a) in actives.toList()) if (a is Active.Letter) handle(id, a, a.press.tick(now), 0f, 0f, now)
              continue
            }
            for (c in event.changes) {
              val id = c.id.value
              val x = c.position.x / density.density
              val y = c.position.y / density.density
              val t = c.uptimeMillis
              when {
                c.changedToDownIgnoreConsumed() -> begin(id, x, y, t)
                c.changedToUpIgnoreConsumed() -> actives[id]?.let { finish(id, it) }
                c.positionChangedIgnoreConsumed() -> when (val a = actives[id]) {
                  is Active.Letter -> handle(id, a, a.press.move(t, x, y), x, y, t)
                  is Active.Space -> SgKeyboard.moveCursor(a.drag.stepsAt(x))
                  is Active.Delete -> SgKeyboard.deleteWords(a.drag.wordsAt(x))
                  else -> {}
                }
              }
              c.consume()
            }
          }
        }
      }
  ) {
    val shift by SgKeyboard.shiftState
    val umlaut by SgKeyboard.umlaut
    val actionEnabled by SgKeyboard.actionEnabled
    val capitalsShown = shift != KbShift.State.OFF
    for (p in places) {
      if (p.key.kind == KbKind.SPACER) continue
      KbKeyView(p, colors, pressed.values.any { it === p }, capitalsShown, shift, umlaut, actionEnabled, actionLabel, language)
    }
    turn?.let { TurnCard(it, colors, keyHeight) }
    shownRow?.let { RowView(it.cells, it.left, it.place, it.selection, it.rise.value, colors, null) }
    SgKeyboard.accessibleRow.value?.let { ar ->
      val place = places.firstOrNull { it.key == ar.key }
      if (place != null) {
        val left = KbAccentRowGeometry.left(ar.cells.size, place.centreX, width)
        RowView(ar.cells, left, place, -1, 1f, colors, onCell = { SgKeyboard.typeFromAccessibleRow(it) })
      }
    }
  }
}

/** The label TalkBack speaks for a key, in the app language. */
@Composable
internal fun kbSpoken(key: KbKey, capitals: Boolean, shift: KbShift.State, umlaut: Boolean, actionLabel: String): String = when (key.kind) {
  KbKind.CHAR -> if (key.isLetter && capitals) KbAccents.capital(key.text) else key.text
  KbKind.SHIFT -> when (shift) {
    KbShift.State.LOCKED -> stringResource(MR.strings.sx_kb_caps_lock)
    KbShift.State.ONCE -> stringResource(MR.strings.sx_kb_shift_on)
    KbShift.State.OFF -> stringResource(MR.strings.sx_kb_shift)
  }
  KbKind.DELETE -> stringResource(MR.strings.sx_kb_delete)
  KbKind.SPACE -> stringResource(MR.strings.sx_kb_space_a11y)
  KbKind.LAYER -> key.text
  KbKind.UMLAUT -> stringResource(if (umlaut) MR.strings.sx_kb_umlauts_on else MR.strings.sx_kb_umlauts)
  KbKind.ACTION -> actionLabel
  KbKind.RETURN -> stringResource(MR.strings.sx_kb_return)
  KbKind.SPACER -> ""
}

@Composable
private fun KbKeyView(
  p: KbPlace,
  colors: KbColors,
  isPressed: Boolean,
  capitals: Boolean,
  shift: KbShift.State,
  umlaut: Boolean,
  actionEnabled: Boolean,
  actionLabel: String,
  language: KbLanguage,
) {
  val k = p.key
  val special = k.kind != KbKind.CHAR && k.kind != KbKind.SPACE
  val armed = (k.kind == KbKind.SHIFT && shift != KbShift.State.OFF) || (k.kind == KbKind.UMLAUT && umlaut)
  val ground = when {
    k.kind == KbKind.ACTION -> colors.action
    isPressed -> colors.pressed
    armed -> colors.text
    special -> colors.special
    else -> colors.key
  }
  val textColor = when {
    k.kind == KbKind.ACTION -> colors.onAction
    armed -> colors.ground
    else -> colors.text
  }
  val spoken = kbSpoken(k, capitals, shift, umlaut, actionLabel)
  val secondLabel = k.second?.let { stringResource(MR.strings.sx_kb_second_char, it) }
  val capitalLabel = if (k.isLetter) stringResource(MR.strings.sx_kb_capital, KbAccents.capital(k.text)) else null
  val accentsLabel = if (k.isLetter && KbAccents.of(k.text) != null) stringResource(MR.strings.sx_kb_accents) else null
  Box(
    Modifier
      .offset(p.left.dp, p.top.dp)
      .size(p.width.dp, p.height.dp)
      .graphicsLayer { alpha = if (k.kind == KbKind.ACTION && !actionEnabled) SgKeyboardValues.ACTION_DISABLED_ALPHA else 1f }
      .clip(RoundedCornerShape(SgKeyboardValues.RADIUS.dp))
      .background(ground)
      .clearAndSetSemantics {
        contentDescription = spoken
        if (k.kind == KbKind.ACTION && !actionEnabled) disabled()
        onClick(spoken) {
          if (k.isLetter) SgKeyboard.typeLetter(KbPress.Result(k.text, shiftable = true)) else SgKeyboard.tap(k)
          true
        }
        val actions = ArrayList<CustomAccessibilityAction>()
        if (capitalLabel != null) actions += CustomAccessibilityAction(capitalLabel) { SgKeyboard.typeLetter(KbPress.Result(KbAccents.capital(k.text), shiftable = false)); true }
        if (secondLabel != null) actions += CustomAccessibilityAction(secondLabel) { SgKeyboard.typeLetter(KbPress.Result(k.second!!, shiftable = false)); true }
        if (accentsLabel != null) actions += CustomAccessibilityAction(accentsLabel) { SgKeyboard.openAccessibleRow(k); true }
        if (actions.isNotEmpty()) customActions = actions
      },
    contentAlignment = Alignment.Center
  ) {
    when (k.kind) {
      KbKind.CHAR -> {
        if (k.second != null) {
          Text(
            k.second,
            Modifier.align(Alignment.TopCenter).padding(top = SgKeyboardValues.SECOND_TOP.dp),
            style = simpleGoTextStyle(SgKeyboardValues.SECOND_TEXT, colors.second, FontWeight.SemiBold, lineHeight = SgKeyboardValues.SECOND_LINE / SgKeyboardValues.SECOND_TEXT, align = TextAlign.Center),
            maxLines = 1
          )
        }
        val label = if (k.isLetter && capitals) KbAccents.capital(k.text) else k.text
        Text(
          label,
          Modifier.offset(y = if (k.second != null) SgKeyboardValues.LETTER_BELOW_CENTRE.dp else 0.dp),
          style = simpleGoTextStyle(SgKeyboardValues.KEY_TEXT, textColor, FontWeight.Normal, align = TextAlign.Center),
          maxLines = 1
        )
      }
      KbKind.SHIFT -> SimpleGoIconView(if (shift == KbShift.State.LOCKED) KbIcons.CapsLock else KbIcons.Shift, 22.dp, textColor)
      KbKind.DELETE -> SimpleGoIconView(KbIcons.Delete, 24.dp, textColor)
      KbKind.RETURN -> SimpleGoIconView(KbIcons.Return, 22.dp, textColor)
      KbKind.SPACE -> Text(stringResource(MR.strings.sx_kb_space), style = simpleGoTextStyle(SgKeyboardValues.SPECIAL_TEXT, colors.second, align = TextAlign.Center), maxLines = 1)
      KbKind.SPACER -> {}
      else -> {
        val label = if (k.kind == KbKind.ACTION) actionLabel else k.text
        Text(label, style = simpleGoTextStyle(SgKeyboardValues.SPECIAL_TEXT, textColor, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
      }
    }
  }
}

/** The light face of a turned key over the key, turning like a card (15.5). */
@Composable
private fun TurnCard(t: Turn, colors: KbColors, keyHeight: Float) {
  val p = t.progress.value
  val density = LocalDensity.current
  val p0 = t.place
  val angle = 180f * p
  val back = angle >= 90f
  val sign = if (t.up) -1f else 1f
  Box(
    Modifier
      .offset(p0.left.dp, p0.top.dp)
      .size(p0.width.dp, p0.height.dp)
      .graphicsLayer {
        cameraDistance = SgKeyboardValues.TURN_PERSPECTIVE * keyHeight * density.density / 72f
        rotationX = sign * (if (back) angle - 180f else angle)
        translationY = sign * SgKeyboardValues.TURN_OFFSET_DP * density.density * p
        shadowElevation = if (back) SgKeyboardValues.TURN_SHADOW_BLUR * density.density else 0f
        ambientShadowColor = Color.Black.copy(alpha = SgKeyboardValues.TURN_SHADOW_ALPHA)
        spotShadowColor = Color.Black.copy(alpha = SgKeyboardValues.TURN_SHADOW_ALPHA)
        shape = RoundedCornerShape(SgKeyboardValues.RADIUS.dp)
        clip = true
      }
      .background(if (back) colors.face else colors.key)
      .clearAndSetSemantics {},
    contentAlignment = Alignment.Center
  ) {
    Text(
      if (back) t.face else p0.key.text,
      style = simpleGoTextStyle(SgKeyboardValues.KEY_TEXT, if (back) colors.faceText else colors.text, FontWeight.Normal, align = TextAlign.Center),
      maxLines = 1
    )
  }
}

/**
 * The accent row above [place] (15.3). With [onCell] it is the list TalkBack steps through (opened by the
 * custom action "Accents"); otherwise the finger chooses ([selection]).
 */
@Composable
private fun RowView(cells: List<String>, left: Float, place: KbPlace, selection: Int, rise: Float, colors: KbColors, onCell: ((String) -> Unit)?) {
  val density = LocalDensity.current
  val height = SgKeyboardValues.ROW_CELL_HEIGHT + 2 * SgKeyboardValues.ROW_PADDING
  val top = place.top - SgKeyboardValues.ROW_ABOVE_KEY - height
  val closeLabel = stringResource(MR.strings.sx_kb_accents_close)
  val openLabel = stringResource(MR.strings.sx_kb_accents_open, place.key.text, cells.joinToString(", "))
  Row(
    Modifier
      .offset(left.dp, top.dp)
      .graphicsLayer {
        translationY = (1f - rise) * SgKeyboardValues.ROW_RISE * density.density
        alpha = rise
      }
      .clip(RoundedCornerShape(SgKeyboardValues.ROW_RADIUS.dp))
      .background(colors.row)
      .padding(SgKeyboardValues.ROW_PADDING.dp)
      .onGloballyPositioned { c ->
        if (onCell != null) {
          val pad = SgKeyboardValues.ROW_PADDING * density.density
          SgKeyboardAccess.cells = cells@{
            if (!c.isAttached) return@cells emptyList()
            val o = c.positionInWindow()
            cells.mapIndexed { i, cell ->
              val l = o.x + pad + i * (SgKeyboardValues.ROW_CELL_WIDTH + SgKeyboardValues.ROW_GAP) * density.density
              Rect(l, o.y + pad, l + SgKeyboardValues.ROW_CELL_WIDTH * density.density, o.y + pad + SgKeyboardValues.ROW_CELL_HEIGHT * density.density) to cell
            }
          }
        }
      }
      .then(
        if (onCell != null) Modifier.semantics {
          paneTitle = openLabel
          customActions = listOf(CustomAccessibilityAction(closeLabel) { SgKeyboard.accessibleRow.value = null; true })
        } else Modifier.clearAndSetSemantics {}
      ),
    horizontalArrangement = Arrangement.spacedBy(SgKeyboardValues.ROW_GAP.dp)
  ) {
    cells.forEachIndexed { i, cell ->
      val chosen = i == selection
      Box(
        Modifier
          .size(SgKeyboardValues.ROW_CELL_WIDTH.dp, SgKeyboardValues.ROW_CELL_HEIGHT.dp)
          .clip(RoundedCornerShape(SgKeyboardValues.RADIUS.dp))
          .background(if (chosen) colors.action else Color.Transparent)
          .then(
            if (onCell != null) Modifier.clearAndSetSemantics {
              contentDescription = cell
              onClick(cell) { onCell(cell); true }
            } else Modifier
          ),
        contentAlignment = Alignment.Center
      ) {
        Text(cell, style = simpleGoTextStyle(SgKeyboardValues.ROW_TEXT, if (chosen) colors.onAction else colors.rowText, FontWeight.Medium, align = TextAlign.Center), maxLines = 1)
      }
    }
  }
}

/** The line icons of the special keys. */
internal object KbIcons {
  val Shift = SimpleGoIcon(1.8f, listOf("M12 4l8 8h-4.5v7h-7v-7H4z"))
  val CapsLock = SimpleGoIcon(1.8f, listOf("M12 3l8 8h-4.5v5h-7v-5H4z", "M8.5 20h7"))
  val Delete = SimpleGoIcon(1.8f, listOf("M9 5h11a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H9l-6-7z", "M12 9.5l5 5M17 9.5l-5 5"))
  val Return = SimpleGoIcon(1.8f, listOf("M19 5v7a2 2 0 0 1-2 2H6", "M9.5 10.5L6 14l3.5 3.5"))
  val Keyboard = SimpleGoIcon(1.8f, listOf("M4 6h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z", "M7 10h.01M10 10h.01M13 10h.01M16 10h.01M7 13.5h.01M17 13.5h.01M9.5 14h5"))
}
