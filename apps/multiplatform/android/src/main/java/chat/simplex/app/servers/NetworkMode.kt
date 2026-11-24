package chat.simplex.app.servers

import android.content.Context
import chat.simplex.app.TAG
import chat.simplex.common.model.*
import chat.simplex.common.platform.androidAppContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The network mode of the phone. Phones have one mode today, [TOR_REQUIRED]: every connection
 * goes through Orbot's SOCKS proxy at 127.0.0.1:9050, and only onion hosts are used. The
 * activation import will set the mode later (request 38) through [NetworkModeStore.set].
 */
enum class NetworkMode(val value: String) {
  TOR_REQUIRED("tor_required");

  companion object {
    val DEFAULT = TOR_REQUIRED

    /** The mode for a stored [value]; null for a value this app does not know. */
    fun of(value: String?): NetworkMode? = entries.firstOrNull { it.value == value }
  }
}

/**
 * The one place of the stored network mode: the preferences of the built-in servers, default
 * [NetworkMode.DEFAULT]. An unknown stored value is no mode: the chat does not run with it.
 */
object NetworkModeStore {
  private const val PREF_MODE = "networkMode"

  private fun prefs() = androidAppContext.getSharedPreferences(BuiltInServers.PREFS, Context.MODE_PRIVATE)

  fun get(): NetworkMode? = NetworkMode.of(prefs().getString(PREF_MODE, NetworkMode.DEFAULT.value))

  /** For the activation import. */
  fun set(mode: NetworkMode) {
    prefs().edit().putString(PREF_MODE, mode.value).apply()
  }
}

/**
 * Applies the stored network mode on every start of the chat (SentinelChatStart), right after
 * the built-in servers, and reads it back from the core. When it cannot be applied, the chat
 * stops again, as for the servers. The upstream screens that change the SOCKS proxy or the host
 * mode are not reachable on Android, so nothing changes the mode during a session.
 */
object NetworkModeApply {
  private val mutex = Mutex()

  /** True if the stored mode is in force in the core now. Logs only the result. */
  suspend fun ensureApplied(): Boolean = mutex.withLock {
    val mode = NetworkModeStore.get()
    val result = mode != null && apply(mode)
    android.util.Log.i(TAG, "NetworkMode: ${if (result) "ok" else "failed"}")
    result
  }

  /** The stored mode is in force in the core, without changing anything. */
  suspend fun isApplied(): Boolean {
    val mode = NetworkModeStore.get() ?: return false
    val cfg = SentinelApi.getNetworkConfig() ?: return false
    return NetworkModeRules.isApplied(mode, cfg)
  }

  private suspend fun apply(mode: NetworkMode): Boolean {
    val current = SentinelApi.getNetworkConfig() ?: return false
    if (!NetworkModeRules.isApplied(mode, current)) {
      val target = NetworkModeRules.target(mode, current)
      if (!SentinelApi.setNetworkConfig(target)) return false
    }
    val after = SentinelApi.getNetworkConfig() ?: return false
    if (!NetworkModeRules.isApplied(mode, after)) return false
    // The app's own preferences say the same, so that the next start sets it before the chat runs
    val prefs = ChatController.appPrefs
    prefs.networkProxy.set(NetworkModeRules.TOR_PROXY)
    ChatController.setNetCfg(after)
    return true
  }
}

/** The rules of [NetworkMode], apart from the core so that they can be tested. */
object NetworkModeRules {
  const val SOCKS_HOST = "127.0.0.1"
  const val SOCKS_PORT = 9050

  /** Orbot's SOCKS port, with the random credentials that isolate the connections of each server. */
  val TOR_PROXY = NetworkProxy(host = SOCKS_HOST, port = SOCKS_PORT, auth = NetworkProxyAuth.ISOLATE)

  /** [current] with the settings of [mode]; every other setting stays as it is. */
  fun target(mode: NetworkMode, current: NetCfg): NetCfg = when (mode) {
    NetworkMode.TOR_REQUIRED ->
      current.copy(socksProxy = TOR_PROXY.toProxyString(), socksMode = SocksMode.Always).withOnionHosts(OnionHosts.REQUIRED)
  }

  fun isApplied(mode: NetworkMode, cfg: NetCfg): Boolean = when (mode) {
    NetworkMode.TOR_REQUIRED ->
      isTorProxy(cfg.socksProxy) && cfg.socksMode == SocksMode.Always && cfg.onionHosts == OnionHosts.REQUIRED
  }

  /**
   * Whether [socksProxy] (the core's form: optional "user:password@", host, optional ":port",
   * port 9050 when missing) is 127.0.0.1:9050. Credentials are allowed, any other host is not.
   */
  fun isTorProxy(socksProxy: String?): Boolean {
    val proxy = socksProxy?.substringAfterLast('@') ?: return false
    if (proxy.startsWith("[")) return false
    val host = proxy.substringBefore(':')
    val port = if (':' in proxy) proxy.substringAfter(':').toIntOrNull() ?: return false else SOCKS_PORT
    return host == SOCKS_HOST && port == SOCKS_PORT
  }
}
