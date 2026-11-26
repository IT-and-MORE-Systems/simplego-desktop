package chat.simplex.common.simplego.desktop.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.Chat
import chat.simplex.common.model.ChatItem
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The dashboard on top of every view of the vault (vault-desktop-v2.dc.html, Briefing Desktop 15,
 * section 4.3), from the real entries ([VaultFigures]): the overview, Photos, Notes, Files, a folder.
 */
@Composable
internal fun VaultDashboard(
  state: MainState, chat: Chat, view: VaultView, entries: List<VaultEntry>, byId: Map<Long, ChatItem>,
  tree: VaultFolderTree, noteFolderId: Long, modifier: Modifier,
) {
  when (view.nav) {
    VaultNav.OVERVIEW -> OverviewDashboard(state, entries, modifier)
    VaultNav.PHOTOS -> PhotosDashboard(chat, VaultContent.of(entries, VaultKind.PHOTO), byId, tree.children(null, noteFolderId, VaultKind.PHOTO).size, modifier)
    VaultNav.NOTES -> NotesDashboard(state, VaultContent.of(entries, VaultKind.NOTE), modifier)
    VaultNav.FILES -> FilesDashboard(VaultContent.of(entries, VaultKind.FILE), modifier)
    VaultNav.FOLDER -> {
      val f = tree.folder(view.folder) ?: return
      FolderDashboard(f, VaultFigures.folder(tree, f.id, entries), modifier)
    }
  }
}

private fun kindColor(k: VaultKind): Color = when (k) {
  VaultKind.PHOTO -> DashboardColors.Parts[0]
  VaultKind.NOTE -> DashboardColors.Parts[1]
  VaultKind.FILE -> DashboardColors.Parts[2]
}

/** "today, 20:40", "yesterday", or the day; [capital] for a figure of its own ("Today"). */
@Composable
private fun dayText(ts: Instant, capital: Boolean): String {
  val zone = TimeZone.currentSystemDefault()
  val local = VaultDates.local(ts, zone).toJavaLocalDateTime()
  return when (VaultDates.day(ts, Clock.System.now(), zone)) {
    VaultDay.TODAY ->
      if (capital) stringResource(MRdesktopMain.strings.sg_vault_d_today)
      else stringResource(MRdesktopMain.strings.sg_vault_d_today_at, local.format(DateTimeFormatter.ofPattern("HH:mm")))
    VaultDay.YESTERDAY -> stringResource(if (capital) MRdesktopMain.strings.sg_main_day_yesterday else MRdesktopMain.strings.sg_vault_d_yesterday)
    VaultDay.THIS_YEAR -> local.format(DateTimeFormatter.ofPattern(stringResource(MRdesktopMain.strings.sg_vault_date_pattern)))
    VaultDay.OLDER -> local.format(DateTimeFormatter.ofPattern(stringResource(MRdesktopMain.strings.sg_vault_date_pattern_year)))
  }
}

private fun size(bytes: Long): String = VaultContent.formatSize(bytes, Locale.getDefault())

/** The big number with its word: "12 entries" (34 and 18). */
@Composable
private fun BigCount(n: Int, word: String) {
  Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(n.toString(), style = sentinelTextStyle(34f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 40f / 34f), maxLines = 1)
    Text(word, Modifier.padding(bottom = 6.dp), style = sentinelTextStyle(18f, DashboardColors.Muted, FontWeight.Medium, lineHeight = 22f / 18f), maxLines = 1)
  }
}

// The overview: the lock, the number of entries, three tiles, the storage per kind

@Composable
private fun OverviewDashboard(state: MainState, entries: List<VaultEntry>, modifier: Modifier) {
  val last = VaultFigures.lastAdded(entries)
  val sub = stringResource(MRdesktopMain.strings.sg_vault_d_encrypted) + "\n" +
    (last?.let { stringResource(MRdesktopMain.strings.sg_vault_d_last_added, dayText(it, capital = false)) } ?: stringResource(MRdesktopMain.strings.sg_vault_d_nothing))
  val storage = VaultFigures.storageByKind(entries)
  Box(modifier.fillMaxWidth().height(208.dp).dashboardSurface().dashboardSheen()) {
    Row(Modifier.offset(x = 28.dp, y = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
      Leuchtring(VaultIcons.LockKey, 72.dp, iconSize = 32.dp)
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BigCount(entries.size, stringResource(MRdesktopMain.strings.sg_vault_d_entries))
        Text(sub, style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f), maxLines = 2)
      }
    }
    Row(Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 28.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      for (k in VaultFolderTree.KIND_ORDER) {
        val label = stringResource(kindLabel(k))
        Column(
          Modifier
            .size(132.dp, 92.dp)
            .dashTile(18f)
            .clickable(role = Role.Button) { state.goVault(VaultView.of(k)) }
            .semantics { contentDescription = label }
            .padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
        ) {
          MainIcon(VaultIcons.of(VaultView.of(k).nav), 18.dp, SimpleGo.Gold)
          Text(entries.count { it.kind == k }.toString(), style = sentinelTextStyle(24f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 24f), maxLines = 1)
          Text(label, style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1)
        }
      }
    }
    Column(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, end = 28.dp, bottom = 26.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      GrowBar(storage.map { it.second }, storage.map { kindColor(it.first) })
      BarLegend(storage.map { (k, b) -> Triple(kindColor(k), stringResource(kindLabel(k)), size(b)) })
    }
  }
}

// Photos: the three newest as a mosaic, the count, the size, the folders

@Composable
private fun PhotosDashboard(chat: Chat, photos: List<VaultEntry>, byId: Map<Long, ChatItem>, folders: Int, modifier: Modifier) {
  val mosaic = VaultFigures.mosaic(photos)
  Row(modifier.fillMaxWidth().height(248.dp).dashboardSurface().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    MosaicTile(chat, mosaic.getOrNull(0), byId, Modifier.weight(2f).fillMaxHeight(), 0)
    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      MosaicTile(chat, mosaic.getOrNull(1), byId, Modifier.weight(1f).fillMaxWidth(), 1)
      MosaicTile(chat, mosaic.getOrNull(2), byId, Modifier.weight(1f).fillMaxWidth(), 2)
    }
    Column(Modifier.weight(1f).fillMaxHeight().dashTile().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
      DashFigure(photos.size.toString(), stringResource(MRdesktopMain.strings.sg_vault_d_photos))
      DashFigure(size(photos.sumOf(VaultFigures::bytes)), stringResource(MRdesktopMain.strings.sg_vault_d_on_laptop))
      DashFigure(folders.toString(), stringResource(MRdesktopMain.strings.sg_vault_d_folders))
    }
  }
}

@Composable
private fun MosaicTile(chat: Chat, e: VaultEntry?, byId: Map<Long, ChatItem>, modifier: Modifier, slot: Long) {
  val item = e?.let { byId[it.id] }
  val image = vaultImage(item)
  val name = e?.let { VaultContent.photoName(it.text, it.fileName) } ?: ""
  Box(
    modifier
      .clip(RoundedCornerShape(16.dp))
      .photoGround(e?.id ?: slot)
      .then(if (e != null) Modifier.clickable(role = Role.Button) { openVaultFile(chat, item) }.semantics { contentDescription = name } else Modifier),
    contentAlignment = Alignment.Center
  ) {
    if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else Leuchtring(VaultIcons.Photo, 40.dp, iconSize = 20.dp)
    if (e != null) {
      Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp).background(Brush.verticalGradient(listOf(Color(0x000A0A0B), Color(0xD90A0A0B)))))
      Text(name, Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 12.dp), style = sentinelTextStyle(12f, SimpleGo.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

// Notes: the last edited note large, the count, the words, the last edit

@Composable
private fun NotesDashboard(state: MainState, notes: List<VaultEntry>, modifier: Modifier) {
  val latest = VaultFigures.lastEdited(notes)
  Row(modifier.fillMaxWidth().height(220.dp).dashboardSurface().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Column(
      Modifier
        .weight(2f)
        .fillMaxHeight()
        .dashTile()
        .then(if (latest != null) Modifier.clickable(role = Role.Button) { state.vaultNote = latest.id } else Modifier)
        .padding(horizontal = 24.dp, vertical = 22.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(stringResource(MRdesktopMain.strings.sg_vault_d_last_edited), style = sentinelTextStyle(12f, SimpleGo.Gold, FontWeight.SemiBold, letterSpacing = 0.8.sp), maxLines = 1)
      if (latest != null) {
        Text(VaultContent.title(latest.text), style = sentinelTextStyle(24f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 30f / 24f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(VaultContent.body(latest.text), style = sentinelTextStyle(15f, DashboardColors.Muted, lineHeight = 22f / 15f), maxLines = 3, overflow = TextOverflow.Ellipsis)
      } else {
        Text(stringResource(MRdesktopMain.strings.sg_vault_empty_notes), style = sentinelTextStyle(15f, DashboardColors.Muted, lineHeight = 22f / 15f))
      }
    }
    Column(Modifier.weight(1f).fillMaxHeight().dashTile().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
      DashFigure(notes.size.toString(), stringResource(MRdesktopMain.strings.sg_vault_d_notes))
      DashFigure(VaultFigures.words(notes).toString(), stringResource(MRdesktopMain.strings.sg_vault_d_words))
      DashFigure(latest?.let { dayText(it.edited, capital = true) } ?: "-", stringResource(MRdesktopMain.strings.sg_vault_d_last_edit))
    }
  }
}

// Files: the count, the size, the largest file, the storage per type

@Composable
private fun FilesDashboard(files: List<VaultEntry>, modifier: Modifier) {
  val total = files.sumOf(VaultFigures::bytes)
  val largest = VaultFigures.largest(files)
  val types = VaultFigures.byType(files)
  val other = stringResource(MRdesktopMain.strings.sg_vault_d_other)
  Column(
    modifier.fillMaxWidth().height(200.dp).dashboardSurface().dashboardSheen().padding(horizontal = 28.dp, vertical = 26.dp),
    verticalArrangement = Arrangement.SpaceBetween
  ) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BigCount(files.size, stringResource(MRdesktopMain.strings.sg_vault_d_files))
        Text(stringResource(MRdesktopMain.strings.sg_vault_d_files_sub, size(total)), style = sentinelTextStyle(14f, SimpleGo.Secondary), maxLines = 1)
      }
      if (largest != null) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(stringResource(MRdesktopMain.strings.sg_vault_d_largest), style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(largest.fileName ?: "", Modifier.widthIn(max = 320.dp), style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(size(largest.size), style = sentinelTextStyle(15f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
          }
        }
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      val colors = listOf(DashboardColors.Parts[0], DashboardColors.Parts[2], DashboardColors.Parts[1], DashboardColors.Parts[3])
      GrowBar(types.map { it.second }, colors)
      BarLegend(types.mapIndexed { i, (t, b) -> Triple(colors[i % colors.size], t ?: other, size(b)) })
    }
  }
}

// A folder: its kind, its name, its items and its subfolders

@Composable
private fun FolderDashboard(f: VaultFolder, figures: Pair<Int, Int>, modifier: Modifier) {
  val kind = f.kind?.let { stringResource(kindLabel(it)).uppercase(Locale.getDefault()) } ?: ""
  Row(
    modifier.fillMaxWidth().height(132.dp).dashboardSurface().dashboardSheen().padding(horizontal = 28.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(20.dp)
  ) {
    Leuchtring(VaultIcons.Folder, 64.dp, iconSize = 28.dp)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(kind, style = sentinelTextStyle(12f, SimpleGo.Gold, FontWeight.SemiBold, letterSpacing = 0.8.sp), maxLines = 1)
      Text(f.name, style = sentinelTextStyle(28f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 34f / 28f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
      FolderFigure(figures.first.toString(), stringResource(MRdesktopMain.strings.sg_vault_d_items))
      FolderFigure(figures.second.toString(), stringResource(MRdesktopMain.strings.sg_vault_d_subfolders))
    }
  }
}

@Composable
private fun FolderFigure(value: String, label: String) {
  Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(value, style = sentinelTextStyle(24f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 24f), maxLines = 1)
    Text(label, style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1)
  }
}
