package chat.simplex.common.simplego.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import chat.simplex.common.views.chatlist.SgKeepTop
import kotlinx.coroutines.CoroutineDispatcher
import org.junit.Rule
import org.junit.rules.Timeout
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals

/** A list at its very top shows what comes in above its first row; scrolled down it stays still (B35f). */
@OptIn(InternalComposeUiApi::class)
class KeepTopRenderTest {
  @get:Rule
  val limit: Timeout = Timeout.seconds(60)

  private class BetweenFrames : CoroutineDispatcher() {
    private val queue = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
      queue.add(block)
    }

    fun run() {
      while (true) (queue.poll() ?: return).run()
    }
  }

  private fun scene(content: @Composable () -> Unit, act: ((Int) -> Unit) -> Unit) {
    val between = BetweenFrames()
    ImageComposeScene(width = 1080, height = 900, density = Density(2.25f), coroutineContext = between) { content() }.use { scene ->
      var t = 0L
      act { n -> repeat(n) { between.run(); t += 16_666_667L; scene.render(t); between.run() } }
    }
  }

  @Test
  fun aListAtItsTopShowsWhatComesInAboveIt() {
    var keys by mutableStateOf((1..30).toList())
    lateinit var list: LazyListState
    scene({
      list = rememberLazyListState()
      SgKeepTop(list, keys)
      LazyColumn(Modifier.fillMaxSize(), list) {
        items(keys, key = { it }) { Box(Modifier.fillMaxWidth().height(40.dp).background(if (it % 2 == 0) Color.Red else Color.Blue)) }
      }
    }) { frames ->
      fun first() = list.layoutInfo.visibleItemsInfo.first().key
      frames(5)
      // At the top: a new chat above is visible at once, as is one a message moved there
      keys = listOf(100) + keys
      frames(3)
      assertEquals(100, first())
      keys = listOf(20) + (keys - 20)
      frames(3)
      assertEquals(20, first())
      // A new one further down (sorted by name) does not move the list
      keys = keys.take(5) + 101 + keys.drop(5)
      frames(3)
      assertEquals(20, first())
      // Scrolled down, nothing moves under the finger
      list.requestScrollToItem(8, 7)
      frames(3)
      val held = first()
      keys = listOf(102) + keys
      frames(3)
      assertEquals(held, first())
      assertEquals(7, list.firstVisibleItemScrollOffset)
    }
  }
}
