package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.*
import kotlinx.coroutines.*
import kotlinx.datetime.TimeZone
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.*

class ConnectionPageTest {
  // the test vectors' servers (TEST ONLY onion hosts); the public one is a documentation name
  private val vector by lazy {
    val v = SxactVectors.all.single { it.name == "activation-desktop" }
    assertSuccess(ActivationImport.importActivation(v.bytes, v.trustedKeys, v.code!!, DeviceClass.DESKTOP))
  }
  private val smp by lazy { vector.smpServers.single() }
  private val xftp by lazy { vector.xftpServers.single() }
  private val publicSmp = "smp://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:TESTPASS@smp.example.com"

  private fun input(
    mode: NetworkMode = NetworkMode.TOR_REQUIRED,
    choice: TorOptionalChoice = TorOptionalChoice.TOR,
    test: ConnectionTestState = ConnectionTestState(),
    support: SupportState = SupportState.PENDING,
    dialog: Boolean = false,
    smpServers: List<String> = listOf(smp),
  ) = ConnectionPageInput(mode, choice, smpServers, listOf(xftp), "K-1042", 1_763_712_000L, support, test, dialog)

  private fun page(
    mode: NetworkMode = NetworkMode.TOR_REQUIRED,
    choice: TorOptionalChoice = TorOptionalChoice.TOR,
    test: ConnectionTestState = ConnectionTestState(),
    support: SupportState = SupportState.PENDING,
    dialog: Boolean = false,
  ) = ConnectionPageModel.page(input(mode, choice, test, support, dialog))

  @Test
  fun theThreeModesAtRest() {
    val required = page(NetworkMode.TOR_REQUIRED)
    assertTrue(required.viaTor)
    assertEquals(NetRow.TOR_REQUIRED, required.netRow)
    assertEquals(listOf(StationKind.LAPTOP, StationKind.TOR, StationKind.TOR, StationKind.TOR, StationKind.SERVER), required.route.map { it.kind })
    assertTrue(required.route.all { it.look == StationLook.ON }, "before a test every station is lit")
    assertEquals(listOf(false, false, true, false, false), required.route.map { it.torLabel }, "Tor under the middle station")
    assertEquals(CheckStatus.NOT_CHECKED, required.torStatus)
    assertTrue(required.showRun)
    assertFalse(required.warn)
    assertNull(required.hint)
    assertEquals(TestPlateLabel.TEST, required.plate)
    assertTrue(required.plateEnabled)

    val direct = page(NetworkMode.DIRECT)
    assertFalse(direct.viaTor)
    assertEquals(NetRow.DIRECT, direct.netRow)
    assertEquals(listOf(StationKind.LAPTOP, StationKind.SERVER), direct.route.map { it.kind })
    assertNull(direct.torStatus, "no Tor row without Tor")

    val optional = page(NetworkMode.TOR_OPTIONAL)
    assertEquals(NetRow.TOR_OPTIONAL, optional.netRow)
    assertTrue(optional.torSwitchOn)
    assertTrue(optional.viaTor)
    val optionalDirect = page(NetworkMode.TOR_OPTIONAL, TorOptionalChoice.DIRECT)
    assertFalse(optionalDirect.torSwitchOn)
    assertFalse(optionalDirect.viaTor)
    assertEquals(2, optionalDirect.route.size)
    assertNull(optionalDirect.torStatus)
  }

  @Test
  fun theServersAndTheActivation() {
    val p = page()
    assertEquals(listOf(ServerKind.MESSAGES, ServerKind.FILES), p.servers.map { it.kind })
    assertEquals(listOf("test...s6yd.onion", "test...3iad.onion:443"), p.servers.map { it.host }, "shortened as the design shows them")
    assertTrue(p.servers.all { it.status == CheckStatus.NOT_CHECKED })
    assertEquals("K-1042", p.customerRef, "the customer number stays visible")
    assertEquals(1_763_712_000L, p.activatedOn)
    assertEquals("21.11.2025", ConnectionPageModel.formatDate(1_763_712_000L, "de", TimeZone.UTC))
    assertEquals("21 Nov 2025", ConnectionPageModel.formatDate(1_763_712_000L, "en", TimeZone.UTC))
    assertEquals("smp.....com", ConnectionPageModel.hostLabel(ServerKind.MESSAGES, publicSmp, viaTor = false), "masked as the core masks hosts")
  }

  @Test
  fun everyTestOutcome() {
    // testing, Tor checked, the second Tor station lit
    val running = page(test = ConnectionTestState(testing = true, lit = 2, serverResults = listOf(null, null)))
    assertEquals(listOf(StationLook.ON, StationLook.ON, StationLook.ON, StationLook.WAITING, StationLook.OFF), running.route.map { it.look })
    assertEquals(CheckStatus.CHECKING, running.torStatus)
    assertTrue(running.servers.all { it.status == CheckStatus.CHECKING })
    assertFalse(running.showRun)
    assertEquals(TestPlateLabel.CHECKING, running.plate)
    assertFalse(running.plateEnabled, "no second test while one runs")

    val ok = page(test = ConnectionTestState(result = ConnectionTestResult.OK, lit = 4, serverResults = listOf(true, true), finished = 1))
    assertTrue(ok.route.all { it.look == StationLook.ON })
    assertEquals(CheckStatus.REACHABLE, ok.torStatus)
    assertTrue(ok.servers.all { it.status == CheckStatus.REACHABLE })
    assertTrue(ok.showRun)
    assertEquals(1, ok.runGeneration, "the line draws out again after the test")
    assertEquals(TestPlateLabel.TEST_AGAIN, ok.plate)

    val torDown = page(test = ConnectionTestState(result = ConnectionTestResult.TOR_DOWN, lit = 0, serverResults = listOf(null, null), finished = 1))
    assertEquals(listOf(StationLook.ON, StationLook.DIMMED, StationLook.DIMMED, StationLook.DIMMED, StationLook.OFF), torDown.route.map { it.look })
    assertTrue(torDown.route.filter { it.kind == StationKind.TOR }.all { it.labelWarn })
    assertTrue(torDown.route.last().iconDim)
    assertEquals(CheckStatus.UNREACHABLE, torDown.torStatus)
    assertTrue(torDown.servers.all { it.status == CheckStatus.NOT_CHECKED })
    assertTrue(torDown.warn)
    assertFalse(torDown.showRun)
    assertEquals(PageHint.TOR_DOWN, torDown.hint)

    val serverDown = page(test = ConnectionTestState(result = ConnectionTestResult.SERVER_DOWN, lit = 3, serverResults = listOf(true, false), finished = 1))
    assertEquals(StationLook.WARN, serverDown.route.last().look, "the dashed warning frame")
    assertEquals(CheckStatus.REACHABLE, serverDown.torStatus)
    assertEquals(listOf(CheckStatus.REACHABLE, CheckStatus.UNREACHABLE), serverDown.servers.map { it.status })
    assertTrue(serverDown.warn)
    assertEquals(PageHint.SERVER_DOWN, serverDown.hint)

    val directDown = page(NetworkMode.DIRECT, test = ConnectionTestState(result = ConnectionTestResult.SERVER_DOWN, lit = 0, serverResults = listOf(false, false), finished = 1))
    assertEquals(listOf(StationLook.ON, StationLook.WARN), directDown.route.map { it.look })
  }

  @Test
  fun theSupportState() {
    assertEquals(SupportState.NOT_SENT, SupportState.of(null, null) { null })
    assertEquals(SupportState.NOT_SENT, SupportState.of(null, 5L) { true })
    assertEquals(SupportState.PENDING, SupportState.of("2026-11-21T12:00:00Z", null) { true }, "the connection is not known yet")
    assertEquals(SupportState.PENDING, SupportState.of("2026-11-21T12:00:00Z", 5L) { null }, "still a pending request")
    assertEquals(SupportState.PENDING, SupportState.of("2026-11-21T12:00:00Z", 5L) { false }, "a contact that is not connected yet")
    assertEquals(SupportState.CONNECTED, SupportState.of("2026-11-21T12:00:00Z", 5L) { if (it == 5L) true else null })
  }

  @Test
  fun everySupportState() {
    for (s in SupportState.entries) assertEquals(s, page(support = s).support)
  }

  @Test
  fun theSwitchAndTheWarning() {
    assertNull(ConnectionPageModel.onSwitch(NetworkMode.TOR_REQUIRED, TorOptionalChoice.TOR), "no switch in the fixed modes")
    assertNull(ConnectionPageModel.onSwitch(NetworkMode.DIRECT, TorOptionalChoice.TOR))
    assertSame(ConnectionPageModel.SwitchAction.AskFirst, ConnectionPageModel.onSwitch(NetworkMode.TOR_OPTIONAL, TorOptionalChoice.TOR), "leaving Tor asks first")
    val back = assertIs<ConnectionPageModel.SwitchAction.Choose>(ConnectionPageModel.onSwitch(NetworkMode.TOR_OPTIONAL, TorOptionalChoice.DIRECT))
    assertEquals(TorOptionalChoice.TOR, back.choice, "back to Tor at once")
    assertTrue(page(NetworkMode.TOR_OPTIONAL, dialog = true).dialog)
    assertFalse(page(NetworkMode.TOR_REQUIRED, dialog = true).dialog, "the warning only in tor_optional")
  }

  // The test sequence, on a fake clock

  private class FakeTestEnv(var tor: Boolean, var servers: (String) -> Boolean, val torMs: Long = 50, val serverMs: Long = 400) : ConnectionTestEnv {
    var clock = 0L
    var torChecks = 0
    val tested = mutableListOf<String>()
    override suspend fun torReachable(): Boolean {
      torChecks++
      clock += torMs
      return tor
    }
    override suspend fun testServer(address: String): Boolean {
      tested += address
      clock += serverMs
      return servers(address)
    }
    override fun now() = clock
    override suspend fun delay(millis: Long) {
      clock += millis
    }
  }

  private fun run(env: FakeTestEnv, viaTor: Boolean): List<Pair<Long, ConnectionTestState>> = runBlocking {
    val states = mutableListOf<Pair<Long, ConnectionTestState>>()
    ConnectionTest(env) { states += env.clock to it }.run(viaTor, listOf(smp, xftp), ConnectionTestState())
    states
  }

  /** The times at which each station lit. */
  private fun lights(states: List<Pair<Long, ConnectionTestState>>): List<Pair<Int, Long>> =
    states.zipWithNext().filter { (a, b) -> b.second.lit > a.second.lit }.map { (_, b) -> b.second.lit to b.first }

  @Test
  fun aTestThroughTorLightsTheStationsOneAfterTheOther() {
    val env = FakeTestEnv(tor = true, servers = { true })
    val states = run(env, viaTor = true)
    assertEquals(0, states.first().second.lit, "the laptop lights at once")
    assertTrue(states.first().second.testing)
    val l = lights(states)
    assertEquals(listOf(1, 2, 3, 4), l.map { it.first })
    val times = listOf(0L) + l.map { it.second }
    times.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= ConnectionTest.STEP_MS, "at least 360 ms apart: $times") }
    val end = states.last()
    assertFalse(end.second.testing)
    assertEquals(ConnectionTestResult.OK, end.second.result)
    assertEquals(listOf(true, true), end.second.serverResults)
    assertEquals(1, end.second.finished)
    assertEquals(l.last().second + ConnectionTest.END_MS, end.first, "the result shows 520 ms after the last light")
    assertEquals(1, env.torChecks)
    assertEquals(listOf(smp, xftp), env.tested)
  }

  @Test
  fun torDownStopsAfterTheLaptopAndTestsNoServer() {
    val env = FakeTestEnv(tor = false, servers = { true })
    val states = run(env, viaTor = true)
    assertTrue(states.all { it.second.lit <= 0 }, "nothing lights after the laptop")
    assertEquals(ConnectionTestResult.TOR_DOWN, states.last().second.result)
    assertTrue(env.tested.isEmpty(), "the servers are tested only after the Tor check passed")
  }

  @Test
  fun aServerThatFailsDoesNotLight() {
    val env = FakeTestEnv(tor = true, servers = { it != xftp })
    val states = run(env, viaTor = true)
    assertEquals(listOf(1, 2, 3), lights(states).map { it.first }, "the Tor stations light, the server does not")
    val end = states.last().second
    assertEquals(ConnectionTestResult.SERVER_DOWN, end.result)
    assertEquals(listOf(true, false), end.serverResults)
  }

  @Test
  fun directTestsTheServersStraightAwayWithoutTor() {
    val env = FakeTestEnv(tor = false, servers = { true })
    val states = run(env, viaTor = false)
    assertEquals(0, env.torChecks, "no Tor check without Tor")
    assertEquals(listOf(ConnectionTest.SERVER_DIRECT), lights(states).map { it.first })
    assertEquals(ConnectionTestResult.OK, states.last().second.result)
    assertTrue(lights(states).single().second >= ConnectionTest.STEP_MS)
  }

  @Test
  fun aSlowServerTestDelaysTheServerLight() {
    val env = FakeTestEnv(tor = true, servers = { true }, serverMs = 2_000)
    val l = lights(run(env, viaTor = true))
    assertEquals(4, l.last().first)
    assertTrue(l.last().second >= 50 + 2 * 2_000, "the server lights only after both tests passed: ${l.last().second}")
  }

  // The Tor check against local stand-ins: one that answers like SOCKS5, one that refuses, one that is silent

  private fun standIn(reply: ByteArray?, received: AtomicReference<ByteArray>): ServerSocket {
    val server = ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    thread(isDaemon = true) {
      try {
        server.accept().use { s ->
          received.set(readUpTo(s.getInputStream(), 4))
          if (reply != null) s.getOutputStream().write(reply)
          Thread.sleep(4_000)
        }
      } catch (e: Exception) {
      }
    }
    return server
  }

  private fun readUpTo(input: InputStream, n: Int): ByteArray {
    val b = ByteArray(n)
    var read = 0
    while (read < n) {
      val r = input.read(b, read, n - read)
      if (r < 0) break
      read += r
    }
    return b.copyOf(read)
  }

  @Test
  fun theTorCheckAcceptsASocks5Reply() {
    for (method in listOf<Byte>(0x00, 0x02)) {
      val received = AtomicReference<ByteArray>()
      standIn(byteArrayOf(0x05, method), received).use { server ->
        assertTrue(TorSocksCheck.check(server.localPort))
        assertContentEquals(byteArrayOf(0x05, 0x02, 0x00, 0x02), received.get(), "only the greeting is sent")
      }
    }
  }

  @Test
  fun theTorCheckRefusesOtherReplies() {
    for (reply in listOf(byteArrayOf(0x05, 0xFF.toByte()), byteArrayOf(0x04, 0x00), byteArrayOf(0x05))) {
      val received = AtomicReference<ByteArray>()
      standIn(reply, received).use { server -> assertFalse(TorSocksCheck.check(server.localPort, timeoutMs = 1_000)) }
    }
  }

  @Test
  fun theTorCheckFailsWhenNothingListens() {
    val port = ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { it.localPort }
    assertFalse(TorSocksCheck.check(port))
  }

  @Test
  fun theTorCheckGivesUpOnASilentPort() {
    val received = AtomicReference<ByteArray>()
    standIn(null, received).use { server ->
      val started = System.nanoTime()
      assertFalse(TorSocksCheck.check(server.localPort, timeoutMs = 1_000))
      val ms = (System.nanoTime() - started) / 1_000_000
      assertTrue(ms in 900..2_500, "gives up after the timeout: $ms ms")
    }
  }
}
