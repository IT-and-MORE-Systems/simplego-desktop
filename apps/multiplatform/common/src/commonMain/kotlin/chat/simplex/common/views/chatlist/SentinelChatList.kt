package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.BackHandler
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.ConnectOnboardingView
import chat.simplex.common.views.newchat.shouldShowOnboarding
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlin.math.roundToInt

/** The boards that open over the main screen; the menu board is separate, it can stay open below them. */
enum class GoBoard { NONE, SEARCH, SCAN, LINK, SECURITY }

/**
 * SimpleGo: the main screen of the approved design (Main.dc.html) on Android. The chat list with
 * the title "Gespräche" and the segmented control "Alle | Kontakte | Daten", the solid dock with
 * the round GO button, and the boards GO opens: the menu board (the whole screen moves up), the
 * security centre (B14, for now its title), and search, QR scanner and one-time link, which open
 * as a circle from the button. There is no search field and no filter bar in the list.
 */
@Composable
fun SentinelChatListScreen(listState: LazyListState) {
  val palette = sentinelPalette()
  val menuOpen = remember { mutableStateOf(false) }
  val board = remember { mutableStateOf(GoBoard.NONE) }
  val toast = remember { SimpleGoToastState() }
  val bottomInset = simpleGoBottomInset()

  if (board.value != GoBoard.NONE) BackHandler { board.value = GoBoard.NONE }
  else if (menuOpen.value) BackHandler { menuOpen.value = false }
  // A screen opened from the menu (upstream screens) covers everything: the menu closes below it
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect { menuOpen.value = false }
  }

  BoxWithConstraints(Modifier.fillMaxSize().background(palette.background)) {
    val height = maxHeight
    val sec = board.value == GoBoard.SECURITY
    val listY by animateDpAsState(if (menuOpen.value || sec) -height else 0.dp, SimpleGo.stage(), label = "listY")
    val menuY by animateDpAsState(
      when {
        sec && menuOpen.value -> -height
        menuOpen.value -> 0.dp
        else -> height
      },
      SimpleGo.stage(), label = "menuY"
    )
    val secY by animateDpAsState(if (sec) 0.dp else height, SimpleGo.stage(), label = "secY")
    val density = LocalDensity.current

    // The chat list
    Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { listY.roundToPx() }) }) {
      if (listY > -height) SimpleGoChatList(listState, bottomInset)
    }
    // The menu board
    Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { menuY.roundToPx() }) }) {
      if (menuY < height && menuY > -height) {
        SimpleGoMenuBoard(
          shown = menuOpen.value && !sec,
          bottomInset = bottomInset,
          openBoard = { board.value = it },
          close = { menuOpen.value = false }
        )
      }
    }
    // The security centre (B14)
    Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { secY.roundToPx() }) }) {
      if (secY < height) SimpleGoSecurityBoard(shown = sec, bottomInset = bottomInset)
    }
    // Search, scanner and one-time link open as a circle from the button
    SimpleGoRevealBoard(board.value == GoBoard.SEARCH, GoReveal.CENTRE, bottomInset) {
      SimpleGoSearchBoard(shown = it, bottomInset = bottomInset)
    }
    SimpleGoRevealBoard(board.value == GoBoard.SCAN, GoReveal.RIGHT, bottomInset) {
      SimpleGoScanBoard(shown = it, bottomInset = bottomInset, toast = toast, close = { board.value = GoBoard.NONE })
    }
    SimpleGoRevealBoard(board.value == GoBoard.LINK, GoReveal.LEFT, bottomInset) {
      SimpleGoLinkBoard(shown = it, bottomInset = bottomInset, toast = toast)
    }
    SimpleGoToast(toast)
    // The solid dock with the GO button, always on top
    SimpleGoDock(
      boardOpen = board.value != GoBoard.NONE,
      showChevrons = board.value == GoBoard.NONE,
      bottomInset = bottomInset,
    ) { action ->
      when (action) {
        GoAction.TOGGLE_MENU -> menuOpen.value = !menuOpen.value
        GoAction.CLOSE_BOARD -> board.value = GoBoard.NONE
        GoAction.LOCK -> {
          menuOpen.value = false
          board.value = GoBoard.NONE
          SentinelLock.lockNow()
        }
        GoAction.SECURITY_CENTRE -> board.value = GoBoard.SECURITY
        GoAction.SEARCH -> board.value = GoBoard.SEARCH
        GoAction.SCAN -> board.value = GoBoard.SCAN
        GoAction.LINK -> board.value = GoBoard.LINK
        GoAction.NONE -> {}
      }
    }
  }
}

/** The design's 52 dp from the top edge, but always below the status bar. */
@Composable
fun sentinelTopPadding(top: Dp = 52.dp): Dp {
  val density = LocalDensity.current
  val statusBar = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
  return max(top, statusBar + 8.dp)
}

/**
 * The height of Android's system gesture area or navigation bar at the bottom, the larger one
 * (Sascha, 2026-11-22): the GO button sits 18 dp above it, the dock grows down to the edge.
 */
@Composable
fun simpleGoBottomInset(): Dp {
  val density = LocalDensity.current
  val gestures = with(density) { WindowInsets.systemGestures.getBottom(density).toDp() }
  val bar = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
  return max(gestures, bar)
}

/** The title centred, 22 sp Space Grotesk. */
@Composable
fun SentinelHeader(title: String, titleSize: Float = 22f) {
  val palette = sentinelPalette()
  Text(
    title,
    Modifier.fillMaxWidth(),
    style = sentinelTextStyle(titleSize, palette.text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, letterSpacing = 0.2.sp, align = TextAlign.Center),
    maxLines = 2,
    overflow = TextOverflow.Ellipsis
  )
}

/** The three filters of the segmented control and the upstream filter each one sets. */
enum class SentinelChatFilterKind(val filter: ActiveFilter?) {
  ALL(null),
  CONTACTS(ActiveFilter.PresetTag(PresetTagKind.CONTACTS)),
  DATA(ActiveFilter.PresetTag(PresetTagKind.NOTES));

  companion object {
    /** The segment shown as selected for [filter]; none for a list of the user or another upstream filter. */
    fun of(filter: ActiveFilter?): SentinelChatFilterKind? = entries.firstOrNull { it.filter == filter }
  }
}

@Composable
private fun SimpleGoChatList(listState: LazyListState, bottomInset: Dp) {
  Column(
    Modifier
      .fillMaxSize()
      .padding(top = sentinelTopPadding(), start = 20.dp, end = 20.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp)
  ) {
    SentinelHeader(stringResource(MR.strings.sx_chats_title))
    SentinelChatFilter()
    SentinelUserListPill()
    // The list ends above the dock
    Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset)) {
      SentinelChatListContent(listState)
    }
  }
}

@Composable
private fun SentinelChatFilter() {
  val activeFilter = remember { chatModel.activeChatTagFilter }
  val selected = SentinelChatFilterKind.of(activeFilter.value)
  SentinelSegmented(
    options = listOf(
      stringResource(MR.strings.sx_chats_filter_all),
      stringResource(MR.strings.sx_chats_filter_contacts),
      stringResource(MR.strings.sx_chats_filter_data)
    ),
    selected = selected?.ordinal,
    description = stringResource(MR.strings.sx_chats_filter)
  ) { i ->
    chatModel.activeChatTagFilter.value = SentinelChatFilterKind.entries[i].filter
  }
}

/** The segmented control of the design: full width, a pill with 4 dp padding and gap, segments of 36 dp. */
@Composable
fun SentinelSegmented(options: List<String>, selected: Int?, description: String, onSelect: (Int) -> Unit) {
  val palette = sentinelPalette()
  val pill = RoundedCornerShape(50)
  Row(
    Modifier
      .fillMaxWidth()
      .semantics { contentDescription = description }
      .selectableGroup()
      .background(palette.surface, pill)
      .padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    options.forEachIndexed { i, label ->
      val isSelected = i == selected
      Box(
        Modifier
          .weight(1f)
          .height(36.dp)
          .clip(pill)
          .background(if (isSelected) palette.goldFill else Color.Transparent)
          .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(i) },
        contentAlignment = Alignment.Center
      ) {
        Text(label, style = sentinelTextStyle(14f, if (isSelected) palette.onGold else palette.secondaryStrong, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
      }
    }
  }
}

/** While a list of the user filters the chat list: one gold pill with its name; a tap clears the filter. */
@Composable
private fun SentinelUserListPill() {
  val filter = remember { chatModel.activeChatTagFilter }.value as? ActiveFilter.UserTag ?: return
  val palette = sentinelPalette()
  val clear = stringResource(MR.strings.sx_chats_list_clear)
  Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Row(
      Modifier
        .height(28.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(palette.goldFill)
        .clickable(role = Role.Button, onClickLabel = clear) { chatModel.activeChatTagFilter.value = null }
        .padding(start = 12.dp, end = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      val name = listOfNotNull(filter.tag.chatTagEmoji, filter.tag.chatTagText).joinToString(" ")
      Text(name, Modifier.widthIn(max = 240.dp), style = sentinelTextStyle(13f, palette.onGold, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
      SentinelIconView(SentinelIcons.Close, 14.dp, palette.onGold, Modifier.semantics { contentDescription = clear })
    }
  }
}

@Composable
private fun BoxScope.SentinelChatListContent(listState: LazyListState) {
  val palette = sentinelPalette()
  val allChats = remember { chatModel.chats }
  val activeFilter = remember { chatModel.activeChatTagFilter }
  when {
    chatModel.chatRunning.value == null ->
      Text(stringResource(MR.strings.loading_chats), Modifier.align(Alignment.Center), style = sentinelTextStyle(14f, palette.secondary, align = TextAlign.Center))
    shouldShowOnboarding() -> ConnectOnboardingView()
    else -> {
      val noLink = remember { mutableStateOf(false) }
      val noLinkChats = remember { mutableStateOf<Set<String>>(emptySet()) }
      val chats = filteredChats(noLink, noLinkChats, "", allChats.value.toList(), activeFilter.value)
      CompositionLocalProvider(LocalSentinelChatRows provides true) {
        LazyColumn(Modifier.fillMaxSize(), listState) {
          itemsIndexed(chats, key = { _, chat -> chat.remoteHostId to chat.id }) { index, chat ->
            val nextChatSelected = remember(chat.id, chats) { derivedStateOf {
              chatModel.chatId.value != null && chats.getOrNull(index + 1)?.id == chatModel.chatId.value
            } }
            ChatListNavLinkView(chat, nextChatSelected)
          }
        }
      }
      if (chats.isEmpty()) {
        val text = when (val f = activeFilter.value) {
          null -> stringResource(if (allChats.value.isEmpty()) MR.strings.you_have_no_chats else MR.strings.no_chats)
          is ActiveFilter.UserTag -> String.format(stringResource(MR.strings.no_chats_in_list), f.tag.chatTagText)
          else -> stringResource(MR.strings.no_filtered_chats)
        }
        Text(text, Modifier.align(Alignment.Center), style = sentinelTextStyle(14f, palette.secondary, align = TextAlign.Center))
      }
    }
  }
}

/**
 * An element of a board that rises into place when the board is shown: from 16 dp lower and
 * invisible, after [delayMs], with the spring "item"; it leaves in 140 ms.
 */
@Composable
fun Modifier.simpleGoRise(shown: Boolean, delayMs: Int): Modifier {
  val p = remember { Animatable(0f) }
  LaunchedEffect(shown) {
    if (shown) {
      delay(delayMs.toLong())
      p.animateTo(1f, SimpleGo.item())
    } else {
      p.animateTo(0f, tween(140))
    }
  }
  val density = LocalDensity.current
  return graphicsLayer {
    translationY = (1f - p.value) * with(density) { 16.dp.toPx() }
    alpha = p.value.coerceIn(0f, 1f)
  }
}

/** A board's content fades in once, [delayMs] after it is shown, in [ms]; it leaves in 120 ms. */
@Composable
fun Modifier.simpleGoFadeIn(shown: Boolean, delayMs: Int, ms: Int): Modifier {
  val p = remember { Animatable(0f) }
  LaunchedEffect(shown) {
    if (shown) {
      delay(delayMs.toLong())
      p.animateTo(1f, tween(ms))
    } else {
      p.animateTo(0f, tween(120))
    }
  }
  return graphicsLayer { alpha = p.value }
}
