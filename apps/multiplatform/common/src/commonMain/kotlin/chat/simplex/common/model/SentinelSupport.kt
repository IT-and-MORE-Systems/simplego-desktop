package chat.simplex.common.model

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

/**
 * SENTINEL X: the pending contact request to the built-in support address, set by the app.
 * While it waits for the support to accept it, the chat list shows it calmly as "waiting for
 * confirmation". The support address itself is never in the UI.
 */
object SentinelSupport {
  const val LOCAL_NAME = "SENTINEL X Support"

  /** The connection id of the pending support request, if there is one. */
  val pendingConnectionId: MutableState<Long?> = mutableStateOf(null)
}
