package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.SharedPreference
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.desktop.DesktopDisguise
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.views.chatlist.GoAction
import chat.simplex.common.views.chatlist.SimpleGoMainWindow
import chat.simplex.common.views.helpers.ModalManager
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

/**
 * SimpleGo: the desktop main window after the activation (Briefing Desktop 11,
 * main-window-desktop-v1.dc.html). Left the chat sidebar, collapsible to avatars and round icons,
 * with the dock and the GO button at its bottom; right the conversation. The GO menu opens in the
 * sidebar (Briefing Desktop 15); the boards it opens lie over the conversation, never over the sidebar. Upstream screens opened from the menu (address,
 * archive, lists, contact info) open over the conversation too. "Settings" puts the window into
 * settings mode (Briefing Desktop 13): the sidebar shows the categories, the pane their settings.
 */
object DesktopMainWindow {
  val settings = MainWindowSettings(
    read = { k, d -> chat.simplex.common.platform.settings.getBoolean(k, d) },
    write = { k, v -> chat.simplex.common.platform.settings.putBoolean(k, v) },
    readInt = { k, d -> chat.simplex.common.platform.settings.getInt(k, d) },
    writeInt = { k, v -> chat.simplex.common.platform.settings.putInt(k, v) },
    has = { k -> chat.simplex.common.platform.settings.hasKey(k) },
  )

  /** "Show notifications" in the desktop settings (Privacy and lock). */
  val notificationsShown: SharedPreference<Boolean> by lazy {
    SharedPreference({ settings.notificationsShown }, { settings.notificationsShown = it })
  }

  /** "Reaction effects" in the desktop settings (Appearance). */
  val reactionEffects: SharedPreference<Boolean> by lazy {
    SharedPreference({ settings.reactionEffects }, { settings.reactionEffects = it })
  }

  /** "Show message status" in the desktop settings (Chats and calls): the ticks of a sent message. */
  val messageStatus: SharedPreference<Boolean> by lazy {
    SharedPreference({ settings.messageStatus }, { settings.messageStatus = it })
  }

  /** "Vault animation" in the desktop settings (Appearance). */
  val vaultAnimation: SharedPreference<Boolean> by lazy {
    SharedPreference({ settings.vaultAnimation }, { settings.vaultAnimation = it })
  }

  fun install() {
    SimpleGoMainWindow.view = { MainWindow() }
    DesktopSettings.forceEncryptedFiles()
    settings.moveLockDefaultToNever()
  }
}

/** The state of the window that the sidebar, the dock, the boards and the pane share. */
internal class MainState(collapsed: Boolean) {
  var collapsed by mutableStateOf(collapsed)
  var filter by mutableStateOf(SidebarFilter.ALL)
  var menu by mutableStateOf(false)
  var board by mutableStateOf(MainBoard.NONE)
  var tray by mutableStateOf(false)
  var picker by mutableStateOf<Long?>(null)
  /** The GO button is dragged: the chevrons hide. */
  var dragging by mutableStateOf(false)
  /** The vault's open sheet (new folder, delete, move) and its open note. */
  var vaultSheet by mutableStateOf<VaultSheet?>(null)
  var vaultNote by mutableStateOf<Long?>(null)
  /** The vault's view (the sidebar's navigation or a folder) and the open branches of its tree. */
  var vaultView by mutableStateOf(VaultView.OVERVIEW)
  var vaultExpanded by mutableStateOf<Set<String>>(emptySet())
  /** A click on the sidebar's storage line replays the opening. */
  var vaultReplay by mutableStateOf(0)
  /** The view changes: each slides the pane's content in once. */
  var vaultSlides by mutableStateOf(0)
  /** The vault's entries and its note folder, for the sidebar's counts, size and tree. */
  var vaultEntries by mutableStateOf<List<VaultEntry>>(emptyList())
  var vaultNoteFolder by mutableStateOf(0L)
  /** Settings mode: the sidebar shows the categories, the pane the chosen one (Briefing Desktop 13). */
  var settings by mutableStateOf(false)
  var settingsCategory by mutableStateOf(SettingsSession.category)
  var settingsSheet by mutableStateOf<SettingsSheet?>(null)
  /** The code's scene of Settings > Calculator (change, switch on, switch off), beside the list. */
  var codeScene by mutableStateOf<CodeSceneMode?>(null)
  var settingsBusy by mutableStateOf(false)
  /** The shorter time of "Delete messages after" that waits for its sheet. */
  var settingsPendingTtl by mutableStateOf<chat.simplex.common.model.ChatItemTTL?>(null)
  /** A link of the conversation that waits for "Open" (Open links from chats: Ask). */
  var linkAsk by mutableStateOf<String?>(null)
  /** The category changes since the settings opened: each slides the content in once. */
  var settingsSlides by mutableStateOf(0)
  /** The last key or mouse event, for the lock after inactivity. */
  var lastActivity = System.currentTimeMillis()
  val toast = MainToastState()

  /** The settings open on [category], or on the last one of this run. */
  fun openSettings(category: SettingsCategory? = null) {
    menu = false
    board = MainBoard.NONE
    tray = false
    picker = null
    settingsSlides = 0
    if (category != null) {
      settingsCategory = category
      SettingsSession.category = category
    }
    settings = true
  }

  fun leaveSettings() {
    settings = false
    codeScene = null
    if (settingsSheet != SettingsSheet.RESTART) settingsSheet = null
  }

  fun pickCategory(c: SettingsCategory) {
    if (c == settingsCategory) return
    settingsCategory = c
    SettingsSession.category = c
    settingsSlides++
  }

  fun goVault(view: VaultView) {
    if (view == vaultView) return
    // a view opens its kind's tree in the sidebar, and a folder's branch
    vaultExpanded = VaultTree.openFor(view, VaultFolders.tree, vaultExpanded)
    vaultView = view
    vaultSlides++
    tray = false
    vaultNote = null
    vaultSheet = null
  }

  /** A folder of the tree opens in the pane, and its branch in the tree. */
  fun openVaultFolder(id: String) {
    vaultExpanded = VaultTree.open(VaultFolders.tree, vaultExpanded, id)
    goVault(VaultView.folder(id))
  }

  /**
   * The calculator shows over the running messenger, as after a double click on GO (Briefing Desktop
   * 17): only while the disguise is on; with it off nothing locks.
   */
  fun lock() {
    if (!DesktopDisguise.enabled) return
    menu = false
    board = MainBoard.NONE
    picker = null
    DesktopDisguise.lockView()
  }

  fun toggleSidebar() {
    collapsed = !collapsed
    DesktopMainWindow.settings.sidebarCollapsed = collapsed
  }

  fun onGo(action: GoAction) {
    when (action) {
      GoAction.TOGGLE_MENU -> menu = !menu
      GoAction.CLOSE_BOARD -> board = MainBoard.NONE
      GoAction.LOCK -> lock()
      GoAction.SECURITY_CENTRE -> board = MainBoard.SECURITY
      GoAction.SEARCH -> board = MainBoard.SEARCH
      GoAction.SCAN -> board = MainBoard.PASTE
      GoAction.LINK -> board = MainBoard.LINK
      GoAction.NONE -> {}
    }
  }

  fun escape() {
    // the link sheet of the conversation lies over everything of the pane
    if (linkAsk != null) {
      linkAsk = null
      return
    }
    // the code's scene of the calculator settings closes first
    if (codeScene != null) {
      codeScene = null
      return
    }
    // the sheet after a deletion or an import only closes with its button
    val sheet = settingsSheet != null && settingsSheet != SettingsSheet.RESTART
    when (MainEsc.target(picker != null, DesktopDisguise.viewLocked, board, menu, tray, vaultSheet != null, vaultNote != null, settings, sheet)) {
      EscTarget.PICKER -> picker = null
      EscTarget.VAULT_SHEET -> vaultSheet = null
      EscTarget.VAULT_NOTE -> vaultNote = null
      EscTarget.SETTINGS_SHEET -> settingsSheet = null
      EscTarget.BOARD -> board = MainBoard.NONE
      EscTarget.MENU -> menu = false
      EscTarget.TRAY -> tray = false
      EscTarget.SETTINGS -> leaveSettings()
      EscTarget.NOTHING -> {}
    }
  }

  /** A chat opened from the sidebar or the search: every board and the menu close, as in the design. */
  fun chatOpened() {
    menu = false
    board = MainBoard.NONE
    picker = null
    tray = false
    leaveSettings()
  }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MainWindow() {
  val state = remember { MainState(DesktopMainWindow.settings.sidebarCollapsed) }
  // Esc: the window's back stack (BackHandler); a closed state takes no Esc
  val escapable = state.picker != null || state.linkAsk != null || state.codeScene != null ||
    (!DesktopDisguise.viewLocked && (state.board != MainBoard.NONE || state.menu || state.tray || state.vaultSheet != null || state.vaultNote != null || state.settings))
  BackHandler(enabled = escapable) { state.escape() }
  // An upstream screen opened from the menu covers the pane: the menu closes below it, as on the phone
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect { state.menu = false }
  }

  // A new database passphrase: the vault's folder file follows it
  LaunchedEffect(Unit) {
    snapshotFlow { chat.simplex.common.model.ChatController.appPrefs.encryptedDBPassphrase.state.value }
      .collect { VaultFolders.followKeyChange() }
  }

  // The lock after inactivity and when the lid closes: the calculator shows
  LaunchedEffect(Unit) { LidLock.start { state.lock() } }
  LaunchedEffect(Unit) {
    while (true) {
      delay(5_000)
      if (DesktopDisguise.messengerVisible && InactivityLock.due(state.lastActivity, System.currentTimeMillis(), DesktopSettings.prefs.lockAfter.get())) state.lock()
    }
  }
  BoxWithConstraints(
    Modifier
      .fillMaxSize()
      .background(SimpleGo.Background)
      .onPointerEvent(PointerEventType.Move, PointerEventPass.Initial) { state.lastActivity = System.currentTimeMillis() }
      .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { state.lastActivity = System.currentTimeMillis() }
      .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { state.lastActivity = System.currentTimeMillis() }
      .onPreviewKeyEvent {
        state.lastActivity = System.currentTimeMillis()
        false
      }
  ) {
    val sidebarWidth by animateFloatAsState(MainLayout.sidebarWidth(state.collapsed), MainSprings.side(), label = "sidebar")
    // A change of the language (DE / EN) draws the window anew: a part whose inputs did not change
    // would otherwise be skipped and keep its texts in the old language
    val language = remember { chat.simplex.common.model.ChatController.appPrefs.appLanguage.state }.value
    key(language) {
    // the calculator over the window and its transition are the gate's (SimpleGoGate)
    Box(Modifier.fillMaxSize()) {
      // The conversation pane, with the boards over it
      Box(Modifier.padding(start = sidebarWidth.dp).fillMaxSize().clipToBounds()) {
        ConversationPane(state, sidebarWidth)
        if (state.settings) SettingsPane(state)
        MainBoards(state, sidebarWidth)
        Box(Modifier.fillMaxSize()) { ModalManager.center.showInView() }
        Box(Modifier.fillMaxSize()) { ModalManager.start.showInView() }
        Box(Modifier.fillMaxSize()) { ModalManager.end.showInView() }
        LinkAskSheet(state)
        MainToast(state.toast)
      }
      // the GO menu lives in the sidebar: what the sidebar shows moves up and out while it is open
      SidebarWithMenu(state, sidebarWidth) {
        if (state.settings) SettingsSidebar(state, sidebarWidth) else Sidebar(state, sidebarWidth)
      }
      GoDock(state, sidebarWidth)
    }
    }
  }
  ModalManager.fullscreen.showInView()
  // after an unlock the inactivity counts from the unlock
  LaunchedEffect(Unit) {
    snapshotFlow { DesktopDisguise.viewLocked }.collect { if (!it) state.lastActivity = System.currentTimeMillis() }
  }
  // the open chat closes the boards
  LaunchedEffect(Unit) {
    snapshotFlow { chatModel.chatId.value }.collect { if (it != null) state.picker = null }
  }
}
