package chat.simplex.common.simplego

import chat.simplex.common.simplego.SimpleGoFileExit.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** B32: the question before Share and Save, kept per profile root and per kind. */
class SimpleGoFileExitTest {
  /** Two roots, each with its own "don't ask again" per kind, as the sealed records keep them. */
  private class Roots {
    var open = 0
    val noAsk = Array(2) { mutableSetOf<Kind>() }
    fun install() {
      SimpleGoFileExit.enabled = true
      SimpleGoFileExit.readAsk = { k -> k !in noAsk[open] }
      SimpleGoFileExit.writeDontAsk = { k -> noAsk[open].add(k); true }
    }
  }

  private fun off() {
    SimpleGoFileExit.enabled = false
    SimpleGoFileExit.readAsk = { true }
    SimpleGoFileExit.writeDontAsk = { false }
    SimpleGoFileExit.question.value = null
  }

  @Test
  fun everyKindAsksUntilTheBoxWasTickedInThatRoot() {
    val roots = Roots().also { it.install() }
    try {
      assertTrue(SimpleGoFileExit.asks(Kind.SHARE))
      assertTrue(SimpleGoFileExit.asks(Kind.SAVE))
      var proceeded = 0
      // "Share" with the box ticked: no more question before Share in this root
      SimpleGoFileExit.confirm(SimpleGoFileExit.Question(Kind.SHARE) { proceeded++ }, dontAskAgain = true)
      Thread.sleep(300)
      assertEquals(1, proceeded)
      assertFalse(SimpleGoFileExit.asks(Kind.SHARE))
      // Save is a question of its own
      assertTrue(SimpleGoFileExit.asks(Kind.SAVE))
    } finally {
      off()
    }
  }

  @Test
  fun theChoiceBelongsToTheProfileRoot() {
    val roots = Roots().also { it.install() }
    try {
      roots.noAsk[0] += Kind.SAVE
      roots.open = 0
      assertFalse(SimpleGoFileExit.asks(Kind.SAVE))
      // The second profile is asked on its own
      roots.open = 1
      assertTrue(SimpleGoFileExit.asks(Kind.SAVE))
      roots.open = 0
      assertFalse(SimpleGoFileExit.asks(Kind.SAVE))
    } finally {
      off()
    }
  }

  @Test
  fun withoutTheBoxTheQuestionStaysAndCancelDoesNothing() {
    val roots = Roots().also { it.install() }
    try {
      var proceeded = 0
      val q = SimpleGoFileExit.Question(Kind.SAVE) { proceeded++ }
      SimpleGoFileExit.question.value = q
      SimpleGoFileExit.cancel()
      assertNull(SimpleGoFileExit.question.value)
      assertEquals(0, proceeded)
      SimpleGoFileExit.question.value = q
      SimpleGoFileExit.confirm(q, dontAskAgain = false)
      assertNull(SimpleGoFileExit.question.value)
      assertEquals(1, proceeded)
      Thread.sleep(200)
      assertTrue(roots.noAsk[0].isEmpty())
      assertTrue(SimpleGoFileExit.asks(Kind.SAVE))
    } finally {
      off()
    }
  }

  @Test
  fun theDesktopNeverAsksAndRunsTheActionAtOnce() {
    off()
    assertFalse(SimpleGoFileExit.asks(Kind.SHARE))
    assertFalse(SimpleGoFileExit.asks(Kind.SAVE))
    var proceeded = 0
    SimpleGoFileExit.request(Kind.SHARE) { proceeded++ }
    assertEquals(1, proceeded)
    assertNull(SimpleGoFileExit.question.value)
  }

  @Test
  fun aLockClosesAnOpenQuestion() {
    SimpleGoFileExit.question.value = SimpleGoFileExit.Question(Kind.SHARE) {}
    SimpleGoLockReset.apply {}
    assertNull(SimpleGoFileExit.question.value)
  }
}
