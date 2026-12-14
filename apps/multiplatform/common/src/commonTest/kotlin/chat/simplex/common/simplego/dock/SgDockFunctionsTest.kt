package chat.simplex.common.simplego.dock

import chat.simplex.common.simplego.dock.QuickFunctions.DEACTIVATED
import chat.simplex.common.simplego.dock.QuickFunctions.ERASE_ALL
import chat.simplex.common.simplego.dock.QuickFunctions.HINT_COUNT
import chat.simplex.common.simplego.dock.QuickFunctions.HINT_MEMORY
import chat.simplex.common.simplego.dock.QuickFunctions.MUTE
import chat.simplex.common.simplego.dock.QuickFunctions.PROFILE_B
import chat.simplex.common.simplego.dock.QuickFunctions.STANDBY
import kotlin.test.*

/** B34: the quick functions are data (Phone handover 16.10): the registry, the assignment and how it is drawn. */
class SgDockFunctionsTest {
  private class Env(val backends: Set<String> = QuickFunctions.all.map { it.id }.toSet(), val apps: Set<String> = setOf(QuickFunctions.APP_INCOGNITO)) : QuickEnvironment {
    override fun backendPresent(id: String) = id in backends
    override fun appEnabled(appId: String) = appId in apps
  }

  private fun slots(a: DockAssignment, env: QuickEnvironment = Env()) = DockSlots(a, { QuickFunctions.available(it, env) })

  @Test
  fun theRegistryHasStableIdsAndTheirApps() {
    val ids = QuickFunctions.all.map { it.id }
    assertEquals(listOf(STANDBY, DEACTIVATED, MUTE, HINT_MEMORY, HINT_COUNT, PROFILE_B, ERASE_ALL), ids)
    assertEquals(ids.size, ids.toSet().size, "every id once")
    assertEquals(QuickFunctions.APP_INCOGNITO, QuickFunctions.byId(STANDBY)!!.appId)
    assertEquals(QuickFunctions.APP_INCOGNITO, QuickFunctions.byId(HINT_COUNT)!!.appId)
    assertNull(QuickFunctions.byId(MUTE)!!.appId, "Mute belongs to no App")
    assertEquals(QuickTap.TOGGLE, QuickFunctions.byId(MUTE)!!.tap)
    assertEquals(QuickTap.RUN, QuickFunctions.byId(DEACTIVATED)!!.tap)
    assertNull(QuickFunctions.byId("no.such"))
    assertNull(QuickFunctions.byId(null))
  }

  @Test
  fun reservedFunctionsAreNeverAvailable() {
    val env = Env()
    assertFalse(QuickFunctions.available(QuickFunctions.byId(PROFILE_B)!!, env))
    assertFalse(QuickFunctions.available(QuickFunctions.byId(ERASE_ALL)!!, env))
    assertTrue(QuickFunctions.available(QuickFunctions.byId(STANDBY)!!, env))
  }

  @Test
  fun aFunctionWithoutItsAppOrBackendIsNotAvailable() {
    val noCalculator = Env(apps = emptySet())
    assertFalse(QuickFunctions.available(QuickFunctions.byId(STANDBY)!!, noCalculator))
    assertFalse(QuickFunctions.available(QuickFunctions.byId(HINT_MEMORY)!!, noCalculator))
    assertTrue(QuickFunctions.available(QuickFunctions.byId(MUTE)!!, noCalculator), "Mute needs no App")
    val noMute = Env(backends = setOf(STANDBY, DEACTIVATED))
    assertFalse(QuickFunctions.available(QuickFunctions.byId(MUTE)!!, noMute))
  }

  @Test
  fun privacyIsTheDefaultPackage() {
    val p = DockPackages.default
    assertEquals(listOf(STANDBY, DEACTIVATED, null, null), p.right)
    assertEquals(listOf(MUTE, HINT_MEMORY, HINT_COUNT, null), p.left)
    assertEquals(STANDBY, p.doubleTap)
    assertEquals(0, p.rightShown)
    assertEquals(0, p.leftShown)
    assertEquals(CalcHint.NONE, p.hint)
    val s = slots(p)
    assertEquals(STANDBY, s.shown(DockSide.RIGHT)!!.id)
    assertEquals(MUTE, s.shown(DockSide.LEFT)!!.id)
    assertEquals(STANDBY, s.doubleTap()!!.id)
  }

  @Test
  fun anotherAssignmentMovesEveryFunctionWithoutCode() {
    // Data only: the functions in other slots, other sides, another double tap
    val moved = DockAssignment(
      right = listOf(null, HINT_COUNT, MUTE, null),
      left = listOf(DEACTIVATED, null, null, STANDBY),
      doubleTap = DEACTIVATED,
      rightShown = 2,
      leftShown = 3,
      hint = CalcHint.COUNT,
    )
    val s = slots(moved)
    assertEquals(listOf(null, HINT_COUNT, MUTE, null), s.slots(DockSide.RIGHT).map { it?.id })
    assertEquals(listOf(DEACTIVATED, null, null, STANDBY), s.slots(DockSide.LEFT).map { it?.id })
    assertEquals(MUTE, s.shown(DockSide.RIGHT)!!.id)
    assertEquals(STANDBY, s.shown(DockSide.LEFT)!!.id)
    assertEquals(DEACTIVATED, s.doubleTap()!!.id)
    assertEquals(listOf(HINT_COUNT, MUTE), s.helpPages(DockSide.RIGHT).map { it.id })
    assertEquals(listOf(DEACTIVATED, STANDBY), s.helpPages(DockSide.LEFT).map { it.id })
  }

  @Test
  fun aMissingFunctionBecomesAFreeSlot() {
    val a = DockPackages.default.copy(right = listOf(STANDBY, "app.gone", PROFILE_B, DEACTIVATED), rightShown = 1)
    val s = slots(a)
    assertEquals(listOf(STANDBY, null, null, DEACTIVATED), s.slots(DockSide.RIGHT).map { it?.id }, "unknown and reserved ids are free slots")
    // The handle showed the slot that is gone: it shows the first slot that is not free
    assertEquals(0, s.shownSlot(DockSide.RIGHT))
    // The calculator App switched off: its functions become free slots, Mute stays
    val noCalculator = slots(DockPackages.default, Env(apps = emptySet()))
    assertEquals(listOf(null, null, null, null), noCalculator.slots(DockSide.RIGHT).map { it?.id })
    assertNull(noCalculator.shown(DockSide.RIGHT), "a side with only free slots shows nothing")
    assertEquals(listOf(MUTE, null, null, null), noCalculator.slots(DockSide.LEFT).map { it?.id })
    assertTrue(noCalculator.helpPages(DockSide.RIGHT).isEmpty(), "free slots have no help page")
  }

  @Test
  fun aDoubleTapWithoutAFunctionDoesNothing() {
    assertNull(slots(DockPackages.default.copy(doubleTap = null)).doubleTap())
    assertNull(slots(DockPackages.default.copy(doubleTap = "app.gone")).doubleTap())
    assertNull(slots(DockPackages.default, Env(apps = emptySet())).doubleTap(), "its App is not there")
  }

  @Test
  fun theHowSaysDoubleTapOnlyForTheFunctionTheDoubleTapRuns() {
    val standby = QuickFunctions.byId(STANDBY)!!
    val deactivated = QuickFunctions.byId(DEACTIVATED)!!
    assertEquals(standby.howDoubleTap, standby.howFor(STANDBY))
    assertEquals(standby.how, standby.howFor(DEACTIVATED))
    assertEquals(deactivated.howDoubleTap, deactivated.howFor(DEACTIVATED))
    assertEquals(deactivated.how, deactivated.howFor(null))
    val mute = QuickFunctions.byId(MUTE)!!
    assertEquals(mute.how, mute.howFor(MUTE), "a function without a double tap text keeps its own")
  }

  @Test
  fun theAssignmentSurvivesItsText() {
    val a = DockAssignment(listOf(null, HINT_COUNT, MUTE, null), listOf(DEACTIVATED, null, null, STANDBY), null, 2, 3, CalcHint.MEMORY)
    assertEquals(a, DockAssignment.decode(a.encode()))
    assertEquals(DockPackages.PRIVACY, DockAssignment.decode(DockPackages.PRIVACY.encode()))
    assertEquals("v=1;r=lock.standby,lock.deactivated,,;l=net.mute,calc.hint_memory,calc.hint_count,;d=lock.standby;rs=0;ls=0;h=none", DockPackages.PRIVACY.encode())
  }

  @Test
  fun aBrokenTextIsNoAssignment() {
    val good = DockPackages.PRIVACY.encode()
    assertNull(DockAssignment.decode(null))
    assertNull(DockAssignment.decode(""))
    assertNull(DockAssignment.decode(good.replace("v=1", "v=2")))
    assertNull(DockAssignment.decode(good.replace("r=lock.standby,lock.deactivated,,", "r=lock.standby,,")), "three slots")
    assertNull(DockAssignment.decode(good.replace("rs=0", "rs=4")))
    assertNull(DockAssignment.decode(good.replace("h=none", "h=loud")))
    assertNull(DockAssignment.decode(good.replace("d=lock.standby", "d=Lock Standby")))
    assertNull(DockAssignment.decode(good.replace("l=net.mute", "l=net/mute")))
    assertNull(DockAssignment.decode("garbage"))
  }

  @Test
  fun choosingATileOnlyChangesWhatTheHandleShows() {
    val a = DockPackages.default.withShown(DockSide.RIGHT, 1)
    assertEquals(1, a.rightShown)
    assertEquals(DockPackages.default.right, a.right)
    assertEquals(DockPackages.default.doubleTap, a.doubleTap, "the double tap is separate from the handles")
    assertEquals(DEACTIVATED, slots(a).shown(DockSide.RIGHT)!!.id)
  }

  @Test
  fun aHintTapSwitchesThatHintOnOrOff() {
    assertEquals(CalcHint.MEMORY, CalcHint.NONE.toggled(CalcHint.MEMORY))
    assertEquals(CalcHint.NONE, CalcHint.MEMORY.toggled(CalcHint.MEMORY))
    assertEquals(CalcHint.COUNT, CalcHint.MEMORY.toggled(CalcHint.COUNT), "the other hint replaces it")
  }
}
