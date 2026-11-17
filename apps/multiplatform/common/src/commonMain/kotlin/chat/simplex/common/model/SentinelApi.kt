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

  /** The existing server test: null if it passed; throws if the core sent no test result. */
  suspend fun testServer(userId: Long, server: String): ProtocolTestFailure? {
    val r = send(CC.APITestProtoServer(userId, server))
    if (r is API.Result && r.res is CR.ServerTestResult) return r.res.testFailure
    logBad("testServer", r)
    throw Exception("testServer: ${r.responseType}")
  }
}
