package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import java.util.Locale

/**
 * The sidebar in vault mode (vault-desktop-v1.dc.html): below the segments the navigation Overview,
 * Photos, Notes, Files with their counts, the label FOLDERS, the folder tree with "New folder", and
 * at the bottom the storage line (a click replays the opening). Only the tree scrolls.
 * Collapsed, the navigation's icons with tooltips.
 */
@Composable
internal fun BoxScope.VaultSidebar(state: MainState, width: Float, height: Float, top: Float, expanded: Float) {
  val entries = state.vaultEntries
  Column(
    Modifier.offset(x = 12.dp, y = top.dp).width((width - 24f).coerceAtLeast(0f).dp),
    verticalArrangement = Arrangement.spacedBy(VaultLayout.NAV_GAP.dp)
  ) {
    for (nav in listOf(VaultNav.OVERVIEW, VaultNav.PHOTOS, VaultNav.NOTES, VaultNav.FILES)) {
      NavRow(state, nav, VaultContent.navCount(entries, nav), expanded)
    }
  }
  if (expanded <= 0f) return
  val footerTop = VaultLayout.footerTop(height)
  Box(Modifier.fillMaxSize().graphicsLayer { alpha = expanded }) {
    Text(
      stringResource(MRdesktopMain.strings.sg_vault_folders_label),
      Modifier.offset(x = 32.dp, y = VaultLayout.FOLDERS_LABEL_TOP.dp).height(24.dp).wrapContentHeight(Alignment.CenterVertically),
      style = sentinelTextStyle(12f, SimpleGo.Secondary, FontWeight.SemiBold, lineHeight = 16f / 12f, letterSpacing = 0.8.sp),
      maxLines = 1
    )
    val treeHeight = (footerTop - VaultLayout.TREE_TOP).coerceAtLeast(0f)
    Column(
      Modifier
        .offset(x = 12.dp, y = VaultLayout.TREE_TOP.dp)
        .fixedWidth(336.dp)
        .height(treeHeight.dp)
        .verticalScroll(rememberScrollState())
    ) {
      val status = VaultFolders.status
      if (status == VaultFolders.Status.LOCKED || status == VaultFolders.Status.UNREADABLE) {
        Text(
          stringResource(if (status == VaultFolders.Status.UNREADABLE) MRdesktopMain.strings.sg_vault_folders_unreadable else MRdesktopMain.strings.sg_vault_folders_locked),
          Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
          style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f)
        )
      } else if (status == VaultFolders.Status.READY) {
        val tree = VaultFolders.tree
        for (row in VaultTree.rows(tree, state.vaultNoteFolder, state.vaultExpanded)) {
          key(row.folder.id) { TreeRow(state, tree, row) }
        }
        NewFolderRow(state)
      }
    }
    StorageLine(state, VaultContent.sizeUsed(entries), Modifier.offset(y = footerTop.dp).fixedWidth(360.dp))
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavRow(state: MainState, nav: VaultNav, count: Int, expanded: Float) {
  val selected = state.vaultView.nav == nav
  val label = stringResource(
    when (nav) {
      VaultNav.OVERVIEW -> MRdesktopMain.strings.sg_vault_nav_overview
      VaultNav.PHOTOS -> MRdesktopMain.strings.sg_vault_nav_photos
      VaultNav.NOTES -> MRdesktopMain.strings.sg_vault_nav_notes
      else -> MRdesktopMain.strings.sg_vault_nav_files
    }
  )
  val row: @Composable () -> Unit = {
    NavRowFrame(selected, VaultLayout.NAV_ROW, 12f, onClick = { state.goVault(VaultView(nav)) }, description = label) {
      Leuchtring(VaultIcons.of(nav), 32.dp, iconSize = 16.dp)
      Row(Modifier.weight(1f).wrapContentWidth(Alignment.Start, unbounded = true).width(272.dp).graphicsLayer { alpha = expanded }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = sentinelTextStyle(15f, if (selected) SimpleGo.GoldLight else SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 15f), maxLines = 1)
        Text(count.toString(), style = sentinelTextStyle(13f, if (selected) SimpleGo.Gold else SimpleGo.Secondary, FontWeight.SemiBold), maxLines = 1)
      }
    }
  }
  if (state.collapsed) {
    TooltipArea(tooltip = { MainTooltip(label) }, delayMillis = 300, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 0.dp))) { row() }
  } else {
    row()
  }
}

/** A row of the navigation: selected #2A2416, hovered #111113, radius 14, gap 12. */
@Composable
private fun NavRowFrame(selected: Boolean, height: Float, start: Float, onClick: () -> Unit, description: String, content: @Composable RowScope.() -> Unit) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val bg by animateColorAsState(
    when {
      selected -> SimpleGo.DiscTop
      hovered -> MainColors.Hover
      else -> Color.Transparent
    },
    tween(200), label = "navBg"
  )
  Row(
    Modifier
      .fillMaxWidth()
      .height(height.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(bg)
      .hoverable(hover)
      .clickable(interactionSource = hover, indication = null, role = Role.Tab, onClick = onClick)
      .semantics {
        contentDescription = description
        this.selected = selected
      }
      .padding(start = start.dp, end = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    content = content
  )
}

@Composable
private fun TreeRow(state: MainState, tree: VaultFolderTree, row: VaultTreeRow) {
  val f = row.folder
  val selected = state.vaultView.folder == f.id
  val rotation by animateFloatAsState(if (row.open) 90f else 0f, tween(220), label = "chevron")
  val toggle = stringResource(MRdesktopMain.strings.sg_vault_tree_toggle)
  VaultMenuBox(listOf(stringResource(MRdesktopMain.strings.sg_vault_menu_delete_folder) to { state.vaultSheet = VaultSheet(VaultSheetKind.DELETE_FOLDER, f.id) }), Modifier) {
    NavRowFrame(selected, VaultLayout.TREE_ROW, VaultTree.indent(row.depth), onClick = { state.openVaultFolder(f.id) }, description = f.name) {
      // the chevron opens and closes the branch without leaving the view
      Box(
        Modifier
          .size(20.dp)
          .graphicsLayer { alpha = if (row.hasChildren) 1f else 0f }
          .clip(CircleShape)
          .clickable(enabled = row.hasChildren, role = Role.Button) { state.vaultExpanded = VaultTree.toggle(state.vaultExpanded, f.id) }
          .semantics { contentDescription = toggle },
        contentAlignment = Alignment.Center
      ) {
        MainIcon(VaultIcons.Chevron, 10.dp, SimpleGo.Secondary, Modifier.graphicsLayer { rotationZ = rotation })
      }
      MainIcon(VaultIcons.Folder, 20.dp, SimpleGo.Gold)
      Text(f.name, Modifier.weight(1f), style = sentinelTextStyle(15f, if (selected) SimpleGo.GoldLight else SimpleGo.Text, FontWeight.Medium, lineHeight = 20f / 15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(tree.count(f.id).toString(), style = sentinelTextStyle(13f, SimpleGo.Secondary), maxLines = 1)
    }
  }
}

@Composable
private fun NewFolderRow(state: MainState) {
  val label = stringResource(MRdesktopMain.strings.sg_vault_new_folder)
  // the new folder goes into the selected folder, else to the top level
  NavRowFrame(false, VaultLayout.TREE_ROW, 34f, onClick = { state.vaultSheet = VaultSheet(VaultSheetKind.NEW_FOLDER, state.vaultView.folder) }, description = label) {
    MainIcon(VaultIcons.Plus, 20.dp, SimpleGo.Gold)
    Text(label, style = sentinelTextStyle(15f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
  }
}

@Composable
private fun StorageLine(state: MainState, bytes: Long, modifier: Modifier) {
  val replay = stringResource(MRdesktopMain.strings.sg_vault_replay)
  Row(
    modifier
      .height(VaultLayout.FOOTER_HEIGHT.dp)
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { state.vaultReplay++ }
      .semantics { contentDescription = replay },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
  ) {
    MainIcon(VaultIcons.Lock, 14.dp, SimpleGo.Gold)
    Text(stringResource(MRdesktopMain.strings.sg_vault_footer), style = sentinelTextStyle(13f, SimpleGo.Secondary), maxLines = 1)
    Text(VaultContent.formatSize(bytes, Locale.getDefault()), style = sentinelTextStyle(13f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
  }
}
