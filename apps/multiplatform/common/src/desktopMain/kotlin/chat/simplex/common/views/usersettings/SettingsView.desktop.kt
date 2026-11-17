package chat.simplex.common.views.usersettings

import androidx.compose.runtime.*
import chat.simplex.common.model.ChatModel

@Composable
actual fun AdvancedSettingsAppSection(
  showSettingsModal: (@Composable (ChatModel) -> Unit) -> (() -> Unit),
  withAuth: (title: String, desc: String, block: () -> Unit) -> Unit,
) {
  // SENTINEL X: no developer tools on the desktop (chat console, developer options, storage view)
}

@Composable
actual fun AppShutdownItem() {}
