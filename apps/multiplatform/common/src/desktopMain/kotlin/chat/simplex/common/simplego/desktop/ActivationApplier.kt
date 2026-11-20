package chat.simplex.common.simplego.desktop

import chat.simplex.common.model.*
import chat.simplex.common.simplego.activation.ActivationRefusal
import chat.simplex.common.simplego.activation.AppliedConfiguration
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.common.simplego.activation.ServerAddress as ActivationServerAddress

/** The SOCKS proxy of the system Tor on the laptop. */
data class SocksProxy(val host: String, val port: Int) {
  override fun toString(): String = "$host:$port"

  companion object {
    val SYSTEM_TOR = SocksProxy("127.0.0.1", 9050)

    /**
     * The core's form, `[user:password@][host][:port]`, with its defaults: localhost (127.0.0.1)
     * and port 9050. Null when it cannot be read.
     */
    fun parse(s: String): SocksProxy? {
      val hostPort = s.substringAfterLast('@')
      val (host, port) = if (hostPort.startsWith("[")) {
        val end = hostPort.indexOf(']')
        if (end < 0) return null
        hostPort.substring(1, end) to hostPort.substring(end + 1).removePrefix(":")
      } else {
        val colon = hostPort.lastIndexOf(':')
        if (colon < 0) hostPort to "" else hostPort.substring(0, colon) to hostPort.substring(colon + 1)
      }
      val p = if (port.isEmpty()) 9050 else port.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
      val h = if (host.isEmpty() || host == "localhost") "127.0.0.1" else host
      return SocksProxy(h, p)
    }
  }
}

/** The network settings an activation sets: SOCKS or none, and how onion hosts are used. */
data class ActivationNetwork(val socksProxy: SocksProxy?, val hostMode: HostMode, val requiredHostMode: Boolean) {
  companion object {
    /** Onion hosts only, through the system Tor. */
    val TOR = ActivationNetwork(SocksProxy.SYSTEM_TOR, HostMode.OnionViaSocks, requiredHostMode = true)
    /** No SOCKS, public hosts only. */
    val DIRECT = ActivationNetwork(null, HostMode.Public, requiredHostMode = true)
  }
}

/** In `tor_optional` the user may choose Tor (the default) or a direct connection. */
enum class TorOptionalChoice { TOR, DIRECT }

/**
 * The chat core as far as an activation needs it: the user's servers with the preset operators,
 * and the network settings. [CoreActivationChatCore] uses the existing core commands; the tests
 * use a fake.
 */
interface ActivationChatCore {
  suspend fun getUserServers(): List<UserOperatorServers>?
  /** True if the core finds no error in the servers. */
  suspend fun validateServers(servers: List<UserOperatorServers>): Boolean
  suspend fun setUserServers(servers: List<UserOperatorServers>): Boolean
  suspend fun getNetwork(): ActivationNetwork?
  suspend fun setNetwork(network: ActivationNetwork): Boolean
}

sealed class ActivationApplyResult {
  object Applied : ActivationApplyResult() {
    override fun toString(): String = "Applied"
  }

  /** [step] names what failed; nothing else is said, so no address can leak into a log. */
  class Failed(val step: Step) : ActivationApplyResult() {
    override fun toString(): String = "Failed(${step.name})"
  }

  enum class Step { READ_SERVERS, VALIDATE_SERVERS, SET_SERVERS, SET_NETWORK, READ_BACK_SERVERS, READ_BACK_NETWORK }
}

/**
 * SimpleGo: applies an activation or a confirmed update to the chat core, as the Android app does
 * with its built-in servers:
 * 1. the preset operators (SimpleX Chat, Flux) off, with all their servers and chat relays;
 * 2. the user's servers exactly the file's SMP and XFTP servers: ours enabled with their roles, every
 *    other custom server deleted, every preset server off;
 * 3. the network settings of the mode: `tor_required` SOCKS 127.0.0.1:9050 (the system Tor) with
 *    onion hosts required; `tor_optional` the same while the user's choice is Tor, else as `direct`;
 *    `direct` no SOCKS, public hosts;
 * 4. everything read back; any difference is a failure.
 * The support address is not used here: it is stored with the record only. A failure has to stop
 * the chat before it connects (Desktop 08). Not wired into the app's start yet.
 */
class ActivationApplier(private val core: ActivationChatCore) {
  suspend fun apply(configuration: AppliedConfiguration, torOptionalChoice: TorOptionalChoice = TorOptionalChoice.TOR): ActivationApplyResult {
    val wanted = wantedServers(configuration)
    val current = core.getUserServers() ?: return failed(ActivationApplyResult.Step.READ_SERVERS)
    val target = target(current, configuration)
    if (!core.validateServers(target)) return failed(ActivationApplyResult.Step.VALIDATE_SERVERS)
    if (!core.setUserServers(target)) return failed(ActivationApplyResult.Step.SET_SERVERS)
    val network = network(configuration.networkMode, torOptionalChoice)
    if (!core.setNetwork(network)) return failed(ActivationApplyResult.Step.SET_NETWORK)

    val after = core.getUserServers()
    if (after == null || !isApplied(after, wanted)) return failed(ActivationApplyResult.Step.READ_BACK_SERVERS)
    if (core.getNetwork() != network) return failed(ActivationApplyResult.Step.READ_BACK_NETWORK)
    return ActivationApplyResult.Applied
  }

  private fun failed(step: ActivationApplyResult.Step) = ActivationApplyResult.Failed(step)

  companion object {
    private val SMP_ROLES = ServerRolesOverride(storage = true, proxy = true, names = false)
    // The core also requires the proxy role for XFTP (validateUserServers), so it keeps its default.
    private val XFTP_ROLES = ServerRolesOverride(storage = true)

    fun network(mode: NetworkMode, torOptionalChoice: TorOptionalChoice): ActivationNetwork = when (mode) {
      NetworkMode.TOR_REQUIRED -> ActivationNetwork.TOR
      NetworkMode.TOR_OPTIONAL -> if (torOptionalChoice == TorOptionalChoice.TOR) ActivationNetwork.TOR else ActivationNetwork.DIRECT
      NetworkMode.DIRECT -> ActivationNetwork.DIRECT
    }

    private fun roles(protocol: ServerProtocol) = if (protocol == ServerProtocol.SMP) SMP_ROLES else XFTP_ROLES

    /**
     * Compares addresses as fingerprint, hosts in any order, port and password, so that the way
     * the core writes an address back does not count as a change.
     */
    internal fun key(protocol: ServerProtocol, address: String): String {
      val scheme = if (protocol == ServerProtocol.SMP) "smp" else "xftp"
      return try {
        val a = ActivationServerAddress.parse(address, scheme)
        val password = address.removePrefix("$scheme://").substringBeforeLast('@').substringAfter(':', "")
        listOf(scheme, a.fingerprint.trimEnd('='), a.hosts.map { it.lowercase() }.sorted().joinToString(","), a.port ?: "", password).joinToString(" ")
      } catch (e: ActivationRefusal) {
        "raw $address"
      }
    }

    private fun wantedServers(c: AppliedConfiguration): Set<Triple<ServerProtocol, String, ServerRolesOverride>> =
      (c.smpServers.map { Triple(ServerProtocol.SMP, key(ServerProtocol.SMP, it), SMP_ROLES) } +
        c.xftpServers.map { Triple(ServerProtocol.XFTP, key(ServerProtocol.XFTP, it), XFTP_ROLES) }).toSet()

    /** Exactly our servers are in use: no operator, no other server, no chat relay. */
    internal fun isApplied(current: List<UserOperatorServers>, wanted: Set<Triple<ServerProtocol, String, ServerRolesOverride>>): Boolean {
      if (current.any { it.operator?.enabled == true }) return false
      val custom = current.filter { it.operator == null }
      if (custom.any { g -> g.chatRelays.any { it.enabled && !it.deleted } }) return false
      val active = custom.flatMap { g ->
        g.smpServers.filter { it.enabled && !it.deleted }.map { Triple(ServerProtocol.SMP, key(ServerProtocol.SMP, it.server), it.roles) } +
          g.xftpServers.filter { it.enabled && !it.deleted }.map { Triple(ServerProtocol.XFTP, key(ServerProtocol.XFTP, it.server), it.roles) }
      }
      return active.size == wanted.size && active.toSet() == wanted
    }

    internal fun target(current: List<UserOperatorServers>, c: AppliedConfiguration): List<UserOperatorServers> {
      val operators = current.filter { it.operator != null }.map { g ->
        g.copy(
          operator = g.operator?.copy(enabled = false),
          smpServers = g.smpServers.map { it.copy(enabled = false) },
          xftpServers = g.xftpServers.map { it.copy(enabled = false) },
          chatRelays = g.chatRelays.map { it.copy(enabled = false) }
        )
      }
      val custom = current.firstOrNull { it.operator == null } ?: UserOperatorServers(operator = null, smpServers = emptyList(), xftpServers = emptyList())
      return operators + custom.copy(
        smpServers = customServers(custom.smpServers, ServerProtocol.SMP, c.smpServers),
        xftpServers = customServers(custom.xftpServers, ServerProtocol.XFTP, c.xftpServers),
        chatRelays = custom.chatRelays.map { it.copy(enabled = false) }
      )
    }

    // Our servers enabled with their roles, every other custom server deleted, preset servers off
    private fun customServers(existing: List<UserServer>, protocol: ServerProtocol, ours: List<String>): List<UserServer> {
      val ourKeys = ours.map { key(protocol, it) }.toSet()
      val kept = mutableSetOf<String>()
      val updated = existing.map { s ->
        val k = key(protocol, s.server)
        when {
          s.preset -> s.copy(enabled = false)
          !s.deleted && k in ourKeys && kept.add(k) -> s.copy(enabled = true, roles = roles(protocol))
          else -> s.copy(enabled = false, deleted = true)
        }
      }
      val added = ours.filter { kept.add(key(protocol, it)) }.map {
        UserServer(remoteHostId = null, serverId = null, server = it, preset = false, tested = null, enabled = true, deleted = false, roles = roles(protocol))
      }
      return updated + added
    }
  }
}

/**
 * The production [ActivationChatCore] over the existing core commands, for the current user.
 * Commands are sent without the chat console log, because they carry full server addresses with
 * their passwords. The network settings are also written to the app's preferences, so that every
 * later start of the chat sends the same settings to the core.
 */
class CoreActivationChatCore(private val userId: Long) : ActivationChatCore {
  private suspend fun send(cmd: CC): API = ChatController.sendCmd(null, cmd, log = false)

  override suspend fun getUserServers(): List<UserOperatorServers>? {
    val r = send(CC.ApiGetUserServers(userId))
    return if (r is API.Result && r.res is CR.UserServers) r.res.userServers else null
  }

  override suspend fun validateServers(servers: List<UserOperatorServers>): Boolean {
    val r = send(CC.ApiValidateServers(userId, servers))
    return r is API.Result && r.res is CR.UserServersValidation && r.res.serverErrors.isEmpty()
  }

  override suspend fun setUserServers(servers: List<UserOperatorServers>): Boolean =
    send(CC.ApiSetUserServers(userId, servers)).result is CR.CmdOk

  override suspend fun getNetwork(): ActivationNetwork? {
    val r = send(CC.APIGetNetworkConfig())
    if (r !is API.Result || r.res !is CR.NetworkConfig) return null
    val cfg = r.res.networkConfig
    val socks = cfg.socksProxy?.let { SocksProxy.parse(it) ?: return null }
    return ActivationNetwork(socks, cfg.hostMode, cfg.requiredHostMode)
  }

  override suspend fun setNetwork(network: ActivationNetwork): Boolean {
    val prefs = ChatController.appPrefs
    prefs.networkUseSocksProxy.set(network.socksProxy != null)
    if (network.socksProxy != null) {
      prefs.networkProxy.set(NetworkProxy(host = network.socksProxy.host, port = network.socksProxy.port, auth = NetworkProxyAuth.ISOLATE))
    }
    prefs.networkHostMode.set(network.hostMode)
    prefs.networkRequiredHostMode.set(network.requiredHostMode)
    return ChatController.apiSetNetworkConfig(ChatController.getNetCfg(), showAlertOnError = false)
  }
}
