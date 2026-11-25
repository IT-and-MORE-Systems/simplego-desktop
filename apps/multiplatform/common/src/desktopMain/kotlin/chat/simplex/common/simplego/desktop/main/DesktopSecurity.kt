package chat.simplex.common.simplego.desktop.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.common.simplego.desktop.*
import kotlinx.coroutines.*

/** What the security centre's four tiles show. */
enum class TorTile { CHECKING, NOT_CHECKED, CONNECTED, NO_CONNECTION, NOT_USED }
enum class ServerTile { CHECKING, NOT_CHECKED, COUNT, NONE }
enum class ModeTile { TOR_ONLY, TOR_CHANGEABLE, DIRECT, NOT_AS_INTENDED, UNKNOWN }

data class SecurityTiles(val tor: TorTile, val server: ServerTile, val reachable: Int, val total: Int, val mode: ModeTile, val support: SupportState?)

/**
 * SimpleGo: the security centre's checks on the laptop. The phone's checks that exist here: Tor
 * (the SOCKS greeting to the system Tor), the servers (upstream's server test of every server of
 * the activation, through Tor where the app uses it), the network mode (the core's network settings
 * read back and compared with the activation) and the support contact. The phone's device check
 * (key attestation) has no counterpart on a laptop and is left out. The connection test is the one
 * of the connection page ([ConnectionTest]); it runs when the centre opens the first time and on
 * "Verbindung testen".
 */
internal object DesktopSecurity {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var job: Job? = null

  var test by mutableStateOf(ConnectionTestState())
    private set
  var viaTor by mutableStateOf<Boolean?>(null)
    private set
  private var mode by mutableStateOf<NetworkMode?>(null)
  private var choice by mutableStateOf(TorOptionalChoice.TOR)
  private var modeApplied by mutableStateOf<Boolean?>(null)
  private var supportRequestedAt by mutableStateOf<String?>(null)
  private var supportConnectionId by mutableStateOf<Long?>(null)
  /** The addresses the last test checked, in the order of [ConnectionTestState.serverResults]. */
  var testedServers by mutableStateOf<List<String>>(emptyList())
    private set
  /** When the last test ended (milliseconds); null before the first one. */
  var testedAt by mutableStateOf<Long?>(null)
    private set

  /** The activation's network mode; null until the record was read. */
  val networkMode: NetworkMode? get() = mode

  fun tiles(): SecurityTiles {
    val t = test
    val tor = when {
      viaTor == false -> TorTile.NOT_USED
      t.testing && t.lit < 1 -> TorTile.CHECKING
      t.testing -> TorTile.CONNECTED
      t.result == ConnectionTestResult.TOR_DOWN -> TorTile.NO_CONNECTION
      t.result != null -> TorTile.CONNECTED
      else -> TorTile.NOT_CHECKED
    }
    val total = t.serverResults.size
    val reachable = t.serverResults.count { it == true }
    val server = when {
      t.testing -> ServerTile.CHECKING
      t.result == ConnectionTestResult.TOR_DOWN -> ServerTile.NONE
      t.result != null -> ServerTile.COUNT
      else -> ServerTile.NOT_CHECKED
    }
    val m = mode
    val modeTile = when {
      m == null -> ModeTile.UNKNOWN
      modeApplied == false -> ModeTile.NOT_AS_INTENDED
      m == NetworkMode.TOR_REQUIRED -> ModeTile.TOR_ONLY
      m == NetworkMode.TOR_OPTIONAL && choice == TorOptionalChoice.TOR -> ModeTile.TOR_CHANGEABLE
      else -> ModeTile.DIRECT
    }
    val support = if (m == null) null else SupportState.of(supportRequestedAt, supportConnectionId) { id ->
      chatModel.chatsContext.chats.value.mapNotNull { (it.chatInfo as? ChatInfo.Direct)?.contact }.firstOrNull { it.activeConn?.connId == id }?.ready
    }
    return SecurityTiles(tor, server, reachable, total, modeTile, support)
  }

  /** The centre opens: the record is read again; the test runs once per start of the app. */
  fun opened() {
    reload()
    if (test.finished == 0 && job?.isActive != true) run()
  }

  fun run() {
    if (job?.isActive == true) return
    val record = readRecord() ?: return
    val servers = record.servers
    val via = ConnectionPageModel.viaTor(record.mode, record.choice)
    val userId = chatModel.currentUser.value?.userId ?: return
    job = scope.launch {
      modeApplied = withContext(Dispatchers.Default) {
        try {
          CoreActivationChatCore(userId).getNetwork()?.let { it == ActivationApplier.network(record.mode, record.choice) }
        } catch (e: Exception) {
          false
        }
      }
      testedServers = servers
      ConnectionTest(Env(userId)) { test = it }.run(via, servers, test)
      testedAt = System.currentTimeMillis()
    }
  }

  private class Snapshot(val mode: NetworkMode, val choice: TorOptionalChoice, val servers: List<String>)

  private fun readRecord(): Snapshot? {
    val r = try {
      DesktopActivationStore.inDataFolder().read()
    } catch (e: ActivationStoreException) {
      null
    } ?: return null
    try {
      mode = r.networkMode
      choice = r.torOptionalChoice
      viaTor = ConnectionPageModel.viaTor(r.networkMode, r.torOptionalChoice)
      supportRequestedAt = r.supportRequestedAt
      supportConnectionId = r.supportConnectionId
      return Snapshot(r.networkMode, r.torOptionalChoice, r.configuration.smpServers + r.configuration.xftpServers)
    } finally {
      r.wipe()
    }
  }

  private fun reload() {
    readRecord()
  }

  /** The activation's network mode for the conversation header, read once. */
  fun loadRecord() {
    if (mode == null) readRecord()
  }

  /** The connection of the support contact, as the support request recorded it; null before. */
  val supportConnection: Long? get() = supportConnectionId

  /** A chat that waits: the support's connection is read again while it is not known yet. */
  fun loadSupport() {
    if (supportConnectionId == null) readRecord()
  }

  private class Env(private val userId: Long) : ConnectionTestEnv {
    override suspend fun torReachable(): Boolean = withContext(Dispatchers.IO) { TorSocksCheck.check() }

    override suspend fun testServer(address: String): Boolean {
      // upstream's server test, without the chat console log, because the command carries the address
      val r = ChatController.sendCmd(null, CC.APITestProtoServer(userId, address), log = false)
      return r is API.Result && r.res is CR.ServerTestResult && r.res.testFailure == null
    }

    override fun now(): Long = System.currentTimeMillis()

    override suspend fun delay(millis: Long) = kotlinx.coroutines.delay(millis)
  }
}
