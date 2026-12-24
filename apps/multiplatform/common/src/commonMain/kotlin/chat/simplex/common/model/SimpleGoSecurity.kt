package chat.simplex.common.model

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.*
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket

/** The result of the device check (hardware key attestation, Android). */
enum class DeviceCheck { PASSED, BOOTLOADER_OPEN, NOT_GRAPHENEOS, NOT_CHECKABLE }

/** The result of the notifications check: the rule of B12 in force, or notifications switched off. */
enum class NotificationsCheck { CALCULATOR_ONLY, OFF, FAILED }

/**
 * SimpleGo: what the security centre reads from the phone. The Android app sets these at start;
 * the defaults fail every check, so that nothing passes on a platform that does not set them.
 */
object SimpleGoSecurityHooks {
  /** The stored network mode is in force in the core (read back). */
  @Volatile
  var networkModeApplied: suspend () -> Boolean = { false }

  /** The lock on leaving the app and on screen off is installed. */
  @Volatile
  var lockInstalled: () -> Boolean = { false }

  @Volatile
  var notifications: () -> NotificationsCheck = { NotificationsCheck.FAILED }

  /** Blocks for the key generation: called on [Dispatchers.IO]. */
  @Volatile
  var device: () -> DeviceCheck = { DeviceCheck.NOT_CHECKABLE }
}

/** What Settings > Relays says of one relay (B36). */
enum class SimpleGoRelayState { CHECKING, REACHABLE, NOT_REACHABLE, CANT_CHECK }

/**
 * One relay of the open profile as Settings > Relays shows it: whether it carries files (XFTP) or messages
 * (SMP), its host, shortened ([simpleGoRelayHost]), and its state. Nothing else of its address is kept.
 */
data class SimpleGoRelay(val files: Boolean, val host: String, val state: SimpleGoRelayState)

/**
 * The host of a relay's [address] as the screen may show it: of an onion name the first and the last four
 * characters with "…" between them and ".onion", any other host in full. Never the fingerprint, a password or a
 * port; of several hosts the onion one, which is the one the phone uses. Empty for what is not an address.
 */
fun simpleGoRelayHost(address: String): String {
  if ('@' !in address) return ""
  val hosts = address.substringAfterLast('@').substringBefore('/').substringBefore('?').substringBefore('#')
    .split(',').map { simpleGoHostOf(it.trim()) }.filter { it.isNotEmpty() }
  val host = hosts.firstOrNull { it.lowercase().endsWith(".onion") } ?: hosts.firstOrNull() ?: return ""
  if (!host.lowercase().endsWith(".onion")) return host
  val name = host.dropLast(ONION.length).substringAfterLast('.')
  // A name this short is no onion address; all of it would be its own first and last characters
  return if (name.length > 8) name.take(4) + "…" + name.takeLast(4) + ONION else "…$ONION"
}

private const val ONION = ".onion"

/** [entry] of a host list without its port: "host:port", "[ipv6]:port" or "host". */
private fun simpleGoHostOf(entry: String): String = when {
  entry.startsWith("[") -> entry.substringBefore(']') + "]"
  entry.count { it == ':' } == 1 -> entry.substringBefore(':')
  else -> entry
}

/**
 * The rows of Settings > Relays for the [addresses] in use: with [reachable] (the result of the server test for
 * each of them, in order) and [torReady] they have their state, without it they are being checked. While Tor is
 * not ready none can be checked.
 */
fun simpleGoRelays(addresses: List<String>, reachable: List<Boolean>? = null, torReady: Boolean = true): List<SimpleGoRelay> =
  addresses.mapIndexed { i, address ->
    val state = when {
      reachable == null -> SimpleGoRelayState.CHECKING
      !torReady -> SimpleGoRelayState.CANT_CHECK
      reachable.getOrNull(i) == true -> SimpleGoRelayState.REACHABLE
      else -> SimpleGoRelayState.NOT_REACHABLE
    }
    SimpleGoRelay(address.startsWith("xftp:"), simpleGoRelayHost(address), state)
  }

/** The six checks of the security centre, in their order. */
enum class SecurityCheck { TOR, SERVERS, NETWORK_MODE, LOCK, NOTIFICATIONS, DEVICE }

/** What a finished check found; the texts belong to the screen. */
sealed class SecurityResult(val passed: Boolean) {
  object TorConnected : SecurityResult(true)
  object TorNoConnection : SecurityResult(false)
  class Servers(val reachable: Int, val total: Int) : SecurityResult(total > 0 && reachable == total)
  object ModeLocked : SecurityResult(true)
  object ModeWrong : SecurityResult(false)
  object LockOnLeave : SecurityResult(true)
  object LockMissing : SecurityResult(false)
  class Notifications(val check: NotificationsCheck) : SecurityResult(check != NotificationsCheck.FAILED)
  class Device(val check: DeviceCheck) : SecurityResult(check == DeviceCheck.PASSED)
}

/**
 * The results of the security centre, in memory only and cleared on every lock ([clear]). A run
 * goes through the checks one after the other; each one shows its spinner for at least
 * [MIN_CHECK_MS], so that the sequence reads as in the design even when a check is faster.
 * State is read and written on the main thread.
 */
object SimpleGoSecurityCentre {
  const val MIN_CHECK_MS = 420L

  /** The finished checks of this unlock. */
  val results = mutableStateOf<Map<SecurityCheck, SecurityResult>>(emptyMap())

  /** The check that runs now, or null. */
  val running = mutableStateOf<SecurityCheck?>(null)

  /** A run of all six (the security centre) is in progress. */
  val runningAll = mutableStateOf(false)

  /** Checks 1 and 2 run (the Tor page, the Relays page, or the first part of a full run). */
  val runningTor = mutableStateOf(false)

  /** The relays of the open profile with their state, for Settings > Relays; in memory only, as the results (B36). */
  val relays = mutableStateOf<List<SimpleGoRelay>>(emptyList())

  /** Whether Orbot's SOCKS port answered the last check; null before there was one. */
  val torReady = mutableStateOf<Boolean?>(null)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var job: Job? = null

  /** All six checks have results from this unlock. */
  val complete: Boolean get() = results.value.keys.containsAll(SecurityCheck.entries)

  val passedCount: Int get() = results.value.values.count { it.passed }

  /** Forgets every result and stops a run; called by the lock. */
  fun clear() {
    // Every run: one that waits for another one too
    scope.coroutineContext.cancelChildren()
    job = null
    results.value = emptyMap()
    running.value = null
    runningAll.value = false
    runningTor.value = false
    relays.value = emptyList()
    torReady.value = null
  }

  /** "Verbindung testen": all six again, one after the other. */
  fun runAll() {
    if (runningAll.value) return
    // A run of checks 1 and 2 for the settings may be in progress, possibly starting a stopped
    // chat: it is not cancelled, the full run starts when it has ended
    val previous = job?.takeIf { it.isActive }
    runningAll.value = true
    job = scope.launch {
      try {
        previous?.join()
        results.value = emptyMap()
        runningTor.value = true
        runTorAndServers()
        runningTor.value = false
        step(SecurityCheck.NETWORK_MODE) { if (SimpleGoSecurityHooks.networkModeApplied()) SecurityResult.ModeLocked else SecurityResult.ModeWrong }
        step(SecurityCheck.LOCK) { if (SimpleGoSecurityHooks.lockInstalled()) SecurityResult.LockOnLeave else SecurityResult.LockMissing }
        step(SecurityCheck.NOTIFICATIONS) { SecurityResult.Notifications(SimpleGoSecurityHooks.notifications()) }
        step(SecurityCheck.DEVICE) { SecurityResult.Device(withContext(Dispatchers.IO) { SimpleGoSecurityHooks.device() }) }
      } finally {
        running.value = null
        runningAll.value = false
        runningTor.value = false
      }
    }
  }

  /**
   * "Verbindung prüfen" of the Tor page and the check of the Relays page: checks 1 and 2, for all pages. A check
   * of the relays that runs already is used, not started a second time; behind a full run that is past it, this
   * one runs once that run has ended.
   */
  fun runTor() {
    if (runningTor.value) return
    val previous = job?.takeIf { it.isActive }
    runningTor.value = true
    relays.value = relays.value.map { it.copy(state = SimpleGoRelayState.CHECKING) }
    job = scope.launch {
      try {
        previous?.join()
        runningTor.value = true
        results.value = results.value - SecurityCheck.TOR - SecurityCheck.SERVERS
        runTorAndServers()
      } finally {
        running.value = null
        runningTor.value = false
      }
    }
  }

  /**
   * Check 1 needs the result of check 2: the route is proven only if Orbot's SOCKS port answers
   * and at least one of our servers, which are onion only, is reached through it. A stopped
   * chat is started first, the same way as "Erneut versuchen" (servers, network mode and server
   * check); if that fails, both checks fail.
   */
  private suspend fun runTorAndServers() {
    var servers: SecurityResult.Servers? = null
    var rows: List<SimpleGoRelay> = emptyList()
    step(SecurityCheck.TOR) {
      val running = chatModel.chatRunning.value == true || SimpleGoServerCheck.restartChat()
      val userId = chatModel.currentUser.value?.userId
      val list = if (running && userId != null) SimpleGoApi.getUserServers(userId)?.let(::simpleGoActiveServersOf) else null
      if (list != null) relays.value = simpleGoRelays(list)
      val socks = withContext(Dispatchers.IO) { SocksCheck.handshake(SocksCheck.HOST, SocksCheck.PORT) }
      torReady.value = socks
      val reachable = if (userId != null && list != null) testServers(userId, list) else emptyList()
      val s = SecurityResult.Servers(reachable.count { it }, list?.size ?: 0)
      servers = s
      // Without a list the rows of before say no more than that they cannot be checked
      rows = if (list != null) simpleGoRelays(list, reachable, socks) else relays.value.map { it.copy(state = SimpleGoRelayState.CANT_CHECK) }
      if (socks && s.reachable > 0) SecurityResult.TorConnected else SecurityResult.TorNoConnection
    }
    step(SecurityCheck.SERVERS) { servers ?: SecurityResult.Servers(0, 0) }
    // With the count, so that the rows and the number never disagree
    relays.value = rows
  }

  /** The existing server test of B08 for every configured SMP and XFTP server: whether each of [list] is reachable. */
  private suspend fun testServers(userId: Long, list: List<String>): List<Boolean> {
    val reachable = mutableListOf<Boolean>()
    for (address in list) {
      val ok = try {
        val failure = SimpleGoApi.testServer(userId, address)
        // Only the protocol, the test step and the kind of error: an error can carry the address
        if (failure != null) Log.e(TAG, "SimpleGoSecurityCentre: ${address.substringBefore("://")} server test failed at ${failure.testStep.name}: ${failure.testError.javaClass.simpleName}")
        failure == null
      } catch (e: Exception) {
        Log.e(TAG, "SimpleGoSecurityCentre: server test without a result")
        false
      }
      reachable += ok
    }
    return reachable
  }

  private suspend fun step(check: SecurityCheck, block: suspend () -> SecurityResult) {
    running.value = check
    val started = System.currentTimeMillis()
    val result = try {
      block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "SimpleGoSecurityCentre: ${check.name} failed: ${e.javaClass.simpleName}")
      failed(check)
    }
    val left = MIN_CHECK_MS - (System.currentTimeMillis() - started)
    if (left > 0) delay(left)
    results.value = results.value + (check to result)
  }

  private fun failed(check: SecurityCheck): SecurityResult = when (check) {
    SecurityCheck.TOR -> SecurityResult.TorNoConnection
    SecurityCheck.SERVERS -> SecurityResult.Servers(0, 0)
    SecurityCheck.NETWORK_MODE -> SecurityResult.ModeWrong
    SecurityCheck.LOCK -> SecurityResult.LockMissing
    SecurityCheck.NOTIFICATIONS -> SecurityResult.Notifications(NotificationsCheck.FAILED)
    SecurityCheck.DEVICE -> SecurityResult.Device(DeviceCheck.NOT_CHECKABLE)
  }
}

/** The addresses of the servers the profile uses (as the server list of B08 shows them). */
fun simpleGoActiveServersOf(groups: List<UserOperatorServers>): List<String> =
  groups.filter { it.operator == null || it.operator.enabled }.flatMap { g ->
    g.smpServers.filter { it.enabled && !it.deleted }.map { it.server } +
      g.xftpServers.filter { it.enabled && !it.deleted }.map { it.server }
  }

/** Whether a SOCKS5 proxy answers a handshake: the greeting with "no authentication" and "username/password". */
object SocksCheck {
  const val HOST = "127.0.0.1"
  const val PORT = 9050
  private const val TIMEOUT_MS = 3000

  fun handshake(host: String, port: Int): Boolean =
    try {
      Socket().use { s ->
        s.connect(InetSocketAddress(host, port), TIMEOUT_MS)
        s.soTimeout = TIMEOUT_MS
        s.getOutputStream().apply { write(byteArrayOf(0x05, 0x02, 0x00, 0x02)); flush() }
        isAccepted(readReply(s.getInputStream()))
      }
    } catch (e: Exception) {
      false
    }

  private fun readReply(input: InputStream): ByteArray {
    val reply = ByteArray(2)
    var n = 0
    while (n < 2) {
      val r = input.read(reply, n, 2 - n)
      if (r < 0) break
      n += r
    }
    return reply.copyOf(n)
  }

  /** Version 5 and one of the offered methods. */
  fun isAccepted(reply: ByteArray): Boolean =
    reply.size == 2 && reply[0] == 0x05.toByte() && (reply[1] == 0x00.toByte() || reply[1] == 0x02.toByte())
}
