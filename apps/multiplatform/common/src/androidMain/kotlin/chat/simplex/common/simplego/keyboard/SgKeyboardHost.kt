package chat.simplex.common.simplego.keyboard

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import chat.simplex.common.platform.SimpleGoKeyboard
import chat.simplex.common.platform.androidAppContext
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.awaitCancellation
import java.util.Locale

/**
 * B33: TalkBack on the own keyboard. With explore by touch, the finger's hover reads the key under it
 * (Compose's accessibility does that); lifting the finger types that key, as Android's keyboards do with
 * TalkBack. The activities hand their hover events here ([onWindowHover]); the keyboard publishes where
 * its keys and the cells of an open accent row are, in window pixels.
 */
object SgKeyboardAccess {
  // Computed when the finger lifts: the keyboard slides in and the accent row rises with a graphics
  // layer, which moves them without a new layout, so positions taken at layout time would be stale
  @Volatile
  var keys: () -> List<Pair<Rect, KbKey>> = { emptyList() }

  @Volatile
  var cells: () -> List<Pair<Rect, String>> = { emptyList() }

  private fun exploring(): Boolean =
    (androidAppContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true

  /** Called by the activity for every generic motion event before it dispatches it; never consumes it. */
  fun onWindowHover(ev: MotionEvent) {
    if (ev.actionMasked != MotionEvent.ACTION_HOVER_EXIT) return
    if (!ev.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return
    if (!SgKeyboard.shown.value || SgKeyboard.palette.value || !exploring()) return
    val x = ev.x
    val y = ev.y
    if (SgKeyboard.accessibleRow.value != null) {
      cells().firstOrNull { it.first.contains(androidx.compose.ui.geometry.Offset(x, y)) }?.let { (_, cell) ->
        SgKeyboard.typeFromAccessibleRow(cell)
        return
      }
    }
    keys().firstOrNull { it.first.contains(androidx.compose.ui.geometry.Offset(x, y)) }?.let { (_, key) ->
      SgKeyboard.tick()
      if (key.isLetter) SgKeyboard.typeLetter(KbPress.Result(key.text, shiftable = true)) else SgKeyboard.tap(key)
    }
  }
}

/**
 * Reports the keyboard to the window's content as the input method's inset, so that every page moves
 * up as it did for the system keyboard (imePadding, the composer, the B28 status bar, sheets, the Vault
 * pages), and nothing is covered. The system keyboard itself never shows ([SgKeyboardWindow]).
 */
private class SgImeInset(private val content: View) {
  private var bottom = 0

  fun install() {
    ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
      if (bottom <= 0) insets
      else WindowInsetsCompat.Builder(insets)
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, bottom))
        .setVisible(WindowInsetsCompat.Type.ime(), true)
        .build()
    }
    content.requestApplyInsets()
  }

  fun uninstall() {
    ViewCompat.setOnApplyWindowInsetsListener(content, null)
    bottom = 0
    content.requestApplyInsets()
  }

  fun set(px: Int) {
    if (px == bottom) return
    bottom = px
    content.requestApplyInsets()
  }
}

/** The window of the messenger keeps the system's input method, autofill and content capture away. */
internal object SgKeyboardWindow {
  fun apply(activity: Activity) {
    // The window does not interact with the input method at all: no system keyboard can open for it,
    // after a rotation, a dialog, a return from another app or a field that takes the focus by itself
    activity.window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    val decor = activity.window.decorView
    // Nothing typed is offered to an autofill service or to the system's content capture
    decor.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    if (Build.VERSION.SDK_INT >= 30) decor.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
  }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

/**
 * B33: every text field in [content] types with the own keyboard. A field's input session never
 * reaches the system: the session is taken here, its connection is made for the keyboard only
 * ([SgKeyboard.attach]), and the system's input method is never started. Fields keep their cursor,
 * selection handles and the menu with Cut, Copy, Paste and Select all; a hardware keyboard works as
 * before, through the window's key events.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SimpleGoKeyboardHost(content: @Composable () -> Unit) {
  val view = LocalView.current
  val activity = remember(view) { view.context.findActivity() }
  val inset = remember(activity) { activity?.findViewById<ViewGroup>(android.R.id.content)?.let { SgImeInset(it) } }
  DisposableEffect(activity, inset) {
    activity?.let { SgKeyboardWindow.apply(it) }
    inset?.install()
    // The open root's switch and Recent (after an unlock: the root that opened)
    SgTyping.refresh()
    onDispose {
      inset?.uninstall()
      SgKeyboard.reset()
    }
  }
  CompositionLocalProvider(LocalSoftwareKeyboardController provides SgKeyboard.controller) {
    InterceptPlatformTextInput(
      interceptor = { request, _ ->
        val info = EditorInfo()
        val connection = request.createInputConnection(info)
        SimpleGoKeyboard.apply(info)
        val target = SgKeyboard.Target(connection, info, conversation = false)
        SgKeyboard.attach(target)
        try {
          awaitCancellation()
        } finally {
          SgKeyboard.detach(target)
          connection.closeConnection()
        }
      }
    ) {
      Box(Modifier.fillMaxSize()) {
        content()
        SgKeyboardArea(Modifier.align(Alignment.BottomCenter), inset)
      }
    }
  }
}

/** The keyboard or the palette at the bottom, sliding with the page push (handover 9.1). */
@Composable
private fun SgKeyboardArea(modifier: Modifier, inset: SgImeInset?) {
  val shown by SgKeyboard.shown
  val target by SgKeyboard.target
  val palette by SgKeyboard.palette
  val density = LocalDensity.current
  val conversation = target?.conversation ?: lastConversation
  if (target != null) lastConversation = target!!.conversation
  val nav = WindowInsets.navigationBars.getBottom(density)
  val keysHeight = KbGeometry.keysHeight(conversation)
  val heightPx = with(density) { keysHeight.dp.roundToPx() } + nav
  val slide = remember { Animatable(0f) }
  val easing = remember { CubicBezierEasing(SgKeyboardValues.SLIDE_EASING[0], SgKeyboardValues.SLIDE_EASING[1], SgKeyboardValues.SLIDE_EASING[2], SgKeyboardValues.SLIDE_EASING[3]) }
  LaunchedEffect(shown) { slide.animateTo(if (shown) 1f else 0f, tween(SgKeyboardValues.SLIDE_IN_MS, easing = easing)) }
  // The content moves with the keyboard: the inset follows the slide, frame by frame
  LaunchedEffect(inset, heightPx) {
    snapshotFlow { (slide.value * heightPx).toInt() }.collect { inset?.set(it) }
  }
  // Back closes the keyboard first, as it closed the system keyboard
  val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
  DisposableEffect(shown, dispatcher) {
    val cb = object : OnBackPressedCallback(true) {
      override fun handleOnBackPressed() = SgKeyboard.hide()
    }
    if (shown) dispatcher?.addCallback(cb)
    onDispose { cb.remove() }
  }
  // The keyboard's own refresh while it is up: the automatic capital and the action key follow the text
  LaunchedEffect(shown) {
    while (shown) {
      SgKeyboard.refresh()
      kotlinx.coroutines.delay(250)
    }
  }
  if (slide.value <= 0f && !shown) return
  // Drawn where the reported inset is, so that the keyboard and the content move in the same frame
  val reported = WindowInsets.ime.getBottom(density).coerceAtMost(heightPx)
  val colors = kbColors()
  val language = KbLanguage.of(LocalConfiguration.current.locales.get(0)?.language)
  val actionLabel = actionLabel(target?.info)
  BoxWithConstraints(
    modifier
      .fillMaxWidth()
      .height(with(density) { heightPx.toDp() })
      .graphicsLayer { translationY = (heightPx - reported).toFloat() }
  ) {
    val width = maxWidth.value
    Column(Modifier.fillMaxSize()) {
      if (palette) {
        SgEmojiPalette(keysHeight, width, colors, if (language == KbLanguage.DE) Locale.GERMAN else Locale.ENGLISH)
      } else {
        SgKeyboardKeys(width, conversation, language, actionLabel, colors)
      }
      Spacer(Modifier.fillMaxWidth().height(with(density) { nav.toDp() }).background(colors.ground))
    }
  }
}

private var lastConversation = false

@Composable
private fun actionLabel(info: EditorInfo?): String {
  if (info == null) return ""
  if (SgKeyboard.actsAsReturn(info)) return stringResource(MR.strings.sx_kb_return)
  return when (SgKeyboard.actionOf(info)) {
    EditorInfo.IME_ACTION_GO -> stringResource(MR.strings.sx_kb_action_go)
    EditorInfo.IME_ACTION_SEARCH -> stringResource(MR.strings.sx_kb_action_search)
    EditorInfo.IME_ACTION_SEND -> stringResource(MR.strings.sx_kb_action_send)
    EditorInfo.IME_ACTION_NEXT -> stringResource(MR.strings.sx_kb_action_next)
    EditorInfo.IME_ACTION_PREVIOUS -> stringResource(MR.strings.sx_kb_action_previous)
    else -> stringResource(MR.strings.sx_kb_action_done)
  }
}
