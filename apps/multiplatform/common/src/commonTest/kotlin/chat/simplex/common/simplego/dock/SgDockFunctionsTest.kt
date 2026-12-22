package chat.simplex.common.simplego.dock

import chat.simplex.common.simplego.dock.QuickFunctions.DEACTIVATE
import chat.simplex.common.simplego.dock.QuickFunctions.ERASE_ALL
import chat.simplex.common.simplego.dock.QuickFunctions.HINT_COUNT
import chat.simplex.common.simplego.dock.QuickFunctions.HINT_MEMORY
import chat.simplex.common.simplego.dock.QuickFunctions.LOCK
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

  private fun slots(a: DockAssignment, env: QuickEnvironment = Env()) = DockSlots(a, { QuickFunctions.available(it, env) }, { QuickFunctions.appOff(it, env) })

  @Test
  fun theRegistryHasStableIdsAndTheirApps() {
    val ids = QuickFunctions.all.map { it.id }
    assertEquals(listOf(STANDBY, DEACTIVATE, LOCK, MUTE, HINT_MEMORY, HINT_COUNT, PROFILE_B, ERASE_ALL), ids)
    assertEquals(ids.size, ids.toSet().size, "every id once")
    // The tokens of the activation format (14.15, 14.16 point 17)
    assertEquals(
      listOf(
        "simplego.incognito/standby", "simplego.incognito/deactivate", "host/lock", "host/mute", "simplego.incognito/hint_memory",
        "simplego.incognito/hint_count", "simplego.incognito/profile_b", "host/erase_all",
      ),
      ids,
    )
    assertEquals("free", QuickFunctions.FREE)
    assertTrue(ids.all { QuickFunctions.TOKEN.matches(it) }, "every id is a token")
    assertFalse(QuickFunctions.TOKEN.matches(QuickFunctions.FREE), "free is no function")
    assertEquals(listOf(PROFILE_B, ERASE_ALL), QuickFunctions.all.filter { !it.offered }.map { it.id }, "reserved, not offered")
    assertEquals(QuickFunctions.APP_INCOGNITO, QuickFunctions.byId(STANDBY)!!.appId)
    assertEquals(QuickFunctions.APP_INCOGNITO, QuickFunctions.byId(HINT_COUNT)!!.appId)
    assertNull(QuickFunctions.byId(MUTE)!!.appId, "Mute belongs to no App")
    assertEquals(QuickTap.TOGGLE, QuickFunctions.byId(MUTE)!!.tap)
    assertEquals(QuickTap.RUN, QuickFunctions.byId(DEACTIVATE)!!.tap)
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
    val noMute = Env(backends = setOf(STANDBY, DEACTIVATE))
    assertFalse(QuickFunctions.available(QuickFunctions.byId(MUTE)!!, noMute))
  }

  @Test
  fun privacyIsTheDefaultPackage() {
    val p = DockPackages.default
    assertEquals(listOf(STANDBY, DEACTIVATE, null, null), p.right)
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
      left = listOf(DEACTIVATE, null, null, STANDBY),
      doubleTap = DEACTIVATE,
      rightShown = 2,
      leftShown = 3,
      hint = CalcHint.COUNT,
    )
    val s = slots(moved)
    assertEquals(listOf(null, HINT_COUNT, MUTE, null), s.slots(DockSide.RIGHT).map { it?.id })
    assertEquals(listOf(DEACTIVATE, null, null, STANDBY), s.slots(DockSide.LEFT).map { it?.id })
    assertEquals(MUTE, s.shown(DockSide.RIGHT)!!.id)
    assertEquals(STANDBY, s.shown(DockSide.LEFT)!!.id)
    assertEquals(DEACTIVATE, s.doubleTap()!!.id)
    assertEquals(listOf(HINT_COUNT, MUTE), s.helpPages(DockSide.RIGHT).map { it.id })
    assertEquals(listOf(DEACTIVATE, STANDBY), s.helpPages(DockSide.LEFT).map { it.id })
  }

  @Test
  fun aMissingFunctionBecomesAFreeSlot() {
    val a = DockPackages.default.copy(right = listOf(STANDBY, "app.gone", PROFILE_B, DEACTIVATE), rightShown = 1)
    val s = slots(a)
    assertEquals(listOf(STANDBY, null, null, DEACTIVATE), s.slots(DockSide.RIGHT).map { it?.id }, "unknown and reserved ids are free slots")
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
    assertNull(slots(DockPackages.default.copy(doubleTap = PROFILE_B)).doubleTap(), "a reserved function of an App that is there")
  }

  @Test
  fun aDoubleTapWhoseAppIsOffLocks() {
    val off = Env(apps = emptySet())
    for (id in QuickFunctions.all.filter { it.appId != null }.map { it.id }) {
      assertEquals(LOCK, slots(DockPackages.default.copy(doubleTap = id), off).doubleTap()?.id, id)
    }
    // What belongs to the messenger itself stays, and the slots of the App are free
    assertEquals(MUTE, slots(DockPackages.default.copy(doubleTap = MUTE), off).doubleTap()!!.id)
    val s = slots(DockPackages.default, off)
    assertEquals(listOf(null, null, null, null), s.slots(DockSide.RIGHT).map { it?.id })
    // Nothing was stored: with the App back its function is back
    assertEquals(STANDBY, slots(DockPackages.default).doubleTap()!!.id)
    // Without a backend for the lock there is nothing to run
    assertNull(slots(DockPackages.default, Env(backends = setOf(STANDBY), apps = emptySet())).doubleTap())
  }

  @Test
  fun theHintsAreNamedOnTheSideTheyAreOn() {
    assertEquals(DockSide.LEFT, slots(DockPackages.default).hintSide())
    val swapped = DockPackages.default.copy(right = DockPackages.default.left, left = DockPackages.default.right)
    assertEquals(DockSide.RIGHT, slots(swapped).hintSide())
    assertNull(slots(DockPackages.default.copy(right = listOf(HINT_COUNT, null, null, null))).hintSide(), "on both sides")
    assertNull(slots(DockPackages.default.copy(left = listOf(MUTE, null, null, null))).hintSide(), "on none")
  }

  @Test
  fun theHowSaysDoubleTapOnlyForTheFunctionTheDoubleTapRuns() {
    val standby = QuickFunctions.byId(STANDBY)!!
    val deactivated = QuickFunctions.byId(DEACTIVATE)!!
    assertEquals(standby.howDoubleTap, standby.howFor(STANDBY))
    assertEquals(standby.how, standby.howFor(DEACTIVATE))
    assertEquals(deactivated.howDoubleTap, deactivated.howFor(DEACTIVATE))
    assertEquals(deactivated.how, deactivated.howFor(null))
    val mute = QuickFunctions.byId(MUTE)!!
    assertEquals(mute.how, mute.howFor(MUTE), "a function without a double tap text keeps its own")
  }

  @Test
  fun theAssignmentSurvivesItsText() {
    val a = DockAssignment(listOf(null, HINT_COUNT, MUTE, null), listOf(DEACTIVATE, null, null, STANDBY), null, 2, 3, CalcHint.MEMORY)
    assertEquals(a, DockAssignment.decode(a.encode()))
    assertEquals(DockPackages.PRIVACY, DockAssignment.decode(DockPackages.PRIVACY.encode()))
    assertEquals(
      listOf(
        "dock.package=privacy",
        "dock.right.slot1=simplego.incognito/standby",
        "dock.right.slot2=simplego.incognito/deactivate",
        "dock.right.slot3=free",
        "dock.right.slot4=free",
        "dock.left.slot1=host/mute",
        "dock.left.slot2=simplego.incognito/hint_memory",
        "dock.left.slot3=simplego.incognito/hint_count",
        "dock.left.slot4=free",
        "dock.double_tap=simplego.incognito/standby",
        "dock.right.shown=1",
        "dock.left.shown=1",
        "calc.hint=none",
      ).joinToString("\n"),
      DockPackages.PRIVACY.encode(),
    )
    // The keys in another order read the same
    assertEquals(DockPackages.PRIVACY, DockAssignment.decode(DockPackages.PRIVACY.encode().split('\n').reversed().joinToString("\n")))
    // A token of a function this build does not have is kept (it shows as a free slot)
    val unknown = DockPackages.PRIVACY.copy(right = listOf("simplego.other/thing", null, null, null))
    assertEquals(unknown, DockAssignment.decode(unknown.encode()))
  }

  @Test
  fun aBrokenTextIsNoAssignment() {
    val good = DockPackages.PRIVACY.encode()
    assertNull(DockAssignment.decode(null))
    assertNull(DockAssignment.decode(""))
    assertNull(DockAssignment.decode(good.replace("dock.package=privacy", "dock.package=loud")), "unknown package")
    assertNull(DockAssignment.decode(good.replace("dock.right.slot4=free\n", "")), "three slots")
    assertNull(DockAssignment.decode(good + "\ndock.right.slot5=free"), "a fifth slot")
    assertNull(DockAssignment.decode(good + "\ndock.left.slot1=free"), "a key twice")
    assertNull(DockAssignment.decode(good.replace("dock.right.shown=1", "dock.right.shown=0")), "slots count from 1")
    assertNull(DockAssignment.decode(good.replace("dock.left.shown=1", "dock.left.shown=5")))
    assertNull(DockAssignment.decode(good.replace("calc.hint=none", "calc.hint=loud")))
    assertNull(DockAssignment.decode(good.replace("dock.double_tap=simplego.incognito/standby", "dock.double_tap=Standby")))
    assertNull(DockAssignment.decode(good.replace("dock.left.slot1=host/mute", "dock.left.slot1=net.mute")), "an old token is no token")
    assertNull(DockAssignment.decode(good.replace("dock.left.slot1=host/mute", "dock.left.slot1=")), "an empty slot is free, not empty")
    assertNull(DockAssignment.decode(good + "\n"))
    assertNull(DockAssignment.decode("garbage"))
  }

  @Test
  fun anAssignmentStoredBeforeTheTokensIsMigrated() {
    val old = "v=1;r=lock.standby,lock.deactivated,,;l=net.mute,calc.hint_memory,calc.hint_count,;d=lock.standby;rs=0;ls=0;h=none"
    assertTrue(DockAssignment.isLegacy(old))
    assertEquals(DockPackages.PRIVACY, DockAssignment.decode(old))
    assertFalse(DockAssignment.isLegacy(DockPackages.PRIVACY.encode()))
    val moved = "v=1;r=,calc.hint_count,net.mute,;l=lock.deactivated,,,lock.standby;d=lock.deactivated;rs=2;ls=3;h=count"
    assertEquals(
      DockAssignment(listOf(null, HINT_COUNT, MUTE, null), listOf(DEACTIVATE, null, null, STANDBY), DEACTIVATE, 2, 3, CalcHint.COUNT),
      DockAssignment.decode(moved),
    )
    // An old token this build does not know becomes a free slot, the reserved ones their new tokens
    val other = DockAssignment.decode("v=1;r=lock.other,profile.b,,;l=erase.all,,,;d=lock.other;rs=0;ls=0;h=memory")!!
    assertEquals(listOf(null, PROFILE_B, null, null), other.right)
    assertEquals(listOf(ERASE_ALL, null, null, null), other.left)
    assertNull(other.doubleTap)
    assertNull(DockAssignment.decode(old.replace("rs=0", "rs=4")))
    assertNull(DockAssignment.decode(old.replace("h=none", "h=loud")))
    assertNull(DockAssignment.decode("v=2;" + old.removePrefix("v=1;")), "only version 1 is migrated")
  }

  @Test
  fun theOldNameOfDeactivateIsReadAndNeverWritten() {
    val old = DockPackages.PRIVACY.copy(doubleTap = DEACTIVATE).encode().replace("simplego.incognito/deactivate", "simplego.incognito/deactivated")
    assertTrue(DockAssignment.isOutdated(old))
    val read = DockAssignment.decode(old)!!
    assertEquals(DockPackages.PRIVACY.copy(doubleTap = DEACTIVATE), read)
    assertFalse("deactivated" in read.encode())
    assertFalse(DockAssignment.isOutdated(read.encode()))
    assertFalse(DockAssignment.isOutdated(null))
    assertNull(QuickFunctions.byId("simplego.incognito/deactivated"))
  }

  @Test
  fun choosingATileOnlyChangesWhatTheHandleShows() {
    val a = DockPackages.default.withShown(DockSide.RIGHT, 1)
    assertEquals(1, a.rightShown)
    assertEquals(DockPackages.default.right, a.right)
    assertEquals(DockPackages.default.doubleTap, a.doubleTap, "the double tap is separate from the handles")
    assertEquals(DEACTIVATE, slots(a).shown(DockSide.RIGHT)!!.id)
  }

  @Test
  fun aHintTapSwitchesThatHintOnOrOff() {
    assertEquals(CalcHint.MEMORY, CalcHint.NONE.toggled(CalcHint.MEMORY))
    assertEquals(CalcHint.NONE, CalcHint.MEMORY.toggled(CalcHint.MEMORY))
    assertEquals(CalcHint.COUNT, CalcHint.MEMORY.toggled(CalcHint.COUNT), "the other hint replaces it")
  }
}
