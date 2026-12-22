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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord
import chat.simplex.common.simplego.dock.DockPackages
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.simplego.text.SgText
import chat.simplex.common.simplego.text.SgTextStep
import chat.simplex.common.simplego.ui.*
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.SimpleGoDesignIcons
import chat.simplex.common.ui.theme.simpleGoTextStyle
import chat.simplex.common.views.chatlist.*
import chat.simplex.common.views.usersettings.PageColumn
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
        SimpleGoDock(boardOpen = false, showChevrons = true, upperMenuOpen = false, bottomInset = 0.dp, onScreen = true) {}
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
      SimpleGoDock(boardOpen = false, showChevrons = SgMenus.open.value == null, upperMenuOpen = SgMenus.open.value != null, bottomInset = 0.dp, onScreen = true) {}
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
}
