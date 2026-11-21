package chat.simplex.common.views.usersettings.networkAndServers

import androidx.compose.runtime.Composable

/**
 * SimpleGo: set by the desktop while it is activated. The activation decides the servers and the
 * network mode, and they are applied at every start of the chat. While [connectionSection] is
 * set, Network & servers hides everything that would connect to servers or networks outside the
 * customer's own configuration during a session: the server operators with their conditions,
 * the editing of "Your servers", the SOCKS proxy switch and its settings (with the onion hosts),
 * and saving servers. In their place it shows [connectionSection], read only. Other platforms
 * keep the default, which changes nothing.
 */
object SimpleGoNetworkLock {
  @Volatile
  var connectionSection: (@Composable () -> Unit)? = null

  val locked: Boolean get() = connectionSection != null
}
