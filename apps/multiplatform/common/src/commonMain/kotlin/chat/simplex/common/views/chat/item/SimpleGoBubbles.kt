package chat.simplex.common.views.chat.item

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chat.GoColors
import chat.simplex.common.views.chat.GoRing
import chat.simplex.common.views.chat.goTime
import chat.simplex.common.views.chat.goldGradient
import chat.simplex.common.views.chat.ringGradient
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/*
 * B17: the bubbles of Sendeknopf.dc.html. The own messages are gold (165deg #EACB6B, #D4AF37,
 * #B8952A) with dark text; voice messages show a waveform computed on this device; a one-time
 * link sent with GO shows as a card.
 */

/** True inside an own bubble of the SimpleGo conversation: gold ground, dark text and marks. */
val LocalSimpleGoOnGold = staticCompositionLocalOf { false }

object SimpleGoBubble {
  val Dark = Color(0xFF0A0A0B)
  /** Time and ticks: rgba(10, 10, 11, .62) and #0A0A0B. */
  val Meta = Dark.copy(alpha = 0.62f)
  val Quote = Dark.copy(alpha = 0.75f)
  val QuoteGround = Dark.copy(alpha = 0.12f)
  val LinkSub = Dark.copy(alpha = 0.68f)
  val Duration = Dark.copy(alpha = 0.7f)
  val BarUnlit = Dark.copy(alpha = 0.28f)
  val ReceivedDuration = Color(0xFFB4B4BA)
}

/** The gold ground of an own bubble. */
fun Modifier.simpleGoGoldBubble(): Modifier = drawBehind { drawRect(goldGradient(size)) }

/**
 * Upstream's views inside a gold bubble take the dark colours: the theme's primary (links, file
 * icons, status) and secondary (meta) become the dark tones of the design.
 */
@Composable
fun SimpleGoOnGold(onGold: Boolean, content: @Composable () -> Unit) {
  if (!onGold) {
    content()
    return
  }
  val c = MaterialTheme.colors
  MaterialTheme(
    colors = c.copy(primary = SimpleGoBubble.Dark, primaryVariant = SimpleGoBubble.Dark, secondary = SimpleGoBubble.Meta, onBackground = SimpleGoBubble.Dark, onSurface = SimpleGoBubble.Dark),
    typography = MaterialTheme.typography,
    shapes = MaterialTheme.shapes
  ) {
    CompositionLocalProvider(LocalSimpleGoOnGold provides true, LocalContentColor provides SimpleGoBubble.Dark, content = content)
  }
}

// One-time link card

/**
 * The link of a message that is one SimpleX one-time invitation and nothing else (what the tile
 * "One-time link" sends), or null.
 */
fun simpleGoOneTimeLink(ci: ChatItem): String? {
  val mc = ci.content.msgContent as? MsgContent.MCText ?: return null
  val parts = ci.formattedText?.filter { it.text.isNotBlank() } ?: return null
  val part = parts.singleOrNull() ?: return null
  val f = part.format as? Format.SimplexLink ?: return null
  if (f.linkType != SimplexLinkType.invitation) return null
  if (mc.text.trim() != part.text.trim()) return null
  return f.simplexUri
}

/**
 * The card "One-time link" / "Tap to connect. Works once." of the artboard. A tap connects inside
 * the app (upstream's connect plan, as a SimpleX link in a message); a long press opens the
 * message's actions.
 */
@Composable
fun SimpleGoLinkCard(link: String, uriHandler: UriHandler?, showMenu: MutableState<Boolean>) {
  val handler = uriHandler ?: LocalUriHandler.current
  val onGold = LocalSimpleGoOnGold.current
  val title = stringResource(MR.strings.sx_one_time_link)
  val sub = stringResource(MR.strings.sx_one_time_link_sub)
  Column(
    Modifier
      .padding(start = 12.dp, end = 12.dp, top = 8.dp)
      .combinedClickable(onClick = { handler.openVerifiedSimplexUri(link) }, onLongClick = { showMenu.value = true })
      .semantics(mergeDescendants = true) { role = Role.Button }
  ) {
    Row(
      Modifier.width(232.dp).padding(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      if (onGold) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(SimpleGoBubble.Dark), contentAlignment = Alignment.Center) {
          SimpleGoIconView(SimpleGoIcons.OneTimeLink, 20.dp, GoColors.GoldLight)
        }
      } else {
        Box(
          Modifier.size(40.dp).clip(CircleShape).drawBehind { drawRect(ringGradient(size)) }.border(2.dp, GoColors.GoldB, CircleShape),
          contentAlignment = Alignment.Center
        ) {
          SimpleGoIconView(SimpleGoIcons.OneTimeLink, 20.dp, GoColors.GoldLight)
        }
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = simpleGoTextStyle(15f, if (onGold) SimpleGoBubble.Dark else SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 15f), maxLines = 1)
        Text(sub, style = simpleGoTextStyle(12.5f, if (onGold) SimpleGoBubble.LinkSub else SimpleGo.Secondary, lineHeight = 16f / 12.5f), maxLines = 2)
      }
    }
    // Room for the time and the ticks under the card, as the artboard's meta line
    Spacer(Modifier.height(20.dp))
  }
}

// Voice bubble

/**
 * The voice message of the artboard: the play button (dark on gold, the gold ring otherwise), 28
 * bars of the waveform computed from this device's file, lit gold (dark on gold) up to the
 * playback position, and the duration counting down while it plays. The transfer states keep
 * upstream's meaning: a received voice message that is not loaded yet loads on a tap.
 */
@Composable
fun SimpleGoVoiceView(
  providedDurationSec: Int,
  file: CIFile?,
  sent: Boolean,
  longClick: () -> Unit,
  receiveFile: (Long) -> Unit,
) {
  val onGold = LocalSimpleGoOnGold.current
  val f = file?.fileSource?.filePath
  val fileSource = remember(f, file?.fileStatus, CIFile.cachedRemoteFileRequests.toList()) { mutableStateOf(getLoadedFileSource(file)) }
  val audioPlaying = rememberSaveable(f) { mutableStateOf(false) }
  val progress = rememberSaveable(f) { mutableStateOf(0) }
  val duration = rememberSaveable(f) { mutableStateOf(providedDurationSec * 1000) }
  var brokenAudio by rememberSaveable(f) { mutableStateOf(false) }
  val play: () -> Unit = {
    val source = fileSource.value
    if (source != null) {
      AudioPlayer.play(source, audioPlaying, progress, duration, resetOnEnd = true, smallView = false)
      brokenAudio = !audioPlaying.value
    }
  }
  if (file != null) OpenWhenReceivedEffect(file, false, play)
  // The waveform of this device's copy; until it is computed (and on platforms without a decoder) the bars rest low
  val loadedPath = getLoadedFilePath(file)
  var levels by remember(loadedPath) { mutableStateOf(loadedPath?.let { SimpleGoWaveform.cached("$it#${SimpleGoWaveform.BUBBLE_BARS}") }) }
  LaunchedEffect(loadedPath) {
    if (loadedPath != null && levels == null) levels = SimpleGoWaveform.load(loadedPath, file?.fileSource?.cryptoArgs)
  }
  val playing = audioPlaying.value || progress.value > 0
  val pos = if (playing) (progress.value.toFloat() / maxOf(1, duration.value)).coerceIn(0f, 1f) else 0f
  val total = maxOf(duration.value, providedDurationSec * 1000)
  val shownMs = if (playing) (total * (1f - pos)).toInt() else total
  Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp)) {
    Row(Modifier.width(236.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      SimpleGoVoiceButton(file, audioPlaying.value, brokenAudio, onGold, play, { AudioPlayer.pause(audioPlaying, progress) }, longClick, receiveFile)
      val bars = levels ?: FloatArray(SimpleGoWaveform.BUBBLE_BARS) { 0.2f }
      Box(
        Modifier
          .weight(1f)
          .height(30.dp)
          .drawBehind {
            val w = 3.dp.toPx()
            val n = bars.size
            for (i in 0 until n) {
              val x = if (n > 1) i * (size.width - w) / (n - 1) else 0f
              val h = maxOf(3.dp.toPx(), bars[i] * 26.dp.toPx())
              val top = (size.height - h) / 2
              val lit = i.toFloat() / n < pos
              val r = CornerRadius(w / 2, w / 2)
              when {
                onGold -> drawRoundRect(if (lit) SimpleGoBubble.Dark else SimpleGoBubble.BarUnlit, Offset(x, top), Size(w, h), r)
                lit -> drawRoundRect(Brush.verticalGradient(listOf(GoColors.GoldLight, GoColors.GoldB), startY = top, endY = top + h), Offset(x, top), Size(w, h), r)
                else -> drawRoundRect(GoColors.BarIdle, Offset(x, top), Size(w, h), r)
              }
            }
          }
      )
      Text(
        goTime(shownMs / 1000),
        Modifier.widthIn(min = 30.dp),
        style = simpleGoTextStyle(12f, if (onGold) SimpleGoBubble.Duration else SimpleGoBubble.ReceivedDuration, align = TextAlign.End).copy(fontFeatureSettings = "tnum"),
        maxLines = 1
      )
    }
    // Room for the time and the ticks under the row
    Spacer(Modifier.height(16.dp))
  }
}

@Composable
private fun SimpleGoVoiceButton(
  file: CIFile?,
  audioPlaying: Boolean,
  error: Boolean,
  onGold: Boolean,
  play: () -> Unit,
  pause: () -> Unit,
  longClick: () -> Unit,
  receiveFile: (Long) -> Unit,
) {
  val status = file?.fileStatus
  val transferring = (status is CIFileStatus.SndStored && file.fileProtocol != FileProtocol.LOCAL) || status is CIFileStatus.SndTransfer ||
      status is CIFileStatus.RcvTransfer || status is CIFileStatus.RcvAccepted
  val onClick: () -> Unit = when {
    file == null -> ({})
    status is CIFileStatus.SndError -> ({ showFileErrorAlert(status.sndFileError) })
    status is CIFileStatus.SndWarning -> ({ showFileErrorAlert(status.sndFileError, temporary = true) })
    status is CIFileStatus.RcvError -> ({ showFileErrorAlert(status.rcvFileError, file) })
    status is CIFileStatus.RcvWarning -> ({ showFileErrorAlert(status.rcvFileError, temporary = true) })
    status is CIFileStatus.RcvInvitation || status is CIFileStatus.RcvAborted -> ({ receiveFile(file.fileId) })
    file.loaded || status is CIFileStatus.SndStored -> ({ if (audioPlaying) pause() else play() })
    else -> ({})
  }
  val failed = error || status is CIFileStatus.SndError || status is CIFileStatus.RcvError
  val label = stringResource(if (audioPlaying) MR.strings.sx_voice_pause else MR.strings.sx_voice_play)
  val modifier = Modifier
    .combinedClickable(onClick = onClick, onLongClick = longClick)
    .semantics { contentDescription = label; role = Role.Button }
  val content: @Composable BoxScope.() -> Unit = {
    when {
      // Playing wins over the transfer state: the own message plays from its local file while it uploads
      audioPlaying -> SimpleGoIconView(SimpleGoIcons.Pause, 16.dp, GoColors.GoldLight)
      transferring -> CircularProgressIndicator(Modifier.size(18.dp), color = GoColors.GoldLight, strokeWidth = 2.dp)
      failed -> SimpleGoIconView(SimpleGoIcons.AlertSmall, 16.dp, GoColors.GoldLight)
      else -> SimpleGoIconView(if (audioPlaying) SimpleGoIcons.Pause else SimpleGoIcons.Play, 16.dp, GoColors.GoldLight)
    }
  }
  if (onGold) {
    Box(modifier.size(36.dp).clip(CircleShape).background(SimpleGoBubble.Dark), contentAlignment = Alignment.Center, content = content)
  } else {
    GoRing(36.dp, modifier, content = content)
  }
}
