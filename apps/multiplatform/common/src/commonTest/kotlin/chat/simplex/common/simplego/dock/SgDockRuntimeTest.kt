package chat.simplex.common.simplego.dock

import kotlin.test.*

/**
 * B34: what a tap does (Phone handover 16.2): the handle runs what it shows, a tile only chooses, GO's
 * double tap is separate from the handles and runs what the assignment gives it.
 */
class SgDockRuntimeTest {
  private val ran = mutableListOf<String>()
  private var lockOn = true

  @BeforeTest
  fun setUp() {
    SgDock.enabled = false
    SgDock.handlers.clear()
    SgDock.appEnabled = { it == QuickFunctions.APP_INCOGNITO }
    SgDock.assignment.value = DockPackages.default
    SgDock.registerLocks({ lockOn }, { ran += "standby" }, { ran += "deactivated" }, { ran += "lock" })
    SgDock.registerHints()
    SgDock.handlers[QuickFunctions.MUTE] = object : QuickHandler {
      override fun run() {
        ran += "mute"
      }
    }
  }

  @AfterTest
  fun tearDown() {
    SgDock.handlers.clear()
    SgDock.assignment.value = DockPackages.default
    SgDock.appEnabled = { false }
  }

  @Test
  fun theHandleRunsWhatItShows() {
    SgDock.tapHandle(DockSide.RIGHT)
    SgDock.tapHandle(DockSide.LEFT)
    assertEquals(listOf("standby", "mute"), ran)
  }

  @Test
  fun aTileOnlyChoosesAndRunsNothing() {
    SgDock.choose(DockSide.RIGHT, 1)
    assertEquals(emptyList(), ran)
    assertEquals(1, SgDock.assignment.value.rightShown)
    SgDock.tapHandle(DockSide.RIGHT)
    assertEquals(listOf("deactivated"), ran)
  }

  @Test
  fun aFreeSlotCannotBeChosen() {
    SgDock.choose(DockSide.RIGHT, 2)
    assertEquals(0, SgDock.assignment.value.rightShown)
  }

  @Test
  fun theDoubleTapIsSeparateFromTheHandles() {
    SgDock.choose(DockSide.RIGHT, 1)
    SgDock.doubleTapGo()
    assertEquals(listOf("standby"), ran, "the double tap keeps its own function")
    SgDock.setDoubleTap(QuickFunctions.DEACTIVATE)
    SgDock.choose(DockSide.RIGHT, 0)
    SgDock.doubleTapGo()
    assertEquals(listOf("standby", "deactivated"), ran)
    SgDock.setDoubleTap(null)
    SgDock.doubleTapGo()
    assertEquals(2, ran.size, "without a function nothing happens")
  }

  @Test
  fun withoutTheCalculatorLockTheLocksOnlySaySo() {
    lockOn = false
    SgDock.tapHandle(DockSide.RIGHT)
    SgDock.doubleTapGo()
    assertEquals(emptyList(), ran)
  }

  @Test
  fun aHintHandleSwitchesItsHint() {
    SgDock.choose(DockSide.LEFT, 1)
    assertFalse(SgDock.isOn(QuickFunctions.HINT_MEMORY))
    SgDock.tapHandle(DockSide.LEFT)
    assertEquals(CalcHint.MEMORY, SgDock.assignment.value.hint)
    assertTrue(SgDock.isOn(QuickFunctions.HINT_MEMORY))
    SgDock.choose(DockSide.LEFT, 2)
    SgDock.tapHandle(DockSide.LEFT)
    assertEquals(CalcHint.COUNT, SgDock.assignment.value.hint, "the count replaces the memory hint")
    SgDock.tapHandle(DockSide.LEFT)
    assertEquals(CalcHint.NONE, SgDock.assignment.value.hint)
  }

  @Test
  fun aFunctionWithoutBackendIsAFreeSlot() {
    SgDock.handlers.remove(QuickFunctions.MUTE)
    assertNull(SgDock.slots().slot(DockSide.LEFT, 0))
    // The left handle shows the first slot that is not free: the memory hint
    assertEquals(QuickFunctions.HINT_MEMORY, SgDock.slots().shown(DockSide.LEFT)!!.id)
  }

  @Test
  fun withoutItsAppAFunctionIsNotOffered() {
    SgDock.appEnabled = { false }
    SgDock.tapHandle(DockSide.RIGHT)
    SgDock.doubleTapGo()
    SgDock.tapHandle(DockSide.LEFT)
    assertEquals(listOf("lock", "mute"), ran, "the handle is empty, the double tap locks, Mute belongs to no App")
  }
}
