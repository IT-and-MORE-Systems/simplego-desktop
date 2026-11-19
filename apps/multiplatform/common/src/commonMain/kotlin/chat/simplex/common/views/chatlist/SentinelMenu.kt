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

// SENTINEL X: the single chat list menu on Android. It replaces the user picker (profile picture)
// and the new chat sheet (pencil); both stay in the code for the desktop app.

private val MENU_CORNER = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)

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

@Composable
fun SentinelMenu(
  chatModel: ChatModel,
  menuState: MutableStateFlow<AnimatedViewState>,
  setPerformLA: (Boolean) -> Unit,
) {
  val visible = menuState.collectAsState().value.isVisible()
  if (visible) {
    BackHandler {
      menuState.value = AnimatedViewState.HIDING
    }
  }
  val view = LocalMultiplatformView()
  LaunchedEffect(visible) {
    if (visible) hideKeyboard(view)
  }
  LaunchedEffect(Unit) {
    menuState.collect {
      if (it.isHiding()) menuState.value = AnimatedViewState.GONE
    }
  }
  // Like the user picker: the menu slides away once a screen opened from it is shown.
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect {
        delay(500)
        menuState.value = AnimatedViewState.HIDING
      }
  }

  val oneHandUI = remember { appPrefs.oneHandUI.state }
  val stopped = remember { chatModel.chatRunning }.value == false
  val user = remember { chatModel.currentUser }.value
  val hasArchivedContacts by remember(chatModel.chats.value) {
    derivedStateOf { chatModel.chats.value.any { chatContactType(it) == ContactType.CHAT_DELETED } }
  }
  val background = MaterialTheme.colors.background.mixWith(MaterialTheme.colors.onBackground, alpha = 1 - userPickerAlpha())

  PlatformUserPicker(
    modifier = Modifier
      .height(IntrinsicSize.Min)
      .fillMaxWidth()
      .then(if (visible) Modifier.shadow(8.dp, MENU_CORNER, clip = true, ambientColor = background) else Modifier)
      .clip(MENU_CORNER)
      .background(background)
      .padding(bottom = DEFAULT_PADDING_HALF),
    pickerState = menuState
  ) {
    val profileSection = @Composable {
      if (user != null) {
        MenuProfileRow(user, stopped) {
          ModalManager.start.showCustomModal { close -> UserProfileView(chatModel, close) }
        }
      }
    }
    val newContactSection = @Composable {
      SectionView(stringResource(MR.strings.sx_menu_new_contact), headerBottomPadding = DEFAULT_PADDING_HALF) {
        MenuRow(
          painterResource(MR.images.ic_add_link),
          stringResource(MR.strings.sx_menu_create_one_time_link),
          stringResource(MR.strings.sx_menu_one_time_link_desc),
          disabled = stopped
        ) { showNewContactView(NewChatOption.INVITE) }
        MenuRow(
          painterResource(MR.images.ic_qr_code_scanner),
          stringResource(MR.strings.sx_menu_paste_or_scan),
          stringResource(MR.strings.sx_menu_paste_or_scan_desc),
          disabled = stopped
        ) { showNewContactView(NewChatOption.CONNECT) }
        MenuRow(
          painterResource(MR.images.ic_qr_code),
          stringResource(if (chatModel.userAddress.value != null) MR.strings.sx_menu_my_address else MR.strings.sx_menu_create_my_address),
          stringResource(MR.strings.sx_menu_address_desc),
          disabled = stopped
        ) { showAddressView(chatModel) }
      }
    }
    val otherSection = @Composable {
      if (hasArchivedContacts) {
        MenuRow(painterResource(MR.images.ic_inventory_2), stringResource(MR.strings.deleted_chats), disabled = stopped) {
          showArchivedContactsView(chatModel, oneHandUI)
        }
      }
      MenuRow(
        painterResource(MR.images.ic_settings),
        generalGetString(MR.strings.settings_section_title_settings).lowercase().capitalize(Locale.current)
      ) {
        ModalManager.start.showModalCloseable(cardScreen = true) { close ->
          SettingsView(chatModel, setPerformLA, close)
        }
      }
    }

    Column {
      DragHandle()
      if (windowOrientation() == WindowOrientation.PORTRAIT) {
        profileSection()
        Spacer(Modifier.height(DEFAULT_PADDING_HALF))
        newContactSection()
        Spacer(Modifier.height(DEFAULT_PADDING_HALF))
        otherSection()
      } else {
        Row(Modifier.height(IntrinsicSize.Min)) {
          Column(Modifier.weight(1f)) {
            profileSection()
            otherSection()
          }
          VerticalDivider()
          Column(Modifier.weight(1f)) {
            newContactSection()
          }
        }
      }
    }
  }
}

@Composable
private fun ColumnScope.DragHandle() {
  Box(
    Modifier
      .align(Alignment.CenterHorizontally)
      .padding(top = DEFAULT_PADDING_HALF, bottom = DEFAULT_PADDING_HALF)
      .size(width = 36.dp, height = 4.dp)
      .background(MaterialTheme.colors.secondary.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
  )
}

@Composable
private fun MenuProfileRow(user: User, stopped: Boolean, onClick: () -> Unit) {
  SectionItemView(onClick, disabled = stopped, padding = PaddingValues(horizontal = DEFAULT_PADDING, vertical = DEFAULT_PADDING_HALF)) {
    ProfileImage(size = 54.dp * fontSizeSqrtMultiplier, image = user.image)
    Spacer(Modifier.width(DEFAULT_PADDING_HALF + 4.dp))
    Column {
      Text(
        user.displayName,
        color = if (stopped) MaterialTheme.colors.secondary else MaterialTheme.colors.onBackground,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Text(stringResource(MR.strings.sx_menu_edit_profile), style = MaterialTheme.typography.body2, color = MaterialTheme.colors.secondary)
    }
  }
}

@Composable
private fun MenuRow(icon: Painter, text: String, subtitle: String? = null, disabled: Boolean = false, click: () -> Unit) {
  SectionItemView(click, disabled = disabled) {
    Icon(icon, text, tint = MaterialTheme.colors.secondary)
    TextIconSpaced()
    Column(Modifier.padding(vertical = 4.dp)) {
      Text(text, color = if (disabled) MaterialTheme.colors.secondary else MaterialTheme.colors.onBackground)
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.body2, color = MaterialTheme.colors.secondary)
      }
    }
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
private fun showAddressView(chatModel: ChatModel) {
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

// Same as the archived contacts row of the new chat sheet.
private fun showArchivedContactsView(chatModel: ChatModel, oneHandUI: State<Boolean>) {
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
