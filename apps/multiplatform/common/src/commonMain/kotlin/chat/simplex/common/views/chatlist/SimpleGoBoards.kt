package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.AppLock
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.*
import chat.simplex.common.views.usersettings.SettingsView
import chat.simplex.common.views.usersettings.UserProfileView
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import boofcv.alg.fiducial.qrcode.QrCode
import kotlin.math.hypot
import kotlin.math.max

/** Bottom padding of a board's content: above the dock (120 dp in the design, over the gesture area). */
private fun boardBottom(bottomInset: Dp): Dp = 120.dp + bottomInset

private val TitleStyle = sentinelTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, align = TextAlign.Center)

// The menu board

/**
 * The menu board (Main.dc.html, Menue.dc.html): the profile header (88 dp avatar with a 3 dp gold
 * ring, the name, "Ihr Profil ›" in gold), six tiles in 3 x 2 (124 dp, radius 22, the surface
 * colour, a 52 dp Leuchtring) and the gesture hint. The tiles come in row by row, in each row the
 * middle tile first and then both outer tiles together (100, 180, 260, 340 ms, spring "item").
 */
@Composable
fun SimpleGoMenuBoard(shown: Boolean, bottomInset: Dp, openBoard: (GoBoard) -> Unit, close: () -> Unit) {
  val user = remember { chatModel.currentUser }.value
  val stopped = chatModel.chatRunning.value == false
  Column(
    Modifier
      .fillMaxSize()
      .background(SimpleGo.Background)
      .padding(top = 64.dp, start = 20.dp, end = 20.dp, bottom = boardBottom(bottomInset)),
    verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    if (user != null) {
      Column(
        // No clip here: it would cut off the avatar's glow
        Modifier
          .simpleGoRise(shown, 60)
          .clickable(enabled = !stopped, role = Role.Button, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
            ModalManager.start.showCustomModal { closeModal -> UserProfileView(chatModel, closeModal) }
          }
          .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        ProfileAvatar(user)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(user.displayName, style = sentinelTextStyle(26f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 32f / 26f, align = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(MR.strings.sx_start_profile), style = sentinelTextStyle(14f, SimpleGo.Gold, FontWeight.SemiBold))
            SentinelIconView(SentinelIcons.ChevronRight, 14.dp, SimpleGo.Gold)
          }
        }
      }
    }
    // Delays per tile: top middle, top outer, bottom middle, bottom outer
    val delays = listOf(180, 100, 180, 340, 260, 340)
    val tiles = listOf(
      Triple(SentinelIcons.Link, stringResource(MR.strings.sx_start_one_time_link)) { openBoard(GoBoard.LINK) },
      Triple(SentinelIcons.Scan, stringResource(MR.strings.sx_start_scan)) { openBoard(GoBoard.SCAN) },
      Triple(SentinelIcons.Person, stringResource(MR.strings.sx_start_address)) { close(); showAddressView(chatModel) },
      Triple(SentinelIcons.Archive, stringResource(MR.strings.sx_start_archive)) { close(); showArchivedContactsView(chatModel) },
      Triple(SentinelIcons.Lists, stringResource(MR.strings.sx_start_lists)) { close(); showListsView() },
      Triple(SentinelIcons.Settings, stringResource(MR.strings.sx_start_settings)) {
        close()
        ModalManager.start.showModalCloseable(cardScreen = true) { closeModal -> SettingsView(chatModel, AppLock::setPerformLA, closeModal) }
      },
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      for (row in 0 until 2) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          for (col in 0 until 3) {
            val i = row * 3 + col
            val (icon, label, action) = tiles[i]
            // Settings stay open while the chat is stopped, as upstream
            val enabled = !stopped || icon == SentinelIcons.Settings
            MenuTile(Modifier.weight(1f).simpleGoRise(shown, delays[i]), icon, label, enabled, action)
          }
        }
      }
    }
    Text(
      stringResource(MR.strings.sx_menu_hint),
      Modifier.simpleGoFadeIn(shown, 300, 300),
      style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 1.5f, align = TextAlign.Center)
    )
  }
}

@Composable
private fun ProfileAvatar(user: User) {
  val density = LocalDensity.current
  Box(
    Modifier
      .size(88.dp)
      .simpleGoGlow(30.dp, SimpleGo.Gold.copy(alpha = 0.3f))
      .simpleGoDisc()
      .border(3.dp, SimpleGo.Gold, CircleShape),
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
    Text(label, style = sentinelTextStyle(14f, Color(0xFFEDEDEF), FontWeight.Medium, lineHeight = 18f / 14f, align = TextAlign.Center), maxLines = 2)
  }
}

// The security centre (B14)

/** For now only its title; B14 builds the content (Sascha, 2026-11-22). */
@Composable
fun SimpleGoSecurityBoard(shown: Boolean, bottomInset: Dp) {
  Box(
    Modifier
      .fillMaxSize()
      .background(SimpleGo.Background)
      .padding(top = 56.dp, start = 20.dp, end = 20.dp, bottom = boardBottom(bottomInset)),
    contentAlignment = Alignment.Center
  ) {
    Text(stringResource(MR.strings.sx_security_title), Modifier.simpleGoRise(shown, 80), style = TitleStyle)
  }
}

// The circle reveal

/**
 * A board that opens as a circle from the GO button: from its centre or one of its stretched
 * ends (620 ms, cubic-bezier(.65, 0, .15, 1)), and closes back into it (420 ms,
 * cubic-bezier(.4, 0, .6, 1)). Its content exists only while it is visible, so that the camera
 * and the timers stop when it is closed.
 */
@Composable
fun BoxScope.SimpleGoRevealBoard(open: Boolean, from: GoReveal, bottomInset: Dp, content: @Composable (shown: Boolean) -> Unit) {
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
        val c = Offset(size.width / 2 + with(density) { goRevealOffset(from).toPx() }, size.height - with(density) { goCentreFromBottom(bottomInset).toPx() })
        val far = max(max(hypot(c.x, c.y), hypot(size.width - c.x, c.y)), max(hypot(c.x, size.height - c.y), hypot(size.width - c.x, size.height - c.y)))
        clip = true
        shape = CircleRevealShape(c, far * p.value)
      }
  ) {
    content(open)
  }
}

private class CircleRevealShape(private val centre: Offset, private val radius: Float) : Shape {
  override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): Outline =
    Outline.Generic(Path().apply { addOval(androidx.compose.ui.geometry.Rect(centre, radius)) })
}

// Search

/**
 * Search (drag down): the title, one field "Gespräche durchsuchen" and the chats whose names
 * match. The field takes no links (Sascha, 2026-11-22); a tap on a chat opens it.
 */
@Composable
fun SimpleGoSearchBoard(shown: Boolean, bottomInset: Dp) {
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
  Column(
    Modifier
      .fillMaxSize()
      .background(SimpleGo.Background)
      .padding(top = 56.dp, start = 20.dp, end = 20.dp, bottom = boardBottom(bottomInset))
      .imePadding(),
    verticalArrangement = Arrangement.spacedBy(18.dp)
  ) {
    Text(stringResource(MR.strings.sx_search_title), Modifier.fillMaxWidth().simpleGoRise(shown, 80), style = TitleStyle)
    Row(
      Modifier
        .simpleGoRise(shown, 120)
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
        BasicTextField(
          value = query,
          onValueChange = { query = it },
          modifier = Modifier.fillMaxWidth().focusRequester(focus),
          singleLine = true,
          textStyle = style,
          cursorBrush = SolidColor(SimpleGo.Gold)
        )
      }
    }
    Text(
      stringResource(if (q.isEmpty()) MR.strings.sx_search_all else if (results.isNotEmpty()) MR.strings.sx_search_hits else MR.strings.sx_search_none),
      Modifier.simpleGoRise(shown, 170),
      style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, letterSpacing = 0.4.sp)
    )
    LazyColumn(Modifier.weight(1f).fillMaxWidth().simpleGoRise(shown, 210)) {
      items(results, key = { it.remoteHostId to it.id }) { chat -> SearchRow(chat) }
    }
  }
}

@Composable
private fun SearchRow(chat: Chat) {
  val scope = rememberCoroutineScope()
  val cInfo = chat.chatInfo
  val vault = cInfo is ChatInfo.Local
  Row(
    Modifier
      .fillMaxWidth()
      .height(64.dp)
      .clickable { scope.launch { openFromSearch(chat) } }
      .drawBehind { drawRect(SimpleGo.Hairline, Offset(0f, size.height - 1.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    if (vault) Leuchtring(SentinelIcons.Vault, 42.dp, iconSize = 20.dp)
    else SentinelDisc(icon = null, initials = sentinelInitials(cInfo.chatViewName), image = cInfo.image, size = 42f, initialsSize = 16f)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(if (vault) stringResource(MR.strings.sx_vault) else cInfo.chatViewName, style = sentinelTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
      val preview = sentinelPlainPreview(chat)
      if (preview.isNotEmpty()) Text(preview, style = sentinelTextStyle(14f, SimpleGo.Secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/** One line of plain text for a chat: what the chat list shows, without formatting. */
@Composable
private fun sentinelPlainPreview(chat: Chat): String = when (val cInfo = chat.chatInfo) {
  is ChatInfo.Local -> stringResource(MR.strings.sx_vault_preview)
  is ChatInfo.ContactRequest -> stringResource(MR.strings.contact_wants_to_connect_with_you)
  is ChatInfo.ContactConnection ->
    if (cInfo.contactConnection.pccConnId == SentinelSupport.pendingConnectionId.value) stringResource(MR.strings.sx_support_waiting)
    else cInfo.contactConnection.description
  else -> chat.chatItems.lastOrNull()?.let { if (it.meta.itemDeleted != null) "" else it.text } ?: ""
}

private suspend fun openFromSearch(chat: Chat) {
  when (val cInfo = chat.chatInfo) {
    is ChatInfo.Direct -> directChatAction(chat.remoteHostId, cInfo.contact, chatModel)
    is ChatInfo.Group -> groupChatAction(chat.remoteHostId, cInfo.groupInfo, chatModel)
    is ChatInfo.Local -> noteFolderChatAction(chat.remoteHostId, cInfo.noteFolder)
    is ChatInfo.ContactRequest -> contactRequestAlertDialog(chat.remoteHostId, cInfo, chatModel)
    is ChatInfo.ContactConnection, is ChatInfo.InvalidJSON -> withContext(Dispatchers.Main) { chatModel.chatId.value = chat.id }
  }
}

// QR scanner

/**
 * The QR scanner (drag right, tile "Scannen"): the camera in a 260 dp frame with gold corners and
 * one scan line that runs once, the hint, and "Link aus der Zwischenablage" (Sascha,
 * 2026-11-22): it reads the clipboard, checks for a SimpleX link and connects as before; without
 * a valid link a hint. A scanned link connects the same way.
 */
@Composable
fun SimpleGoScanBoard(shown: Boolean, bottomInset: Dp, toast: SimpleGoToastState, close: () -> Unit) {
  val clipboard = LocalClipboardManager.current
  val noLinkText = stringResource(MR.strings.sx_scan_paste_invalid)
  Column(
    Modifier
      .fillMaxSize()
      .background(SimpleGo.ScanGround)
      .drawBehind {
        drawRect(Brush.radialGradient(0f to SimpleGo.ScanLight, 0.7f to SimpleGo.ScanGround, 1f to SimpleGo.ScanGround, center = Offset(size.width / 2, size.height * 0.45f), radius = max(size.width * 0.9f, size.height * 0.6f)))
      }
      .padding(top = 56.dp, start = 20.dp, end = 20.dp, bottom = boardBottom(bottomInset)),
    verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Text(stringResource(MR.strings.sx_scan_title), Modifier.fillMaxWidth().simpleGoRise(shown, 80), style = TitleStyle)
    Box(Modifier.size(260.dp).simpleGoRise(shown, 130)) {
      Box(Modifier.padding(6.dp).matchParentSize().clip(RoundedCornerShape(16.dp))) {
        if (shown) {
          QRCodeScanner(padding = PaddingValues(0.dp)) { text ->
            if (strIsSimplexLink(text)) {
              connectFromGo(text, close)
              true
            } else false
          }
        }
      }
      ScanCorners()
      ScanLine(shown)
    }
    Column(Modifier.simpleGoRise(shown, 180), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
      Text(stringResource(MR.strings.sx_scan_hint), style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f, align = TextAlign.Center))
      Row(
        Modifier
          .height(48.dp)
          .clip(RoundedCornerShape(50))
          .background(SimpleGo.Surface)
          .clickable(role = Role.Button) {
            val text = clipboard.getText()?.text?.trim().orEmpty()
            when (val target = strConnectTarget(text)) {
              is ConnectTarget.Link -> connectFromGo(target.text, close)
              else -> toast.show(noLinkText, check = false)
            }
          }
          .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        SentinelIconView(SentinelIcons.Paste, 20.dp, SimpleGo.Gold)
        Text(stringResource(MR.strings.sx_scan_paste), style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.Medium), maxLines = 1)
      }
    }
  }
}

private fun connectFromGo(link: String, close: () -> Unit) {
  withBGApi {
    planAndConnect(chatModel.remoteHostId(), link, close = close)
  }
}

@Composable
private fun BoxScope.ScanCorners() {
  Canvas(Modifier.matchParentSize()) {
    val w = 3.dp.toPx()
    val l = 44.dp.toPx()
    val r = 18.dp.toPx()
    val s = size
    // drop-shadow 0 0 6px gold 70 %: soft layers around the 3 dp line
    fun corner(path: Path) {
      drawPath(path, SimpleGo.Gold.copy(alpha = 0.08f), style = Stroke(w + 12.dp.toPx(), cap = StrokeCap.Round))
      drawPath(path, SimpleGo.Gold.copy(alpha = 0.14f), style = Stroke(w + 6.dp.toPx(), cap = StrokeCap.Round))
      drawPath(path, SimpleGo.Gold, style = Stroke(w, cap = StrokeCap.Round))
    }
    val h = w / 2
    corner(Path().apply { moveTo(h, l); lineTo(h, r); quadraticTo(h, h, r, h); lineTo(l, h) })
    corner(Path().apply { moveTo(s.width - l, h); lineTo(s.width - r, h); quadraticTo(s.width - h, h, s.width - h, r); lineTo(s.width - h, l) })
    corner(Path().apply { moveTo(h, s.height - l); lineTo(h, s.height - r); quadraticTo(h, s.height - h, r, s.height - h); lineTo(l, s.height - h) })
    corner(Path().apply { moveTo(s.width - l, s.height - h); lineTo(s.width - r, s.height - h); quadraticTo(s.width - h, s.height - h, s.width - h, s.height - r); lineTo(s.width - h, s.height - l) })
  }
}

/** The scan line: once down and up again (2.2 s, after 0.5 s), then it rests. */
@Composable
private fun BoxScope.ScanLine(shown: Boolean) {
  val p = remember { Animatable(0f) }
  LaunchedEffect(shown) {
    if (shown) {
      p.snapTo(0f)
      delay(500)
      p.animateTo(1f, tween(2200, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
    }
  }
  val v = p.value
  if (v <= 0f || v >= 1f) return
  val y = if (v < 0.5f) v * 2 else (1f - v) * 2
  val a = when {
    v < 0.1f -> v / 0.1f
    v > 0.9f -> (1f - v) / 0.1f
    else -> 1f
  }
  Canvas(Modifier.matchParentSize()) {
    val top = 20.dp.toPx() + y * 216.dp.toPx()
    val left = 18.dp.toPx()
    val right = size.width - 18.dp.toPx()
    val brush = Brush.horizontalGradient(listOf(SimpleGo.Gold.copy(alpha = 0f), SimpleGo.Gold.copy(alpha = a), SimpleGo.Gold.copy(alpha = 0f)), left, right)
    drawRect(Brush.horizontalGradient(listOf(SimpleGo.Gold.copy(alpha = 0f), SimpleGo.Gold.copy(alpha = 0.25f * a), SimpleGo.Gold.copy(alpha = 0f)), left, right), Offset(left, top - 5.dp.toPx()), androidx.compose.ui.geometry.Size(right - left, 12.dp.toPx()))
    drawRect(brush, Offset(left, top), androidx.compose.ui.geometry.Size(right - left, 2.dp.toPx()))
  }
}

// One-time link

/**
 * The one-time link (drag left, tile "Einmal-Link"): a new one-time link for exactly one contact,
 * shown as a QR code with the SimpleGo mark in its centre (22 % of the code width, on a round
 * clearing of 26 % in the code's background colour; error correction H), the link, the hint,
 * and "Kopieren" and "Teilen" of equal width. Copying shows "Link kopiert". When the board
 * closes and the link was neither copied nor shared, the upstream question whether to keep it.
 */
@Composable
fun SimpleGoLinkBoard(shown: Boolean, bottomInset: Dp, toast: SimpleGoToastState) {
  val clipboard = LocalClipboardManager.current
  val rhId = chatModel.remoteHostId()
  var created by remember { mutableStateOf<Pair<CreatedConnLink, PendingContactConnection>?>(null) }
  var used by remember { mutableStateOf(false) }
  val copiedText = stringResource(MR.strings.sx_link_copied)
  LaunchedEffect(Unit) {
    val (r, alert) = chatModel.controller.apiAddContact(rhId, incognito = chatModel.controller.appPrefs.incognito.get())
    if (r != null) {
      chatModel.chatsContext.updateContactConnection(rhId, r.second)
      // As upstream: the shown invitation, so that the app knows when it is used
      chatModel.showingInvitation.value = ShowingInvitation(connId = r.second.id, connLink = r.first, connChatUsed = false, conn = r.second)
      created = r
    } else {
      alert?.invoke()
    }
  }
  // The board closes: an unused link may be kept or deleted, as upstream
  LaunchedEffect(shown) {
    if (!shown) {
      val conn = created?.second
      if (conn != null && !used && chatModel.showingInvitation.value?.connChatUsed != true) askKeepUnusedInvitation(rhId, conn)
      chatModel.showingInvitation.value = null
      created = null
    }
  }
  val link = created?.first?.simplexChatUri(short = true)
  Column(
    Modifier
      .fillMaxSize()
      .background(SimpleGo.Background)
      .padding(top = 56.dp, start = 24.dp, end = 24.dp, bottom = boardBottom(bottomInset)),
    verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Text(stringResource(MR.strings.sx_link_title), Modifier.fillMaxWidth().simpleGoRise(shown, 80), style = TitleStyle)
    Box(
      Modifier
        .simpleGoRise(shown, 130)
        .size(248.dp)
        .drawBehind {
          // 0 18px 48px gold 18 %: a soft glow below the card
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
        Box(Modifier.fillMaxSize(0.26f).clip(CircleShape).background(SimpleGo.QrGround), contentAlignment = Alignment.Center) {
          SimpleGoMark(212.dp * 0.22f)
        }
      } else {
        CircularProgressIndicator(Modifier.size(28.dp), color = SimpleGo.Gold, strokeWidth = 2.5.dp)
      }
    }
    Column(Modifier.simpleGoRise(shown, 180), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(link ?: " ", style = sentinelTextStyle(14f, SimpleGo.SecondaryStrong, family = SpaceGrotesk, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(stringResource(MR.strings.sx_link_text), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f, align = TextAlign.Center))
    }
    Row(Modifier.fillMaxWidth().simpleGoRise(shown, 230), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      val shape = RoundedCornerShape(14.dp)
      Box(
        Modifier
          .weight(1f)
          .height(50.dp)
          .clip(shape)
          .border(2.dp, SimpleGo.RouteLine, shape)
          .clickable(enabled = link != null, role = Role.Button) {
            if (link != null) {
              clipboard.setText(AnnotatedString(link))
              used = true
              chatModel.markShowingInvitationUsed()
              toast.show(copiedText, check = true)
            }
          },
        contentAlignment = Alignment.Center
      ) {
        Text(stringResource(MR.strings.sx_link_copy), style = sentinelTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold))
      }
      Box(
        Modifier
          .weight(1f)
          .height(50.dp)
          .clip(shape)
          .background(SimpleGo.Gold)
          .clickable(enabled = link != null, role = Role.Button) {
            if (link != null) {
              used = true
              chatModel.markShowingInvitationUsed()
              clipboard.shareText(link)
            }
          },
        contentAlignment = Alignment.Center
      ) {
        Text(stringResource(MR.strings.sx_link_share), style = sentinelTextStyle(16f, SimpleGo.OnGold, FontWeight.SemiBold))
      }
    }
  }
}

// Toast

/** One toast at a time, at the top: it comes in and goes out with the spring "msg" and stays 2 s. */
class SimpleGoToastState {
  var text by mutableStateOf<String?>(null)
  var check by mutableStateOf(false)
  var seq by mutableStateOf(0)

  fun show(text: String, check: Boolean) {
    this.text = text
    this.check = check
    seq++
  }
}

@Composable
fun BoxScope.SimpleGoToast(state: SimpleGoToastState) {
  val y = remember { Animatable(0f) }
  val density = LocalDensity.current
  LaunchedEffect(state.seq) {
    if (state.seq == 0) return@LaunchedEffect
    y.snapTo(0f)
    y.animateTo(1f, SimpleGo.msg())
    delay(2000)
    y.animateTo(0f, SimpleGo.msg())
    state.text = null
  }
  val text = state.text ?: return
  Row(
    Modifier
      .align(Alignment.TopCenter)
      .padding(top = sentinelTopPadding(48.dp), start = 24.dp, end = 24.dp)
      .fillMaxWidth()
      .offset { IntOffset(0, with(density) { (-(1f - y.value) * 90.dp.toPx()).toInt() }) }
      .graphicsLayer { alpha = y.value.coerceIn(0f, 1f) }
      .clip(RoundedCornerShape(14.dp))
      .background(SimpleGo.Surface)
      .border(2.dp, SimpleGo.RouteLine, RoundedCornerShape(14.dp))
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    if (state.check) SentinelIconView(SentinelIcons.Check, 20.dp, SimpleGo.Gold)
    Text(text, style = sentinelTextStyle(14f, SimpleGo.Text, lineHeight = 18f / 14f))
  }
}
