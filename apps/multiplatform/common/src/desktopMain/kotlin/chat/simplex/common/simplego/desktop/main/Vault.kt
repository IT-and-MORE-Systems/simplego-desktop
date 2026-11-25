package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chat.apiLoadMessages
import chat.simplex.common.views.chatlist.SentinelSegmented
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDateTime
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * The vault's folders in memory: read from [VaultFolderStore] once, every change written back. When
 * the file cannot be opened (no database key kept, another key, a damaged file) the folders are not
 * available and nothing is written.
 */
internal object VaultFolders {
  enum class Status { UNLOADED, READY, LOCKED, UNREADABLE }

  private val store by lazy {
    VaultFolderStore(dataDir, { DatabaseUtils.ksDatabasePassword.get()?.toByteArray(Charsets.UTF_8) })
  }
  var tree by mutableStateOf(VaultFolderTree())
    private set
  var status by mutableStateOf(Status.UNLOADED)
    private set
  private val lock = Mutex()

  suspend fun load() = lock.withLock {
    if (status == Status.READY) return@withLock
    val (t, s) = withContext(Dispatchers.IO) {
      try {
        store.read() to Status.READY
      } catch (e: VaultFolderStoreException) {
        Log.e(TAG, "Vault folders: ${e.message}")
        VaultFolderTree() to (if (e.reason == VaultFolderStoreException.Reason.LOCKED) Status.LOCKED else Status.UNREADABLE)
      }
    }
    tree = t
    status = s
  }

  /** Applies [change] and writes it; false when the folders are not available or the change does not apply. */
  suspend fun change(change: (VaultFolderTree) -> VaultFolderTree?): Boolean = lock.withLock {
    if (status != Status.READY) return@withLock false
    val next = change(tree) ?: return@withLock false
    if (next == tree) return@withLock true
    val ok = withContext(Dispatchers.IO) {
      try {
        store.write(next)
        true
      } catch (e: Exception) {
        Log.e(TAG, "Vault folders: not written: ${e.message}")
        false
      }
    }
    if (ok) tree = next
    ok
  }
}

private object VaultIcons {
  private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) = SentinelIcons.rect(x, y, w, h, r)
  private fun circle(cx: Float, cy: Float, r: Float) = SentinelIcons.circle(cx, cy, r)

  val Lock = SentinelIcon(1.8f, listOf(rect(5f, 10f, 14f, 10f, 2f), "M8 10V7.5a4 4 0 0 1 8 0V10"))
  val Folder = SentinelIcon(1.8f, listOf("M3.5 7.5a2 2 0 0 1 2-2h4l2 2.5h7a2 2 0 0 1 2 2v7.5a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z"))
  val Photo = SentinelIcon(1.8f, listOf(rect(3f, 5f, 18f, 14f, 2f), circle(12f, 11f, 2.5f), "M5 17.5l4-3.5 3 2.5 3-2.5 4 3.5"))
}

private object VaultColors {
  val Card1 = Color(0xFF1A1A1D)
  val Card2 = Color(0xFF141416)
  val Row = Color(0xFF232326)
  val Date = Color(0xFF5C5C62)
  val HeroTop = Color(0xFF1D190E)
  val HeroBottom = Color(0xFF111113)
  val SheetDim = Color(0x99050506)
  val Tones = listOf(
    Color(0xFF2A2416) to Color(0xFF111113),
    Color(0xFF3A321C) to Color(0xFF141416),
    Color(0xFF232326) to Color(0xFF0F0F11),
  )
}

/** The design's slide spring (260, 1). */
private fun <T> slideSpring(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 260f)

/**
 * SimpleGo: the vault (Tresor, Briefing Desktop 12, main-window-desktop-v2.dc.html "Vault (Tresor)
 * in the pane"). It shows the private notes of upstream: text items as notes, images as photos,
 * items with a file as files; the folders are the desktop's own ([VaultFolders]). Header 132 with
 * the title, the lock line and the tabs; a content column of min(900, pane - 96); the composer
 * "Notiz schreiben" with the tray Bild / Datei; sheets, the open note and the opening animation.
 */
@Composable
internal fun BoxScope.VaultPane(state: MainState, chat: Chat, pw: Float, ph: Float) {
  val cInfo = chat.chatInfo as? ChatInfo.Local ?: return
  val noteFolderId = cInfo.apiId
  val col = VaultLayout.columnWidth(pw)
  val composerCol = MainLayout.columnWidth(pw)
  val scope = rememberCoroutineScope()
  val items = remember { chatModel.chatsContext.chatItems }.value.toList()
  val entries = remember(items) { items.mapNotNull { vaultEntry(it) } }
  val byId = remember(items) { items.associateBy { it.id } }
  val folders = VaultFolders.tree
  val foldersReady = VaultFolders.status == VaultFolders.Status.READY

  // All items of the private notes, for the counts and the size; deleted notes leave their folders
  var baseline by remember { mutableStateOf<Set<Long>?>(null) }
  LaunchedEffect(chat.id) {
    VaultFolders.load()
    withContext(Dispatchers.Default) {
      while (isActive) {
        val first = chatModel.chatsContext.chatItems.value.firstOrNull() ?: break
        if (chatModel.chatId.value != chat.id) break
        apiLoadMessages(chatModel.chatsContext, chat.remoteHostId, ChatType.Local, noteFolderId, ChatPagination.Before(first.id, ChatPagination.PRELOAD_COUNT))
        if (chatModel.chatsContext.chatItems.value.firstOrNull()?.id == first.id) break
      }
    }
    val ids = chatModel.chatsContext.chatItems.value.map { it.id }.toSet()
    baseline = ids
    VaultFolders.change { it.prune(ids, noteFolderId) }
  }
  val folderBaseline = remember(foldersReady) { folders.folders.map { it.id }.toSet() }

  var tab by remember { mutableStateOf(VaultTab.ALL) }
  var cur by remember { mutableStateOf<String?>(null) }
  var navDir by remember { mutableStateOf(1) }
  fun goFolder(id: String?, dir: Int) {
    tab = VaultTab.FOLDERS
    cur = id
    navDir = dir
    state.tray = false
  }
  // a folder that was deleted leaves the view on the top level
  LaunchedEffect(folders, cur) { if (cur != null && folders.folder(cur) == null && foldersReady) cur = null }

  // The opening: every time the vault is opened from another chat, and on the lock line
  val animate = DesktopMainWindow.vaultAnimation.state.value
  var doorSeq by remember { mutableStateOf(if (animate) 1 else 0) }
  var revealed by remember { mutableStateOf(!animate) }
  var doorOn by remember { mutableStateOf(false) }
  val door = remember { Animatable(0f) }
  LaunchedEffect(doorSeq) {
    if (doorSeq == 0) return@LaunchedEffect
    revealed = false
    door.snapTo(0f)
    doorOn = true
    launch {
      delay(VaultLayout.REVEAL_MS.toLong())
      revealed = true
    }
    door.animateTo(1f, tween(VaultLayout.DOOR_MS, easing = LinearEasing))
    doorOn = false
  }

  // The vault's parts close when another chat opens
  val noteEdit = remember { NoteEdit() }
  DisposableEffect(Unit) {
    onDispose {
      noteEdit.flush(chat)
      state.vaultSheet = null
      state.vaultNote = null
      state.tray = false
    }
  }

  val lift by animateFloatAsState(if (state.tray) -128f else 0f, MainSprings.tray(), label = "vaultLift")
  val error = stringResource(MRdesktopMain.strings.sg_vault_error)
  // what was added shows: a tab without its kind changes to "Alle", as in the design
  val actions = VaultActions(chat, state, scope, error) { kind -> if (tab != VaultTab.FOLDERS && kind !in VaultContent.sections(tab)) tab = VaultTab.ALL }

  // Content
  Box(Modifier.fillMaxSize().background(SimpleGo.Background).graphicsLayer { translationY = lift.dp.toPx() }) {
    Box(Modifier.padding(top = VaultLayout.HEADER_HEIGHT.dp, bottom = MainLayout.DOCK_HEIGHT.dp).fillMaxSize()) {
      Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.width(col.dp).padding(top = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
          VaultHero(entries, doorSeq, Modifier.mainRise(revealed, VaultLayout.RISE_HERO))
          if (tab != VaultTab.FOLDERS && foldersReady) {
            FolderStrip(folders, noteFolderId, Modifier.mainRise(revealed, VaultLayout.RISE_STRIP), onNew = {
              goFolder(null, 1)
              state.vaultSheet = VaultSheet(VaultSheetKind.NEW_FOLDER, null)
            }) { goFolder(it, 1) }
          }
          if (tab == VaultTab.FOLDERS) {
            FolderView(
              state, chat, folders, noteFolderId, cur, navDir, entries, byId, col, foldersReady, folderBaseline, baseline,
              Modifier.mainRise(revealed, VaultLayout.RISE_STRIP), actions, ::goFolder
            )
          } else {
            val sections = VaultContent.sections(tab)
            val nonEmpty = sections.filter { k -> tab != VaultTab.ALL || entries.any { it.kind == k } }
            if (nonEmpty.isEmpty()) {
              EmptyText(stringResource(MRdesktopMain.strings.sg_vault_empty_all), Modifier.mainRise(revealed, VaultLayout.RISE_SECTIONS[0]))
            }
            for (kind in nonEmpty) {
              val delay = VaultLayout.RISE_SECTIONS[when (kind) { VaultKind.PHOTO -> 0; VaultKind.NOTE -> 1; VaultKind.FILE -> 2 }]
              VaultSection(kind, VaultContent.of(entries, kind), byId, chat, state, col, baseline, actions, Modifier.mainRise(revealed, delay))
            }
          }
        }
      }
    }
  }

  VaultHeader(tab, onTab = { tab = it; state.vaultSheet = null }, onReplay = { if (DesktopMainWindow.vaultAnimation.state.value) doorSeq++ })

  // The composer zone
  Box(
    Modifier
      .align(Alignment.BottomStart)
      .fillMaxWidth()
      .height(MainLayout.DOCK_HEIGHT.dp)
      .background(SimpleGo.Background)
      .drawBehind { drawRect(SimpleGo.Hairline, size = Size(size.width, 1.dp.toPx())) }
  )
  val target = if (tab == VaultTab.FOLDERS) cur else null
  VaultTray(state, chat, composerCol, actions, target)
  VaultComposer(state, composerCol, actions, target)

  VaultNoteView(state, chat, byId, composerCol, ph, noteEdit)
  VaultSheetView(state, chat, folders, noteFolderId, byId, actions) { created, parent ->
    if (parent == cur || tab != VaultTab.FOLDERS) goFolder(parent, 1)
  }
  if (doorOn) VaultDoorLayer(door.value, ph)
}

/** The item as a vault entry, or null for what the vault does not show. */
private fun vaultEntry(ci: ChatItem): VaultEntry? {
  if (ci.meta.itemDeleted != null) return null
  val mc = ci.content.msgContent
  val kind = VaultContent.kind(mc, ci.file != null) ?: return null
  val size = ci.file?.let { realSize(it) } ?: 0L
  return VaultEntry(ci.id, kind, mc?.text ?: ci.text, ci.file?.fileName, size, ci.meta.itemTs)
}

/** The bytes a file takes on this device; its announced size while it is not there. */
private fun realSize(file: CIFile): Long {
  val path = getLoadedFilePath(file) ?: return file.fileSize
  val n = File(path).length()
  return if (n > 0) n else file.fileSize
}

/** What the vault does with its items: save a note or an attachment, edit, delete, move. */
private class VaultActions(val chat: Chat, val state: MainState, val scope: CoroutineScope, val error: String, val showKind: (VaultKind) -> Unit) {
  private val cInfo = chat.chatInfo

  /** Stores what [create] makes in the private notes and puts it into [folder]. */
  fun store(kind: VaultKind, folder: String?, create: suspend () -> List<AChatItem>?) {
    showKind(kind)
    scope.launch {
      val created = withContext(Dispatchers.Default) { create() }
      if (created.isNullOrEmpty()) {
        state.toast.show(error)
        return@launch
      }
      if (folder != null) {
        val ok = VaultFolders.change { t -> created.fold(t) { acc, a -> acc.assign(a.chatItem.id, folder) } }
        if (!ok) state.toast.show(error)
      }
    }
  }

  fun saveNote(text: String, folder: String?) = store(VaultKind.NOTE, folder) { sendComposed(chat, MsgContent.MCText(text), null) }

  fun delete(itemId: Long) {
    scope.launch {
      val deleted = withContext(Dispatchers.Default) {
        chatModel.controller.apiDeleteChatItems(chat.remoteHostId, ChatType.Local, cInfo.apiId, null, listOf(itemId), CIDeleteMode.cidmInternal)
      }
      if (deleted.isNullOrEmpty()) {
        state.toast.show(error)
        return@launch
      }
      for (d in deleted) {
        val to = d.toChatItem
        if (to == null) chatModel.chatsContext.removeChatItem(chat.remoteHostId, cInfo, d.deletedChatItem.chatItem)
        else chatModel.chatsContext.upsertChatItem(chat.remoteHostId, cInfo, to.chatItem)
      }
      VaultFolders.change { it.assign(itemId, null) }
    }
  }

  fun move(itemId: Long, folder: String?) {
    scope.launch { if (!VaultFolders.change { it.assign(itemId, folder) }) state.toast.show(error) }
  }
}

/** The text of an open note while it is edited; saved with upstream's edit of a local item when the note closes. */
private class NoteEdit {
  var id: Long? = null
  var original: String = ""
  var title by mutableStateOf(TextFieldValue(""))
  var body by mutableStateOf(TextFieldValue(""))

  fun start(id: Long, text: String) {
    if (this.id == id) return
    this.id = id
    original = text
    title = TextFieldValue(VaultContent.title(text))
    body = TextFieldValue(VaultContent.body(text))
  }

  fun flush(chat: Chat) {
    val itemId = id ?: return
    val text = VaultContent.noteText(title.text, body.text)
    id = null
    if (text.isBlank() || text == VaultContent.noteText(VaultContent.title(original), VaultContent.body(original))) return
    val cInfo = chat.chatInfo
    withBGApi {
      val updated = chatModel.controller.apiUpdateChatItem(chat.remoteHostId, ChatType.Local, cInfo.apiId, null, itemId, UpdatedMessage(MsgContent.MCText(text), emptyMap()))
      if (updated != null) withContext(Dispatchers.Main) { chatModel.chatsContext.upsertChatItem(chat.remoteHostId, cInfo, updated.chatItem) }
    }
  }
}

// The header

@Composable
private fun BoxScope.VaultHeader(tab: VaultTab, onTab: (VaultTab) -> Unit, onReplay: () -> Unit) {
  val replay = stringResource(MRdesktopMain.strings.sg_vault_replay)
  Column(
    Modifier
      .align(Alignment.TopStart)
      .fillMaxWidth()
      .height(VaultLayout.HEADER_HEIGHT.dp)
      .background(SimpleGo.Background)
      .drawBehind { drawRect(SimpleGo.Hairline, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) },
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Column(Modifier.height(72.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(stringResource(MR.strings.sx_vault), style = sentinelTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f, align = TextAlign.Center), maxLines = 1)
      Row(
        Modifier
          .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onReplay)
          .semantics { contentDescription = replay },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
      ) {
        MainIcon(VaultIcons.Lock, 12.dp, SimpleGo.Gold)
        Text(stringResource(MRdesktopMain.strings.sg_vault_lock_line), style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f), maxLines = 1)
      }
    }
    Box(Modifier.width(VaultLayout.TABS_WIDTH.dp)) {
      SentinelSegmented(
        options = listOf(
          stringResource(MRdesktopMain.strings.sg_vault_tab_all),
          stringResource(MRdesktopMain.strings.sg_vault_tab_notes),
          stringResource(MRdesktopMain.strings.sg_vault_tab_photos),
          stringResource(MRdesktopMain.strings.sg_vault_tab_files),
          stringResource(MRdesktopMain.strings.sg_vault_tab_folders),
        ),
        selected = tab.ordinal,
        description = stringResource(MRdesktopMain.strings.sg_vault_tabs)
      ) { onTab(VaultTab.entries[it]) }
    }
  }
}

// The hero card

@Composable
private fun VaultHero(entries: List<VaultEntry>, doorSeq: Int, modifier: Modifier) {
  val counts = VaultContent.counts(entries)
  val total = entries.size
  val sheen = remember { Animatable(0f) }
  LaunchedEffect(doorSeq) {
    sheen.snapTo(0f)
    delay(1700)
    sheen.animateTo(1f, tween(1400, easing = LinearEasing))
  }
  val shape = RoundedCornerShape(22.dp)
  Row(
    modifier
      .fillMaxWidth()
      .clip(shape)
      .drawBehind { drawHeroGround() }
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(SimpleGo.DiscTop, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(22.dp.toPx() - w / 2), style = Stroke(w))
      }
      .drawBehind { drawSheen(sheen.value) }
      .padding(horizontal = 22.dp, vertical = 20.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    Leuchtring(VaultIcons.Lock, 56.dp, iconSize = 26.dp)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(plural(total, MRdesktopMain.strings.sg_vault_entries_one, MRdesktopMain.strings.sg_vault_entries), style = sentinelTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f), maxLines = 1)
      val line = listOf(
        plural(counts.getValue(VaultKind.NOTE), MRdesktopMain.strings.sg_vault_notes_one, MRdesktopMain.strings.sg_vault_notes),
        plural(counts.getValue(VaultKind.PHOTO), MRdesktopMain.strings.sg_vault_photos_one, MRdesktopMain.strings.sg_vault_photos),
        plural(counts.getValue(VaultKind.FILE), MRdesktopMain.strings.sg_vault_files_one, MRdesktopMain.strings.sg_vault_files),
      ).joinToString(" · ")
      Text(line, style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 19f / 14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(VaultContent.formatSize(VaultContent.sizeUsed(entries), Locale.getDefault()), style = sentinelTextStyle(19f, SimpleGo.Gold, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 24f / 19f), maxLines = 1)
      Text(stringResource(MRdesktopMain.strings.sg_vault_used), style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 15f / 12f), maxLines = 1)
    }
  }
}

/** radial-gradient(120% 140% at 50% 0%, #1D190E 0%, #111113 70%) */
private fun DrawScope.drawHeroGround() {
  drawRect(VaultColors.HeroBottom)
  val rx = size.width * 1.2f
  val ry = size.height * 1.4f
  val brush = Brush.radialGradient(0f to VaultColors.HeroTop, 0.7f to VaultColors.HeroBottom, 1f to VaultColors.HeroBottom, center = Offset(size.width / 2, 0f), radius = ry)
  scale(rx / ry, 1f, Offset(size.width / 2, 0f)) {
    drawRect(brush, Offset(size.width / 2 - ry, 0f), Size(2 * ry, size.height))
  }
}

/** vg-sheen: a band of light 90 wide in the middle, widening to 8 times, in and out once. */
private fun DrawScope.drawSheen(p: Float) {
  if (p <= 0f || p >= 1f) return
  val e = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
  val sx = 0.2f + 7.8f * e.transform(p)
  val a = if (p < 0.3f) e.transform(p / 0.3f) else 1f - e.transform((p - 0.3f) / 0.7f)
  val w = 90.dp.toPx()
  val glint = SimpleGo.Glint
  scale(sx, 1f, Offset(size.width / 2, size.height / 2)) {
    drawRect(
      Brush.horizontalGradient(listOf(glint.copy(alpha = 0f), glint.copy(alpha = 0.10f * a), glint.copy(alpha = 0f)), startX = size.width / 2 - w / 2, endX = size.width / 2 + w / 2),
      Offset(size.width / 2 - w / 2, 0f), Size(w, size.height)
    )
  }
}

@Composable
private fun plural(n: Int, one: StringResource, many: StringResource): String =
  if (n == 1) stringResource(one, n) else stringResource(many, n)

// The folder strip and the folder view

@Composable
private fun FolderStrip(tree: VaultFolderTree, noteFolderId: Long, modifier: Modifier, onNew: () -> Unit, onOpen: (String) -> Unit) {
  Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      Modifier
        .height(40.dp)
        .clip(RoundedCornerShape(12.dp))
        .dashedBorder(SimpleGo.Gold, 12f)
        .clickable(role = Role.Button, onClick = onNew)
        .padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      MainIcon(MainIcons.Plus, 14.dp, SimpleGo.Gold)
      Text(stringResource(MRdesktopMain.strings.sg_vault_new_folder), style = sentinelTextStyle(14f, SimpleGo.Gold, FontWeight.Medium), maxLines = 1)
    }
    for (f in tree.children(null, noteFolderId)) {
      Row(
        Modifier
          .height(40.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(SimpleGo.Surface)
          .clickable(role = Role.Button) { onOpen(f.id) }
          .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        MainIcon(VaultIcons.Folder, 18.dp, SimpleGo.Gold)
        Text(f.name, style = sentinelTextStyle(14f, MainColors.TileText, FontWeight.Medium), maxLines = 1)
        Text(tree.count(f.id).toString(), style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1)
      }
    }
  }
}

@Composable
private fun FolderView(
  state: MainState, chat: Chat, tree: VaultFolderTree, noteFolderId: Long, cur: String?, navDir: Int,
  entries: List<VaultEntry>, byId: Map<Long, ChatItem>, col: Float, ready: Boolean, folderBaseline: Set<String>, baseline: Set<Long>?,
  modifier: Modifier, actions: VaultActions, goFolder: (String?, Int) -> Unit,
) {
  if (!ready) {
    val text = stringResource(
      if (VaultFolders.status == VaultFolders.Status.UNREADABLE) MRdesktopMain.strings.sg_vault_folders_unreadable else MRdesktopMain.strings.sg_vault_folders_locked
    )
    if (VaultFolders.status != VaultFolders.Status.UNLOADED) EmptyText(text, modifier)
    return
  }
  key(cur) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, slideSpring()) }
    Column(
      modifier.graphicsLayer {
        translationX = navDir * 48.dp.toPx() * (1f - p.value)
        alpha = p.value.coerceIn(0f, 1f)
      },
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // the path
      val chain = listOf<VaultFolder?>(null) + tree.path(cur)
      val pathLabel = stringResource(MRdesktopMain.strings.sg_vault_folder_path)
      Row(Modifier.heightIn(min = 28.dp).semantics { contentDescription = pathLabel }, verticalAlignment = Alignment.CenterVertically) {
        chain.forEachIndexed { i, f ->
          val last = i == chain.size - 1
          Text(
            f?.name ?: stringResource(MR.strings.sx_vault),
            Modifier
              .clickable(enabled = !last, role = Role.Button) { goFolder(f?.id, -1) }
              .padding(horizontal = 2.dp, vertical = 4.dp),
            style = sentinelTextStyle(if (last) 17f else 14f, if (last) SimpleGo.Text else SimpleGo.Gold, FontWeight.SemiBold),
            maxLines = 1
          )
          if (!last) ChevronRight(Modifier.padding(horizontal = 4.dp))
        }
      }
      // the subfolders and "Neuer Ordner"
      val cols = VaultLayout.folderColumns(col)
      val subs = tree.children(cur, noteFolderId)
      val cells: List<VaultFolder?> = subs + listOf(null)
      for (row in cells.chunked(cols)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          for (f in row) {
            Box(Modifier.weight(1f)) {
              if (f == null) NewFolderTile { state.vaultSheet = VaultSheet(VaultSheetKind.NEW_FOLDER, cur) }
              else FolderTile(state, tree, f, fresh = f.id !in folderBaseline) { goFolder(f.id, 1) }
            }
          }
          repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
      // the folder's items
      if (cur != null) {
        val ids = tree.itemsIn(cur)
        val inside = entries.filter { it.id in ids }.sortedByDescending { it.ts }
        if (inside.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(stringResource(MRdesktopMain.strings.sg_vault_section_content), inside.size)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SimpleGo.Surface)) {
              inside.forEachIndexed { i, e ->
                FolderItemRow(state, chat, e, byId[e.id], first = i == 0, fresh = baseline != null && e.id !in baseline, actions)
              }
            }
          }
        } else if (subs.isEmpty()) {
          EmptyText(stringResource(MRdesktopMain.strings.sg_vault_folder_empty))
        }
      }
    }
  }
}

@Composable
private fun ChevronRight(modifier: Modifier = Modifier) {
  Canvas(modifier.size(8.dp, 12.dp)) {
    val s = 1.dp.toPx()
    val path = Path().apply { moveTo(1.5f * s, 1.5f * s); lineTo(6f * s, 6f * s); lineTo(1.5f * s, 10.5f * s) }
    drawPath(path, VaultColors.Date, style = Stroke(1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
  }
}

@Composable
private fun FolderTile(state: MainState, tree: VaultFolderTree, f: VaultFolder, fresh: Boolean, onOpen: () -> Unit) {
  val count = tree.count(f.id)
  VaultMenuBox(
    listOf(stringResource(MRdesktopMain.strings.sg_vault_menu_delete_folder) to { state.vaultSheet = VaultSheet(VaultSheetKind.DELETE_FOLDER, f.id) }),
    Modifier.vaultEnter(fresh)
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        .height(VaultLayout.FOLDER_HEIGHT.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(Brush.verticalGradient(listOf(VaultColors.Card1, VaultColors.Card2)))
        .clickable(role = Role.Button, onClick = onOpen)
        .padding(10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) {
      Leuchtring(VaultIcons.Folder, 48.dp, iconSize = 24.dp)
      Text(f.name, style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 15f, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(plural(count, MRdesktopMain.strings.sg_vault_folder_count_one, MRdesktopMain.strings.sg_vault_folder_count), style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f), maxLines = 1)
    }
  }
}

@Composable
private fun NewFolderTile(onClick: () -> Unit) {
  Column(
    Modifier
      .fillMaxWidth()
      .height(VaultLayout.FOLDER_HEIGHT.dp)
      .clip(RoundedCornerShape(16.dp))
      .dashedBorder(SimpleGo.Gold, 16f)
      .clickable(role = Role.Button, onClick = onClick),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
  ) {
    Leuchtring(MainIcons.Plus, 46.dp, iconSize = 18.dp)
    Text(stringResource(MRdesktopMain.strings.sg_vault_new_folder), style = sentinelTextStyle(14f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
  }
}

@Composable
private fun FolderItemRow(state: MainState, chat: Chat, e: VaultEntry, item: ChatItem?, first: Boolean, fresh: Boolean, actions: VaultActions) {
  val badge = when (e.kind) {
    VaultKind.NOTE -> "TXT"
    VaultKind.PHOTO -> "IMG"
    VaultKind.FILE -> VaultContent.badge(e.fileName)
  }
  val title = when (e.kind) {
    VaultKind.NOTE -> VaultContent.title(e.text)
    VaultKind.PHOTO -> VaultContent.photoName(e.text, e.fileName)
    VaultKind.FILE -> e.fileName ?: ""
  }
  val kind = stringResource(
    when (e.kind) {
      VaultKind.NOTE -> MRdesktopMain.strings.sg_vault_kind_note
      VaultKind.PHOTO -> MRdesktopMain.strings.sg_vault_kind_photo
      VaultKind.FILE -> MRdesktopMain.strings.sg_vault_kind_file
    }
  )
  EntryRow(state, e, badge, title, kind, first, fresh, actions) { openEntry(state, chat, e, item) }
}

private fun openEntry(state: MainState, chat: Chat, e: VaultEntry, item: ChatItem?) {
  if (e.kind == VaultKind.NOTE) state.vaultNote = e.id else openOrReceive(chat, item?.file)
}

@Composable
private fun EntryRow(state: MainState, e: VaultEntry, badge: String, title: String, meta: String, first: Boolean, fresh: Boolean, actions: VaultActions, onOpen: () -> Unit) {
  VaultMenuBox(entryMenu(state, e), Modifier.vaultEnter(fresh)) {
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = 60.dp)
        .drawBehind { if (!first) drawRect(VaultColors.Row, size = Size(size.width, 1.dp.toPx())) }
        .clickable(role = Role.Button, onClick = onOpen)
        .padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(SimpleGo.DiscTop), contentAlignment = Alignment.Center) {
        Text(badge, style = sentinelTextStyle(10f, SimpleGo.Gold, FontWeight.SemiBold, SpaceGrotesk, letterSpacing = 0.4.sp, align = TextAlign.Center), maxLines = 1)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = sentinelTextStyle(15f, SimpleGo.Text, lineHeight = 20f / 15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(meta, style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f), maxLines = 1)
      }
    }
  }
}

@Composable
private fun entryMenu(state: MainState, e: VaultEntry): List<Pair<String, () -> Unit>> {
  val move = stringResource(MRdesktopMain.strings.sg_vault_menu_move)
  val delete = stringResource(MRdesktopMain.strings.sg_vault_menu_delete)
  return buildList {
    if (VaultFolders.status == VaultFolders.Status.READY) add(move to { state.vaultSheet = VaultSheet(VaultSheetKind.MOVE_ITEM, itemId = e.id) })
    add(delete to { state.vaultSheet = VaultSheet(VaultSheetKind.DELETE_ITEM, itemId = e.id) })
  }
}

// The sections: photos, notes, files

@Composable
private fun SectionHeader(label: String, count: Int) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, letterSpacing = 0.6.sp), maxLines = 1)
    Box(Modifier.defaultMinSize(minWidth = 22.dp).height(20.dp).clip(RoundedCornerShape(10.dp)).background(SimpleGo.DiscTop).padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
      Text(count.toString(), style = sentinelTextStyle(12f, SimpleGo.Gold, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
    }
  }
}

@Composable
private fun EmptyText(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier.fillMaxWidth().padding(top = 4.dp), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 19f / 13f, align = TextAlign.Center))
}

@Composable
private fun VaultSection(
  kind: VaultKind, list: List<VaultEntry>, byId: Map<Long, ChatItem>, chat: Chat, state: MainState, col: Float, baseline: Set<Long>?,
  actions: VaultActions, modifier: Modifier,
) {
  val label = stringResource(
    when (kind) {
      VaultKind.PHOTO -> MRdesktopMain.strings.sg_vault_section_photos
      VaultKind.NOTE -> MRdesktopMain.strings.sg_vault_section_notes
      VaultKind.FILE -> MRdesktopMain.strings.sg_vault_section_files
    }
  )
  Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    SectionHeader(label, list.size)
    if (list.isEmpty()) {
      EmptyText(
        stringResource(
          when (kind) {
            VaultKind.PHOTO -> MRdesktopMain.strings.sg_vault_empty_photos
            VaultKind.NOTE -> MRdesktopMain.strings.sg_vault_empty_notes
            VaultKind.FILE -> MRdesktopMain.strings.sg_vault_empty_files
          }
        )
      )
      return@Column
    }
    fun fresh(e: VaultEntry) = baseline != null && e.id !in baseline
    when (kind) {
      VaultKind.PHOTO -> Grid(list, VaultLayout.photoColumns(col)) { e -> PhotoTile(state, chat, e, byId[e.id], fresh(e)) }
      VaultKind.NOTE -> Grid(list, VaultLayout.noteColumns(col)) { e -> NoteCard(state, e, fresh(e)) }
      VaultKind.FILE -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SimpleGo.Surface)) {
        list.forEachIndexed { i, e ->
          val meta = VaultContent.formatSize(e.size, Locale.getDefault()) + " · " + vaultDate(e.ts, short = true)
          EntryRow(state, e, VaultContent.badge(e.fileName), e.fileName ?: "", meta, first = i == 0, fresh = fresh(e), actions) { openOrReceive(chat, byId[e.id]?.file) }
        }
      }
    }
  }
}

@Composable
private fun Grid(list: List<VaultEntry>, cols: Int, cell: @Composable (VaultEntry) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    for (row in list.chunked(cols)) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (e in row) Box(Modifier.weight(1f)) { cell(e) }
        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
}

@Composable
private fun PhotoTile(state: MainState, chat: Chat, e: VaultEntry, item: ChatItem?, fresh: Boolean) {
  val file = item?.file
  val preview = (item?.content?.msgContent as? MsgContent.MCImage)?.image
  val image by produceState<ImageBitmap?>(null, file?.fileId, file?.loaded, preview) {
    value = preview?.let { p -> try { base64ToBitmap(p) } catch (e: Exception) { null } }
    withContext(Dispatchers.IO) { getLoadedImage(file)?.first }?.let { value = it }
  }
  val name = VaultContent.photoName(e.text, e.fileName)
  VaultMenuBox(entryMenu(state, e), Modifier.vaultEnter(fresh)) {
    Box(
      Modifier
        .fillMaxWidth()
        .aspectRatio(1f)
        .clip(RoundedCornerShape(14.dp))
        .drawBehind {
          val (a, b) = VaultColors.Tones[(e.id % 3).toInt()]
          drawRect(Brush.radialGradient(0f to a, 0.75f to b, 1f to b, center = Offset(size.width / 2, size.height * 0.38f), radius = size.maxDimension * 0.75f))
        }
        .clickable(role = Role.Button) { openOrReceive(chat, file) }
        .semantics { contentDescription = name },
      contentAlignment = Alignment.Center
    ) {
      val img = image
      if (img != null) {
        Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xB30A0A0B))))
      } else {
        Leuchtring(VaultIcons.Photo, 50.dp, iconSize = 24.dp)
      }
      Text(
        name,
        Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
        style = sentinelTextStyle(12f, MainColors.TileText, lineHeight = 15f / 12f, align = TextAlign.Center),
        maxLines = 1, overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun NoteCard(state: MainState, e: VaultEntry, fresh: Boolean) {
  VaultMenuBox(entryMenu(state, e), Modifier.vaultEnter(fresh)) {
    Column(
      Modifier
        .fillMaxWidth()
        .height(VaultLayout.NOTE_HEIGHT.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(Brush.verticalGradient(listOf(VaultColors.Card1, VaultColors.Card2)))
        .clickable(role = Role.Button) { state.vaultNote = e.id }
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Text(VaultContent.title(e.text), style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      // the body takes the room between the title and the date, three lines at most
      Text(VaultContent.body(e.text), Modifier.weight(1f), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f), maxLines = 3, overflow = TextOverflow.Ellipsis)
      Text(vaultDate(e.ts), style = sentinelTextStyle(11f, VaultColors.Date, lineHeight = 14f / 11f), maxLines = 1)
    }
  }
}

/** "Heute, 09:20", "Gestern", "18.11." (with the year when it is not this year). */
@Composable
private fun vaultDate(ts: Instant, short: Boolean = false): String {
  val zone = TimeZone.currentSystemDefault()
  val local = VaultDates.local(ts, zone).toJavaLocalDateTime()
  return when (VaultDates.day(ts, Clock.System.now(), zone)) {
    VaultDay.TODAY -> if (short) local.format(DateTimeFormatter.ofPattern(stringResource(MRdesktopMain.strings.sg_vault_date_pattern))) else stringResource(MRdesktopMain.strings.sg_vault_today, local.format(DateTimeFormatter.ofPattern("HH:mm")))
    VaultDay.YESTERDAY -> stringResource(MRdesktopMain.strings.sg_main_day_yesterday)
    VaultDay.THIS_YEAR -> local.format(DateTimeFormatter.ofPattern(stringResource(MRdesktopMain.strings.sg_vault_date_pattern)))
    VaultDay.OLDER -> local.format(DateTimeFormatter.ofPattern(stringResource(MRdesktopMain.strings.sg_vault_date_pattern_year)))
  }
}

/** New folders and items rise in with the spring "card": from 20 lower, at 92 %, invisible. */
@Composable
private fun Modifier.vaultEnter(fresh: Boolean): Modifier {
  val p = remember { Animatable(if (fresh) 0f else 1f) }
  LaunchedEffect(Unit) { if (p.value < 1f) p.animateTo(1f, MainSprings.card()) }
  return graphicsLayer {
    val v = p.value
    translationY = (1f - v) * 20.dp.toPx()
    val s = 0.92f + 0.08f * v
    scaleX = s
    scaleY = s
    alpha = v.coerceIn(0f, 1f)
  }
}

private fun Modifier.dashedBorder(color: Color, radius: Float): Modifier = drawBehind {
  val w = 2.dp.toPx()
  drawRoundRect(
    color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(radius.dp.toPx() - w / 2),
    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
  )
}

/** A right click opens the item's menu (move, delete) at the pointer. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun VaultMenuBox(actions: List<Pair<String, () -> Unit>>, modifier: Modifier, content: @Composable () -> Unit) {
  var open by remember { mutableStateOf(false) }
  var at by remember { mutableStateOf(DpOffset.Zero) }
  val density = LocalDensity.current
  Box(
    modifier.onPointerEvent(PointerEventType.Press) { ev ->
      if (ev.buttons.isSecondaryPressed && actions.isNotEmpty()) {
        val pos = ev.changes.first().position
        at = with(density) { DpOffset(pos.x.toDp(), pos.y.toDp()) }
        open = true
      }
    }
  ) {
    content()
    Box(Modifier.offset(at.x, at.y).size(0.dp)) {
      MaterialTheme(colors = MaterialTheme.colors.copy(surface = SimpleGo.Surface)) {
        DropdownMenu(open, { open = false }, Modifier.background(SimpleGo.Surface)) {
          for ((label, act) in actions) {
            DropdownMenuItem({
              open = false
              act()
            }) {
              Text(label, style = sentinelTextStyle(14f, SimpleGo.Text))
            }
          }
        }
      }
    }
  }
}

// The composer and its tray

@Composable
private fun BoxScope.VaultComposer(state: MainState, col: Float, actions: VaultActions, folder: String?) {
  var draft by remember { mutableStateOf(TextFieldValue("")) }
  val hasDraft = draft.text.isNotBlank()
  val plusRotation by animateFloatAsState(if (state.tray) 45f else 0f, MainSprings.tray(), label = "vaultPlus")
  val sendBg by animateColorAsState(if (hasDraft) SimpleGo.Gold else SimpleGo.DiscTop, tween(200), label = "vaultSendBg")
  fun save() {
    val text = draft.text.trim()
    if (text.isEmpty()) return
    draft = TextFieldValue("")
    state.tray = false
    actions.saveNote(text, folder)
  }
  val plusLabel = stringResource(if (state.tray) MRdesktopMain.strings.sg_vault_add_close else MRdesktopMain.strings.sg_vault_add_open)
  val saveLabel = stringResource(MRdesktopMain.strings.sg_vault_save)
  val placeholder = stringResource(MRdesktopMain.strings.sg_vault_composer)
  Row(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = 24.dp)
      .width(col.dp)
      .heightIn(min = 52.dp)
      .clip(RoundedCornerShape(14.dp, 14.dp, 26.dp, 26.dp))
      .background(SimpleGo.Surface)
      .padding(6.dp),
    verticalAlignment = Alignment.Bottom,
    horizontalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Box(
      Modifier.size(40.dp).clip(CircleShape).background(SimpleGo.DiscTop)
        .clickable(role = Role.Button) { state.tray = !state.tray }
        .semantics { contentDescription = plusLabel },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(MainIcons.Plus, 18.dp, SimpleGo.Gold, Modifier.graphicsLayer { rotationZ = plusRotation })
    }
    Box(Modifier.weight(1f).heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
      val style = sentinelTextStyle(16f, SimpleGo.Text)
      if (draft.text.isEmpty()) Text(placeholder, style = style.copy(color = SimpleGo.Secondary), maxLines = 1)
      BasicTextField(
        draft,
        { draft = it },
        Modifier
          .fillMaxWidth()
          .padding(vertical = 9.dp)
          .semantics { contentDescription = placeholder }
          .onFocusChanged { if (it.isFocused) state.tray = false }
          .onPreviewKeyEvent { e ->
            if (e.key == Key.Enter && e.type == KeyEventType.KeyDown) {
              if (e.isShiftPressed) {
                val t = draft.text
                val sel = draft.selection
                draft = TextFieldValue(t.substring(0, sel.min) + "\n" + t.substring(sel.max), TextRange(sel.min + 1))
              } else {
                save()
              }
              true
            } else false
          },
        textStyle = style,
        maxLines = 6,
        cursorBrush = SolidColor(SimpleGo.Gold)
      )
    }
    Box(
      Modifier.size(40.dp).clip(CircleShape).background(sendBg)
        .clickable(role = Role.Button) { save() }
        .semantics { contentDescription = saveLabel },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(MainIcons.Send, 18.dp, if (hasDraft) SimpleGo.OnGold else SimpleGo.Gold.copy(alpha = 0.45f))
    }
  }
}

@Composable
private fun BoxScope.VaultTray(state: MainState, chat: Chat, col: Float, actions: VaultActions, folder: String?) {
  val y by animateFloatAsState(if (state.tray) 0f else 1f, MainSprings.tray(), label = "vaultTrayY")
  val currentFolder by rememberUpdatedState(folder)
  val imageLauncher = rememberFileChooserLauncher(true, chat.id) { uri ->
    if (uri != null) {
      // upstream stores the image under a new name (IMG_<time>): the chosen file's name is kept as its caption
      actions.store(VaultKind.PHOTO, currentFolder) { sendImage(chat, uri, File(uri).nameWithoutExtension) }
    }
  }
  val fileLauncher = rememberFileChooserLauncher(true, chat.id) { uri ->
    if (uri != null) {
      actions.store(VaultKind.FILE, currentFolder) { sendFile(chat, uri) }
    }
  }
  if (y >= 1f && !state.tray) return
  // the chooser waits for the user after the tray has closed: it runs in the vault's scope, not the tray's
  val scope = actions.scope
  val tiles = listOf<Triple<SentinelIcon, String, () -> Unit>>(
    Triple(MainIcons.Image, stringResource(MRdesktopMain.strings.sg_main_attach_image)) { state.tray = false; scope.launch { imageLauncher.launch("image/*") } },
    Triple(MainIcons.File, stringResource(MRdesktopMain.strings.sg_main_attach_file)) { state.tray = false; scope.launch { fileLauncher.launch("*/*") } },
  )
  Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 50.dp).width(col.dp).height(168.dp).clip(RoundedCornerShape(24.dp, 24.dp, 0.dp, 0.dp))) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { translationY = y * size.height }
        .clip(RoundedCornerShape(24.dp, 24.dp, 20.dp, 20.dp))
        .background(SimpleGo.Sheet)
        .drawBehind {
          val w = 2.dp.toPx()
          drawRoundRect(SimpleGo.DiscTop, Offset(w / 2, w / 2), Size(size.width - w, size.height + 24.dp.toPx()), CornerRadius(24.dp.toPx()), style = Stroke(w))
        }
        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 42.dp)
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.forEachIndexed { i, (icon, label, action) ->
          Column(
            Modifier
              .weight(1f)
              .mainRise(state.tray, 60 + i * 30)
              .height(96.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(SimpleGo.Surface)
              .clickable(role = Role.Button, onClick = action)
              .padding(top = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Leuchtring(icon, 42.dp, iconSize = 20.dp)
            Text(label, style = sentinelTextStyle(13f, MainColors.TileText, FontWeight.Medium))
          }
        }
      }
    }
  }
}

// The open note

@Composable
private fun BoxScope.VaultNoteView(state: MainState, chat: Chat, byId: Map<Long, ChatItem>, col: Float, ph: Float, edit: NoteEdit) {
  val openId = state.vaultNote
  var shownId by remember { mutableStateOf<Long?>(null) }
  // the note that closes is saved, and its text stays while it slides out
  LaunchedEffect(openId) {
    if (openId == null || openId != edit.id) edit.flush(chat)
    if (openId != null) {
      shownId = openId
      byId[openId]?.let { edit.start(openId, it.content.msgContent?.text ?: it.text) }
    }
  }
  val y by animateFloatAsState(if (openId != null) 0f else 1f, slideSpring(), label = "noteY")
  if (y >= 1f && openId == null) return
  val item = shownId?.let { byId[it] } ?: return
  val close = stringResource(MRdesktopMain.strings.sg_vault_note_close)
  val titleHint = stringResource(MRdesktopMain.strings.sg_vault_note_title_hint)
  val bodyHint = stringResource(MRdesktopMain.strings.sg_vault_note_body_hint)
  Column(
    Modifier
      .matchParentSize()
      .graphicsLayer { translationY = y * ph.dp.toPx() }
      .background(SimpleGo.Background)
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = openId != null) {}
  ) {
    Box(
      Modifier
        .fillMaxWidth()
        .height(VaultLayout.NOTE_BAR.dp)
        .drawBehind { drawRect(SimpleGo.Hairline, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
    ) {
      Box(
        Modifier
          .offset(x = 20.dp, y = 14.dp)
          .size(44.dp)
          .clip(CircleShape)
          .clickable(role = Role.Button) { state.vaultNote = null }
          .semantics { contentDescription = close },
        contentAlignment = Alignment.Center
      ) {
        Canvas(Modifier.size(20.dp, 12.dp)) {
          val s = 1.dp.toPx()
          val path = Path().apply { moveTo(2 * s, 2 * s); lineTo(10 * s, 10 * s); lineTo(18 * s, 2 * s) }
          drawPath(path, SimpleGo.Gold, style = Stroke(2.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
      }
      Text(
        vaultDate(item.meta.itemTs),
        Modifier.fillMaxWidth().offset(y = 28.dp),
        style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, align = TextAlign.Center),
        maxLines = 1
      )
    }
    Column(
      Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Column(Modifier.width(col.dp).padding(top = 40.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val titleStyle = sentinelTextStyle(32f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 38f / 32f)
        Box {
          if (edit.title.text.isEmpty()) Text(titleHint, style = titleStyle.copy(color = SimpleGo.Secondary))
          BasicTextField(edit.title, { edit.title = it }, Modifier.fillMaxWidth().semantics { contentDescription = titleHint }, textStyle = titleStyle, singleLine = true, cursorBrush = SolidColor(SimpleGo.Gold))
        }
        val bodyStyle = sentinelTextStyle(17f, MainColors.TileText, lineHeight = 26f / 17f)
        Box {
          if (edit.body.text.isEmpty()) Text(bodyHint, style = bodyStyle.copy(color = SimpleGo.Secondary))
          BasicTextField(edit.body, { edit.body = it }, Modifier.fillMaxWidth().semantics { contentDescription = bodyHint }, textStyle = bodyStyle, cursorBrush = SolidColor(SimpleGo.Gold))
        }
      }
    }
  }
}

// The sheets: new folder, delete a folder or an item, move an item

@Composable
private fun BoxScope.VaultSheetView(
  state: MainState, chat: Chat, tree: VaultFolderTree, noteFolderId: Long, byId: Map<Long, ChatItem>, actions: VaultActions,
  onCreated: (String, String?) -> Unit,
) {
  val sheet = state.vaultSheet
  var shown by remember { mutableStateOf<VaultSheet?>(null) }
  if (sheet != null) shown = sheet
  val p by animateFloatAsState(if (sheet != null) 1f else 0f, slideSpring(), label = "sheet")
  val dim by animateFloatAsState(if (sheet != null) 1f else 0f, tween(220), label = "sheetDim")
  if (dim <= 0f && sheet == null) return
  val s = shown ?: return
  val scope = rememberCoroutineScope()
  val cancel = stringResource(MRdesktopMain.strings.sg_vault_cancel)
  fun close() {
    state.vaultSheet = null
  }
  Box(
    Modifier
      .matchParentSize()
      .graphicsLayer { alpha = dim }
      .background(VaultColors.SheetDim)
      .clickable(enabled = sheet != null, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { close() }
      .semantics { contentDescription = cancel }
  )
  Column(
    Modifier
      .align(Alignment.Center)
      .width(VaultLayout.SHEET_WIDTH.dp)
      .graphicsLayer {
        translationY = (1f - p) * 40.dp.toPx()
        alpha = if (sheet != null) p.coerceIn(0f, 1f) else dim
      }
      .clip(RoundedCornerShape(24.dp))
      .background(SimpleGo.Sheet)
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(SimpleGo.DiscTop, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(24.dp.toPx() - w / 2), style = Stroke(w))
      }
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
      .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    val item = s.itemId?.let { byId[it] }
    val entry = item?.let { vaultEntry(it) }
    val itemTitle = when (entry?.kind) {
      VaultKind.NOTE -> VaultContent.title(entry.text)
      VaultKind.PHOTO -> VaultContent.photoName(entry.text, entry.fileName)
      VaultKind.FILE -> entry.fileName ?: ""
      null -> ""
    }
    when (s.kind) {
      VaultSheetKind.NEW_FOLDER -> {
        val where = tree.folder(s.folderId)?.name ?: stringResource(MR.strings.sx_vault)
        SheetHead(VaultIcons.Folder, stringResource(MRdesktopMain.strings.sg_vault_new_folder), stringResource(MRdesktopMain.strings.sg_vault_sheet_in, where))
        var name by remember(s) { mutableStateOf(TextFieldValue("")) }
        val focus = remember { FocusRequester() }
        var focused by remember(s) { mutableStateOf(false) }
        // the click on the tile that opened the sheet may take the focus back: for a second the field asks again whenever it lost it
        LaunchedEffect(s) {
          if (sheet == null) return@LaunchedEffect
          repeat(20) {
            if (!focused) {
              try {
                focus.requestFocus()
              } catch (e: Exception) {
              }
            }
            delay(50)
          }
        }
        fun create() {
          val n = name.text.trim()
          if (n.isEmpty() || state.vaultSheet == null) return
          val id = UUID.randomUUID().toString()
          close()
          scope.launch {
            val ok = VaultFolders.change { it.create(n, s.folderId, noteFolderId, id, Clock.System.now().epochSeconds) }
            if (ok) onCreated(id, s.folderId) else state.toast.show(actions.error)
          }
        }
        val hint = stringResource(MRdesktopMain.strings.sg_vault_folder_name)
        Box(
          Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SimpleGo.Surface)
            .drawBehind {
              val w = 2.dp.toPx()
              drawRoundRect(SimpleGo.RouteLine, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(14.dp.toPx() - w / 2), style = Stroke(w))
            }
            .padding(horizontal = 14.dp),
          contentAlignment = Alignment.CenterStart
        ) {
          val style = sentinelTextStyle(16f, SimpleGo.Text)
          if (name.text.isEmpty()) Text(hint, style = style.copy(color = SimpleGo.Secondary), maxLines = 1)
          BasicTextField(
            name, { name = it },
            Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = hint }.onPreviewKeyEvent { e ->
              if (e.key == Key.Enter && e.type == KeyEventType.KeyDown) {
                create()
                true
              } else false
            },
            textStyle = style, singleLine = true, cursorBrush = SolidColor(SimpleGo.Gold)
          )
        }
        SheetButtons(cancel, stringResource(MRdesktopMain.strings.sg_vault_create), name.text.isNotBlank(), ::close) { create() }
      }
      VaultSheetKind.DELETE_FOLDER -> {
        val f = tree.folder(s.folderId)
        SheetHead(VaultIcons.Folder, stringResource(MRdesktopMain.strings.sg_vault_delete_folder_title), f?.name ?: "")
        Text(stringResource(MRdesktopMain.strings.sg_vault_delete_folder_text), style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f))
        SheetButtons(cancel, stringResource(MRdesktopMain.strings.sg_vault_delete), true, ::close) {
          val id = s.folderId
          close()
          if (id != null) scope.launch { if (!VaultFolders.change { it.delete(id) }) state.toast.show(actions.error) }
        }
      }
      VaultSheetKind.DELETE_ITEM -> {
        val icon = when (entry?.kind) {
          VaultKind.PHOTO -> VaultIcons.Photo
          else -> MainIcons.File
        }
        SheetHead(icon, stringResource(MRdesktopMain.strings.sg_vault_delete_item_title), itemTitle)
        Text(stringResource(MRdesktopMain.strings.sg_vault_delete_item_text), style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f))
        SheetButtons(cancel, stringResource(MRdesktopMain.strings.sg_vault_delete), true, ::close) {
          val id = s.itemId
          close()
          if (id != null) {
            if (state.vaultNote == id) state.vaultNote = null
            actions.delete(id)
          }
        }
      }
      VaultSheetKind.MOVE_ITEM -> {
        SheetHead(VaultIcons.Folder, stringResource(MRdesktopMain.strings.sg_vault_move_title), itemTitle)
        val current = s.itemId?.let { tree.folderOf(it) }
        val rows = remember(tree) { flatten(tree, noteFolderId) }
        Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
          MoveRow(stringResource(MRdesktopMain.strings.sg_vault_move_top), 0, current == null) {
            val id = s.itemId
            close()
            if (id != null) actions.move(id, null)
          }
          for ((f, depth) in rows) {
            MoveRow(f.name, depth + 1, current == f.id) {
              val id = s.itemId
              close()
              if (id != null) actions.move(id, f.id)
            }
          }
        }
        SheetButtons(cancel, null, false, ::close) {}
      }
    }
  }
}

/** The folders depth first with their depth. */
private fun flatten(tree: VaultFolderTree, noteFolderId: Long): List<Pair<VaultFolder, Int>> {
  val out = ArrayList<Pair<VaultFolder, Int>>()
  fun walk(parent: String?, depth: Int) {
    for (f in tree.children(parent, noteFolderId)) {
      out.add(f to depth)
      walk(f.id, depth + 1)
    }
  }
  walk(null, 0)
  return out
}

@Composable
private fun MoveRow(name: String, depth: Int, current: Boolean, onClick: () -> Unit) {
  Row(
    Modifier
      .fillMaxWidth()
      .height(44.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(if (current) SimpleGo.DiscTop else Color.Transparent)
      .clickable(enabled = !current, role = Role.Button, onClick = onClick)
      .padding(start = (12 + depth * 16).dp, end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    MainIcon(if (depth == 0) VaultIcons.Lock else VaultIcons.Folder, 18.dp, SimpleGo.Gold)
    Text(name, style = sentinelTextStyle(15f, if (current) SimpleGo.Gold else SimpleGo.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun SheetHead(icon: SentinelIcon, title: String, subtitle: String) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Leuchtring(icon, 46.dp, iconSize = 24.dp)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = sentinelTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f), maxLines = 1)
      if (subtitle.isNotEmpty()) Text(subtitle, style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun SheetButtons(cancel: String, confirm: String?, enabled: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(
      Modifier
        .weight(1f)
        .height(50.dp)
        .clip(RoundedCornerShape(14.dp))
        .drawBehind {
          val w = 2.dp.toPx()
          drawRoundRect(SimpleGo.RouteLine, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(14.dp.toPx() - w / 2), style = Stroke(w))
        }
        .clickable(role = Role.Button, onClick = onCancel),
      contentAlignment = Alignment.Center
    ) {
      Text(cancel, style = sentinelTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
    }
    if (confirm != null) {
      val bg by animateColorAsState(if (enabled) SimpleGo.Gold else SimpleGo.DiscTop, tween(200), label = "confirmBg")
      Box(
        Modifier
          .weight(1f)
          .height(50.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(bg)
          .clickable(enabled = enabled, role = Role.Button, onClick = onConfirm),
        contentAlignment = Alignment.Center
      ) {
        Text(confirm, style = sentinelTextStyle(16f, if (enabled) SimpleGo.OnGold else SimpleGo.Gold.copy(alpha = 0.45f), FontWeight.SemiBold), maxLines = 1)
      }
    }
  }
}

// The opening: the golden lock springs open and flies to the title

private val shacklePath: Path by lazy { PathParser().parsePathString("M42 56V40a18 18 0 0 1 36 0v16").toPath() }

@Composable
private fun BoxScope.VaultDoorLayer(t: Float, ph: Float) {
  val f = VaultDoor.frame(t, VaultLayout.lockFlight(ph))
  Box(Modifier.matchParentSize().graphicsLayer { alpha = f.veil }.background(SimpleGo.Background))
  Box(
    Modifier
      .align(Alignment.Center)
      .size(120.dp)
      .graphicsLayer {
        translationY = f.lockY.dp.toPx()
        scaleX = f.lockScale
        scaleY = f.lockScale
        alpha = f.lockAlpha.coerceIn(0f, 1f)
      }
  ) {
    Canvas(Modifier.matchParentSize()) {
      val u = size.width / 120f
      // the glow: inset -30, scaled about its centre
      val r = 90f * u * f.glowScale
      drawCircle(
        Brush.radialGradient(0f to SimpleGo.Gold.copy(alpha = 0.30f * f.glowAlpha), 0.65f to SimpleGo.Gold.copy(alpha = 0f), center = center, radius = r),
        r, center
      )
      scale(u, u, Offset.Zero) {
        withTransform({
          translate(0f, f.shackleY)
          rotate(f.shackleRotation, Offset(78f, 56f))
        }) {
          drawPath(shacklePath, SimpleGo.Gold, style = Stroke(7f, cap = StrokeCap.Round))
        }
        drawRoundRect(SimpleGo.Gold, Offset(30f, 52f), Size(60f, 46f), CornerRadius(12f))
        drawCircle(SimpleGo.Background, 6f, Offset(60f, 71f))
        drawRoundRect(SimpleGo.Background, Offset(57f, 73f), Size(6f, 13f), CornerRadius(3f))
      }
    }
  }
}
