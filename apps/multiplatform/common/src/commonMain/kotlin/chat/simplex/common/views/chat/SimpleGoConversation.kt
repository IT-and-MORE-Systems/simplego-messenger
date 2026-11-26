package chat.simplex.common.views.chat

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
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
import chat.simplex.common.platform.LocalMultiplatformView
import chat.simplex.common.platform.appPreferences
import chat.simplex.common.platform.hideKeyboard
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.DefaultDropdownMenu
import chat.simplex.common.views.helpers.ProfileImage
import chat.simplex.common.views.chatlist.simpleGoInitials
import chat.simplex.common.views.helpers.AttachmentOption
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import kotlin.math.roundToInt

/**
 * B15: the conversation of Gespraech.dc.html on top of upstream's chat view. True inside the chat
 * view of a direct chat and of the vault; upstream's views read it where the design differs.
 */
val LocalSimpleGoChat = staticCompositionLocalOf { false }

/** The look of the artboard: the SimpleGo palette (ground #0A0A0B, bubbles #2A2416 and #1C1C1F) without a wallpaper. */
val SimpleGoChatTheme: ThemeManager.ActiveTheme
  get() = ThemeManager.ActiveTheme(DefaultTheme.SIMPLEX.themeName, DefaultTheme.SIMPLEX, SimplexColorPalette, SimplexColorPaletteApp, AppWallpaper())

/** The header of the conversation is always at the top, whatever upstream's one-hand setting says. */
@Composable
fun chatBottomBarState(): State<Boolean> =
  if (LocalSimpleGoChat.current) remember { mutableStateOf(false) } else remember { appPreferences.chatBottomBar.state }

/** The state of the open conversation; one conversation is open at a time. Read and written on the main thread. */
object SimpleGoConversation {
  /** The message whose reaction picker is open. */
  val picker = mutableStateOf<ChatItem?>(null)
  /** Upstream's actions of that message, shown above the picker until the designed action list replaces them. */
  val pickerActions = mutableStateOf<(@Composable () -> Unit)?>(null)
  val trayOpen = mutableStateOf(false)
  /** Distance of the composer's top edge from the bottom of the screen, in px (for the tray and the picker). */
  val composerTopPx = mutableStateOf(0)
  /** Messages created after this moment enter with the spring; the others are already there. */
  var openedAt: Instant = Clock.System.now()
  private val entered = HashSet<Long>()

  fun opened() {
    picker.value = null
    trayOpen.value = false
    openedAt = Clock.System.now()
    entered.clear()
  }

  /** True once for a message that arrived while the conversation is open. */
  fun shouldEnter(item: ChatItem): Boolean =
    item.id >= 0 && item.meta.createdAt > openedAt && entered.add(item.id)
}

/** The long press of the artboard on a message: 420 ms; the other values stay those of the phone. */
@Composable
fun SimpleGoLongPress(content: @Composable () -> Unit) {
  if (!LocalSimpleGoChat.current) {
    content()
    return
  }
  val base = LocalViewConfiguration.current
  val config = remember(base) {
    object : ViewConfiguration by base {
      override val longPressTimeoutMillis: Long get() = 420L
    }
  }
  CompositionLocalProvider(LocalViewConfiguration provides config, content = content)
}

/**
 * Upstream's menu of a message. Without the picker it is upstream's popup. With the picker its
 * actions show in a card above the picker, so that neither covers the other; a choice closes both.
 */
@Composable
fun SimpleGoMenuHost(showMenu: MutableState<Boolean>, picker: Boolean, content: @Composable () -> Unit) {
  if (!picker) {
    DefaultDropdownMenu(showMenu, dropdownMenuItems = content)
    return
  }
  val latest = rememberUpdatedState(content)
  val actions = remember { @Composable { latest.value() } }
  if (showMenu.value) {
    DisposableEffect(Unit) {
      SimpleGoConversation.pickerActions.value = actions
      onDispose { if (SimpleGoConversation.pickerActions.value === actions) SimpleGoConversation.pickerActions.value = null }
    }
  }
}

/** The eight reactions of the artboard, in the order of the picker. */
enum class SimpleGoReaction(val emoji: MREmojiChar, val icon: SimpleGoIcon, val label: StringResource) {
  UP(MREmojiChar.ThumbsUp, SimpleGoIcons.ReactionUp, MR.strings.sx_reaction_up),
  DOWN(MREmojiChar.ThumbsDown, SimpleGoIcons.ReactionDown, MR.strings.sx_reaction_down),
  SMILE(MREmojiChar.Smile, SimpleGoIcons.ReactionSmile, MR.strings.sx_reaction_smile),
  LAUGH(MREmojiChar.Laugh, SimpleGoIcons.ReactionLaugh, MR.strings.sx_reaction_laugh),
  SAD(MREmojiChar.Sad, SimpleGoIcons.ReactionSad, MR.strings.sx_reaction_sad),
  HEART(MREmojiChar.Heart, SimpleGoIcons.ReactionHeart, MR.strings.sx_reaction_heart),
  ROCKET(MREmojiChar.Launch, SimpleGoIcons.ReactionRocket, MR.strings.sx_reaction_rocket),
  CHECK(MREmojiChar.Check, SimpleGoIcons.ReactionCheck, MR.strings.sx_reaction_check);

  val reaction: MsgReaction get() = MsgReaction.Emoji(emoji)

  companion object {
    fun of(r: MsgReaction): SimpleGoReaction? = (r as? MsgReaction.Emoji)?.emoji?.let { e -> entries.firstOrNull { it.emoji == e } }
  }
}

/**
 * The CSS timing function `ease`, used by the artboard for opacity.
 */
private val CssEase = CubicBezierEasing(.25f, .1f, .25f, 1f)

// Header

/**
 * The header of the artboard: back chevron, the contact's initial, name, the line "Encrypted"
 * with "over Tor" only while the chat runs over Tor, and the info icon. The vault has no line and
 * shows the search instead of the info (it has no contact info).
 */
@Composable
fun SimpleGoChatHeader(chatInfo: ChatInfo, back: () -> Unit, info: () -> Unit, search: () -> Unit) {
  Column(
    Modifier
      .fillMaxWidth()
      .background(SimpleGo.Background.copy(alpha = 0.92f))
  ) {
    // Solid under the status bar: no message shows through there (B15, section 4.4)
    Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(SimpleGo.Background))
    Row(
      Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      SimpleGoHeaderButton(stringResource(MR.strings.sx_settings_back), back) {
        SimpleGoIconView(SimpleGoIcons.BackChevron, 20.dp, SimpleGo.Gold)
      }
      Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        SimpleGoHeaderAvatar(chatInfo)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            if (chatInfo is ChatInfo.Local) stringResource(MR.strings.sx_vault) else chatInfo.chatViewName,
            style = simpleGoTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 16f),
            maxLines = 1, overflow = TextOverflow.Ellipsis
          )
          if (chatInfo is ChatInfo.Direct) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              SimpleGoIconView(SimpleGoIcons.LockSmall, 12.dp, SimpleGo.Gold)
              Text(
                stringResource(if (simpleGoOverTor()) MR.strings.sx_chat_status_encrypted_tor else MR.strings.sx_chat_status_encrypted),
                style = simpleGoTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f),
                maxLines = 1, overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
      }
      if (chatInfo is ChatInfo.Local) {
        SimpleGoHeaderButton(stringResource(MR.strings.search_verb), search) {
          SimpleGoIconView(SimpleGoDesignIcons.Search, 22.dp, SimpleGo.Gold)
        }
      } else {
        SimpleGoHeaderButton(stringResource(MR.strings.sx_chat_contact_info), info) {
          SimpleGoIconView(SimpleGoIcons.Info, 22.dp, SimpleGo.Gold)
        }
      }
    }
    // A straight 1 dp divider, as the artboard's border-bottom
    Box(Modifier.fillMaxWidth().height(1.dp).background(SimpleGo.Hairline))
  }
}

/** The avatar of the header: the contact's picture, or the initial in gold on the dark disc, in any theme. */
@Composable
private fun SimpleGoHeaderAvatar(chatInfo: ChatInfo) {
  val image = chatInfo.image
  if (chatInfo !is ChatInfo.Local && image != null) {
    ProfileImage(size = 36.dp, image = image)
    return
  }
  Box(Modifier.size(36.dp).clip(CircleShape).background(SimpleGo.DiscTop), contentAlignment = Alignment.Center) {
    if (chatInfo is ChatInfo.Local) {
      SimpleGoIconView(SimpleGoDesignIcons.Vault, 22.dp, SimpleGo.Gold)
    } else {
      Text(simpleGoInitials(chatInfo.chatViewName), style = simpleGoTextStyle(15f, SimpleGo.Gold, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center))
    }
  }
}

@Composable
private fun SimpleGoHeaderButton(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
  Box(
    Modifier
      .size(44.dp)
      .clip(CircleShape)
      .clickable(onClick = onClick, role = Role.Button)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center
  ) { icon() }
}

/**
 * The chat runs over Tor: the stored network mode is tor_required, and the Tor check of the
 * security centre passed in this unlock, or no check ran yet.
 */
@Composable
private fun simpleGoOverTor(): Boolean {
  val torOnly = remember { SimpleGoSettingsHooks.torOnly() }
  val tor = SimpleGoSecurityCentre.results.value[SecurityCheck.TOR]
  return torOnly && (tor == null || tor.passed)
}

// Date chip

/** The date chip of the artboard: "Today", "Yesterday" or upstream's date. */
@Composable
fun SimpleGoDateChip(date: Instant, modifier: Modifier = Modifier) {
  val tz = TimeZone.currentSystemDefault()
  val day = date.toLocalDateTime(tz).date
  val today = Clock.System.now().toLocalDateTime(tz).date
  val text = when (day) {
    today -> stringResource(MR.strings.sx_chat_today)
    today.minus(1, DateTimeUnit.DAY) -> stringResource(MR.strings.sx_chat_yesterday)
    else -> getTimestampDateText(date)
  }
  Text(
    text,
    modifier
      .clip(RoundedCornerShape(50))
      .background(SimpleGo.Surface)
      .padding(horizontal = 12.dp, vertical = 4.dp),
    style = simpleGoTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, align = TextAlign.Center),
    maxLines = 1
  )
}

// Messages

/**
 * A message that arrived while the conversation is open enters as in the artboard: from 28 dp
 * lower at 94 %, with the spring "msg", and fades in over 200 ms. It plays once.
 */
@Composable
fun Modifier.simpleGoEnter(item: ChatItem): Modifier {
  val enter = remember(item.id) { SimpleGoConversation.shouldEnter(item) }
  if (!enter) return this
  val progress = remember(item.id) { Animatable(0f) }
  val alpha = remember(item.id) { Animatable(0f) }
  LaunchedEffect(item.id) {
    coroutineScope {
      launch { alpha.animateTo(1f, tween(200, easing = CssEase)) }
      progress.animateTo(1f, SimpleGo.msg())
    }
  }
  val sent = item.chatDir.sent
  return graphicsLayer {
    val p = progress.value
    transformOrigin = TransformOrigin(if (sent) 1f else 0f, 1f)
    translationY = (1f - p) * 28.dp.toPx()
    val s = 0.94f + 0.06f * p
    scaleX = s
    scaleY = s
    this.alpha = alpha.value
  }
}

/** Every other message dims to 30 % while the picker is open. */
@Composable
fun Modifier.simpleGoPickerDim(item: ChatItem): Modifier {
  val picked = SimpleGoConversation.picker.value
  val target = if (picked != null && picked.id != item.id) 0.3f else 1f
  val alpha by animateFloatAsState(target, tween(200, easing = CssEase))
  return graphicsLayer { this.alpha = alpha }
}

/**
 * The reaction pills under a bubble: the icon and who reacted ("You", the contact's name, or
 * "Anna · You" when both chose the same). A pill that appears while the message is shown pops once.
 */
@Composable
fun SimpleGoReactionPills(cInfo: ChatInfo, cItem: ChatItem, onClick: (CIReactionCount) -> Unit) {
  val you = stringResource(MR.strings.sx_chat_you)
  val contactName = (cInfo as? ChatInfo.Direct)?.chatViewName
  fun who(r: CIReactionCount): String = when {
    contactName == null -> if (r.totalReacted > 1) "${r.totalReacted}" else if (r.userReacted) you else ""
    r.userReacted && r.totalReacted > 1 -> "$contactName · $you"
    r.userReacted -> you
    else -> contactName
  }
  // The reactions this message showed: the ones of its first composition and every one since.
  // A reaction that is not among them is new and pops once; one that went away may pop again.
  val seen = remember(cItem.id) { HashSet(cItem.reactions.map { it.reaction.text }) }
  val current = cItem.reactions.map { it.reaction.text }
  SideEffect { seen.retainAll(current.toSet()) }
  Row(
    Modifier
      .offset(y = (-6).dp)
      .padding(horizontal = 10.dp)
      .padding(bottom = 2.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    cItem.reactions.forEach { r ->
      key(r.reaction.text) {
        val fresh = remember { seen.add(r.reaction.text) }
        SimpleGoReactionPill(r, who(r), fresh) { onClick(r) }
      }
    }
  }
}

@Composable
private fun SimpleGoReactionPill(r: CIReactionCount, who: String, fresh: Boolean, onClick: () -> Unit) {
  // sg-pop runs once, when the pill is created as a new one
  val pop = remember { Animatable(if (fresh) 0f else 1f) }
  LaunchedEffect(Unit) {
    if (pop.value < 1f) pop.animateTo(1f, tween(520, easing = LinearEasing))
  }
  val sg = SimpleGoReaction.of(r.reaction)
  Row(
    Modifier
      .graphicsLayer {
        // sg-pop: 0 % scale .2 and transparent, 60 % scale 1.18 and opaque, 100 % scale 1
        val p = pop.value
        val ease = PillEase
        if (p < 0.6f) {
          val q = ease.transform(p / 0.6f)
          val s = 0.2f + (1.18f - 0.2f) * q
          scaleX = s; scaleY = s; alpha = q.coerceIn(0f, 1f)
        } else {
          val q = ease.transform((p - 0.6f) / 0.4f)
          val s = 1.18f + (1f - 1.18f) * q
          scaleX = s; scaleY = s; alpha = 1f
        }
      }
      .clip(RoundedCornerShape(50))
      .background(SimpleGo.Surface)
      .border(2.dp, SimpleGo.RouteLine, RoundedCornerShape(50))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    if (sg != null) {
      SimpleGoIconView(sg.icon, 14.dp, SimpleGo.Gold)
    } else {
      Text(r.reaction.text, style = simpleGoTextStyle(11f, SimpleGo.Gold))
    }
    if (who.isNotEmpty()) {
      Text(who, style = simpleGoTextStyle(11f, SimpleGo.SecondaryStrong), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

private val PillEase = CubicBezierEasing(.2f, .9f, .3f, 1.2f)

// Reaction picker

/**
 * The reaction picker of the artboard: the dimmed screen and the capsule with the eight reactions
 * above the composer; the icons pop in one after the other. A tap sets the reaction (the own one
 * again removes it), a tap outside or Back closes it.
 */
@Composable
fun SimpleGoReactionPicker(cInfo: ChatInfo, setReaction: (ChatInfo, ChatItem, Boolean, MsgReaction) -> Unit) {
  val item = SimpleGoConversation.picker.value
  // The last item stays while the capsule closes
  val last = remember { mutableStateOf<ChatItem?>(null) }
  SideEffect { if (item != null) last.value = item }
  val open = item != null
  val dim by animateFloatAsState(if (open) 1f else 0f, tween(220, easing = CssEase))
  val lift by animateFloatAsState(if (open) 1f else 0f, SimpleGo.msg())
  val opacity by animateFloatAsState(if (open) 1f else 0f, tween(180, easing = CssEase))
  if (open) BackHandler { SimpleGoConversation.picker.value = null }
  if (dim == 0f && !open) return
  val close = { SimpleGoConversation.picker.value = null }
  val cancelLabel = stringResource(MR.strings.sx_chat_reaction_cancel)
  Box(Modifier.fillMaxSize()) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { alpha = dim }
        .background(Color(0xFF050506).copy(alpha = 0.55f))
        .then(if (open) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close) else Modifier)
        .semantics { contentDescription = cancelLabel }
    )
    val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { SimpleGoConversation.composerTopPx.value.toDp() } + 16.dp
    val target = item ?: last.value ?: return@Box
    val mine = target.reactions.filter { it.userReacted }.map { it.reaction.text }.toSet()
    val toolbarLabel = stringResource(MR.strings.sx_chat_reaction_choose)
    Row(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(start = 16.dp, end = 16.dp, bottom = bottom)
        .fillMaxWidth()
        .height(58.dp)
        .graphicsLayer {
          translationY = (1f - lift) * 24.dp.toPx()
          val s = 0.92f + 0.08f * lift
          scaleX = s; scaleY = s
          alpha = opacity
        }
        // The design's box-shadow 0 12px 32px rgba(0, 0, 0, .5) as an elevation
        .shadow(12.dp, RoundedCornerShape(29.dp), ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
        .clip(RoundedCornerShape(29.dp))
        .background(SimpleGo.Surface)
        .border(2.dp, SimpleGo.RouteLine, RoundedCornerShape(29.dp))
        .semantics { contentDescription = toolbarLabel }
        .padding(horizontal = 6.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      SimpleGoReaction.entries.forEachIndexed { i, r ->
        SimpleGoPickerButton(r, i, open, mine.contains(r.reaction.text)) {
          if (!open) return@SimpleGoPickerButton
          close()
          setReaction(cInfo, target, !mine.contains(r.reaction.text), r.reaction)
        }
      }
    }
    // Upstream's actions of the message, above the capsule, until the designed action list replaces them
    val actions = SimpleGoConversation.pickerActions.value
    if (open && actions != null) {
      Column(
        Modifier
          .align(Alignment.BottomCenter)
          .padding(start = 16.dp, end = 16.dp, bottom = bottom + 58.dp + 12.dp)
          .widthIn(min = 250.dp)
          .graphicsLayer { alpha = opacity }
          .clip(RoundedCornerShape(20.dp))
          .background(SimpleGo.Surface)
          .padding(vertical = 4.dp)
      ) {
        actions()
      }
    }
  }
}

@Composable
private fun SimpleGoPickerButton(r: SimpleGoReaction, index: Int, open: Boolean, own: Boolean, onClick: () -> Unit) {
  val scale = remember { Animatable(0.4f) }
  val alpha = remember { Animatable(0f) }
  LaunchedEffect(open) {
    if (open) {
      coroutineScope {
        launch { alpha.animateTo(1f, tween(160, delayMillis = index * 30, easing = CssEase)) }
        delay(index * 30L)
        scale.animateTo(1f, SimpleGo.press())
      }
    } else {
      coroutineScope {
        launch { alpha.animateTo(0f, tween(120, easing = CssEase)) }
        scale.animateTo(0.4f, tween(120, easing = CssEase))
      }
    }
  }
  val label = stringResource(r.label)
  Box(
    Modifier
      .size(38.dp)
      .graphicsLayer { scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value }
      .clip(CircleShape)
      // The own reaction is marked by the disc colour behind it
      .background(if (own) SimpleGo.DiscTop else Color.Transparent)
      .clickable(onClick = onClick, role = Role.Button)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center
  ) {
    SimpleGoIconView(r.icon, 24.dp, SimpleGo.Gold)
  }
}

// Composer and tray

/** The composer of the artboard around upstream's field and buttons: the plus button and the field. */
@Composable
fun SimpleGoComposerRow(attachmentEnabled: Boolean, field: @Composable () -> Unit) {
  val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val bottomGap = (24.dp - navBottom).coerceAtLeast(8.dp)
  Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomGap)) {
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .simpleGoComposerTop()
        .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 26.dp, bottomEnd = 26.dp))
        .background(SimpleGo.Surface)
        .padding(horizontal = 6.dp),
      verticalAlignment = Alignment.Bottom
    ) {
      Box(Modifier.padding(vertical = 6.dp)) {
        SimpleGoPlusButton(attachmentEnabled)
      }
      Spacer(Modifier.width(6.dp))
      Box(Modifier.weight(1f)) { field() }
    }
  }
}

private fun Modifier.simpleGoComposerTop(): Modifier =
  onGloballyPositioned { c ->
    val rootHeight = c.findRootCoordinates().size.height
    SimpleGoConversation.composerTopPx.value = (rootHeight - c.positionInRoot().y).roundToInt()
  }

@Composable
private fun SimpleGoPlusButton(enabled: Boolean) {
  val open = SimpleGoConversation.trayOpen.value
  val rotation by animateFloatAsState(if (open) 45f else 0f, SimpleGo.stage())
  val label = stringResource(if (open) MR.strings.sx_chat_attach_close else MR.strings.sx_chat_attach_open)
  val view = LocalMultiplatformView()
  Box(
    Modifier
      .size(40.dp)
      .clip(CircleShape)
      .background(SimpleGo.DiscTop)
      .clickable(enabled = enabled || open, role = Role.Button) {
        // The keyboard gives way to the tray
        if (!open) hideKeyboard(view)
        SimpleGoConversation.trayOpen.value = !open
      }
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center
  ) {
    SimpleGoIconView(SimpleGoIcons.Plus, 18.dp, if (enabled || open) SimpleGo.Gold else SimpleGo.Gold.copy(alpha = 0.45f), Modifier.graphicsLayer { rotationZ = rotation })
  }
}

/** The send button of the artboard: gold with text, dark gold without; it gives way when pressed. */
@Composable
fun SimpleGoSendButton(enabled: Boolean, arrow: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?, otherIcon: @Composable (Color) -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed) 0.88f else 1f, SimpleGo.press())
  val background by androidx.compose.animation.animateColorAsState(if (enabled) SimpleGo.Gold else SimpleGo.DiscTop, tween(200, easing = CssEase))
  val fg = if (enabled) SimpleGo.OnGold else SimpleGo.Gold.copy(alpha = 0.45f)
  val label = stringResource(MR.strings.send_verb)
  Box(
    Modifier
      .size(40.dp)
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .clip(CircleShape)
      .background(background)
      .combinedClickable(enabled = enabled, role = Role.Button, interactionSource = interaction, indication = null, onLongClick = onLongClick, onClick = onClick)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center
  ) {
    if (arrow) SimpleGoIconView(SimpleGoIcons.SendArrow, 18.dp, fg) else otherIcon(fg)
  }
}

private class TrayTile(val icon: SimpleGoIcon, val label: StringResource, val option: AttachmentOption)

/**
 * The attachment tray of the artboard. It rises behind the composer with the spring "stage"; its
 * tiles rise one after the other with the spring "item". Each tile starts upstream's action. The
 * tile "Voice" comes with the designed recording state (Sascha, 2026-11-25); until then the
 * recording stays upstream's button in the composer, and the tray has three tiles.
 */
@Composable
fun BoxScope.SimpleGoTray(attachmentOption: MutableState<AttachmentOption?>) {
  val open = SimpleGoConversation.trayOpen.value
  val progress by animateFloatAsState(if (open) 1f else 0f, SimpleGo.stage())
  if (open) BackHandler { SimpleGoConversation.trayOpen.value = false }
  // The field takes the focus: the tray closes, as the artboard's onFocus
  val imeOpen = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
  LaunchedEffect(imeOpen) { if (imeOpen) SimpleGoConversation.trayOpen.value = false }
  if (progress == 0f && !open) return
  val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { SimpleGoConversation.composerTopPx.value.toDp() } - 26.dp
  val tiles = remember {
    listOf(
      TrayTile(SimpleGoIcons.Gallery, MR.strings.sx_chat_tray_gallery, AttachmentOption.GalleryMedia),
      TrayTile(SimpleGoIcons.Camera, MR.strings.sx_chat_tray_camera, AttachmentOption.CameraPhoto),
      TrayTile(SimpleGoIcons.File, MR.strings.sx_chat_tray_file, AttachmentOption.File),
    )
  }
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(start = 16.dp, end = 16.dp, bottom = bottom.coerceAtLeast(0.dp))
      .fillMaxWidth()
      .height(168.dp)
      .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
  ) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { translationY = (1f - progress) * size.height }
        .clip(RoundedCornerShape(24.dp, 24.dp, 20.dp, 20.dp))
        .background(SimpleGo.Sheet)
        .border(2.dp, SimpleGo.DiscTop, RoundedCornerShape(24.dp, 24.dp, 20.dp, 20.dp))
        .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 42.dp)
    ) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEachIndexed { i, tile ->
          SimpleGoTrayTile(tile, i, open, Modifier.weight(1f)) {
            SimpleGoConversation.trayOpen.value = false
            attachmentOption.value = tile.option
          }
        }
      }
    }
  }
}

@Composable
private fun SimpleGoTrayTile(tile: TrayTile, index: Int, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
  val rise = remember { Animatable(0f) }
  val alpha = remember { Animatable(0f) }
  LaunchedEffect(open) {
    val delay = 60 + index * 30
    if (open) {
      coroutineScope {
        launch { alpha.animateTo(1f, tween(240, delayMillis = delay, easing = CssEase)) }
        delay(delay.toLong())
        rise.animateTo(1f, SimpleGo.item())
      }
    } else {
      coroutineScope {
        launch { alpha.animateTo(0f, tween(140, easing = CssEase)) }
        rise.animateTo(0f, tween(140, easing = CssEase))
      }
    }
  }
  Column(
    modifier
      .height(96.dp)
      .graphicsLayer { translationY = (1f - rise.value) * 16.dp.toPx(); this.alpha = alpha.value }
      .clip(RoundedCornerShape(14.dp))
      .background(SimpleGo.Surface)
      .clickable(enabled = open, onClick = onClick, role = Role.Button)
      .padding(top = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Leuchtring(tile.icon, 42.dp, iconSize = 20.dp)
    Text(stringResource(tile.label), style = simpleGoTextStyle(13f, Color(0xFFEDEDEF), FontWeight.Medium, align = TextAlign.Center), maxLines = 1)
  }
}

/** The lift of the messages while the tray is open: 128 dp, with the spring of the tray. */
@Composable
fun simpleGoTrayLift(): State<Float> {
  val open = SimpleGoConversation.trayOpen.value
  return animateFloatAsState(if (open) 1f else 0f, SimpleGo.stage())
}

val SimpleGoTrayLiftDistance: Dp = 128.dp
