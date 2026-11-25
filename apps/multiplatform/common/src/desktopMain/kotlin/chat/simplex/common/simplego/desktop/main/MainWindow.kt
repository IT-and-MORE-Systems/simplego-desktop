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
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.views.chatlist.GoAction
import chat.simplex.common.views.chatlist.SimpleGoMainWindow
import chat.simplex.common.views.helpers.ModalManager
import kotlinx.coroutines.flow.filter

/**
 * SimpleGo: the desktop main window after the activation (Briefing Desktop 11,
 * main-window-desktop-v1.dc.html). Left the chat sidebar, collapsible to avatars and round icons,
 * with the dock and the GO button at its bottom; right the conversation. The boards GO opens lie
 * over the conversation, never over the sidebar. Upstream screens opened from the menu (address,
 * archive, lists, settings, contact info) open over the conversation too.
 */
object DesktopMainWindow {
  val settings = MainWindowSettings(
    read = { k, d -> chat.simplex.common.platform.settings.getBoolean(k, d) },
    write = { k, v -> chat.simplex.common.platform.settings.putBoolean(k, v) },
  )

  /** "Reaktions-Animationen" in the desktop settings (Darstellung). */
  val reactionEffects: SharedPreference<Boolean> by lazy {
    SharedPreference({ settings.reactionEffects }, { settings.reactionEffects = it })
  }

  /** "Tresor-Animation" in the desktop settings (Darstellung). */
  val vaultAnimation: SharedPreference<Boolean> by lazy {
    SharedPreference({ settings.vaultAnimation }, { settings.vaultAnimation = it })
  }

  fun install() {
    SimpleGoMainWindow.view = { MainWindow() }
  }
}

/** The state of the window that the sidebar, the dock, the boards and the pane share. */
internal class MainState(collapsed: Boolean) {
  var collapsed by mutableStateOf(collapsed)
  var filter by mutableStateOf(SidebarFilter.ALL)
  var menu by mutableStateOf(false)
  var board by mutableStateOf(MainBoard.NONE)
  var calculator by mutableStateOf(false)
  var tray by mutableStateOf(false)
  var picker by mutableStateOf<Long?>(null)
  /** The GO button is dragged: the chevrons hide. */
  var dragging by mutableStateOf(false)
  /** The vault's open sheet (new folder, delete, move) and its open note. */
  var vaultSheet by mutableStateOf<VaultSheet?>(null)
  var vaultNote by mutableStateOf<Long?>(null)
  val toast = MainToastState()

  fun toggleSidebar() {
    collapsed = !collapsed
    DesktopMainWindow.settings.sidebarCollapsed = collapsed
  }

  fun onGo(action: GoAction) {
    when (action) {
      GoAction.TOGGLE_MENU -> menu = !menu
      GoAction.CLOSE_BOARD -> board = MainBoard.NONE
      GoAction.LOCK -> {
        menu = false
        board = MainBoard.NONE
        calculator = true
      }
      GoAction.SECURITY_CENTRE -> board = MainBoard.SECURITY
      GoAction.SEARCH -> board = MainBoard.SEARCH
      GoAction.SCAN -> board = MainBoard.PASTE
      GoAction.LINK -> board = MainBoard.LINK
      GoAction.NONE -> {}
    }
  }

  fun escape() {
    when (MainEsc.target(picker != null, calculator, board, menu, tray, vaultSheet != null, vaultNote != null)) {
      EscTarget.PICKER -> picker = null
      EscTarget.VAULT_SHEET -> vaultSheet = null
      EscTarget.VAULT_NOTE -> vaultNote = null
      EscTarget.BOARD -> board = MainBoard.NONE
      EscTarget.MENU -> menu = false
      EscTarget.TRAY -> tray = false
      EscTarget.NOTHING -> {}
    }
  }

  /** A chat opened from the sidebar or the search: every board and the menu close, as in the design. */
  fun chatOpened() {
    menu = false
    board = MainBoard.NONE
    picker = null
    tray = false
  }
}

@Composable
fun MainWindow() {
  val state = remember { MainState(DesktopMainWindow.settings.sidebarCollapsed) }
  // Esc: the window's back stack (BackHandler); a closed state takes no Esc
  val escapable = state.picker != null ||
    (!state.calculator && (state.board != MainBoard.NONE || state.menu || state.tray || state.vaultSheet != null || state.vaultNote != null))
  BackHandler(enabled = escapable) { state.escape() }
  // An upstream screen opened from the menu covers the pane: the menu closes below it, as on the phone
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect { state.menu = false }
  }

  BoxWithConstraints(Modifier.fillMaxSize().background(SimpleGo.Background)) {
    val sidebarWidth by animateFloatAsState(MainLayout.sidebarWidth(state.collapsed), MainSprings.side(), label = "sidebar")
    val calc by animateFloatAsState(if (state.calculator) 1f else 0f, tween(220, easing = CubicBezierEasing(.4f, 0f, .2f, 1f)), label = "calc")
    Box(
      Modifier.fillMaxSize().graphicsLayer {
        val s = 1f - 0.14f * calc
        scaleX = s
        scaleY = s
        alpha = 1f - calc
      }
    ) {
      // The conversation pane, with the boards over it
      Box(Modifier.padding(start = sidebarWidth.dp).fillMaxSize().clipToBounds()) {
        ConversationPane(state, sidebarWidth)
        MainBoards(state, sidebarWidth)
        Box(Modifier.fillMaxSize()) { ModalManager.center.showInView() }
        Box(Modifier.fillMaxSize()) { ModalManager.start.showInView() }
        Box(Modifier.fillMaxSize()) { ModalManager.end.showInView() }
        MainToast(state.toast)
      }
      Sidebar(state, sidebarWidth)
      GoDock(state, sidebarWidth)
    }
    if (calc > 0f) CalculatorScreen(calc) { state.calculator = false }
  }
  ModalManager.fullscreen.showInView()
  // the open chat closes the boards
  LaunchedEffect(Unit) {
    snapshotFlow { chatModel.chatId.value }.collect { if (it != null) state.picker = null }
  }
}
