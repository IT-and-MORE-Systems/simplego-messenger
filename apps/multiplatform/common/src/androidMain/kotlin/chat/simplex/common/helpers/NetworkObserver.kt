package chat.simplex.common.helpers

import android.net.*
import android.util.Log
import androidx.core.content.getSystemService
import chat.simplex.common.model.ChatModel.controller
import chat.simplex.common.model.SimpleGoConnSignal
import chat.simplex.common.model.SimpleGoConnectionStatus
import chat.simplex.common.model.SimpleGoNetworkInfo
import chat.simplex.common.model.SimpleGoSettingsHooks
import chat.simplex.common.model.UserNetworkInfo
import chat.simplex.common.model.UserNetworkType
import chat.simplex.common.platform.*
import chat.simplex.common.views.helpers.withBGApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

class NetworkObserver {
  private var prevInfo: UserNetworkInfo? = null

  // When having both mobile and Wi-Fi networks enabled with Wi-Fi being active, then disabling Wi-Fi, network reports its offline (which is true)
  // but since it will be online after switching to mobile, there is no need to inform backend about such temporary change.
  // But if it will not be online after some seconds, report it and apply required measures
  private var noNetworkJob = Job() as Job
  private var statusNoNetworkJob = Job() as Job
  private val networkCallback = object: ConnectivityManager.NetworkCallback() {
    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = networkCapabilitiesChanged(networkCapabilities)
    override fun onLost(network: Network) = networkLost()
  }
  private val connectivityManager: ConnectivityManager? = androidAppContext.getSystemService()

  // SimpleGo: the phone's own networks (not a VPN) with working internet, for the connection status
  // (B28). With Tor only, Android's state for our app is wrong both ways: outside a lockdown VPN it
  // says offline while Tor works, inside Orbot's VPN it says online in airplane mode.
  private val deviceNetworks = mutableSetOf<Network>()
  private val deviceCallback = object: ConnectivityManager.NetworkCallback() {
    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) =
      deviceNetworkChanged(network, networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
    override fun onLost(network: Network) = deviceNetworkChanged(network, false)
  }

  fun restartNetworkObserver() {
    if (connectivityManager == null) {
      Log.e(TAG, "Connectivity manager is unavailable, network observer is disabled")
      val info = UserNetworkInfo(
        networkType = UserNetworkType.OTHER,
        online = true,
      )
      prevInfo = info
      setNetworkInfo(info)
      return
    }
    try {
      connectivityManager.unregisterNetworkCallback(networkCallback)
    } catch (e: Exception) {
      // do nothing
    }
    try {
      connectivityManager.unregisterNetworkCallback(deviceCallback)
    } catch (e: Exception) {
      // do nothing
    }
    synchronized(deviceNetworks) { deviceNetworks.clear() }
    try {
      // A request without VPNs (NOT_VPN): every network of the phone itself with internet
      val request = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        .build()
      connectivityManager.registerNetworkCallback(request, deviceCallback)
    } catch (e: Exception) {
      Log.e(TAG, "Error registering the device network callback: ${e.stackTraceToString()}")
    }
    val initialCapabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
    if (initialCapabilities != null) {
      networkCapabilitiesChanged(initialCapabilities)
    } else {
      networkLost()
    }
    try {
      connectivityManager.registerDefaultNetworkCallback(networkCallback)
    } catch (e: Exception) {
      Log.e(TAG, "Error registering network callback: ${e.stackTraceToString()}")
    }
  }

  private fun networkCapabilitiesChanged(capabilities: NetworkCapabilities) {
    connectivityManager ?: return
    val info = UserNetworkInfo(
      networkType = networkTypeFromCapabilities(capabilities),
      online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
    )
    if (prevInfo != info) {
      prevInfo = info
      setNetworkInfo(info)
    }
  }

  private fun networkLost() {
    Log.d(TAG, "Network changed: lost")
    val none = UserNetworkInfo(networkType = UserNetworkType.NONE, false)
    prevInfo = none
    setNetworkInfo(none)
  }

  private fun setNetworkInfo(info: UserNetworkInfo) {
    getWakeLock(timeout = 180000)
    Log.d(TAG, "Network changed: $info")
    // SimpleGo: with the network mode "Nur Tor" the core is never told offline (SimpleGoNetworkInfo)
    val reported = SimpleGoNetworkInfo.forCore(info, SimpleGoSettingsHooks.torOnly())
    if (reported != info) Log.i(TAG, "Network changed: reported to the core as $reported, network mode tor_required")
    noNetworkJob.cancel()
    statusNetworkChanged()
    if (reported.online) {
      withBGApi {
        if (controller.hasChatCtrl() && controller.apiSetNetworkInfo(reported)) {
          chatModel.networkInfo.value = reported
        }
      }
    } else {
      noNetworkJob = withBGApi {
        delay(3000)
        if (controller.hasChatCtrl() && controller.apiSetNetworkInfo(reported)) {
          chatModel.networkInfo.value = reported
        }
      }
    }
  }

  private fun deviceNetworkChanged(network: Network, usable: Boolean) {
    val changed = synchronized(deviceNetworks) { if (usable) deviceNetworks.add(network) else deviceNetworks.remove(network) }
    if (changed) {
      Log.d(TAG, "Network changed: device networks with internet: ${synchronized(deviceNetworks) { deviceNetworks.size }}")
      statusNetworkChanged()
    }
  }

  /** SimpleGo: the connection status (B28) gets Android's own state; a loss after the same 3 s. */
  private fun statusNetworkChanged() {
    statusNoNetworkJob.cancel()
    val online = prevInfo?.online ?: true
    val device = synchronized(deviceNetworks) { deviceNetworks.isNotEmpty() }
    if (online && device) SimpleGoConnectionStatus.signal(SimpleGoConnSignal.Network(online = true, device = true))
    else statusNoNetworkJob = withBGApi {
      delay(3000)
      SimpleGoConnectionStatus.signal(SimpleGoConnSignal.Network(online = prevInfo?.online ?: true, device = synchronized(deviceNetworks) { deviceNetworks.isNotEmpty() }))
    }
  }

  private fun networkTypeFromCapabilities(capabilities: NetworkCapabilities): UserNetworkType = when {
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> UserNetworkType.ETHERNET
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> UserNetworkType.WIFI
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> UserNetworkType.CELLULAR
    else -> UserNetworkType.OTHER
  }

  companion object {
    val shared = NetworkObserver()
  }
}
