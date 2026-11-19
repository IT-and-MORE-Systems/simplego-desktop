package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import chat.simplex.common.model.*
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.ModalManager
import chat.simplex.common.platform.isAppVisibleAndFocused
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private val SideLeftShape = RoundedCornerShape(topStart = 18.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 36.dp)
private val SideRightShape = RoundedCornerShape(topStart = 10.dp, topEnd = 18.dp, bottomEnd = 36.dp, bottomStart = 10.dp)
private val CentreShape = RoundedCornerShape(10.dp)

/**
 * SENTINEL X: the three-part dock of the approved design (M2, variant B): "Kontakt", "Start"
 * and "Sicher" in one row, widths 1 : 1.6 : 1, 6 dp apart, 72 dp high. The outer corners follow
 * the phone (18 dp top, 36 dp bottom), the inner corners are 10 dp. Start has the gold gradient,
 * the slow glow and the handle bar, and three gestures ([SentinelStartGestures]).
 */
@Composable
fun SentinelDock(
  shield: SentinelShieldState,
  onContact: () -> Unit,
  onMenu: () -> Unit,
  onLock: () -> Unit,
  onSecurityCentre: () -> Unit,
  onShield: () -> Unit,
) {
  Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    SideSegment(
      Modifier.weight(1f), SideLeftShape, SentinelIcons.Scan, sentinelPalette().gold,
      stringResource(MR.strings.sx_dock_contact), stringResource(MR.strings.sx_dock_contact_description), onContact
    )
    StartSegment(Modifier.weight(1.6f), onMenu, onLock, onSecurityCentre)
    ShieldSegment(Modifier.weight(1f), shield, onShield)
  }
}

@Composable
private fun SideSegment(
  modifier: Modifier,
  shape: RoundedCornerShape,
  icon: SentinelIcon,
  iconColor: Color,
  label: String,
  description: String,
  onClick: () -> Unit,
  labelColor: Color = sentinelPalette().sideText,
  contentAlpha: Float = 1f,
  iconBackground: (@Composable BoxScope.() -> Unit)? = null,
) {
  val palette = sentinelPalette()
  Box(
    modifier
      .fillMaxHeight()
      .clip(shape)
      .background(palette.surface)
      .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
      .semantics(mergeDescendants = true) { contentDescription = description }
      .padding(bottom = 8.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(Modifier.alpha(contentAlpha), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Box(contentAlignment = Alignment.Center) {
        iconBackground?.invoke(this)
        SentinelIconView(icon, 22.dp, iconColor)
      }
      Text(label, style = sentinelTextStyle(12f, labelColor, FontWeight.Medium, align = TextAlign.Center), maxLines = 1)
    }
  }
}

/**
 * "Sicher": gold and glowing while the chat runs and the servers are connected, dimmed while
 * connecting, and in the warning colour with an exclamation mark without a connection.
 */
@Composable
private fun ShieldSegment(modifier: Modifier, shield: SentinelShieldState, onClick: () -> Unit) {
  val palette = sentinelPalette()
  val stateText = stringResource(sentinelShieldTitle(shield))
  when (shield) {
    SentinelShieldState.CONNECTED -> SideSegment(
      modifier, SideRightShape, SentinelIcons.ShieldCheck, palette.gold,
      stringResource(MR.strings.sx_dock_shield), stringResource(MR.strings.sx_dock_shield_description, stateText), onClick,
      iconBackground = { ShieldGlow(palette.gold) }
    )
    SentinelShieldState.CONNECTING -> SideSegment(
      modifier, SideRightShape, SentinelIcons.Shield, palette.gold,
      stringResource(MR.strings.sx_dock_shield_connecting), stringResource(MR.strings.sx_dock_shield_description, stateText), onClick,
      contentAlpha = 0.45f
    )
    SentinelShieldState.NO_CONNECTION -> SideSegment(
      modifier, SideRightShape, SentinelIcons.ShieldAlert, palette.warning,
      stringResource(MR.strings.sx_dock_shield_offline), stringResource(MR.strings.sx_dock_shield_description, stateText), onClick,
      labelColor = palette.warning
    )
  }
}

/** A soft gold glow behind the shield that breathes like the live dot of the security centre (2.4 s). */
@Composable
private fun ShieldGlow(color: Color) {
  val transition = rememberInfiniteTransition("shieldGlow")
  val a by transition.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), "breathe")
  Box(
    Modifier.size(22.dp).drawBehind {
      val r = size.minDimension / 2
      drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.35f * a), Color.Transparent), center, r * 1.6f), r * 1.6f)
    }
  )
}

@Composable
private fun StartSegment(modifier: Modifier, onMenu: () -> Unit, onLock: () -> Unit, onSecurityCentre: () -> Unit) {
  val palette = sentinelPalette()
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  val gestures = remember { SentinelStartGestures() }
  val ring = remember { Animatable(0f) }
  var tapJob by remember { mutableStateOf<Job?>(null) }
  val currentOnMenu by rememberUpdatedState(onMenu)
  val currentOnLock by rememberUpdatedState(onLock)
  val currentOnSecurityCentre by rememberUpdatedState(onSecurityCentre)

  fun act(action: SentinelStartAction) {
    when (action) {
      SentinelStartAction.OPEN_MENU -> currentOnMenu()
      SentinelStartAction.LOCK -> currentOnLock()
      SentinelStartAction.OPEN_SECURITY_CENTRE -> {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        currentOnSecurityCentre()
      }
      SentinelStartAction.NONE -> {}
    }
  }

  val description = stringResource(MR.strings.sx_dock_start_description)
  Box(
    modifier
      // The glow lies under both side segments, so that it stays symmetric
      .zIndex(-1f)
      .fillMaxHeight()
      .sentinelGlow(CentreShape)
      .clip(CentreShape)
      .sentinelGoldBackground()
      .drawWithContent {
        drawContent()
        if (ring.value > 0f) drawHoldRing(ring.value, palette.ringFilled, palette.ringEmpty, 10.dp.toPx(), 3.dp.toPx())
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
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      SentinelIconView(SentinelIcons.Menu, 20.dp, palette.onGold)
      Text(stringResource(MR.strings.sx_menu_start), style = sentinelTextStyle(18f, palette.onGold, FontWeight.SemiBold), maxLines = 1)
    }
    SentinelHandle(palette.handleOnGold)
  }
}

/**
 * The hold ring of the design: a [width] frame along the edge of the segment, filled in
 * [filled] clockwise from the top centre over the share [progress] of the full turn, the rest in
 * [empty] (the CSS conic gradient "from 0deg" of the design).
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHoldRing(progress: Float, filled: Color, empty: Color, radius: Float, width: Float) {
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
  drawRoundRect(
    brush = Brush.sweepGradient(*stops, center = Offset(size.width / 2, size.height / 2)),
    topLeft = Offset(inset, inset),
    size = androidx.compose.ui.geometry.Size(size.width - width, size.height - width),
    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius - inset),
    style = Stroke(width)
  )
}

/**
 * The dock of the chat list: "Kontakt" opens the existing new contact screen with scanning and
 * pasting (and the tab for a one-time link), Start opens the menu ([menuState]), locks or opens
 * the security centre, and "Sicher" opens the security centre.
 */
@Composable
fun SentinelChatListDock(menuState: kotlinx.coroutines.flow.MutableStateFlow<chat.simplex.common.views.helpers.AnimatedViewState>) {
  val shield = rememberSentinelShieldState()
  SentinelDock(
    shield = shield,
    onContact = { showNewContactView(chat.simplex.common.views.newchat.NewChatOption.CONNECT) },
    onMenu = { menuState.value = chat.simplex.common.views.helpers.AnimatedViewState.VISIBLE },
    onLock = { SentinelLock.lockNow() },
    onSecurityCentre = ::showServersStatus,
    onShield = ::showServersStatus,
  )
}

// The server status of the upstream indicator, until the security centre exists
private fun showServersStatus() {
  ModalManager.start.showModalCloseable {
    ServersSummaryView(chatModel.currentRemoteHost.value, remember { mutableStateOf(null) })
  }
}

/** The headline of a shield state, as in the security centre. */
fun sentinelShieldTitle(state: SentinelShieldState) = when (state) {
  SentinelShieldState.CONNECTED -> MR.strings.sx_security_connected
  SentinelShieldState.CONNECTING -> MR.strings.sx_security_connecting
  SentinelShieldState.NO_CONNECTION -> MR.strings.sx_security_no_connection
}

/**
 * The shield state from the same data as the upstream subscription indicator, read every
 * second while the chat list is in front, as upstream; no reads while a chat or another screen
 * covers it, or while the app is in the background.
 */
@Composable
fun rememberSentinelShieldState(): SentinelShieldState {
  var subs by remember { mutableStateOf(SMPServerSubs.newSMPServerSubs) }
  var hasSess by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    while (isActive) {
      if (chatModel.currentUser.value != null && chatModel.controller.hasChatCtrl() && chatModel.chatRunning.value == true &&
        chatModel.chatId.value == null && !ModalManager.start.hasModalsOpen() && !ModalManager.fullscreen.hasModalsOpen() && isAppVisibleAndFocused()
      ) {
        try {
          val r = chatModel.controller.getAgentSubsTotal(chatModel.remoteHostId())
          if (r != null) {
            subs = r.first
            hasSess = r.second
          }
        } catch (e: Exception) {
          Log.e(TAG, "rememberSentinelShieldState: ${e.javaClass.simpleName}")
        }
      }
      delay(1.seconds)
    }
  }
  return sentinelShieldState(chatModel.chatRunning.value, SentinelServerCheck.failed.value, chatModel.networkInfo.value.online, subs, hasSess)
}
