package chat.simplex.common.model

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.*
import kotlinx.coroutines.*

/**
 * The signals of the core for the connection status (B28): which command, response or event of the
 * core is which signal of [SimpleGoConnCollector]. Plain mapping without platform types.
 */
object SimpleGoConnSignals {
  private val creating = setOf(SimpleGoConnStep.CONTACT_CREATING)
  private val connecting = setOf(SimpleGoConnStep.CONTACT_CONNECTING)
  private val delivery = setOf(SimpleGoConnStep.CONTACT_UNREACHABLE, SimpleGoConnStep.CONTACT_QUEUE_FULL)

  /** A command, before it is sent: the app starts a new contact. */
  fun ofCommand(cmd: CC): List<SimpleGoConnSignal> = when (cmd) {
    is CC.APIAddContact, is CC.APIPrepareContact, is CC.ApiAcceptContact -> listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_CREATING))
    is CC.APIConnect, is CC.APIConnectPreparedContact, is CC.ApiConnectContactViaAddress -> listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_CONNECTING))
    else -> emptyList()
  }

  /** The response to a command. */
  fun ofResponse(cmd: CC, r: API): List<SimpleGoConnSignal> {
    val res = r.result
    val err = (r as? API.Error)?.err
    return when (cmd) {
      is CC.StartChat -> if (res is CR.ChatStarted || res is CR.ChatRunning) listOf(SimpleGoConnSignal.CoreStarted) else emptyList()
      is CC.ApiStopChat -> if (res is CR.ChatStopped) listOf(SimpleGoConnSignal.CoreStopped) else emptyList()
      // The link exists, or the contact is prepared: nothing connects yet
      is CC.APIAddContact, is CC.APIPrepareContact -> ended(creating, err)
      is CC.ApiAcceptContact ->
        if (res is CR.AcceptingContactRequest) listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_CONNECTING)) else ended(creating, err)
      is CC.APIConnect -> when (res) {
        is CR.SentConfirmation -> listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONFIRMATION_SENDING))
        is CR.SentInvitation -> listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_WAITING))
        else -> ended(connecting, err)
      }
      is CC.APIConnectPreparedContact -> when (res) {
        // A one-time link sends the confirmation; an address sends a request and waits for the contact
        is CR.StartedConnectionToContact ->
          if (res.contact.preparedContact?.uiConnLinkType == ConnectionMode.Con) listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_WAITING))
          else listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONFIRMATION_SENDING))
        else -> ended(connecting, err)
      }
      is CC.ApiConnectContactViaAddress ->
        if (res is CR.SentInvitationToContact) listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_WAITING)) else ended(connecting, err)
      else -> emptyList()
    }
  }

  /** An event of the core. */
  fun ofEvent(msg: API): List<SimpleGoConnSignal> {
    if (msg is API.Error) return errorStep(msg.err)?.let { listOf(SimpleGoConnSignal.ContactError(it)) } ?: emptyList()
    return when (val r = msg.result) {
      is CR.ReceivedContactRequest -> listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.INVITATION_RECEIVED))
      is CR.ContactConnecting -> contact(r.contact, SimpleGoConnStep.KEYS_EXCHANGING)
      is CR.ContactSndReady -> contact(r.contact, SimpleGoConnStep.CONTACT_WAITING)
      is CR.ContactConnected -> contact(r.contact, SimpleGoConnStep.CONTACT_CONNECTED)
      // Snd: the contact changes the queue this phone sends to (Subscriber: QDSnd is the contact's change)
      is CR.ContactSwitch -> when {
        r.switchProgress.queueDirection != QueueDirection.Snd -> emptyList()
        r.switchProgress.switchPhase == SwitchPhase.Completed -> listOf(SimpleGoConnSignal.ContactEnd(setOf(SimpleGoConnStep.CONTACT_CHANGING_RELAY)))
        else -> listOf(SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_CHANGING_RELAY))
      }
      is CR.ChatItemsStatusesUpdated -> r.chatItems.mapNotNull { deliveryOf(it) }.lastOrNull()?.let { listOf(it) } ?: emptyList()
      is CR.SubscriptionStatusEvt -> listOf(SimpleGoConnSignal.RelaysChanged)
      else -> emptyList()
    }
  }

  /**
   * A chat whose connection the core subscribes at a relay: a contact with a connection, a pending
   * contact, a group this profile is still a member of. A contact card (a contact that has only an
   * address, no connection), a prepared contact and a note folder have nothing to subscribe.
   */
  fun subscribes(chat: ChatInfo): Boolean = when (chat) {
    is ChatInfo.Direct -> chat.contact.activeConn?.connStatus.let { it != null && it !is ConnStatus.Prepared && it !is ConnStatus.Deleted }
    is ChatInfo.ContactConnection -> chat.contactConnection.pccConnStatus.let { it !is ConnStatus.Prepared && it !is ConnStatus.Deleted }
    is ChatInfo.Group -> chat.groupInfo.membership.memberCurrent
    else -> false
  }

  /** The problem step of an error of the core, if it is one of the design's. */
  fun errorStep(e: ChatError): SimpleGoConnStep? = when {
    e is ChatError.ChatErrorAgent && e.agentError is AgentErrorType.SMP && (e.agentError as AgentErrorType.SMP).smpErr is SMPErrorType.AUTH -> SimpleGoConnStep.INVITATION_INVALID
    e is ChatError.ChatErrorAgent && e.agentError is AgentErrorType.SMP && (e.agentError as AgentErrorType.SMP).smpErr is SMPErrorType.QUOTA -> SimpleGoConnStep.CONTACT_QUEUE_FULL
    e is ChatError.ChatErrorAgent && e.agentError is AgentErrorType.AGENT && (e.agentError as AgentErrorType.AGENT).agentErr is SMPAgentError.A_VERSION -> SimpleGoConnStep.CONTACT_APP_OLD
    e is ChatError.ChatErrorChat && e.errorType is ChatErrorType.PeerChatVRangeIncompatible -> SimpleGoConnStep.CONTACT_APP_OLD
    else -> null
  }

  private fun ended(steps: Set<SimpleGoConnStep>, err: ChatError?): List<SimpleGoConnSignal> {
    val problem = err?.let(::errorStep)
    return if (problem != null) listOf(SimpleGoConnSignal.Contact(problem)) else listOf(SimpleGoConnSignal.ContactEnd(steps))
  }

  private fun contact(c: Contact, step: SimpleGoConnStep): List<SimpleGoConnSignal> =
    if (c.directOrUsed) listOf(SimpleGoConnSignal.Contact(step)) else emptyList()

  /** A message to a contact: the relay retries (warning), its queue is full, or it went out. */
  private fun deliveryOf(item: AChatItem): SimpleGoConnSignal? {
    if (item.chatInfo !is ChatInfo.Direct || item.chatItem.chatDir !is CIDirection.DirectSnd) return null
    return when (val s = item.chatItem.meta.itemStatus) {
      is CIStatus.SndWarning ->
        if (s.agentError is SndError.Quota) SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_QUEUE_FULL)
        else SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_UNREACHABLE)
      is CIStatus.CISSndError ->
        if (s.agentError is SndError.Quota) SimpleGoConnSignal.Contact(SimpleGoConnStep.CONTACT_QUEUE_FULL)
        else SimpleGoConnSignal.ContactEnd(delivery)
      is CIStatus.SndSent, is CIStatus.SndRcvd -> SimpleGoConnSignal.ContactEnd(delivery)
      else -> null
    }
  }
}

/**
 * The connection status of the phone (B28): the collector with the signals of the app, for GO and the
 * status bar. The Android app switches it on ([enabled]) and gives the setting of the open profile; on
 * the desktop it stays off and nothing is collected. The relays are asked (subscriptions total) only
 * while the app connects, at most once a second and only while the app is in front, and no more once
 * connected. State is written on the main thread.
 */
object SimpleGoConnectionStatus {
  /** Set by the Android app at start. */
  @Volatile
  var enabled = false

  /** The setting of the open profile, from its sealed record; set by the Android app. Called off the main thread. */
  @Volatile
  var readBarSetting: () -> Boolean = { true }

  /** Stores the setting in the open profile's record; true if it was stored. Called off the main thread. */
  @Volatile
  var writeBarSetting: (Boolean) -> Boolean = { false }

  /** What GO shows. */
  val phase = mutableStateOf(SimpleGoConnPhase.CONNECTING)

  /** The connecting GO shows is the Tor step (B34: the globe turns violet then). */
  val torStep = mutableStateOf(false)

  /** Connected through Tor, as the header bar says it. */
  val torConnected = mutableStateOf(false)

  /** What the header bar says in any other state. */
  val headerStep = mutableStateOf<SimpleGoConnStep?>(null)

  /** What the status bar shows: nothing with the setting off. */
  val barStep = mutableStateOf<SimpleGoConnStep?>(null)

  /** The setting "Connection status" of the open profile. */
  val barSetting = mutableStateOf(true)

  private val collector = SimpleGoConnCollector { System.currentTimeMillis() }
  private val barHold = SimpleGoBarHold { System.currentTimeMillis() }
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var pollJob: Job? = null
  private var tickJob: Job? = null
  private var holdJob: Job? = null

  fun signal(s: SimpleGoConnSignal) {
    if (!enabled) return
    scope.launch { apply(s) }
  }

  /** An answer of the Dock to a tap (B34), for a moment in the bar. */
  fun note(step: SimpleGoConnStep) = signal(SimpleGoConnSignal.Note(step))

  /** Before a command is sent to the core (only the app's own core, not a remote host or another store). */
  fun command(cmd: CC) {
    if (!enabled) return
    SimpleGoConnSignals.ofCommand(cmd).forEach(::signal)
  }

  fun response(cmd: CC, r: API) {
    if (!enabled) return
    SimpleGoConnSignals.ofResponse(cmd, r).forEach(::signal)
  }

  fun event(msg: API) {
    if (!enabled || msg.rhId != null) return
    SimpleGoConnSignals.ofEvent(msg).forEach(::signal)
  }

  /** Reads the setting of the open profile again; called when the main screen appears after an unlock. */
  fun refreshSetting() {
    if (!enabled) return
    scope.launch {
      val on = withContext(Dispatchers.IO) { runCatching { readBarSetting() }.getOrDefault(true) }
      collector.barSetting = on
      barSetting.value = on
      publish()
    }
  }

  /** The switch in the settings: stored in the open profile, then in force. */
  fun setBarSetting(on: Boolean) {
    if (!enabled) return
    scope.launch {
      val stored = withContext(Dispatchers.IO) { runCatching { writeBarSetting(on) }.getOrDefault(false) }
      if (!stored) {
        Log.e(TAG, "SimpleGoConnectionStatus: the setting could not be stored")
        return@launch
      }
      collector.barSetting = on
      barSetting.value = on
      publish()
    }
  }

  private fun apply(s: SimpleGoConnSignal) {
    collector.on(s)
    publish()
    if (collector.shouldPoll) startPolling()
  }

  private fun publish() {
    phase.value = collector.phase
    torStep.value = collector.torConnecting
    torConnected.value = collector.torConnected
    headerStep.value = collector.headerStep
    showBar(collector.barStep)
    tickJob?.cancel()
    val next = collector.nextChange() ?: return
    tickJob = scope.launch {
      delay((next - System.currentTimeMillis()).coerceAtLeast(0))
      collector.tick()
      publish()
    }
  }

  /** The status bar shows [step] once the text on screen has stood its minimum time (B29). */
  private fun showBar(step: SimpleGoConnStep?) {
    holdJob?.cancel()
    val again = barHold.offer(step)
    barStep.value = barHold.shown
    if (again != null) {
      holdJob = scope.launch {
        delay((again - System.currentTimeMillis()).coerceAtLeast(0))
        showBar(barHold.wanted)
      }
    }
  }

  private fun startPolling() {
    if (pollJob?.isActive == true) return
    pollJob = scope.launch {
      while (isActive && collector.shouldPoll) {
        if (isAppVisibleAndFocused()) poll()
        delay(1000)
      }
    }
  }

  private suspend fun poll() {
    val torOnly = SimpleGoSettingsHooks.torOnly()
    apply(SimpleGoConnSignal.TorOnly(torOnly))
    // The Tor check of the security centre: Orbot's SOCKS port
    if (torOnly) apply(SimpleGoConnSignal.Tor(withContext(Dispatchers.IO) { SocksCheck.handshake(SocksCheck.HOST, SocksCheck.PORT) }))
    val ctrl = chatModel.controller
    if (chatModel.chatRunning.value != true || chatModel.currentUser.value == null || !ctrl.hasChatCtrl()) return
    val r = ctrl.getAgentSubsTotal(null) ?: return
    apply(SimpleGoConnSignal.Relays(r.first.ssActive, r.first.ssPending, r.second, hasConnections()))
  }

  /** The profile has connections to subscribe; a profile with only a contact card has none. */
  private fun hasConnections(): Boolean =
    chatModel.chats.value.any { SimpleGoConnSignals.subscribes(it.chatInfo) }
}
