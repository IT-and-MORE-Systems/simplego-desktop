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
 * What the vault's pane shows (Briefing Desktop 13, vault-desktop-v1.dc.html): the sidebar's
 * navigation Overview, Photos, Notes, Files, or a folder of the tree.
 */
enum class VaultNav { OVERVIEW, PHOTOS, NOTES, FILES, FOLDER }

data class VaultView(val nav: VaultNav, val folder: String? = null) {
  companion object {
    val OVERVIEW = VaultView(VaultNav.OVERVIEW)
    fun folder(id: String) = VaultView(VaultNav.FOLDER, id)
  }
}

/** What an item of the private notes is in the vault: text a note, an image a photo, anything with a file a file. */
enum class VaultKind { NOTE, PHOTO, FILE }

/** One item of the private notes as the vault shows it; [size] is the bytes its file takes, 0 for a note. */
data class VaultEntry(val id: Long, val kind: VaultKind, val text: String, val fileName: String?, val size: Long, val ts: Instant)

/** The sizes of the vault (vault-desktop-v1.dc.html; the opening and the open note from main-window-desktop-v2.dc.html), in dp and ms. */
object VaultLayout {
  // the sidebar
  const val NAV_TOP = 128f
  const val NAV_ROW = 46f
  const val NAV_GAP = 2f
  const val FOLDERS_LABEL_TOP = 324f
  const val TREE_TOP = 352f
  const val TREE_ROW = 44f
  const val TREE_INDENT = 24f
  const val FOOTER_HEIGHT = 44f
  /** The storage line ends 20 above the dock (800 high: from 636, as the file). */
  const val FOOTER_GAP = 20f

  // the pane
  const val GRID_GAP = 12f
  const val PHOTO_HEIGHT = 132f
  const val PHOTO_HEIGHT_BIG = 196f
  const val MIN_COLUMNS = 4
  const val NOTE_HEIGHT = 136f
  const val NOTE_HEIGHT_BIG = 200f
  const val NOTE_LINES = 3
  const val NOTE_LINES_BIG = 6
  /** From this pane width the notes have 4 columns, below 3. */
  const val NOTES_WIDE = 1200f
  const val FOLDER_HEIGHT = 96f
  const val FOLDER_COLUMNS = 4
  const val FILE_ROW = 56f
  const val SHEET_WIDTH = 440f
  const val NOTE_BAR = 72f

  /** The opening: the lock springs open and flies to the title in 1400 ms; the content rises from 760 ms. */
  const val DOOR_MS = 1400
  const val REVEAL_MS = 760

  /** The rise of the content after the door: hero, folder strip, then the three sections. */
  const val RISE_HERO = 0
  const val RISE_STRIP = 50
  val RISE_SECTIONS = listOf(90, 170, 250)

  /** The content: the pane's width with 32 on each side. */
  fun contentWidth(paneWidth: Float): Float = MainLayout.columnWidth(paneWidth)

  /**
   * Photo tiles at least as wide as they are high (132, or 196 in Photos and in a folder), with a
   * gap of 12; the count grows with the width and is never below 4.
   */
  fun photoColumns(paneWidth: Float, big: Boolean): Int {
    val tile = if (big) PHOTO_HEIGHT_BIG else PHOTO_HEIGHT
    return max(MIN_COLUMNS, floor((contentWidth(paneWidth) + GRID_GAP) / (tile + GRID_GAP)).toInt())
  }

  fun photoHeight(big: Boolean): Float = if (big) PHOTO_HEIGHT_BIG else PHOTO_HEIGHT

  /** Notes: 3 columns below a pane of 1200, 4 from 1200. */
  fun noteColumns(paneWidth: Float): Int = if (paneWidth >= NOTES_WIDE) 4 else 3

  fun noteHeight(big: Boolean): Float = if (big) NOTE_HEIGHT_BIG else NOTE_HEIGHT

  fun noteLines(big: Boolean): Int = if (big) NOTE_LINES_BIG else NOTE_LINES

  /** The storage line's top in a window [height] high; the tree scrolls above it. */
  fun footerTop(height: Float): Float = height - MainLayout.DOCK_HEIGHT - FOOTER_GAP - FOOTER_HEIGHT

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

  /** The sections a view shows, in the design's order: photos, notes, files. */
  fun sections(nav: VaultNav): List<VaultKind> = when (nav) {
    VaultNav.OVERVIEW, VaultNav.FOLDER -> listOf(VaultKind.PHOTO, VaultKind.NOTE, VaultKind.FILE)
    VaultNav.PHOTOS -> listOf(VaultKind.PHOTO)
    VaultNav.NOTES -> listOf(VaultKind.NOTE)
    VaultNav.FILES -> listOf(VaultKind.FILE)
  }

  /** Photos are bigger in Photos and in a folder; notes only in Notes (the file's folder view keeps them small). */
  fun bigPhotos(nav: VaultNav): Boolean = nav != VaultNav.OVERVIEW
  fun bigNotes(nav: VaultNav): Boolean = nav == VaultNav.NOTES

  /** The entries of [kind], newest first. */
  fun of(entries: List<VaultEntry>, kind: VaultKind): List<VaultEntry> = entries.filter { it.kind == kind }.sortedByDescending { it.ts }

  /** What [view] shows of [entries], newest first: everything of its kinds; in a folder only the folder's own items. */
  fun filter(entries: List<VaultEntry>, view: VaultView, tree: VaultFolderTree): List<VaultEntry> {
    val kinds = sections(view.nav).toSet()
    val inFolder = view.folder?.let { tree.itemsIn(it) }
    return entries.filter { it.kind in kinds && (inFolder == null || it.id in inFolder) }.sortedByDescending { it.ts }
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

/** One row of the folder tree: the folder, its depth, whether it has subfolders and whether they show. */
data class VaultTreeRow(val folder: VaultFolder, val depth: Int, val hasChildren: Boolean, val open: Boolean)

object VaultTree {
  /** The tree's rows depth first; the subfolders of a folder show while it is in [expanded]. */
  fun rows(tree: VaultFolderTree, noteFolderId: Long, expanded: Set<String>): List<VaultTreeRow> {
    val out = ArrayList<VaultTreeRow>()
    fun walk(parent: String?, depth: Int) {
      for (f in tree.children(parent, noteFolderId)) {
        val kids = tree.children(f.id, noteFolderId).isNotEmpty()
        val open = kids && f.id in expanded
        out.add(VaultTreeRow(f, depth, kids, open))
        if (open) walk(f.id, depth + 1)
      }
    }
    walk(null, 0)
    return out
  }

  /** The chevron: the folder's branch opens or closes. */
  fun toggle(expanded: Set<String>, id: String): Set<String> = if (id in expanded) expanded - id else expanded + id

  /** A selected folder opens its branch: the folder and every folder above it. */
  fun open(tree: VaultFolderTree, expanded: Set<String>, id: String): Set<String> = expanded + tree.path(id).map { it.id }

  /** The left padding of a row: 14, and 24 more per level. */
  fun indent(depth: Int): Float = 14f + depth * VaultLayout.TREE_INDENT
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

/** The sheets of the vault: a new folder (in [VaultSheet.folderId], null the top level), deleting a folder or an item, moving an item. */
enum class VaultSheetKind { NEW_FOLDER, DELETE_FOLDER, DELETE_ITEM, MOVE_ITEM }

data class VaultSheet(val kind: VaultSheetKind, val folderId: String? = null, val itemId: Long? = null)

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
