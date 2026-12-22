package chat.simplex.app

import chat.simplex.common.model.*
import chat.simplex.common.model.SimpleGoConnSignal.*
import chat.simplex.common.model.SimpleGoConnStep.*
import kotlin.test.*

/** The collector of the connection status (B28): signal to step, newest wins, GO's phase, polling, the setting. */
class SimpleGoConnectionStepsTest {
  private var t = 1_000L
  private fun collector() = SimpleGoConnCollector { t }

  private val connected = Relays(active = 3, pending = 0, hasSession = true, hasConnections = true)
  private val noSession = Relays(active = 0, pending = 3, hasSession = false, hasConnections = true)
  private val restoring = Relays(active = 0, pending = 3, hasSession = true, hasConnections = true)

  @Test
  fun beforeTheCoreStartsGoConnectsAndTheBarIsEmpty() {
    val c = collector()
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    assertNull(c.step)
    assertFalse(c.shouldPoll, "nothing to ask without a running core")
  }

  @Test
  fun theStartGoesThroughRelaySessionAndConnected() {
    val c = collector()
    c.on(CoreStarted)
    assertEquals(RELAY_CONNECTING, c.step)
    assertTrue(c.shouldPoll)
    c.on(noSession)
    assertEquals(RELAY_CONNECTING, c.step)
    c.on(restoring)
    assertEquals(SESSION_RESTORING, c.step)
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    c.on(connected)
    assertEquals(RELAY_CONNECTED, c.step)
    assertEquals(SimpleGoConnStepKind.DONE, c.step?.kind)
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase)
  }

  @Test
  fun doneStaysOneAndAHalfSecondsThenIdle() {
    val c = collector()
    c.on(CoreStarted)
    c.on(connected)
    assertEquals(t + SimpleGoConnCollector.DONE_MS, c.nextChange())
    t += SimpleGoConnCollector.DONE_MS - 1
    c.tick()
    assertEquals(RELAY_CONNECTED, c.step)
    t += 1
    c.tick()
    assertNull(c.step)
    assertNull(c.nextChange())
  }

  @Test
  fun pollingStopsWhenConnected() {
    val c = collector()
    c.on(CoreStarted)
    c.on(noSession)
    assertTrue(c.shouldPoll)
    c.on(connected)
    assertFalse(c.shouldPoll)
    // A subscription changed: one more question, which stops again when it says connected
    c.on(RelaysChanged)
    assertTrue(c.shouldPoll)
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase, "a question alone does not make GO connect")
    c.on(connected)
    assertFalse(c.shouldPoll)
  }

  @Test
  fun aLostRelayIsAReconnect() {
    val c = collector()
    c.on(CoreStarted)
    c.on(connected)
    t += 5_000
    c.on(RelaysChanged)
    c.on(restoring)
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    assertEquals(SESSION_RESTORING, c.step)
    assertTrue(c.shouldPoll)
    c.on(connected)
    assertEquals(RELAY_CONNECTED, c.step)
  }

  @Test
  fun aProfileWithoutConnectionsIsConnectedWithoutASession() {
    val c = collector()
    c.on(CoreStarted)
    c.on(Relays(active = 0, pending = 0, hasSession = false, hasConnections = false))
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase)
    assertFalse(c.shouldPoll)
    // With connections and nothing subscribed yet it is not connected
    val d = collector()
    d.on(CoreStarted)
    d.on(Relays(active = 0, pending = 0, hasSession = false, hasConnections = true))
    assertEquals(SimpleGoConnPhase.CONNECTING, d.phase)
    assertEquals(RELAY_CONNECTING, d.step)
  }

  @Test
  fun withoutNetworkGoIsOfflineAndTheBarWaitsForTheNetwork() {
    val c = collector()
    c.on(CoreStarted)
    c.on(connected)
    t += 5_000
    c.on(Network(online = false))
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
    assertEquals(NETWORK_WAIT, c.step)
    assertEquals(SimpleGoConnStepKind.WORKING, c.step?.kind)
    assertFalse(c.shouldPoll, "nothing is asked without a network")
    // The network is back: the relays are asked again
    t += 1_000
    c.on(Network(online = true))
    assertTrue(c.shouldPoll)
    c.on(noSession)
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    assertEquals(RELAY_CONNECTING, c.step)
    c.on(connected)
    assertEquals(RELAY_CONNECTED, c.step)
  }

  @Test
  fun withTorOnlyAndroidsNetworkStateDoesNotCountTorDecides() {
    val c = collector()
    c.on(TorOnly(on = true))
    // Outside a lockdown VPN: Android says offline to the app, the phone has its network
    c.on(Network(online = false, device = true))
    c.on(CoreStarted)
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    assertEquals(RELAY_CONNECTING, c.step)
    c.on(Tor(reachable = false))
    assertEquals(TOR_CONNECTING, c.step)
    assertTrue(c.shouldPoll)
    c.on(Tor(reachable = true))
    assertEquals(RELAY_CONNECTING, c.step)
    c.on(connected)
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase)
    // Without Tor only, an unreachable Tor is not a step
    val d = collector()
    d.on(CoreStarted)
    d.on(Tor(reachable = false))
    assertEquals(RELAY_CONNECTING, d.step)
  }

  @Test
  fun withTorOnlyActiveSubscriptionsWinOverTheNetworkSignal() {
    val c = collector()
    c.on(TorOnly(on = true))
    c.on(CoreStarted)
    c.on(Tor(reachable = true))
    // Android says the phone has no network of its own, but Tor works and the relays report subscriptions
    c.on(Network(online = false, device = false))
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
    assertTrue(c.shouldPoll)
    c.on(connected)
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase, "GO is not grey while the relays report active subscriptions")
    assertNotEquals(NETWORK_WAIT, c.step)
    // Without Tor only the app's network state counts as before
    val d = collector()
    d.on(CoreStarted)
    d.on(connected)
    d.on(Network(online = false, device = false))
    assertEquals(SimpleGoConnPhase.OFFLINE, d.phase)
  }

  @Test
  fun eachTextOfTheBarStaysAtLeast600Ms() {
    val h = SimpleGoBarHold { t }
    assertNull(h.offer(CONTACT_CREATING))
    assertEquals(CONTACT_CREATING, h.shown, "the first text at once")
    t += 100
    assertEquals(t - 100 + 600, h.offer(CONTACT_CONNECTING), "the next one waits")
    assertEquals(CONTACT_CREATING, h.shown)
    t += 200
    assertNotNull(h.offer(KEYS_EXCHANGING), "a newer one replaces the waiting one")
    assertEquals(CONTACT_CREATING, h.shown)
    t += 300
    assertNull(h.settle())
    assertEquals(KEYS_EXCHANGING, h.shown, "after 600 ms the newest one, the one in between is skipped")
    // Going away also waits, and coming back before the time keeps the text
    t += 50
    assertNotNull(h.offer(null))
    assertNull(h.offer(KEYS_EXCHANGING))
    assertEquals(KEYS_EXCHANGING, h.shown)
    t += 600
    assertNull(h.offer(null))
    assertNull(h.shown)
    // From an empty bar a text shows at once
    t += 10
    assertNull(h.offer(RELAY_CONNECTING))
    assertEquals(RELAY_CONNECTING, h.shown)
  }

  @Test
  fun aStoppedCoreIsOfflineWithoutATick() {
    val c = collector()
    c.on(CoreStarted)
    c.on(noSession)
    c.on(CoreStopped)
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
    assertNull(c.step, "no text for a stopped core, and no tick")
    assertFalse(c.shouldPoll)
  }

  @Test
  fun eachContactSignalIsItsStep() {
    for (step in SimpleGoConnStep.entries) {
      val c = collector()
      c.on(CoreStarted)
      c.on(connected)
      t += 10_000
      c.tick()
      c.on(SimpleGoConnSignal.Contact(step))
      assertEquals(step, c.step, step.name)
    }
  }

  @Test
  fun theNewestWins() {
    val c = collector()
    c.on(CoreStarted)
    t += 10
    c.on(SimpleGoConnSignal.Contact(CONTACT_CONNECTING))
    assertEquals(CONTACT_CONNECTING, c.step, "a contact step after the relay step")
    t += 10
    c.on(SimpleGoConnSignal.Contact(CONFIRMATION_SENDING))
    assertEquals(CONFIRMATION_SENDING, c.step)
    t += 10
    c.on(Network(online = false))
    assertEquals(NETWORK_WAIT, c.step, "a newer relay step")
    t += 10
    c.on(SimpleGoConnSignal.Contact(CONTACT_WAITING))
    assertEquals(CONTACT_WAITING, c.step)
  }

  @Test
  fun withTorOnlyThePhoneWithoutANetworkOfItsOwnIsOffline() {
    val c = collector()
    c.on(TorOnly(on = true))
    c.on(CoreStarted)
    c.on(Tor(reachable = true))
    c.on(connected)
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase)
    // Airplane mode inside Orbot's VPN: Android says online to the app, the phone has no network.
    // While the relays still report active subscriptions they win (B29); they are asked on
    t += 5_000
    c.on(Network(online = true, device = false))
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase)
    assertTrue(c.shouldPoll, "with Tor only and no network of its own the relays decide")
    // The subscriptions are gone: offline
    c.on(Relays(active = 0, pending = 3, hasSession = false, hasConnections = true))
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
    assertEquals(NETWORK_WAIT, c.step)
    assertTrue(c.shouldPoll, "asked on, so that subscriptions that come back are seen")
    // The network is back: the relays are asked again
    t += 1_000
    c.on(Network(online = true, device = true))
    assertTrue(c.shouldPoll)
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    c.on(noSession)
    assertEquals(RELAY_CONNECTING, c.step)
    c.on(connected)
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase)
    assertEquals(RELAY_CONNECTED, c.step)
    // Without Tor only, the app's own state counts again
    c.on(TorOnly(on = false))
    c.on(Network(online = false, device = true))
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
  }

  @Test
  fun aContactDoneFallsBackToTheRelayStep() {
    val c = collector()
    c.on(CoreStarted)
    c.on(noSession)
    t += 10
    c.on(SimpleGoConnSignal.Contact(CONTACT_CONNECTED))
    assertEquals(CONTACT_CONNECTED, c.step)
    t += SimpleGoConnCollector.DONE_MS
    c.tick()
    assertEquals(RELAY_CONNECTING, c.step)
  }

  @Test
  fun aNewContactGoesThroughItsStepsToConnected() {
    val c = collector()
    c.on(CoreStarted)
    c.on(connected)
    t += 10_000
    c.tick()
    for (step in listOf(CONTACT_CONNECTING, CONFIRMATION_SENDING, CONTACT_WAITING, CONTACT_CONNECTED)) {
      t += 100
      c.on(SimpleGoConnSignal.Contact(step))
      assertEquals(step, c.step)
    }
    t += SimpleGoConnCollector.DONE_MS
    c.tick()
    assertNull(c.step)
  }

  @Test
  fun aStepEndsOnlyItself() {
    val c = collector()
    c.on(SimpleGoConnSignal.Contact(CONTACT_CREATING))
    c.on(ContactEnd(setOf(CONTACT_CONNECTING)))
    assertEquals(CONTACT_CREATING, c.step)
    c.on(ContactEnd(setOf(CONTACT_CREATING)))
    assertNull(c.step)
  }

  @Test
  fun problemKinds() {
    for (step in listOf(CONTACT_UNREACHABLE, INVITATION_INVALID, CONTACT_APP_OLD, CONTACT_QUEUE_FULL)) {
      assertEquals(SimpleGoConnStepKind.PROBLEM, step.kind, step.name)
    }
    assertEquals(SimpleGoConnStepKind.WORKING, CONTACT_CHANGING_RELAY.kind, "gold in the design")
    // A problem that ends a new contact stays its time; a retry stays until resolved or the working time
    val c = collector()
    c.on(SimpleGoConnSignal.Contact(INVITATION_INVALID))
    t += SimpleGoConnCollector.PROBLEM_MS
    c.tick()
    assertNull(c.step)
    c.on(SimpleGoConnSignal.Contact(CONTACT_UNREACHABLE))
    t += SimpleGoConnCollector.PROBLEM_MS
    c.tick()
    assertEquals(CONTACT_UNREACHABLE, c.step)
    c.on(ContactEnd(setOf(CONTACT_UNREACHABLE)))
    assertNull(c.step)
  }

  @Test
  fun anErrorOfTheCoreCountsOnlyWhileANewContactIsMade() {
    val c = collector()
    c.on(ContactError(INVITATION_INVALID))
    assertNull(c.step, "an error with no new contact in progress is not shown")
    c.on(SimpleGoConnSignal.Contact(CONFIRMATION_SENDING))
    c.on(ContactError(INVITATION_INVALID))
    assertEquals(INVITATION_INVALID, c.step)
  }

  @Test
  fun aWorkingStepGivesWayAfterItsTime() {
    val c = collector()
    c.on(SimpleGoConnSignal.Contact(CONTACT_WAITING))
    assertEquals(t + SimpleGoConnCollector.WORKING_MS, c.nextChange())
    t += SimpleGoConnCollector.WORKING_MS
    c.tick()
    assertNull(c.step)
  }

  @Test
  fun theCoreStartAndStopAreSignals() {
    assertEquals(listOf<SimpleGoConnSignal>(CoreStarted), SimpleGoConnSignals.ofResponse(CC.StartChat(mainApp = true), API.Result(null, CR.ChatStarted())))
    assertEquals(listOf<SimpleGoConnSignal>(CoreStarted), SimpleGoConnSignals.ofResponse(CC.StartChat(mainApp = true), API.Result(null, CR.ChatRunning())))
    assertEquals(listOf<SimpleGoConnSignal>(CoreStopped), SimpleGoConnSignals.ofResponse(CC.ApiStopChat(), API.Result(null, CR.ChatStopped())))
    assertTrue(SimpleGoConnSignals.ofResponse(CC.StartChat(mainApp = true), API.Error(null, ChatError.ChatErrorInvalidJSON(""))).isEmpty())
  }

  @Test
  fun aNewLinkIsCreatingContactUntilTheLinkExists() {
    val cmd = CC.APIAddContact(userId = 1, incognito = false)
    assertEquals(listOf<SimpleGoConnSignal>(SimpleGoConnSignal.Contact(CONTACT_CREATING)), SimpleGoConnSignals.ofCommand(cmd))
    assertEquals(listOf<SimpleGoConnSignal>(ContactEnd(setOf(CONTACT_CREATING))), SimpleGoConnSignals.ofResponse(cmd, API.Error(null, ChatError.ChatErrorInvalidJSON(""))))
  }

  @Test
  fun theErrorsOfTheCoreAreTheDesignsProblems() {
    fun agent(e: AgentErrorType) = ChatError.ChatErrorAgent(e)
    assertEquals(INVITATION_INVALID, SimpleGoConnSignals.errorStep(agent(AgentErrorType.SMP("", SMPErrorType.AUTH()))))
    assertEquals(CONTACT_QUEUE_FULL, SimpleGoConnSignals.errorStep(agent(AgentErrorType.SMP("", SMPErrorType.QUOTA()))))
    assertEquals(CONTACT_APP_OLD, SimpleGoConnSignals.errorStep(agent(AgentErrorType.AGENT(SMPAgentError.A_VERSION))))
    assertEquals(CONTACT_APP_OLD, SimpleGoConnSignals.errorStep(ChatError.ChatErrorChat(ChatErrorType.PeerChatVRangeIncompatible)))
    assertNull(SimpleGoConnSignals.errorStep(agent(AgentErrorType.INACTIVE)))
    // As an event, only as an error during a new contact
    assertEquals(listOf<SimpleGoConnSignal>(ContactError(INVITATION_INVALID)), SimpleGoConnSignals.ofEvent(API.Error(null, agent(AgentErrorType.SMP("", SMPErrorType.AUTH())))))
    // As the response to a connect, at once
    assertEquals(
      listOf<SimpleGoConnSignal>(SimpleGoConnSignal.Contact(INVITATION_INVALID)),
      SimpleGoConnSignals.ofResponse(CC.APIConnect(1, false, CreatedConnLink("x", null)), API.Error(null, agent(AgentErrorType.SMP("", SMPErrorType.AUTH()))))
    )
  }

  @Test
  fun aSubscriptionEventAsksTheRelaysAgain() {
    assertEquals(listOf<SimpleGoConnSignal>(RelaysChanged), SimpleGoConnSignals.ofEvent(API.Result(null, CR.SubscriptionStatusEvt(SubscriptionStatus.Pending, listOf()))))
  }

  @Test
  fun withTheSettingOffTheBarIsEmptyAndGoStillShowsTheState() {
    val c = collector()
    c.barSetting = false
    c.on(CoreStarted)
    c.on(noSession)
    assertEquals(RELAY_CONNECTING, c.step)
    assertNull(c.barStep)
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    c.on(Network(online = false))
    assertNull(c.barStep)
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
    c.barSetting = true
    assertEquals(NETWORK_WAIT, c.barStep)
  }

  @Test
  fun aContactCardHasNothingToSubscribe() {
    val card = Contact.sampleData.copy(activeConn = null)
    assertFalse(SimpleGoConnSignals.subscribes(ChatInfo.Direct(card)))
    assertFalse(SimpleGoConnSignals.subscribes(ChatInfo.Direct(Contact.sampleData.copy(activeConn = Connection.sampleData.copy(connStatus = ConnStatus.Prepared)))))
    assertFalse(SimpleGoConnSignals.subscribes(ChatInfo.Local.sampleData))
    assertTrue(SimpleGoConnSignals.subscribes(ChatInfo.Direct.sampleData))
    assertTrue(SimpleGoConnSignals.subscribes(ChatInfo.ContactConnection.getSampleData()))
    assertTrue(SimpleGoConnSignals.subscribes(ChatInfo.Group.sampleData))
    assertFalse(SimpleGoConnSignals.subscribes(ChatInfo.Group(GroupInfo.sampleData.copy(membership = GroupMember.sampleData.copy(memberStatus = GroupMemberStatus.MemLeft)), groupChatScope = null)))
  }

  @Test
  fun aProfileWithOnlyAContactCardIsConnectedWithoutSubscriptions() {
    val c = collector()
    c.on(CoreStarted)
    c.on(Relays(active = 0, pending = 0, hasSession = false, hasConnections = false))
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase)
    assertEquals(RELAY_CONNECTED, c.step)
    assertFalse(c.shouldPoll)
    t += SimpleGoConnCollector.DONE_MS
    c.tick()
    assertNull(c.step)
  }

  // B34: Mute and the notes of the Dock

  @Test
  fun mutedGoIsOfflineWithItsNoteAndNothingIsAsked() {
    val c = collector()
    c.on(CoreStarted)
    c.on(connected)
    c.on(Muted(true))
    c.on(CoreStopped)
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
    assertEquals(MUTED, c.step)
    assertEquals(SimpleGoConnStepKind.NOTE, c.step?.kind)
    assertFalse(c.shouldPoll)
    // It lasts while Mute is on
    t += 60_000
    c.tick()
    assertEquals(MUTED, c.step)
    assertNull(c.nextChange(), "nothing ends by itself while muted")
  }

  @Test
  fun aStartWhileMutedStaysOffline() {
    val c = collector()
    c.on(Muted(true))
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase, "also before the core said anything")
    c.on(Network(online = false))
    assertEquals(MUTED, c.step, "Mute, not the network, is why nothing arrives")
  }

  @Test
  fun muteOffSaysSoThenTheStartFollows() {
    val c = collector()
    c.on(Muted(true))
    c.on(CoreStopped)
    t += 1000
    c.on(Muted(false))
    assertEquals(MUTE_OFF, c.step)
    assertNotEquals(SimpleGoConnPhase.CONNECTED, c.phase)
    t += 10
    c.on(CoreStarted)
    assertEquals(RELAY_CONNECTING, c.step, "the newest wins")
    assertEquals(SimpleGoConnPhase.CONNECTING, c.phase)
    t += 10
    c.on(connected)
    assertEquals(RELAY_CONNECTED, c.step)
  }

  @Test
  fun aNoteLastsAMoment() {
    val c = collector()
    c.on(CoreStarted)
    c.on(connected)
    t += 10_000
    c.tick()
    c.on(Note(HINT_ON_COUNT))
    assertEquals(HINT_ON_COUNT, c.step)
    assertEquals(SimpleGoConnPhase.CONNECTED, c.phase, "a note does not change GO")
    t += SimpleGoConnCollector.DONE_MS
    c.tick()
    assertNull(c.step)
    for (step in listOf(MUTED, MUTE_OFF, HINT_ON_MEMORY, HINT_ON_COUNT, HINT_OFF, LOCK_FIRST)) {
      assertEquals(SimpleGoConnStepKind.NOTE, step.kind, step.name)
    }
  }

  @Test
  fun withTheSettingOffTheBarSaysNothingAboutMute() {
    val c = collector()
    c.barSetting = false
    c.on(Muted(true))
    assertNull(c.barStep)
    assertEquals(SimpleGoConnPhase.OFFLINE, c.phase)
  }

  @Test
  fun theTorStepIsKnownForTheGlobe() {
    val c = collector()
    c.on(TorOnly(on = true))
    c.on(CoreStarted)
    c.on(Tor(reachable = false))
    assertTrue(c.torConnecting)
    c.on(Tor(reachable = true))
    assertFalse(c.torConnecting, "then the relay step")
    c.on(Muted(true))
    c.on(Tor(reachable = false))
    assertFalse(c.torConnecting, "muted GO shows no globe")
  }

  // The header bar (B35)

  @Test
  fun theHeaderSaysTorOnlyWhileTorReallyCarriesTheConnection() {
    val c = collector()
    c.on(TorOnly(true))
    c.on(CoreStarted)
    c.on(connected)
    assertFalse(c.torConnected, "Orbot has not answered yet")
    c.on(Tor(reachable = true))
    assertTrue(c.torConnected)
    c.on(Tor(reachable = false))
    assertFalse(c.torConnected)
    assertEquals(TOR_CONNECTING, c.headerStep)
    c.on(Tor(reachable = true))
    c.on(TorOnly(false))
    assertFalse(c.torConnected, "connected without Tor is not connected over Tor")
    assertEquals(RELAY_CONNECTED, c.headerStep)
  }

  @Test
  fun theHeaderFollowsTheRelaysNotTheContactsAndNotTheSwitchOfTheBar() {
    val c = collector()
    c.barSetting = false
    c.on(CoreStarted)
    c.on(restoring)
    assertEquals(SESSION_RESTORING, c.headerStep)
    c.on(connected)
    c.on(SimpleGoConnSignal.Contact(CONTACT_UNREACHABLE))
    t += SimpleGoConnCollector.DONE_MS + 1
    c.tick()
    assertEquals(RELAY_CONNECTED, c.headerStep, "it stays as long as the app is connected")
    c.on(Muted(true))
    assertEquals(MUTED, c.headerStep)
    assertFalse(c.torConnected)
  }

  @Test
  fun theHeaderSaysNothingWithAStoppedCore() {
    val c = collector()
    c.on(CoreStopped)
    assertNull(c.headerStep)
    assertFalse(c.torConnected)
  }
}
