package chat.simplex.common.views.chatlist

import SectionItemView
import SectionView
import TextIconSpaced
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.capitalize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.model.ChatController.appPrefs
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.localauth.VerticalDivider
import chat.simplex.common.views.newchat.*
import chat.simplex.common.views.usersettings.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter

// SENTINEL X: the actions of the Start menu on Android (SentinelStartArea). The menu replaces the
// user picker (profile picture) and the new chat sheet (pencil); both stay in the code for the
// desktop app.

@Composable
fun SentinelMenuButton(onClick: () -> Unit) {
  // The start button, centred in the chat list toolbar: a gold pill with the menu icon and
  // "Start". The start padding balances the end padding of the centred title slot.
  Row(
    Modifier
      .padding(start = DEFAULT_PADDING_HALF)
      .height(48.dp)
      .widthIn(min = 140.dp)
      .clip(RoundedCornerShape(24.dp))
      .background(SentinelGold)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 20.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      painterResource(MR.images.ic_menu),
      stringResource(MR.strings.sx_menu),
      Modifier.size(20.dp * fontSizeSqrtMultiplier),
      tint = SentinelOnGold
    )
    Text(
      stringResource(MR.strings.sx_menu_start),
      color = SentinelOnGold,
      fontSize = 16.sp,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1
    )
  }
}

// Same screens and arguments as the rows of the new chat sheet.
internal fun showNewContactView(option: NewChatOption) {
  connectProgressManager.cancelConnectProgress()
  val closeAll = { ModalManager.start.closeModals() }
  ModalManager.start.showModalCloseable(endButtons = { AddContactLearnMoreButton() }) { _ ->
    NewChatView(
      chatModel.currentRemoteHost.value,
      option,
      showQRCodeScanner = option == NewChatOption.CONNECT && appPlatform.isAndroid,
      close = closeAll
    )
  }
}

// Same as the address row of the user picker.
internal fun showAddressView(chatModel: ChatModel) {
  ModalManager.start.showCustomModal { close ->
    val user = chatModel.currentUser.value
    if (user != null) {
      UserAddressView(chatModel, shareViaProfile = user.addressShared, close = close)
    } else {
      val modal = this
      LaunchedEffect(modal, ModalManager.start.modalCount.value) {
        if (ModalManager.start.isLastModal(modal)) close()
      }
    }
  }
}

// The lists of the user (upstream chat tags): create, rename, sort and delete.
internal fun showListsView() {
  ModalManager.start.showModalCloseable { close ->
    TagListView(rhId = chatModel.remoteHostId(), close = close, reorderMode = false)
  }
}

// Same as the archived contacts row of the new chat sheet.
internal fun showArchivedContactsView(chatModel: ChatModel) {
  val oneHandUI = appPrefs.oneHandUI.state
  ModalManager.start.showCustomModal { closeDeletedChats ->
    ModalView(
      close = closeDeletedChats,
      showAppBar = !oneHandUI.value,
    ) {
      if (oneHandUI.value) {
        BackHandler(onBack = closeDeletedChats)
      }
      DeletedContactsView(rh = chatModel.currentRemoteHost.value, closeDeletedChats = closeDeletedChats, close = {
        ModalManager.start.closeModals()
      })
    }
  }
}
