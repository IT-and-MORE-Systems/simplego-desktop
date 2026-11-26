package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.simplego.ui.ContinuePlate
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chat.apiLoadMessages
import chat.simplex.common.views.chat.ChatInfoView
import chat.simplex.common.views.chat.group.GroupChatInfoView
import chat.simplex.common.views.chatlist.*
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.datetime.*
import java.io.File
import java.nio.file.Files
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The conversation pane of the design: the header (72 dp: avatar, name, lock and state, the
 * contact info), the messages across the pane with 32 dp on each side and bubbles of at most
 * 70 % of the pane, and the composer with the attachment tray. A right click or a long press (420 ms) on
 * a message opens the reaction picker; a reaction of the contact plays its effect once. A contact
 * that has not accepted yet (the support before the confirmation) shows the waiting card and a
 * dimmed composer.
 */
@Composable
internal fun ConversationPane(state: MainState, sidebarWidth: Float) {
  LaunchedEffect(Unit) { DesktopSecurity.loadRecord() }
  val chatId = chatModel.chatId.value
  val chat = chatId?.let { chatModel.getChat(it) }
  if (chat == null) {
    // A pending connection that became a contact: the contact's chat opens in its place
    if (chatId != null) LaunchedEffect(chatId) {
      val next = snapshotFlow { OpenChat.replacement(chatId, chatModel.chatsContext.chats.value) }.filterNotNull().first()
      val contact = (next.chatInfo as ChatInfo.Direct).contact
      if (chatModel.chatId.value == chatId) directChatAction(next.remoteHostId, contact, chatModel)
    }
    return
  }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val pw = maxWidth.value
    val ph = maxHeight.value
    val col = MainLayout.columnWidth(pw)
    key(chat.remoteHostId to chat.id) {
      // the private notes show as the vault
      if (chat.chatInfo is ChatInfo.Local) VaultPane(state, chat, pw, ph) else Conversation(state, chat, pw, ph, col)
    }
  }
}

private class EffectRun(val reaction: Reaction, val seq: Int, val out: Boolean)

@Composable
private fun BoxScope.Conversation(state: MainState, chat: Chat, pw: Float, ph: Float, col: Float) {
  val cInfo = chat.chatInfo
  val pending = cInfo is ChatInfo.ContactConnection || (cInfo is ChatInfo.Direct && !cInfo.contact.sndReady)
  val connectionId = when (cInfo) {
    is ChatInfo.ContactConnection -> cInfo.contactConnection.pccConnId
    is ChatInfo.Direct -> cInfo.contact.activeConn?.connId
    else -> null
  }
  LaunchedEffect(pending) { if (pending) DesktopSecurity.loadSupport() }
  val prepared = cInfo is ChatInfo.Direct && cInfo.contact.nextConnectPrepared
  val waiting = MainWaiting.card(pending, prepared, connectionId, DesktopSecurity.supportConnection) ?: WaitingCard.CONTACT
  val waitingName = (cInfo as? ChatInfo.Direct)?.contact?.displayName?.takeIf { it.isNotBlank() }
  val items = remember { chatModel.chatsContext.chatItems }.value.toList()
  val lastLive = items.lastOrNull()?.takeIf { !it.chatDir.sent && it.meta.isLive && it.text.isBlank() }
  val typing = lastLive != null
  val shown = if (lastLive != null) items.dropLast(1) else items

  // Items that arrive while the chat is open rise in; the ones of the first load do not
  val baseline = remember { mutableStateOf<Set<Long>?>(null) }
  LaunchedEffect(items.isNotEmpty() || chat.chatItems.isEmpty()) { if (baseline.value == null) baseline.value = items.map { it.id }.toSet() }
  // Reactions of the contact that arrive while the chat is open play their effect once
  var effect by remember { mutableStateOf<EffectRun?>(null) }
  var effectSeq by remember { mutableStateOf(0) }
  val reactionBase = remember { mutableStateOf<Map<Pair<Long, MREmojiChar>, Int>?>(null) }
  val freshPills = remember { mutableStateListOf<Pair<Long, MREmojiChar>>() }
  LaunchedEffect(items) {
    val now = HashMap<Pair<Long, MREmojiChar>, Int>()
    for (ci in items) for (r in ci.reactions) {
      val e = (r.reaction as? MsgReaction.Emoji)?.emoji ?: continue
      now[ci.id to e] = r.totalReacted - (if (r.userReacted) 1 else 0)
    }
    val before = reactionBase.value
    reactionBase.value = now
    if (before == null) return@LaunchedEffect
    for ((k, n) in now) {
      if (n > (before[k] ?: 0)) {
        if (k !in freshPills) freshPills.add(k)
        val item = items.firstOrNull { it.id == k.first } ?: continue
        if (DesktopMainWindow.reactionEffects.state.value) {
          effectSeq++
          effect = EffectRun(Reaction.of(k.second), effectSeq, item.chatDir.sent)
        }
      }
    }
  }
  // Unread messages of the open chat are read
  LaunchedEffect(items.size) {
    val c = chatModel.getChat(chat.id)
    if (c != null && c.chatStats.unreadCount > 0) markChatRead(c)
  }

  val lift by animateFloatAsState(if (state.tray) -128f else 0f, MainSprings.tray(), label = "lift")
  val listState = rememberLazyListState()
  // load older messages when the top is reached
  val scope = rememberCoroutineScope()
  if (MainOlder.loads(cInfo)) LaunchedEffect(listState) {
    snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount }
      .collect { (last, total) ->
        if (last != null && total > 0 && last >= total - 3 && chatModel.chatId.value == chat.id) {
          val first = chatModel.chatsContext.chatItems.value.firstOrNull() ?: return@collect
          withBGApi {
            apiLoadMessages(chatModel.chatsContext, chat.remoteHostId, cInfo.chatType, cInfo.apiId, ChatPagination.Before(first.id, ChatPagination.PRELOAD_COUNT))
          }
        }
      }
  }

  // The newest message is followed while the view is at the bottom; scrolled up, new ones are counted
  var pinned by remember { mutableStateOf(true) }
  var unseen by remember { mutableStateOf(0) }
  val slack = with(LocalDensity.current) { 24.dp.roundToPx() }
  LaunchedEffect(listState) {
    snapshotFlow { Triple(listState.isScrollInProgress, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
      .collect { (scrolling, index, offset) ->
        if (scrolling) {
          pinned = MainFollow.atBottom(index, offset, slack)
          if (pinned) unseen = 0
        }
      }
  }
  val newest = items.lastOrNull()?.id
  val lastNewest = remember { mutableStateOf<Long?>(null) }
  LaunchedEffect(newest) {
    val before = lastNewest.value
    lastNewest.value = newest
    if (before == null || newest == null) return@LaunchedEffect
    val from = items.indexOfFirst { it.id == before }
    if (from < 0) return@LaunchedEffect
    val added = items.subList(from + 1, items.size)
    val (scroll, count) = MainFollow.arrived(pinned, unseen, received = added.count { !it.chatDir.sent }, sent = added.count { it.chatDir.sent })
    unseen = count
    if (scroll) listState.animateScrollToItem(0)
  }

  // The messages: newest at the bottom
  Box(Modifier.fillMaxSize().graphicsLayer { translationY = lift.dp.toPx() }) {
    Box(Modifier.padding(top = MainLayout.HEADER_HEIGHT.dp, bottom = MainLayout.DOCK_HEIGHT.dp).fillMaxSize()) {
      val rows = remember(shown, pending) { messageRows(shown, pending) }
      LazyColumn(Modifier.fillMaxSize(), listState, reverseLayout = true, contentPadding = PaddingValues(top = 16.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (typing) item(key = "typing") { Box(Modifier.width(col.dp).padding(top = 6.dp)) { TypingDots(cInfo) } }
        items(rows.asReversed(), key = { it.key }) { row ->
          Box(Modifier.width(col.dp)) {
            when (row) {
              is MsgRow.Day -> DayPill(row.date)
              is MsgRow.Pending -> PendingCard(chat, waiting, waitingName)
              is MsgRow.Event -> EventLine(row.item)
              is MsgRow.Msg -> MessageRow(state, chat, row.item, pw, fresh = baseline.value?.let { row.item.id !in it } == true, freshPills = freshPills)
            }
          }
        }
      }
    }
  }

  ConversationHeader(chat, pending, typing)

  // The composer zone
  Box(
    Modifier
      .align(Alignment.BottomStart)
      .fillMaxWidth()
      .height(MainLayout.DOCK_HEIGHT.dp)
      .background(SimpleGo.Background)
      .drawBehind { drawRect(SimpleGo.Hairline, size = Size(size.width, 1.dp.toPx())) }
  )
  AttachmentTray(state, chat, col, scope)
  Composer(state, chat, col, pending)
  NewMessagesButton(unseen, col, lift) {
    unseen = 0
    pinned = true
    scope.launch { listState.animateScrollToItem(0) }
  }

  ReactionPicker(state, chat)

  val run = effect
  if (run != null) {
    key(run.seq) {
      EffectLayer(run, pw, ph, col) { if (effect?.seq == run.seq) effect = null }
    }
  }
}

private sealed class MsgRow(val key: String) {
  class Day(val date: LocalDate) : MsgRow("day-$date")
  object Pending : MsgRow("pending")
  class Event(val item: ChatItem) : MsgRow("e-${item.id}")
  class Msg(val item: ChatItem) : MsgRow("m-${item.id}")
}

private fun messageRows(items: List<ChatItem>, pending: Boolean): List<MsgRow> {
  if (pending) return listOf(MsgRow.Pending)
  val labels = DayLabels.labels(items.map { it.meta.itemTs }, TimeZone.currentSystemDefault())
  val rows = ArrayList<MsgRow>()
  for ((i, ci) in items.withIndex()) {
    labels[i]?.let { rows.add(MsgRow.Day(it)) }
    rows.add(if (ci.content.msgContent == null) MsgRow.Event(ci) else MsgRow.Msg(ci))
  }
  return rows
}

// The header

@Composable
private fun BoxScope.ConversationHeader(chat: Chat, pending: Boolean, typing: Boolean) {
  val cInfo = chat.chatInfo
  val status = when {
    pending -> stringResource(MR.strings.sx_support_waiting)
    // the vault stays on this device: no route to name
    cInfo is ChatInfo.Local -> stringResource(MR.strings.sx_vault_preview)
    typing -> stringResource(MRdesktopMain.strings.sg_main_status_typing)
    DesktopSecurity.viaTor == false -> stringResource(MRdesktopMain.strings.sg_main_status_direct)
    else -> stringResource(MRdesktopMain.strings.sg_main_status_tor)
  }
  val infoLabel = stringResource(MRdesktopMain.strings.sg_main_contact_info)
  Row(
    Modifier
      .align(Alignment.TopStart)
      .fillMaxWidth()
      .height(MainLayout.HEADER_HEIGHT.dp)
      .background(SimpleGo.Background)
      .drawBehind { drawRect(SimpleGo.Hairline, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
      .padding(horizontal = 20.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Spacer(Modifier.size(44.dp))
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
      SidebarDisc(chat, 36f)
      Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(sidebarName(chat), style = sentinelTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 16f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          MainIcon(MainIcons.Lock, 10.dp, SimpleGo.Gold, Modifier.size(10.dp, 12.dp))
          Text(status, style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f), maxLines = 1)
        }
      }
    }
    val hasInfo = cInfo is ChatInfo.Direct || cInfo is ChatInfo.Group
    Box(
      Modifier
        .size(44.dp)
        .clip(CircleShape)
        .clickable(enabled = hasInfo, role = Role.Button) { showContactInfo(chat) }
        .semantics { contentDescription = infoLabel },
      contentAlignment = Alignment.Center
    ) {
      if (hasInfo) MainIcon(MainIcons.Info, 22.dp, SimpleGo.Gold)
    }
  }
}

/** The contact info as upstream's chat view opens it (ModalManager.end). */
private fun showContactInfo(chat: Chat) {
  if (ModalManager.end.hasModalsOpen()) {
    ModalManager.end.closeModals()
    return
  }
  val rh = chat.remoteHostId
  when (val cInfo = chat.chatInfo) {
    is ChatInfo.Direct -> withBGApi {
      val info = chatModel.controller.apiContactInfo(rh, cInfo.apiId)
      val code = chatModel.controller.apiGetContactCode(rh, cInfo.apiId)?.second
      ModalManager.end.showModalCloseable(true) { close ->
        val current = remember { chatModel.chatsContext.chats }.value.firstOrNull { it.id == chat.id }?.chatInfo as? ChatInfo.Direct ?: cInfo
        ChatInfoView(chatModel.chatsContext, chatModel, current.contact, info?.first, info?.second, current.localAlias, code, close) {}
      }
    }
    is ChatInfo.Group -> withBGApi {
      setGroupMembers(rh, cInfo.groupInfo, chatModel)
      val link = chatModel.controller.apiGetGroupLink(rh, cInfo.groupInfo.groupId)
      ModalManager.end.showCustomModal { close ->
        val selected: MutableState<Set<Long>?> = remember { mutableStateOf(null) }
        val appBar = remember { mutableStateOf(null as @Composable (BoxScope.() -> Unit)?) }
        val scrollTo = remember { mutableStateOf<Long?>(null) }
        var l by remember { mutableStateOf(link) }
        ModalView(close, cardScreen = true, appBar = appBar.value) {
          GroupChatInfoView(chatModel.chatsContext, rh, cInfo.id, l, true, selected, appBar, scrollTo, { l = it }, close, {})
        }
      }
    }
    else -> {}
  }
}

// Messages

@Composable
private fun DayPill(date: LocalDate) {
  val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
  val text = when (date) {
    today -> stringResource(MRdesktopMain.strings.sg_main_day_today)
    today.minus(1, DateTimeUnit.DAY) -> stringResource(MRdesktopMain.strings.sg_main_day_yesterday)
    else -> {
      val j = date.toJavaLocalDate()
      if (today.toEpochDays() - date.toEpochDays() < 7) j.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())
      else j.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
    }
  }
  Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
    Text(
      text,
      Modifier.clip(RoundedCornerShape(50)).background(SimpleGo.Surface).padding(horizontal = 12.dp, vertical = 4.dp),
      style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f)
    )
  }
}

@Composable
private fun EventLine(item: ChatItem) {
  Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
    Text(item.text, style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, align = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}

/**
 * The waiting card: the support's text from the design, the text for any other contact ([name] if it
 * has one), or the invitation of a prepared contact with the gold "Verbinden" plate.
 */
@Composable
private fun PendingCard(chat: Chat, card: WaitingCard, name: String?) {
  val title = when {
    card == WaitingCard.SUPPORT -> stringResource(MR.strings.sx_support_waiting)
    card == WaitingCard.INVITATION && name != null -> stringResource(MRdesktopMain.strings.sg_main_invitation_title, name)
    card == WaitingCard.INVITATION -> stringResource(MRdesktopMain.strings.sg_main_invitation_title_unnamed)
    name != null -> stringResource(MRdesktopMain.strings.sg_main_pending_contact_title, name)
    else -> stringResource(MRdesktopMain.strings.sg_main_pending_contact_title_unnamed)
  }
  val text = stringResource(
    when (card) {
      WaitingCard.SUPPORT -> MRdesktopMain.strings.sg_main_pending_text
      WaitingCard.INVITATION -> MRdesktopMain.strings.sg_main_invitation_text
      WaitingCard.CONTACT -> MRdesktopMain.strings.sg_main_pending_contact_text
    }
  )
  Box(Modifier.fillMaxWidth().padding(vertical = 120.dp), contentAlignment = Alignment.Center) {
    Column(
      Modifier.width(420.dp).clip(RoundedCornerShape(22.dp)).background(SimpleGo.Surface).padding(horizontal = 24.dp, vertical = 28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Leuchtring(MainIcons.Clock, 56.dp, iconSize = 26.dp)
      Text(title, style = sentinelTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f, align = TextAlign.Center))
      Text(text, style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f, align = TextAlign.Center))
      if (card == WaitingCard.INVITATION) {
        var connecting by remember { mutableStateOf(false) }
        ContinuePlate(
          label = stringResource(MRdesktopMain.strings.sg_main_invitation_connect),
          enabled = !connecting,
          arrow = false,
          onClick = {
            if (!connecting) {
              connecting = true
              withBGApi {
                try {
                  connectPrepared(chat)
                } finally {
                  connecting = false
                }
              }
            }
          },
          modifier = Modifier.padding(top = 6.dp).width(352.dp),
          height = 52.dp,
          labelSize = 16,
          glow = false,
        )
      }
    }
  }
}

/** Upstream's connection of a prepared contact (ComposeView.sendConnectPreparedContact), without a message. */
private suspend fun connectPrepared(chat: Chat) {
  val cInfo = chat.chatInfo as? ChatInfo.Direct ?: return
  val incognito = if (cInfo.profileChangeProhibited) cInfo.incognito else chatModel.controller.appPrefs.incognito.get()
  val contact = chatModel.controller.apiConnectPreparedContact(chat.remoteHostId, cInfo.apiId, incognito, null) ?: return
  withContext(Dispatchers.Main) { chatModel.chatsContext.updateContact(chat.remoteHostId, contact) }
}

/** The round button above the composer while new messages arrived below the view: the arrow down and their number. */
@Composable
private fun BoxScope.NewMessagesButton(count: Int, col: Float, lift: Float, onClick: () -> Unit) {
  val shown by animateFloatAsState(if (count > 0) 1f else 0f, SimpleGo.item(), label = "newMessages")
  // the number stays while the button goes
  val last = remember { IntArray(1) }
  if (count > 0) last[0] = count
  if (shown <= 0.01f) return
  val n = last[0]
  val label = stringResource(MRdesktopMain.strings.sg_main_new_messages, n)
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .offset(x = (col / 2 - 22).dp, y = -(MainLayout.DOCK_HEIGHT + 12).dp)
      .graphicsLayer {
        translationY = lift.dp.toPx()
        alpha = shown.coerceIn(0f, 1f)
        val s = 0.6f + 0.4f * shown
        scaleX = s
        scaleY = s
      }
      .size(44.dp)
  ) {
    Box(
      Modifier
        .matchParentSize()
        .clip(CircleShape)
        .background(MainColors.Incoming)
        .border(1.dp, SimpleGo.Hairline, CircleShape)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(MainIcons.Send, 18.dp, SimpleGo.Gold, Modifier.graphicsLayer { rotationZ = 180f })
    }
    Box(
      Modifier
        .align(Alignment.TopEnd)
        .offset(x = 6.dp, y = (-6).dp)
        .height(20.dp)
        .defaultMinSize(minWidth = 20.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(SimpleGo.Gold)
        .padding(horizontal = 5.dp),
      contentAlignment = Alignment.Center
    ) {
      Text(if (n > 99) "99+" else "$n", style = sentinelTextStyle(11f, Color(0xFF0A0A0B), FontWeight.Bold, lineHeight = 14f / 11f, align = TextAlign.Center), maxLines = 1)
    }
  }
}

/** The typing dots: they come in once, one after the other, and stay. */
@Composable
private fun TypingDots(cInfo: ChatInfo) {
  val label = stringResource(MRdesktopMain.strings.sg_main_typing_label, cInfo.displayName)
  Row(
    Modifier
      .height(38.dp)
      .clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp))
      .background(MainColors.Incoming)
      .padding(horizontal = 14.dp)
      .semantics { contentDescription = label },
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    for (i in 0 until 3) {
      val p = remember { Animatable(0f) }
      LaunchedEffect(Unit) {
        delay(i * 120L)
        p.animateTo(1f, tween(420, easing = CubicBezierEasing(.2f, .9f, .3f, 1.2f)))
      }
      Box(
        Modifier.size(7.dp).graphicsLayer {
          translationY = (1f - p.value) * 6.dp.toPx()
          val s = 0.4f + 0.6f * p.value
          scaleX = s
          scaleY = s
          alpha = p.value.coerceIn(0f, 1f)
        }.background(SimpleGo.Gold, CircleShape)
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun MessageRow(state: MainState, chat: Chat, item: ChatItem, pw: Float, fresh: Boolean, freshPills: List<Pair<Long, MREmojiChar>>) {
  val out = item.chatDir.sent
  val enter = remember(item.id) { Animatable(if (fresh) 0f else 1f) }
  LaunchedEffect(item.id) { if (enter.value < 1f) enter.animateTo(1f, SimpleGo.msg()) }
  val scope = rememberCoroutineScope()
  val dim by animateFloatAsState(if (state.picker != null && state.picker != item.id) 0.3f else 1f, tween(200), label = "dim")
  Column(
    Modifier
      .fillMaxWidth()
      .padding(vertical = 3.dp)
      .graphicsLayer {
        val v = enter.value
        translationY = (1f - v) * 28.dp.toPx()
        val s = 0.94f + 0.06f * v
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin(if (out) 1f else 0f, 1f)
        alpha = (v * 5f).coerceIn(0f, 1f) * dim
      },
    horizontalAlignment = if (out) Alignment.End else Alignment.Start
  ) {
    val shape = if (out) RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp)
    Column(
      Modifier
        .widthIn(max = MainLayout.bubbleMax(pw).dp)
        .clip(shape)
        .background(if (out) SimpleGo.DiscTop else MainColors.Incoming)
        .onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) state.picker = item.id }
        .pointerInput(item.id) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture
            val job = scope.launch {
              delay(420)
              state.picker = item.id
            }
            while (true) {
              val e = awaitPointerEvent()
              val c = e.changes.firstOrNull { it.id == down.id } ?: break
              if (!c.pressed || (c.position - down.position).getDistance() > 10.dp.toPx()) break
            }
            job.cancel()
          }
        }
        .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp)
    ) {
      val dir = item.chatDir
      if (dir is CIDirection.GroupRcv) {
        Text(dir.groupMember.chatViewName, style = sentinelTextStyle(12f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
      }
      val q = item.quotedItem
      if (q != null) {
        Column(Modifier.padding(top = 2.dp, bottom = 6.dp).clip(RoundedCornerShape(10.dp)).background(MainColors.QuoteGround).padding(horizontal = 10.dp, vertical = 6.dp)) {
          val who = if (q.chatDir?.sent == true) stringResource(MRdesktopMain.strings.sg_main_you) else chat.chatInfo.displayName
          Text(who, style = sentinelTextStyle(12f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
          Text(q.text, style = sentinelTextStyle(13f, SimpleGo.SecondaryStrong, lineHeight = 18f / 13f), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
      }
      val mc = item.content.msgContent
      if (mc is MsgContent.MCImage) MessageImage(chat, item, mc)
      if ((mc is MsgContent.MCFile || mc is MsgContent.MCVoice || mc is MsgContent.MCVideo) && item.file != null) MessageFile(chat, item, item.file, mc)
      val text = if (mc is MsgContent.MCFile || mc is MsgContent.MCVoice) mc.text else if (mc != null) mc.text else item.text
      if (text.isNotEmpty() || item.meta.itemDeleted != null) {
        // its web links open as "Open links from chats" says
        val deleted = item.meta.itemDeleted != null
        BubbleText(
          state, if (deleted) item.text else text,
          sentinelTextStyle(15f, if (deleted) SimpleGo.Secondary else SimpleGo.Text, lineHeight = 21f / 15f),
          plain = deleted
        )
      }
      Row(Modifier.align(Alignment.End).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(item.timestampText, style = sentinelTextStyle(11f, if (out) SimpleGo.SecondaryStrong else SimpleGo.Secondary, lineHeight = 14f / 11f))
        // "Show message status" (Chats and calls): off, no ticks
        if (out && DesktopMainWindow.messageStatus.state.value) ReadTicks(item.meta.itemStatus)
      }
    }
    val reactions = item.reactions.filter { it.totalReacted > 0 }
    if (reactions.isNotEmpty()) ReactionPill(chat, item, reactions, freshPills)
  }
}

@Composable
private fun ReadTicks(status: CIStatus) {
  val double = status is CIStatus.SndRcvd
  val single = status is CIStatus.SndSent
  val failed = status is CIStatus.CISSndError || status is CIStatus.SndErrorAuth || status is CIStatus.SndWarning
  if (failed) {
    Text("!", Modifier.padding(start = 4.dp), style = sentinelTextStyle(11f, SimpleGo.Warning, FontWeight.Bold))
    return
  }
  if (!double && !single) return
  androidx.compose.foundation.Canvas(Modifier.padding(start = 4.dp).size(16.dp, 10.dp)) {
    val s = size.width / 16f
    val stroke = Stroke(1.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(Path().apply { moveTo(1 * s, 5.5f * s); lineTo(4 * s, 8.5f * s); lineTo(10 * s, 2 * s) }, SimpleGo.Gold, style = stroke)
    if (double) drawPath(Path().apply { moveTo(6.5f * s, 8.5f * s); lineTo(14 * s, 2 * s) }, SimpleGo.Gold, style = stroke)
  }
}

@Composable
private fun MessageImage(chat: Chat, item: ChatItem, mc: MsgContent.MCImage) {
  val bitmap = remember(mc.image) { try { base64ToBitmap(mc.image) } catch (e: Exception) { null } }
  val label = stringResource(MRdesktopMain.strings.sg_main_image)
  // "Blur photos" (upstream's media blur): a photo stays blurred until it is clicked
  val blur = remember { ChatController.appPrefs.privacyMediaBlurRadius.state }.value
  var revealed by remember(item.id) { mutableStateOf(false) }
  val blurred = blur > 0 && !revealed
  Box(
    Modifier
      .padding(top = 0.dp, bottom = 6.dp)
      .width(300.dp)
      .height(190.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(SimpleGo.Surface)
      .clickable { if (blurred) revealed = true else openOrReceive(chat, item.file) }
      .semantics { contentDescription = label }
  ) {
    if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize().then(if (blurred) Modifier.blur(blur.dp) else Modifier), contentScale = ContentScale.Crop)
  }
}

@Composable
private fun MessageFile(chat: Chat, item: ChatItem, file: CIFile, mc: MsgContent) {
  val ext = file.fileName.substringAfterLast('.', "").uppercase()
  val info = when (mc) {
    is MsgContent.MCVoice -> durationText(mc.duration)
    else -> if (ext.isNotEmpty()) "${formatBytes(file.fileSize)} · $ext" else formatBytes(file.fileSize)
  }
  Row(
    Modifier.padding(top = 2.dp, bottom = 4.dp).widthIn(min = 240.dp).clickable { openOrReceive(chat, file) },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Leuchtring(if (mc is MsgContent.MCVoice) MainIcons.Mic else MainIcons.File, 42.dp, iconSize = 20.dp)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(file.fileName, style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(info, style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1)
    }
  }
}

/** A loaded file opens in the system's app; a file that was offered is received, as upstream. */
internal fun openOrReceive(chat: Chat, file: CIFile?) {
  file ?: return
  val source = file.fileSource
  if (file.loaded && source != null) {
    openFile(source)
  } else if (file.fileStatus is CIFileStatus.RcvInvitation || file.fileStatus is CIFileStatus.RcvAborted) {
    val user = chatModel.currentUser.value ?: return
    withBGApi { chatModel.controller.receiveFile(chat.remoteHostId, user, file.fileId) }
  }
}

@Composable
private fun ReactionPill(chat: Chat, item: ChatItem, reactions: List<CIReactionCount>, freshPills: List<Pair<Long, MREmojiChar>>) {
  val emojis = reactions.mapNotNull { (it.reaction as? MsgReaction.Emoji)?.emoji }
  val fresh = emojis.any { (item.id to it) in freshPills }
  val pop = remember(item.id) { Animatable(if (fresh) 0f else 1f) }
  LaunchedEffect(fresh, reactions.sumOf { it.totalReacted }) {
    if (fresh) {
      pop.snapTo(0f)
      pop.animateTo(1f, tween(520, easing = LinearEasing))
    }
  }
  val you = stringResource(MRdesktopMain.strings.sg_main_you)
  val other = chat.chatInfo.displayName
  val who = buildList {
    if (reactions.any { it.userReacted }) add(you)
    if (reactions.any { it.totalReacted - (if (it.userReacted) 1 else 0) > 0 }) add(if (chat.chatInfo is ChatInfo.Direct) other else reactions.sumOf { it.totalReacted - (if (it.userReacted) 1 else 0) }.toString())
  }.joinToString(", ")
  Row(
    Modifier
      .padding(start = 10.dp, end = 10.dp, bottom = 2.dp)
      .offset(y = (-6).dp)
      .graphicsLayer {
        // sg-pop: scale .2 to 1.18 at 60 %, then 1; opacity in by 60 %
        val v = pop.value
        val ease = Ease(.2f, .9f, .3f, 1.2f)
        val s = if (v < 0.6f) 0.2f + 0.98f * ParticleMotion.ease(ease, v / 0.6f) else 1.18f - 0.18f * ParticleMotion.ease(ease, (v - 0.6f) / 0.4f)
        scaleX = s
        scaleY = s
        alpha = if (v < 0.6f) ParticleMotion.ease(ease, v / 0.6f).coerceIn(0f, 1f) else 1f
      }
      .clip(RoundedCornerShape(50))
      .background(SimpleGo.Surface)
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(SimpleGo.RouteLine, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), androidx.compose.ui.geometry.CornerRadius(size.height / 2), style = Stroke(w))
      }
      .padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    for (r in reactions) {
      val e = (r.reaction as? MsgReaction.Emoji)?.emoji
      if (e != null) ReactionSymbol(Reaction.of(e), 14.dp)
      else Text(r.reaction.text, style = sentinelTextStyle(12f, SimpleGo.Text))
    }
    if (who.isNotEmpty()) Text(who, style = sentinelTextStyle(11f, SimpleGo.SecondaryStrong))
  }
}

// The reaction picker

@Composable
private fun BoxScope.ReactionPicker(state: MainState, chat: Chat) {
  val open = state.picker != null
  val dim by animateFloatAsState(if (open) 1f else 0f, tween(220), label = "pickDim")
  val pick = remember { Animatable(0f) }
  LaunchedEffect(open) { pick.animateTo(if (open) 1f else 0f, SimpleGo.msg()) }
  if (dim <= 0f && !open) return
  val cancel = stringResource(MRdesktopMain.strings.sg_main_reaction_cancel)
  Box(
    Modifier
      .matchParentSize()
      .graphicsLayer { alpha = dim }
      .background(MainColors.Dim)
      .clickable(enabled = open, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { state.picker = null }
      .semantics { contentDescription = cancel }
  )
  val label = stringResource(MRdesktopMain.strings.sg_main_reaction_pick)
  val names = listOf(
    MRdesktopMain.strings.sg_main_r_up, MRdesktopMain.strings.sg_main_r_down, MRdesktopMain.strings.sg_main_r_smile, MRdesktopMain.strings.sg_main_r_laugh,
    MRdesktopMain.strings.sg_main_r_sad, MRdesktopMain.strings.sg_main_r_heart, MRdesktopMain.strings.sg_main_r_launch, MRdesktopMain.strings.sg_main_r_check,
  ).map { stringResource(it) }
  Row(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = 96.dp)
      .width(420.dp)
      .height(58.dp)
      .graphicsLayer {
        val v = pick.value
        translationY = (1f - v) * 24.dp.toPx()
        val s = 0.92f + 0.08f * v
        scaleX = s
        scaleY = s
        alpha = if (open) 1f else v.coerceIn(0f, 1f)
      }
      .clip(RoundedCornerShape(29.dp))
      .background(SimpleGo.Surface)
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(SimpleGo.RouteLine, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), androidx.compose.ui.geometry.CornerRadius(size.height / 2), style = Stroke(w))
      }
      .padding(horizontal = 6.dp)
      .semantics { contentDescription = label },
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Reaction.entries.forEachIndexed { i, r ->
      val p = remember { Animatable(0f) }
      LaunchedEffect(open) {
        if (open) {
          delay(i * 30L)
          p.animateTo(1f, SimpleGo.press())
        } else {
          p.animateTo(0f, tween(120))
        }
      }
      Box(
        Modifier
          .size(38.dp)
          .graphicsLayer {
            val s = 0.4f + 0.6f * p.value
            scaleX = s
            scaleY = s
            alpha = p.value.coerceIn(0f, 1f)
          }
          .clip(CircleShape)
          .clickable(enabled = open, role = Role.Button) { react(state, chat, r) }
          .semantics { contentDescription = names[i] },
        contentAlignment = Alignment.Center
      ) {
        ReactionSymbol(r, 24.dp)
      }
    }
  }
}

/** The picked reaction is set on the message (picked again: taken back), as upstream's reaction menu does it. */
private fun react(state: MainState, chat: Chat, reaction: Reaction) {
  val itemId = state.picker ?: return
  state.picker = null
  val item = chatModel.chatsContext.chatItems.value.firstOrNull { it.id == itemId } ?: return
  val add = item.reactions.none { it.userReacted && (it.reaction as? MsgReaction.Emoji)?.emoji == reaction.emoji }
  val cInfo = chat.chatInfo
  withBGApi {
    val updated = chatModel.controller.apiChatItemReaction(chat.remoteHostId, cInfo.chatType, cInfo.apiId, cInfo.groupChatScope(), itemId, add, MsgReaction.Emoji(reaction.emoji))
    if (updated != null) withContext(Dispatchers.Main) { chatModel.chatsContext.updateChatItem(cInfo, updated) }
  }
}

// The effects

@Composable
private fun EffectLayer(run: EffectRun, pw: Float, ph: Float, col: Float, done: () -> Unit) {
  val particles = remember(run.seq) { ReactionEffects.particles(run.reaction, run.seq, run.out, pw, col, ph) }
  val t = remember(run.seq) { Animatable(0f) }
  LaunchedEffect(run.seq) {
    t.animateTo(ReactionEffects.CLEAR_MS.toFloat(), tween(ReactionEffects.CLEAR_MS.toInt(), easing = LinearEasing))
    done()
  }
  val paths = remember { EffectPaths() }
  androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
    val dp = 1.dp.toPx()
    for (p in particles) {
      val f = ParticleMotion.frame(p, t.value) ?: continue
      if (f.alpha <= 0f) continue
      val w = p.w * dp
      val h = p.h * dp
      val color = Color(p.color.toInt())
      if (p.kind == ParticleKind.RING) {
        val r = w / 2 * f.scale
        drawCircle(color.copy(alpha = color.alpha * f.alpha), r, Offset(p.x * dp, p.y * dp), style = Stroke(3 * dp * f.scale))
        continue
      }
      val cx = p.x * dp + w / 2 + f.tx * dp
      val cy = p.y * dp + h / 2 + f.ty * dp
      withTransformCompat(cx, cy, f.rotation, f.scale) {
        val left = -w / 2
        val top = -h / 2
        when (p.kind) {
          ParticleKind.CHIP -> drawRoundRect(color.copy(alpha = f.alpha), Offset(left, top), Size(w, h), androidx.compose.ui.geometry.CornerRadius(2 * dp))
          ParticleKind.ROCKET -> paths.drawRocket(this, left, top, w, f.alpha)
          else -> paths.drawFilled(this, p.kind, left, top, w, color.copy(alpha = f.alpha))
        }
      }
    }
  }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.withTransformCompat(cx: Float, cy: Float, rotation: Float, scale: Float, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
  drawContext.canvas.save()
  drawContext.transform.translate(cx, cy)
  drawContext.transform.rotate(rotation, Offset.Zero)
  drawContext.transform.scale(scale, scale, Offset.Zero)
  block()
  drawContext.canvas.restore()
}

/** The particle shapes of the design, from their 24 x 24 path data. */
private class EffectPaths {
  private val parser = androidx.compose.ui.graphics.vector.PathParser()
  private val heart = parser.parsePathString("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z").toPath()
  private val star = androidx.compose.ui.graphics.vector.PathParser().parsePathString("M12 1l2.2 8.8L23 12l-8.8 2.2L12 23l-2.2-8.8L1 12l8.8-2.2z").toPath()
  private val drop = androidx.compose.ui.graphics.vector.PathParser().parsePathString("M12 2c4 5.5 6 9 6 12a6 6 0 0 1-12 0c0-3 2-6.5 6-12z").toPath()
  private val rocket = MainIcons.Launch.paths.map { androidx.compose.ui.graphics.vector.PathParser().parsePathString(it).toPath() }

  fun drawFilled(scope: androidx.compose.ui.graphics.drawscope.DrawScope, kind: ParticleKind, left: Float, top: Float, w: Float, color: Color) {
    val path = when (kind) {
      ParticleKind.HEART -> heart
      ParticleKind.STAR -> star
      ParticleKind.DROP -> drop
      else -> return
    }
    with(scope) {
      drawContext.canvas.save()
      drawContext.transform.translate(left, top)
      drawContext.transform.scale(w / 24f, w / 24f, Offset.Zero)
      drawPath(path, color)
      drawContext.canvas.restore()
    }
  }

  fun drawRocket(scope: androidx.compose.ui.graphics.drawscope.DrawScope, left: Float, top: Float, w: Float, alpha: Float) {
    with(scope) {
      drawContext.canvas.save()
      drawContext.transform.translate(left, top)
      drawContext.transform.scale(w / 24f, w / 24f, Offset.Zero)
      for (p in rocket) drawPath(p, SimpleGo.Gold.copy(alpha = alpha), style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
      drawContext.canvas.restore()
    }
  }
}

// The composer and the attachment tray

/** The draft of each chat while the window is open. */
private val drafts = HashMap<String, TextFieldValue>()

@Composable
private fun BoxScope.Composer(state: MainState, chat: Chat, col: Float, pending: Boolean) {
  // "Keep message drafts" (upstream's save last draft): off, a draft is not kept when another chat opens
  val keepDrafts = remember { ChatController.appPrefs.privacySaveLastDraft.state }.value
  LaunchedEffect(keepDrafts) { if (!keepDrafts) drafts.clear() }
  var draft by remember { mutableStateOf((if (keepDrafts) drafts[chat.id] else null) ?: TextFieldValue("")) }
  val recorder = VoiceRecording.state
  val hasDraft = draft.text.isNotBlank() || recorder != null
  val alpha by animateFloatAsState(if (pending) 0.45f else 1f, tween(200), label = "composer")
  val plusRotation by animateFloatAsState(if (state.tray) 45f else 0f, MainSprings.tray(), label = "plus")
  var pressed by remember { mutableStateOf(false) }
  val sendScale by animateFloatAsState(if (pressed) 0.88f else 1f, SimpleGo.press(), label = "send")
  val sendBg by animateColorAsState(if (hasDraft) SimpleGo.Gold else SimpleGo.DiscTop, tween(200), label = "sendBg")
  val scope = rememberCoroutineScope()
  fun send() {
    if (pending) return
    scope.launch {
      pressed = true
      delay(120)
      pressed = false
    }
    if (recorder != null) {
      VoiceRecording.send(chat)
      return
    }
    val text = draft.text.trim()
    if (text.isEmpty()) return
    draft = TextFieldValue("")
    drafts.remove(chat.id)
    state.tray = false
    withBGApi { sendComposed(chat, messageContent(text), null) }
  }
  val plusLabel = stringResource(if (state.tray) MRdesktopMain.strings.sg_main_attach_close else MRdesktopMain.strings.sg_main_attach_open)
  val sendLabel = stringResource(MRdesktopMain.strings.sg_main_send)
  Row(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = 24.dp)
      .width(col.dp)
      .heightIn(min = 52.dp)
      .graphicsLayer { this.alpha = alpha }
      .clip(RoundedCornerShape(14.dp, 14.dp, 26.dp, 26.dp))
      .background(SimpleGo.Surface)
      .padding(horizontal = 6.dp, vertical = 6.dp),
    verticalAlignment = Alignment.Bottom,
    horizontalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Box(
      Modifier.size(40.dp).clip(CircleShape).background(SimpleGo.DiscTop)
        .clickable(enabled = !pending && recorder == null, role = Role.Button) { state.tray = !state.tray }
        .semantics { contentDescription = plusLabel },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(MainIcons.Plus, 18.dp, SimpleGo.Gold, Modifier.graphicsLayer { rotationZ = plusRotation })
    }
    Box(Modifier.weight(1f).heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
      if (recorder != null) {
        VoiceRecordingRow()
      } else {
        val style = sentinelTextStyle(16f, SimpleGo.Text)
        if (draft.text.isEmpty()) {
          Text(
            stringResource(if (pending) MRdesktopMain.strings.sg_main_composer_pending else MRdesktopMain.strings.sg_main_composer_placeholder),
            style = style.copy(color = SimpleGo.Secondary), maxLines = 1
          )
        }
        BasicTextField(
          draft,
          {
            draft = it
            if (keepDrafts) drafts[chat.id] = it
          },
          Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp)
            .onFocusChanged { if (it.isFocused) state.tray = false }
            .onPreviewKeyEvent { e ->
              if (e.key == Key.Enter && e.type == KeyEventType.KeyDown) {
                if (e.isShiftPressed) {
                  val t = draft.text
                  val sel = draft.selection
                  val next = t.substring(0, sel.min) + "\n" + t.substring(sel.max)
                  draft = TextFieldValue(next, TextRange(sel.min + 1))
                  if (keepDrafts) drafts[chat.id] = draft
                } else {
                  send()
                }
                true
              } else false
            },
          enabled = !pending,
          textStyle = style,
          maxLines = 6,
          cursorBrush = SolidColor(SimpleGo.Gold)
        )
      }
    }
    Box(
      Modifier.size(40.dp).graphicsLayer { scaleX = sendScale; scaleY = sendScale }.clip(CircleShape).background(sendBg)
        .clickable(enabled = !pending, role = Role.Button) { send() }
        .semantics { contentDescription = sendLabel },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(MainIcons.Send, 18.dp, if (hasDraft) SimpleGo.OnGold else SimpleGo.Gold.copy(alpha = 0.45f))
    }
  }
}

@Composable
private fun VoiceRecordingRow() {
  val r = VoiceRecording.state ?: return
  val label = stringResource(MRdesktopMain.strings.sg_main_voice_recording)
  val cancel = stringResource(MRdesktopMain.strings.sg_main_voice_cancel)
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.semantics { contentDescription = label }) {
    Box(Modifier.size(10.dp).background(SimpleGo.Gold, CircleShape))
    Text(durationText(r.progressMs / 1000), style = sentinelTextStyle(16f, SimpleGo.Text, family = SpaceGrotesk))
    Spacer(Modifier.weight(1f))
    Box(
      Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button) { VoiceRecording.cancel() }.semantics { contentDescription = cancel },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(MainIcons.Close, 16.dp, SimpleGo.Secondary)
    }
  }
}

@Composable
private fun BoxScope.AttachmentTray(state: MainState, chat: Chat, col: Float, scope: CoroutineScope) {
  val y by animateFloatAsState(if (state.tray) 0f else 1f, MainSprings.tray(), label = "trayY")
  val imageLauncher = rememberFileChooserLauncher(true, chat.id) { uri -> if (uri != null) withBGApi { sendImage(chat, uri) } }
  val fileLauncher = rememberFileChooserLauncher(true, chat.id) { uri -> if (uri != null) withBGApi { sendFile(chat, uri) } }
  if (y >= 1f && !state.tray) return
  // the chooser waits for the user after the tray has closed: it runs in the conversation's scope, not the tray's
  val tiles = listOf<Triple<SentinelIcon, String, () -> Unit>>(
    Triple(MainIcons.Image, stringResource(MRdesktopMain.strings.sg_main_attach_image)) { state.tray = false; scope.launch { imageLauncher.launch("image/*") } },
    Triple(MainIcons.File, stringResource(MRdesktopMain.strings.sg_main_attach_file)) { state.tray = false; scope.launch { fileLauncher.launch("*/*") } },
    Triple(MainIcons.Mic, stringResource(MRdesktopMain.strings.sg_main_attach_voice)) { state.tray = false; VoiceRecording.start() },
  )
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = 50.dp)
      .width(col.dp)
      .height(168.dp)
      .clip(RoundedCornerShape(24.dp, 24.dp, 0.dp, 0.dp))
  ) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { translationY = y * size.height }
        .clip(RoundedCornerShape(24.dp, 24.dp, 20.dp, 20.dp))
        .background(SimpleGo.Sheet)
        .drawBehind {
          val w = 2.dp.toPx()
          drawRoundRect(SimpleGo.DiscTop, Offset(w / 2, w / 2), Size(size.width - w, size.height + 24.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(24.dp.toPx()), style = Stroke(w))
        }
        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 42.dp)
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.forEachIndexed { i, (icon, label, action) ->
          Column(
            Modifier
              .weight(1f)
              .mainRise(state.tray, 60 + i * 30)
              .height(96.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(SimpleGo.Surface)
              .clickable(role = Role.Button, onClick = action)
              .padding(top = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Leuchtring(icon, 42.dp, iconSize = 20.dp)
            Text(label, style = sentinelTextStyle(13f, MainColors.TileText, FontWeight.Medium))
          }
        }
      }
    }
  }
}

// Sending

/**
 * The content of a typed message: with "Send link previews" on (upstream's link previews, off by
 * default), the first link that is not a SimpleX link is sent with upstream's preview of it.
 */
internal suspend fun messageContent(typed: String): MsgContent {
  // "Clean links": the tracking parts of the links go before the message is sent
  val text = ConversationLinks.outgoing(typed)
  if (!ChatController.appPrefs.privacyLinkPreviews.get()) return MsgContent.MCText(text)
  val url = parseToMarkdown(text)?.firstNotNullOfOrNull { ft ->
    ft.linkUri?.takeIf { ft.format !is Format.SimplexLink && !it.startsWith("https://simplex.chat", true) && !it.startsWith("http://simplex.chat", true) }
  } ?: return MsgContent.MCText(text)
  val preview = getLinkPreview(url) ?: return MsgContent.MCText(text)
  return MsgContent.MCLink(text, preview)
}

/** Sends [mc] to [chat], or stores it when [chat] is the private notes; the created items, or null when nothing was created. */
internal suspend fun sendComposed(chat: Chat, mc: MsgContent, file: CryptoFile?): List<AChatItem>? {
  val cInfo = chat.chatInfo
  val sent = if (cInfo.chatType == ChatType.Local) {
    chatModel.controller.apiCreateChatItems(rh = chat.remoteHostId, noteFolderId = cInfo.apiId, composedMessages = listOf(ComposedMessage(file, null, mc, emptyMap())))
  } else {
    chatModel.controller.apiSendMessages(
      rh = chat.remoteHostId, type = cInfo.chatType, id = cInfo.apiId, scope = cInfo.groupChatScope(), sendAsGroup = cInfo.sendAsGroup,
      composedMessages = listOf(ComposedMessage(file, null, mc, emptyMap()))
    )
  }
  if (sent.isNullOrEmpty()) {
    if (file != null) removeFile(file.filePath)
    return null
  }
  for (a in sent) withContext(Dispatchers.Main) { chatModel.addSentChatItem(chatModel.chatsContext, chat.remoteHostId, a.chatInfo, a.chatItem) }
  return sent
}

/** An image as upstream sends one: a small preview in the message and the resized image as its file, with [caption] as its text. */
internal suspend fun sendImage(chat: Chat, uri: java.net.URI, caption: String = ""): List<AChatItem>? {
  val bitmap = getBitmapFromUri(uri) ?: return null
  val preview = resizeImageToStrSize(bitmap, maxDataSize = 14000)
  val file = (if (chatModel.currentRemoteHost.value == null) saveImage(uri) else desktopSaveImageInTmp(uri)) ?: return null
  return sendComposed(chat, MsgContent.MCImage(caption, preview), file)
}

internal suspend fun sendFile(chat: Chat, uri: java.net.URI): List<AChatItem>? {
  val file = (if (chatModel.currentRemoteHost.value == null) saveFileFromUri(uri, getMaxFileSize(FileProtocol.XFTP)) else CryptoFile.desktopPlain(uri)) ?: return null
  return sendComposed(chat, MsgContent.MCFile(""), file)
}

/** The voice message of the tray's "Sprache": upstream's recorder, sent as upstream sends a recorded voice message. */
internal object VoiceRecording {
  class Rec(val path: String, val progressMs: Int)

  var state by mutableStateOf<Rec?>(null)
    private set
  private var recorder: RecorderInterface? = null

  fun start() {
    if (recorder != null) return
    val r = RecorderNative()
    val path = r.start { position, finished ->
      val s = state ?: return@start
      state = Rec(s.path, position ?: s.progressMs)
      if (finished) stopRecorder()
    }
    if (path.isEmpty()) return
    recorder = r
    state = Rec(path, 0)
    RecorderInterface.stopRecording = { stopRecorder() }
  }

  private fun stopRecorder(): Int {
    val r = recorder ?: return state?.progressMs ?: 0
    recorder = null
    RecorderInterface.stopRecording = null
    return r.stop()
  }

  fun cancel() {
    stopRecorder()
    state?.let { File(it.path).delete() }
    state = null
  }

  fun send(chat: Chat) {
    val rec = state ?: return
    val ms = stopRecorder().takeIf { it > 0 } ?: rec.progressMs
    state = null
    withBGApi {
      val tmp = File(rec.path)
      val file = if (chatModel.currentRemoteHost.value == null) {
        val actual = File(getAppFilePath(tmp.name.replaceAfter(RecorderInterface.extension, "")))
        withContext(Dispatchers.IO) {
          if (ChatController.appPrefs.privacyEncryptLocalFiles.get()) {
            try {
              CryptoFile(actual.name, encryptCryptoFile(tmp.absolutePath, actual.absolutePath))
            } catch (e: Exception) {
              Log.e(TAG, "Voice message: unable to encrypt the file: ${e.javaClass.simpleName}")
              null
            } finally {
              tmp.delete()
            }
          } else {
            Files.move(tmp.toPath(), actual.toPath())
            CryptoFile.plain(actual.name)
          }
        }
      } else {
        CryptoFile.plain(tmp.absolutePath)
      } ?: return@withBGApi
      sendComposed(chat, MsgContent.MCVoice("", ms / 1000), file)
    }
  }
}
