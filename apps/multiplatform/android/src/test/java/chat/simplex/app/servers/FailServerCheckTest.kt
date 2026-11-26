package chat.simplex.app.servers

import chat.simplex.app.servers.FailServerCheck.Mode
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailServerCheckTest {
  @Test
  fun releaseIgnoresTheSwitch() {
    for (value in listOf("true", "once", "off")) {
      assertEquals(Mode.OFF, FailServerCheck.mode("release", value))
    }
  }

  @Test
  fun debugAndStagingReadTheThreeValues() {
    for (type in listOf("debug", "staging")) {
      assertEquals(Mode.ON, FailServerCheck.mode(type, "true"))
      assertEquals(Mode.ONCE, FailServerCheck.mode(type, "once"))
      assertEquals(Mode.OFF, FailServerCheck.mode(type, "off"))
    }
  }

  @Test
  fun unknownBuildTypesNeverFailTheCheck() {
    assertEquals(Mode.OFF, FailServerCheck.mode("benchmark", "true"))
    assertEquals(Mode.OFF, FailServerCheck.mode("", "once"))
  }

  @Test
  fun onFailsEveryCheck() {
    val used = AtomicBoolean(false)
    repeat(3) { assertTrue(FailServerCheck.fails(Mode.ON, used)) }
  }

  @Test
  fun onceFailsOnlyTheFirstCheck() {
    val used = AtomicBoolean(false)
    assertTrue(FailServerCheck.fails(Mode.ONCE, used))
    repeat(3) { assertFalse(FailServerCheck.fails(Mode.ONCE, used)) }
  }

  @Test
  fun offNeverFailsTheCheck() {
    val used = AtomicBoolean(false)
    repeat(3) { assertFalse(FailServerCheck.fails(Mode.OFF, used)) }
  }
}
