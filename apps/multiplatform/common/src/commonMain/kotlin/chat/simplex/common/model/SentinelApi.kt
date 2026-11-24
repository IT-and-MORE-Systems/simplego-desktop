package chat.simplex.common.model

import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG

/**
 * SENTINEL X: the existing core commands for the built-in servers, without the chat console
 * and without alerts. The upstream wrappers (ChatController.getUserServers and the like) send
 * with log = true, which puts the command and the response, with the full server addresses
 * and their passwords, into the chat console of the developer tools, and some show an alert
 * with the response. Here only the response type is logged, never a command or its content.
 */
object SentinelApi {
  private suspend fun send(cmd: CC): API = ChatController.sendCmd(null, cmd, log = false)

  private fun logBad(name: String, r: API) = Log.e(TAG, "SentinelApi.$name: ${r.responseType}")

  suspend fun getUserServers(userId: Long): List<UserOperatorServers>? {
    val r = send(CC.ApiGetUserServers(userId))
    if (r is API.Result && r.res is CR.UserServers) return r.res.userServers
    logBad("getUserServers", r)
    return null
  }

  suspend fun validateServers(userId: Long, userServers: List<UserOperatorServers>): Pair<List<UserServersError>, List<UserServersWarning>>? {
    val r = send(CC.ApiValidateServers(userId, userServers))
    if (r is API.Result && r.res is CR.UserServersValidation) return r.res.serverErrors to r.res.serverWarnings
    logBad("validateServers", r)
    return null
  }

  suspend fun setUserServers(userId: Long, userServers: List<UserOperatorServers>): Boolean {
    val r = send(CC.ApiSetUserServers(userId, userServers))
    if (r.result is CR.CmdOk) return true
    logBad("setUserServers", r)
    return false
  }

  /** The plan for a link, with the link as the core resolved it; null on any error. */
  suspend fun connectPlan(userId: Long, link: String): CR.CRConnectionPlan? {
    val r = send(CC.APIConnectPlan(userId, link))
    if (r is API.Result && r.res is CR.CRConnectionPlan) return r.res
    logBad("connectPlan", r)
    return null
  }

  /** A contact request with the main profile; the pending connection, or null on any error. */
  suspend fun connect(userId: Long, connLink: CreatedConnLink): PendingContactConnection? {
    val r = send(CC.APIConnect(userId, incognito = false, connLink))
    if (r is API.Result && r.res is CR.SentInvitation) return r.res.connection
    if (r is API.Result && r.res is CR.SentConfirmation) return r.res.connection
    logBad("connect", r)
    return null
  }

  suspend fun setConnectionAlias(connId: Long, localAlias: String): PendingContactConnection? {
    val r = send(CC.ApiSetConnectionAlias(connId, localAlias))
    if (r is API.Result && r.res is CR.ConnectionAliasUpdated) return r.res.toConnection
    logBad("setConnectionAlias", r)
    return null
  }

  suspend fun setContactAlias(contactId: Long, localAlias: String): Contact? {
    val r = send(CC.ApiSetContactAlias(contactId, localAlias))
    if (r is API.Result && r.res is CR.ContactAliasUpdated) return r.res.toContact
    logBad("setContactAlias", r)
    return null
  }

  /** The network configuration as the core uses it; null on any error. */
  suspend fun getNetworkConfig(): NetCfg? {
    val r = send(CC.APIGetNetworkConfig())
    if (r is API.Result && r.res is CR.NetworkConfig) return r.res.networkConfig
    logBad("getNetworkConfig", r)
    return null
  }

  /** Sets the network configuration of the core, without the alert of the upstream wrapper. */
  suspend fun setNetworkConfig(cfg: NetCfg): Boolean {
    val r = send(CC.APISetNetworkConfig(cfg))
    if (r.result is CR.CmdOk) return true
    logBad("setNetworkConfig", r)
    return false
  }

  /** The existing server test: null if it passed; throws if the core sent no test result. */
  suspend fun testServer(userId: Long, server: String): ProtocolTestFailure? {
    val r = send(CC.APITestProtoServer(userId, server))
    if (r is API.Result && r.res is CR.ServerTestResult) return r.res.testFailure
    logBad("testServer", r)
    throw Exception("testServer: ${r.responseType}")
  }
}
