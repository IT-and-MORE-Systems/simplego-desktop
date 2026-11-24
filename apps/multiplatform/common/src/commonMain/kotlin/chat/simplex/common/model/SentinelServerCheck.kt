package chat.simplex.common.model

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.AlertDialog
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.chatModel
import chat.simplex.common.platform.platform
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * SENTINEL X: the chat was stopped because the server check after its start failed
 * ([SentinelChatStart]). Only then does "Keine Verbindung zu Ihren Servern" replace the upstream
 * "Der Chat wurde beendet": once automatically when the check fails, and again on a tap on the
 * red warning icon of the chat list or on the database item of the settings. "Erneut versuchen"
 * runs the chat start again, and with it the server check. Every other reason for a stopped
 * chat keeps the upstream text.
 */
object SentinelServerCheck {
  /** True from a failed server check until the next check. */
  val failed = mutableStateOf(false)

  @Volatile
  private var messageQueued = false

  /** Whether a tap on a stopped indicator shows this message instead of the upstream one. */
  fun showsMessage(chatStopped: Boolean, checkFailed: Boolean): Boolean = chatStopped && checkFailed

  /** The result of the check on every start of the chat; a failed check shows the message once. */
  fun checked(serversInUse: Boolean) {
    failed.value = !serversInUse
    if (!serversInUse) showMessage()
  }

  /**
   * Shows the message, unless it is already shown. The texts are read when the message is drawn:
   * a check that fails at app start runs before the app language is applied.
   */
  fun showMessage() {
    if (messageQueued) return
    messageQueued = true
    AlertManager.shared.showAlert {
      AlertDialog(
        onDismissRequest = {
          messageQueued = false
          AlertManager.shared.hideAlert()
        },
        title = alertTitle(stringResource(MR.strings.sx_server_check_failed_title)),
        buttons = {
          AlertContent(stringResource(MR.strings.sx_server_check_failed_text), null, extraPadding = true) { RetryButton() }
        },
        shape = RoundedCornerShape(corner = CornerSize(25.dp))
      )
    }
  }

  /**
   * The alerts were removed without their dismiss action (AlertManager.hideAllAlerts, on lock):
   * the message is no longer shown, so that a later [showMessage] shows it again.
   */
  fun messageCleared() {
    messageQueued = false
  }

  @Composable
  private fun RetryButton() {
    // A later start that passed the check (for example in the setup) makes a waiting message obsolete
    if (!failed.value) {
      LaunchedEffect(Unit) {
        messageQueued = false
        AlertManager.shared.hideAlert()
      }
    }
    Box(
      Modifier
        .fillMaxWidth()
        .padding(horizontal = DEFAULT_PADDING, vertical = DEFAULT_PADDING_HALF)
        .height(56.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(SentinelGold)
        .clickable(role = Role.Button) {
          messageQueued = false
          AlertManager.shared.hideAlert()
          retry()
        },
      contentAlignment = Alignment.Center
    ) {
      Text(
        stringResource(MR.strings.sx_server_check_failed_retry),
        color = SentinelOnGold,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold
      )
    }
  }

  private fun retry() {
    withLongRunningApi { restartChat() }
  }

  /**
   * The chat start of the app, as after the chat was turned off, with the built-in servers, the
   * network mode and the server check; a failed check shows the message again. Also the way
   * back for every stopped chat from the security centre. True if the chat runs afterwards.
   */
  suspend fun restartChat(): Boolean {
    val user = chatModel.currentUser.value ?: return false
    try {
      chatModel.controller.startChat(user)
      if (chatModel.chatRunning.value == true) platform.androidChatStartedAfterBeingOff()
    } catch (e: Throwable) {
      Log.e(TAG, "SentinelServerCheck: chat start failed: ${e.javaClass.simpleName}")
      chatModel.chatRunning.value = false
      AlertManager.shared.showAlertMsg(generalGetString(MR.strings.error_starting_chat), e.toString())
    }
    return chatModel.chatRunning.value == true
  }
}
