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
import kotlin.math.min

/** The tabs of the vault's header: Alle | Notizen | Fotos | Dateien | Ordner. */
enum class VaultTab { ALL, NOTES, PHOTOS, FILES, FOLDERS }

/** What an item of the private notes is in the vault: text a note, an image a photo, anything with a file a file. */
enum class VaultKind { NOTE, PHOTO, FILE }

/** One item of the private notes as the vault shows it; [size] is the bytes its file takes, 0 for a note. */
data class VaultEntry(val id: Long, val kind: VaultKind, val text: String, val fileName: String?, val size: Long, val ts: Instant)

/** The sizes of the vault in the pane (main-window-desktop-v2.dc.html, `vaultVals()`), in dp and ms. */
object VaultLayout {
  const val HEADER_HEIGHT = 132f
  const val TABS_WIDTH = 560f
  const val COLUMN_MAX = 900f
  const val WIDE = 800f
  const val NOTE_HEIGHT = 136f
  const val FOLDER_HEIGHT = 128f
  const val SHEET_WIDTH = 440f
  const val NOTE_BAR = 72f

  /** The opening: the lock springs open and flies to the title in 1400 ms; the content rises from 760 ms. */
  const val DOOR_MS = 1400
  const val REVEAL_MS = 760

  /** The rise of the content after the door: hero, folder strip, then the three sections. */
  const val RISE_HERO = 0
  const val RISE_STRIP = 50
  val RISE_SECTIONS = listOf(90, 170, 250)

  /** The content column: `min(900, pane - 96)`. */
  fun columnWidth(paneWidth: Float): Float = min(COLUMN_MAX, paneWidth - MainLayout.COLUMN_MARGIN)

  fun photoColumns(column: Float): Int = if (column >= WIDE) 5 else 4
  fun noteColumns(column: Float): Int = if (column >= WIDE) 4 else 3
  fun folderColumns(column: Float): Int = if (column >= WIDE) 4 else 3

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

  /** The sections a tab shows, in the design's order: photos, notes, files. The folder tab shows none of them. */
  fun sections(tab: VaultTab): List<VaultKind> = when (tab) {
    VaultTab.ALL -> listOf(VaultKind.PHOTO, VaultKind.NOTE, VaultKind.FILE)
    VaultTab.NOTES -> listOf(VaultKind.NOTE)
    VaultTab.PHOTOS -> listOf(VaultKind.PHOTO)
    VaultTab.FILES -> listOf(VaultKind.FILE)
    VaultTab.FOLDERS -> emptyList()
  }

  /** The entries of [kind], newest first. */
  fun of(entries: List<VaultEntry>, kind: VaultKind): List<VaultEntry> = entries.filter { it.kind == kind }.sortedByDescending { it.ts }

  fun filter(entries: List<VaultEntry>, tab: VaultTab): List<VaultEntry> {
    val kinds = sections(tab).toSet()
    return entries.filter { it.kind in kinds }.sortedByDescending { it.ts }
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
