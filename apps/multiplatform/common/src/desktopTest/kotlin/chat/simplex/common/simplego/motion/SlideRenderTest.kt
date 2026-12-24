package chat.simplex.common.simplego.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.views.chatlist.*
import kotlinx.coroutines.CoroutineDispatcher
import org.jetbrains.skia.Image
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Template release 5, drawn at single points in time: nothing of the content lies left of the bar's line, old and
 * new content are never both on screen, and the board comes directly below the content. 1 u is 2.25 px, 480 u the
 * width. With SIMPLEGO_RENDER_DIR the pictures are written there.
 */
@OptIn(InternalComposeUiApi::class)
class SlideRenderTest {
  @get:Rule
  val limit: Timeout = Timeout.seconds(120)

  private val out = System.getenv("SIMPLEGO_RENDER_DIR")
  private val u = 1.dp
  private val px = 2.25f
  private val width = 1080
  /** The bar and its line, px. */
  private val barEnd = (61 * px).toInt()

  private class BetweenFrames : CoroutineDispatcher() {
    private val queue = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
      queue.add(block)
    }

    fun run() {
      while (true) (queue.poll() ?: return).run()
    }
  }

  private fun scene(height: Int, content: @Composable BoxScope.() -> Unit, act: ((Int) -> Image) -> Unit) {
    val between = BetweenFrames()
    ImageComposeScene(width = width, height = height, density = Density(px), coroutineContext = between) {
      Box(Modifier.fillMaxSize().background(Color.Black), content = content)
    }.use { scene ->
      var t = 0L
      act { n -> (0 until n).map { between.run(); t += 16_666_667L; scene.render(t).also { between.run() } }.last() }
    }
  }

  private fun save(name: String, image: Image) {
    if (out != null) File(out, "$name.png").writeBytes(image.encodeToData()!!.bytes)
  }

  private class Pixels(image: Image) {
    private val map = image.toComposeImageBitmap().toPixelMap()
    val height = map.height

    fun red(x: Int, y: Int) = map[x, y].let { it.red > 0.6f && it.green < 0.4f && it.blue < 0.4f }
    fun green(x: Int, y: Int) = map[x, y].let { it.green > 0.6f && it.red < 0.4f && it.blue < 0.4f }
    fun blue(x: Int, y: Int) = map[x, y].let { it.blue > 0.6f && it.red < 0.4f && it.green < 0.4f }
  }

  private fun any(x: IntProgression, y: IntProgression, hit: (Int, Int) -> Boolean): Boolean = y.any { row -> x.any { hit(it, row) } }

  @Test
  fun theMainViewsGoIntoTheBarAndComeOutNeverBothAtOnce() {
    var place by mutableStateOf(SgPlace(SgSection.MESSAGES))
    scene(600, {
      val views = rememberSgMainViews(place, covered = false) {}
      // The bar lies below the content here, so that content on it would be seen
      Box(Modifier.width(u * 60f).fillMaxHeight().background(Color.Green))
      Box(Modifier.fillMaxSize().padding(start = u * 60f).sgIntoBar(u) { views.into.value }) {
        Box(Modifier.fillMaxSize().background(if (views.swap.shown == SgSection.MESSAGES) Color.Red else Color.Blue))
      }
    }) { frames ->
      fun way(to: SgSection, name: String) {
        place = SgPlace(to)
        var sawPart = false
        var sawNone = false
        for (i in 0 until 90) {
          val image = frames(1)
          if (i % 6 == 0) save("$name-$i", image)
          val p = Pixels(image)
          assertTrue(!any(0 until barEnd step 3, 0 until p.height step 40, p::red), "$name $i: the old content on the bar")
          assertTrue(!any(0 until barEnd step 3, 0 until p.height step 40, p::blue), "$name $i: the new content on the bar")
          val red = any(barEnd until width step 4, 100..100, p::red)
          val blue = any(barEnd until width step 4, 100..100, p::blue)
          assertTrue(!(red && blue), "$name $i: old and new content on screen at once")
          if (red || blue) {
            val first = (barEnd until width).first { p.red(it, 100) || p.blue(it, 100) }
            // Content stands at the line or has gone into it: it is never in the middle of the screen with a gap before it
            assertEquals(barEnd, first, "$name $i: the content's left edge")
            sawPart = sawPart || (barEnd until width).count { p.red(it, 100) || p.blue(it, 100) } < width - barEnd
          } else sawNone = true
        }
        assertTrue(sawPart, "$name: the content was seen on its way")
        assertTrue(sawNone, "$name: between the two there is a moment without content")
      }
      frames(5)
      way(SgSection.GROUPS, "to-groups")
      val end = Pixels(frames(1))
      assertTrue(end.blue(barEnd + 5, 100) && end.blue(width - 5, 100), "the Groups stand over the whole width")
      way(SgSection.MESSAGES, "to-messages")
      val back = Pixels(frames(1))
      assertTrue(back.red(barEnd + 5, 100) && back.red(width - 5, 100), "Messages stand over the whole width")
    }
  }

  @Test
  fun theVaultComesAfterTheBarAndLeavesBeforeIt() {
    var place by mutableStateOf(SgPlace())
    val top = u * 72f
    val frameTop = top + u * HeaderValues.ROW
    scene(1500, {
      val row = remember { SectionRowState().also { it.at = HeaderValues.ROW } }
      val (pages, plan) = rememberSgPages(place, row, covered = false)
      Box(Modifier.fillMaxSize().padding(top = top)) {
        Box(Modifier.width(u * 60f).fillMaxHeight().graphicsLayer { translationX = -pages.bar.value * (u * 64f).toPx() }.background(Color.Green))
      }
      SimpleGoLevel2(place.page, pages, plan.page.delayMs, Modifier.fillMaxSize().padding(top = frameTop), u) { _, _ ->
        Box(Modifier.fillMaxSize().background(Color.Red))
      }
    }) { frames ->
      val pageTop = (frameTop.value * px).toInt()
      /** How many rows of the page's place show it, as a share. */
      fun shown(p: Pixels): Float = (pageTop until p.height).count { p.red(width / 2, it) }.toFloat() / (p.height - pageTop)
      fun barThere(p: Pixels) = any(0 until barEnd step 3, 0 until p.height step 20, p::green)

      fun way(opening: Boolean, name: String) {
        place = if (opening) SgPlace(page = SgSection.VAULT) else SgPlace()
        for (i in 0 until 90) {
          val image = frames(1)
          if (i % 6 == 0) save("$name-$i", image)
          val p = Pixels(image)
          // The bar and the page are never both on the screen for more than the page's first and last sliver
          if (barThere(p)) assertTrue(shown(p) < 0.1f, "$name $i: the page covers ${shown(p)} of its place while the bar is there")
          assertTrue(!any(0 until width step 30, 0 until pageTop - 1 step 20, p::red), "$name $i: the page above its frame")
        }
      }
      frames(5)
      way(true, "vault-comes")
      val open = Pixels(frames(1))
      assertEquals(1f, shown(open), "the page is down")
      assertTrue(!barThere(open), "the bar is away")
      way(false, "vault-goes")
      val closed = Pixels(frames(1))
      assertEquals(0f, shown(closed), "the page is gone")
      assertTrue(barThere(closed), "the bar is back")
    }
  }

  @Test
  fun theMenuAndTheBoardsShareOneEdge() {
    var layer by mutableStateOf(SgLayer.CONTENT)
    val dock = u * 92f
    scene(1800, {
      BoxWithConstraints(Modifier.fillMaxSize()) {
        val lift = rememberSgLift(layer)
        val away = maxHeight - dock
        Box(Modifier.fillMaxSize().sgOnStrip(lift, SgLayer.CONTENT, away).background(Color.Red))
        if (lift.index(SgLayer.MENU) >= 0) Box(Modifier.fillMaxSize().sgOnStrip(lift, SgLayer.MENU, away).background(Color.Blue))
        if (lift.index(SgLayer.SETTINGS) >= 0) Box(Modifier.fillMaxSize().sgOnStrip(lift, SgLayer.SETTINGS, away).background(Color.Green))
      }
    }) { frames ->
      val above = 1800 - (dock.value * px).toInt()
      /** The colours of the column above the Dock, from top to bottom, one after the other. */
      fun column(p: Pixels): List<String> = (0 until above).map {
        when {
          p.red(width / 2, it) -> "content"
          p.blue(width / 2, it) -> "menu"
          p.green(width / 2, it) -> "settings"
          else -> "nothing"
        }
      }.fold(mutableListOf()) { list, c -> if (list.lastOrNull() != c) list.add(c); list }

      fun way(to: SgLayer, name: String, end: String) {
        layer = to
        var sawEdge = false
        for (i in 0 until 80) {
          val image = frames(1)
          if (i % 6 == 0) save("$name-$i", image)
          val colours = column(Pixels(image))
          assertTrue("nothing" !in colours, "$name $i: a gap, $colours")
          assertTrue(colours.size <= 2, "$name $i: more than one edge, $colours")
          sawEdge = sawEdge || colours.size == 2
        }
        assertTrue(sawEdge, "$name: the edge was seen")
        assertEquals(listOf(end), column(Pixels(frames(1))), name)
      }
      frames(5)
      way(SgLayer.MENU, "menu-comes", "menu")
      way(SgLayer.SETTINGS, "settings-follow", "settings")
      way(SgLayer.CONTENT, "content-back", "content")
      way(SgLayer.MENU, "menu-comes-again", "menu")
      way(SgLayer.CONTENT, "menu-goes", "content")
    }
  }
}
