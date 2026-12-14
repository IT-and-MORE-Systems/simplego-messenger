package chat.simplex.app.servers

import android.content.Context
import chat.simplex.app.TAG
import chat.simplex.common.model.*
import chat.simplex.common.platform.androidAppContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The network mode of the phone. Phones have one mode today, [TOR_REQUIRED]: every connection
 * goes through Orbot's SOCKS proxy at 127.0.0.1:9050, only onion hosts are used, and private
 * routing is used only for servers that are not ours (upstream's mode "unknown"). An
 * activation file sets the mode at its import ([NetworkModeStore.set]); the phone takes only
 * files with this mode until the other modes have their backend. While Mute is on
 * ([SimpleGoMute.active]) the same mode goes through [SimpleGoMute.OFFLINE_PROXY] instead, so
 * nothing connects.
 */
enum class NetworkMode(val value: String) {
  TOR_REQUIRED("tor_required");

  companion object {
    val DEFAULT = TOR_REQUIRED

    /** The mode for a stored [value]; null for a value this app does not know. */
    fun of(value: String?): NetworkMode? = entries.firstOrNull { it.value == value }
  }
}

/**
 * The one place of the stored network mode: the preferences of the built-in servers, default
 * [NetworkMode.DEFAULT]. An unknown stored value is no mode: the chat does not run with it.
 */
object NetworkModeStore {
  private const val PREF_MODE = "networkMode"

  private fun prefs() = androidAppContext.getSharedPreferences(BuiltInServers.PREFS, Context.MODE_PRIVATE)

  fun get(): NetworkMode? = NetworkMode.of(prefs().getString(PREF_MODE, NetworkMode.DEFAULT.value))

  /**
   * For the activation import, which may run in the provider before the app's own start, so
   * with its own [context]; written at once.
   */
  fun set(context: Context, mode: NetworkMode) {
    if (!context.getSharedPreferences(BuiltInServers.PREFS, Context.MODE_PRIVATE).edit().putString(PREF_MODE, mode.value).commit()) {
      throw IllegalStateException("the network mode could not be stored")
    }
  }
}

/**
 * Applies the stored network mode on every start of the chat (SimpleGoChatStart), right after
 * the built-in servers, and reads it back from the core. When it cannot be applied, the chat
 * stops again, as for the servers. The upstream screens that change the SOCKS proxy or the host
 * mode are not reachable on Android, so nothing changes the mode during a session.
 */
object NetworkModeApply {
  private val mutex = Mutex()

  /** True if the stored mode is in force in the core now (offline while muted). Logs only the result. */
  suspend fun ensureApplied(): Boolean = mutex.withLock {
    val mode = NetworkModeStore.get()
    val result = mode != null && apply(mode, SimpleGoMute.active)
    android.util.Log.i(TAG, "NetworkMode: ${if (result) "ok" else "failed"}")
    result
  }

  /** The stored mode is in force in the core, without changing anything. */
  suspend fun isApplied(): Boolean {
    val mode = NetworkModeStore.get() ?: return false
    val cfg = SimpleGoApi.getNetworkConfig() ?: return false
    return NetworkModeRules.isApplied(mode, cfg, SimpleGoMute.active)
  }

  private suspend fun apply(mode: NetworkMode, muted: Boolean): Boolean {
    val current = SimpleGoApi.getNetworkConfig() ?: return false
    if (!NetworkModeRules.isApplied(mode, current, muted)) {
      val target = NetworkModeRules.target(mode, current, muted)
      if (!SimpleGoApi.setNetworkConfig(target)) return false
    }
    val after = SimpleGoApi.getNetworkConfig() ?: return false
    if (!NetworkModeRules.isApplied(mode, after, muted)) return false
    // The app's own preferences say the same, so that the next start sets it before the chat runs; they
    // never hold the offline proxy of Mute (setNetCfg does not store the proxy)
    val prefs = ChatController.appPrefs
    prefs.networkProxy.set(NetworkModeRules.TOR_PROXY)
    ChatController.setNetCfg(after)
    return true
  }
}

/** The rules of [NetworkMode], apart from the core so that they can be tested. */
object NetworkModeRules {
  const val SOCKS_HOST = "127.0.0.1"
  const val SOCKS_PORT = 9050

  /** Orbot's SOCKS port, with the random credentials that isolate the connections of each server. */
  val TOR_PROXY = NetworkProxy(host = SOCKS_HOST, port = SOCKS_PORT, auth = NetworkProxyAuth.ISOLATE)

  /**
   * [current] with the settings of [mode]; every other setting stays as it is. [muted]: the same with
   * the offline proxy of Mute ([SimpleGoMute.OFFLINE_PROXY]) instead of Orbot.
   */
  fun target(mode: NetworkMode, current: NetCfg, muted: Boolean = false): NetCfg = when (mode) {
    NetworkMode.TOR_REQUIRED ->
      current.copy(
        socksProxy = if (muted) SimpleGoMute.OFFLINE_PROXY else TOR_PROXY.toProxyString(),
        socksMode = SocksMode.Always,
        smpProxyMode = SMPProxyMode.Unknown
      ).withOnionHosts(OnionHosts.REQUIRED)
  }

  fun isApplied(mode: NetworkMode, cfg: NetCfg, muted: Boolean = false): Boolean = when (mode) {
    NetworkMode.TOR_REQUIRED ->
      (if (muted) SimpleGoMute.isOfflineProxy(cfg.socksProxy) else isTorProxy(cfg.socksProxy)) &&
          cfg.socksMode == SocksMode.Always && cfg.onionHosts == OnionHosts.REQUIRED &&
          cfg.smpProxyMode == SMPProxyMode.Unknown
  }

  /**
   * Whether [socksProxy] (the core's form: optional "user:password@", host, optional ":port",
   * port 9050 when missing) is 127.0.0.1:9050. Credentials are allowed, any other host is not.
   */
  fun isTorProxy(socksProxy: String?): Boolean {
    val proxy = socksProxy?.substringAfterLast('@') ?: return false
    if (proxy.startsWith("[")) return false
    val host = proxy.substringBefore(':')
    val port = if (':' in proxy) proxy.substringAfter(':').toIntOrNull() ?: return false else SOCKS_PORT
    return host == SOCKS_HOST && port == SOCKS_PORT
  }
}
