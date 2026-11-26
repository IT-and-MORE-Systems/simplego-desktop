package chat.simplex.common.simplego.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.simplego.activation.TrustedActivationKey
import chat.simplex.common.simplexWindowState
import chat.simplex.common.views.helpers.withLongRunningApi
import chat.simplex.common.views.onboarding.OnboardingStage
import chat.simplex.common.views.onboarding.SimpleGoFirstStart
import chat.simplex.common.views.onboarding.setLastVersionDefault
import chat.simplex.common.views.usersettings.networkAndServers.SimpleGoNetworkLock
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.*
import kotlinx.datetime.Clock
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.swing.JFileChooser
import javax.swing.filechooser.FileFilter

/**
 * SimpleGo: wires the activation into the desktop app (Briefing Desktop 08, section 3).
 *
 * - [install], before the window opens: reads the record, shows the activation instead of
 *   upstream's first-start steps while needed (SimpleGoFirstStart), sets the start hook
 *   (SentinelChatStart) and, while activated, the connection page in place of Network & servers
 *   (SimpleGoNetworkLock).
 * - [initChatController]: without a record the chat is never started for a user, so the core
 *   makes no network connection before the activation; with a record, upstream's start.
 * - The start hook applies the record at every start of the chat for the active user, with the
 *   user's `tor_optional` choice; when that fails, the chat is stopped and the flow shows the failed
 *   apply. After an apply the support request runs in the background until it was sent once.
 */
object DesktopFirstStart {
  private val store: DesktopActivationStore get() = DesktopActivationStore.inDataFolder()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  lateinit var flow: ActivationFlow
    private set
  private val connection by lazy { DesktopConnection(store, scope) { applied -> flow.onApplyResult(applied) } }

  fun install() {
    val record = readRecord()
    val activated = record != null
    record?.wipe()
    flow = ActivationFlow(Env, scope, activated)
    englishByDefault()
    SimpleGoFirstStart.isShown = { flow.isShown(chatModel.currentUser.value != null) }
    SimpleGoFirstStart.view = { FlowView() }
    SentinelChatStart.serversInUse = ::applyAtChatStart
    if (activated) lockNetworkSettings()
  }

  fun initChatController() {
    if (flow.activated) {
      initChatControllerOnStart()
    } else {
      // Not activated: the core opens its database as before onboarding, but no user's chat is started
      withLongRunningApi { initChatController(startChat = { CompletableDeferred(false) }) }
    }
  }

  private fun readRecord(): ActivationRecord? = try {
    store.read()
  } catch (e: ActivationStoreException) {
    // A record that does not read back counts as no activation: no connection, the flow is shown
    Log.e(TAG, "Activation: ${e.message}")
    null
  }

  /** A fresh install starts in English, whatever the system's language; the DE / EN switch stores the choice. */
  private fun englishByDefault() {
    FirstStartLanguage.initial(ChatController.appPrefs.appLanguage.get())?.let(::setLanguage)
  }

  private fun setLanguage(code: String) {
    ChatController.appPrefs.appLanguage.set(code)
    Locale.setDefault(Locale.forLanguageTag(code))
  }

  private suspend fun applyAtChatStart(): Boolean {
    val record = readRecord()
    if (record == null) {
      Log.e(TAG, "Activation: not activated, the chat stays stopped")
      return false
    }
    try {
      val userId = chatModel.currentUser.value?.userId
      val result = if (userId == null) null else ActivationApplier(CoreActivationChatCore(userId)).apply(record.configuration, record.torOptionalChoice)
      val applied = result is ActivationApplyResult.Applied
      withContext(Dispatchers.Main) { flow.onApplyResult(applied) }
      if (!applied || userId == null) {
        Log.e(TAG, "Activation: not applied, ${result ?: "no user"}; the chat is stopped")
        return false
      }
      lockNetworkSettings()
      val prefs = ChatController.appPrefs
      if (prefs.onboardingStage.get() != OnboardingStage.OnboardingComplete) prefs.onboardingStage.set(OnboardingStage.OnboardingComplete)
      conditionsNoticeShown()
      if (record.supportRequestedAt == null) {
        scope.launch(Dispatchers.Default) {
          SupportRequest(store, CoreSupportContact(userId), { Clock.System.now().toString() }, { Log.i(TAG, it) }).ensureRequested()
        }
      }
      return true
    } finally {
      record.wipe()
    }
  }

  /**
   * Upstream shows the server operators' updated conditions once on the first chat list, the last part of
   * its first start, which the desktop does not show any more. The activation switches the operators off,
   * so the notice is recorded as shown, with the same call upstream makes when it shows it.
   */
  private suspend fun conditionsNoticeShown() {
    var conditions = ChatController.getServerOperators(null) ?: return
    if (conditions.conditionsAction?.shouldShowNotice == true && ChatController.setConditionsNotified(null, conditions.currentConditions.conditionsId)) {
      conditions = ChatController.getServerOperators(null) ?: return
    }
    // The app's state was read before the operators were switched off, so it is always refreshed
    withContext(Dispatchers.Main) { chatModel.conditions.value = conditions }
  }

  private fun lockNetworkSettings() {
    SimpleGoNetworkLock.settingsTitle = { stringResource(MRdesktopMain.strings.sg_conn_title) }
    SimpleGoNetworkLock.page = { _ -> ConnectionPage() }
  }

  private fun language(): String = ChatController.appPrefs.appLanguage.state.value ?: Locale.getDefault().language

  @Composable
  private fun ConnectionPage() {
    // the record may have changed since (support request, choice), so it is read whenever the page opens
    LaunchedEffect(Unit) { connection.reload() }
    connection.Page(language(), ReducedMotion.enabled)
  }

  /** The code step of an activated install of an earlier build (Briefing Desktop 17, section 4): step 5 alone. */
  private val codeStep by lazy { ActivationFlow(Env, scope, activated = true, codeOnly = true) }

  @Composable
  fun CodeStepView() {
    ActivationFlowView(
      flow = codeStep,
      language = language(),
      reducedMotion = ReducedMotion.enabled,
      setLanguage = ::setLanguage,
      chooseFile = {},
      takeFile = {},
    )
  }

  @Composable
  private fun FlowView() {
    val language = language()
    ActivationFlowView(
      flow = flow,
      language = language,
      reducedMotion = ReducedMotion.enabled,
      setLanguage = ::setLanguage,
      chooseFile = { scope.launch { chooseActivationFile()?.let(::takeFile) } },
      takeFile = ::takeFile,
    )
  }

  private fun takeFile(file: File) {
    if (!flow.canChooseFile()) return
    val bytes = readActivationFile(file) ?: ByteArray(0)
    try {
      flow.chooseFile(file.name, bytes)
    } finally {
      bytes.fill(0)
    }
  }

  private suspend fun chooseActivationFile(): File? = withContext(Dispatchers.Main) {
    val chooser = JFileChooser()
    chooser.dialogTitle = "SimpleGo"
    chooser.isMultiSelectionEnabled = false
    chooser.isAcceptAllFileFilterUsed = false
    val sxact = object : FileFilter() {
      override fun accept(f: File): Boolean = f.isDirectory || f.name.lowercase().endsWith(".sxact")
      override fun getDescription(): String = "*.sxact"
    }
    chooser.addChoosableFileFilter(sxact)
    chooser.addChoosableFileFilter(chooser.acceptAllFileFilter)
    chooser.fileFilter = sxact
    if (chooser.showOpenDialog(simplexWindowState.window) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
  }

  /** At most one byte more than the format allows, so a larger file is refused as too large. */
  internal fun readActivationFile(file: File): ByteArray? = try {
    if (!file.isFile || !file.canRead()) null else file.inputStream().use { it.readNBytes(ActivationFlow.MAX_READ_BYTES) }
  } catch (e: IOException) {
    null
  } catch (e: SecurityException) {
    null
  }

  private object Env : ActivationFlowEnv {
    override fun trustedKeys(): List<TrustedActivationKey> = DesktopActivationKeys.trusted()

    override fun readPreinstalled(): ByteArray? = readActivationFile(File(PREINSTALLED_ACTIVATION_PATH))

    override fun writeRecord(record: ActivationRecord) {
      store.write(record)
      lockNetworkSettings()
    }

    override fun hasProfile(): Boolean = chatModel.currentUser.value != null

    override suspend fun createProfileAndStartChat(name: String): Boolean = withContext(Dispatchers.Default) {
      val controller = ChatController
      val user = controller.apiCreateActiveUser(null, Profile(name, "", null, null)) ?: return@withContext false
      chatModel.currentUser.value = user
      chatModel.localUserCreated.value = true
      // as upstream's first profile: new users need no local file encryption indicator
      controller.appPrefs.privacyShowEncryption.set(false)
      controller.appPrefs.onboardingStage.set(OnboardingStage.OnboardingComplete)
      setLastVersionDefault(chatModel)
      controller.startChat(user)
      chatModel.chatRunning.value == true
    }

    override suspend fun startChat(): Boolean = withContext(Dispatchers.Default) {
      val user = chatModel.currentUser.value ?: return@withContext false
      ChatController.startChat(user)
      chatModel.chatRunning.value == true
    }

    override fun profileName(): String = chatModel.currentUser.value?.displayName ?: ""

    override fun log(message: String) = Log.w(TAG, message)

    override fun now(): Long = System.currentTimeMillis()

    override suspend fun delay(millis: Long) = kotlinx.coroutines.delay(millis)

    override val work: CoroutineDispatcher = Dispatchers.Default

    override fun codeStepWanted(): Boolean = DesktopDisguise.codeStepWanted()

    override suspend fun setCode(code: String): Boolean = DesktopDisguise.setCode(code)

    override fun codeStepDone() = DesktopDisguise.codeStepDone()
  }
}

/**
 * The system's reduced-motion setting, as far as the desktop can read it: GNOME's
 * enable-animations through gsettings. Without gsettings the animations run.
 */
object ReducedMotion {
  val enabled: Boolean by lazy {
    try {
      val p = ProcessBuilder("gsettings", "get", "org.gnome.desktop.interface", "enable-animations").redirectErrorStream(true).start()
      if (!p.waitFor(2, TimeUnit.SECONDS)) {
        p.destroy()
        false
      } else {
        p.inputStream.bufferedReader().readText().trim() == "false"
      }
    } catch (e: Exception) {
      false
    }
  }
}

/**
 * SimpleGo: the language of the first start (Briefing Desktop 13, section 6). Every program, setting
 * and menu is English by default and German is the additional language, so an install without a
 * stored language starts in English; a stored choice is kept.
 */
object FirstStartLanguage {
  const val DEFAULT = "en"

  /** The language to store at the start, or null to keep [stored]. */
  fun initial(stored: String?): String? = if (stored == null) DEFAULT else null
}
