package chat.simplex.common.simplego.desktop

import chat.simplex.common.model.*
import chat.simplex.common.simplego.activation.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** A chat core in memory: it keeps what it is given, drops deleted servers and numbers new ones, as the core does. */
private class FakeChatCore : ActivationChatCore {
  var servers: List<UserOperatorServers> = initialServers()
  var network: ActivationNetwork? = ActivationNetwork(SocksProxy.parse(":9050"), HostMode.OnionViaSocks, requiredHostMode = true)
  var readsServers = true
  var validates = true
  var sets = true
  var setsNetwork = true
  var serversReadBack: (List<UserOperatorServers>) -> List<UserOperatorServers> = { it }
  var networkReadBack: (ActivationNetwork?) -> ActivationNetwork? = { it }
  private var nextId = 100L

  override suspend fun getUserServers(): List<UserOperatorServers>? = if (readsServers) serversReadBack(servers) else null
  override suspend fun validateServers(servers: List<UserOperatorServers>): Boolean = validates
  override suspend fun setUserServers(servers: List<UserOperatorServers>): Boolean {
    if (!sets) return false
    fun store(list: List<UserServer>) = list.filter { !it.deleted }.map { if (it.serverId == null) it.copy(serverId = nextId++) else it }
    this.servers = servers.map { it.copy(smpServers = store(it.smpServers), xftpServers = store(it.xftpServers)) }
    return true
  }
  override suspend fun getNetwork(): ActivationNetwork? = networkReadBack(network)
  override suspend fun setNetwork(network: ActivationNetwork): Boolean {
    if (!setsNetwork) return false
    this.network = network
    return true
  }

  companion object {
    fun operator(id: Long, tag: OperatorTag, name: String) = ServerOperator(
      operatorId = id, operatorTag = tag, tradeName = name, legalName = null, serverDomains = listOf("$name.example.invalid"),
      conditionsAcceptance = ConditionsAcceptance.Accepted(null, false), enabled = true,
      smpRoles = ServerRoles(storage = true, proxy = true, names = false), xftpRoles = ServerRoles(storage = true, proxy = true, names = false),
    )

    fun server(id: Long, address: String, preset: Boolean) =
      UserServer(remoteHostId = null, serverId = id, server = address, preset = preset, enabled = true, deleted = false)

    fun initialServers() = listOf(
      UserOperatorServers(
        operator(1, OperatorTag.SimpleX, "simplex"),
        smpServers = listOf(server(1, "smp://PRESETA@smp1.simplex.example.invalid", true), server(2, "smp://PRESETB@smp2.simplex.example.invalid", true)),
        xftpServers = listOf(server(3, "xftp://PRESETC@xftp1.simplex.example.invalid", true)),
      ),
      UserOperatorServers(
        operator(2, OperatorTag.Flux, "flux"),
        smpServers = listOf(server(4, "smp://PRESETD@smp1.flux.example.invalid", true)),
        xftpServers = listOf(server(5, "xftp://PRESETE@xftp1.flux.example.invalid", true)),
      ),
      UserOperatorServers(
        operator = null,
        smpServers = listOf(server(6, "smp://OWNFP@own.example.invalid", false), server(7, "smp://PRESETF@preset.example.invalid", true)),
        xftpServers = emptyList(),
        chatRelays = listOf(UserChatRelay(1, "simplex:/relay", RelayProfile("relay", ""), emptyList(), preset = true, enabled = true, deleted = false)),
      ),
    )
  }
}

class ActivationApplierTest {
  private fun vector(name: String) = SxactVectors.all.single { it.name == name }

  private fun phoneActivation(): ActivationPayload {
    val v = vector("activation-phone")
    return assertSuccess(ActivationImport.importActivation(v.bytes, v.trustedKeys, v.code!!, DeviceClass.PHONE))
  }

  private fun configuration(name: String): AppliedConfiguration {
    val v = vector(name)
    return AppliedConfiguration.of(assertSuccess(ActivationImport.importActivation(v.bytes, v.trustedKeys, v.code!!, DeviceClass.fromJson(v.appDeviceClass!!)!!)))
  }

  private fun apply(core: FakeChatCore, c: AppliedConfiguration, choice: TorOptionalChoice = TorOptionalChoice.TOR) =
    runBlocking { ActivationApplier(core).apply(c, choice) }

  private fun active(core: FakeChatCore): List<Pair<String, UserServer>> = core.servers.filter { it.operator == null }.flatMap { g ->
    g.smpServers.filter { it.enabled && !it.deleted }.map { "smp" to it } + g.xftpServers.filter { it.enabled && !it.deleted }.map { "xftp" to it }
  }

  private fun assertOnlyOurServers(core: FakeChatCore, c: AppliedConfiguration) {
    assertTrue(core.servers.filter { it.operator != null }.all { it.operator!!.enabled.not() }, "every preset operator is off")
    assertTrue(core.servers.filter { it.operator != null }.all { g -> (g.smpServers + g.xftpServers).none { it.enabled } }, "operator servers off")
    assertTrue(core.servers.flatMap { it.chatRelays }.none { it.enabled }, "chat relays off")
    assertTrue(core.servers.flatMap { it.smpServers + it.xftpServers }.filter { it.preset }.none { it.enabled }, "no preset server enabled")
    assertEquals(c.smpServers.toSet(), active(core).filter { it.first == "smp" }.map { it.second.server }.toSet())
    assertEquals(c.xftpServers.toSet(), active(core).filter { it.first == "xftp" }.map { it.second.server }.toSet())
    assertEquals(c.smpServers.size + c.xftpServers.size, active(core).size)
    assertTrue(active(core).filter { it.first == "smp" }.all { it.second.roles == ServerRolesOverride(storage = true, proxy = true, names = false) })
    assertTrue(active(core).filter { it.first == "xftp" }.all { it.second.roles == ServerRolesOverride(storage = true) })
    assertTrue(core.servers.single { it.operator == null }.smpServers.none { it.server == "smp://OWNFP@own.example.invalid" }, "other custom servers deleted")
  }

  @Test
  fun torRequired() {
    val core = FakeChatCore()
    val c = AppliedConfiguration.of(phoneActivation())
    assertSame(ActivationApplyResult.Applied, apply(core, c))
    assertOnlyOurServers(core, c)
    assertEquals(ActivationNetwork(SocksProxy("127.0.0.1", 9050), HostMode.OnionViaSocks, requiredHostMode = true), core.network)
    // the user's choice does not matter in tor_required
    assertSame(ActivationApplyResult.Applied, apply(core, c, TorOptionalChoice.DIRECT))
    assertEquals(ActivationNetwork.TOR, core.network)
  }

  @Test
  fun torOptionalFollowsTheUsersChoice() {
    val c = configuration("activation-mode-tor-optional")
    assertEquals(NetworkMode.TOR_OPTIONAL, c.networkMode)
    val core = FakeChatCore()
    assertSame(ActivationApplyResult.Applied, apply(core, c))
    assertOnlyOurServers(core, c)
    assertEquals(ActivationNetwork.TOR, core.network)
    assertSame(ActivationApplyResult.Applied, apply(core, c, TorOptionalChoice.DIRECT))
    assertOnlyOurServers(core, c)
    assertEquals(ActivationNetwork(null, HostMode.Public, requiredHostMode = true), core.network)
  }

  @Test
  fun direct() {
    val c = configuration("activation-mode-direct")
    val core = FakeChatCore()
    assertSame(ActivationApplyResult.Applied, apply(core, c))
    assertOnlyOurServers(core, c)
    assertEquals(ActivationNetwork.DIRECT, core.network)
    assertNull(core.network!!.socksProxy)
  }

  @Test
  fun aSecondRunChangesNothing() {
    val core = FakeChatCore()
    val c = AppliedConfiguration.of(phoneActivation())
    apply(core, c)
    val first = core.servers
    assertSame(ActivationApplyResult.Applied, apply(core, c))
    assertEquals(first, core.servers)
  }

  @Test
  fun everyFailureIsReported() {
    val c = AppliedConfiguration.of(phoneActivation())
    fun failedStep(setup: FakeChatCore.() -> Unit): ActivationApplyResult.Step? {
      val core = FakeChatCore().apply(setup)
      return (apply(core, c) as? ActivationApplyResult.Failed)?.step
    }
    assertEquals(ActivationApplyResult.Step.READ_SERVERS, failedStep { readsServers = false })
    assertEquals(ActivationApplyResult.Step.VALIDATE_SERVERS, failedStep { validates = false })
    assertEquals(ActivationApplyResult.Step.SET_SERVERS, failedStep { sets = false })
    assertEquals(ActivationApplyResult.Step.SET_NETWORK, failedStep { setsNetwork = false })
  }

  @Test
  fun theServersAreReadBack() {
    val c = AppliedConfiguration.of(phoneActivation())
    val cases = mapOf<String, (List<UserOperatorServers>) -> List<UserOperatorServers>>(
      "an operator stays on" to { s -> s.map { g -> if (g.operator?.operatorTag == OperatorTag.Flux) g.copy(operator = g.operator!!.copy(enabled = true)) else g } },
      "a server is missing" to { s -> s.map { g -> if (g.operator == null) g.copy(smpServers = emptyList()) else g } },
      "another server is enabled" to { s ->
        s.map { g -> if (g.operator == null) g.copy(smpServers = g.smpServers + FakeChatCore.server(99, "smp://OTHER@other.example.invalid", false)) else g }
      },
      "a preset server is on" to { s -> s.map { g -> if (g.operator == null) g.copy(smpServers = g.smpServers.map { if (it.preset) it.copy(enabled = true) else it }) else g } },
      "a chat relay is on" to { s -> s.map { g -> if (g.operator == null) g.copy(chatRelays = g.chatRelays.map { it.copy(enabled = true) }) else g } },
      "a role differs" to { s -> s.map { g -> if (g.operator == null) g.copy(smpServers = g.smpServers.map { it.copy(roles = ServerRolesOverride()) }) else g } },
      "a password differs" to { s ->
        s.map { g -> if (g.operator == null) g.copy(smpServers = g.smpServers.map { it.copy(server = it.server.replace("TEST-ONLY-PASSWORD", "OTHER")) }) else g }
      },
    )
    for ((name, readBack) in cases) {
      var reads = 0
      val core = FakeChatCore().apply { serversReadBack = { s -> if (reads++ == 0) s else readBack(s) } }
      val result = apply(core, c)
      assertTrue(result is ActivationApplyResult.Failed && result.step == ActivationApplyResult.Step.READ_BACK_SERVERS, "$name: $result")
    }
    // the core writing the same address back in another form is no difference
    var reads = 0
    val reordered = FakeChatCore().apply {
      serversReadBack = { s ->
        if (reads++ == 0) s else s.map { g ->
          if (g.operator == null) g.copy(xftpServers = g.xftpServers.map { it.copy(server = it.server.replace("TEST-ONLY-FINGERPRINT-XFTP:", "TEST-ONLY-FINGERPRINT-XFTP=:")) }) else g
        }
      }
    }
    assertSame(ActivationApplyResult.Applied, apply(reordered, c))
  }

  @Test
  fun theNetworkIsReadBack() {
    val c = AppliedConfiguration.of(phoneActivation())
    for (wrong in listOf(
      null,
      ActivationNetwork(null, HostMode.OnionViaSocks, requiredHostMode = true),
      ActivationNetwork(SocksProxy("127.0.0.1", 9051), HostMode.OnionViaSocks, requiredHostMode = true),
      ActivationNetwork(SocksProxy.SYSTEM_TOR, HostMode.OnionViaSocks, requiredHostMode = false),
      ActivationNetwork(SocksProxy.SYSTEM_TOR, HostMode.Public, requiredHostMode = true),
    )) {
      val core = FakeChatCore().apply { networkReadBack = { wrong } }
      val result = apply(core, c)
      assertTrue(result is ActivationApplyResult.Failed && result.step == ActivationApplyResult.Step.READ_BACK_NETWORK, "$wrong: $result")
    }
  }

  @Test
  fun anUpdateThatMakesTheModeLessStrict() {
    val activation = phoneActivation()
    var record = ActivationRecord.fromActivation(activation)
    val core = FakeChatCore()
    assertSame(ActivationApplyResult.Applied, apply(core, record.configuration))
    assertEquals(ActivationNetwork.TOR, core.network)

    val first = vector("update-phone")
    record = record.withUpdate(assertSuccess(ActivationImport.importUpdate(first.bytes, first.trustedKeys, record.installation())))
    val rotate = vector("update-phone-rotate-key")
    val update = assertSuccess(ActivationImport.importUpdate(rotate.bytes, rotate.trustedKeys, record.installation()))
    val summary = summariseUpdate(record.configuration, update)
    assertTrue(summary.networkModeLessStrict)
    assertEquals(NetworkMode.TOR_REQUIRED to NetworkMode.TOR_OPTIONAL, summary.oldNetworkMode to summary.newNetworkMode)
    record = record.withUpdate(update)

    // applied after the confirmation: Tor stays while the user keeps the default choice
    assertSame(ActivationApplyResult.Applied, apply(core, record.configuration))
    assertOnlyOurServers(core, record.configuration)
    assertEquals(ActivationNetwork.TOR, core.network)
    assertFalse(active(core).any { it.second.server in activation.smpServers }, "the replaced servers are deleted")
    assertSame(ActivationApplyResult.Applied, apply(core, record.configuration, TorOptionalChoice.DIRECT))
    assertEquals(ActivationNetwork.DIRECT, core.network)
  }

  @Test
  fun socksProxyForms() {
    assertEquals(SocksProxy("127.0.0.1", 9050), SocksProxy.parse(":9050"))
    assertEquals(SocksProxy("127.0.0.1", 9050), SocksProxy.parse("127.0.0.1"))
    assertEquals(SocksProxy("127.0.0.1", 9050), SocksProxy.parse("127.0.0.1:9050"))
    assertEquals(SocksProxy("127.0.0.1", 9050), SocksProxy.parse("localhost:9050"))
    assertEquals(SocksProxy("127.0.0.1", 9050), SocksProxy.parse("user:pass@:9050"))
    assertEquals(SocksProxy("::1", 9150), SocksProxy.parse("[::1]:9150"))
    assertEquals(SocksProxy("192.0.2.1", 9050), SocksProxy.parse("192.0.2.1"))
    assertNull(SocksProxy.parse("127.0.0.1:x"))
    assertNull(SocksProxy.parse("127.0.0.1:0"))
    assertNull(SocksProxy.parse("[::1"))
  }

  @Test
  fun resultsNameTheStepOnly() {
    assertEquals("Failed(SET_SERVERS)", ActivationApplyResult.Failed(ActivationApplyResult.Step.SET_SERVERS).toString())
  }
}
