package chat.simplex.common.simplego.motion

import chat.simplex.common.views.chatlist.sgKeepsTop
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When a list is put back to its very top after its order has changed (B35f). */
class SgKeepTopTest {
  @Test
  fun aListAtItsTopStaysThere() {
    val before = listOf("a", "b")
    assertTrue(sgKeepsTop(before, listOf("new", "a", "b"), atTop = true))
    // A chat moved to the top by a new message
    assertTrue(sgKeepsTop(before, listOf("b", "a"), atTop = true))
    // Scrolled down, nothing moves under the finger
    assertFalse(sgKeepsTop(before, listOf("new", "a", "b"), atTop = false))
    // With a contact open the order stays, so the rows are the same
    assertFalse(sgKeepsTop(before, before, atTop = true))
    // The first rows of a list
    assertFalse(sgKeepsTop(null, before, atTop = true))
  }
}
