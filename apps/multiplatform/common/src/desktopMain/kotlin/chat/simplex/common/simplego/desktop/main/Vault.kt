package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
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
    // the key kept on this laptop; when it was removed during this run (a passphrase entered at each
    // start), the key the file was opened with, so that the folders keep working until the app ends
    VaultFolderStore(dataDir, { (DatabaseUtils.ksDatabasePassword.get() ?: openedWith)?.toByteArray(Charsets.UTF_8) })
  }

  /** The database key the folder file was opened with in this run. */
  @Volatile
  private var openedWith: String? = null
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
    fileVersion = store.readVersion
    if (s == Status.READY) openedWith = DatabaseUtils.ksDatabasePassword.get()
  }

  /**
   * The database passphrase changed (Settings > Database passphrase, upstream's screen): the folder
   * file's data key is wrapped under the new key kept on this laptop. Without a kept key (asked for at
   * every start) the file keeps the old wrap: it opens in this run, not after the next start.
   */
  suspend fun followKeyChange() = lock.withLock {
    val old = openedWith ?: return@withLock
    val now = DatabaseUtils.ksDatabasePassword.get() ?: return@withLock
    if (now == old || status != Status.READY) return@withLock
    val ok = withContext(Dispatchers.IO) {
      try {
        store.rewrap(old.toByteArray(Charsets.UTF_8), now.toByteArray(Charsets.UTF_8))
        true
      } catch (e: Exception) {
        Log.e(TAG, "Vault folders: not wrapped under the new key: ${e.message}")
        false
      }
    }
    if (ok) openedWith = now
  }

  /** The format version of the folder file as it was read; 0 without a file. */
  private var fileVersion = 0

  /**
   * The folders of a version 1 file get their kind once the items of [noteFolderId] are known
   * (Briefing Desktop 15, section 4.4: [VaultFolderTree.migrate]); the file is written as version 2,
   * also when nothing in it changed.
   */
  suspend fun migrate(noteFolderId: Long, kindOf: (Long) -> VaultKind?) = lock.withLock {
    if (status != Status.READY) return@withLock
    if (!tree.needsMigration(noteFolderId) && (fileVersion == 0 || fileVersion >= VaultFolderStore.VERSION)) return@withLock
    val next = tree.migrate(noteFolderId, kindOf)
    val ok = withContext(Dispatchers.IO) {
      try {
        store.write(next)
        true
      } catch (e: Exception) {
        Log.e(TAG, "Vault folders: not migrated: ${e.message}")
        false
      }
    }
    if (ok) {
      tree = next
      fileVersion = VaultFolderStore.VERSION
    }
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

internal object VaultIcons {
  private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) = SentinelIcons.rect(x, y, w, h, r)
  private fun circle(cx: Float, cy: Float, r: Float) = SentinelIcons.circle(cx, cy, r)

  val Lock = SentinelIcon(1.8f, listOf(rect(5f, 10f, 14f, 10f, 2f), "M8 10V7.5a4 4 0 0 1 8 0V10"))
  /** The overview's lock with its keyhole (vault-desktop-v2.dc.html). */
  val LockKey = SentinelIcon(1.6f, listOf(rect(5f, 10f, 14f, 10f, 2f), "M8 10V7.5a4 4 0 0 1 8 0V10M12 14v2.5"))
  val Folder = SentinelIcon(1.8f, listOf("M3.5 7.5a2 2 0 0 1 2-2h4l2 2.5h7a2 2 0 0 1 2 2v7.5a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z"))
  val Photo = SentinelIcon(1.8f, listOf(rect(3f, 5f, 18f, 14f, 2f), circle(12f, 11f, 2.5f), "M5 17.5l4-3.5 3 2.5 3-2.5 4 3.5"))

  // The navigation of vault-desktop-v1.dc.html
  val Overview = SentinelIcon(1.9f, listOf("M4 4h7v7H4z", "M13 4h7v7h-7z", "M4 13h7v7H4z", "M13 13h7v7h-7z"))
  val Photos = SentinelIcon(1.9f, listOf("M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M5 17.5l4-3.5 3 2.5 3-2.5 4 3.5", "M14.5 11a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z"))
  val Notes = SentinelIcon(1.9f, listOf("M6 3.5h9l4 4v13H6z", "M15 3.5v4h4", "M9 12h7M9 16h5"))
  val Files = SentinelIcon(1.9f, listOf("M7 3.5h7l4 4v13H7z", "M14 3.5v4h4"))
  val Plus = SentinelIcon(2.2f, listOf("M12 5v14M5 12h14"))
  val Up = SentinelIcon(2.4f, listOf("M12 19V5M6 11l6-6 6 6"))
  val Chevron = SentinelIcon(1.8f, listOf("M3 1.5L7 5 3 8.5"), viewport = 10f)

  fun of(nav: VaultNav): SentinelIcon = when (nav) {
    VaultNav.OVERVIEW -> Overview
    VaultNav.PHOTOS -> Photos
    VaultNav.NOTES -> Notes
    VaultNav.FILES, VaultNav.FOLDER -> Files
  }
}

internal object VaultColors {
  val Card = Color(0xFF111113)
  val Row = Color(0xFF161618)
  val Date = Color(0xFF5C5C62)
  val Frame = Color(0xFF3A3118)
  val Dash = Color(0xFF8C7425)
  val SendTop = Color(0xFFE2C25A)
  val SendBottom = Color(0xFFBE9A2C)
  val Tones = listOf(
    Color(0xFF2A2416) to Color(0xFF141416),
    Color(0xFF23232A) to Color(0xFF121214),
    Color(0xFF30260F) to Color(0xFF141210),
  )
}

/** The design's slide spring (260, 1). */
private fun <T> slideSpring(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 260f)

/**
 * SimpleGo: the vault (Briefing Desktop 13, vault-desktop-v1.dc.html). It shows the private notes of
 * upstream: text items as notes, images as photos, items with a file as files; the folders are the
 * desktop's own ([VaultFolders]). The sidebar navigates ([VaultSidebar]); the pane shows the
 * chosen view across its width with 32 on each side: no header, no tabs. The composer sits at the
 * bottom, its top line level with the dock's; sheets, the open note and the opening animation.
 */
@Composable
internal fun BoxScope.VaultPane(state: MainState, chat: Chat, pw: Float, ph: Float) {
  val cInfo = chat.chatInfo as? ChatInfo.Local ?: return
  val noteFolderId = cInfo.apiId
  val scope = rememberCoroutineScope()
  val items = remember { chatModel.chatsContext.chatItems }.value.toList()
  val entries = remember(items) { items.mapNotNull { vaultEntry(it) } }
  val byId = remember(items) { items.associateBy { it.id } }
  val folders = VaultFolders.tree
  val foldersReady = VaultFolders.status == VaultFolders.Status.READY
  // the sidebar's counts and size
  SideEffect { if (state.vaultEntries != entries) state.vaultEntries = entries }

  // All items of the private notes, for the counts and the size; deleted notes leave their folders
  var baseline by remember { mutableStateOf<Set<Long>?>(null) }
  LaunchedEffect(chat.id) {
    state.vaultNoteFolder = noteFolderId
    VaultFolders.load()
    withContext(Dispatchers.Default) {
      while (isActive) {
        val first = chatModel.chatsContext.chatItems.value.firstOrNull() ?: break
        if (chatModel.chatId.value != chat.id) break
        apiLoadMessages(chatModel.chatsContext, chat.remoteHostId, ChatType.Local, noteFolderId, ChatPagination.Before(first.id, ChatPagination.PRELOAD_COUNT))
        if (chatModel.chatsContext.chatItems.value.firstOrNull()?.id == first.id) break
      }
    }
    val all = chatModel.chatsContext.chatItems.value
    val ids = all.map { it.id }.toSet()
    baseline = ids
    // a version 1 folder file: the folders get their kind from the items they hold
    val kinds = all.mapNotNull { ci -> vaultEntry(ci)?.let { ci.id to it.kind } }.toMap()
    VaultFolders.migrate(noteFolderId) { kinds[it] }
    VaultFolders.change { it.prune(ids, noteFolderId) }
  }
  val folderBaseline = remember(foldersReady) { folders.folders.map { it.id }.toSet() }

  val view = state.vaultView
  // a folder that was deleted leaves the view on the overview
  LaunchedEffect(folders, view) { if (view.folder != null && folders.folder(view.folder) == null && foldersReady) state.vaultView = VaultView.OVERVIEW }

  // The opening: every time the vault is opened from another chat, and on the sidebar's storage line
  val animate = DesktopMainWindow.vaultAnimation.state.value
  var doorSeq by remember { mutableStateOf(if (animate) 1 else 0) }
  var revealed by remember { mutableStateOf(!animate) }
  var doorOn by remember { mutableStateOf(false) }
  val door = remember { Animatable(0f) }
  val replay = state.vaultReplay
  LaunchedEffect(replay) { if (replay > 0 && DesktopMainWindow.vaultAnimation.state.value) doorSeq++ }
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

  val error = stringResource(MRdesktopMain.strings.sg_vault_error)
  // what was added shows: a view without its kind changes to the overview, as in the design
  val actions = VaultActions(chat, state, scope, error) { kind -> if (kind !in VaultContent.sections(state.vaultView, VaultFolders.tree)) state.vaultView = VaultView.OVERVIEW }

  // Content: a change of the view slides it in from 24 dp right with a fade, 420 ms
  Box(Modifier.fillMaxSize().background(SimpleGo.Background).padding(bottom = MainLayout.DOCK_HEIGHT.dp)) {
    key(view) {
      val first = remember { state.vaultSlides == 0 }
      val p = remember { Animatable(if (first) 1f else 0f) }
      LaunchedEffect(Unit) { if (p.value < 1f) p.animateTo(1f, tween(SettingsLayout.SLIDE_MS, easing = CubicBezierEasing(.32f, .72f, 0f, 1f))) }
      Column(
        Modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(start = MainLayout.PANE_PADDING.dp, end = MainLayout.PANE_PADDING.dp, top = 16.dp, bottom = 28.dp)
          .graphicsLayer {
            translationX = (1f - p.value) * SettingsLayout.SLIDE.dp.toPx()
            alpha = p.value.coerceIn(0f, 1f)
          },
        verticalArrangement = Arrangement.spacedBy(VaultLayout.SECTION_GAP.dp)
      ) {
        VaultContentView(state, chat, view, entries, byId, folders, noteFolderId, foldersReady, folderBaseline, baseline, pw, revealed, actions)
      }
    }
  }

  // The composer zone: its top line is level with the dock line. What is added goes into the open
  // folder when it is of its kind, else to its kind's top level
  val noteTarget = VaultContent.target(view, folders, VaultKind.NOTE)
  VaultComposer(state, actions, noteTarget, folders.folder(noteTarget)?.name)
  VaultTray(state, chat, actions, VaultContent.target(view, folders, VaultKind.PHOTO), VaultContent.target(view, folders, VaultKind.FILE))

  VaultNoteView(state, chat, byId, MainLayout.columnWidth(pw), ph, noteEdit)
  VaultSheetView(state, chat, folders, noteFolderId, byId, actions) { created, parent ->
    state.vaultExpanded = VaultTree.open(VaultFolders.tree, state.vaultExpanded, parent ?: created)
  }
  if (doorOn) VaultDoorLayer(door.value, ph)
}

@Composable
private fun ColumnScope.VaultContentView(
  state: MainState, chat: Chat, view: VaultView, entries: List<VaultEntry>, byId: Map<Long, ChatItem>, tree: VaultFolderTree,
  noteFolderId: Long, foldersReady: Boolean, folderBaseline: Set<String>, baseline: Set<Long>?, pw: Float, revealed: Boolean, actions: VaultActions,
) {
  val shown = VaultContent.filter(entries, view, tree)
  if (view.nav == VaultNav.FOLDER && !foldersReady) {
    if (VaultFolders.status != VaultFolders.Status.UNLOADED) {
      EmptyText(stringResource(if (VaultFolders.status == VaultFolders.Status.UNREADABLE) MRdesktopMain.strings.sg_vault_folders_unreadable else MRdesktopMain.strings.sg_vault_folders_locked))
    }
    return
  }
  val overview = view.nav == VaultNav.OVERVIEW
  // a dashboard on top of every view
  VaultDashboard(state, chat, view, entries, byId, tree, noteFolderId, Modifier.mainRise(revealed, VaultLayout.RISE_HERO))
  // a kind and a folder: its folders as tiles, with the dashed "New folder" (only while the folders can be opened)
  val subs = if (foldersReady) VaultContent.subfolders(view, tree, noteFolderId) else null
  val kind = view.kind(tree)
  if (subs != null && kind != null) {
    SubfolderGrid(state, view, tree, kind, subs, folderBaseline, Modifier.mainRise(revealed, VaultLayout.RISE_STRIP))
  }
  val sections = VaultContent.sections(view, tree).filter { k -> shown.any { it.kind == k } }
  if (sections.isEmpty()) {
    val empty = when {
      view.nav == VaultNav.FOLDER -> MRdesktopMain.strings.sg_vault_folder_empty
      kind == VaultKind.PHOTO -> MRdesktopMain.strings.sg_vault_empty_photos
      kind == VaultKind.NOTE -> MRdesktopMain.strings.sg_vault_empty_notes
      kind == VaultKind.FILE -> MRdesktopMain.strings.sg_vault_empty_files
      else -> MRdesktopMain.strings.sg_vault_empty_all
    }
    EmptyText(stringResource(empty), Modifier.padding(top = if (overview) 40.dp else 8.dp).mainRise(revealed, VaultLayout.RISE_SECTIONS[0]))
  }
  for (k in sections) {
    val delay = VaultLayout.RISE_SECTIONS[when (k) { VaultKind.PHOTO -> 0; VaultKind.NOTE -> 1; VaultKind.FILE -> 2 }]
    VaultSection(k, VaultContent.of(shown, k), byId, chat, state, view, tree, baseline, actions, Modifier.mainRise(revealed, delay))
  }
}

/** The item as a vault entry, or null for what the vault does not show. */
private fun vaultEntry(ci: ChatItem): VaultEntry? {
  if (ci.meta.itemDeleted != null) return null
  val mc = ci.content.msgContent
  val kind = VaultContent.kind(mc, ci.file != null) ?: return null
  val size = ci.file?.let { realSize(it) } ?: 0L
  return VaultEntry(ci.id, kind, mc?.text ?: ci.text, ci.file?.fileName, size, ci.meta.itemTs, ci.meta.updatedAt)
}

/** The bytes a file takes on this device; its announced size while it is not there. */
private fun realSize(file: CIFile): Long {
  val path = getLoadedFilePath(file) ?: return file.fileSize
  val n = File(path).length()
  return if (n > 0) n else file.fileSize
}

/** What the vault does with its items: save a note or an attachment, edit, delete, move. */
internal class VaultActions(val chat: Chat, val state: MainState, val scope: CoroutineScope, val error: String, val showKind: (VaultKind) -> Unit) {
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
        // only into a folder of the item's kind
        val ok = VaultFolders.change { t -> created.fold<AChatItem, VaultFolderTree?>(t) { acc, a -> acc?.assign(a.chatItem.id, folder, kind) } }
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
      VaultFolders.change { it.unassign(itemId) }
    }
  }

  /** [itemId] of [kind] into [folder] (a folder of its kind), or back to the kind's top level. */
  fun move(itemId: Long, kind: VaultKind, folder: String?) {
    scope.launch { if (!VaultFolders.change { if (folder == null) it.unassign(itemId) else it.assign(itemId, folder, kind) }) state.toast.show(error) }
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

@Composable
internal fun plural(n: Int, one: StringResource, many: StringResource): String =
  if (n == 1) stringResource(one, n) else stringResource(many, n)

// The folders of a kind or a folder: tiles of 84 in 4 columns with their count, then the dashed "New folder"

@Composable
private fun SubfolderGrid(state: MainState, view: VaultView, tree: VaultFolderTree, kind: VaultKind, subs: List<VaultFolder>, folderBaseline: Set<String>, modifier: Modifier) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeader(stringResource(MRdesktopMain.strings.sg_vault_folders_label), subs.size)
    val cells: List<VaultFolder?> = subs + listOf(null)
    Column(verticalArrangement = Arrangement.spacedBy(VaultLayout.GRID_GAP.dp)) {
      for (row in cells.chunked(VaultLayout.FOLDER_COLUMNS)) {
        Row(horizontalArrangement = Arrangement.spacedBy(VaultLayout.GRID_GAP.dp)) {
          for (f in row) {
            Box(Modifier.weight(1f)) {
              if (f != null) SubfolderTile(state, tree, f, fresh = f.id !in folderBaseline)
              else NewFolderTile { state.vaultSheet = VaultSheet(VaultSheetKind.NEW_FOLDER, VaultTree.newFolderParent(view, tree, kind), folderKind = kind) }
            }
          }
          repeat(VaultLayout.FOLDER_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

/** The dashed tile (2 dp #8C7425, radius 18) that opens the new-folder sheet. */
@Composable
private fun NewFolderTile(onClick: () -> Unit) {
  val label = stringResource(MRdesktopMain.strings.sg_vault_new_folder)
  Row(
    Modifier
      .fillMaxWidth()
      .height(VaultLayout.FOLDER_HEIGHT.dp)
      .tileHover()
      .clip(RoundedCornerShape(18.dp))
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(
          VaultColors.Dash, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(18.dp.toPx() - w / 2),
          style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        )
      }
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = label },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
  ) {
    MainIcon(VaultIcons.Plus, 18.dp, SimpleGo.Gold)
    Text(label, style = sentinelTextStyle(14f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
  }
}

@Composable
private fun SubfolderTile(state: MainState, tree: VaultFolderTree, f: VaultFolder, fresh: Boolean) {
  val count = tree.count(f.id)
  VaultMenuBox(
    listOf(stringResource(MRdesktopMain.strings.sg_vault_menu_delete_folder) to { state.vaultSheet = VaultSheet(VaultSheetKind.DELETE_FOLDER, f.id) }),
    Modifier.vaultEnter(fresh)
  ) {
    Row(
      Modifier
        .fillMaxWidth()
        .height(VaultLayout.FOLDER_HEIGHT.dp)
        .tileHover()
        .clip(RoundedCornerShape(18.dp))
        .background(VaultColors.Card)
        .clickable(role = Role.Button) { state.openVaultFolder(f.id) }
        .padding(horizontal = 18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Leuchtring(VaultIcons.Folder, 40.dp, iconSize = 20.dp)
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(f.name, style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(plural(count, MRdesktopMain.strings.sg_vault_folder_count_one, MRdesktopMain.strings.sg_vault_folder_count), style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1)
      }
    }
  }
}

/** A tile grows a little under the pointer (the file's `.tile:hover`, scale 1.02 with a spring). */
@Composable
private fun Modifier.tileHover(): Modifier {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val s by animateFloatAsState(if (hovered) 1.02f else 1f, tween(200, easing = CubicBezierEasing(.3f, 1.3f, .5f, 1f)), label = "tile")
  return this.hoverable(hover).graphicsLayer {
    scaleX = s
    scaleY = s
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

/** A section's label with its count badge (20 high, the gold count on #2A2416). */
@Composable
private fun SectionHeader(label: String, count: Int) {
  Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(label, style = sentinelTextStyle(12f, SimpleGo.Secondary, FontWeight.SemiBold, lineHeight = 16f / 12f, letterSpacing = 0.8.sp), maxLines = 1)
    Box(Modifier.defaultMinSize(minWidth = 22.dp).height(20.dp).clip(RoundedCornerShape(10.dp)).background(SimpleGo.DiscTop).padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
      Text(count.toString(), style = sentinelTextStyle(12f, SimpleGo.Gold, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
    }
  }
}

@Composable
private fun EmptyText(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier.fillMaxWidth(), style = sentinelTextStyle(15f, SimpleGo.Secondary, lineHeight = 22f / 15f, align = TextAlign.Center))
}

@Composable
private fun VaultSection(
  kind: VaultKind, list: List<VaultEntry>, byId: Map<Long, ChatItem>, chat: Chat, state: MainState, view: VaultView, tree: VaultFolderTree,
  baseline: Set<Long>?, actions: VaultActions, modifier: Modifier,
) {
  val overview = view.nav == VaultNav.OVERVIEW
  // the overview: the newest of each kind; a kind: all of it; a folder: what is in it
  val label = stringResource(
    when {
      view.nav == VaultNav.FOLDER -> MRdesktopMain.strings.sg_vault_section_in_folder
      overview -> when (kind) {
        VaultKind.PHOTO -> MRdesktopMain.strings.sg_vault_section_newest_photos
        VaultKind.NOTE -> MRdesktopMain.strings.sg_vault_section_newest_notes
        VaultKind.FILE -> MRdesktopMain.strings.sg_vault_section_newest_files
      }
      else -> when (kind) {
        VaultKind.PHOTO -> MRdesktopMain.strings.sg_vault_section_all_photos
        VaultKind.NOTE -> MRdesktopMain.strings.sg_vault_section_all_notes
        VaultKind.FILE -> MRdesktopMain.strings.sg_vault_section_all_files
      }
    }
  )
  val shown = VaultContent.shown(list, kind, overview)
  Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionHeader(label, list.size)
    fun fresh(e: VaultEntry) = baseline != null && e.id !in baseline
    when (kind) {
      VaultKind.PHOTO -> Grid(shown, VaultLayout.photoColumns(overview)) { e -> PhotoTile(state, chat, e, byId[e.id], VaultLayout.photoHeight(overview), fresh(e)) }
      VaultKind.NOTE -> Grid(shown, VaultLayout.NOTE_COLUMNS) { e -> NoteCard(state, e, VaultLayout.NOTE_HEIGHT, VaultLayout.NOTE_LINES, fresh(e)) }
      VaultKind.FILE -> FileTable(state, chat, shown, byId, tree, baseline, actions)
    }
  }
}

@Composable
private fun Grid(list: List<VaultEntry>, cols: Int, cell: @Composable (VaultEntry) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(VaultLayout.GRID_GAP.dp)) {
    for (row in list.chunked(cols)) {
      Row(horizontalArrangement = Arrangement.spacedBy(VaultLayout.GRID_GAP.dp)) {
        for (e in row) Box(Modifier.weight(1f)) { cell(e) }
        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
}

/** A photo of the vault: its preview at once, then the stored image. */
@Composable
internal fun vaultImage(item: ChatItem?): ImageBitmap? {
  val file = item?.file
  val preview = (item?.content?.msgContent as? MsgContent.MCImage)?.image
  val image by produceState<ImageBitmap?>(null, file?.fileId, file?.loaded, preview) {
    value = preview?.let { p -> try { base64ToBitmap(p) } catch (e: Exception) { null } }
    withContext(Dispatchers.IO) { getLoadedImage(file)?.first }?.let { value = it }
  }
  return image
}

/** The ground of a photo tile while it has no image: one of three dark tones. */
internal fun Modifier.photoGround(id: Long): Modifier = drawBehind {
  val (a, b) = VaultColors.Tones[(id % 3).toInt()]
  drawRect(Brush.linearGradient(listOf(a, b), start = Offset(size.width * 0.33f, 0f), end = Offset(size.width * 0.67f, size.height)))
}

/** Opens a photo or a file of the vault (receives it first when it is not on this laptop yet). */
internal fun openVaultFile(chat: Chat, item: ChatItem?) = openOrReceive(chat, item?.file)

@Composable
private fun PhotoTile(state: MainState, chat: Chat, e: VaultEntry, item: ChatItem?, height: Float, fresh: Boolean) {
  val file = item?.file
  val image = vaultImage(item)
  val name = VaultContent.photoName(e.text, e.fileName)
  VaultMenuBox(entryMenu(state, e), Modifier.vaultEnter(fresh)) {
    Box(
      Modifier
        .fillMaxWidth()
        .height(height.dp)
        .tileHover()
        .clip(RoundedCornerShape(18.dp))
        .photoGround(e.id)
        .clickable(role = Role.Button) { openOrReceive(chat, file) }
        .semantics { contentDescription = name },
      contentAlignment = Alignment.Center
    ) {
      val img = image
      if (img != null) {
        Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      } else {
        Leuchtring(VaultIcons.Photo, 44.dp, iconSize = 22.dp)
      }
      Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(46.dp).background(Brush.verticalGradient(listOf(Color(0x000A0A0B), Color(0xD90A0A0B)))))
      Text(
        name,
        Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        style = sentinelTextStyle(12f, SimpleGo.Text, FontWeight.Medium, lineHeight = 16f / 12f),
        maxLines = 1, overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun NoteCard(state: MainState, e: VaultEntry, height: Float, lines: Int, fresh: Boolean) {
  VaultMenuBox(entryMenu(state, e), Modifier.vaultEnter(fresh)) {
    Column(
      Modifier
        .fillMaxWidth()
        .height(height.dp)
        .tileHover()
        .clip(RoundedCornerShape(18.dp))
        .background(VaultColors.Card)
        .clickable(role = Role.Button) { state.vaultNote = e.id }
        .padding(horizontal = 18.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Text(VaultContent.title(e.text), style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      // the body takes the room between the title and the date, three (six) lines at most
      Text(VaultContent.body(e.text), Modifier.weight(1f), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 19f / 13f), maxLines = lines, overflow = TextOverflow.Ellipsis)
      Text(vaultDate(e.ts), style = sentinelTextStyle(11f, VaultColors.Date, lineHeight = 14f / 11f), maxLines = 1)
    }
  }
}

/** The files as a table: badge, Name, Size, Folder, Added; rows of 56. */
@Composable
private fun FileTable(state: MainState, chat: Chat, list: List<VaultEntry>, byId: Map<Long, ChatItem>, tree: VaultFolderTree, baseline: Set<Long>?, actions: VaultActions) {
  val none = stringResource(MRdesktopMain.strings.sg_vault_no_folder)
  val head = sentinelTextStyle(12f, VaultColors.Date)
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(VaultColors.Card)) {
    Row(
      Modifier.fillMaxWidth().height(40.dp).drawBehind { drawRect(SimpleGo.Hairline, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }.padding(start = 74.dp, end = 18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      Text(stringResource(MRdesktopMain.strings.sg_vault_col_name), Modifier.weight(1f), style = head, maxLines = 1)
      Text(stringResource(MRdesktopMain.strings.sg_vault_col_size), Modifier.width(110.dp), style = head, maxLines = 1)
      Text(stringResource(MRdesktopMain.strings.sg_vault_col_folder), Modifier.width(150.dp), style = head, maxLines = 1)
      Text(stringResource(MRdesktopMain.strings.sg_vault_col_added), Modifier.width(120.dp), style = head.copy(textAlign = TextAlign.End), maxLines = 1)
    }
    list.forEachIndexed { i, e ->
      FileRow(state, chat, e, byId[e.id], tree.folder(tree.folderOf(e.id))?.name ?: none, first = i == 0, fresh = baseline != null && e.id !in baseline)
    }
  }
}

@Composable
private fun FileRow(state: MainState, chat: Chat, e: VaultEntry, item: ChatItem?, folder: String, first: Boolean, fresh: Boolean) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val bg by animateColorAsState(if (hovered) VaultColors.Row else Color.Transparent, tween(160), label = "fileRow")
  val meta = sentinelTextStyle(13f, SimpleGo.Secondary)
  VaultMenuBox(entryMenu(state, e), Modifier.vaultEnter(fresh)) {
    Row(
      Modifier
        .fillMaxWidth()
        .height(VaultLayout.FILE_ROW.dp)
        .drawBehind { if (!first) drawRect(SimpleGo.Hairline, size = Size(size.width, 1.dp.toPx())) }
        .background(bg)
        .hoverable(hover)
        .clickable(interactionSource = hover, indication = null, role = Role.Button) { openOrReceive(chat, item?.file) }
        .semantics { contentDescription = e.fileName ?: "" }
        .padding(horizontal = 18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(SimpleGo.DiscTop), contentAlignment = Alignment.Center) {
        Text(VaultContent.badge(e.fileName), style = sentinelTextStyle(10f, SimpleGo.Gold, FontWeight.SemiBold, SpaceGrotesk, letterSpacing = 0.4.sp, align = TextAlign.Center), maxLines = 1)
      }
      Text(e.fileName ?: "", Modifier.weight(1f), style = sentinelTextStyle(15f, SimpleGo.Text, lineHeight = 20f / 15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(VaultContent.formatSize(e.size, Locale.getDefault()), Modifier.width(110.dp), style = meta, maxLines = 1)
      Text(folder, Modifier.width(150.dp), style = meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(vaultDate(e.ts), Modifier.width(120.dp), style = meta.copy(textAlign = TextAlign.End), maxLines = 1)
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

/** A right click opens the item's menu (move, delete) at the pointer. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun VaultMenuBox(actions: List<Pair<String, () -> Unit>>, modifier: Modifier, content: @Composable () -> Unit) {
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

/**
 * The composer at the bottom of the pane: a zone of 100 whose top line is level with the dock line,
 * full width with 32 on each side; plus as a 48 Leuchtring (an x while the tray is open), the field
 * of 52, the gold send of 52 (dim while empty). Enter saves, Shift+Enter makes a new line; in a
 * folder the note goes into it.
 */
@Composable
private fun BoxScope.VaultComposer(state: MainState, actions: VaultActions, folder: String?, folderName: String?) {
  var draft by remember { mutableStateOf(TextFieldValue("")) }
  val hasDraft = draft.text.isNotBlank()
  val plusRotation by animateFloatAsState(if (state.tray) 45f else 0f, tween(260, easing = CubicBezierEasing(.3f, 1.3f, .5f, 1f)), label = "vaultPlus")
  val sendAlpha by animateFloatAsState(if (hasDraft) 1f else 0.45f, tween(200), label = "vaultSend")
  fun save() {
    val text = draft.text.trim()
    if (text.isEmpty()) return
    draft = TextFieldValue("")
    state.tray = false
    actions.saveNote(text, folder)
  }
  val plusLabel = stringResource(if (state.tray) MRdesktopMain.strings.sg_vault_add_close else MRdesktopMain.strings.sg_vault_add_open)
  val saveLabel = stringResource(MRdesktopMain.strings.sg_vault_save)
  val placeholder = if (folderName != null) stringResource(MRdesktopMain.strings.sg_vault_placeholder_in, folderName) else stringResource(MRdesktopMain.strings.sg_vault_placeholder)
  Row(
    Modifier
      .align(Alignment.BottomStart)
      .fillMaxWidth()
      .height(MainLayout.DOCK_HEIGHT.dp)
      .background(SimpleGo.Background)
      .drawBehind { drawRect(SimpleGo.Hairline, size = Size(size.width, 1.dp.toPx())) }
      .padding(horizontal = MainLayout.PANE_PADDING.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Box(
      Modifier
        .size(48.dp)
        .simpleGoDisc()
        .border(2.dp, SimpleGo.Gold, CircleShape)
        .clickable(role = Role.Button) { state.tray = !state.tray }
        .semantics { contentDescription = plusLabel },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(VaultIcons.Plus, 20.dp, SimpleGo.GoldLight, Modifier.graphicsLayer { rotationZ = plusRotation })
    }
    Box(
      Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(SimpleGo.Surface).padding(horizontal = 20.dp),
      contentAlignment = Alignment.CenterStart
    ) {
      val style = sentinelTextStyle(15f, SimpleGo.Text)
      if (draft.text.isEmpty()) Text(placeholder, style = style.copy(color = SimpleGo.Secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
      BasicTextField(
        draft,
        { draft = it },
        Modifier
          .fillMaxWidth()
          .padding(vertical = 15.dp)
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
        maxLines = 3,
        cursorBrush = SolidColor(SimpleGo.Gold)
      )
    }
    Box(
      Modifier
        .size(52.dp)
        .graphicsLayer { alpha = sendAlpha }
        .clip(CircleShape)
        .background(Brush.verticalGradient(0f to VaultColors.SendTop, 0.55f to SimpleGo.Gold, 1f to VaultColors.SendBottom))
        .clickable(role = Role.Button) { save() }
        .semantics { contentDescription = saveLabel },
      contentAlignment = Alignment.Center
    ) {
      MainIcon(VaultIcons.Up, 20.dp, SimpleGo.OnGold)
    }
  }
}

/** The tray: a framed panel above the plus (2 dp #3A3118, radius 20) with the tiles Photo and File. */
@Composable
private fun BoxScope.VaultTray(state: MainState, chat: Chat, actions: VaultActions, photoFolder: String?, fileFolder: String?) {
  val open = state.tray
  val alpha by animateFloatAsState(if (open) 1f else 0f, tween(200), label = "vaultTrayA")
  val p by animateFloatAsState(if (open) 1f else 0f, tween(320, easing = CubicBezierEasing(.2f, .9f, .3f, 1.1f)), label = "vaultTrayP")
  val currentPhotoFolder by rememberUpdatedState(photoFolder)
  val currentFileFolder by rememberUpdatedState(fileFolder)
  val imageLauncher = rememberFileChooserLauncher(true, chat.id) { uri ->
    if (uri != null) {
      // upstream stores the image under a new name (IMG_<time>): the chosen file's name is kept as its caption
      actions.store(VaultKind.PHOTO, currentPhotoFolder) { sendImage(chat, uri, File(uri).nameWithoutExtension) }
    }
  }
  val fileLauncher = rememberFileChooserLauncher(true, chat.id) { uri ->
    if (uri != null) {
      actions.store(VaultKind.FILE, currentFileFolder) { sendFile(chat, uri) }
    }
  }
  if (alpha <= 0f && !open) return
  // the chooser waits for the user after the tray has closed: it runs in the vault's scope, not the tray's
  val scope = actions.scope
  val tiles = listOf<Triple<SentinelIcon, String, () -> Unit>>(
    Triple(VaultIcons.Photos, stringResource(MRdesktopMain.strings.sg_vault_add_photo)) { state.tray = false; scope.launch { imageLauncher.launch("image/*") } },
    Triple(VaultIcons.Files, stringResource(MRdesktopMain.strings.sg_vault_add_file)) { state.tray = false; scope.launch { fileLauncher.launch("*/*") } },
  )
  Row(
    Modifier
      .align(Alignment.BottomStart)
      .padding(start = MainLayout.PANE_PADDING.dp, bottom = 92.dp)
      .width(320.dp)
      .graphicsLayer {
        this.alpha = alpha
        translationY = (1f - p) * 12.dp.toPx()
        val s = 0.96f + 0.04f * p
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin(24f / 320f, 1f)
      }
      .shadow(18.dp, RoundedCornerShape(20.dp), ambientColor = Color.Black, spotColor = Color.Black)
      .clip(RoundedCornerShape(20.dp))
      .background(VaultColors.Card)
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(VaultColors.Frame, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(20.dp.toPx() - w / 2), style = Stroke(w))
      }
      .clickable(enabled = open, interactionSource = remember { MutableInteractionSource() }, indication = null) {}
      .padding(10.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    for ((icon, label, action) in tiles) {
      Column(
        Modifier
          .weight(1f)
          .height(104.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(SimpleGo.Surface)
          .clickable(enabled = open, role = Role.Button, onClick = action),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
      ) {
        Leuchtring(icon, 44.dp, iconSize = 20.dp)
        Text(label, style = sentinelTextStyle(14f, SimpleGo.Text, FontWeight.SemiBold))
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
  val scope = rememberCoroutineScope()
  val cancel = stringResource(MRdesktopMain.strings.sg_vault_cancel)
  fun close() {
    state.vaultSheet = null
  }
  MainSheet(sheet != null, onDismiss = ::close, dismissLabel = cancel) {
    val s = shown ?: return@MainSheet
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
        val folderKind = s.folderKind ?: tree.folder(s.folderId)?.kind ?: VaultKind.NOTE
        val where = tree.folder(s.folderId)?.name ?: stringResource(kindLabel(folderKind))
        SheetHead(VaultIcons.Folder, stringResource(MRdesktopMain.strings.sg_vault_new_folder), stringResource(MRdesktopMain.strings.sg_vault_sheet_in, where))
        var name by remember(s) { mutableStateOf(TextFieldValue("")) }
        val focus = remember { FocusRequester() }
        var focused by remember(s) { mutableStateOf(false) }
        // the click that opened the sheet may take the focus back: for a second the field asks again whenever it lost it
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
            val ok = VaultFolders.change { it.create(n, folderKind, s.folderId, noteFolderId, id, Clock.System.now().epochSeconds) }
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
        MainSheetButtons(cancel, stringResource(MRdesktopMain.strings.sg_vault_create), name.text.isNotBlank(), danger = false, ::close) { create() }
      }
      VaultSheetKind.DELETE_FOLDER -> {
        val f = tree.folder(s.folderId)
        SheetHead(VaultIcons.Folder, stringResource(MRdesktopMain.strings.sg_vault_delete_folder_title), f?.name ?: "")
        Text(stringResource(MRdesktopMain.strings.sg_vault_delete_folder_text), style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f))
        MainSheetButtons(cancel, stringResource(MRdesktopMain.strings.sg_vault_delete), true, danger = false, ::close) {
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
        MainSheetButtons(cancel, stringResource(MRdesktopMain.strings.sg_vault_delete), true, danger = false, ::close) {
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
        // only the folders of the item's own kind
        val itemKind = entry?.kind
        val rows = remember(tree, itemKind) { if (itemKind == null) emptyList() else flatten(tree, noteFolderId, itemKind) }
        Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
          MoveRow(stringResource(MRdesktopMain.strings.sg_vault_move_top), 0, current == null) {
            val id = s.itemId
            close()
            if (id != null && itemKind != null) actions.move(id, itemKind, null)
          }
          for ((f, depth) in rows) {
            MoveRow(f.name, depth + 1, current == f.id) {
              val id = s.itemId
              close()
              if (id != null && itemKind != null) actions.move(id, itemKind, f.id)
            }
          }
        }
        MainSheetButtons(cancel, null, false, danger = false, ::close) {}
      }
    }
  }
}

/** The folders of [kind] depth first with their depth. */
private fun flatten(tree: VaultFolderTree, noteFolderId: Long, kind: VaultKind): List<Pair<VaultFolder, Int>> {
  val out = ArrayList<Pair<VaultFolder, Int>>()
  fun walk(folders: List<VaultFolder>, depth: Int) {
    for (f in folders) {
      out.add(f to depth)
      walk(tree.children(f.id), depth + 1)
    }
  }
  walk(tree.children(null, noteFolderId, kind), 0)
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

// The opening: the golden lock springs open and flies to the top of the pane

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
