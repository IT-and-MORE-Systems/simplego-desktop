package chat.simplex.common.views.chatlist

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.ConnectOnboardingView
import chat.simplex.common.views.newchat.shouldShowOnboarding
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

/**
 * SENTINEL X: the chat list of the approved design (M1) on Android. The title "Gespräche" is
 * centred in a three-column header, below it one segmented control "Alle | Kontakte | Notizen"
 * that drives the upstream filters, and while a list of the user filters the chats, one gold
 * pill with its name that clears the filter. The rows are the upstream ones, drawn as in the
 * design ([LocalSentinelChatRows]). There is no search field (decision by Sascha); links are
 * pasted through "Scannen oder einfügen". [dock] is drawn at the bottom.
 */
@Composable
fun SentinelChatListScreen(listState: LazyListState, dock: @Composable () -> Unit) {
  val palette = sentinelPalette()
  Column(
    Modifier
      .fillMaxSize()
      .background(palette.background)
      .padding(top = sentinelTopPadding())
  ) {
    SentinelHeader(stringResource(MR.strings.sx_chats_title))
    SentinelChatFilter()
    SentinelUserListPill()
    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
      SentinelChatListContent(listState)
    }
    Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = sentinelBottomPadding())) {
      dock()
    }
  }
}

/** The design's 56 dp from the top edge, but always below the status bar. */
@Composable
fun sentinelTopPadding(): Dp {
  val density = LocalDensity.current
  val statusBar = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
  return max(56.dp, statusBar + 8.dp)
}

/** The design's 14 dp from the bottom edge, but never inside the system gesture area or the navigation bar. */
@Composable
fun sentinelBottomPadding(): Dp {
  val density = LocalDensity.current
  val gestures = with(density) { WindowInsets.mandatorySystemGestures.getBottom(density).toDp() }
  val bar = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
  return max(14.dp, max(gestures, bar))
}

/** The title centred in a grid of 44 dp, the rest, 44 dp; [left] in the left slot. */
@Composable
fun SentinelHeader(title: String, titleSize: Float = 22f, left: (@Composable () -> Unit)? = null) {
  val palette = sentinelPalette()
  Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(44.dp)) { left?.invoke() }
    Text(
      title,
      Modifier.weight(1f),
      style = sentinelTextStyle(titleSize, palette.text, FontWeight.SemiBold, SpaceGrotesk, letterSpacing = if (titleSize >= 22f) 0.2.sp else 0.sp, align = TextAlign.Center),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    Spacer(Modifier.size(44.dp))
  }
}

/** The three filters of the segmented control and the upstream filter each one sets. */
enum class SentinelChatFilterKind(val filter: ActiveFilter?) {
  ALL(null),
  CONTACTS(ActiveFilter.PresetTag(PresetTagKind.CONTACTS)),
  NOTES(ActiveFilter.PresetTag(PresetTagKind.NOTES));

  companion object {
    /** The segment shown as selected for [filter]; none for a list of the user or another upstream filter. */
    fun of(filter: ActiveFilter?): SentinelChatFilterKind? = entries.firstOrNull { it.filter == filter }
  }
}

@Composable
private fun SentinelChatFilter() {
  val activeFilter = remember { chatModel.activeChatTagFilter }
  val selected = SentinelChatFilterKind.of(activeFilter.value)
  val description = stringResource(MR.strings.sx_chats_filter)
  Box(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
    SentinelSegmented(
      options = listOf(
        stringResource(MR.strings.sx_chats_filter_all),
        stringResource(MR.strings.sx_chats_filter_contacts),
        stringResource(MR.strings.sx_chats_filter_notes)
      ),
      selected = selected?.ordinal,
      description = description
    ) { i ->
      chatModel.activeChatTagFilter.value = SentinelChatFilterKind.entries[i].filter
    }
  }
}

/** A segmented control in the style of the setup's language switch. */
@Composable
fun SentinelSegmented(options: List<String>, selected: Int?, description: String, onSelect: (Int) -> Unit) {
  val palette = sentinelPalette()
  Row(
    Modifier
      .semantics { contentDescription = description }
      .selectableGroup()
      .background(palette.surface, RoundedCornerShape(14.dp))
      .padding(3.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    options.forEachIndexed { i, label ->
      val isSelected = i == selected
      Box(
        Modifier
          .height(36.dp)
          .defaultMinSize(minWidth = 96.dp)
          .clip(RoundedCornerShape(11.dp))
          .background(if (isSelected) palette.goldFill else Color.Transparent)
          .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(i) }
          .padding(horizontal = 14.dp),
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
  Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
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

/** The single Start button of the chat list design (M1): full width, the gold gradient, the handle bar inside. */
@Composable
fun SentinelStartButtonWide(onClick: () -> Unit) {
  val palette = sentinelPalette()
  val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 36.dp, bottomEnd = 36.dp)
  Box(
    Modifier
      .fillMaxWidth()
      .height(72.dp)
      .sentinelGlow(shape)
      .clip(shape)
      .sentinelGoldBackground()
      .clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center
  ) {
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      SentinelIconView(SentinelIcons.Menu, 20.dp, palette.onGold)
      Text(stringResource(MR.strings.sx_menu_start), style = sentinelTextStyle(18f, palette.onGold, FontWeight.SemiBold))
    }
    SentinelHandle(palette.handleOnGold)
  }
}

/** The 44 x 4 dp handle bar, 9 dp above the bottom edge of its segment. */
@Composable
fun BoxScope.SentinelHandle(color: Color) {
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = 9.dp)
      .size(width = 44.dp, height = 4.dp)
      .background(color, RoundedCornerShape(2.dp))
  )
}
