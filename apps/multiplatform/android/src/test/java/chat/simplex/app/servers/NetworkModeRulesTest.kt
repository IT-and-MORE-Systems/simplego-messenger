package chat.simplex.app.servers

import chat.simplex.common.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkModeRulesTest {
  private val upstream = NetCfg.defaults

  @Test
  fun storedValues() {
    assertEquals(NetworkMode.TOR_REQUIRED, NetworkMode.of("tor_required"))
    assertEquals(NetworkMode.TOR_REQUIRED, NetworkMode.DEFAULT)
    assertNull(NetworkMode.of("public"))
    assertNull(NetworkMode.of(null))
    assertNull(NetworkMode.of(""))
  }

  @Test
  fun targetIsAppliedAndKeepsTheOtherSettings() {
    val current = upstream.copy(sessionMode = TransportSessionMode.Entity, smpPingCount = 5)
    val target = NetworkModeRules.target(NetworkMode.TOR_REQUIRED, current)
    assertTrue(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, target))
    assertEquals(OnionHosts.REQUIRED, target.onionHosts)
    assertEquals(SocksMode.Always, target.socksMode)
    assertEquals(SMPProxyMode.Unknown, target.smpProxyMode)
    assertEquals(current.smpProxyFallback, target.smpProxyFallback)
    assertEquals(TransportSessionMode.Entity, target.sessionMode)
    assertEquals(5, target.smpPingCount)
    assertEquals(current.tcpTimeout, target.tcpTimeout)
  }

  @Test
  fun mutedTargetGoesNowhereAndKeepsTheMode() {
    val current = upstream.copy(sessionMode = TransportSessionMode.Entity, smpPingCount = 5)
    val muted = NetworkModeRules.target(NetworkMode.TOR_REQUIRED, current, muted = true)
    assertEquals(SimpleGoMute.OFFLINE_PROXY, muted.socksProxy)
    assertEquals(SocksMode.Always, muted.socksMode)
    assertEquals(OnionHosts.REQUIRED, muted.onionHosts)
    assertEquals(SMPProxyMode.Unknown, muted.smpProxyMode)
    assertEquals(TransportSessionMode.Entity, muted.sessionMode)
    assertTrue(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, muted, muted = true))
    // The muted network is not the mode, and the mode is not the muted network
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, muted))
    val online = NetworkModeRules.target(NetworkMode.TOR_REQUIRED, current)
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, online, muted = true))
    // Muted with any other setting off the mode still fails
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, muted.copy(socksMode = SocksMode.Onion), muted = true))
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, muted.withOnionHosts(OnionHosts.PREFER), muted = true))
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, muted.copy(socksProxy = null), muted = true))
  }

  @Test
  fun offlineProxyForms() {
    assertEquals(SimpleGoMute.OFFLINE_PROXY, SimpleGoMute.offline(upstream).socksProxy)
    assertEquals(SocksMode.Always, SimpleGoMute.offline(upstream.copy(socksMode = SocksMode.Onion)).socksMode)
    assertTrue(SimpleGoMute.isOfflineProxy("127.0.0.1:1"))
    assertTrue(SimpleGoMute.isOfflineProxy("user:pass@127.0.0.1:1"))
    assertFalse(SimpleGoMute.isOfflineProxy(null))
    assertFalse(SimpleGoMute.isOfflineProxy("127.0.0.1"))
    assertFalse(SimpleGoMute.isOfflineProxy("127.0.0.1:9050"))
    assertFalse(SimpleGoMute.isOfflineProxy("127.0.0.1:10"))
    assertFalse(SimpleGoMute.isOfflineProxy("10.0.0.1:1"))
    assertFalse(NetworkModeRules.isTorProxy(SimpleGoMute.OFFLINE_PROXY))
  }

  @Test
  fun upstreamDefaultsAreNotApplied() {
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, upstream))
  }

  @Test
  fun everyDeviationFails() {
    val ok = NetworkModeRules.target(NetworkMode.TOR_REQUIRED, upstream)
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, ok.copy(socksProxy = null)))
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, ok.copy(socksMode = SocksMode.Onion)))
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, ok.withOnionHosts(OnionHosts.PREFER)))
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, ok.withOnionHosts(OnionHosts.NEVER)))
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, ok.copy(hostMode = HostMode.Onion)))
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, ok.copy(socksProxy = "10.0.0.2:9050")))
    for (proxyMode in SMPProxyMode.entries - SMPProxyMode.Unknown) {
      assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, ok.copy(smpProxyMode = proxyMode)))
    }
  }

  @Test
  fun privateRoutingOnlyForServersThatAreNotOurs() {
    assertEquals(SMPProxyMode.Always, upstream.smpProxyMode)
    assertEquals(SMPProxyFallback.AllowProtected, upstream.smpProxyFallback)
    val target = NetworkModeRules.target(NetworkMode.TOR_REQUIRED, upstream)
    assertEquals(SMPProxyMode.Unknown, target.smpProxyMode)
    assertEquals(SMPProxyFallback.AllowProtected, target.smpProxyFallback)
    // Only the routing mode differs: the stored mode is not in force
    assertFalse(NetworkModeRules.isApplied(NetworkMode.TOR_REQUIRED, target.copy(smpProxyMode = upstream.smpProxyMode)))
  }

  @Test
  fun torProxyForms() {
    assertTrue(NetworkModeRules.isTorProxy("127.0.0.1"))
    assertTrue(NetworkModeRules.isTorProxy("127.0.0.1:9050"))
    assertTrue(NetworkModeRules.isTorProxy("user:pass@127.0.0.1:9050"))
    assertTrue(NetworkModeRules.isTorProxy("@127.0.0.1"))
    assertEquals("127.0.0.1", NetworkModeRules.TOR_PROXY.toProxyString())
    assertTrue(NetworkModeRules.isTorProxy(NetworkModeRules.TOR_PROXY.toProxyString()))
  }

  @Test
  fun otherProxiesAreNotTor() {
    assertFalse(NetworkModeRules.isTorProxy(null))
    assertFalse(NetworkModeRules.isTorProxy(""))
    assertFalse(NetworkModeRules.isTorProxy(":9050"))
    assertFalse(NetworkModeRules.isTorProxy("localhost:9050"))
    assertFalse(NetworkModeRules.isTorProxy("127.0.0.1:9150"))
    assertFalse(NetworkModeRules.isTorProxy("127.0.0.1:x"))
    assertFalse(NetworkModeRules.isTorProxy("127.0.0.1@10.0.0.2:9050"))
    assertFalse(NetworkModeRules.isTorProxy("[::1]:9050"))
    assertFalse(NetworkModeRules.isTorProxy("127.0.0.10:9050"))
  }
}
