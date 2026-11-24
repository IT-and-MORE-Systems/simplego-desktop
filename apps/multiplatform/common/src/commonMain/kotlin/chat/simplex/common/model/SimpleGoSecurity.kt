package chat.simplex.common.model

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.*
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket

/** The result of the device check (hardware key attestation, Android). */
enum class DeviceCheck { PASSED, BOOTLOADER_OPEN, NOT_GRAPHENEOS, NOT_CHECKABLE }

/** The result of the notifications check: the rule of B12 in force, or notifications switched off. */
enum class NotificationsCheck { CALCULATOR_ONLY, OFF, FAILED }

/**
 * SimpleGo: what the security centre reads from the phone. The Android app sets these at start;
 * the defaults fail every check, so that nothing passes on a platform that does not set them.
 */
object SimpleGoSecurityHooks {
  /** The stored network mode is in force in the core (read back). */
  @Volatile
  var networkModeApplied: suspend () -> Boolean = { false }

  /** The lock on leaving the app and on screen off is installed. */
  @Volatile
  var lockInstalled: () -> Boolean = { false }

  @Volatile
  var notifications: () -> NotificationsCheck = { NotificationsCheck.FAILED }

  /** Blocks for the key generation: called on [Dispatchers.IO]. */
  @Volatile
  var device: () -> DeviceCheck = { DeviceCheck.NOT_CHECKABLE }
}

/** The six checks of the security centre, in their order. */
enum class SecurityCheck { TOR, SERVERS, NETWORK_MODE, LOCK, NOTIFICATIONS, DEVICE }

/** What a finished check found; the texts belong to the screen. */
sealed class SecurityResult(val passed: Boolean) {
  object TorConnected : SecurityResult(true)
  object TorNoConnection : SecurityResult(false)
  class Servers(val reachable: Int, val total: Int) : SecurityResult(total > 0 && reachable == total)
  object ModeLocked : SecurityResult(true)
  object ModeWrong : SecurityResult(false)
  object LockOnLeave : SecurityResult(true)
  object LockMissing : SecurityResult(false)
  class Notifications(val check: NotificationsCheck) : SecurityResult(check != NotificationsCheck.FAILED)
  class Device(val check: DeviceCheck) : SecurityResult(check == DeviceCheck.PASSED)
}

/**
 * The results of the security centre, in memory only and cleared on every lock ([clear]). A run
 * goes through the checks one after the other; each one shows its spinner for at least
 * [MIN_CHECK_MS], so that the sequence reads as in the design even when a check is faster.
 * State is read and written on the main thread.
 */
object SimpleGoSecurityCentre {
  const val MIN_CHECK_MS = 420L

  /** The finished checks of this unlock. */
  val results = mutableStateOf<Map<SecurityCheck, SecurityResult>>(emptyMap())

  /** The check that runs now, or null. */
  val running = mutableStateOf<SecurityCheck?>(null)

  /** A run of all six (the security centre) is in progress. */
  val runningAll = mutableStateOf(false)

  /** Checks 1 and 2 run (the Tor page, or the first part of a full run). */
  val runningTor = mutableStateOf(false)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var job: Job? = null

  /** All six checks have results from this unlock. */
  val complete: Boolean get() = results.value.keys.containsAll(SecurityCheck.entries)

  val passedCount: Int get() = results.value.values.count { it.passed }

  /** Forgets every result and stops a run; called by the lock. */
  fun clear() {
    job?.cancel()
    job = null
    results.value = emptyMap()
    running.value = null
    runningAll.value = false
    runningTor.value = false
  }

  /** "Verbindung testen": all six again, one after the other. */
  fun runAll() {
    if (runningAll.value) return
    // A run of checks 1 and 2 for the settings may be in progress, possibly starting a stopped
    // chat: it is not cancelled, the full run starts when it has ended
    val previous = job?.takeIf { it.isActive }
    runningAll.value = true
    job = scope.launch {
      try {
        previous?.join()
        results.value = emptyMap()
        runningTor.value = true
        runTorAndServers()
        runningTor.value = false
        step(SecurityCheck.NETWORK_MODE) { if (SimpleGoSecurityHooks.networkModeApplied()) SecurityResult.ModeLocked else SecurityResult.ModeWrong }
        step(SecurityCheck.LOCK) { if (SimpleGoSecurityHooks.lockInstalled()) SecurityResult.LockOnLeave else SecurityResult.LockMissing }
        step(SecurityCheck.NOTIFICATIONS) { SecurityResult.Notifications(SimpleGoSecurityHooks.notifications()) }
        step(SecurityCheck.DEVICE) { SecurityResult.Device(withContext(Dispatchers.IO) { SimpleGoSecurityHooks.device() }) }
      } finally {
        running.value = null
        runningAll.value = false
        runningTor.value = false
      }
    }
  }

  /** "Verbindung prüfen" of the Tor page: checks 1 and 2, for both pages. */
  fun runTor() {
    if (job?.isActive == true) return
    results.value = results.value - SecurityCheck.TOR - SecurityCheck.SERVERS
    runningTor.value = true
    job = scope.launch {
      try {
        runTorAndServers()
      } finally {
        running.value = null
        runningTor.value = false
      }
    }
  }

  /**
   * Check 1 needs the result of check 2: the route is proven only if Orbot's SOCKS port answers
   * and at least one of our servers, which are onion only, is reached through it. A stopped
   * chat is started first, the same way as "Erneut versuchen" (servers, network mode and server
   * check); if that fails, both checks fail.
   */
  private suspend fun runTorAndServers() {
    var servers: SecurityResult.Servers? = null
    step(SecurityCheck.TOR) {
      val running = chatModel.chatRunning.value == true || SentinelServerCheck.restartChat()
      val socks = withContext(Dispatchers.IO) { SocksCheck.handshake(SocksCheck.HOST, SocksCheck.PORT) }
      val s = if (running) testServers() else SecurityResult.Servers(0, 0)
      servers = s
      if (socks && s.reachable > 0) SecurityResult.TorConnected else SecurityResult.TorNoConnection
    }
    step(SecurityCheck.SERVERS) { servers ?: SecurityResult.Servers(0, 0) }
  }

  /** The existing server test of B08 for every configured SMP and XFTP server. */
  private suspend fun testServers(): SecurityResult.Servers {
    val userId = chatModel.currentUser.value?.userId ?: return SecurityResult.Servers(0, 0)
    val list = SentinelApi.getUserServers(userId)?.let(::sentinelActiveServersOf) ?: return SecurityResult.Servers(0, 0)
    var reachable = 0
    for (address in list) {
      val ok = try {
        val failure = SentinelApi.testServer(userId, address)
        // Only the protocol, the test step and the kind of error: an error can carry the address
        if (failure != null) Log.e(TAG, "SimpleGoSecurityCentre: ${address.substringBefore("://")} server test failed at ${failure.testStep.name}: ${failure.testError.javaClass.simpleName}")
        failure == null
      } catch (e: Exception) {
        Log.e(TAG, "SimpleGoSecurityCentre: server test without a result")
        false
      }
      if (ok) reachable++
    }
    return SecurityResult.Servers(reachable, list.size)
  }

  private suspend fun step(check: SecurityCheck, block: suspend () -> SecurityResult) {
    running.value = check
    val started = System.currentTimeMillis()
    val result = try {
      block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "SimpleGoSecurityCentre: ${check.name} failed: ${e.javaClass.simpleName}")
      failed(check)
    }
    val left = MIN_CHECK_MS - (System.currentTimeMillis() - started)
    if (left > 0) delay(left)
    results.value = results.value + (check to result)
  }

  private fun failed(check: SecurityCheck): SecurityResult = when (check) {
    SecurityCheck.TOR -> SecurityResult.TorNoConnection
    SecurityCheck.SERVERS -> SecurityResult.Servers(0, 0)
    SecurityCheck.NETWORK_MODE -> SecurityResult.ModeWrong
    SecurityCheck.LOCK -> SecurityResult.LockMissing
    SecurityCheck.NOTIFICATIONS -> SecurityResult.Notifications(NotificationsCheck.FAILED)
    SecurityCheck.DEVICE -> SecurityResult.Device(DeviceCheck.NOT_CHECKABLE)
  }
}

/** The addresses of the servers the profile uses (as the server list of B08 shows them). */
fun sentinelActiveServersOf(groups: List<UserOperatorServers>): List<String> =
  groups.filter { it.operator == null || it.operator.enabled }.flatMap { g ->
    g.smpServers.filter { it.enabled && !it.deleted }.map { it.server } +
      g.xftpServers.filter { it.enabled && !it.deleted }.map { it.server }
  }

/** Whether a SOCKS5 proxy answers a handshake: the greeting with "no authentication" and "username/password". */
object SocksCheck {
  const val HOST = "127.0.0.1"
  const val PORT = 9050
  private const val TIMEOUT_MS = 3000

  fun handshake(host: String, port: Int): Boolean =
    try {
      Socket().use { s ->
        s.connect(InetSocketAddress(host, port), TIMEOUT_MS)
        s.soTimeout = TIMEOUT_MS
        s.getOutputStream().apply { write(byteArrayOf(0x05, 0x02, 0x00, 0x02)); flush() }
        isAccepted(readReply(s.getInputStream()))
      }
    } catch (e: Exception) {
      false
    }

  private fun readReply(input: InputStream): ByteArray {
    val reply = ByteArray(2)
    var n = 0
    while (n < 2) {
      val r = input.read(reply, n, 2 - n)
      if (r < 0) break
      n += r
    }
    return reply.copyOf(n)
  }

  /** Version 5 and one of the offered methods. */
  fun isAccepted(reply: ByteArray): Boolean =
    reply.size == 2 && reply[0] == 0x05.toByte() && (reply[1] == 0x00.toByte() || reply[1] == 0x02.toByte())
}
