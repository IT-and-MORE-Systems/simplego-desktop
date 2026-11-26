package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.User
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.sentinelInitials
import chat.simplex.common.views.chatlist.showArchivedContactsView
import chat.simplex.common.views.chatlist.showListsView
import chat.simplex.common.views.helpers.ModalManager
import chat.simplex.common.views.helpers.ProfileImage
import chat.simplex.common.views.chatlist.showAddressView
import chat.simplex.common.views.usersettings.UserProfileView
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource

/** The tiles of the GO menu, in the order of menu-desktop-v1.dc.html: two columns, row by row. */
enum class GoTile { ONE_TIME_LINK, PASTE, ADDRESS, ARCHIVE, LISTS, BACKUP, SECURITY, SETTINGS }

/**
 * The motion of the GO menu in the sidebar (menu-desktop-v1.dc.html, Briefing Desktop 15): opening,
 * the chat list leaves first (up and out, 420 ms, ease in), the profile follows from 120 ms, the
 * tiles row by row from 170 ms, 50 ms apart, then the gesture hint. Closing runs backwards: the
 * tiles drop away bottom row first, 40 ms apart, and the list comes back down from 200 ms.
 */
object GoMenuMotion {
  const val LIST_OUT_MS = 420
  const val LIST_IN_MS = 560
  const val LIST_IN_DELAY = 200
  const val HEAD_DELAY = 120
  const val HEAD_MS = 560
  const val HEAD_FADE_MS = 420
  const val HEAD_RISE = 60f
  const val TILE_MS = 520
  const val TILE_FADE_MS = 420
  const val TILE_DROP = 520f
  const val TILE_DELAY = 170
  const val TILE_ROW_GAP = 50
  const val TILE_CLOSE_GAP = 40
  const val HINT_DELAY = 420
  const val HINT_MS = 300

  const val COLUMNS = 2
  const val TILE_HEIGHT = 100f
  const val TILE_GAP = 10f
  const val TILES_TOP = 176f
  const val HEAD_TOP = 28f
  const val AVATAR = 72f

  /** Collapsed (88 wide): one column of round icons, 56 apart, under a 48 avatar. */
  const val COLLAPSED_AVATAR = 48f
  const val COLLAPSED_TOP = 20f
  const val COLLAPSED_TILES_TOP = 88f
  const val COLLAPSED_ROW = 56f

  val tiles: List<GoTile> = GoTile.entries

  /** While the chat is stopped, only the settings (and the backup in them) can be opened. */
  fun usable(t: GoTile, chatStopped: Boolean): Boolean = !chatStopped || t == GoTile.SETTINGS || t == GoTile.BACKUP

  fun row(index: Int): Int = index / COLUMNS
  val rows: Int get() = (tiles.size + COLUMNS - 1) / COLUMNS

  fun listDelay(open: Boolean): Int = if (open) 0 else LIST_IN_DELAY
  fun listMs(open: Boolean): Int = if (open) LIST_OUT_MS else LIST_IN_MS
  fun headDelay(open: Boolean): Int = HEAD_DELAY

  /** Opening: from the top row down; closing: the bottom row first. */
  fun tileDelay(index: Int, open: Boolean): Int = if (open) TILE_DELAY + row(index) * TILE_ROW_GAP else (rows - 1 - row(index)) * TILE_CLOSE_GAP

  fun hintDelay(open: Boolean): Int = if (open) HINT_DELAY else 0

  /** When the menu starts to come in, and when the last of it starts to leave. */
  fun menuInStart(): Int = minOf(headDelay(true), tiles.indices.minOf { tileDelay(it, true) })
  fun menuOutLast(): Int = maxOf(headDelay(false), tiles.indices.maxOf { tileDelay(it, false) }, hintDelay(false))

  /** The hint's two lines (36), 18 above the dock, and 12 to the tiles. */
  const val HINT_SPACE = 66f
  const val TILE_MIN = 80f

  /**
   * The tiles are 100 high (the file); in a lower window (1280 x 720: 620 above the dock) they give up
   * height so that the hint stays below them, never less than 80.
   */
  fun tileHeight(region: Float): Float =
    ((region - TILES_TOP - HINT_SPACE - (rows - 1) * TILE_GAP) / rows).coerceIn(TILE_MIN, TILE_HEIGHT)

  /** Where the tiles end in the expanded sidebar: four rows with a gap of 10. */
  fun tilesBottom(region: Float = Float.MAX_VALUE): Float = TILES_TOP + rows * tileHeight(region) + (rows - 1) * TILE_GAP

  val listOutEasing = CubicBezierEasing(.7f, 0f, .84f, 0f)
  val settle = CubicBezierEasing(.32f, .72f, 0f, 1f)
  val fade = CubicBezierEasing(.25f, .1f, .25f, 1f)
}

/** The icons of the menu's tiles, with the path data of menu-desktop-v1.dc.html. */
internal object GoMenuIcons {
  private fun icon(d: String) = SentinelIcon(1.8f, listOf(d))
  val OneTime = icon("M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1")
  val Paste = icon("M8 5h8v16H8zM10 5V3.5h4V5M10.5 12h3M10.5 16h3")
  val Address = icon("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2h-2zM18 18h2v2h-2zM14 18h2M18 14h2")
  val Archive = icon("M4 5h16v4H4zM5.5 9v10h13V9M10 13h4")
  val Lists = icon("M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01")
  val Backup = icon("M12 3.5l7 3v5c0 4.5-3 7.8-7 9-4-1.2-7-4.5-7-9v-5zM12 8.5v6M9.2 11.8L12 14.6l2.8-2.8")
  val Security = icon("M6.5 11h11v9h-11zM8.5 11V8a3.5 3.5 0 0 1 7 0v3")
  val Settings = icon(
    "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.7 1.7 0 00.3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 00-1.8-.3 1.7 1.7 0 00-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 00-1.1-1.5 1.7 1.7 0 00-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 00.3-1.8 1.7 1.7 0 00-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 001.5-1.1 1.7 1.7 0 00-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 001.8.3H9a1.7 1.7 0 001-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 001 1.5 1.7 1.7 0 001.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 00-.3 1.8V9a1.7 1.7 0 001.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 00-1.5 1z"
  )

  fun of(t: GoTile): SentinelIcon = when (t) {
    GoTile.ONE_TIME_LINK -> OneTime
    GoTile.PASTE -> Paste
    GoTile.ADDRESS -> Address
    GoTile.ARCHIVE -> Archive
    GoTile.LISTS -> Lists
    GoTile.BACKUP -> Backup
    GoTile.SECURITY -> Security
    GoTile.SETTINGS -> Settings
  }
}

internal fun goTileLabel(t: GoTile): StringResource = when (t) {
  GoTile.ONE_TIME_LINK -> MR.strings.sx_start_one_time_link
  GoTile.PASTE -> MRdesktopMain.strings.sg_menu_paste
  GoTile.ADDRESS -> MRdesktopMain.strings.sg_menu_address
  GoTile.ARCHIVE -> MR.strings.sx_start_archive
  GoTile.LISTS -> MR.strings.sx_start_lists
  GoTile.BACKUP -> MRdesktopMain.strings.sg_menu_backup
  GoTile.SECURITY -> MRdesktopMain.strings.sg_menu_security
  GoTile.SETTINGS -> MR.strings.sx_start_settings
}

/** What a tile does; the menu closes first, as in the design. */
internal fun MainState.onTile(t: GoTile) {
  menu = false
  when (t) {
    GoTile.ONE_TIME_LINK -> board = MainBoard.LINK
    GoTile.PASTE -> board = MainBoard.PASTE
    GoTile.ADDRESS -> showAddressView(chatModel)
    GoTile.ARCHIVE -> showArchivedContactsView(chatModel)
    GoTile.LISTS -> showListsView()
    // until the backup assistant (B17): the settings' Backup and data
    GoTile.BACKUP -> openSettings(SettingsCategory.DATA)
    GoTile.SECURITY -> board = MainBoard.SECURITY
    GoTile.SETTINGS -> openSettings()
  }
}

/**
 * The sidebar with the GO menu in it (Briefing Desktop 15, section 3): while the menu is open, what
 * the sidebar shows (the chat list, the vault's navigation or the settings) moves up and out, and the
 * menu slides in from below in its place. The pane and the dock stay where they are.
 */
@Composable
internal fun SidebarWithMenu(state: MainState, width: Float, content: @Composable () -> Unit) {
  val open = state.menu
  BoxWithConstraints(
    Modifier
      .width(width.dp)
      .fillMaxHeight()
      .clipToBounds()
      .background(SimpleGo.Background)
      .drawWithContent {
        drawContent()
        drawRect(SimpleGo.Hairline, Offset(size.width - 1.dp.toPx(), 0f), Size(1.dp.toPx(), size.height))
      }
  ) {
    val region = (maxHeight.value - MainLayout.DOCK_HEIGHT).coerceAtLeast(0f)
    val p by animateFloatAsState(
      if (open) 1f else 0f,
      tween(GoMenuMotion.listMs(open), GoMenuMotion.listDelay(open), if (open) GoMenuMotion.listOutEasing else GoMenuMotion.settle),
      label = "menuList"
    )
    val fade by animateFloatAsState(
      if (open) 0f else 1f,
      tween(GoMenuMotion.listMs(open), GoMenuMotion.listDelay(open), GoMenuMotion.fade),
      label = "menuListFade"
    )
    Box(
      Modifier.fillMaxSize().graphicsLayer {
        translationY = -p * region.dp.toPx()
        alpha = fade
      }
    ) {
      content()
    }
    GoMenuStage(state, width, region)
  }
}

@Composable
private fun GoMenuStage(state: MainState, width: Float, region: Float) {
  val open = state.menu
  // the menu takes clicks only while it is open; the list below is out of reach then
  val any by animateFloatAsState(if (open) 1f else 0f, tween(GoMenuMotion.TILE_MS + GoMenuMotion.HEAD_DELAY), label = "menuAny")
  if (!open && any <= 0f) return
  val user = remember { chatModel.currentUser }.value
  val stopped = chatModel.chatRunning.value == false
  Box(
    Modifier
      .width(width.dp)
      .height(region.dp)
      .then(if (open) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} else Modifier)
  ) {
    if (state.collapsed) CollapsedMenu(state, user, stopped, width) else ExpandedMenu(state, user, stopped, GoMenuMotion.tileHeight(region))
  }
}

/** One part of the menu: in from [rise] dp lower with [ms] and the settle curve after [delay]; out the same way back. */
@Composable
private fun Modifier.menuPart(open: Boolean, delay: Int, ms: Int, fadeMs: Int, rise: Float, label: String): Modifier {
  val y by animateFloatAsState(if (open) 0f else 1f, tween(ms, delay, GoMenuMotion.settle), label = label)
  val a by animateFloatAsState(if (open) 1f else 0f, tween(fadeMs, delay, GoMenuMotion.fade), label = label + "A")
  return graphicsLayer {
    translationY = y * rise.dp.toPx()
    alpha = a
  }
}

@Composable
private fun BoxScope.ExpandedMenu(state: MainState, user: User?, stopped: Boolean, tileHeight: Float) {
  val open = state.menu
  if (user != null) {
    Column(
      Modifier
        .fillMaxWidth()
        .offset(y = GoMenuMotion.HEAD_TOP.dp)
        .menuPart(open, GoMenuMotion.headDelay(open), GoMenuMotion.HEAD_MS, GoMenuMotion.HEAD_FADE_MS, GoMenuMotion.HEAD_RISE, "menuHead"),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Column(
        Modifier.clickable(enabled = open && !stopped, role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null) {
          state.menu = false
          ModalManager.start.showCustomModal { close -> UserProfileView(chatModel, close) }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        MenuAvatar(user, GoMenuMotion.AVATAR)
        Text(user.displayName, Modifier.padding(horizontal = 20.dp), style = sentinelTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(MR.strings.sx_start_profile), style = sentinelTextStyle(13f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
      }
    }
  }
  Column(
    Modifier.offset(x = 20.dp, y = GoMenuMotion.TILES_TOP.dp).width(320.dp),
    verticalArrangement = Arrangement.spacedBy(GoMenuMotion.TILE_GAP.dp)
  ) {
    GoMenuMotion.tiles.chunked(GoMenuMotion.COLUMNS).forEachIndexed { r, row ->
      Row(horizontalArrangement = Arrangement.spacedBy(GoMenuMotion.TILE_GAP.dp)) {
        row.forEachIndexed { c, tile ->
          val i = r * GoMenuMotion.COLUMNS + c
          val usable = GoMenuMotion.usable(tile, stopped)
          MenuTile(
            Modifier.weight(1f).menuPart(open, GoMenuMotion.tileDelay(i, open), GoMenuMotion.TILE_MS, GoMenuMotion.TILE_FADE_MS, GoMenuMotion.TILE_DROP, "tile$i"),
            tile, open && usable, usable, tileHeight
          ) { state.onTile(tile) }
        }
      }
    }
  }
  val hint by animateFloatAsState(if (open) 1f else 0f, tween(GoMenuMotion.HINT_MS, GoMenuMotion.hintDelay(open)), label = "menuHint")
  Text(
    stringResource(MRdesktopMain.strings.sg_menu_hint),
    Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = 18.dp).fillMaxWidth().graphicsLayer { alpha = hint },
    style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 18f / 12f, align = TextAlign.Center)
  )
}

/** Collapsed, 88 wide: the avatar and the tiles as round icons in one column, the labels as tooltips. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollapsedMenu(state: MainState, user: User?, stopped: Boolean, width: Float) {
  val open = state.menu
  Column(Modifier.width(width.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Spacer(Modifier.height(GoMenuMotion.COLLAPSED_TOP.dp))
    if (user != null) {
      val profile = stringResource(MR.strings.sx_start_profile)
      TooltipArea(tooltip = { MainTooltip(profile) }, delayMillis = 300, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 0.dp))) {
        Box(
          Modifier
            .menuPart(open, GoMenuMotion.headDelay(open), GoMenuMotion.HEAD_MS, GoMenuMotion.HEAD_FADE_MS, GoMenuMotion.HEAD_RISE, "menuHeadC")
            .clickable(enabled = open && !stopped, role = Role.Button) {
              state.menu = false
              ModalManager.start.showCustomModal { close -> UserProfileView(chatModel, close) }
            }
            .semantics { contentDescription = profile }
        ) {
          MenuAvatar(user, GoMenuMotion.COLLAPSED_AVATAR)
        }
      }
    }
    Spacer(Modifier.height((GoMenuMotion.COLLAPSED_TILES_TOP - GoMenuMotion.COLLAPSED_TOP - GoMenuMotion.COLLAPSED_AVATAR).dp))
    GoMenuMotion.tiles.forEachIndexed { i, tile ->
      val label = stringResource(goTileLabel(tile))
      val usable = GoMenuMotion.usable(tile, stopped)
      TooltipArea(tooltip = { MainTooltip(label) }, delayMillis = 300, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 0.dp))) {
        Box(
          Modifier
            .size(width.dp, GoMenuMotion.COLLAPSED_ROW.dp)
            .menuPart(open, GoMenuMotion.tileDelay(i, open), GoMenuMotion.TILE_MS, GoMenuMotion.TILE_FADE_MS, GoMenuMotion.TILE_DROP, "tileC$i")
            .clickable(enabled = open && usable, role = Role.Button, interactionSource = remember { MutableInteractionSource() }, indication = null) { state.onTile(tile) }
            .semantics { contentDescription = label },
          contentAlignment = Alignment.Center
        ) {
          Leuchtring(GoMenuIcons.of(tile), 44.dp, iconSize = 20.dp, modifier = Modifier.graphicsLayer { alpha = if (usable) 1f else 0.45f })
        }
      }
    }
  }
}

@Composable
private fun MenuTile(modifier: Modifier, tile: GoTile, enabled: Boolean, usable: Boolean, height: Float, onClick: () -> Unit) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val bg by animateColorAsState(if (hovered && enabled) MainColors.Incoming else SimpleGo.Surface, tween(160), label = "tileBg")
  val label = stringResource(goTileLabel(tile))
  Column(
    modifier
      .height(height.dp)
      .clip(RoundedCornerShape(20.dp))
      .background(bg)
      .hoverable(hover)
      .clickable(enabled = enabled, role = Role.Button, interactionSource = hover, indication = null, onClick = onClick)
      .semantics { contentDescription = label },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
  ) {
    Box(Modifier.graphicsLayer { alpha = if (usable) 1f else 0.45f }) { Leuchtring(GoMenuIcons.of(tile), 44.dp, iconSize = 20.dp) }
    Text(label, Modifier.graphicsLayer { alpha = if (usable) 1f else 0.45f }, style = sentinelTextStyle(14f, MainColors.TileText, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun MenuAvatar(user: User, size: Float) {
  val density = LocalDensity.current
  Box(
    Modifier.size(size.dp).simpleGoDisc().border(2.5.dp, SimpleGo.Gold, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    val image = user.image
    if (image != null) {
      ProfileImage(size = (size - 5f).dp, image = image)
    } else {
      Text(
        sentinelInitials(user.displayName),
        style = TextStyle(
          fontFamily = SpaceGrotesk, fontSize = (size * 30f / 72f).sp, fontWeight = FontWeight.SemiBold, color = SimpleGo.GoldLight,
          shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.5f), Offset.Zero, with(density) { 10.dp.toPx() })
        )
      )
    }
  }
}
