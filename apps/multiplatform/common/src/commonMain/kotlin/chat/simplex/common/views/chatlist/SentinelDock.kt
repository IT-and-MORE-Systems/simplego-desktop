package chat.simplex.common.views.chatlist

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.AppLock
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.NewChatOption
import chat.simplex.common.views.usersettings.SettingsView
import chat.simplex.common.views.usersettings.UserProfileView
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** The shape of the Start button: rounded like the screen corners, 18 dp at the top, 36 dp at the bottom. */
private val ButtonShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 36.dp, bottomStart = 36.dp)
private val MenuShape = RoundedCornerShape(24.dp)
private val MenuEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private const val MENU_MS = 320

/**
 * SENTINEL X: the bottom of the chat list on Android: one wide, round, gold Start button, and the
 * one menu that rises out of it. The button stays where it is: a tap opens the menu and the next
 * tap closes it again. A double tap locks at once, holding for 2 s opens the security centre
 * ([SentinelStartGestures]). Back and a tap on the dimmed list close the menu too.
 */
@Composable
fun BoxScope.SentinelStartArea(menuOpen: MutableState<Boolean>, bottomPadding: androidx.compose.ui.unit.Dp) {
  val palette = sentinelPalette()
  val open = menuOpen.value
  val close = { menuOpen.value = false }
  if (open) BackHandler(onBack = close)
  // A screen opened from the menu covers the list: the menu goes back into the button
  LaunchedEffect(Unit) {
    snapshotFlow { ModalManager.start.modalCount.value }
      .filter { it > 0 }
      .collect { menuOpen.value = false }
  }

  val dimAlpha by animateFloatAsState(if (open) 1f else 0f, tween(MENU_MS, easing = MenuEasing), label = "dim")
  if (dimAlpha > 0f) {
    Box(
      Modifier
        .matchParentSize()
        .graphicsLayer { alpha = dimAlpha }
        .background(palette.dim)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close)
    )
  }

  Column(
    Modifier
      .align(Alignment.BottomCenter)
      .fillMaxWidth()
      .padding(start = 20.dp, end = 20.dp, bottom = bottomPadding)
  ) {
    // The menu comes out of the button: it slides up from behind the button's top edge
    Box(Modifier.fillMaxWidth().clipToBounds()) {
      androidx.compose.animation.AnimatedVisibility(
        visible = open,
        enter = slideInVertically(tween(MENU_MS, easing = MenuEasing)) { it } + fadeIn(tween(MENU_MS / 2)),
        exit = slideOutVertically(tween(MENU_MS, easing = MenuEasing)) { it } + fadeOut(tween(MENU_MS, delayMillis = MENU_MS / 2))
      ) {
        Box(Modifier.padding(bottom = 10.dp)) {
          SentinelStartMenu(close)
        }
      }
    }
    SentinelStartButton(
      open = open,
      onToggle = { menuOpen.value = !menuOpen.value },
      onLock = { menuOpen.value = false; SentinelLock.lockNow() },
      onSecurityCentre = { menuOpen.value = false; showSecurityCentre() },
    )
  }
}

/** The security centre; until it exists, the upstream server summary that the status indicator opened. */
private fun showSecurityCentre() {
  ModalManager.start.showModalCloseable {
    ServersSummaryView(chatModel.currentRemoteHost.value, remember { mutableStateOf(null) })
  }
}

@Composable
private fun SentinelStartButton(open: Boolean, onToggle: () -> Unit, onLock: () -> Unit, onSecurityCentre: () -> Unit) {
  val palette = sentinelPalette()
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  val gestures = remember { SentinelStartGestures() }
  val ring = remember { Animatable(0f) }
  var tapJob by remember { mutableStateOf<Job?>(null) }
  val currentOnToggle by rememberUpdatedState(onToggle)
  val currentOnLock by rememberUpdatedState(onLock)
  val currentOnSecurityCentre by rememberUpdatedState(onSecurityCentre)

  fun act(action: SentinelStartAction) {
    when (action) {
      SentinelStartAction.OPEN_MENU -> currentOnToggle()
      SentinelStartAction.LOCK -> currentOnLock()
      SentinelStartAction.OPEN_SECURITY_CENTRE -> {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        currentOnSecurityCentre()
      }
      SentinelStartAction.NONE -> {}
    }
  }

  val description = stringResource(MR.strings.sx_start_description)
  Box(
    Modifier
      .fillMaxWidth()
      .height(72.dp)
      .sentinelGlow(ButtonShape, enabled = !open)
      .clip(ButtonShape)
      .background(palette.goldFill)
      .drawWithContent {
        drawContent()
        if (ring.value > 0f) drawHoldRing(ring.value, palette.ringFilled, palette.ringEmpty, 18.dp.toPx(), 36.dp.toPx(), 3.dp.toPx())
      }
      .semantics(mergeDescendants = true) {
        contentDescription = description
        role = Role.Button
        onClick { act(SentinelStartAction.OPEN_MENU); true }
      }
      .pointerInput(Unit) {
        awaitEachGesture {
          val down = awaitFirstDown()
          tapJob?.cancel()
          val t0 = down.uptimeMillis
          act(gestures.down(t0))
          if (!gestures.holding) return@awaitEachGesture
          val holdJob = scope.launch {
            launch { ring.animateTo(1f, tween(gestures.holdMs.toInt(), easing = LinearEasing)) }
            delay(gestures.holdMs)
            act(gestures.tick(t0 + gestures.holdMs))
          }
          val up = waitForUpOrCancellation()
          holdJob.cancel()
          if (up == null) {
            gestures.cancel()
          } else {
            up.consume()
            act(gestures.up(up.uptimeMillis))
          }
          // The ring runs back
          scope.launch { ring.animateTo(0f, tween(300, easing = FastOutSlowInEasing)) }
          if (up != null && gestures.tapPending) {
            val upAt = up.uptimeMillis
            tapJob = scope.launch {
              delay(gestures.doubleTapMs + 1)
              act(gestures.tick(upAt + gestures.doubleTapMs + 1))
            }
          }
        }
      },
    contentAlignment = Alignment.Center
  ) {
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Crossfade(open, animationSpec = tween(MENU_MS), label = "startIcon") { isOpen ->
        SentinelIconView(if (isOpen) SentinelIcons.Close else SentinelIcons.Menu, 20.dp, palette.onGold)
      }
      Text(
        stringResource(if (open) MR.strings.sx_start_close else MR.strings.sx_menu_start),
        style = sentinelTextStyle(18f, palette.onGold, FontWeight.SemiBold),
        maxLines = 1
      )
    }
    SentinelHandle(palette.handleOnGold)
  }
}

/**
 * The hold ring: a [width] frame along the edge of the button, filled in [filled] clockwise
 * from the top centre over the share [progress] of the full turn, the rest in [empty].
 */
private fun DrawScope.drawHoldRing(progress: Float, filled: Color, empty: Color, topRadius: Float, bottomRadius: Float, width: Float) {
  // A sweep gradient starts at 3 o'clock; the top centre is at 0.75 of the turn
  val start = 0.75f
  val end = start + progress.coerceIn(0f, 1f)
  val stops = if (end <= 1f) {
    arrayOf(0f to empty, start to empty, start to filled, end to filled, end to empty, 1f to empty)
  } else {
    val wrap = end - 1f
    arrayOf(0f to filled, wrap to filled, wrap to empty, start to empty, start to filled, 1f to filled)
  }
  val inset = width / 2
  val top = androidx.compose.ui.geometry.CornerRadius(topRadius - inset)
  val bottom = androidx.compose.ui.geometry.CornerRadius(bottomRadius - inset)
  val path = Path().apply {
    addRoundRect(RoundRect(inset, inset, size.width - inset, size.height - inset, top, top, bottom, bottom))
  }
  drawPath(path, Brush.sweepGradient(*stops, center = Offset(size.width / 2, size.height / 2)), style = Stroke(width))
}

/**
 * The one menu of the Start button: the profile, then six tiles in 3 x 2 (Einmal-Link, Scannen
 * oder einfügen, Meine Adresse, Archiv, Listen, Einstellungen), with the existing actions.
 */
@Composable
private fun SentinelStartMenu(close: () -> Unit) {
  val palette = sentinelPalette()
  val user = remember { chatModel.currentUser }.value
  val stopped = chatModel.chatRunning.value == false
  Column(
    Modifier
      .fillMaxWidth()
      .clip(MenuShape)
      .background(palette.sheet)
      .border(1.dp, palette.cardBorder, MenuShape)
      .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    if (user != null) {
      Column(
        Modifier
          .clip(RoundedCornerShape(16.dp))
          .clickable(enabled = !stopped, role = Role.Button) {
            ModalManager.start.showCustomModal { closeModal -> UserProfileView(chatModel, closeModal) }
          }
          .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Box(Modifier.border(2.dp, palette.goldFill, androidx.compose.foundation.shape.CircleShape)) {
          SentinelDisc(icon = null, initials = sentinelInitials(user.displayName), image = user.image, size = 56f)
        }
        Text(user.displayName, style = sentinelTextStyle(17f, palette.text, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(MR.strings.sx_start_profile), style = sentinelTextStyle(13f, palette.secondary, align = TextAlign.Center))
      }
      Spacer(Modifier.height(16.dp))
    }
    val tiles = listOf(
      Triple(SentinelIcons.Link, stringResource(MR.strings.sx_start_one_time_link)) { showNewContactView(NewChatOption.INVITE) },
      Triple(SentinelIcons.Scan, stringResource(MR.strings.sx_start_scan_or_paste)) { showNewContactView(NewChatOption.CONNECT) },
      Triple(SentinelIcons.Person, stringResource(MR.strings.sx_start_my_address)) { showAddressView(chatModel) },
      Triple(SentinelIcons.Archive, stringResource(MR.strings.sx_start_archive)) { showArchivedContactsView(chatModel) },
      Triple(SentinelIcons.Lists, stringResource(MR.strings.sx_start_lists)) { showListsView() },
      Triple(SentinelIcons.Settings, stringResource(MR.strings.sx_start_settings)) {
        ModalManager.start.showModalCloseable(cardScreen = true) { closeModal -> SettingsView(chatModel, AppLock::setPerformLA, closeModal) }
      },
    )
    for (row in tiles.chunked(3)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((icon, label, action) in row) {
          // Settings stay open while the chat is stopped, as upstream
          val enabled = !stopped || icon == SentinelIcons.Settings
          SentinelMenuTile(Modifier.weight(1f), icon, label, enabled, action)
        }
      }
      if (row !== tiles.chunked(3).last()) Spacer(Modifier.height(10.dp))
    }
  }
}

@Composable
private fun SentinelMenuTile(modifier: Modifier, icon: SentinelIcon, label: String, enabled: Boolean, onClick: () -> Unit) {
  val palette = sentinelPalette()
  val shape = RoundedCornerShape(20.dp)
  Column(
    modifier
      .height(112.dp)
      .clip(shape)
      .background(palette.surface)
      .border(1.dp, palette.tileBorder, shape)
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
      .padding(top = 16.dp, start = 4.dp, end = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(9.dp)
  ) {
    SentinelDisc(icon = icon, initials = null, size = 44f)
    Text(label, style = sentinelTextStyle(14f, palette.tileText, FontWeight.Medium, lineHeight = 1.3f, align = TextAlign.Center), maxLines = 2)
  }
}
