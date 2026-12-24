package chat.simplex.common.views.usersettings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import chat.simplex.common.views.chat.ItemSeparation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.settings.SgTextSizeSetting
import chat.simplex.common.simplego.text.SgText
import chat.simplex.common.simplego.text.SgTextStep
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chat.ComposeState
import chat.simplex.common.views.chat.item.LocalBubbleLayout
import chat.simplex.common.views.chat.LocalSimpleGoChat
import chat.simplex.common.views.chat.SimpleGoChatTheme
import chat.simplex.common.views.chat.item.ChatItemView
import chat.simplex.common.views.chat.item.LocalTerminalLayout
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** The sizes of "Aa" in the four fields. */
private val AA_SIZES = mapOf(SgTextStep.SMALL to 17f, SgTextStep.NORMAL to 21f, SgTextStep.LARGE to 26f, SgTextStep.EXTRA_LARGE to 31f)

/** The box in which every "Aa" stands, and where its base line is. */
private val AA_BOX = 34.dp
private val AA_BASELINE = 27.dp
private const val NAME_SIZE = 14f
private const val NAME_LEAST = 9f

internal fun textStepKey(step: SgTextStep): StringResource = when (step) {
  SgTextStep.SMALL -> MR.strings.sx_text_small
  SgTextStep.NORMAL -> MR.strings.sx_text_normal
  SgTextStep.LARGE -> MR.strings.sx_text_large
  SgTextStep.EXTRA_LARGE -> MR.strings.sx_text_extra_large
}

@Composable
internal fun textStepName(step: SgTextStep): String = stringResource(textStepKey(step))

/**
 * Settings > Appearance > Text size (B36, after the drawing of the Desktop): four fields side by side, which keep
 * their size in every step, the sentence and a received message as the conversation shows it, which follows the
 * step at once. The marked field is the step in force: the chosen one, or the one of Android's font size while
 * nothing is chosen.
 */
@Composable
internal fun TextSizePage(bottomInset: Dp, back: () -> Unit) {
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_text_size), back = back) {
    TextSizeFields(SgText.step.value) { SgTextSizeSetting.choose(it) }
    Text(
      stringResource(MR.strings.sx_text_size_note),
      Modifier.fillMaxWidth().padding(horizontal = 14.dp),
      style = simpleGoTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f, align = TextAlign.Center)
    )
    SgSampleMessage()
  }
}

/** The card with the four fields. Their texts do not follow the step: the font scale is 1 in here. */
@Composable
internal fun TextSizeFields(marked: SgTextStep, choose: (SgTextStep) -> Unit) {
  val density = LocalDensity.current
  CompositionLocalProvider(LocalDensity provides remember(density.density) { Density(density.density, 1f) }) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val names = SgTextStep.entries.map { textStepName(it) }
      // The room of one name: a quarter of the card without its padding and gaps, without the field's own padding
      val room = (maxWidth - 4.dp * 2 - 4.dp * 3) / 4 - 4.dp * 2
      val nameSize = textStepNameSize(names, room)
      Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SimpleGo.Surface).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        SgTextStep.entries.forEachIndexed { i, step ->
          val on = step == marked
          Column(
            Modifier
              .weight(1f)
              .height(92.dp)
              // Lifted and gold, as the chosen tile of the Dock: a gold shadow under it
              .then(if (on) Modifier.shadow(10.dp, RoundedCornerShape(11.dp), ambientColor = SimpleGo.Gold, spotColor = SimpleGo.Gold) else Modifier)
              .clip(RoundedCornerShape(11.dp))
              .then(if (on) Modifier.background(Brush.verticalGradient(listOf(SimpleGo.GoldTop, SimpleGo.GoldLow))) else Modifier)
              .selectable(selected = on, role = Role.RadioButton) { choose(step) }
              .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
          ) {
            Box(Modifier.height(AA_BOX), contentAlignment = Alignment.TopCenter) {
              // Read by its name only
              Text(
                "Aa",
                Modifier.clearAndSetSemantics { }.layout { measurable, constraints ->
                  val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                  val baseline = placeable[FirstBaseline]
                  layout(placeable.width, AA_BOX.roundToPx()) { placeable.place(0, AA_BASELINE.roundToPx() - baseline) }
                },
                style = simpleGoTextStyle(AA_SIZES.getValue(step), if (on) SimpleGo.OnGoldGlyph else SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk),
                maxLines = 1
              )
            }
            Text(
              names[i],
              style = simpleGoTextStyle(nameSize, if (on) SimpleGo.OnGoldGlyph else SimpleGo.Secondary, FontWeight.Medium, align = TextAlign.Center),
              maxLines = 1
            )
          }
        }
      }
    }
  }
}

/** The one size of all four names: 14, or the largest below it at which every one stands in one line of [room]. */
@Composable
internal fun textStepNameSize(names: List<String>, room: Dp): Float {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(names, room, density) {
    val width = with(density) { room.toPx() }
    var size = NAME_SIZE
    while (size > NAME_LEAST && names.any { measurer.measure(it, simpleGoTextStyle(size, Color.White, FontWeight.Medium), softWrap = false).size.width > width }) size -= 0.5f
    size
  }
}

/**
 * A received message in the look of our conversation, "See you tomorrow at ten." from Anna at 09:13: the bubble
 * of the conversation itself, with its theme. It cannot be touched and is read as one sentence.
 */
@Composable
internal fun SgSampleMessage() {
  val name = "Anna"
  val text = stringResource(MR.strings.sx_text_sample)
  val time = remember { LocalDateTime(2026, 1, 15, 9, 13).toInstant(TimeZone.currentSystemDefault()) }
  val item = remember(text) { ChatItem.getSampleData(1, CIDirection.DirectRcv(), time, text) }
  val chat = remember { Chat.sampleData }
  val user = chatModel.currentUser.value
  val terminal = chat.chatInfo.activeChatLayout(user) == ChatLayoutMode.Terminal
  val description = "$name: $text, 09:13"
  Column(
    Modifier
      .fillMaxWidth()
      // Nothing of the bubble reacts: a tap on it is swallowed before it
      .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } }
      .clearAndSetSemantics { contentDescription = description }
  ) {
    Text(name, Modifier.padding(start = 14.dp, bottom = 2.dp), style = simpleGoTextStyle(13f, SimpleGo.Gold, FontWeight.SemiBold))
    CompositionLocalProvider(
      LocalSimpleGoChat provides true,
      LocalTerminalLayout provides terminal,
      LocalBubbleLayout provides !terminal,
    ) {
      SimpleXThemeOverride(SimpleGoChatTheme) {
        ChatItemView(
          chatsCtx = remember { ChatModel.ChatsContext(secondaryContextFilter = null) },
          rhId = null,
          chat = chat,
          cItem = item,
          useLinkPreviews = false,
          linkMode = SimplexLinkMode.DESCRIPTION,
          composeState = remember { mutableStateOf(ComposeState(useLinkPreviews = false)) },
          revealed = remember { mutableStateOf(false) },
          highlighted = remember { mutableStateOf(false) },
          hoveredItemId = remember { mutableStateOf(null) },
          range = remember { mutableStateOf(0..1) },
          selectedChatItems = remember { mutableStateOf(setOf()) },
          searchIsNotBlank = remember { mutableStateOf(false) },
          selectChatItem = {},
          deleteMessage = { _, _ -> },
          deleteMessages = {},
          archiveReports = { _, _ -> },
          receiveFile = {},
          cancelFile = {},
          joinGroup = { _, _ -> },
          scrollToItem = {},
          scrollToItemId = remember { mutableStateOf(null) },
          scrollToQuotedItemFromItem = {},
          acceptFeature = { _, _, _ -> },
          openDirectChat = {},
          forwardItem = { _, _ -> },
          updateContactStats = {},
          updateMemberStats = { _, _ -> },
          syncContactConnection = {},
          syncMemberConnection = { _, _ -> },
          findModelChat = { null },
          findModelMember = { null },
          setReaction = { _, _, _, _ -> },
          showItemDetails = { _, _ -> },
          reveal = {},
          showMemberInfo = { _, _ -> },
          showChatInfo = {},
          showViaProxy = false,
          showTimestamp = true,
          preview = true,
          itemSeparation = ItemSeparation(timestamp = true, largeGap = true, date = null),
        )
      }
    }
  }
}
