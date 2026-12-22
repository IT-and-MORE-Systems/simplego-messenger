package chat.simplex.common.model

/**
 * How the status bar marks a step (ConnSteps.dc.html): a gold dot, an amber dot, or a gold tick; a note
 * (B34, Phone handover 16.8: Mute and the Dock's answers) has a grey dot.
 */
enum class SimpleGoConnStepKind { WORKING, PROBLEM, DONE, NOTE }

/**
 * The steps of the connection status bar that a signal of the app stands behind (B28). The texts
 * belong to the screen. [NETWORK_WAIT] and [TOR_CONNECTING] are the Android steps that take the place
 * of the Phone's Wi-Fi steps. "Relay change failed" has no signal on Android and is not a step.
 */
enum class SimpleGoConnStep(val kind: SimpleGoConnStepKind) {
  // Start
  NETWORK_WAIT(SimpleGoConnStepKind.WORKING),
  TOR_CONNECTING(SimpleGoConnStepKind.WORKING),
  RELAY_CONNECTING(SimpleGoConnStepKind.WORKING),
  SESSION_RESTORING(SimpleGoConnStepKind.WORKING),
  RELAY_CONNECTED(SimpleGoConnStepKind.DONE),
  // New contact
  CONTACT_CREATING(SimpleGoConnStepKind.WORKING),
  INVITATION_RECEIVED(SimpleGoConnStepKind.WORKING),
  CONTACT_CONNECTING(SimpleGoConnStepKind.WORKING),
  KEYS_EXCHANGING(SimpleGoConnStepKind.WORKING),
  CONFIRMATION_SENDING(SimpleGoConnStepKind.WORKING),
  CONTACT_WAITING(SimpleGoConnStepKind.WORKING),
  CONTACT_CONNECTED(SimpleGoConnStepKind.DONE),
  // Problems ("Contact is changing relay" is gold in the design: the contact works on it)
  CONTACT_UNREACHABLE(SimpleGoConnStepKind.PROBLEM),
  CONTACT_CHANGING_RELAY(SimpleGoConnStepKind.WORKING),
  INVITATION_INVALID(SimpleGoConnStepKind.PROBLEM),
  CONTACT_APP_OLD(SimpleGoConnStepKind.PROBLEM),
  CONTACT_QUEUE_FULL(SimpleGoConnStepKind.PROBLEM),
  // Notes of the Dock (B34, 16.2): Mute lasts while it is on; the others are answers to a tap
  MUTED(SimpleGoConnStepKind.NOTE),
  MUTE_OFF(SimpleGoConnStepKind.NOTE),
  HINT_ON_MEMORY(SimpleGoConnStepKind.NOTE),
  HINT_ON_COUNT(SimpleGoConnStepKind.NOTE),
  HINT_OFF(SimpleGoConnStepKind.NOTE),
  LOCK_FIRST(SimpleGoConnStepKind.NOTE);

  companion object {
    /** The steps of a new contact while it is being made; an error of the core during one of them is shown. */
    val NEW_CONTACT_WORKING = setOf(CONTACT_CREATING, INVITATION_RECEIVED, CONTACT_CONNECTING, KEYS_EXCHANGING, CONFIRMATION_SENDING, CONTACT_WAITING)
  }
}

/** What GO shows: the app as a whole connects, is connected, or has no network. */
enum class SimpleGoConnPhase { CONNECTING, CONNECTED, OFFLINE }

/** A signal of the app, in the words of the collector. */
sealed class SimpleGoConnSignal {
  /**
   * Android's own network state (not the one reported to the core): [online] is the state Android
   * gives our app, [device] whether the phone has a network of its own (not a VPN) with working
   * internet. With Tor only, the app's state is wrong both ways (outside a lockdown VPN Android says
   * offline while Tor works; inside Orbot's VPN it says online in airplane mode), so [device] counts.
   */
  data class Network(val online: Boolean, val device: Boolean = online) : SimpleGoConnSignal()

  /** The network mode is "Nur Tor": the phone's own networks count, not the app's; Tor (Orbot) decides. */
  data class TorOnly(val on: Boolean) : SimpleGoConnSignal()

  /** The Tor check of the security centre: Orbot's SOCKS port answers or not. */
  data class Tor(val reachable: Boolean) : SimpleGoConnSignal()

  /** ChatStarted or ChatRunning. */
  object CoreStarted : SimpleGoConnSignal()

  /** ChatStopped. */
  object CoreStopped : SimpleGoConnSignal()

  /**
   * The answer to "subscriptions total" (AgentSubsTotal): [active] and [pending] subscriptions, whether
   * a session to a relay is open, and whether the profile has connections at all (the chat list).
   */
  data class Relays(val active: Int, val pending: Int, val hasSession: Boolean, val hasConnections: Boolean) : SimpleGoConnSignal()

  /** A subscription of a connection changed (a subscription status event of the core): ask again. */
  object RelaysChanged : SimpleGoConnSignal()

  /** A step of a contact: the newest wins. */
  data class Contact(val step: SimpleGoConnStep) : SimpleGoConnSignal()

  /** A step of a contact ended without a step of its own: it goes, if it is one of [steps]. */
  data class ContactEnd(val steps: Set<SimpleGoConnStep>) : SimpleGoConnSignal()

  /** An error of the core that is shown only while a new contact is being made. */
  data class ContactError(val step: SimpleGoConnStep) : SimpleGoConnSignal()

  /** Mute of the open root (B34): offline while it is on, with its note in the bar. */
  data class Muted(val on: Boolean) : SimpleGoConnSignal()

  /** An answer of the Dock to a tap (B34): a note for a moment. */
  data class Note(val step: SimpleGoConnStep) : SimpleGoConnSignal()
}

/**
 * What the status bar shows (B29): each text stays at least [MIN_MS] before the next one replaces it, so
 * that a short step (creating a contact) can be read. Display only: the collector and the connection
 * are not slowed. [now] gives the time in milliseconds. Not thread-safe: the caller keeps it on one thread.
 */
class SimpleGoBarHold(private val now: () -> Long) {
  /** The step on screen. */
  var shown: SimpleGoConnStep? = null
    private set

  /** The step the collector wants on screen. */
  var wanted: SimpleGoConnStep? = null
    private set

  private var shownAt = 0L

  /** The collector wants [step]: shown at once, or after the step on screen has had its time. Returns when to [settle], or null. */
  fun offer(step: SimpleGoConnStep?): Long? {
    wanted = step
    return settle()
  }

  /** Shows the wanted step if the one on screen has had its time; else returns when to call again. */
  fun settle(): Long? {
    if (wanted == shown) return null
    val t = now()
    if (shown != null && t - shownAt < MIN_MS) return shownAt + MIN_MS
    shown = wanted
    shownAt = t
    return null
  }

  companion object {
    const val MIN_MS = 600L
  }
}

/**
 * The connection status of B28: turns the signals of the app into the step the status bar shows and
 * the phase GO shows. Plain logic without platform types; [now] gives the time in milliseconds.
 *
 * - The relay layer (network, Tor, core, relay sessions) gives a lasting step while the app connects,
 *   and "Relay connected" for [DONE_MS] when it got there after a step was shown.
 * - A contact step lasts until a newer one replaces it or it ends: done after [DONE_MS], a problem
 *   after [PROBLEM_MS], a working step or a retry after [WORKING_MS] without a newer signal (the bar
 *   then gives way; nothing is claimed).
 * - The newest of the two is shown. With the setting off, the bar shows nothing; GO is unchanged.
 *
 * Not thread-safe: the caller keeps it on one thread.
 */
class SimpleGoConnCollector(private val now: () -> Long) {
  private var torOnly = false
  private var networkOnline = true
  private var deviceOnline = true
  private var torReachable: Boolean? = null
  private var core: Boolean? = null
  private var relays: SimpleGoConnSignal.Relays? = null
  private var relayCheck = false
  private var muted = false

  private var relayStep: SimpleGoConnStep? = null
  private var relayStepAt = 0L
  private var relayDoneAt: Long? = null

  private var event: SimpleGoConnStep? = null
  private var eventAt = 0L

  /** The setting "Connection status" of the open profile. */
  var barSetting: Boolean = true

  fun on(signal: SimpleGoConnSignal) {
    when (signal) {
      is SimpleGoConnSignal.Network -> {
        val was = online
        networkOnline = signal.online
        deviceOnline = signal.device
        networkChanged(was)
      }
      is SimpleGoConnSignal.TorOnly -> {
        val was = online
        torOnly = signal.on
        networkChanged(was)
      }
      is SimpleGoConnSignal.Tor -> torReachable = signal.reachable
      SimpleGoConnSignal.CoreStarted -> {
        if (core != true) relays = null
        core = true
        relayCheck = true
      }
      SimpleGoConnSignal.CoreStopped -> {
        core = false
        relays = null
        relayCheck = false
      }
      is SimpleGoConnSignal.Relays -> {
        relays = signal
        if (relaysConnected(signal)) relayCheck = false
      }
      SimpleGoConnSignal.RelaysChanged -> relayCheck = true
      is SimpleGoConnSignal.Contact -> setEvent(signal.step)
      is SimpleGoConnSignal.ContactEnd -> if (event in signal.steps) event = null
      is SimpleGoConnSignal.ContactError -> if (event in SimpleGoConnStep.NEW_CONTACT_WORKING) setEvent(signal.step)
      is SimpleGoConnSignal.Muted -> {
        val was = muted
        muted = signal.on
        if (was && !signal.on) setEvent(SimpleGoConnStep.MUTE_OFF)
      }
      is SimpleGoConnSignal.Note -> setEvent(signal.step)
    }
    update()
  }

  /** Ends what has run its time; called at [nextChange]. */
  fun tick() = update()

  /** What GO shows. */
  val phase: SimpleGoConnPhase
    get() = when {
      muted -> SimpleGoConnPhase.OFFLINE
      core == false -> SimpleGoConnPhase.OFFLINE
      !online -> SimpleGoConnPhase.OFFLINE
      core == null -> SimpleGoConnPhase.CONNECTING
      torOnly && torReachable == false -> SimpleGoConnPhase.CONNECTING
      relays?.let(::relaysConnected) == true -> SimpleGoConnPhase.CONNECTED
      else -> SimpleGoConnPhase.CONNECTING
    }

  /** GO connects and the Tor step is the current step (on Android: waiting for Orbot); B34, the violet globe. */
  val torConnecting: Boolean get() = phase == SimpleGoConnPhase.CONNECTING && currentRelayStep() == SimpleGoConnStep.TOR_CONNECTING

  /** The step to show, the newest one, whatever the setting says. */
  val step: SimpleGoConnStep?
    get() {
      val t = now()
      val relay = relayStep ?: relayDoneAt?.takeIf { t - it < DONE_MS }?.let { SimpleGoConnStep.RELAY_CONNECTED }
      val relayAt = if (relayStep != null) relayStepAt else relayDoneAt ?: 0L
      val ev = event?.takeIf { t < eventAt + lifetime(it) }
      return when {
        relay == null -> ev
        ev == null -> relay
        eventAt >= relayAt -> ev
        else -> relay
      }
    }

  /** The step the status bar shows: none with the setting off. */
  val barStep: SimpleGoConnStep? get() = if (barSetting) step else null

  /** Connected through Tor (Orbot): the mode is Tor only, Orbot answered and the relays are connected. */
  val torConnected: Boolean get() = torOnly && torReachable == true && phase == SimpleGoConnPhase.CONNECTED

  /**
   * The step of the header bar (template release 1): the relay layer only, as long as it lasts, and "Relay
   * connected" while connected. Null while nothing is known, and with a stopped core. The setting of the
   * status bar does not touch it.
   */
  val headerStep: SimpleGoConnStep?
    get() = currentRelayStep() ?: SimpleGoConnStep.RELAY_CONNECTED.takeIf { phase == SimpleGoConnPhase.CONNECTED }

  /**
   * The relays are asked (subscriptions total, at most once a second, by the caller) only while the app
   * connects with a running core, or after a signal that their state may have changed; never once
   * connected. With Tor only and no network of the phone's own they are asked on, because then their
   * active subscriptions decide whether the app is online (B29).
   */
  val shouldPoll: Boolean
    get() = !muted && core == true && (relayCheck || phase == SimpleGoConnPhase.CONNECTING || (torOnly && !deviceOnline))

  /** The next time something ends by itself, or null. */
  fun nextChange(): Long? {
    val t = now()
    val times = listOfNotNull(
      relayDoneAt?.plus(DONE_MS)?.takeIf { relayStep == null && it > t },
      event?.let { eventAt + lifetime(it) }?.takeIf { it > t },
    )
    return times.minOrNull()
  }

  /**
   * The network that counts: with Tor only the phone's own networks, else the app's state. With Tor
   * only, active subscriptions at the relays win over the network signal (Sascha, B29): while the relays
   * report them, the app is online whatever Android says about the network.
   */
  private val online: Boolean get() = if (torOnly) deviceOnline || relaysActive else networkOnline

  private val relaysActive: Boolean get() = relays?.let { it.active > 0 } == true

  private fun networkChanged(was: Boolean) {
    // The relays are asked again once the network is back; what they said before it went is old
    if (online && !was) relayCheck = true
    if (!online) relays = null
  }

  private fun setEvent(step: SimpleGoConnStep) {
    event = step
    eventAt = now()
  }

  private fun relaysConnected(r: SimpleGoConnSignal.Relays): Boolean {
    val total = r.active + r.pending
    return (r.hasSession && (r.active > 0 || total == 0)) || (total == 0 && !r.hasConnections)
  }

  private fun currentRelayStep(): SimpleGoConnStep? = when {
    muted -> SimpleGoConnStep.MUTED
    core == false -> null
    !online -> SimpleGoConnStep.NETWORK_WAIT
    core == null -> null
    torOnly && torReachable == false -> SimpleGoConnStep.TOR_CONNECTING
    relays?.let(::relaysConnected) == true -> null
    relays?.hasSession == true -> SimpleGoConnStep.SESSION_RESTORING
    else -> SimpleGoConnStep.RELAY_CONNECTING
  }

  private fun update() {
    val t = now()
    val next = currentRelayStep()
    if (next != relayStep) {
      if (next == null) {
        // "Relay connected" only when it got there; not when the core stopped
        relayDoneAt = if (relayStep != null && phase == SimpleGoConnPhase.CONNECTED) t else null
      } else {
        relayDoneAt = null
        relayStepAt = t
      }
      relayStep = next
    }
    val ev = event
    if (ev != null && t >= eventAt + lifetime(ev)) event = null
  }

  private fun lifetime(step: SimpleGoConnStep): Long = when {
    step.kind == SimpleGoConnStepKind.DONE || step.kind == SimpleGoConnStepKind.NOTE -> DONE_MS
    step == SimpleGoConnStep.CONTACT_UNREACHABLE -> WORKING_MS
    step.kind == SimpleGoConnStepKind.PROBLEM -> PROBLEM_MS
    else -> WORKING_MS
  }

  companion object {
    /** The tick stays 1.5 s, then the bar slides back (design). */
    const val DONE_MS = 1500L

    /** A problem that ends a new contact stays this long. */
    const val PROBLEM_MS = 6000L

    /** A working step or a retry without a newer signal gives way after this long. */
    const val WORKING_MS = 60_000L
  }
}
