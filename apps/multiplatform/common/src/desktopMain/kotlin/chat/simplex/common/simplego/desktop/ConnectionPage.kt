package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.ActivationRefusal
import chat.simplex.common.simplego.activation.Hosts
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.common.simplego.activation.ServerAddress
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * SimpleGo: whether the system Tor answers on its SOCKS port. A SOCKS5 greeting offering "no
 * authentication" and "username/password" (05 02 00 02); Tor is there when the reply is version 5
 * with one of the two methods. Nothing else is sent: no CONNECT, so no circuit is asked for. The
 * whole check, connect and reply, takes at most [timeoutMs].
 */
object TorSocksCheck {
  const val HOST = "127.0.0.1"
  const val PORT = 9050
  const val TIMEOUT_MS = 3_000
  private val GREETING = byteArrayOf(0x05, 0x02, 0x00, 0x02)

  fun check(port: Int = PORT, timeoutMs: Int = TIMEOUT_MS): Boolean {
    val deadline = System.nanoTime() + timeoutMs * 1_000_000L
    fun left(): Int = ((deadline - System.nanoTime()) / 1_000_000L).toInt()
    return try {
      Socket().use { socket ->
        // the address itself, so no name is ever looked up
        socket.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), port), timeoutMs)
        socket.getOutputStream().apply { write(GREETING); flush() }
        val input = socket.getInputStream()
        val reply = ByteArray(2)
        var read = 0
        while (read < 2) {
          val wait = left()
          if (wait <= 0) return false
          socket.soTimeout = wait
          val n = input.read(reply, read, 2 - read)
          if (n < 0) return false
          read += n
        }
        reply[0] == 0x05.toByte() && (reply[1] == 0x00.toByte() || reply[1] == 0x02.toByte())
      }
    } catch (e: IOException) {
      false
    }
  }
}

/** The outcome of a finished connection test. */
enum class ConnectionTestResult { OK, TOR_DOWN, SERVER_DOWN }

/**
 * The connection test as the page shows it: [lit] is the last station that lit (0 the laptop, then
 * the three Tor stations, then the server; -1 none); [serverResults] are the activation's servers
 * in order (SMP, then XFTP), null where not tested.
 */
data class ConnectionTestState(
  val testing: Boolean = false,
  val lit: Int = -1,
  val result: ConnectionTestResult? = null,
  val serverResults: List<Boolean?> = emptyList(),
  /** Counts finished tests, so the route line draws out again after each one. */
  val finished: Int = 0,
)

/** What the test needs; the tests use a fake clock. */
interface ConnectionTestEnv {
  /** The SOCKS5 greeting to the system Tor ([TorSocksCheck]). */
  suspend fun torReachable(): Boolean
  /** Upstream's server test for one server of the activation, through the app's network; true when it passed. */
  suspend fun testServer(address: String): Boolean
  fun now(): Long
  suspend fun delay(millis: Long)
}

/**
 * SimpleGo: the connection test of the connection page (Briefing Desktop 09, section 6). Only when
 * the button is pressed, never in the background. The stations light one after the other, at least
 * [STEP_MS] apart, and only when the step before them really passed: the laptop at once; the three
 * Tor stations after the Tor check passed (only while the app uses Tor); the server after every
 * server of the activation passed upstream's server test, which runs only after the Tor check passed
 * (in `direct` straight away). Tor down stops after the laptop. The result shows [END_MS] after
 * the last light, as in the design file.
 */
class ConnectionTest(private val env: ConnectionTestEnv, private val update: (ConnectionTestState) -> Unit) {
  suspend fun run(viaTor: Boolean, servers: List<String>, previous: ConnectionTestState) {
    var state = ConnectionTestState(testing = true, lit = 0, serverResults = servers.map { null }, finished = previous.finished)
    update(state)
    var lastLight = env.now()

    suspend fun waitUntil(at: Long) {
      val wait = at - env.now()
      if (wait > 0) env.delay(wait)
    }

    suspend fun light(station: Int) {
      waitUntil(lastLight + STEP_MS)
      lastLight = env.now()
      state = state.copy(lit = station)
      update(state)
    }

    suspend fun finish(result: ConnectionTestResult) {
      waitUntil(lastLight + END_MS)
      state = state.copy(testing = false, result = result, finished = state.finished + 1)
      update(state)
    }

    if (viaTor && !env.torReachable()) {
      finish(ConnectionTestResult.TOR_DOWN)
      return
    }
    val results = coroutineScope {
      // the servers are tested while the Tor stations light one after the other
      val tests = async {
        servers.map { address ->
          try {
            env.testServer(address)
          } catch (e: Exception) {
            if (e is CancellationException) throw e
            false
          }
        }
      }
      if (viaTor) for (station in 1..3) light(station)
      tests.await()
    }
    state = state.copy(serverResults = results)
    if (results.all { it }) {
      light(if (viaTor) SERVER_TOR else SERVER_DIRECT)
      finish(ConnectionTestResult.OK)
    } else {
      // the server does not light; the result follows the pause it would have lit after
      waitUntil(lastLight + STEP_MS)
      lastLight = env.now()
      finish(ConnectionTestResult.SERVER_DOWN)
    }
  }

  companion object {
    const val STEP_MS = 360L
    const val END_MS = 520L
    const val SERVER_TOR = 4
    const val SERVER_DIRECT = 1
  }
}

/** The support contact: no request yet, waiting for the support's confirmation, or connected. */
enum class SupportState { NOT_SENT, PENDING, CONNECTED;
  companion object {
    /** From the record and the chat model: [contactReady] says whether the contact of a connection is connected (null: not a contact). */
    fun of(requestedAt: String?, connectionId: Long?, contactReady: (Long) -> Boolean?): SupportState = when {
      requestedAt == null -> NOT_SENT
      connectionId != null && contactReady(connectionId) == true -> CONNECTED
      else -> PENDING
    }
  }
}

/** The station discs of the route (design file: `endDisc`, `torDisc`). */
enum class StationLook {
  /** End station: the gold ring; Tor station: gold, scaled 1.12. */
  ON,
  /** End station before it lit: `#161618` with a `#3A321C` ring. */
  OFF,
  /** Tor station before it lit: `#8C6D1F`. */
  WAITING,
  /** Tor station after Tor was not reachable: `#2A2416`. */
  DIMMED,
  /** Server station that could not be reached: dashed `#FB923C` frame at 70 %. */
  WARN,
}

enum class StationKind { LAPTOP, TOR, SERVER }

/** One station: its kind, look, whether its label is the warning colour, and for the server whether its icon is dimmed. */
data class RouteStation(val kind: StationKind, val look: StationLook, val labelWarn: Boolean = false, val torLabel: Boolean = false, val iconDim: Boolean = false)

enum class NetRow { TOR_REQUIRED, TOR_OPTIONAL, DIRECT }
enum class CheckStatus { NOT_CHECKED, CHECKING, REACHABLE, UNREACHABLE }
enum class ServerKind { MESSAGES, FILES }
data class ServerRow(val kind: ServerKind, val host: String, val status: CheckStatus)
enum class PageHint { TOR_DOWN, SERVER_DOWN }
enum class TestPlateLabel { TEST, TEST_AGAIN, CHECKING }

/** Everything the connection page draws. */
data class ConnectionPage(
  val viaTor: Boolean,
  val route: List<RouteStation>,
  /** The gold line draws out from the centre (once after the page opens and after each finished test). */
  val showRun: Boolean,
  val runGeneration: Int,
  /** The line and the route card's 2 px frame in `#FB923C`. */
  val warn: Boolean,
  val hint: PageHint?,
  val netRow: NetRow,
  val torSwitchOn: Boolean,
  /** The row "Tor on this laptop", only while the app uses Tor. */
  val torStatus: CheckStatus?,
  val servers: List<ServerRow>,
  val support: SupportState,
  val customerRef: String,
  val activatedOn: Long?,
  val plate: TestPlateLabel,
  val plateEnabled: Boolean,
  val dialog: Boolean,
)

/** What the page is drawn from: the record, the user's choice, the support state, the test and the dialog. */
class ConnectionPageInput(
  val mode: NetworkMode,
  val choice: TorOptionalChoice,
  val smpServers: List<String>,
  val xftpServers: List<String>,
  val customerRef: String,
  val activatedAt: Long?,
  val support: SupportState,
  val test: ConnectionTestState,
  val dialog: Boolean,
)

/**
 * SimpleGo: the model of the connection page (`settings-connection-desktop.dc.html`): plain Kotlin,
 * no Compose. [page] turns the input into everything the page draws; the switch and the dialog
 * are decided here as well.
 */
object ConnectionPageModel {
  fun viaTor(mode: NetworkMode, choice: TorOptionalChoice): Boolean =
    mode == NetworkMode.TOR_REQUIRED || (mode == NetworkMode.TOR_OPTIONAL && choice == TorOptionalChoice.TOR)

  fun page(input: ConnectionPageInput): ConnectionPage {
    val viaTor = viaTor(input.mode, input.choice)
    val t = input.test
    val torDown = !t.testing && t.result == ConnectionTestResult.TOR_DOWN
    val serverDown = !t.testing && t.result == ConnectionTestResult.SERVER_DOWN
    val serverIndex = if (viaTor) ConnectionTest.SERVER_TOR else ConnectionTest.SERVER_DIRECT

    val route = buildList {
      add(RouteStation(StationKind.LAPTOP, StationLook.ON))
      if (viaTor) {
        for (k in 1..3) {
          val look = when {
            t.testing -> if (t.lit >= k) StationLook.ON else StationLook.WAITING
            torDown -> StationLook.DIMMED
            else -> StationLook.ON
          }
          add(RouteStation(StationKind.TOR, look, labelWarn = torDown, torLabel = k == 2))
        }
      }
      val server = when {
        t.testing -> if (t.lit >= serverIndex) StationLook.ON else StationLook.OFF
        torDown -> StationLook.OFF
        serverDown -> StationLook.WARN
        else -> StationLook.ON
      }
      add(RouteStation(StationKind.SERVER, server, iconDim = torDown))
    }

    val torStatus = if (!viaTor) null else when {
      t.testing -> CheckStatus.CHECKING
      t.result == ConnectionTestResult.OK || t.result == ConnectionTestResult.SERVER_DOWN -> CheckStatus.REACHABLE
      t.result == ConnectionTestResult.TOR_DOWN -> CheckStatus.UNREACHABLE
      else -> CheckStatus.NOT_CHECKED
    }

    val addresses = input.smpServers.map { ServerKind.MESSAGES to it } + input.xftpServers.map { ServerKind.FILES to it }
    val servers = addresses.mapIndexed { i, (kind, address) ->
      val status = when {
        t.testing -> if (t.lit >= serverIndex) CheckStatus.REACHABLE else CheckStatus.CHECKING
        t.result == ConnectionTestResult.OK -> CheckStatus.REACHABLE
        t.result == ConnectionTestResult.SERVER_DOWN -> when (t.serverResults.getOrNull(i)) {
          true -> CheckStatus.REACHABLE
          false -> CheckStatus.UNREACHABLE
          null -> CheckStatus.NOT_CHECKED
        }
        else -> CheckStatus.NOT_CHECKED
      }
      ServerRow(kind, hostLabel(kind, address, viaTor), status)
    }

    return ConnectionPage(
      viaTor = viaTor,
      route = route,
      showRun = !t.testing && !torDown && !serverDown,
      runGeneration = t.finished,
      warn = torDown || serverDown,
      hint = if (torDown) PageHint.TOR_DOWN else if (serverDown) PageHint.SERVER_DOWN else null,
      netRow = when (input.mode) {
        NetworkMode.TOR_REQUIRED -> NetRow.TOR_REQUIRED
        NetworkMode.TOR_OPTIONAL -> NetRow.TOR_OPTIONAL
        NetworkMode.DIRECT -> NetRow.DIRECT
      },
      torSwitchOn = input.choice == TorOptionalChoice.TOR,
      torStatus = torStatus,
      servers = servers,
      support = input.support,
      customerRef = input.customerRef,
      activatedOn = input.activatedAt,
      plate = when {
        t.testing -> TestPlateLabel.CHECKING
        t.result != null -> TestPlateLabel.TEST_AGAIN
        else -> TestPlateLabel.TEST
      },
      plateEnabled = !t.testing,
      dialog = input.dialog && input.mode == NetworkMode.TOR_OPTIONAL,
    )
  }

  /** The switch was pressed: from Tor it asks first (the warning); back to Tor it is at once. */
  sealed class SwitchAction {
    object AskFirst : SwitchAction()
    class Choose(val choice: TorOptionalChoice) : SwitchAction()
  }

  fun onSwitch(mode: NetworkMode, choice: TorOptionalChoice): SwitchAction? = when {
    mode != NetworkMode.TOR_OPTIONAL -> null
    choice == TorOptionalChoice.TOR -> SwitchAction.AskFirst
    else -> SwitchAction.Choose(TorOptionalChoice.TOR)
  }

  /**
   * The host a server row shows: the onion host while the app uses Tor, else the first other host,
   * shortened to its first and last four characters as the activation core masks hosts (the design
   * file shows `test...s6yd.onion`), with the port where the address has one.
   */
  fun hostLabel(kind: ServerKind, address: String, viaTor: Boolean): String {
    val scheme = if (kind == ServerKind.MESSAGES) "smp" else "xftp"
    val parsed = try {
      ServerAddress.parse(address, scheme)
    } catch (e: ActivationRefusal) {
      return ""
    }
    val onion = parsed.hosts.firstOrNull { it.endsWith(".onion") }
    val other = parsed.hosts.firstOrNull { !it.endsWith(".onion") }
    val host = (if (viaTor) onion ?: other else other ?: onion) ?: return ""
    val shown = Hosts.mask(host)
    return if (parsed.port != null) "$shown:${parsed.port}" else shown
  }

  /** The activation date in the laptop's time zone: `21.11.2026` in German, `21 Nov 2026` in English. */
  fun formatDate(seconds: Long, language: String, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val d = Instant.fromEpochSeconds(seconds).toLocalDateTime(zone).date
    return if (language == "de") {
      "${d.dayOfMonth.toString().padStart(2, '0')}.${d.monthNumber.toString().padStart(2, '0')}.${d.year}"
    } else {
      val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
      "${d.dayOfMonth} ${months[d.monthNumber - 1]} ${d.year}"
    }
  }
}
