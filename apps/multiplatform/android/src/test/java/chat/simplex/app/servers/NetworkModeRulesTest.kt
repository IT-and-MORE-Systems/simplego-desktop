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
    assertEquals(TransportSessionMode.Entity, target.sessionMode)
    assertEquals(5, target.smpPingCount)
    assertEquals(current.tcpTimeout, target.tcpTimeout)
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
