package chat.simplex.common.model

/**
 * SimpleGo: the network state the app reports to the core. Under "block connections without
 * VPN" our messenger stays outside the VPN and reaches Tor through Orbot's SOCKS port over
 * loopback, while Android reports no usable network to it. Reported to the core as offline, that
 * would hold every subscription, command and message delivery for up to 30 minutes
 * (waitForUserNetwork of the agent). With the network mode "Nur Tor" the connection itself
 * decides whether Tor works: offline is reported as online, and the core's own retries and the
 * security centre handle a real loss of the connection. Every other network mode reports
 * Android's state unchanged, as upstream.
 */
object SentinelNetworkInfo {
  /** What the core gets for Android's [info]. */
  fun forCore(info: UserNetworkInfo, torOnly: Boolean): UserNetworkInfo =
    if (!torOnly || info.online) {
      info
    } else {
      // NONE would also give the slow network config of the core; OTHER is its start value
      UserNetworkInfo(networkType = if (info.networkType == UserNetworkType.NONE) UserNetworkType.OTHER else info.networkType, online = true)
    }
}
