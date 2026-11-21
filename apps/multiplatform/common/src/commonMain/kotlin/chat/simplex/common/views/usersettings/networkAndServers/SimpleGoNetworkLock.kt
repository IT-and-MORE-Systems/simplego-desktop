package chat.simplex.common.views.usersettings.networkAndServers

import androidx.compose.runtime.Composable

/**
 * SimpleGo: set by the desktop while it is activated. The activation decides the servers and the
 * network mode, and they are applied at every start of the chat. While [page] is set, Network &
 * servers shows only that page instead of its whole content: the server operators with their
 * conditions, "Your servers", the SOCKS proxy with the onion hosts, saving servers and the
 * advanced network settings are not reachable, because they would connect to servers or networks
 * outside the customer's own configuration or weaken its privacy. The settings row that opens it
 * is titled [settingsTitle]. While only [connectionSection] is set, Network & servers hides those
 * rows and shows that section, read only. Other platforms keep the defaults, which change nothing.
 */
object SimpleGoNetworkLock {
  @Volatile
  var connectionSection: (@Composable () -> Unit)? = null

  @Volatile
  var page: (@Composable (close: () -> Unit) -> Unit)? = null

  @Volatile
  var settingsTitle: (@Composable () -> String)? = null

  val locked: Boolean get() = page != null || connectionSection != null
}
