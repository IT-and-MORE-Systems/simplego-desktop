package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import boofcv.alg.fiducial.qrcode.QrCode
import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.desktop.SupportState
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.*
import chat.simplex.common.views.usersettings.SettingsView
import chat.simplex.common.views.usersettings.UserProfileView
import chat.simplex.common.AppLock
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The boards over the conversation pane (design: "Boards over the conversation"): the menu and the
 * security centre slide up from below with the stage spring; search, "Link einfügen" and the
 * one-time link open as a circle from the GO button (1700 dp, 620 ms, cubic-bezier(.65, 0, .15, 1))
 * and close back into it (420 ms, cubic-bezier(.4, 0, .6, 1)).
 */
@Composable
internal fun BoxScope.MainBoards(state: MainState, sidebarWidth: Float) {
  BoxWithConstraints(Modifier.matchParentSize()) {
    val h = maxHeight.value
    val density = LocalDensity.current
    val board = state.board
    val reveal = board == MainBoard.SEARCH || board == MainBoard.PASTE || board == MainBoard.LINK
    val sec = board == MainBoard.SECURITY
    val menuTarget = when {
      board == MainBoard.NONE && state.menu -> 0f
      reveal && state.menu -> 0f
      sec && state.menu -> -h
      else -> h
    }
    val menuY by animateFloatAsState(menuTarget, SimpleGo.stage(), label = "menuY")
    val secY by animateFloatAsState(if (sec) 0f else h, SimpleGo.stage(), label = "secY")
    if (menuY < h && menuY > -h) {
      Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { menuY.dp.roundToPx() }) }) {
        MenuBoard(state, shown = board == MainBoard.NONE && state.menu)
      }
    }
    if (secY < h) {
      Box(Modifier.fillMaxSize().offset { IntOffset(0, with(density) { secY.dp.roundToPx() }) }) {
        SecurityBoard(shown = sec)
      }
    }
    // The reveals open from the GO button, which sits left of the pane in the sidebar dock
    val origin = Offset(sidebarWidth / 2 - sidebarWidth, h - MainLayout.DOCK_HEIGHT / 2)
    RevealBoard(board == MainBoard.SEARCH, origin) { SearchBoard(state, it) }
    RevealBoard(board == MainBoard.PASTE, origin) { PasteBoard(state, it) }
    RevealBoard(board == MainBoard.LINK, origin) { LinkBoard(state, it) }
  }
}

// The menu

@Composable
private fun MenuBoard(state: MainState, shown: Boolean) {
  val user = remember { chatModel.currentUser }.value
  val stopped = chatModel.chatRunning.value == false
  Box(Modifier.fillMaxSize().background(SimpleGo.Background).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}, contentAlignment = Alignment.Center) {
    Column(Modifier.width(460.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
      if (user != null) {
        Column(
          Modifier
            .align(Alignment.CenterHorizontally)
            .mainRise(shown, 60)
            .clickable(enabled = !stopped, role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null) {
              ModalManager.start.showCustomModal { close -> UserProfileView(chatModel, close) }
            },
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          ProfileAvatar(user)
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(user.displayName, style = sentinelTextStyle(26f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 32f / 26f, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(stringResource(MR.strings.sx_start_profile), style = sentinelTextStyle(14f, SimpleGo.Gold, FontWeight.SemiBold))
              SentinelIconView(SentinelIcons.ChevronRight, 14.dp, SimpleGo.Gold)
            }
          }
        }
      }
      // The phone's symmetric entry order: top middle first, then both outer; then the bottom row
      val delays = listOf(180, 100, 180, 340, 260, 340)
      val tiles = listOf(
        Triple(SentinelIcons.Link, stringResource(MR.strings.sx_start_one_time_link)) { state.board = MainBoard.LINK },
        Triple(MainIcons.Clipboard, stringResource(MRdesktopMain.strings.sg_main_go_paste)) { state.board = MainBoard.PASTE },
        Triple(SentinelIcons.Person, stringResource(MR.strings.sx_start_address)) { state.menu = false; showAddressView(chatModel) },
        Triple(SentinelIcons.Archive, stringResource(MR.strings.sx_start_archive)) { state.menu = false; showArchivedContactsView(chatModel) },
        Triple(SentinelIcons.Lists, stringResource(MR.strings.sx_start_lists)) { state.menu = false; showListsView() },
        Triple(SentinelIcons.Settings, stringResource(MR.strings.sx_start_settings)) {
          state.menu = false
          // the desktop settings list, as the upstream user picker opens it
          ModalManager.start.showModalCloseable(cardScreen = true) { close -> SettingsView(chatModel, AppLock::setPerformLA, close) }
        },
      )
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in 0 until 2) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (col in 0 until 3) {
              val i = row * 3 + col
              val (icon, label, action) = tiles[i]
              val enabled = !stopped || icon == SentinelIcons.Settings
              MenuTile(Modifier.weight(1f).mainRise(shown, delays[i]), icon, label, enabled, action)
            }
          }
        }
      }
      val hint by animateFloatAsState(if (shown) 1f else 0f, if (shown) tween(300, delayMillis = 300) else tween(120), label = "hint")
      Text(
        stringResource(MRdesktopMain.strings.sg_main_menu_hint),
        Modifier.fillMaxWidth().graphicsLayer { alpha = hint },
        style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 1.5f, align = TextAlign.Center)
      )
    }
  }
}

@Composable
private fun ProfileAvatar(user: User) {
  val density = LocalDensity.current
  Box(
    Modifier.size(88.dp).simpleGoGlow(30.dp, SimpleGo.Gold.copy(alpha = 0.3f)).simpleGoDisc().border(3.dp, SimpleGo.Gold, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    val image = user.image
    if (image != null) {
      ProfileImage(size = 82.dp, image = image)
    } else {
      Text(
        sentinelInitials(user.displayName),
        style = TextStyle(
          fontFamily = SpaceGrotesk, fontSize = 36.sp, fontWeight = FontWeight.SemiBold, color = SimpleGo.GoldLight,
          shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.7f), Offset.Zero, with(density) { 14.dp.toPx() })
        )
      )
    }
  }
}

@Composable
private fun MenuTile(modifier: Modifier, icon: SentinelIcon, label: String, enabled: Boolean, onClick: () -> Unit) {
  val shape = RoundedCornerShape(22.dp)
  Column(
    modifier
      .height(124.dp)
      .clip(shape)
      .background(SimpleGo.Surface)
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
      .padding(horizontal = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
  ) {
    Leuchtring(icon, 52.dp, iconSize = 22.dp)
    Text(label, style = sentinelTextStyle(14f, MainColors.TileText, FontWeight.Medium, lineHeight = 18f / 14f, align = TextAlign.Center), maxLines = 2)
  }
}

// The security centre

@Composable
private fun SecurityBoard(shown: Boolean) {
  LaunchedEffect(shown) { if (shown) DesktopSecurity.opened() }
  val tiles = DesktopSecurity.tiles()
  val testing = DesktopSecurity.test.testing
  Box(Modifier.fillMaxSize().background(SimpleGo.Background).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}, contentAlignment = Alignment.Center) {
    Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
      Text(stringResource(MR.strings.sx_security_title), Modifier.fillMaxWidth().mainRise(shown, 80), style = TitleStyle)
      RouteCard(Modifier.mainRise(shown, 130), shown)
      Column(Modifier.mainRise(shown, 180), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          StatusTile(Modifier.weight(1f), stringResource(MRdesktopMain.strings.sg_conn_tor), torText(tiles.tor), torColor(tiles.tor))
          StatusTile(Modifier.weight(1f), stringResource(MRdesktopMain.strings.sg_main_sec_server), serverText(tiles), if (tiles.server == ServerTile.NONE || (tiles.server == ServerTile.COUNT && tiles.reachable < tiles.total)) SimpleGo.Warning else SimpleGo.Text)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          StatusTile(Modifier.weight(1f), stringResource(MRdesktopMain.strings.sg_conn_net_mode), modeText(tiles.mode), if (tiles.mode == ModeTile.NOT_AS_INTENDED) SimpleGo.Warning else SimpleGo.Text)
          StatusTile(Modifier.weight(1f), stringResource(MRdesktopMain.strings.sg_main_sec_support), supportText(tiles.support), SimpleGo.Text)
        }
      }
      Box(
        Modifier
          .mainRise(shown, 230)
          .fillMaxWidth()
          .height(52.dp)
          .clip(RoundedCornerShape(14.dp))
          .border(2.dp, SimpleGo.RouteLine, RoundedCornerShape(14.dp))
          .clickable(enabled = !testing, role = Role.Button) { DesktopSecurity.run() },
        contentAlignment = Alignment.Center
      ) {
        Text(
          stringResource(if (testing) MR.strings.sx_security_testing else MRdesktopMain.strings.sg_conn_test),
          style = sentinelTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold)
        )
      }
    }
  }
}

@Composable
private fun torText(t: TorTile): String = when (t) {
  TorTile.CHECKING -> stringResource(MR.strings.sx_security_checking)
  TorTile.NOT_CHECKED -> stringResource(MRdesktopMain.strings.sg_conn_not_checked)
  TorTile.CONNECTED -> stringResource(MR.strings.sx_settings_tor_connected)
  TorTile.NO_CONNECTION -> stringResource(MR.strings.sx_settings_tor_no_connection)
  TorTile.NOT_USED -> stringResource(MRdesktopMain.strings.sg_main_sec_tor_unused)
}

private fun torColor(t: TorTile): Color = when (t) {
  TorTile.CONNECTED -> SimpleGo.Gold
  TorTile.NO_CONNECTION -> SimpleGo.Warning
  else -> SimpleGo.Text
}

@Composable
private fun serverText(t: SecurityTiles): String = when (t.server) {
  ServerTile.CHECKING -> stringResource(MR.strings.sx_security_checking)
  ServerTile.NOT_CHECKED -> stringResource(MRdesktopMain.strings.sg_conn_not_checked)
  ServerTile.COUNT -> stringResource(MR.strings.sx_security_servers_count, t.reachable, t.total)
  ServerTile.NONE -> stringResource(MR.strings.sx_security_servers_none)
}

@Composable
private fun modeText(m: ModeTile): String = when (m) {
  ModeTile.TOR_ONLY -> stringResource(MR.strings.sx_settings_tor_only)
  ModeTile.TOR_CHANGEABLE -> stringResource(MRdesktopMain.strings.sg_act_mOpt)
  ModeTile.DIRECT -> stringResource(MRdesktopMain.strings.sg_act_mDir)
  ModeTile.NOT_AS_INTENDED -> stringResource(MR.strings.sx_security_not_as_intended)
  ModeTile.UNKNOWN -> stringResource(MRdesktopMain.strings.sg_conn_not_checked)
}

@Composable
private fun supportText(s: SupportState?): String = when (s) {
  SupportState.CONNECTED -> stringResource(MRdesktopMain.strings.sg_conn_support_connected)
  SupportState.PENDING -> stringResource(MRdesktopMain.strings.sg_conn_support_pending)
  SupportState.NOT_SENT -> stringResource(MRdesktopMain.strings.sg_conn_support_not_sent)
  null -> stringResource(MRdesktopMain.strings.sg_conn_not_checked)
}

@Composable
private fun StatusTile(modifier: Modifier, label: String, value: String, color: Color) {
  Column(modifier.clip(RoundedCornerShape(14.dp)).background(SimpleGo.Surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(label, style = sentinelTextStyle(12f, SimpleGo.Secondary))
    Text(value, style = sentinelTextStyle(16f, color, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** The route Laptop, Tor, Ihr Server: the line, the glint that runs once, the three nodes that pulse once. */
@Composable
private fun RouteCard(modifier: Modifier, shown: Boolean) {
  val glint = remember { Animatable(0f) }
  val pulse = remember { Animatable(0f) }
  val pulseMid = remember { Animatable(0f) }
  LaunchedEffect(shown) {
    if (!shown) {
      glint.snapTo(0f); pulse.snapTo(0f); pulseMid.snapTo(0f)
      return@LaunchedEffect
    }
    launch { delay(700); glint.animateTo(1f, tween(1400, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))) }
    launch { delay(700); pulse.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    launch { delay(1000); pulseMid.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
  }
  val shape = RoundedCornerShape(22.dp)
  Box(
    modifier
      .fillMaxWidth()
      .height(150.dp)
      .clip(shape)
      .drawBehind {
        drawRect(Brush.radialGradient(0f to Color(0xFF1D190E), 0.6f to Color(0xFF111113), 1f to Color(0xFF111113), center = Offset(size.width / 2, 0f), radius = size.width * 0.75f))
      }
      .border(2.dp, SimpleGo.DiscTop, shape)
  ) {
    Box(Modifier.padding(start = 46.dp, end = 46.dp).offset(y = 62.dp).fillMaxWidth().height(2.dp).background(SimpleGo.RouteLine))
    // the glint: scaleX 0 to 1, in at 30 %, out at the end
    val g = glint.value
    if (g > 0f && g < 1f) {
      Box(
        Modifier.padding(start = 46.dp, end = 46.dp).offset(y = 56.dp).fillMaxWidth().height(14.dp)
          .graphicsLayer { scaleX = g; alpha = if (g < 0.3f) g / 0.3f else 1f - (g - 0.3f) / 0.7f }
          .clip(RoundedCornerShape(7.dp))
          .background(Brush.horizontalGradient(listOf(SimpleGo.Glint.copy(alpha = 0f), SimpleGo.Glint, SimpleGo.Glint.copy(alpha = 0f))))
      )
    }
    Row(
      Modifier.padding(horizontal = 24.dp).offset(y = 40.dp).fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Leuchtring(MainIcons.Laptop, 46.dp, iconSize = 20.dp)
      Node(pulse.value)
      Node(pulseMid.value)
      Node(pulse.value)
      Leuchtring(MainIcons.Server, 46.dp, iconSize = 20.dp)
    }
    Row(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(stringResource(MRdesktopMain.strings.sg_main_route_laptop), style = sentinelTextStyle(12f, SimpleGo.Secondary))
      Text(stringResource(MRdesktopMain.strings.sg_conn_tor), style = sentinelTextStyle(12f, SimpleGo.Secondary))
      Text(stringResource(MR.strings.sx_security_route_server), style = sentinelTextStyle(12f, SimpleGo.Secondary))
    }
  }
}

/** A gold node; [p] runs the design's pulse once: scale 1, 1.25, 1 and opacity 1, .55, 1. */
@Composable
private fun Node(p: Float) {
  val k = if (p <= 0f || p >= 1f) 0f else if (p < 0.5f) p * 2 else (1f - p) * 2
  Box(
    Modifier
      .size(16.dp)
      .graphicsLayer { scaleX = 1f + 0.25f * k; scaleY = 1f + 0.25f * k; alpha = 1f - 0.45f * k }
      .drawBehind { drawCircle(Brush.radialGradient(listOf(SimpleGo.GoldLight, Color(0xFFC9A232)), center = Offset(size.width * 0.35f, size.height * 0.35f), radius = size.width * 0.75f)) }
  )
}

// The circle reveal

@Composable
private fun BoxScope.RevealBoard(open: Boolean, origin: Offset, content: @Composable (shown: Boolean) -> Unit) {
  val p = remember { Animatable(0f) }
  LaunchedEffect(open) {
    if (open) p.animateTo(1f, tween(620, easing = CubicBezierEasing(0.65f, 0f, 0.15f, 1f)))
    else p.animateTo(0f, tween(420, easing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)))
  }
  if (p.value <= 0f && !open) return
  val density = LocalDensity.current
  Box(
    Modifier
      .matchParentSize()
      .graphicsLayer {
        clip = true
        shape = RevealShape(with(density) { Offset(origin.x.dp.toPx(), origin.y.dp.toPx()) }, with(density) { 1700.dp.toPx() } * p.value)
      }
      .background(SimpleGo.Background)
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
  ) {
    content(open)
  }
}

private class RevealShape(private val centre: Offset, private val radius: Float) : Shape {
  override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline =
    Outline.Generic(Path().apply { addOval(Rect(centre, radius)) })
}

// Search

@Composable
private fun SearchBoard(state: MainState, shown: Boolean) {
  val scope = rememberCoroutineScope()
  var query by remember { mutableStateOf("") }
  val focus = remember { FocusRequester() }
  LaunchedEffect(shown) {
    if (shown) {
      delay(620)
      try { focus.requestFocus() } catch (e: Exception) { /* not attached yet */ }
    }
  }
  val noLink = remember { mutableStateOf(false) }
  val noLinkChats = remember { mutableStateOf<Set<String>>(emptySet()) }
  val q = query.trim()
  val results = filteredChats(noLink, noLinkChats, q, chatModel.chats.value.toList(), null)
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.width(560.dp).fillMaxHeight().padding(top = 96.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
      Text(stringResource(MR.strings.sx_search_title), Modifier.fillMaxWidth().mainRise(shown, 80), style = TitleStyle)
      Row(
        Modifier
          .mainRise(shown, 120)
          .fillMaxWidth()
          .height(52.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(SimpleGo.Surface)
          .border(2.dp, SimpleGo.RouteLine, RoundedCornerShape(14.dp))
          .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        SentinelIconView(SentinelIcons.Search, 20.dp, SimpleGo.Gold)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
          val style = sentinelTextStyle(16f, SimpleGo.Text)
          if (query.isEmpty()) Text(stringResource(MR.strings.sx_search_placeholder), style = style.copy(color = SimpleGo.Secondary), maxLines = 1)
          BasicTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, textStyle = style, cursorBrush = SolidColor(SimpleGo.Gold))
        }
      }
      Text(
        stringResource(if (q.isEmpty()) MR.strings.sx_search_all else if (results.isNotEmpty()) MR.strings.sx_search_hits else MR.strings.sx_search_none),
        Modifier.mainRise(shown, 170),
        style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, letterSpacing = 0.4.sp)
      )
      LazyColumn(Modifier.weight(1f).fillMaxWidth().mainRise(shown, 210)) {
        items(results, key = { it.remoteHostId to it.id }) { chat ->
          Row(
            Modifier
              .fillMaxWidth()
              .height(64.dp)
              .clickable { scope.launch { openSidebarChat(state, chat) } }
              .drawBehind { drawRect(SimpleGo.Hairline, Offset(0f, size.height - 1.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
          ) {
            SidebarDisc(chat, 42f)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(sidebarName(chat), style = sentinelTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
              val preview = sidebarPreview(chat)
              if (preview.isNotEmpty()) Text(preview, style = sentinelTextStyle(14f, SimpleGo.Secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}

// Paste a link

@Composable
private fun PasteBoard(state: MainState, shown: Boolean) {
  val clipboard = LocalClipboardManager.current
  var link by remember { mutableStateOf("") }
  val focus = remember { FocusRequester() }
  val pasted = stringResource(MRdesktopMain.strings.sg_main_toast_pasted)
  val invalid = stringResource(MR.strings.sx_scan_paste_invalid)
  val connecting = stringResource(MRdesktopMain.strings.sg_main_toast_connecting)
  LaunchedEffect(shown) {
    if (shown) {
      delay(620)
      try { focus.requestFocus() } catch (e: Exception) { /* not attached yet */ }
    }
  }
  val hasLink = link.isNotBlank()
  fun connect() {
    val target = strConnectTarget(link.trim())
    if (target !is ConnectTarget.Link) {
      state.toast.show(invalid)
      return
    }
    state.board = MainBoard.NONE
    state.toast.show(connecting)
    withBGApi { planAndConnect(chatModel.remoteHostId(), target.text, close = null) }
  }
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(Modifier.width(520.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
      Text(stringResource(MRdesktopMain.strings.sg_main_go_paste), Modifier.fillMaxWidth().mainRise(shown, 80), style = TitleStyle)
      Text(stringResource(MRdesktopMain.strings.sg_main_paste_text), Modifier.mainRise(shown, 120), style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f, align = TextAlign.Center))
      Row(
        Modifier
          .mainRise(shown, 160)
          .fillMaxWidth()
          .height(56.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(SimpleGo.Surface)
          .border(2.dp, SimpleGo.RouteLine, RoundedCornerShape(14.dp))
          .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        SentinelIconView(SentinelIcons.Link, 20.dp, SimpleGo.Gold)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
          val style = sentinelTextStyle(15f, SimpleGo.Text, family = SpaceGrotesk)
          if (link.isEmpty()) Text("simplex:/invitation#…", style = style.copy(color = SimpleGo.Secondary), maxLines = 1)
          BasicTextField(link, { link = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, textStyle = style, cursorBrush = SolidColor(SimpleGo.Gold))
        }
      }
      Row(
        Modifier
          .mainRise(shown, 200)
          .height(48.dp)
          .clip(RoundedCornerShape(24.dp))
          .background(SimpleGo.Surface)
          .clickable(role = Role.Button) {
            val text = clipboard.getText()?.text?.trim().orEmpty()
            when (val target = strConnectTarget(text)) {
              is ConnectTarget.Link -> {
                link = target.text
                state.toast.show(pasted)
              }
              else -> state.toast.show(invalid)
            }
          }
          .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        MainIcon(MainIcons.Clipboard, 18.dp, SimpleGo.Gold)
        Text(stringResource(MRdesktopMain.strings.sg_main_paste_clipboard), style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.Medium), maxLines = 1)
      }
      val bg by animateColorAsState(if (hasLink) SimpleGo.Gold else SimpleGo.DiscTop, tween(200), label = "connectBg")
      val fg by animateColorAsState(if (hasLink) SimpleGo.OnGold else SimpleGo.Gold.copy(alpha = 0.45f), tween(200), label = "connectFg")
      Box(
        Modifier
          .mainRise(shown, 240)
          .width(320.dp)
          .height(52.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(bg)
          .clickable(enabled = hasLink, role = Role.Button) { connect() },
        contentAlignment = Alignment.Center
      ) {
        Text(stringResource(MRdesktopMain.strings.sg_main_paste_connect), style = sentinelTextStyle(16f, fg, FontWeight.SemiBold))
      }
    }
  }
}

// One-time link

@Composable
private fun LinkBoard(state: MainState, shown: Boolean) {
  val clipboard = LocalClipboardManager.current
  val rhId = chatModel.remoteHostId()
  var created by remember { mutableStateOf<Pair<CreatedConnLink, PendingContactConnection>?>(null) }
  var used by remember { mutableStateOf(false) }
  val copiedText = stringResource(MR.strings.sx_link_copied)
  LaunchedEffect(Unit) {
    val (r, alert) = chatModel.controller.apiAddContact(rhId, incognito = chatModel.controller.appPrefs.incognito.get())
    if (r != null) {
      chatModel.chatsContext.updateContactConnection(rhId, r.second)
      // as upstream: the shown invitation, so that the app knows when it is used
      chatModel.showingInvitation.value = ShowingInvitation(connId = r.second.id, connLink = r.first, connChatUsed = false, conn = r.second)
      created = r
    } else {
      alert?.invoke()
    }
  }
  // the board closes: an unused link may be kept or deleted, as upstream
  LaunchedEffect(shown) {
    if (!shown) {
      val conn = created?.second
      if (conn != null && !used && chatModel.showingInvitation.value?.connChatUsed != true) askKeepUnusedInvitation(rhId, conn)
      chatModel.showingInvitation.value = null
      created = null
    }
  }
  val link = created?.first?.simplexChatUri(short = true)
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(Modifier.width(520.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
      Text(stringResource(MR.strings.sx_link_title), Modifier.fillMaxWidth().mainRise(shown, 80), style = TitleStyle)
      Box(
        Modifier
          .mainRise(shown, 130)
          .size(248.dp)
          .drawBehind {
            val c = Offset(size.width / 2, size.height / 2 + 18.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(SimpleGo.Gold.copy(alpha = 0.18f), Color.Transparent), c, size.width * 0.75f), size.width * 0.75f, c)
          }
          .clip(RoundedCornerShape(24.dp))
          .background(SimpleGo.QrGround)
          .padding(18.dp),
        contentAlignment = Alignment.Center
      ) {
        if (link != null) {
          val qr = remember(link) {
            qrCodeBitmap(link, 1024, QrCode.ErrorLevel.H)
              .replaceColor(Color.Black.toArgb(), SimpleGo.Background.toArgb())
              .replaceColor(Color.White.toArgb(), SimpleGo.QrGround.toArgb())
          }
          Image(qr, stringResource(MR.strings.image_descr_qr_code), Modifier.fillMaxSize())
          Box(Modifier.size(56.dp).clip(CircleShape).background(SimpleGo.QrGround), contentAlignment = Alignment.Center) {
            SimpleGoMark(46.dp)
          }
        } else {
          CircularProgressIndicator(Modifier.size(28.dp), color = SimpleGo.Gold, strokeWidth = 2.5.dp)
        }
      }
      Column(Modifier.mainRise(shown, 180), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(link?.let { shortLink(it) } ?: " ", style = sentinelTextStyle(14f, SimpleGo.SecondaryStrong, family = SpaceGrotesk, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(MRdesktopMain.strings.sg_main_link_text), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f, align = TextAlign.Center))
      }
      Box(
        Modifier
          .mainRise(shown, 230)
          .width(320.dp)
          .height(52.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(SimpleGo.Gold)
          .clickable(enabled = link != null, role = Role.Button) {
            if (link != null) {
              clipboard.setText(AnnotatedString(link))
              used = true
              chatModel.markShowingInvitationUsed()
              state.toast.show(copiedText)
            }
          },
        contentAlignment = Alignment.Center
      ) {
        Text(stringResource(MRdesktopMain.strings.sg_main_link_copy), style = sentinelTextStyle(16f, SimpleGo.OnGold, FontWeight.SemiBold))
      }
    }
  }
}

/** The link as the design shows it: its start and an ellipsis. */
private fun shortLink(link: String): String = if (link.length <= 44) link else link.take(42) + "…"

// The toast

/** One toast at a time, at the top of the pane, for 2.6 s. */
internal class MainToastState {
  var text by mutableStateOf<String?>(null)
  var seq by mutableStateOf(0)

  fun show(text: String) {
    this.text = text
    seq++
  }
}

/** The design's `toastIn`: in from 90 dp above over 12 %, it stays until 82 %, out again; 2600 ms. */
@Composable
internal fun BoxScope.MainToast(state: MainToastState) {
  val p = remember { Animatable(0f) }
  LaunchedEffect(state.seq) {
    if (state.seq == 0) return@LaunchedEffect
    p.snapTo(0f)
    p.animateTo(1f, tween(2600, easing = LinearEasing))
    state.text = null
  }
  val text = state.text ?: return
  val ease = Ease(.2f, .8f, .2f, 1f)
  val v = p.value
  val k = when {
    v < 0.12f -> ParticleMotion.ease(ease, v / 0.12f)
    v < 0.82f -> 1f
    else -> 1f - ParticleMotion.ease(ease, (v - 0.82f) / 0.18f)
  }
  Row(
    Modifier
      .align(Alignment.TopCenter)
      .padding(top = 20.dp)
      .width(360.dp)
      .graphicsLayer { translationY = -(1f - k) * 90.dp.toPx(); alpha = k }
      .clip(RoundedCornerShape(14.dp))
      .background(SimpleGo.Surface)
      .border(2.dp, SimpleGo.RouteLine, RoundedCornerShape(14.dp))
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    SentinelIconView(SentinelIcons.Check, 20.dp, SimpleGo.Gold)
    Text(text, style = sentinelTextStyle(14f, SimpleGo.Text, lineHeight = 18f / 14f))
  }
}
