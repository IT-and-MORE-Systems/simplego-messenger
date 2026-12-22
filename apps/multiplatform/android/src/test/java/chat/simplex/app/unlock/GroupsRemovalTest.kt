package chat.simplex.app.unlock

import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** "Remove" of the Groups (B35b, addendum 2): every group of the open root is left, then deleted, and nothing else. */
class GroupsRemovalTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private val keys = listOf(fixtureKey("root-zero-key-for-the-tests"), fixtureKey("root-one-key-for-the-tests"))

  private fun two(): ProfileRoots = ProfileRoots(tmp.root, dbs).also {
    assertTrue(it.createUsed(0, keys[0], "First"))
    assertTrue(it.createUsed(1, keys[1], "Second"))
  }

  private fun settings(r: ProfileRoots, root: Int = 0) = AppSettings(r) { OpenRoot(root, keys[root]) }

  private fun remove(r: ProfileRoots, root: Int = 0) = assertTrue(settings(r, root).set(SgApps.GROUPS, SgAppState.ABSENT))

  private class Group(val owner: Boolean = false, var member: Boolean = true, val others: Boolean = true)

  private class Killed : Error()

  /**
   * The core as its sources have it (APILeaveGroup, APIDeleteChat): leaving puts the message into a queue that a
   * restart does not empty, and a group that is deleted by an owner who has not left it ends for all its members.
   */
  private class FakeCore(val groups: MutableMap<Long, Group>, var online: Boolean = true) : GroupsCore {
    var running = true
    var relayReached = true
    var queue = 0
    val calls = mutableListOf<String>()
    val told = mutableListOf<Long>()
    val endedForAll = mutableListOf<Long>()
    val refuses = mutableSetOf<Long>()
    var killAfter: String? = null

    private fun done(call: String) {
      calls += call
      if (call == killAfter) {
        killAfter = null
        throw Killed()
      }
    }

    override fun groups(): List<LeavableGroup>? =
      if (running) groups.map { (id, g) -> LeavableGroup(id, g.member, tells = g.member && g.others) } else null

    override fun connected() = online

    override fun leave(id: Long): Boolean {
      val g = groups[id]!!
      if (!g.member || id in refuses) return false
      g.member = false
      if (g.others) {
        told += id
        if (!relayReached) queue++
      }
      done("leave $id")
      return true
    }

    override fun delete(id: Long): Boolean {
      val g = groups[id]!!
      if (g.member) {
        if (!g.owner) return false
        endedForAll += id
      }
      groups.remove(id)
      done("delete $id")
      return true
    }

    override fun undelivered(): Int? = queue
  }

  private fun proceed(r: ProfileRoots, core: GroupsCore, root: Int = 0) = GroupsRemoval(r).proceed(root, keys[root], core)

  private fun pending(r: ProfileRoots, root: Int = 0) = GroupsRemoval(r).isPending(root, keys[root])

  @Test
  fun withNoGroupItIsDoneAtOnceAlsoWithoutANetwork() {
    val r = two()
    remove(r)
    assertTrue(pending(r))
    val core = FakeCore(mutableMapOf(), online = false)
    assertTrue(proceed(r, core))
    assertFalse(pending(r))
    assertTrue(core.calls.isEmpty())
    assertEquals(SgAppState.ABSENT, settings(r).record()!!.states[SgApps.GROUPS])
  }

  @Test
  fun oneGroupIsLeftThenDeleted() {
    val r = two()
    remove(r)
    val core = FakeCore(mutableMapOf(7L to Group()))
    assertTrue(proceed(r, core))
    assertEquals(listOf("leave 7", "delete 7"), core.calls)
    assertEquals(listOf(7L), core.told)
    assertFalse(pending(r))
  }

  @Test
  fun severalGroupsAreAllLeftAndOneThisPhoneIsNoMemberOfIsOnlyDeleted() {
    val r = two()
    remove(r)
    val core = FakeCore(mutableMapOf(1L to Group(), 2L to Group(member = false), 3L to Group(owner = true), 4L to Group(owner = true, others = false)))
    assertTrue(proceed(r, core))
    assertTrue(core.groups.isEmpty())
    assertEquals(listOf(1L, 3L), core.told)
    assertFalse("leave 2" in core.calls)
  }

  @Test
  fun aGroupThisPhoneOwnsIsNeverEndedForItsMembers() {
    val r = two()
    remove(r)
    val core = FakeCore(mutableMapOf(1L to Group(owner = true)))
    // The core refuses to leave: then it is not deleted either
    core.refuses += 1L
    assertFalse(proceed(r, core))
    assertEquals(setOf(1L), core.groups.keys)
    assertTrue(core.endedForAll.isEmpty())
    core.refuses.clear()
    assertTrue(proceed(r, core))
    assertEquals(listOf(1L), core.told)
    assertTrue(core.endedForAll.isEmpty())
  }

  @Test
  fun interruptedAnywhereItGoesOnAfterARestart() {
    for (cut in listOf("leave 1", "delete 1", "leave 2", "delete 2")) {
      tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
      val r = two()
      remove(r)
      val core = FakeCore(mutableMapOf(1L to Group(owner = true), 2L to Group())).apply { killAfter = cut }
      try {
        proceed(r, core)
        throw AssertionError("not interrupted at $cut")
      } catch (e: Killed) {}
      // A new process reads what the root says
      val again = ProfileRoots(tmp.root, dbs)
      assertTrue(cut, pending(again))
      assertEquals(setOf(SgApps.GROUPS), settings(again).record()!!.removing)
      assertFalse(cut, settings(again).set(SgApps.GROUPS, SgAppState.ACTIVE))
      assertTrue(cut, proceed(again, core))
      assertTrue(core.groups.isEmpty())
      assertEquals("each group is told once", listOf(1L, 2L), core.told)
      assertTrue(core.endedForAll.isEmpty())
      assertFalse(pending(again))
    }
  }

  @Test
  fun withoutANetworkNothingIsLeftUntilThePhoneIsConnected() {
    val r = two()
    remove(r)
    val core = FakeCore(mutableMapOf(1L to Group(), 2L to Group(others = false)), online = false)
    assertFalse(proceed(r, core))
    assertEquals("a group with nobody to tell needs no network", listOf("leave 2", "delete 2"), core.calls)
    assertTrue(core.groups[1L]!!.member)
    assertTrue(pending(r))
    // Locked and unlocked meanwhile
    val again = ProfileRoots(tmp.root, dbs)
    assertFalse(proceed(again, core))
    core.online = true
    assertTrue(proceed(again, core))
    assertEquals(listOf(1L), core.told)
    assertTrue(core.groups.isEmpty())
  }

  @Test
  fun itIsNotDoneBeforeTheMembersCanHearOfIt() {
    val r = two()
    remove(r)
    val core = FakeCore(mutableMapOf(1L to Group(), 2L to Group())).apply { relayReached = false }
    assertFalse(proceed(r, core))
    assertTrue("the groups are gone from this phone", core.groups.isEmpty())
    assertTrue(pending(r))
    core.queue = 1
    assertFalse(proceed(r, core))
    core.queue = 0
    assertTrue(proceed(r, core))
    assertFalse(pending(r))
  }

  @Test
  fun anUnknownAnswerOfTheCoreIsNotADone() {
    val r = two()
    remove(r)
    val core = object : GroupsCore by FakeCore(mutableMapOf()) {
      override fun undelivered(): Int? = null
    }
    assertFalse(proceed(r, core))
    assertFalse(proceed(r, FakeCore(mutableMapOf()).apply { running = false }))
    assertTrue(pending(r))
  }

  @Test
  fun switchedOffNoGroupIsLeft() {
    val r = two()
    assertTrue(settings(r).set(SgApps.GROUPS, SgAppState.INSTALLED))
    val core = FakeCore(mutableMapOf(1L to Group()))
    assertTrue(proceed(r, core))
    assertTrue(core.calls.isEmpty())
  }

  @Test
  fun theOtherRootAndTheOtherSettingsStay() {
    for (root in 0..1) {
      tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
      val r = two()
      r.writeState(root, keys[root], RootState(muted = true, textStep = 3, appOrder = (1..6).toList() + (1..6).toList(), vaultApp = RootState.APP_OFF))
      val other = r.recordFile(1 - root).readBytes().toList()
      remove(r, root)
      val core = FakeCore(mutableMapOf(1L to Group()))
      assertTrue("nothing is pending in the other root", proceed(r, core, 1 - root))
      assertTrue(core.calls.isEmpty())
      assertTrue(proceed(r, core, root))
      assertEquals(other, r.recordFile(1 - root).readBytes().toList())
      assertEquals(
        RootState(muted = true, textStep = 3, appOrder = (1..6).toList() + (1..6).toList(), vaultApp = RootState.APP_OFF, groupsApp = RootState.APP_REMOVED),
        r.readState(root, keys[root])
      )
    }
  }

  @Test
  fun onAgainAfterTheRemoval() {
    val r = two()
    remove(r)
    assertTrue(proceed(r, FakeCore(mutableMapOf(1L to Group()))))
    assertTrue(settings(r).set(SgApps.GROUPS, SgAppState.ACTIVE))
    assertEquals(SgAppState.ACTIVE, settings(r).record()!!.states[SgApps.GROUPS])
    // A second removal is one of its own
    remove(r)
    assertTrue(pending(r))
  }

  @Test
  fun theAnswerOfTheCoreToTheQuery() {
    assertEquals(0, GroupsLeaving.countOf("""{"type":"sQLResult","rows":["COUNT(1)","0"]}"""))
    assertEquals(12, GroupsLeaving.countOf("""{"type":"sQLResult","rows":["COUNT(1)","12"]}"""))
    for (bad in listOf(null, "", "{}", """{"rows":["COUNT(1)","0"]}""", """{"type":"cmdOk","rows":["COUNT(1)","0"]}""", """{"type":"sQLResult","rows":[]}""", """{"type":"sQLResult","rows":["COUNT(1)"]}""", """{"type":"sQLResult","rows":["COUNT(1)","x"]}""", """{"type":"sQLResult","rows":"1"}""")) assertNull("$bad", GroupsLeaving.countOf(bad))
  }
}
