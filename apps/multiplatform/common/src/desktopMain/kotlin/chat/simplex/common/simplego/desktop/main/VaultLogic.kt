package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.core.CubicBezierEasing
import chat.simplex.common.model.MsgContent
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/**
 * What the vault's pane shows (Briefing Desktop 15, vault-desktop-v2.dc.html): the sidebar's
 * navigation Overview, Photos, Notes, Files, or a folder of one of the three kinds.
 */
enum class VaultNav { OVERVIEW, PHOTOS, NOTES, FILES, FOLDER }

data class VaultView(val nav: VaultNav, val folder: String? = null) {
  /** The kind the view shows: its own, or its folder's; null for the overview. */
  fun kind(tree: VaultFolderTree): VaultKind? = when (nav) {
    VaultNav.OVERVIEW -> null
    VaultNav.PHOTOS -> VaultKind.PHOTO
    VaultNav.NOTES -> VaultKind.NOTE
    VaultNav.FILES -> VaultKind.FILE
    VaultNav.FOLDER -> tree.folder(folder)?.kind
  }

  companion object {
    val OVERVIEW = VaultView(VaultNav.OVERVIEW)
    fun folder(id: String) = VaultView(VaultNav.FOLDER, id)
    fun of(kind: VaultKind) = VaultView(
      when (kind) {
        VaultKind.PHOTO -> VaultNav.PHOTOS
        VaultKind.NOTE -> VaultNav.NOTES
        VaultKind.FILE -> VaultNav.FILES
      }
    )
  }
}

/** What an item of the private notes is in the vault: text a note, an image a photo, anything with a file a file. */
enum class VaultKind { NOTE, PHOTO, FILE }

/**
 * One item of the private notes as the vault shows it; [size] is the bytes its file takes, 0 for a
 * note; [edited] when it was last changed (upstream's updatedAt), [ts] when it was added.
 */
data class VaultEntry(val id: Long, val kind: VaultKind, val text: String, val fileName: String?, val size: Long, val ts: Instant, val edited: Instant = ts)

/** The sizes of the vault (vault-desktop-v2.dc.html; the opening and the open note from main-window-desktop-v2.dc.html), in dp and ms. */
object VaultLayout {
  // the sidebar
  const val NAV_TOP = 128f
  const val NAV_ROW = 46f
  const val NAV_GAP = 2f
  /** A folder row and "New folder": 40 high, 28 + 18 per level from the left. */
  const val TREE_ROW = 40f
  const val TREE_INDENT = 18f
  const val TREE_PAD = 28f
  const val FOOTER_HEIGHT = 40f
  /** The storage line ends 8 above the dock (800 high: from 652, as the file). */
  const val FOOTER_GAP = 8f
  /** The navigation scrolls between its top and 8 above the storage line. */
  const val NAV_BOTTOM_GAP = 8f

  // the pane
  const val GRID_GAP = 12f
  const val SECTION_GAP = 24f
  const val PHOTO_HEIGHT = 132f
  const val PHOTO_HEIGHT_BIG = 180f
  /** The overview's newest photos in 6 columns, the views' photos in 4. */
  const val PHOTO_COLUMNS_OVERVIEW = 6
  const val PHOTO_COLUMNS = 4
  const val NOTE_HEIGHT = 136f
  const val NOTE_LINES = 3
  const val NOTE_COLUMNS = 3
  const val FOLDER_HEIGHT = 84f
  const val FOLDER_COLUMNS = 4
  const val FILE_ROW = 56f
  const val SHEET_WIDTH = 440f
  const val NOTE_BAR = 72f
  /** The overview shows the newest: 6 photos, 3 notes, 3 files. */
  const val NEWEST_PHOTOS = 6
  const val NEWEST_NOTES = 3
  const val NEWEST_FILES = 3

  /** The opening: the lock springs open and flies to the title in 1400 ms; the content rises from 760 ms. */
  const val DOOR_MS = 1400
  const val REVEAL_MS = 760

  /** The rise of the content after the door: hero, folder strip, then the three sections. */
  const val RISE_HERO = 0
  const val RISE_STRIP = 50
  val RISE_SECTIONS = listOf(90, 170, 250)

  /** The content: the pane's width with 32 on each side. */
  fun contentWidth(paneWidth: Float): Float = MainLayout.columnWidth(paneWidth)

  /** Photos: the overview's newest in 6 columns of 132, a kind's or a folder's in 4 columns of 180 (the file). */
  fun photoColumns(overview: Boolean): Int = if (overview) PHOTO_COLUMNS_OVERVIEW else PHOTO_COLUMNS

  fun photoHeight(overview: Boolean): Float = if (overview) PHOTO_HEIGHT else PHOTO_HEIGHT_BIG

  /** The storage line's top in a window [height] high; the navigation scrolls above it. */
  fun footerTop(height: Float): Float = height - MainLayout.DOCK_HEIGHT - FOOTER_GAP - FOOTER_HEIGHT

  /** The navigation's height: from its top to 8 above the storage line. */
  fun navHeight(height: Float, top: Float): Float = (footerTop(height) - NAV_BOTTOM_GAP - top).coerceAtLeast(0f)

  /** The lock's flight: from the pane's centre to the title (about 26 dp from the top). */
  fun lockFlight(paneHeight: Float): Float = 26f - paneHeight / 2
}

object VaultContent {
  /** The kind of an item, or null for items that are no entries (events, the chat banner). */
  fun kind(mc: MsgContent?, hasFile: Boolean): VaultKind? = when (mc) {
    null -> null
    is MsgContent.MCImage -> VaultKind.PHOTO
    is MsgContent.MCFile, is MsgContent.MCVoice, is MsgContent.MCVideo -> VaultKind.FILE
    else -> if (hasFile) VaultKind.FILE else if (mc.text.isNotBlank()) VaultKind.NOTE else null
  }

  /** The sections a view shows, in the design's order: photos, notes, files; a kind or a folder only its kind. */
  fun sections(view: VaultView, tree: VaultFolderTree): List<VaultKind> =
    view.kind(tree)?.let { listOf(it) } ?: if (view.nav == VaultNav.OVERVIEW) VaultFolderTree.KIND_ORDER else emptyList()

  /** The entries of [kind], newest first. */
  fun of(entries: List<VaultEntry>, kind: VaultKind): List<VaultEntry> = entries.filter { it.kind == kind }.sortedByDescending { it.ts }

  /**
   * What [view] shows of [entries], newest first: the overview everything, a kind all of its items,
   * a folder the items of its kind in its branch (vault-desktop-v2.dc.html).
   */
  fun filter(entries: List<VaultEntry>, view: VaultView, tree: VaultFolderTree): List<VaultEntry> {
    val kinds = sections(view, tree).toSet()
    val inFolder = view.folder?.let { tree.itemsInBranch(it) }
    return entries.filter { it.kind in kinds && (inFolder == null || it.id in inFolder) }.sortedByDescending { it.ts }
  }

  /** What a section shows: the overview only the newest (6 photos, 3 notes, 3 files), a kind or a folder all. */
  fun shown(list: List<VaultEntry>, kind: VaultKind, overview: Boolean): List<VaultEntry> = if (!overview) list else list.take(
    when (kind) {
      VaultKind.PHOTO -> VaultLayout.NEWEST_PHOTOS
      VaultKind.NOTE -> VaultLayout.NEWEST_NOTES
      VaultKind.FILE -> VaultLayout.NEWEST_FILES
    }
  )

  /** Where a new item of [kind] goes: into the open folder when it is of that kind, else to the kind's top level. */
  fun target(view: VaultView, tree: VaultFolderTree, kind: VaultKind): String? = view.folder?.takeIf { tree.folder(it)?.kind == kind }

  /** The subfolders a view shows as tiles: a kind its top-level folders, a folder its own; the overview none. */
  fun subfolders(view: VaultView, tree: VaultFolderTree, noteFolderId: Long): List<VaultFolder>? = when (view.nav) {
    VaultNav.OVERVIEW -> null
    VaultNav.FOLDER -> view.folder?.let { tree.children(it) }
    else -> view.kind(tree)?.let { tree.children(null, noteFolderId, it) }
  }

  /** The counts beside Overview, Photos, Notes and Files. */
  fun navCount(entries: List<VaultEntry>, nav: VaultNav): Int = when (nav) {
    VaultNav.OVERVIEW -> entries.size
    VaultNav.PHOTOS -> entries.count { it.kind == VaultKind.PHOTO }
    VaultNav.NOTES -> entries.count { it.kind == VaultKind.NOTE }
    VaultNav.FILES -> entries.count { it.kind == VaultKind.FILE }
    VaultNav.FOLDER -> 0
  }

  fun counts(entries: List<VaultEntry>): Map<VaultKind, Int> = VaultKind.entries.associateWith { k -> entries.count { it.kind == k } }

  /** The bytes the vault's files take. */
  fun sizeUsed(entries: List<VaultEntry>): Long = entries.sumOf { if (it.kind == VaultKind.NOTE) 0L else it.size.coerceAtLeast(0L) }

  /** A note's title: its first line that is not blank. */
  fun title(text: String): String = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: ""

  /** A note's body: everything after the title line. */
  fun body(text: String): String {
    val lines = text.lines()
    val i = lines.indexOfFirst { it.isNotBlank() }
    return if (i < 0) "" else lines.drop(i + 1).joinToString("\n").trim()
  }

  /** The text of a note from its title and body, as it is stored. */
  fun noteText(title: String, body: String): String {
    val t = title.trim()
    val b = body.trim()
    return when {
      b.isEmpty() -> t
      t.isEmpty() -> b
      else -> "$t\n$b"
    }
  }

  /** A photo's name: its caption, or the file name without its extension. */
  fun photoName(text: String, fileName: String?): String =
    text.trim().lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: fileName?.substringBeforeLast('.', fileName) ?: ""

  /** The badge of a file: PDF, DOC, XLS, ZIP, MP3 and so on. */
  fun badge(fileName: String?): String {
    val ext = fileName?.substringAfterLast('.', "")?.lowercase() ?: ""
    return when (ext) {
      "" -> "FILE"
      "doc", "docx", "odt", "rtf" -> "DOC"
      "xls", "xlsx", "ods", "csv" -> "XLS"
      "ppt", "pptx", "odp" -> "PPT"
      "zip", "7z", "rar", "tar", "gz", "tgz", "xz", "bz2" -> "ZIP"
      "jpeg" -> "JPG"
      else -> ext.uppercase().take(4)
    }
  }

  /** "1,2 MB" in German, "1.2 MB" in English: bytes, whole KB, one decimal from MB up. */
  fun formatSize(bytes: Long, locale: Locale): String {
    val b = bytes.coerceAtLeast(0L)
    if (b < 1024) return "$b B"
    val units = listOf("KB", "MB", "GB", "TB")
    var v = b / 1024.0
    var i = 0
    while (v >= 1024 && i < units.size - 1) {
      v /= 1024.0
      i++
    }
    val pattern = if (i == 0) "0" else "0.0"
    return DecimalFormat(pattern, DecimalFormatSymbols.getInstance(locale)).format(v) + " " + units[i]
  }
}

enum class VaultNavRowType { OVERVIEW, KIND, FOLDER, NEW_FOLDER }

/**
 * One row of the vault's navigation (vault-desktop-v2.dc.html): Overview, a kind, a folder of the
 * kind's tree ([depth] 1 at the kind's top level), or the kind's "New folder". [chevron]: the row
 * opens and closes a tree (every kind, a folder with subfolders); [open]: it is open.
 */
data class VaultNavRow(
  val type: VaultNavRowType,
  val kind: VaultKind?,
  val folder: VaultFolder?,
  val depth: Int,
  val count: Int,
  val chevron: Boolean,
  val open: Boolean,
) {
  val key: String get() = when (type) {
    VaultNavRowType.OVERVIEW -> "overview"
    VaultNavRowType.KIND -> VaultTree.kindKey(kind!!)
    VaultNavRowType.FOLDER -> folder!!.id
    VaultNavRowType.NEW_FOLDER -> "new:" + VaultTree.kindKey(kind!!)
  }
}

object VaultTree {
  /** The key of a kind's tree in the open set (folder ids are random UUIDs). */
  fun kindKey(k: VaultKind): String = "kind:" + VaultFolderStore.kindName(k)

  /**
   * The navigation's rows: Overview, then Photos, Notes, Files; an open kind shows its folder tree
   * under it (a folder's subfolders while it is open), and "New folder" as its last row.
   */
  fun rows(tree: VaultFolderTree, noteFolderId: Long, expanded: Set<String>, entries: List<VaultEntry>): List<VaultNavRow> {
    val out = ArrayList<VaultNavRow>()
    out.add(VaultNavRow(VaultNavRowType.OVERVIEW, null, null, 0, entries.size, chevron = false, open = false))
    for (k in VaultFolderTree.KIND_ORDER) {
      val open = kindKey(k) in expanded
      out.add(VaultNavRow(VaultNavRowType.KIND, k, null, 0, entries.count { it.kind == k }, chevron = true, open = open))
      if (!open) continue
      fun walk(folders: List<VaultFolder>, depth: Int) {
        for (f in folders) {
          val kids = tree.children(f.id)
          val fOpen = kids.isNotEmpty() && f.id in expanded
          out.add(VaultNavRow(VaultNavRowType.FOLDER, k, f, depth, tree.count(f.id), chevron = kids.isNotEmpty(), open = fOpen))
          if (fOpen) walk(kids, depth + 1)
        }
      }
      walk(tree.children(null, noteFolderId, k), 1)
      out.add(VaultNavRow(VaultNavRowType.NEW_FOLDER, k, null, 1, 0, chevron = false, open = false))
    }
    return out
  }

  /** The chevron: the kind's or the folder's tree opens or closes. */
  fun toggle(expanded: Set<String>, id: String): Set<String> = if (id in expanded) expanded - id else expanded + id

  /** A selected folder opens its branch: its kind, the folder and every folder above it. */
  fun open(tree: VaultFolderTree, expanded: Set<String>, id: String): Set<String> =
    expanded + tree.path(id).map { it.id } + listOfNotNull(tree.folder(id)?.kind?.let(::kindKey))

  /** A view opens its kind's tree, and a folder's branch. */
  fun openFor(view: VaultView, tree: VaultFolderTree, expanded: Set<String>): Set<String> = when {
    view.folder != null -> open(tree, expanded, view.folder)
    else -> view.kind(tree)?.let { expanded + kindKey(it) } ?: expanded
  }

  /** The left padding of a row: 12 for Overview and the kinds, 28 and 18 more per level for the tree. */
  fun indent(depth: Int): Float = if (depth == 0) 12f else VaultLayout.TREE_PAD + depth * VaultLayout.TREE_INDENT

  /** Where "New folder" of [kind] puts the folder: into the selected folder of that kind, else the kind's top level. */
  fun newFolderParent(view: VaultView, tree: VaultFolderTree, kind: VaultKind): String? =
    view.folder?.takeIf { tree.folder(it)?.kind == kind }
}

/**
 * The figures of the vault's dashboards (Briefing Desktop 15, section 4.3), from the real entries:
 * the overview's storage per kind and last addition, the notes' words and last edit, the files'
 * largest and their storage per type, a folder's items and subfolders.
 */
object VaultFigures {
  /** What an entry takes: its file, or for a note its text (UTF-8). */
  fun bytes(e: VaultEntry): Long = if (e.kind == VaultKind.NOTE) e.text.toByteArray(Charsets.UTF_8).size.toLong() else e.size.coerceAtLeast(0L)

  /** The storage of each kind, in the order photos, notes, files. */
  fun storageByKind(entries: List<VaultEntry>): List<Pair<VaultKind, Long>> =
    VaultFolderTree.KIND_ORDER.map { k -> k to entries.filter { it.kind == k }.sumOf(::bytes) }

  fun total(entries: List<VaultEntry>): Long = entries.sumOf(::bytes)

  fun lastAdded(entries: List<VaultEntry>): Instant? = entries.maxOfOrNull { it.ts }

  /** The notes' words: the runs of letters or digits. */
  fun words(notes: List<VaultEntry>): Int = notes.sumOf { n -> WORD.findAll(n.text).count() }

  fun lastEdited(notes: List<VaultEntry>): VaultEntry? = notes.maxByOrNull { it.edited }

  /** The newest photos for the mosaic: one large, two small. */
  fun mosaic(photos: List<VaultEntry>): List<VaultEntry> = photos.sortedByDescending { it.ts }.take(3)

  fun largest(files: List<VaultEntry>): VaultEntry? = files.maxByOrNull { it.size }

  /** The files' storage by type (their badge), largest first; beyond [max] types the rest is one part (null). */
  fun byType(files: List<VaultEntry>, max: Int = 3): List<Pair<String?, Long>> {
    val sorted = files.groupBy { VaultContent.badge(it.fileName) }.map { (t, l) -> t to l.sumOf(::bytes) }.sortedByDescending { it.second }
    if (sorted.size <= max + 1) return sorted
    return sorted.take(max) + (null to sorted.drop(max).sumOf { it.second })
  }

  /** A folder's items (its branch) and its direct subfolders. */
  fun folder(tree: VaultFolderTree, id: String, entries: List<VaultEntry>): Pair<Int, Int> {
    val ids = entries.map { it.id }.toSet()
    return tree.itemsInBranch(id).count { it in ids } to tree.children(id).size
  }

  private val WORD = Regex("""[\p{L}\p{N}]+""")
}

/** How a date of the vault reads: today with the time, yesterday, else the day. */
enum class VaultDay { TODAY, YESTERDAY, THIS_YEAR, OLDER }

object VaultDates {
  fun day(ts: Instant, now: Instant, zone: TimeZone): VaultDay {
    val d = ts.toLocalDateTime(zone).date
    val today = now.toLocalDateTime(zone).date
    return when {
      d == today -> VaultDay.TODAY
      d.toEpochDays() == today.toEpochDays() - 1 -> VaultDay.YESTERDAY
      d.year == today.year -> VaultDay.THIS_YEAR
      else -> VaultDay.OLDER
    }
  }

  fun local(ts: Instant, zone: TimeZone): LocalDateTime = ts.toLocalDateTime(zone)
}

/**
 * The sheets of the vault: a new folder of [VaultSheet.folderKind] (in [VaultSheet.folderId], null the
 * kind's top level), deleting a folder or an item, moving an item.
 */
enum class VaultSheetKind { NEW_FOLDER, DELETE_FOLDER, DELETE_ITEM, MOVE_ITEM }

data class VaultSheet(val kind: VaultSheetKind, val folderId: String? = null, val itemId: Long? = null, val folderKind: VaultKind? = null)

/** One frame of the opening at [t] (0 to 1 of 1400 ms): the design's keyframes sg-veil, sg-shackle, sg-glow and vg-lockfly. */
data class VaultDoorFrame(
  val veil: Float,
  val lockY: Float,
  val lockScale: Float,
  val lockAlpha: Float,
  val glowAlpha: Float,
  val glowScale: Float,
  val shackleY: Float,
  val shackleRotation: Float,
)

object VaultDoor {
  private val ease = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
  private val fly = CubicBezierEasing(0.5f, 0f, 0.2f, 1f)
  private val spring = CubicBezierEasing(0.3f, 1.5f, 0.5f, 1f)

  private fun seg(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

  /** [flight]: the lock's way up to the title, [VaultLayout.lockFlight]. */
  fun frame(t: Float, flight: Float): VaultDoorFrame {
    // sg-veil: 0 %, 52 % opaque; then out, eased
    val veil = if (t <= 0.52f) 1f else 1f - ease.transform(seg(t, 0.52f, 1f))
    // vg-lockfly: still until 55 %, then up to the title, to 12 % and out
    val f = if (t <= 0.55f) 0f else fly.transform(seg(t, 0.55f, 1f))
    // sg-glow: in to 45 %, then out and wider
    val glowIn = t <= 0.45f
    val g = if (glowIn) ease.transform(seg(t, 0f, 0.45f)) else ease.transform(seg(t, 0.45f, 1f))
    // sg-shackle: still to 22 %, up 12 by 40 %, turned -28 degrees by 58 %
    val up = when {
      t <= 0.22f -> 0f
      t <= 0.40f -> spring.transform(seg(t, 0.22f, 0.40f))
      else -> 1f
    }
    val turn = when {
      t <= 0.40f -> 0f
      t <= 0.58f -> spring.transform(seg(t, 0.40f, 0.58f))
      else -> 1f
    }
    return VaultDoorFrame(
      veil = veil,
      lockY = f * flight,
      lockScale = 1f - 0.88f * f,
      lockAlpha = 1f - f,
      glowAlpha = if (glowIn) g else 1f - g,
      glowScale = if (glowIn) 0.6f + 0.4f * g else 1f + 0.4f * g,
      shackleY = -12f * up,
      shackleRotation = -28f * turn,
    )
  }
}
