package chat.simplex.app.servers

import android.content.Context
import chat.simplex.app.TAG
import chat.simplex.common.model.*
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.androidAppContext
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

/**
 * The servers built into the APK (from the secret files at build time, [BuiltInSecrets]) are
 * the only servers of the profile: every preset operator (SimpleX Chat, Flux) is off with all
 * its servers and chat relays, our servers are the only enabled custom servers, every SMP
 * server for storage and proxy, every XFTP server for storage. No operator conditions are
 * accepted. Everything goes through the existing core commands (get, validate, set user
 * servers), sent without the chat console ([SentinelApi]).
 *
 * The core accepts the server commands only while the chat runs. So on every start of the chat,
 * at the commit point of the setup too, [ensureApplied] runs right after the core started and
 * before anything else (SentinelChatStart): it applies the servers again if the built-in list
 * changed (a new APK, for example with a new password) or the profile does not use exactly
 * them, and the chat stops again if that fails. Only a hash of the applied list is stored,
 * never the list.
 */
object BuiltInServers {
  data class Server(val protocol: ServerProtocol, val address: String)

  val servers: List<Server> =
    BuiltInSecrets.SMP.map { Server(ServerProtocol.SMP, it) } + BuiltInSecrets.XFTP.map { Server(ServerProtocol.XFTP, it) }

  private val SMP_ROLES = ServerRolesOverride(storage = true, proxy = true, names = false)
  // The core also requires the proxy role for XFTP (validateUserServers, USEProxyMissing), so the
  // XFTP servers keep its default there
  private val XFTP_ROLES = ServerRolesOverride(storage = true)

  internal const val PREFS = "sentinelx"
  private const val PREF_HASH = "builtInServersHash"

  private val mutex = Mutex()

  private fun prefs() = androidAppContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  /**
   * Checks that exactly the built-in servers are in use and applies them again if not; true if
   * they are in use. Called on every start of the chat (SentinelChatStart), right after the core
   * started, and before the support request. Logs only the result.
   */
  suspend fun ensureApplied(): Boolean = mutex.withLock {
    val userId = chatModel.currentUser.value?.userId
    val current = userId?.let { SentinelApi.getUserServers(it) }
    if (current == null) {
      logResult("failed")
      return@withLock false
    }
    if (!BuiltInServerRules.mustApply(prefs().getString(PREF_HASH, null), BuiltInServerRules.hash(servers), isApplied(current))) {
      logResult("ok")
      return@withLock true
    }
    val applied = applyLocked()
    logResult(if (applied) "reapplied" else "failed")
    applied
  }

  // The result only, also without the developer tools (the app's Log.i needs them), never an address
  private fun logResult(result: String) {
    android.util.Log.i(TAG, "BuiltInServers: $result")
  }

  private suspend fun applyLocked(): Boolean {
    val userId = chatModel.currentUser.value?.userId ?: return false
    val current = SentinelApi.getUserServers(userId) ?: return false
    val target = target(current)
    val (errors, _) = SentinelApi.validateServers(userId, target) ?: return false
    if (errors.isNotEmpty()) {
      Log.e(TAG, "BuiltInServers: validation errors ${errors.map { it.javaClass.simpleName }}")
      return false
    }
    if (!SentinelApi.setUserServers(userId, target)) return false
    // Read back: exactly our servers, the operators off
    val after = SentinelApi.getUserServers(userId) ?: return false
    if (!isApplied(after)) return false
    prefs().edit().putString(PREF_HASH, BuiltInServerRules.hash(servers)).apply()
    ChatController.getServerOperators(null)?.let { chatModel.conditions.value = it }
    return true
  }

  // Compares addresses as the core reads them (fingerprint, hosts, port, password), so that the
  // way the core writes an address back does not count as a change
  private fun key(address: String): String {
    val a = ServerAddress.parseServerAddress(address) ?: return "raw $address"
    return listOf(a.serverProtocol.name, a.keyHash.trimEnd('='), a.hostnames.sorted().joinToString(","), a.port, a.basicAuth).joinToString(" ")
  }

  private fun roles(protocol: ServerProtocol) = if (protocol == ServerProtocol.SMP) SMP_ROLES else XFTP_ROLES

  private fun wanted(): Set<Triple<ServerProtocol, String, ServerRolesOverride>> =
    servers.map { Triple(it.protocol, key(it.address), roles(it.protocol)) }.toSet()

  /** Exactly the built-in servers are in use: no operator, no other server, no chat relay. */
  private fun isApplied(current: List<UserOperatorServers>): Boolean {
    if (current.any { it.operator?.enabled == true }) return false
    val inUse = current.filter { it.operator == null }
    if (inUse.any { g -> g.chatRelays.any { it.enabled && !it.deleted } }) return false
    val active = inUse.flatMap { g ->
      g.smpServers.filter { it.enabled && !it.deleted }.map { Triple(ServerProtocol.SMP, key(it.server), it.roles) } +
        g.xftpServers.filter { it.enabled && !it.deleted }.map { Triple(ServerProtocol.XFTP, key(it.server), it.roles) }
    }
    return active.size == servers.size && active.toSet() == wanted()
  }

  private fun target(current: List<UserOperatorServers>): List<UserOperatorServers> {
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
      smpServers = customServers(custom.smpServers, ServerProtocol.SMP),
      xftpServers = customServers(custom.xftpServers, ServerProtocol.XFTP),
      chatRelays = custom.chatRelays.map { it.copy(enabled = false) }
    )
  }

  // Our servers enabled with their roles, every other custom server deleted, preset servers off
  private fun customServers(existing: List<UserServer>, protocol: ServerProtocol): List<UserServer> {
    val ours = servers.filter { it.protocol == protocol }
    val ourKeys = ours.map { key(it.address) }.toSet()
    val kept = mutableSetOf<String>()
    val updated = existing.map { s ->
      val k = key(s.server)
      when {
        s.preset -> s.copy(enabled = false)
        !s.deleted && k in ourKeys && kept.add(k) -> s.copy(enabled = true, roles = roles(protocol))
        else -> s.copy(enabled = false, deleted = true)
      }
    }
    val added = ours.filter { key(it.address) !in kept }.map {
      UserServer(remoteHostId = null, serverId = null, server = it.address, preset = false, tested = null, enabled = true, deleted = false, roles = roles(protocol))
    }
    return updated + added
  }
}

/**
 * The apply-again rule of [BuiltInServers], apart from it so that it can be tested without
 * loading the built-in list.
 */
object BuiltInServerRules {
  /** SHA-256 of the list, independent of its order. */
  fun hash(list: List<BuiltInServers.Server>): String {
    val text = list.map { "${it.protocol.name.lowercase()} ${it.address}" }.sorted().joinToString("\n")
    return MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
  }

  /** Whether the list has to be applied again: it changed since, or the profile does not use exactly it. */
  fun mustApply(storedHash: String?, builtInHash: String, appliedNow: Boolean): Boolean =
    storedHash != builtInHash || !appliedNow
}
