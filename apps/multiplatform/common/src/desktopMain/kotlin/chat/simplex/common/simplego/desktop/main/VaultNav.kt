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
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import java.util.Locale

/**
 * The sidebar in vault mode (vault-desktop-v2.dc.html): below the segments Overview, then Photos,
 * Notes and Files; each kind opens its own folder tree under it (rows 40, 18 per level), with "New
 * folder" as the tree's last row. There are no folders outside the kinds. At the bottom the storage
 * line (a click replays the opening). The navigation scrolls without a visible bar. Collapsed, the
 * icons of Overview and the kinds with tooltips.
 */
@Composable
internal fun BoxScope.VaultSidebar(state: MainState, width: Float, height: Float, top: Float, expanded: Float) {
  val entries = state.vaultEntries
  val status = VaultFolders.status
  val ready = status == VaultFolders.Status.READY
  val tree = VaultFolders.tree
  val all = VaultTree.rows(tree, state.vaultNoteFolder, state.vaultExpanded, entries)
  // collapsed, and while the folders cannot be opened: Overview and the kinds only
  val rows = if (state.collapsed || !ready) all.filter { it.type == VaultNavRowType.OVERVIEW || it.type == VaultNavRowType.KIND } else all
  Column(
    Modifier
      .offset(x = 12.dp, y = top.dp)
      .width((width - 24f).coerceAtLeast(0f).dp)
      .height(VaultLayout.navHeight(height, top).dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(VaultLayout.NAV_GAP.dp)
  ) {
    for (row in rows) key(row.key) { NavRow(state, row, expanded) }
    if (!state.collapsed && (status == VaultFolders.Status.LOCKED || status == VaultFolders.Status.UNREADABLE)) {
      Text(
        stringResource(if (status == VaultFolders.Status.UNREADABLE) MRdesktopMain.strings.sg_vault_folders_unreadable else MRdesktopMain.strings.sg_vault_folders_locked),
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).graphicsLayer { alpha = expanded },
        style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f)
      )
    }
  }
  if (expanded <= 0f) return
  StorageLine(
    state, VaultContent.sizeUsed(entries),
    Modifier.offset(y = VaultLayout.footerTop(height).dp).fixedWidth(360.dp).graphicsLayer { alpha = expanded }
  )
}

@Composable
private fun navLabel(row: VaultNavRow): String = when (row.type) {
  VaultNavRowType.OVERVIEW -> stringResource(MRdesktopMain.strings.sg_vault_nav_overview)
  VaultNavRowType.KIND -> stringResource(kindLabel(row.kind!!))
  VaultNavRowType.FOLDER -> row.folder!!.name
  VaultNavRowType.NEW_FOLDER -> stringResource(MRdesktopMain.strings.sg_vault_new_folder)
}

internal fun kindLabel(k: VaultKind) = when (k) {
  VaultKind.PHOTO -> MRdesktopMain.strings.sg_vault_nav_photos
  VaultKind.NOTE -> MRdesktopMain.strings.sg_vault_nav_notes
  VaultKind.FILE -> MRdesktopMain.strings.sg_vault_nav_files
}

private fun rowView(row: VaultNavRow): VaultView? = when (row.type) {
  VaultNavRowType.OVERVIEW -> VaultView.OVERVIEW
  VaultNavRowType.KIND -> VaultView.of(row.kind!!)
  VaultNavRowType.FOLDER -> VaultView.folder(row.folder!!.id)
  VaultNavRowType.NEW_FOLDER -> null
}

/** A click on a row: "New folder" opens its sheet; a selected row with a tree opens or closes it; any other row opens its view. */
internal fun MainState.clickVaultRow(row: VaultNavRow) {
  if (row.type == VaultNavRowType.NEW_FOLDER) {
    val k = row.kind!!
    vaultSheet = VaultSheet(VaultSheetKind.NEW_FOLDER, VaultTree.newFolderParent(vaultView, VaultFolders.tree, k), folderKind = k)
    return
  }
  val view = rowView(row) ?: return
  if (view == vaultView && row.chevron) {
    vaultExpanded = VaultTree.toggle(vaultExpanded, row.key)
    return
  }
  if (row.type == VaultNavRowType.FOLDER) openVaultFolder(row.folder!!.id) else goVault(view)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavRow(state: MainState, row: VaultNavRow, expanded: Float) {
  val selected = rowView(row)?.let { it == state.vaultView } ?: false
  val label = navLabel(row)
  val big = row.type == VaultNavRowType.OVERVIEW || row.type == VaultNavRowType.KIND
  val height = if (big) VaultLayout.NAV_ROW else VaultLayout.TREE_ROW
  val rotation by animateFloatAsState(if (row.open) 90f else 0f, tween(220), label = "chevron")
  val content: @Composable () -> Unit = {
    NavRowFrame(selected, height, VaultTree.indent(row.depth), onClick = { state.clickVaultRow(row) }, description = label) {
      when (row.type) {
        VaultNavRowType.OVERVIEW -> Leuchtring(VaultIcons.of(VaultNav.OVERVIEW), 32.dp, iconSize = 16.dp)
        VaultNavRowType.KIND -> Leuchtring(VaultIcons.of(VaultView.of(row.kind!!).nav), 32.dp, iconSize = 16.dp)
        VaultNavRowType.FOLDER -> MainIcon(VaultIcons.Folder, 18.dp, SimpleGo.Gold)
        VaultNavRowType.NEW_FOLDER -> MainIcon(VaultIcons.Plus, 18.dp, SimpleGo.Gold)
      }
      Row(
        Modifier.weight(1f).graphicsLayer { alpha = expanded },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        val color = when {
          row.type == VaultNavRowType.NEW_FOLDER -> SimpleGo.Gold
          selected -> SimpleGo.GoldLight
          else -> SimpleGo.Text
        }
        Text(
          label, Modifier.weight(1f),
          style = sentinelTextStyle(if (big) 15f else 14f, color, if (big) FontWeight.SemiBold else FontWeight.Medium, lineHeight = 20f / 15f),
          maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (row.type != VaultNavRowType.NEW_FOLDER) {
          Text(row.count.toString(), style = sentinelTextStyle(13f, if (selected) SimpleGo.Gold else SimpleGo.Secondary, FontWeight.SemiBold), maxLines = 1)
        }
        Box(Modifier.size(10.dp).graphicsLayer { alpha = if (row.chevron) 1f else 0f }, contentAlignment = Alignment.Center) {
          MainIcon(VaultIcons.Chevron, 10.dp, SimpleGo.Secondary, Modifier.graphicsLayer { rotationZ = rotation })
        }
      }
    }
  }
  when {
    state.collapsed -> TooltipArea(tooltip = { MainTooltip(label) }, delayMillis = 300, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 0.dp))) { content() }
    row.type == VaultNavRowType.FOLDER -> {
      val f = row.folder!!
      VaultMenuBox(listOf(stringResource(MRdesktopMain.strings.sg_vault_menu_delete_folder) to { state.vaultSheet = VaultSheet(VaultSheetKind.DELETE_FOLDER, f.id) }), Modifier) { content() }
    }
    else -> content()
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
