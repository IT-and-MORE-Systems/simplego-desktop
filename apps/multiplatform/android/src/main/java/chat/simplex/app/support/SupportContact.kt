package chat.simplex.app.support

import android.content.Context
import chat.simplex.app.TAG
import chat.simplex.app.servers.BuiltInSecrets
import chat.simplex.app.servers.BuiltInServers
import chat.simplex.common.model.*
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.androidAppContext
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

/**
 * After the setup, a contact request to the built-in support address (the support's own
 * desktop profile, which accepts every phone by hand), with the local name "SENTINEL X
 * Support" for the pending connection. In the background only: the setup never waits for it
 * and nothing is shown if it fails. Until the request was sent once it is retried quietly
 * with a back-off, and again at every start of the chat (for example while Tor is not ready).
 * The address is never shown, shared or logged; the core commands go without the chat
 * console ([SentinelApi]).
 */
object SupportContact {
  private const val PREFS = "sentinelx"
  private const val PREF_SENT = "supportRequestSent"
  private const val PREF_CONN_ID = "supportConnectionId"
  private const val PREF_ALIAS_SET = "supportAliasSet"

  private const val FIRST_RETRY_MS = 15_000L
  private const val MAX_RETRY_MS = 10 * 60_000L

  private val running = AtomicBoolean(false)

  private fun prefs() = androidAppContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  fun ensureRequested() {
    val p = prefs()
    if (p.contains(PREF_CONN_ID)) SentinelSupport.pendingConnectionId.value = p.getLong(PREF_CONN_ID, 0)
    renameOldName(if (p.contains(PREF_CONN_ID)) p.getLong(PREF_CONN_ID, 0) else null)
    if (p.getBoolean(PREF_SENT, false) && p.getBoolean(PREF_ALIAS_SET, false)) return
    if (!running.compareAndSet(false, true)) return
    CoroutineScope(Dispatchers.Default).launch {
      try {
        var wait = FIRST_RETRY_MS
        while (!attempt()) {
          delay(wait)
          wait = (wait * 2).coerceAtMost(MAX_RETRY_MS)
        }
      } finally {
        running.set(false)
      }
    }
  }

  // Earlier installs stored the old local name for the support: renamed once, without any UI, and
  // the log names neither the contact nor its address
  private fun renameOldName(supportConnId: Long?) {
    CoroutineScope(Dispatchers.Default).launch {
      if (chatModel.chatRunning.value != true) return@launch
      val chats = withContext(Dispatchers.Main) { chatModel.chats.value.map { it.chatInfo } }
      val renamed = when (val target = SentinelSupport.oldNameTarget(chats, supportConnId)) {
        is SentinelSupport.OldNameTarget.Connection ->
          SentinelApi.setConnectionAlias(target.connId, SentinelSupport.LOCAL_NAME)?.also {
            withContext(Dispatchers.Main) { chatModel.chatsContext.updateContactConnection(null, it) }
          } != null
        is SentinelSupport.OldNameTarget.Contact ->
          SentinelApi.setContactAlias(target.contactId, SentinelSupport.LOCAL_NAME)?.also {
            withContext(Dispatchers.Main) { chatModel.chatsContext.updateContact(null, it) }
          } != null
        null -> false
      }
      Log.i(TAG, "SupportContact: renamed: ${if (renamed) 1 else 0}")
    }
  }

  // True when there is nothing more to do
  private suspend fun attempt(): Boolean {
    if (chatModel.chatRunning.value != true) return false
    val userId = chatModel.currentUser.value?.userId ?: return false
    val p = prefs()
    if (!p.getBoolean(PREF_SENT, false)) {
      // The request creates a connection: only with exactly the built-in servers in use
      if (!BuiltInServers.ensureApplied()) return false
      val plan = SentinelApi.connectPlan(userId, BuiltInSecrets.SUPPORT_ADDRESS) ?: return false
      val addressPlan = (plan.connectionPlan as? ConnectionPlan.ContactAddress)?.contactAddressPlan
      when (addressPlan) {
        is ContactAddressPlan.Ok -> {
          val pcc = SentinelApi.connect(userId, plan.connLink) ?: return false
          p.edit().putBoolean(PREF_SENT, true).putLong(PREF_CONN_ID, pcc.pccConnId).apply()
          SentinelSupport.pendingConnectionId.value = pcc.pccConnId
          withContext(Dispatchers.Main) { chatModel.chatsContext.updateContactConnection(null, pcc) }
          Log.i(TAG, "SupportContact: request sent")
        }
        is ContactAddressPlan.ConnectingConfirmReconnect, is ContactAddressPlan.ConnectingProhibit,
        is ContactAddressPlan.Known, is ContactAddressPlan.ContactViaAddress -> {
          // Already requested or connected (for example the preferences were cleared)
          p.edit().putBoolean(PREF_SENT, true).putBoolean(PREF_ALIAS_SET, true).apply()
          Log.i(TAG, "SupportContact: already requested")
          return true
        }
        is ContactAddressPlan.OwnLink -> {
          Log.e(TAG, "SupportContact: the support address is this profile's own address")
          return true
        }
        null -> {
          if (plan.connectionPlan is ConnectionPlan.Error) return false
          Log.e(TAG, "SupportContact: the support address is not a contact address")
          return true
        }
      }
    }
    if (!p.getBoolean(PREF_ALIAS_SET, false)) {
      val connId = p.getLong(PREF_CONN_ID, -1)
      if (connId < 0) return true
      val pcc = SentinelApi.setConnectionAlias(connId, SentinelSupport.LOCAL_NAME) ?: return false
      p.edit().putBoolean(PREF_ALIAS_SET, true).apply()
      withContext(Dispatchers.Main) { chatModel.chatsContext.updateContactConnection(null, pcc) }
    }
    return true
  }
}
