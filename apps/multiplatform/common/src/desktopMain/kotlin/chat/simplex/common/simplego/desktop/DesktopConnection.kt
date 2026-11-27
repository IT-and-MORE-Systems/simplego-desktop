package chat.simplex.common.simplego.desktop

import androidx.compose.runtime.*
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.simplego.activation.NetworkMode
import kotlinx.coroutines.*

/** The parts of the record the connection page shows; no key, no password. */
private class PageRecord(
  val mode: NetworkMode,
  val choice: TorOptionalChoice,
  val smp: List<String>,
  val xftp: List<String>,
  val customerRef: String,
  val activatedAt: Long?,
  val supportRequestedAt: String?,
  val supportConnectionId: Long?,
)

/**
 * SimpleGo: the connection page while the desktop is activated (Briefing Desktop 09, sections 5 and
 * 6). It reads the record, keeps the test and the dialog, and does what the page's controls ask:
 * the test only when the button is pressed, the `tor_optional` choice written to the record and
 * applied at once. [ConnectionPageModel] decides what is shown; [ConnectionPageView] draws it.
 */
/** Whether the contact of the support's connection is connected, read from the chat list (null: not a contact). */
internal fun supportContactReady(connectionId: Long): Boolean? = chatModel.chatsContext.chats.value
  .mapNotNull { (it.chatInfo as? ChatInfo.Direct)?.contact }
  .firstOrNull { it.activeConn?.connId == connectionId }
  ?.ready

internal class DesktopConnection(
  private val store: DesktopActivationStore,
  private val scope: CoroutineScope,
  private val onApplied: (Boolean) -> Unit,
) {
  private var record by mutableStateOf<PageRecord?>(null)
  private var test by mutableStateOf(ConnectionTestState())
  private var dialog by mutableStateOf(false)
  private var running: Job? = null

  fun reload() {
    val r = try {
      store.read()
    } catch (e: ActivationStoreException) {
      null
    } ?: run {
      record = null
      return
    }
    try {
      val c = r.configuration
      record = PageRecord(r.networkMode, r.torOptionalChoice, c.smpServers, c.xftpServers, r.customerRef, r.activationDate(), r.supportRequestedAt, r.supportConnectionId)
    } finally {
      r.wipe()
    }
  }

  @Composable
  fun Page(language: String, reducedMotion: Boolean) {
    val r = record ?: return
    val support = SupportState.of(r.supportRequestedAt, r.supportConnectionId) { id -> contactReady(id) }
    val page = ConnectionPageModel.page(
      ConnectionPageInput(r.mode, r.choice, r.smp, r.xftp, r.customerRef, r.activatedAt, support, test, dialog)
    )
    ConnectionPageView(page, language, reducedMotion, ConnectionPageActions(
      test = ::runTest,
      switchTor = ::switchTor,
      leaveTor = { dialog = false; choose(TorOptionalChoice.DIRECT) },
      keepTor = { dialog = false },
    ))
  }

  private fun contactReady(connectionId: Long): Boolean? = supportContactReady(connectionId)

  private fun runTest() {
    val r = record ?: return
    if (running?.isActive == true) return
    val userId = chatModel.currentUser.value?.userId ?: return
    val viaTor = ConnectionPageModel.viaTor(r.mode, r.choice)
    running = scope.launch {
      ConnectionTest(TestEnv(userId)) { test = it }.run(viaTor, r.smp + r.xftp, test)
    }
  }

  private fun switchTor() {
    val r = record ?: return
    when (val action = ConnectionPageModel.onSwitch(r.mode, r.choice)) {
      ConnectionPageModel.SwitchAction.AskFirst -> dialog = true
      is ConnectionPageModel.SwitchAction.Choose -> choose(action.choice)
      null -> {}
    }
  }

  /** Writes the choice into the record and applies it at once, as a live change of the network settings. */
  private fun choose(choice: TorOptionalChoice) {
    running?.cancel()
    test = ConnectionTestState(finished = test.finished)
    scope.launch(Dispatchers.Default) {
      val stored = try {
        store.read()
      } catch (e: ActivationStoreException) {
        null
      } ?: return@launch
      val changed = stored.withTorOptionalChoice(choice)
      try {
        store.write(changed)
        val userId = chatModel.currentUser.value?.userId
        val result = if (userId == null) null else ActivationApplier(CoreActivationChatCore(userId)).apply(changed.configuration, choice)
        val applied = result is ActivationApplyResult.Applied
        Log.i(TAG, "Activation: network choice applied, ${result ?: "no user"}")
        if (!applied) {
          // as at a start: without the activation's settings the chat does not run
          ChatController.apiStopChat()
          withContext(Dispatchers.Main) { chatModel.chatRunning.value = false }
        }
        withContext(Dispatchers.Main) {
          onApplied(applied)
          reload()
        }
      } finally {
        stored.wipe()
        changed.wipe()
      }
    }
  }

  private class TestEnv(private val userId: Long) : ConnectionTestEnv {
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
