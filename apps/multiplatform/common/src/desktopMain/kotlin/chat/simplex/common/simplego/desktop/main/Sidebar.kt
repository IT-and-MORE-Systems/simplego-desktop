package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The opacity of the parts that only the expanded sidebar shows: out in 120 ms, in 220 ms after 180 ms. */
@Composable
internal fun expandedAlpha(collapsed: Boolean): Float {
  val a by animateFloatAsState(
    if (collapsed) 0f else 1f,
    if (collapsed) tween(120) else tween(220, delayMillis = 180),
    label = "expanded"
  )
  return a
}

/**
 * The chat sidebar of the design: 360 dp expanded, 88 dp collapsed, the round toggle at the top
 * left, the title and the segments (only expanded), and the list. A row keeps its avatar in place
 * when the sidebar collapses; collapsed, the unread count sits on the avatar and the name is a tooltip.
 */
@Composable
internal fun Sidebar(state: MainState, width: Float) {
  val expanded = expandedAlpha(state.collapsed)
  val listTop by animateFloatAsState(MainLayout.listTop(state.collapsed), MainSprings.side(), label = "listTop")
  val vault = state.filter == SidebarFilter.VAULT
  BoxWithConstraints(
    Modifier
      .width(width.dp)
      .fillMaxHeight()
      .clipToBounds()
      .background(SimpleGo.Background)
      .drawBehind { drawRect(SimpleGo.Hairline, Offset(size.width - 1.dp.toPx(), 0f), Size(1.dp.toPx(), size.height)) }
  ) {
    Text(
      stringResource(if (vault) MR.strings.sx_vault else MR.strings.sx_chats_title),
      Modifier.offset(y = 22.dp).fixedWidth(360.dp).graphicsLayer { alpha = expanded },
      style = sentinelTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, letterSpacing = 0.2.sp, align = TextAlign.Center),
      maxLines = 1
    )
    Box(Modifier.offset(x = 20.dp, y = 72.dp).fixedWidth(320.dp).graphicsLayer { alpha = expanded }) {
      SidebarSegments(state, enabled = !state.collapsed)
    }
    // the vault is not a chat: its segment turns the sidebar into the vault's navigation
    if (vault) VaultSidebar(state, width, maxHeight.value, listTop, expanded)
    else SidebarList(state, width, Modifier.padding(top = listTop.dp, bottom = MainLayout.DOCK_HEIGHT.dp).fixedWidth(360.dp))
    SidebarToggle(state)
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarToggle(state: MainState) {
  val rotation by animateFloatAsState(if (state.collapsed) 180f else 0f, MainSprings.side(), label = "toggle")
  val label = stringResource(if (state.collapsed) MRdesktopMain.strings.sg_main_sidebar_expand else MRdesktopMain.strings.sg_main_sidebar_collapse)
  TooltipArea(tooltip = { MainTooltip(label) }, modifier = Modifier.offset(x = 24.dp, y = 16.dp), delayMillis = 400, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp))) {
    Box(
      Modifier
        .size(40.dp)
        .clip(CircleShape)
        .background(SimpleGo.Surface)
        .clickable(role = Role.Button) { state.toggleSidebar() }
        .semantics { contentDescription = label },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(MainIcons.DoubleChevron, 18.dp, SimpleGo.Gold, Modifier.graphicsLayer { rotationZ = rotation })
    }
  }
}

@Composable
internal fun MainTooltip(text: String) {
  Box(Modifier.clip(RoundedCornerShape(8.dp)).background(SimpleGo.Surface).padding(horizontal = 10.dp, vertical = 6.dp)) {
    Text(text, style = sentinelTextStyle(13f, SimpleGo.Text))
  }
}

@Composable
private fun SidebarSegments(state: MainState, enabled: Boolean) {
  val scope = rememberCoroutineScope()
  Box {
    SentinelSegmented(
      options = listOf(
        stringResource(MR.strings.sx_chats_filter_all),
        stringResource(MR.strings.sx_chats_filter_contacts),
        stringResource(MR.strings.sx_vault)
      ),
      selected = state.filter.ordinal,
      description = stringResource(MR.strings.sx_chats_filter)
    ) { i ->
      if (!enabled) return@SentinelSegmented
      val filter = SidebarFilter.entries[i]
      state.filter = filter
      scope.launch {
        val open = chatModel.chatId.value?.let { id -> chatModel.chats.value.firstOrNull { it.id == id } }
        if (filter == SidebarFilter.VAULT) {
          // "Tresor": the private notes, which the pane shows as the vault
          sidebarChats(filter).firstOrNull()?.let { if (it.id != open?.id) openSidebarChat(state, it) }
        } else if (open?.chatInfo is ChatInfo.Local) {
          sidebarChats(filter).firstOrNull()?.let { openSidebarChat(state, it) }
        }
      }
    }
  }
}

/** The chats of the sidebar for [filter], as upstream's list shows them (no deleted chats, no contact cards). */
internal fun sidebarChats(filter: SidebarFilter): List<Chat> {
  val noLink = mutableStateOf(false)
  val noLinkChats = mutableStateOf<Set<String>>(emptySet())
  val chats = filteredChats(noLink, noLinkChats, "", chatModel.chats.value.toList(), null)
  return SidebarRows.rows(
    chats, filter,
    isVault = { it.chatInfo is ChatInfo.Local },
    isContact = { presetTagMatchesChat(PresetTagKind.CONTACTS, it.chatInfo, it.chatStats) },
  )
}

@Composable
private fun SidebarList(state: MainState, width: Float, modifier: Modifier) {
  // read so that the list follows the chats
  remember { chatModel.chats }.value
  val chats = sidebarChats(state.filter)
  val openId = chatModel.chatId.value
  LazyColumn(modifier.fillMaxHeight()) {
    items(chats, key = { it.remoteHostId to it.id }) { chat ->
      SidebarRow(state, chat, width, SidebarRows.selected(chat.id, openId))
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarRow(state: MainState, chat: Chat, width: Float, selected: Boolean) {
  val scope = rememberCoroutineScope()
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val selAlpha by animateFloatAsState(if (selected) 1f else 0f, tween(200), label = "sel")
  val hoverAlpha by animateFloatAsState(if (hovered) 1f else 0f, tween(160), label = "hover")
  val expanded = expandedAlpha(state.collapsed)
  val unread = chat.chatStats.unreadCount
  val dotAlpha by animateFloatAsState(if (unread > 0 && state.collapsed) 1f else 0f, tween(200), label = "dot")
  val name = sidebarName(chat)
  val row: @Composable () -> Unit = {
    Box(
      Modifier
        .width(width.dp)
        .height(MainLayout.ROW_HEIGHT.dp)
        .hoverable(hover)
        .clickable(interactionSource = hover, indication = null, role = Role.Button) { scope.launch { openSidebarChat(state, chat) } }
        .semantics { contentDescription = name }
    ) {
      Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxSize().graphicsLayer { alpha = selAlpha }.background(SimpleGo.Surface, RoundedCornerShape(14.dp)))
      Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxSize().graphicsLayer { alpha = hoverAlpha * (1f - selAlpha) }.background(MainColors.Hover, RoundedCornerShape(14.dp)))
      Box(Modifier.offset(x = 20.dp, y = 12.dp).size(48.dp)) {
        SidebarDisc(chat)
        UnreadBadge(unread, Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-4).dp).graphicsLayer { alpha = dotAlpha })
      }
      Row(
        Modifier.offset(x = 82.dp).fixedWidth(258.dp).height(72.dp).graphicsLayer { alpha = expanded },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text(name, style = sentinelTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(sidebarPreview(chat), style = sentinelTextStyle(14f, SimpleGo.Secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(sidebarTime(chat), style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1)
          UnreadBadge(unread, Modifier.graphicsLayer { alpha = if (unread > 0) 1f else 0f })
        }
      }
    }
  }
  if (state.collapsed) {
    TooltipArea(tooltip = { MainTooltip(name) }, delayMillis = 300, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 0.dp))) { row() }
  } else {
    row()
  }
}

@Composable
internal fun UnreadBadge(count: Int, modifier: Modifier = Modifier) {
  Box(
    modifier
      .defaultMinSize(minWidth = 20.dp)
      .height(20.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(SimpleGo.Gold)
      .padding(horizontal = 5.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(if (count > 0) count.toString() else "", style = sentinelTextStyle(12f, SimpleGo.OnGold, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
  }
}

@Composable
internal fun SidebarDisc(chat: Chat, size: Float = 48f) {
  when (val cInfo = chat.chatInfo) {
    is ChatInfo.Local -> Leuchtring(SentinelIcons.Vault, size.dp, iconSize = (size * 22f / 48f).dp)
    is ChatInfo.ContactConnection ->
      if (isSupportConnection(cInfo.contactConnection)) SentinelDisc(icon = null, initials = sentinelInitials(cInfo.contactConnection.displayName), size = size, initialsSize = size * 18f / 48f)
      else SentinelDisc(icon = SentinelIcons.Link, initials = null, size = size)
    else -> {
      val image = when (cInfo) {
        is ChatInfo.Direct, is ChatInfo.Group, is ChatInfo.ContactRequest -> cInfo.image
        else -> null
      }
      SentinelDisc(icon = null, initials = sentinelInitials(cInfo.chatViewName), image = image, size = size, initialsSize = size * 18f / 48f)
    }
  }
}

internal fun isSupportConnection(c: PendingContactConnection): Boolean =
  c.pccConnId == SentinelSupport.pendingConnectionId.value || c.localAlias == SentinelSupport.LOCAL_NAME

@Composable
internal fun sidebarName(chat: Chat): String = when (val cInfo = chat.chatInfo) {
  is ChatInfo.Local -> stringResource(MR.strings.sx_vault)
  is ChatInfo.ContactConnection -> cInfo.contactConnection.displayName
  else -> cInfo.chatViewName
}

@Composable
internal fun sidebarPreview(chat: Chat): String = when (val cInfo = chat.chatInfo) {
  is ChatInfo.Local -> stringResource(MR.strings.sx_vault_preview)
  is ChatInfo.ContactRequest -> stringResource(MR.strings.contact_wants_to_connect_with_you)
  is ChatInfo.ContactConnection ->
    if (isSupportConnection(cInfo.contactConnection)) stringResource(MR.strings.sx_support_waiting) else cInfo.contactConnection.description
  is ChatInfo.Direct -> if (!cInfo.contact.sndReady) stringResource(MR.strings.sx_support_waiting) else lastItemPreview(chat)
  else -> lastItemPreview(chat)
}

@Composable
private fun lastItemPreview(chat: Chat): String {
  // "Show last messages" (upstream's chat previews): off, no message text beside the name
  if (!remember { ChatController.appPrefs.privacyShowChatPreviews.state }.value) return ""
  val item = chat.chatItems.lastOrNull() ?: return ""
  if (item.meta.itemDeleted != null) return ""
  val you = stringResource(MRdesktopMain.strings.sg_main_you)
  val mc = item.content.msgContent
  val text = when {
    mc is MsgContent.MCFile && mc.text.isEmpty() && item.file != null -> stringResource(MRdesktopMain.strings.sg_main_attach_file) + ": " + item.file.fileName
    mc is MsgContent.MCImage && mc.text.isEmpty() -> stringResource(MRdesktopMain.strings.sg_main_image)
    else -> item.text
  }
  return if (item.chatDir.sent && mc != null) "$you: $text" else text
}

private fun sidebarTime(chat: Chat): String {
  val item = chat.chatItems.lastOrNull()
  return when {
    item != null -> getTimestampText(item.meta.itemTs)
    chat.chatInfo is ChatInfo.ContactConnection || chat.chatInfo is ChatInfo.ContactRequest -> getTimestampText(chat.chatInfo.updatedAt)
    else -> ""
  }
}

/** Opens a chat as upstream's list does; a pending connection shows its card in the pane. */
internal suspend fun openSidebarChat(state: MainState, chat: Chat) {
  withContext(Dispatchers.Main) {
    state.chatOpened()
    // a chat opened from the search or the settings leaves the vault's navigation
    if (chat.chatInfo !is ChatInfo.Local && state.filter == SidebarFilter.VAULT) state.filter = SidebarFilter.ALL
  }
  if (chat.id == chatModel.chatId.value) return
  when (val cInfo = chat.chatInfo) {
    is ChatInfo.Direct -> directChatAction(chat.remoteHostId, cInfo.contact, chatModel)
    is ChatInfo.Group -> groupChatAction(chat.remoteHostId, cInfo.groupInfo, chatModel)
    is ChatInfo.Local -> noteFolderChatAction(chat.remoteHostId, cInfo.noteFolder)
    is ChatInfo.ContactRequest -> contactRequestAlertDialog(chat.remoteHostId, cInfo, chatModel)
    is ChatInfo.ContactConnection, is ChatInfo.InvalidJSON -> withContext(Dispatchers.Main) {
      // the previous chat's messages and their loading state go, as upstream's openLoadedChat does
      chatModel.chatsContext.chatItems.clearAndNotify()
      chatModel.chatsContext.chatState.clear()
      chatModel.chatId.value = chat.id
    }
  }
}

/** A width that may be wider than the parent, laid out from the parent's start (the parent clips). */
internal fun Modifier.fixedWidth(w: Dp): Modifier = wrapContentWidth(Alignment.Start, unbounded = true).width(w)
