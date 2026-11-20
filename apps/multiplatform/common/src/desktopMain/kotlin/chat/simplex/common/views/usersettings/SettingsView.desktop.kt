package chat.simplex.common.views.usersettings

import SectionDividerSpaced
import SectionView
import itemHPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import chat.simplex.common.model.ChatModel
import chat.simplex.common.simplego.desktop.DesktopActivationKeys
import chat.simplex.common.ui.theme.DEFAULT_PADDING_HALF

@Composable
actual fun AdvancedSettingsAppSection(
  showSettingsModal: (@Composable (ChatModel) -> Unit) -> (() -> Unit),
  withAuth: (title: String, desc: String, block: () -> Unit) -> Unit,
) {
  // SENTINEL X: no developer tools on the desktop (chat console, developer options, storage view)
  // SimpleGo: a test package says that it trusts the TEST ONLY activation key; a release build never does
  if (DesktopActivationKeys.testKeyTrusted) {
    SectionDividerSpaced()
    SectionView {
      Text("Test build: trusts the test activation key", Modifier.padding(horizontal = itemHPadding, vertical = DEFAULT_PADDING_HALF))
    }
  }
}

@Composable
actual fun AppShutdownItem() {}
