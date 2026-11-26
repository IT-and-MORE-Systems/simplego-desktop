package chat.simplex.common.simplego.desktop.main

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.simplego.desktop.DesktopActivationStore
import chat.simplex.common.simplego.desktop.DesktopDeveloperTools
import chat.simplex.common.simplego.desktop.DesktopDisguise
import chat.simplex.common.simplego.desktop.SimpleGoBuild
import chat.simplex.common.simplego.desktop.TorSocksCheck
import chat.simplex.common.views.database.deleteChatAsync
import chat.simplex.common.views.database.restartChatOrApp
import chat.simplex.common.views.database.startChat
import chat.simplex.common.views.database.stopChatAsync
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.TerminalView
import chat.simplex.common.views.chatlist.ServersSummaryView
import chat.simplex.common.views.chatlist.showAddressView
import chat.simplex.common.views.usersettings.HiddenProfileView
import chat.simplex.common.views.usersettings.MarkdownHelpView
import chat.simplex.common.views.usersettings.UserProfilesView
import androidx.compose.runtime.saveable.rememberSaveable
import chat.simplex.common.views.isValidDisplayName
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.*
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toLocalDateTime
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

/**
 * SimpleGo: what the desktop settings are bound to (Briefing Desktop 13, section 3.6). The rows
 * read and write upstream's preferences and call upstream's API; the lock settings and the
 * notifications switch are the desktop's own, in the app's settings file.
 */
internal object DesktopSettings {
  private val appPrefs get() = ChatController.appPrefs
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  val prefs: SettingsPrefs by lazy {
    val s = DesktopMainWindow.settings
    SettingsPrefs(
      lockAfter = SharedPreference({ s.lockAfter }, { s.lockAfter = it }),
      lockOnLid = SharedPreference({ s.lockOnLid }, { s.lockOnLid = it }),
      notificationsShown = DesktopMainWindow.notificationsShown,
      notificationPreview = appPrefs.notificationPreviewMode,
      linkPreviews = appPrefs.privacyLinkPreviews,
      blurRadius = appPrefs.privacyMediaBlurRadius,
      acceptImages = appPrefs.privacyAcceptImages,
      saveDraft = appPrefs.privacySaveLastDraft,
      showChatPreviews = appPrefs.privacyShowChatPreviews,
      language = appPrefs.appLanguage,
      fontScale = appPrefs.fontScale,
      reactionEffects = DesktopMainWindow.reactionEffects,
      vaultAnimation = DesktopMainWindow.vaultAnimation,
      sessionMode = appPrefs.networkSessionMode,
      incognito = appPrefs.incognito,
      showMessageStatus = DesktopMainWindow.messageStatus,
      sanitizeLinks = appPrefs.privacySanitizeLinks,
      openLinks = appPrefs.privacyChatListOpenLinks,
      keepAlive = appPrefs.networkEnableKeepAlive,
      askRelays = appPrefs.privacyAskToApproveRelays,
      densityScale = appPrefs.densityScale,
      cornerRadius = appPrefs.profileImageCornerRadius,
      closeBehavior = appPrefs.closeBehavior,
      developerTools = appPrefs.developerTools,
      confirmDBUpgrades = appPrefs.confirmDBUpgrades,
    )
  }

  /** Every preference the rows read, so that a page follows a change. */
  @Composable
  fun observe() {
    val p = prefs
    listOf(
      p.lockAfter.state, p.lockOnLid.state, p.notificationsShown.state, p.notificationPreview.state, p.linkPreviews.state,
      p.blurRadius.state, p.acceptImages.state, p.saveDraft.state, p.showChatPreviews.state, p.language.state, p.fontScale.state,
      p.reactionEffects.state, p.vaultAnimation.state, p.sessionMode.state, p.incognito.state, p.showMessageStatus.state,
      p.sanitizeLinks.state, p.openLinks.state, p.keepAlive.state, p.askRelays.state, p.densityScale.state, p.cornerRadius.state,
      p.closeBehavior.state, p.developerTools.state, p.confirmDBUpgrades.state,
    ).forEach { it.value }
  }

  /** The facts that take a while (network, files, the core); read when the settings show and again every few seconds. */
  private data class Slow(
    val route: RouteState = RouteState.UNKNOWN,
    val tor: TorState = TorState.CHECKING,
    val servers: List<Pair<ServerKind, String>> = emptyList(),
    val operators: List<String>? = null,
    val messages: Long = 0,
    val files: Long = 0,
    val vault: Long = 0,
    val activatedAt: Long? = null,
    val core: String? = null,
  )

  private var slow by mutableStateOf(Slow())

  /** "Encrypt stored files" is forced on in SimpleGo; set before the chat starts, so the core gets it at its start. */
  fun forceEncryptedFiles() {
    if (!appPrefs.privacyEncryptLocalFiles.get()) appPrefs.privacyEncryptLocalFiles.set(true)
  }

  @Composable
  fun facts(): SettingsFacts {
    val user = remember { chatModel.currentUser }.value
    val chats = remember { chatModel.chats }.value
    val s = slow
    val test = DesktopSecurity.test
    val tested = DesktopSecurity.testedServers
    val testedAt = DesktopSecurity.testedAt
    val proxy = remember { appPrefs.networkProxy.state }.value
    val useSocks = remember { appPrefs.networkUseSocksProxy.state }.value
    val support = supportChat(chats)
    val users = chatModel.users.toList()
    val visible = users.count { !it.user.hidden }
    val address = chatModel.userAddress.value
    val prefs = user?.fullPreferences
    // the code's date and digits are sealed under K; read again when the code or the switch changed
    val revision = DesktopDisguise.revision
    val code = remember(revision, DesktopDisguise.enabled) { if (DesktopDisguise.enabled) DesktopDisguise.info() else null }
    return SettingsFacts(
      name = user?.displayName ?: "",
      image = user?.image,
      profiles = visible.coerceAtLeast(1),
      // the contacts the sidebar's "Contacts" shows, the chats of "All"
      contacts = sidebarChats(SidebarFilter.CONTACTS).count { it.chatInfo is ChatInfo.Direct },
      chats = sidebarChats(SidebarFilter.ALL).size,
      canHide = user != null && !user.hidden && visible > 1,
      address = address != null,
      autoAccept = address?.addressSettings?.autoAccept != null,
      defaults = prefs?.let { ContactDefaultsOf.of(it) } ?: ContactDefaults(null, reactions = true, voice = true, files = true, fullDelete = false),
      fallback = remember { appPrefs.networkSMPProxyFallback.state }.value,
      operators = s.operators,
      connectTimeout = remember { appPrefs.networkTCPConnectTimeoutInteractive.state }.value,
      tray = chat.simplex.common.trayIsAvailable,
      ttl = chatModel.chatItemTTL.value,
      coreVersion = s.core,
      networkMode = DesktopSecurity.networkMode,
      viaTor = useSocks,
      route = s.route,
      proxy = if (useSocks) "${proxy.host}:${proxy.port}" else null,
      tor = if (!useSocks) TorState.NOT_USED else s.tor,
      hostMode = remember { appPrefs.networkHostMode.state }.value,
      onionRequired = remember { appPrefs.networkRequiredHostMode.state }.value,
      servers = s.servers.map { (kind, address) ->
        val i = tested.indexOf(address)
        ServerFact(kind, ServerMask.mask(address), if (i >= 0 && !test.testing) test.serverResults.getOrNull(i) else null)
      },
      privateRouting = remember { appPrefs.networkSMPProxyMode.state }.value,
      lastTest = testedAt?.let { at ->
        TestFact(whenText(at), test.serverResults.size, test.serverResults.count { it == true }, test.result == chat.simplex.common.simplego.desktop.ConnectionTestResult.TOR_DOWN)
      },
      testing = test.testing,
      receipts = user?.sendRcptsContacts ?: true,
      lidLock = LidLock.available,
      storageMessages = s.messages,
      storageFiles = s.files,
      storageVault = s.vault,
      filesEncrypted = remember { appPrefs.privacyEncryptLocalFiles.state }.value,
      keyStored = remember { appPrefs.storeDBPassphrase.state }.value,
      exportAllowed = !remember { appPrefs.initialRandomDBPassphrase.state }.value,
      version = SimpleGoBuild.shownVersion,
      build = SimpleGoBuild.commit,
      upstreamVersion = SimpleGoBuild.upstreamVersion,
      activated = s.activatedAt?.let { raw(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(Instant.fromEpochSeconds(it).toLocalDateTime(TimeZone.currentSystemDefault()).toJavaLocalDateTime())) }
        // a record written before the date was kept
        ?: res(MRdesktopMain.strings.sg_set_activated_unknown),
      support = support?.let { supportName(it) },
      running = chatModel.chatRunning.value != false,
      disguise = DesktopDisguise.enabled,
      codeSetOn = code?.let { codeDate(it.setAt) },
      codeDigits = code?.let { it.first to it.second },
      devToolsSwitchable = DesktopDeveloperTools.switchable,
    )
  }

  /** The day a code was set: "25 Nov 2026", in German "25.11.2026", as the design file writes it. */
  private fun codeDate(seconds: Long): String {
    val d = Instant.fromEpochSeconds(seconds).toLocalDateTime(TimeZone.currentSystemDefault()).toJavaLocalDateTime()
    val german = Locale.getDefault().language == "de"
    return d.format(DateTimeFormatter.ofPattern(if (german) "dd.MM.yyyy" else "d MMM yyyy", if (german) Locale.GERMAN else Locale.ENGLISH))
  }

  @Composable
  private fun whenText(at: Long): SText {
    val zone = TimeZone.currentSystemDefault()
    val t = Instant.fromEpochMilliseconds(at).toLocalDateTime(zone)
    val today = Clock.System.now().toLocalDateTime(zone).date
    val time = t.toJavaLocalDateTime().format(DateTimeFormatter.ofPattern("HH:mm"))
    return if (t.date == today) res(MRdesktopMain.strings.sg_set_today_at, time)
    else raw(t.toJavaLocalDateTime().format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.getDefault())))
  }

  /** Reads the slow facts while [category] shows; the network every 5 seconds, the files when the data shows. */
  suspend fun follow(category: SettingsCategory) {
    DesktopSecurity.loadRecord()
    DesktopSecurity.loadSupport()
    val activatedAt = slow.activatedAt ?: withContext(Dispatchers.IO) { activatedAt() }
    slow = slow.copy(activatedAt = activatedAt)
    if (category == SettingsCategory.ABOUT && slow.core == null) {
      // upstream's version info: the core's version and its simplexmq commit
      val v = try {
        chatModel.controller.apiGetVersion()
      } catch (e: Exception) {
        null
      }
      if (v != null) slow = slow.copy(core = CoreVersionText.of(v.version, v.simplexmqVersion, v.simplexmqCommit))
    }
    while (currentCoroutineContext().isActive) {
      when (category) {
        SettingsCategory.CONNECTION -> {
          val route = routeState()
          val tor = withContext(Dispatchers.IO) { torState() }
          val servers = userServers()
          val operators = operators()
          slow = slow.copy(route = route, tor = tor, servers = servers, operators = operators ?: slow.operators)
        }
        SettingsCategory.DATA -> {
          val (m, f, v) = withContext(Dispatchers.IO) { storage() }
          slow = slow.copy(messages = m, files = f, vault = v)
        }
        else -> return
      }
      delay(5_000)
    }
  }

  /** The names of upstream's server operators that are on; empty when none is (only the own servers). */
  private suspend fun operators(): List<String>? {
    val c = try {
      chatModel.controller.getServerOperators(null)
    } catch (e: Exception) {
      null
    } ?: return null
    return c.serverOperators.filter { it.enabled }.map { it.tradeName }
  }

  private fun activatedAt(): Long? = try {
    DesktopActivationStore.inDataFolder().read()?.let { r ->
      try {
        r.activatedAt
      } finally {
        r.wipe()
      }
    }
  } catch (e: Exception) {
    null
  }

  private suspend fun routeState(): RouteState {
    val summary = try {
      chatModel.controller.getAgentServersSummary(null)
    } catch (e: Exception) {
      null
    } ?: return RouteState.UNKNOWN
    val sessions = summary.currentUserSMP.smpTotals.sessions
    return RouteStates.of(sessions.ssConnected, sessions.ssErrors, sessions.ssConnecting)
  }

  private fun torState(): TorState {
    val proxy = appPrefs.networkProxy.get()
    val local = proxy.host == "127.0.0.1" || proxy.host == "localhost"
    return if (local && TorSocksCheck.check(proxy.port)) TorState.RUNNING else TorState.NOT_RUNNING
  }

  private suspend fun userServers(): List<Pair<ServerKind, String>> {
    val ops = try {
      chatModel.controller.getUserServers(null)
    } catch (e: Exception) {
      null
    } ?: return slow.servers
    return ops.flatMap { o ->
      o.smpServers.filter { it.enabled && !it.deleted }.map { ServerKind.MESSAGES to it.server } +
        o.xftpServers.filter { it.enabled && !it.deleted }.map { ServerKind.FILES to it.server }
    }
  }

  /** The bytes of the databases, of the chats' files and photos, and of the vault (its files and its folder file). */
  private suspend fun storage(): Triple<Long, Long, Long> {
    val vaultNames = vaultFileNames()
    val dbs = dataDir.listFiles()?.filter { it.isFile && it.name.startsWith("simplex_v1_") && (it.name.contains(".db")) }?.sumOf { it.length() } ?: 0L
    var files = 0L
    var vault = File(dataDir, VaultFolderStore.FILE_NAME).takeIf { it.isFile }?.length() ?: 0L
    appFilesDir.listFiles()?.forEach { f ->
      val n = if (f.isFile) f.length() else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
      if (f.name in vaultNames) vault += n else files += n
    }
    return Triple(dbs, files, vault)
  }

  /** The names of the vault's files in the files folder: the private notes' items with a file. */
  private suspend fun vaultFileNames(): Set<String> {
    val local = chatModel.chats.value.firstOrNull { it.chatInfo is ChatInfo.Local } ?: return emptySet()
    val chat = try {
      chatModel.controller.apiGetChat(local.remoteHostId, ChatType.Local, local.chatInfo.apiId, null, pagination = ChatPagination.Last(VAULT_ITEMS_MAX))?.first
    } catch (e: Exception) {
      null
    } ?: return emptySet()
    return chat.chatItems.mapNotNull { it.file?.fileSource?.filePath?.let { p -> File(p).name } }.toSet()
  }

  private const val VAULT_ITEMS_MAX = 100_000

  /** Upstream's deletion of the files and media, without the vault's files. */
  suspend fun deleteChatFiles(): Boolean {
    val keep = vaultFileNames()
    val ok = withContext(Dispatchers.IO) {
      var all = true
      appFilesDir.list()?.forEach { name -> if (name !in keep && !removeFile(name)) all = false }
      all
    }
    return ok
  }

  fun supportChat(chats: List<Chat> = chatModel.chats.value): Chat? {
    val id = DesktopSecurity.supportConnection
    return chats.firstOrNull { c ->
      when (val ci = c.chatInfo) {
        is ChatInfo.Direct -> id != null && ci.contact.activeConn?.connId == id
        is ChatInfo.ContactConnection -> isSupportConnection(ci.contactConnection)
        else -> false
      }
    }
  }

  private fun supportName(c: Chat): String = when (val ci = c.chatInfo) {
    is ChatInfo.ContactConnection -> ci.contactConnection.displayName
    else -> ci.chatViewName
  }

  /** The profile's name, as upstream's profile view saves it. */
  fun saveName(name: String) {
    val user = chatModel.currentUser.value ?: return
    val n = name.trim()
    if (n.isEmpty() || n == user.displayName || !isValidDisplayName(n)) return
    scope.launch {
      val profile = user.profile.toProfile().copy(displayName = n)
      val updated = withContext(Dispatchers.Default) { chatModel.controller.apiUpdateProfile(user.remoteHostId, profile) }
      if (updated != null) chatModel.updateCurrentUser(user.remoteHostId, updated.first)
    }
  }

  /** The profile picture, cropped and sized as upstream's profile view does. */
  fun savePicture(uri: URI, error: () -> Unit) {
    val user = chatModel.currentUser.value ?: return
    scope.launch {
      val updated = withContext(Dispatchers.Default) {
        val bitmap = getBitmapFromUri(uri) ?: return@withContext null
        val image = resizeImageToStrSize(cropToSquare(bitmap), maxDataSize = 12500)
        chatModel.controller.apiUpdateProfile(user.remoteHostId, user.profile.toProfile().copy(image = image))
      }
      if (updated != null) chatModel.updateCurrentUser(user.remoteHostId, updated.first) else error()
    }
  }

  /** Upstream's delivery receipts for contacts (Privacy settings, setSendReceiptsContacts without clearing the overrides). */
  fun setReceipts(on: Boolean) {
    val user = chatModel.currentUser.value ?: return
    scope.launch {
      withContext(Dispatchers.Default) { chatModel.controller.apiSetUserContactReceipts(user, UserMsgReceiptSettings(on, false)) }
      appPrefs.privacyDeliveryReceiptsSet.set(true)
      chatModel.currentUser.value = user.copy(sendRcptsContacts = on)
    }
  }

  /** The network preferences go to the core, as upstream's network settings send them. */
  fun applyNetwork() {
    scope.launch { withContext(Dispatchers.Default) { chatModel.controller.apiSetNetworkConfig(ChatController.getNetCfg(), showAlertOnError = false) } }
  }

  fun applyLanguage(code: String) {
    Locale.setDefault(Locale.forLanguageTag(code))
  }

  /** Upstream's creation of the SimpleX address (UserAddressView): the address, then shared via the profile, as upstream offers it. */
  fun createAddress(error: () -> Unit) {
    val user = chatModel.currentUser.value ?: return
    scope.launch {
      val link = withContext(Dispatchers.Default) { chatModel.controller.apiCreateUserAddress(user.remoteHostId) }
      if (link == null) {
        error()
        return@launch
      }
      val short = link.connShortLink != null
      chatModel.userAddress.value = UserContactLinkRec(link, shortLinkDataSet = short, shortLinkLargeDataSet = short, addressSettings = AddressSettings(businessAddress = false, autoAccept = null, autoReply = null))
    }
  }

  /** Upstream's deletion of the address: everyone who has it can no longer send a request. */
  fun deleteAddress(error: () -> Unit) {
    val user = chatModel.currentUser.value ?: return
    scope.launch {
      val u = withContext(Dispatchers.Default) { chatModel.controller.apiDeleteUserAddress(user.remoteHostId) }
      if (u == null) {
        error()
        return@launch
      }
      chatModel.userAddress.value = null
      chatModel.updateUser(u)
    }
  }

  /** The address' automatic acceptance (upstream's address settings; incognito stays off). */
  fun setAutoAccept(on: Boolean, error: () -> Unit) {
    val user = chatModel.currentUser.value ?: return
    val current = chatModel.userAddress.value ?: return
    val settings = current.addressSettings.copy(autoAccept = if (on) AutoAccept(acceptIncognito = false) else null)
    scope.launch {
      val rec = withContext(Dispatchers.Default) { chatModel.controller.apiSetUserAddressSettings(user.remoteHostId, settings) }
      if (rec != null) chatModel.userAddress.value = rec else error()
    }
  }

  /** What new contacts get: the profile's preferences, saved as upstream's preferences view saves them. */
  fun saveDefaults(d: ContactDefaults, error: () -> Unit) {
    val user = chatModel.currentUser.value ?: return
    val prefs = ContactDefaultsOf.apply(user.fullPreferences, d)
    scope.launch {
      val profile = user.profile.toProfile().copy(preferences = prefs.toPreferences())
      val updated = withContext(Dispatchers.Default) { chatModel.controller.apiUpdateProfile(user.remoteHostId, profile) }
      if (updated == null) {
        error()
        return@launch
      }
      val (p, contacts) = updated
      chatModel.updateCurrentUser(user.remoteHostId, p, prefs)
      contacts.forEach { chatModel.chatsContext.updateContact(user.remoteHostId, it) }
    }
  }

  /** The waiting times: upstream's timeouts of [SettingsRows.TIMEOUTS], then the network goes to the core. */
  fun setTimeouts(index: Int) {
    val t = SettingsRows.TIMEOUTS.getOrNull(index) ?: return
    appPrefs.networkTCPConnectTimeoutBackground.set(t[0])
    appPrefs.networkTCPConnectTimeoutInteractive.set(t[1])
    appPrefs.networkTCPTimeoutBackground.set(t[2])
    appPrefs.networkTCPTimeoutInteractive.set(t[3])
    appPrefs.networkTCPTimeoutPerKb.set(t[4])
    applyNetwork()
  }

  /** The proxy (host, port, and whether each profile gets its own Tor circuit or a user name and password), saved as upstream's SOCKS settings save it. */
  fun saveProxy(proxy: NetworkProxy, done: (Boolean) -> Unit) {
    val before = appPrefs.networkProxy.get()
    appPrefs.networkProxy.set(proxy)
    scope.launch {
      val ok = withContext(Dispatchers.Default) { chatModel.controller.apiSetNetworkConfig(ChatController.getNetCfg(), showAlertOnError = false) }
      if (!ok) appPrefs.networkProxy.set(before)
      done(ok)
    }
  }

  /** Upstream's time after which messages are deleted, for all chats (the private notes, the vault, are not part of it). */
  fun setTtl(ttl: ChatItemTTL, error: () -> Unit) {
    val rh = chatModel.remoteHostId()
    scope.launch {
      try {
        withContext(Dispatchers.Default) { chatModel.controller.setChatItemTTL(rh, ttl) }
        chatModel.chatItemTTL.value = ttl
      } catch (e: Exception) {
        Log.e(TAG, "Settings: TTL not set: ${e.message}")
        error()
      }
    }
  }

  fun stopChat() {
    scope.launch { stopChatAsync(chatModel) }
  }

  fun startChat() {
    scope.launch { startChat(chatModel, mutableStateOf<Instant?>(null), chatModel.chatDbChanged) }
  }

  /** Every server of the profile (upstream's servers of all operators and the own ones), not deleted. */
  suspend fun allServers(): List<ServerEntry> {
    val ops = try {
      chatModel.controller.getUserServers(null)
    } catch (e: Exception) {
      null
    } ?: return emptyList()
    return ops.flatMap { o ->
      val by = o.operator?.tradeName
      o.smpServers.filter { !it.deleted }.map { ServerEntry(ServerKind.MESSAGES, it.server, by, it.enabled) } +
        o.xftpServers.filter { !it.deleted }.map { ServerEntry(ServerKind.FILES, it.server, by, it.enabled) }
    }
  }

  /** Upstream's test of one server: null when it answered, else what failed. */
  suspend fun testServer(address: String): String? = try {
    withContext(Dispatchers.Default) { chatModel.controller.testProtoServer(null, address) }?.localizedDescription
  } catch (e: Exception) {
    e.message ?: "error"
  }

  /** Upstream's export of the chat archive: the chat stops, the archive is written and saved where the user chose, the chat starts again. */
  suspend fun export(save: suspend (String) -> URI?): Boolean {
    val wasRunning = chatModel.chatRunning.value != false
    if (wasRunning) stopChatAsync(chatModel)
    return try {
      val archive = withContext(Dispatchers.Default) {
        val ts = SimpleDateFormat("yyyy-MM-dd'T'HHmmss", Locale.US).format(Date())
        val path = File(databaseExportDir, "simplego-backup.$ts.zip").absolutePath
        chatModel.controller.apiSaveAppSettings(AppSettings.current.prepareForExport())
        wallpapersDir.mkdirs()
        val errors = chatModel.controller.apiExportArchive(ArchiveConfig(path, parentTempDirectory = databaseExportDir.toString()))
        if (errors.isEmpty()) path else null
      } ?: return false
      try {
        val to = save(File(archive).name) ?: return false
        withContext(Dispatchers.IO) { Files.copy(File(archive).toPath(), File(to).toPath(), StandardCopyOption.REPLACE_EXISTING) }
        true
      } finally {
        File(archive).delete()
      }
    } catch (e: Exception) {
      Log.e(TAG, "Settings: export failed: ${e.message}")
      false
    } finally {
      if (wasRunning) startChat(chatModel, mutableStateOf<Instant?>(null), chatModel.chatDbChanged)
    }
  }

  /**
   * Upstream's import of a chat archive: the chat stops, the database is deleted and the archive
   * imported; its key is the archive's own, so the stored key is removed, as upstream does. The
   * vault's folder file belongs to the replaced data and goes too.
   */
  suspend fun import(uri: URI): Boolean {
    stopChatAsync(chatModel)
    return try {
      withContext(Dispatchers.IO) {
        val name = File(uri).name
        val path = File(databaseExportDir, name)
        if (path.canonicalFile.parentFile != databaseExportDir.canonicalFile) return@withContext false
        databaseExportDir.mkdirs()
        Files.copy(File(uri).toPath(), path.toPath(), StandardCopyOption.REPLACE_EXISTING)
        try {
          chatModel.controller.apiDeleteStorage()
          wallpapersDir.mkdirs()
          val errors = chatModel.controller.apiImportArchive(ArchiveConfig(path.absolutePath, parentTempDirectory = databaseExportDir.toString()))
          appPrefs.shouldImportAppSettings.set(true)
          DatabaseUtils.ksDatabasePassword.remove()
          File(dataDir, VaultFolderStore.FILE_NAME).delete()
          chatModel.chatDbChanged.value = true
          if (errors.isNotEmpty()) Log.e(TAG, "Settings: import with ${errors.size} errors")
          true
        } finally {
          path.delete()
        }
      }
    } catch (e: Exception) {
      Log.e(TAG, "Settings: import failed: ${e.message}")
      false
    }
  }

  /** Upstream's deletion of the database (chats, contacts, files); the vault's folder file goes with it. */
  suspend fun deleteAll(): Boolean {
    if (chatModel.chatRunning.value != false) stopChatAsync(chatModel)
    return try {
      withContext(Dispatchers.Default) { deleteChatAsync(chatModel) }
      File(dataDir, VaultFolderStore.FILE_NAME).delete()
      chatModel.chatDbChanged.value = true
      true
    } catch (e: Exception) {
      Log.e(TAG, "Settings: delete failed: ${e.message}")
      false
    }
  }

  /** After an import or a deletion: upstream's start of the chat with the new database. */
  fun restart() {
    restartChatOrApp()
  }
}

/** The chat core's version as Help and about shows it; the simplexmq commit only when the core names one. */
object CoreVersionText {
  fun of(version: String, simplexmq: String, commit: String): String {
    val c = commit.trim().take(7)
    return "SimpleX Chat $version · simplexmq $simplexmq" + if (c.isEmpty()) "" else " ($c)"
  }
}

/** One server of the list "All servers": its kind, address, operator (null: an own server) and whether it is on. */
data class ServerEntry(val kind: ServerKind, val address: String, val operator: String?, val enabled: Boolean)

/** The profile's preferences as the settings show them, and back (Chats and calls, "New contacts get"). */
object ContactDefaultsOf {
  private fun on(p: ChatPreference): Boolean = p.allow != FeatureAllowed.NO

  fun of(p: FullChatPreferences): ContactDefaults = ContactDefaults(
    ttl = p.timedMessages.ttl.takeIf { p.timedMessages.allow != FeatureAllowed.NO },
    reactions = on(p.reactions), voice = on(p.voice), files = on(p.files), fullDelete = on(p.fullDelete),
  )

  /** [d] applied to [p]: a switch sets YES or NO (an ALWAYS stays while it is on); disappearing messages YES with the time, or NO. */
  fun apply(p: FullChatPreferences, d: ContactDefaults): FullChatPreferences {
    fun simple(current: SimpleChatPreference, on: Boolean) =
      if (on == on(current)) current else SimpleChatPreference(if (on) FeatureAllowed.YES else FeatureAllowed.NO)
    return p.copy(
      timedMessages = if (d.ttl == null) TimedMessagesPreference(FeatureAllowed.NO, p.timedMessages.ttl) else TimedMessagesPreference(FeatureAllowed.YES, d.ttl),
      reactions = simple(p.reactions, d.reactions),
      voice = simple(p.voice, d.voice),
      files = simple(p.files, d.files),
      fullDelete = simple(p.fullDelete, d.fullDelete),
    )
  }
}

object RouteStates {
  /** The route's note from the current profile's SMP sessions (upstream's servers summary). */
  fun of(connected: Int, errors: Int, connecting: Int): RouteState = when {
    connected > 0 -> RouteState.CONNECTED
    connecting > 0 -> RouteState.CONNECTING
    errors > 0 -> RouteState.NOT_CONNECTED
    else -> RouteState.UNKNOWN
  }
}

/** The actions of the rows that need the window: the file choosers, the sheets, the support chat. */
@Composable
internal fun rememberSettingsActions(state: MainState): SettingsActions {
  val scope = rememberCoroutineScope()
  val uriHandler = LocalUriHandler.current
  val error = stringResource(MRdesktopMain.strings.sg_vault_error)
  val exported = stringResource(MRdesktopMain.strings.sg_set_exported)
  val pictureLauncher = rememberFileChooserLauncher(true, null) { uri -> if (uri != null) DesktopSettings.savePicture(uri) { state.toast.show(error) } }
  var saveResult by remember { mutableStateOf<CompletableDeferred<URI?>?>(null) }
  val saveLauncher = rememberFileChooserLauncher(false, null) { uri -> saveResult?.complete(uri) }
  return remember(state) {
    object : SettingsActions {
      override fun setReceipts(on: Boolean) = DesktopSettings.setReceipts(on)
      override fun applyNetwork() = DesktopSettings.applyNetwork()
      override fun applyLanguage(code: String) = DesktopSettings.applyLanguage(code)
      override fun choosePicture() {
        scope.launch { pictureLauncher.launch("image/*") }
      }
      override fun runTest() = DesktopSecurity.run()
      override fun openSupport() {
        val chat = DesktopSettings.supportChat() ?: return
        state.leaveSettings()
        scope.launch { openSidebarChat(state, chat) }
      }
      override fun confirm(sheet: SettingsSheet) {
        state.settingsSheet = sheet
      }
      override fun export() {
        if (state.settingsBusy) return
        state.settingsBusy = true
        scope.launch {
          val ok = try {
            DesktopSettings.export { name ->
              val d = CompletableDeferred<URI?>()
              saveResult = d
              saveLauncher.launch(name)
              d.complete(null)
              d.await()
            }
          } finally {
            state.settingsBusy = false
          }
          state.toast.show(if (ok) exported else error)
        }
      }
      override fun showSource() {
        try {
          uriHandler.openUri(SOURCE_URL)
        } catch (e: Exception) {
          state.toast.show(error)
        }
      }
      override fun saveName(name: String) = DesktopSettings.saveName(name)
      // upstream's list of the chat profiles: switch, add, delete (and show hidden ones with their password)
      override fun openProfiles() {
        ModalManager.start.showCustomModal(keyboardCoversBar = false) { close ->
          val search = rememberSaveable { mutableStateOf("") }
          val profileHidden = remember { stateGetOrPut("profileHidden") { false } }
          ModalView({ close() }, showSearch = true, searchAlwaysVisible = true, onSearchValueChanged = { search.value = it }, content = {
            UserProfilesView(chatModel, search, profileHidden) { block -> block() }
          })
        }
      }
      // upstream's hidden profile: a password, then the profile leaves the list
      override fun hideProfile() {
        val user = chatModel.currentUser.value ?: return
        ModalManager.start.showModalCloseable(true) { close -> HiddenProfileView(chatModel, user, close) }
      }
      override fun createAddress() = DesktopSettings.createAddress { state.toast.show(error) }
      override fun setAutoAccept(on: Boolean) = DesktopSettings.setAutoAccept(on) { state.toast.show(error) }
      override fun showAddress() = showAddressView(chatModel)
      override fun saveDefaults(d: ContactDefaults) = DesktopSettings.saveDefaults(d) { state.toast.show(error) }
      override fun setTimeouts(index: Int) = DesktopSettings.setTimeouts(index)
      // upstream's servers summary: sessions, errors and traffic
      override fun openNetworkDetails() {
        ModalManager.start.showModalCloseable { ServersSummaryView(chatModel.currentRemoteHost.value, mutableStateOf<PresentedServersSummary?>(null)) }
      }
      override fun setTtl(ttl: ChatItemTTL) {
        if (SettingsTtl.asks(chatModel.chatItemTTL.value, ttl)) {
          state.settingsPendingTtl = ttl
          state.settingsSheet = SettingsSheet.TTL
        } else {
          DesktopSettings.setTtl(ttl) { state.toast.show(error) }
        }
      }
      override fun startChat() = DesktopSettings.startChat()
      override fun openFormatting() {
        ModalManager.start.showModal { MarkdownHelpView() }
      }
      // the chat console only while the developer tools are on (Briefing Desktop 17, section 6)
      override fun openConsole() {
        if (DesktopDeveloperTools.switchable && ChatController.appPrefs.developerTools.get()) ModalManager.start.showModalCloseable { TerminalView(false) }
      }
      override fun openCode(mode: CodeSceneMode) {
        state.codeScene = mode
      }
    }
  }
}

/** Deleting messages after a time: a shorter time than now deletes older messages at once, so it asks first (as upstream). */
object SettingsTtl {
  fun asks(current: ChatItemTTL, next: ChatItemTTL): Boolean = next.seconds != 0L && next < current
}

/**
 * SimpleGo's public source code, as AGPL-3.0 asks of a modified version: the repository the
 * builds are made from, a fork of SimpleX Chat.
 */
internal const val SOURCE_URL = "https://github.com/IT-and-MORE-Systems/simplego-messenger"

/**
 * Lock when the lid closes (Briefing Desktop 13): logind's `PrepareForSleep` and the session's
 * `Lock`, followed with `gdbus monitor` on the system bus. Available only where gdbus runs and
 * logind owns its name on the bus; otherwise the row is left out.
 */
internal object LidLock {
  var available by mutableStateOf(false)
    private set
  @Volatile
  private var onLock: (() -> Unit)? = null
  private var process: Process? = null

  fun start(lock: () -> Unit) {
    onLock = lock
    if (process != null || !(desktopPlatform == DesktopPlatform.LINUX_X86_64 || desktopPlatform == DesktopPlatform.LINUX_AARCH64)) return
    val p = try {
      ProcessBuilder("gdbus", "monitor", "--system", "--dest", "org.freedesktop.login1").redirectErrorStream(true).start()
    } catch (e: Exception) {
      Log.i(TAG, "Lid lock: gdbus not available")
      return
    }
    process = p
    Runtime.getRuntime().addShutdownHook(Thread { p.destroy() })
    val session = LidLockSignals.sessionPath(System.getenv("XDG_SESSION_ID"))
    Thread({
      try {
        p.inputStream.bufferedReader().forEachLine { line ->
          if (line.contains("org.freedesktop.login1 is owned by")) {
            CoroutineScope(Dispatchers.Main).launch { available = true }
          }
          if (LidLockSignals.locks(line, session) && DesktopSettings.prefs.lockOnLid.get()) {
            CoroutineScope(Dispatchers.Main).launch { onLock?.invoke() }
          }
        }
      } catch (e: Exception) {
        Log.i(TAG, "Lid lock: monitor ended: ${e.message}")
      }
      CoroutineScope(Dispatchers.Main).launch { available = false }
    }, "simplego-lid-lock").apply { isDaemon = true }.start()
  }
}
