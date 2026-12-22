package chat.simplex.app.unlock

import chat.simplex.common.simplego.text.SgTextStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The test entry of B35b: not in a release build, nothing while locked. */
class HomeTestEntryTest {
  private val set = mutableListOf<SgTextStep?>()
  private var opened = 0

  private fun entry(enabled: Boolean = true, unlocked: Boolean = true) = HomeTestEntry(enabled, { unlocked }, { set.add(it) }, { opened++ })

  @Test
  fun aReleaseBuildHasNoneOfIt() {
    val release = entry(enabled = LockTestEntry.enabled("release"))
    assertNull(release.handle(HomeTestEntry.METHOD_TEXT_SIZE, "large"))
    assertNull(release.handle(HomeTestEntry.METHOD_CREATE_GROUP, null))
    assertEquals(emptyList<SgTextStep?>(), set)
    assertEquals(0, opened)
  }

  @Test
  fun lockedItOnlySaysSo() {
    assertEquals(EmergencyCalculation.ERROR_LOCKED, entry(unlocked = false).handle(HomeTestEntry.METHOD_TEXT_SIZE, "large"))
    assertEquals(EmergencyCalculation.ERROR_LOCKED, entry(unlocked = false).handle(HomeTestEntry.METHOD_CREATE_GROUP, null))
    assertEquals(emptyList<SgTextStep?>(), set)
    assertEquals(0, opened)
  }

  @Test
  fun everyStepAndNoChoice() {
    for (arg in listOf("small", "normal", "large", "extra_large", "auto")) assertEquals(HomeTestEntry.OK, entry().handle(HomeTestEntry.METHOD_TEXT_SIZE, arg))
    assertEquals(SgTextStep.entries + null, set)
    assertEquals(HomeTestEntry.ERROR_STEP, entry().handle(HomeTestEntry.METHOD_TEXT_SIZE, "huge"))
    assertEquals(HomeTestEntry.ERROR_STEP, entry().handle(HomeTestEntry.METHOD_TEXT_SIZE, null))
    assertNull(entry().handle("other", null))
  }
}
