package chat.simplex.common.model

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

/**
 * SENTINEL X: the pending contact request to the built-in support address, set by the app.
 * While it waits for the support to accept it, the chat list shows it calmly as "waiting for
 * confirmation". The support address itself is never in the UI.
 */
object SentinelSupport {
  const val LOCAL_NAME = "SimpleGo Support"

  /** The local name that installs from before the SimpleGo name stored for the support. */
  const val OLD_LOCAL_NAME = "SENTINEL X Support"

  /** The connection id of the pending support request, if there is one. */
  val pendingConnectionId: MutableState<Long?> = mutableStateOf(null)

  sealed class OldNameTarget {
    data class Connection(val connId: Long): OldNameTarget()
    data class Contact(val contactId: Long): OldNameTarget()
  }

  /**
   * The support request or the accepted support contact that still has [OLD_LOCAL_NAME], found
   * only by the stored connection id of the request (the accepted contact keeps that connection),
   * never by the name alone. Null if there is none, or without a stored id.
   */
  fun oldNameTarget(chats: List<ChatInfo>, supportConnId: Long?): OldNameTarget? {
    if (supportConnId == null) return null
    for (chat in chats) {
      when (chat) {
        is ChatInfo.ContactConnection ->
          if (chat.contactConnection.pccConnId == supportConnId && chat.contactConnection.localAlias == OLD_LOCAL_NAME) {
            return OldNameTarget.Connection(supportConnId)
          }
        is ChatInfo.Direct ->
          if (chat.contact.activeConn?.connId == supportConnId && chat.contact.localAlias == OLD_LOCAL_NAME) {
            return OldNameTarget.Contact(chat.contact.contactId)
          }
        else -> {}
      }
    }
    return null
  }
}
