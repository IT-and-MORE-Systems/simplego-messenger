package chat.simplex.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import chat.simplex.common.model.GroupInfo
import chat.simplex.common.model.GroupSummary
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord
import chat.simplex.common.simplego.dock.DockPackages
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.favourites.FavTarget
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.text.SgText
import chat.simplex.common.simplego.text.SgTextStep
import chat.simplex.common.simplego.ui.*
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.SimpleGoDesignIcons
import chat.simplex.common.ui.theme.SimpleGoIcon
import chat.simplex.common.ui.theme.simpleGoTextStyle
import chat.simplex.common.views.chatlist.*
import chat.simplex.common.views.usersettings.PageColumn
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import chat.simplex.common.model.Chat
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ConnStatus
import chat.simplex.common.model.Connection
import chat.simplex.common.model.Contact
import chat.simplex.common.simplego.fold.SgAsk
import chat.simplex.common.simplego.fold.SgFold
import chat.simplex.common.simplego.fold.SgFoldAct
import chat.simplex.common.simplego.fold.sgFoldLines
import chat.simplex.common.simplego.text.SgRowLayout
import chat.simplex.common.simplego.text.SgTextSize
import chat.simplex.res.*
import kotlinx.coroutines.CoroutineDispatcher
import org.jetbrains.skia.Image
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The way through the app as it is drawn, measured in pixels at the width of a phone (B35b): 1 u is 2.25 px, 480 u
 * the width. With the environment variable SIMPLEGO_RENDER_DIR every picture is also written there.
 */
@OptIn(InternalComposeUiApi::class)
class WayThroughTheAppRenderTest {
  /** A scene that blocks fails here, with the place it waits at, instead of holding the whole run. */
  @get:Rule
  val limit: Timeout = Timeout.seconds(60)

  private val out = System.getenv("SIMPLEGO_RENDER_DIR")
  /** The red of the last line of an open contact. */
  private val DeleteRed = Color(0xFFC98A82)
  private val u = 1.dp
  private val px = 2.25f

  @BeforeTest
  fun setUp() {
    SgDock.enabled = true
    SgDock.appEnabled = { true }
    SgDock.assignment.value = DockPackages.default
    SgDock.registerHints()
    SgDock.registerMute()
    SgDock.registerLocks({ true }, {}, {}, {})
    SgApps.load(SgAppsRecord())
  }

  @AfterTest
  fun tearDown() {
    SgMenus.open.value = null
    SgWarnings.open.value = null
    SgText.step.value = SgTextStep.NORMAL
    SgDock.enabled = false
    SgDock.handlers.clear()
    SgDock.appEnabled = { false }
    SgApps.reset()
  }

  /**
   * Runs everything of a scene on the test's thread, between the frames. An unconfined scene would go on in the
   * timer's thread after a delay, and the two block each other for ever.
   */
  private class BetweenFrames : CoroutineDispatcher() {
    private val queue = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
      queue.add(block)
    }

    fun run() {
      while (true) (queue.poll() ?: return).run()
    }
  }

  private fun scene(height: Int, content: @Composable BoxScope.() -> Unit, act: (ImageComposeScene, (Int) -> Image) -> Unit) {
    val between = BetweenFrames()
    ImageComposeScene(width = 1080, height = height, density = Density(px), coroutineContext = between) {
      Box(Modifier.fillMaxSize().background(SimpleGo.Background), content = content)
    }.use { scene ->
      var t = 0L
      act(scene) { n -> (0 until n).map { between.run(); t += 16_666_667L; scene.render(t).also { between.run() } }.last() }
    }
  }

  private fun save(name: String, image: Image) {
    if (out != null) File(out, "$name.png").writeBytes(image.encodeToData()!!.bytes)
  }

  /** The box of the pixels of [image] that look like [color], within the given box in u. */
  private fun find(image: Image, color: Color, left: Float, top: Float, right: Float, bottom: Float, tolerance: Float = 0.06f): FloatArray? {
    val map = image.toComposeImageBitmap().toPixelMap()
    var box: FloatArray? = null
    for (y in (top * px).toInt() until minOf(map.height, (bottom * px).toInt())) for (x in (left * px).toInt() until minOf(map.width, (right * px).toInt())) {
      val c = map[x, y]
      if (abs(c.red - color.red) > tolerance || abs(c.green - color.green) > tolerance || abs(c.blue - color.blue) > tolerance) continue
      val b = box ?: floatArrayOf(x.toFloat(), y.toFloat(), x + 1f, y + 1f).also { box = it }
      b[0] = minOf(b[0], x.toFloat())
      b[1] = minOf(b[1], y.toFloat())
      b[2] = maxOf(b[2], x + 1f)
      b[3] = maxOf(b[3], y + 1f)
    }
    return box
  }

  private fun near(expected: Float, actual: Float, what: String, by: Float = 1f) = assertTrue(abs(expected - actual) <= by, "$what: $expected px, was $actual px")

  @Test
  fun theHeaderStandsOnItsAxisAtEveryStep() {
    for (step in SgTextStep.entries) {
      SgText.step.value = step
      scene(300, {
        SimpleGoHeaderBar(SgPlace(), remember { SectionRowState() }, 0.dp, u, {}, {}, {}, {})
      }) { _, frames ->
        val image = frames(30)
        save("header-$step", image)
        val chevron = find(image, SimpleGo.Gold, 10f, 10f, 50f, 62f)!!
        near(30f * px, (chevron[0] + chevron[2]) / 2, "$step: the chevron's centre")
        val title = find(image, SimpleGo.Text, 44f, 10f, 200f, 62f)!!
        // The M of "Messages" starts 1 to 2 u after the edge of its text
        assertTrue(title[0] in 54f * px - 1f..57f * px, "$step: the title starts at ${title[0] / px} u")
      }
    }
  }

  @Test
  fun theDockKeepsItsAxisAtEveryStep() {
    for (step in SgTextStep.entries) {
      SgText.step.value = step
      val centres = mutableListOf<Float>()
      scene(600, {
        SimpleGoDock(boardOpen = false, showChevrons = true, bottomInset = 0.dp) {}
      }) { _, frames ->
        val image = frames(120)
        save("dock-$step", image)
        val go = find(image, SimpleGo.Text, 210f, 600 / px - 80f, 270f, 600 / px - 12f)
        if (go != null) centres += (go[1] + go[3]) / 2
      }
      for (c in centres) near(600f - 46f * px, c, "$step: GO's letters")
    }
  }

  private fun entry(key: String, danger: Boolean = false, run: () -> Unit = {}) =
    SgMenuEntry(key, SimpleGoDesignIcons.Settings, key, danger = danger, run = run)

  @Test
  fun theMenuStandsOnTheDockAndTheXClosesIt() {
    scene(1800, {
      SgMenuLayer(Modifier.fillMaxSize().padding(bottom = SIMPLEGO_DOCK_HEIGHT), u)
      SimpleGoDock(boardOpen = false, showChevrons = SgMenus.open.value == null, bottomInset = 0.dp, upperClose = if (SgMenus.open.value != null) ({ SgMenus.close() }) else null) {}
    }) { scene, frames ->
      frames(60)
      SgMenus.show(SgMenu({ "Vault" }) { listOf(entry("Settings"), entry("Info"), entry("Remove", danger = true)) })
      frames(2)
      Thread.sleep(50)
      save("menu-rising", frames(8))
      val open = frames(60)
      save("menu-open", open)
      val centre = Offset(540f, 1800f - 46f * px)
      val x = find(open, SimpleGo.CloseRed, 210f, 1800 / px - 80f, 270f, 1800 / px - 12f)!!
      near(centre.x, (x[0] + x[2]) / 2, "the X across")
      near(centre.y, (x[1] + x[3]) / 2, "the X down")
      scene.sendPointerEvent(PointerEventType.Press, centre, timeMillis = 1)
      frames(2)
      scene.sendPointerEvent(PointerEventType.Release, centre, timeMillis = 60)
      val closed = frames(60)
      save("menu-closed", closed)
      assertNull(SgMenus.open.value)
      assertNull(find(closed, SimpleGo.CloseRed, 210f, 1800 / px - 80f, 270f, 1800 / px - 12f), "GO is back")
    }
  }

  @Test
  fun anEntryRunsOnceAndClosesTheMenuUnlessItKeepsIt() {
    val ran = mutableListOf<String>()
    var tapped: SgMenuEntry? = null
    for (keeps in listOf(false, true)) {
      ran.clear()
      scene(1200, { SgMenuLayer(Modifier.fillMaxSize(), u) }) { scene, frames ->
        SgMenus.show(SgMenu({ "Order" }) { listOf(SgMenuEntry("one", SimpleGoDesignIcons.Lists, "One", keepsOpen = keeps) { ran += "one" }.also { tapped = it }) })
        val image = frames(60)
        save("menu-one-$keeps", image)
        val label = find(image, SimpleGo.Text, 60f, 1200 / px - 100f, 300f, 1200 / px)!!
        val at = Offset((label[0] + label[2]) / 2, (label[1] + label[3]) / 2)
        scene.sendPointerEvent(PointerEventType.Press, at, timeMillis = 1)
        frames(2)
        scene.sendPointerEvent(PointerEventType.Release, at, timeMillis = 60)
        frames(40)
      }
      assertEquals(listOf("one"), ran)
      assertEquals(keeps, SgMenus.open.value != null)
      assertEquals(keeps, tapped!!.keepsOpen)
      SgMenus.open.value = null
    }
  }

  @Test
  fun theAppsPageHoldsAtEveryStep() {
    for (step in SgTextStep.entries) {
      SgText.step.value = step
      scene(1900, { Box(Modifier.padding(top = 40.dp)) { SimpleGoAppsPage(false, u, {}, {}, {}, {}) } }) { _, frames ->
        save("apps-$step", frames(90))
      }
    }
  }

  @Test
  fun theGroupsHaveOneActionAtEveryStep() {
    for (step in SgTextStep.entries) {
      SgText.step.value = step
      var tapped = 0
      scene(200, { SimpleGoGroupsActions(u) { tapped++ } }) { scene, frames ->
        val image = frames(30)
        save("groups-actions-$step", image)
        val action = find(image, SimpleGo.Glint, 4f, 4f, 476f, 60f, tolerance = 0.12f)!!
        assertTrue(action[0] > 100f && action[2] < 980f, "$step: from ${action[0]} to ${action[2]}")
        near(30f * px, (action[1] + action[3]) / 2, "$step: the action's middle", 6f)
        val at = Offset(200f, 30f * px)
        scene.sendPointerEvent(PointerEventType.Press, at, timeMillis = 1)
        frames(2)
        scene.sendPointerEvent(PointerEventType.Release, at, timeMillis = 60)
        frames(5)
      }
      assertEquals(1, tapped)
    }
  }

  /** What the messenger's activity does to every text of a step (B35b). */
  private fun fontScale(step: SgTextStep) = when (step) {
    SgTextStep.SMALL -> 16f / 19f
    SgTextStep.NORMAL -> 1f
    SgTextStep.LARGE -> 22f / 19f
    SgTextStep.EXTRA_LARGE -> 25f / 19f
  }

  @Test
  fun theBackChevronAndTheTitleShareOneLineAtEveryStep() {
    for (step in SgTextStep.entries) {
      scene(400, {
        CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) { PageColumn(0.dp, title = "HEH", back = {}) { } }
      }) { _, frames ->
        val image = frames(5)
        save("settings-header-$step", image)
        val chevron = find(image, SimpleGo.Gold, 10f, 30f, 60f, 110f, tolerance = 0.12f)!!
        val title = find(image, SimpleGo.Text, 100f, 30f, 380f, 110f)!!
        near((chevron[1] + chevron[3]) / 2, (title[1] + title[3]) / 2, "$step: the title's middle", 2f)
      }
    }
  }

  @Test
  fun whatStandsAboveTheDockEndsAboveTheConnectionBar() {
    for (out in listOf(0f, 0.5f, 1f)) {
      scene(600, {
        Box(Modifier.fillMaxSize().simpleGoEndsAboveBar { out }.background(SimpleGo.Gold))
      }) { _, frames ->
        val box = find(frames(2), SimpleGo.Gold, 0f, 0f, 480f, 600f)!!
        near(600f - 36f * px * out, box[3], "$out: the lower end")
        near(0f, box[1], "$out: the upper end")
      }
    }
  }

  @Test
  fun theHintOfTheMenuKeepsItsLinesAtEveryStep() {
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) for (step in SgTextStep.entries) {
      val scan = MR.strings.sx_go_scan.localized(locale)
      val link = MR.strings.sx_go_link.localized(locale)
      val hints = listOf(String.format(MR.strings.sx_menu_hint.localized(locale), scan, link)) +
        listOf(MR.strings.sx_dock_standby, MR.strings.sx_dock_deactivated).map { String.format(MR.strings.sx_menu_hint_double.localized(locale), scan, link, it.localized(locale)) }
      for (hint in hints) {
        var layout: TextLayoutResult? = null
        scene(100, {
          // The narrowest phone: 360 dp less the margins of the board
          CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
            layout = rememberTextMeasurer().measure(hint, simpleGoTextStyle(12f, SimpleGo.Secondary, lineHeight = 1.5f, align = TextAlign.Center), constraints = Constraints(maxWidth = (320 * px).toInt()))
          }
        }) { _, frames -> frames(1) }
        val l = layout!!
        val lines = (0 until l.lineCount).map { hint.substring(l.getLineStart(it), l.getLineEnd(it)).trim() }
        assertEquals(hint.lines(), lines, "$locale, $step")
        for (line in lines) assertTrue(!line.endsWith("·") && !line.startsWith("·"), line)
        val widths = lines.indices.map { l.getLineRight(it) - l.getLineLeft(it) }
        assertTrue(widths.min() > 0.45f * widths.max(), "$locale, $step: $widths")
      }
    }
  }

  @Test
  fun theWarningFillsTheScreen() {
    scene(2400, {
      Box(Modifier.fillMaxSize().background(SimpleGo.Text))
      SgWarningLayer(u, 40.dp, 0.dp, "Back")
    }) { _, frames ->
      SgWarnings.open.value = SgWarning("Remove Vault?", "All files in the Vault are deleted. This cannot be undone.", "Remove") {}
      val image = frames(60)
      save("warning", image)
      val map = image.toComposeImageBitmap().toPixelMap()
      for ((x, y) in listOf(2 to 2, 1077 to 2, 2 to 2397, 1077 to 2397)) assertTrue(map[x, y].red < 0.2f, "covered at $x, $y")
    }
  }

  @Test
  fun theRowHasThreeTilesInTheMiddle() {
    assertEquals(listOf(SgSection.GROUPS, SgSection.VAULT, SgSection.APPS), SgPlace().tiles(SgApps::showsTile))
    scene(600, {
      val row = remember { SectionRowState() }
      val scope = rememberCoroutineScope()
      LaunchedEffect(Unit) { row.openRow(scope) }
      SimpleGoHeaderBar(SgPlace(), row, 0.dp, u, {}, {}, {}, {})
    }) { _, frames ->
      frames(20)
      Thread.sleep(200)
      val image = frames(90)
      save("row", image)
      val icons = find(image, SimpleGo.Gold, 4f, 74f, 476f, 170f, tolerance = 0.12f)!!
      assertTrue(abs(540f - (icons[0] + icons[2]) / 2) <= 6f, "the tiles stand in the middle, from ${icons[0]} to ${icons[2]}")
    }
  }

  // The favourites bar (B35c)

  private fun item(target: FavTarget, icon: SimpleGoIcon? = null, initials: String? = null, badge: String? = null, muted: Boolean = false) =
    FavItem(target, target.key, "Kind", icon, initials = initials, ring = initials != null, badge = badge, muted = muted)

  private val firstItems = listOf(
    item(FavTarget.Chats, SimpleGoDesignIcons.Messages),
    item(FavTarget.App(SgApps.VAULT), SimpleGoDesignIcons.Vault),
    item(FavTarget.Apps, SimpleGoDesignIcons.Apps),
  )

  @Composable
  private fun Bar(
    items: List<FavItem>,
    active: FavTarget? = null,
    modifier: Modifier = Modifier.fillMaxHeight(),
    open: (FavItem) -> Unit = {},
    menu: (FavItem) -> Unit = {},
    move: (Int, Int) -> Unit = { _, _ -> },
  ) = SimpleGoFavouritesBar(items, active, u, modifier, null, {}, open, menu, move, {})

  @Test
  fun theFavouritesStandOnTheAxisOfTheChevronAtEveryStep() {
    for (step in SgTextStep.entries) {
      SgText.step.value = step
      scene(900, {
        SimpleGoHeaderBar(SgPlace(), remember { SectionRowState() }, 0.dp, u, {}, {}, {}, {})
        Box(Modifier.padding(top = HeaderValues.HEIGHT.dp)) {
          CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
            Bar(firstItems + item(FavTarget.Contact(1), initials = "A", badge = "3") + item(FavTarget.Contact(2), initials = "B", badge = "99+", muted = true))
          }
        }
      }) { _, frames ->
        val image = frames(30)
        save("favourites-$step", image)
        val chevron = find(image, SimpleGo.Gold, 10f, 10f, 50f, 62f)!!
        val axis = (chevron[0] + chevron[2]) / 2
        val top = HeaderValues.HEIGHT + FavBarValues.PADDING
        for ((i, name) in listOf(1 to "Vault", 2 to "Apps")) {
          val y = top + i * FavBarValues.PITCH
          val icon = find(image, SimpleGo.Unit, 0f, y, 59f, y + FavBarValues.ENTRY_HEIGHT)!!
          near(axis, (icon[0] + icon[2]) / 2, "$step: $name across")
          near((y + FavBarValues.ENTRY_HEIGHT / 2) * px, (icon[1] + icon[3]) / 2, "$step: $name down", 2f)
          assertTrue(icon[2] - icon[0] <= FavBarValues.ICON * px + 1f, "$step: the icon does not grow")
        }
        val badge = find(image, SimpleGo.Gold, 30f, top + 3 * FavBarValues.PITCH, 60f, top + 3 * FavBarValues.PITCH + 20f)!!
        near(18f * px, badge[3] - badge[1], "$step: the badge's height", 1.5f)
        near(54f * px, badge[2], "$step: the badge's right end", 1.5f)
      }
    }
  }

  @Test
  fun theActiveFavouriteHasTheGoldLine() {
    scene(500, { Bar(firstItems, active = FavTarget.App(SgApps.VAULT)) }) { _, frames ->
      val image = frames(40)
      save("favourites-active", image)
      val y = FavBarValues.PADDING + FavBarValues.PITCH
      val line = find(image, SimpleGo.Gold, 0f, 0f, 12f, 200f)!!
      near((y + 17f) * px, line[1], "the line's top", 2f)
      near((y + 35f) * px, line[3], "the line's end", 2f)
      near(FavBarValues.ENTRY_LEFT * px, line[0], "the line's left")
      assertTrue(find(image, SimpleGo.Glint, 15f, y, 46f, y + 52f) != null, "the icon shines")
    }
  }

  @Test
  fun theListStartsBesideTheBarAndOverTheFullWidthWithoutIt() {
    for (on in listOf(true, false)) {
      scene(300, {
        SimpleGoBesideFavourites(on, u, Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().padding(start = u * LocalSimpleGoRowLeft.current, end = u * SimpleGoRowValues.MARGIN).background(SimpleGo.Gold))
        }
      }) { _, frames ->
        val row = find(frames(3), SimpleGo.Gold, 0f, 0f, 480f, 100f)!!
        near((if (on) 66f else 12f) * px, row[0], "bar $on: the rows' left edge")
        near(468f * px, row[2], "bar $on: the rows' right edge")
      }
    }
  }

  @Test
  fun overTheGroupsTheBarEndsAboveTheActions() {
    // Enough entries to reach the lower end
    val many = (1L..20L).map { item(FavTarget.Group(it), SimpleGoDesignIcons.Groups, initials = "G") }
    scene(1200, {
      Column(Modifier.fillMaxSize()) {
        SimpleGoBesideFavourites(true, u, Modifier.weight(1f)) { Box(Modifier.fillMaxSize()) }
        SimpleGoGroupsActions(u) { }
      }
      Bar(many, active = FavTarget.App(SgApps.GROUPS), modifier = Modifier.fillMaxHeight().padding(bottom = u * ACTIONS_ROW))
    }) { _, frames ->
      val image = frames(30)
      save("favourites-groups", image)
      val alone = arrayOfNulls<Image>(1)
      scene(1200, { Box(Modifier.fillMaxSize().padding(top = (1200 / px).dp - u * ACTIONS_ROW)) { SimpleGoGroupsActions(u) { } } }) { _, f -> alone[0] = f(30) }
      val with = image.toComposeImageBitmap().toPixelMap()
      val without = alone[0]!!.toComposeImageBitmap().toPixelMap()
      for (y in (1200 - 58 * px).toInt() until 1200 step 3) for (x in 0 until 1080 step 3) assertEquals(without[x, y], with[x, y], "the actions keep their full width at $x, $y")
    }
  }

  private fun ImageComposeScene.touch(type: PointerEventType, x: Float, y: Float, at: Long) =
    sendPointerEvent(type, Offset(x * px, y * px), timeMillis = at, type = PointerType.Touch)

  @Test
  fun aFavouriteOpensLiftsMovesAndScrolls() {
    val happened = mutableListOf<String>()
    val many = (1L..20L).map { item(FavTarget.Group(it), initials = "G") }
    val y0 = FavBarValues.PADDING + 26f
    fun run(name: String, act: (ImageComposeScene, (Int) -> Image) -> Unit): List<String> {
      happened.clear()
      scene(900, {
        Bar(many, open = { happened += "open ${it.target.key}" }, menu = { happened += "menu ${it.target.key}" }, move = { a, b -> happened += "move $a $b" })
      }) { scene, frames ->
        frames(5)
        act(scene, frames)
        save("favourites-$name", frames(20))
      }
      return happened.toList()
    }
    assertEquals(listOf("open group:2"), run("tap") { s, f ->
      s.touch(PointerEventType.Press, 30f, y0 + 56f, 1)
      f(3)
      s.touch(PointerEventType.Release, 30f, y0 + 56f, 80)
      f(3)
    })
    assertEquals(listOf("menu group:1"), run("menu") { s, f ->
      s.touch(PointerEventType.Press, 30f, y0, 1)
      f(2)
      Thread.sleep(600)
      f(10)
      s.touch(PointerEventType.Release, 30f, y0, 700)
      f(3)
    })
    assertEquals(listOf("move 0 2"), run("drag") { s, f ->
      s.touch(PointerEventType.Press, 30f, y0, 1)
      f(2)
      Thread.sleep(600)
      f(10)
      for (i in 1..14) {
        s.touch(PointerEventType.Move, 30f, y0 + i * 8f, 700L + i * 16)
        f(1)
      }
      save("favourites-dragging", f(20))
      s.touch(PointerEventType.Release, 30f, y0 + 112f, 1200)
      f(3)
    })
    assertEquals(emptyList(), run("scrolled") { s, f ->
      s.touch(PointerEventType.Press, 30f, 300f, 1)
      f(1)
      for (i in 1..14) {
        s.touch(PointerEventType.Move, 30f, 300f - i * 12f, 1L + i * 16)
        f(1)
      }
      s.touch(PointerEventType.Release, 30f, 132f, 300)
      f(3)
    })
    // Held at the lower end the bar scrolls along and takes the entry further than its window
    val far = run("far") { s, f ->
      s.touch(PointerEventType.Press, 30f, y0, 1)
      f(2)
      Thread.sleep(600)
      f(10)
      for (i in 1..14) {
        s.touch(PointerEventType.Move, 30f, y0 + i * 25f, 700L + i * 16)
        f(1)
      }
      f(180)
      s.touch(PointerEventType.Release, 30f, y0 + 350f, 5000)
      f(3)
    }
    assertEquals(1, far.size)
    assertTrue(far.single().removePrefix("move 0 ").toInt() >= 12, far.single())
  }

  @Test
  fun theLabelsOfTheMenuHaveOneSizeThatFitsThemAllAtEveryStep() {
    val keys = listOf(MR.strings.sx_start_one_time_link, MR.strings.sx_start_scan, MR.strings.sx_start_address, MR.strings.sx_start_archive, MR.strings.sx_start_lists, MR.strings.sx_start_settings)
    // The two phones, 411 dp wide, and the narrowest one of 360 dp
    for (screen in listOf(411, 360)) for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) for (step in SgTextStep.entries) {
      val labels = keys.map { it.localized(locale) }
      val width = ((screen - 40 - 24) / 3f - 12f).dp
      var size = 0f
      val fits = mutableListOf<Boolean>()
      scene(100, {
        CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
          size = menuLabelSize(labels, width)
          val measurer = rememberTextMeasurer()
          fits.clear()
          for (l in labels) for (word in l.split(' ')) fits += measurer.measure(word, simpleGoTextStyle(size, SimpleGo.Text, FontWeight.Medium), softWrap = false).size.width <= width.value * px
        }
      }) { _, frames -> frames(1) }
      println("menu labels: $screen dp, $locale, $step: $size")
      assertTrue(size > 8f && size <= 14f, "$screen, $locale, $step: $size")
      assertTrue(fits.all { it }, "$screen, $locale, $step: every word fits at $size")
    }
  }

  // A contact folds open by its arrow (B35e)

  private val longName = "Maximiliane Alexandra von Hohenlohe-Langenburg und Sachsen"

  private fun contact(name: String, connected: Boolean = true) = Contact.sampleData.copy(
    profile = Contact.sampleData.profile.copy(displayName = name, fullName = ""),
    activeConn = if (connected) Connection.sampleData.copy(connStatus = ConnStatus.Ready) else null,
  )

  private fun chatOf(info: ChatInfo, unread: Int = 0) =
    Chat(remoteHostId = null, chatInfo = info, chatItems = listOf(), chatStats = Chat.ChatStats(unreadCount = unread))

  /** One row of the list as the main views draw it, on the list's margins; [arrow] as the list gives it. */
  @Composable
  private fun FoldRow(chat: Chat, width: Dp, unit: Dp, arrow: SgRowArrow?, unread: String?, count: String? = null, onRow: () -> Unit = {}) {
    CompositionLocalProvider(LocalSimpleGoRowArrow provides arrow) {
      Box(Modifier.width(width).padding(start = unit * SimpleGoRowValues.MARGIN, end = unit * SimpleGoRowValues.MARGIN).clickable { onRow() }) {
        SimpleGoChatRowLayout(
          disc = { SimpleGoChatDisc(chat.chatInfo) },
          name = chat.chatInfo.chatViewName,
          time = "09:16",
          unread = unread,
          unreadMuted = false,
          count = count,
        ) { SimpleGoPreviewText("You: The documents for tomorrow morning and everything else.") }
      }
    }
  }

  private fun arrow(open: Boolean, click: () -> Unit = {}) = SgRowArrow(open, { if (open) 180f else 0f }, FocusRequester(), click)

  /** The row with the lines below it, as the open contact stands at the top of its list. */
  @Composable
  private fun OpenContact(chat: Chat, width: Dp, unit: Dp, ask: SgAsk? = null) {
    val motion = remember { SgFoldMotion() }
    LaunchedEffect(Unit) { motion.p.snapTo(1f) }
    LaunchedEffect(Unit) {
      SgFold.open.value = true
      SgFold.ask.value = ask
    }
    Box(Modifier.width(width).fillMaxHeight()) {
      FoldRow(chat, width, unit, arrow(open = true), unread = null)
      SimpleGoFoldPanel(chat, motion, unit, 0.dp, unit * SgRowLayout(SgText.step.value).height, SimpleGoRowValues.MARGIN)
    }
  }

  private fun inLocale(locale: Locale, run: () -> Unit) {
    val before = Locale.getDefault()
    Locale.setDefault(locale)
    try { run() } finally { Locale.setDefault(before) }
  }

  @Test
  fun theArrowStandsInItsPlaceAtEveryStep() {
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      for (step in SgTextStep.entries) {
        SgText.step.value = step
        val row = SgRowLayout(step)
        val chat = chatOf(ChatInfo.Direct(contact(longName)), unread = 120)
        var height = 0f
        scene(300, {
          FoldRow(chat, u * 480f, u, arrow(open = false), unread = "99+")
        }) { _, frames ->
          val image = frames(40)
          save("fold-row-$step-${locale.language}", image)
          // The arrow is 22 u, its right edge 8 u from the row's right edge, its middle where the row layout puts it
          // From 436 u on: a badge "99+" ends before that
          val box = find(image, SimpleGo.Gold, 436f, row.arrowTop, 468f, row.arrowTop + 22f, tolerance = 0.2f)!!
          near((480f - 12f - 8f - 11f) * px, (box[0] + box[2]) / 2, "$step: the arrow across", 2f)
          // The chevron is drawn from 9 to 16 of its 24, so its middle is half a unit below the middle of its box
          near((row.arrowTop + 22f * 12.5f / 24f) * px, (box[1] + box[3]) / 2, "$step: the arrow down", 2f)
          height = row.height
          // The badge stands on the name's line, behind the name
          val badge = find(image, SimpleGo.Gold, row.textLeft, row.nameTop - 4f, 436f, row.nameTop + SgTextSize.LIST_NAME.at(step) * SgRowLayout.NAME_LINE + 4f)!!
          near((row.nameTop + SgTextSize.LIST_NAME.at(step) * SgRowLayout.NAME_LINE / 2) * px, (badge[1] + badge[3]) / 2, "$step: the badge down", 3f)
          assertTrue(badge[2] < (480f - 12f - 8f - 22f) * px, "$step: the badge keeps clear of the arrow, ends at ${badge[2] / px} u")
        }
        assertTrue(height > 0f)
      }
    }
  }

  @Test
  fun aGroupRowHasItsMembersAndItsBadgeBehindTheName() {
    for (step in SgTextStep.entries) {
      SgText.step.value = step
      val group = chatOf(ChatInfo.Group(GroupInfo.sampleData.copy(groupSummary = GroupSummary(14)), groupChatScope = null), unread = 3)
      scene(300, { FoldRow(group, u * 480f, u, arrow(open = false), unread = "3", count = simpleGoMemberCount((group.chatInfo as ChatInfo.Group).groupInfo)) }) { _, frames ->
        save("fold-group-$step", frames(40))
      }
    }
  }

  @Test
  fun aTapOnTheArrowNeverOpensTheChat() {
    val happened = mutableListOf<String>()
    val chat = chatOf(ChatInfo.Direct(contact("Anna")))
    scene(300, { FoldRow(chat, u * 480f, u, arrow(open = false) { happened += "arrow" }, unread = null) { happened += "row" } }) { scene, frames ->
      frames(10)
      val y = SgRowLayout(SgTextStep.NORMAL).height / 2
      var at = 1L
      for (x in listOf(480f - 12f - 4f, 480f - 12f - 52f, 100f)) {
        scene.touch(PointerEventType.Press, x, y, at)
        frames(2)
        scene.touch(PointerEventType.Release, x, y, at + 60)
        frames(10)
        at += 1000
      }
    }
    assertEquals(listOf("arrow", "arrow", "row"), happened)
  }

  @Test
  fun theOpenContactHasItsLinesAtEveryStep() {
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      for (step in SgTextStep.entries) {
        SgText.step.value = step
        val row = SgRowLayout(step)
        val chat = chatOf(ChatInfo.Direct(contact(longName)))
        scene(1700, { OpenContact(chat, u * 480f, u) }) { _, frames ->
          val image = frames(40)
          save("fold-open-$step-${locale.language}", image)
          val line = SgTextSize.FOLD_LINE.at(step)
          // Info, then the security code, ..., the last line, "Delete contact", is red and the only red one
          val lines = sgFoldLines(chat, sgFoldEnv(chat))
          val last = row.height + line * (lines.size - 1)
          assertTrue(find(image, DeleteRed, row.textLeft, last, 470f, last + line, tolerance = 0.12f) != null, "$step: the red line")
          assertNull(find(image, DeleteRed, row.textLeft, row.height, 470f, last - 4f, tolerance = 0.05f), "$step: nothing else is red")
        }
        SgFold.forget()
      }
    }
  }

  @Test
  fun theQuestionFitsInGermanOnTheNarrowestPhoneWithTheLargestText() = inLocale(Locale.GERMAN) {
    SgText.step.value = SgTextStep.EXTRA_LARGE
    // A phone 360 dp wide: 1 u is 0.75 dp
    val narrow = (360f / 480f).dp
    val row = SgRowLayout(SgTextStep.EXTRA_LARGE)
    val chat = chatOf(ChatInfo.Direct(contact(longName)))
    val line = SgTextSize.FOLD_LINE.at(SgTextStep.EXTRA_LARGE)
    scene(1400, { OpenContact(chat, narrow * 480f, narrow, ask = SgAsk.Line(SgFoldAct.DELETE_CONTACT)) }) { _, frames ->
      val image = frames(60)
      save("fold-question-xl-de-360", image)
      val scale = narrow.value
      // "Löschen" in red at the right, never cut: it ends before the row's padding at the right
      val lines = sgFoldLines(chat, sgFoldEnv(chat))
      val top = row.height + line * (lines.size - 1)
      val word = find(image, SimpleGo.CloseRed, 240f * scale, top * scale, 480f * scale, (top + line) * scale, tolerance = 0.12f)!!
      assertTrue(word[2] / px <= (480f - 12f - 9f) * scale + 1f, "the red word ends at ${word[2] / px / scale} u")
      assertTrue(word[2] / px >= (480f - 12f - 14f) * scale, "the red word stands at the right, ends at ${word[2] / px / scale} u")
    }
    SgFold.forget()
  }

  @Test
  fun whileAContactIsOpenGoIsTheXInItsRingAndOnlyATapCloses() {
    var closed = 0
    scene(600, {
      SimpleGoDock(boardOpen = false, showChevrons = true, bottomInset = 0.dp, showSides = false, upperClose = { closed++ }) {}
    }) { scene, frames ->
      val image = frames(120)
      save("fold-go-x", image)
      val centre = Offset(540f, 600f - 46f * px)
      val x = find(image, SimpleGo.CloseRed, 210f, 600 / px - 80f, 270f, 600 / px - 12f, tolerance = 0.12f)!!
      near(centre.x, (x[0] + x[2]) / 2, "the X across")
      near(centre.y, (x[1] + x[3]) / 2, "the X down")
      // The ring stays: GO's rim in gold around the X
      assertTrue(find(image, SimpleGo.Gold, 207f, 600 / px - 80f, 273f, 600 / px - 12f, tolerance = 0.25f) != null, "the ring")
      // A finger that rests does nothing
      scene.sendPointerEvent(PointerEventType.Press, centre, timeMillis = 1)
      frames(2)
      scene.sendPointerEvent(PointerEventType.Release, centre, timeMillis = 1500)
      frames(5)
      assertEquals(0, closed, "a hold")
      // A pull does nothing
      scene.sendPointerEvent(PointerEventType.Press, centre, timeMillis = 2000)
      frames(2)
      scene.sendPointerEvent(PointerEventType.Move, centre + Offset(0f, 60f), timeMillis = 2020)
      scene.sendPointerEvent(PointerEventType.Release, centre + Offset(0f, 60f), timeMillis = 2060)
      frames(5)
      assertEquals(0, closed, "a pull")
      scene.sendPointerEvent(PointerEventType.Press, centre, timeMillis = 3000)
      frames(2)
      scene.sendPointerEvent(PointerEventType.Release, centre, timeMillis = 3060)
      frames(5)
      assertEquals(1, closed, "a tap")
    }
  }

  @Test
  fun aGroupOfOneHasOneMember() {
    fun count(n: Long) = simpleGoMemberCount(GroupInfo.sampleData.copy(groupSummary = GroupSummary(n)))
    assertNull(count(0))
    assertEquals(MR.strings.sx_home_member_one.localized(Locale.getDefault()), count(1))
    assertEquals("1 member", MR.strings.sx_home_member_one.localized(Locale.ENGLISH))
    assertEquals("1 Mitglied", MR.strings.sx_home_member_one.localized(Locale.GERMAN))
    assertTrue(count(2)!!.startsWith("2 "))
  }
}
