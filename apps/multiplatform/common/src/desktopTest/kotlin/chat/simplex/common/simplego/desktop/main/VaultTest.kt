package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.model.MsgContent
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import java.util.Locale
import kotlin.test.*

class VaultTest {
  // The content

  private fun entry(id: Long, kind: VaultKind, text: String = "", file: String? = null, size: Long = 0, ts: Long = id) =
    VaultEntry(id, kind, text, file, size, Instant.fromEpochSeconds(ts))

  private val sample = listOf(
    entry(1, VaultKind.NOTE, "Treffpunkt Freitag\nCafé am Markt, 14 Uhr."),
    entry(2, VaultKind.NOTE, "Werkstatt\nFräser 6 mm"),
    entry(3, VaultKind.NOTE, "Idee"),
    entry(4, VaultKind.NOTE, "Rückruf\nKunde"),
    entry(5, VaultKind.PHOTO, file = "whiteboard.jpg", size = 1_000_000),
    entry(6, VaultKind.PHOTO, file = "quittung.png", size = 200_000),
    entry(7, VaultKind.PHOTO, file = "lageplan.jpg", size = 300_000),
    entry(8, VaultKind.FILE, file = "Angebot_SimpleGo.pdf", size = 1_258_291),
    entry(9, VaultKind.FILE, file = "Vertrag_Entwurf.docx", size = 253_952),
    entry(10, VaultKind.FILE, file = "Inventar.xlsx", size = 32_768),
  )

  @Test
  fun theKindsOfTheItems() {
    assertEquals(VaultKind.NOTE, VaultContent.kind(MsgContent.MCText("a"), false))
    assertEquals(VaultKind.PHOTO, VaultContent.kind(MsgContent.MCImage("", "data"), true))
    assertEquals(VaultKind.FILE, VaultContent.kind(MsgContent.MCFile(""), true))
    assertEquals(VaultKind.FILE, VaultContent.kind(MsgContent.MCVoice("", 3), true))
    assertNull(VaultContent.kind(MsgContent.MCText("  "), false))
    assertNull(VaultContent.kind(null, false))
  }

  @Test
  fun theTabsFilterTheSections() {
    assertEquals(listOf(VaultKind.PHOTO, VaultKind.NOTE, VaultKind.FILE), VaultContent.sections(VaultTab.ALL))
    assertEquals(listOf(4L, 3L, 2L, 1L), VaultContent.filter(sample, VaultTab.NOTES).map { it.id })
    assertEquals(listOf(7L, 6L, 5L), VaultContent.filter(sample, VaultTab.PHOTOS).map { it.id })
    assertEquals(listOf(10L, 9L, 8L), VaultContent.filter(sample, VaultTab.FILES).map { it.id })
    assertEquals(10, VaultContent.filter(sample, VaultTab.ALL).size)
    assertTrue(VaultContent.filter(sample, VaultTab.FOLDERS).isEmpty())
  }

  @Test
  fun theHeroCountsAndTheSizeUsed() {
    assertEquals(mapOf(VaultKind.NOTE to 4, VaultKind.PHOTO to 3, VaultKind.FILE to 3), VaultContent.counts(sample))
    assertEquals(1_000_000L + 200_000 + 300_000 + 1_258_291 + 253_952 + 32_768, VaultContent.sizeUsed(sample))
    assertEquals("2,9 MB", VaultContent.formatSize(VaultContent.sizeUsed(sample), Locale.GERMANY))
    assertEquals("1.2 MB", VaultContent.formatSize(1_258_291, Locale.US))
    assertEquals("248 KB", VaultContent.formatSize(253_952, Locale.GERMANY))
    assertEquals("512 B", VaultContent.formatSize(512, Locale.GERMANY))
  }

  @Test
  fun theGridsChooseTheirColumnsByTheColumnWidth() {
    // 1280 x 800: the pane is 920 (expanded) or 1192 (collapsed); the column min(900, pane - 96)
    assertEquals(824f, VaultLayout.columnWidth(920f))
    assertEquals(900f, VaultLayout.columnWidth(1192f))
    assertEquals(5, VaultLayout.photoColumns(824f))
    assertEquals(4, VaultLayout.noteColumns(824f))
    assertEquals(4, VaultLayout.folderColumns(800f))
    assertEquals(4, VaultLayout.photoColumns(799f))
    assertEquals(3, VaultLayout.noteColumns(799f))
    assertEquals(3, VaultLayout.folderColumns(700f))
  }

  @Test
  fun aNoteIsItsFirstLineAndTheRest() {
    assertEquals("Treffpunkt Freitag", VaultContent.title("\n  Treffpunkt Freitag \nCafé am Markt\n14 Uhr"))
    assertEquals("Café am Markt\n14 Uhr", VaultContent.body("\n  Treffpunkt Freitag \nCafé am Markt\n14 Uhr"))
    assertEquals("", VaultContent.body("Idee"))
    assertEquals("Idee", VaultContent.noteText("Idee", " "))
    assertEquals("Idee\nSprachnotizen", VaultContent.noteText(" Idee", "Sprachnotizen "))
    assertEquals("Whiteboard", VaultContent.photoName("", "Whiteboard.jpg"))
    assertEquals("Quittung", VaultContent.photoName("Quittung", "img_1.jpg"))
  }

  @Test
  fun theFileBadges() {
    assertEquals("PDF", VaultContent.badge("Angebot.pdf"))
    assertEquals("DOC", VaultContent.badge("Vertrag.docx"))
    assertEquals("XLS", VaultContent.badge("Inventar.xlsx"))
    assertEquals("ZIP", VaultContent.badge("Backup.tar.gz"))
    assertEquals("MP3", VaultContent.badge("Memo.mp3"))
    assertEquals("M4A", VaultContent.badge("voice_1.m4a"))
    assertEquals("FILE", VaultContent.badge("README"))
  }

  @Test
  fun theDatesOfTheVault() {
    val zone = TimeZone.UTC
    val now = Instant.parse("2026-11-25T12:00:00Z")
    assertEquals(VaultDay.TODAY, VaultDates.day(Instant.parse("2026-11-25T09:20:00Z"), now, zone))
    assertEquals(VaultDay.YESTERDAY, VaultDates.day(Instant.parse("2026-11-24T23:59:00Z"), now, zone))
    assertEquals(VaultDay.THIS_YEAR, VaultDates.day(Instant.parse("2026-11-18T10:00:00Z"), now, zone))
    assertEquals(VaultDay.OLDER, VaultDates.day(Instant.parse("2025-12-31T10:00:00Z"), now, zone))
  }

  // The opening and Esc

  @Test
  fun theLockOpensAndFliesToTheTitle() {
    val flight = VaultLayout.lockFlight(800f)
    assertEquals(-374f, flight)
    val start = VaultDoor.frame(0f, flight)
    assertEquals(1f, start.veil)
    assertEquals(0f, start.lockY, 0.001f)
    assertEquals(0f, start.shackleY, 0.001f)
    // the shackle is up and turned before the flight starts
    val still = VaultDoor.frame(0.55f, flight)
    assertEquals(-12f, still.shackleY, 0.001f)
    assertEquals(0f, still.lockY, 0.001f)
    assertEquals(1f, still.lockAlpha)
    val open = VaultDoor.frame(0.58f, flight)
    assertEquals(-28f, open.shackleRotation, 0.001f)
    assertTrue(open.lockAlpha > 0.9f)
    // mid flight: on the way up, smaller, the veil fading
    val mid = VaultDoor.frame(0.78f, flight)
    assertTrue(mid.lockY < 0f && mid.lockY > flight, "${mid.lockY}")
    assertTrue(mid.lockScale < 1f && mid.lockScale > 0.12f)
    assertTrue(mid.veil < 1f && mid.veil > 0f)
    val end = VaultDoor.frame(1f, flight)
    assertEquals(flight, end.lockY, 0.01f)
    assertEquals(0.12f, end.lockScale, 0.001f)
    assertEquals(0f, end.lockAlpha, 0.001f)
    assertEquals(0f, end.veil, 0.001f)
    // the glow is fullest at 45 %
    assertEquals(1f, VaultDoor.frame(0.45f, flight).glowAlpha, 0.001f)
    assertEquals(0.6f, start.glowScale, 0.001f)
  }

  @Test
  fun escClosesTheVaultsPartsBeforeTheBoards() {
    assertEquals(EscTarget.VAULT_SHEET, MainEsc.target(false, false, MainBoard.NONE, false, true, vaultSheet = true, vaultNote = true))
    assertEquals(EscTarget.VAULT_NOTE, MainEsc.target(false, false, MainBoard.NONE, false, true, vaultSheet = false, vaultNote = true))
    assertEquals(EscTarget.TRAY, MainEsc.target(false, false, MainBoard.NONE, false, true))
    // a board or the menu over the vault closes first
    assertEquals(EscTarget.BOARD, MainEsc.target(false, false, MainBoard.SEARCH, false, false, vaultSheet = true, vaultNote = true))
    assertEquals(EscTarget.MENU, MainEsc.target(false, false, MainBoard.NONE, true, false, vaultNote = true))
    assertEquals(EscTarget.PICKER, MainEsc.target(true, false, MainBoard.NONE, false, false, vaultNote = true))
    assertEquals(EscTarget.NOTHING, MainEsc.target(false, true, MainBoard.NONE, false, false, vaultNote = true))
  }

  @Test
  fun theVaultAnimationIsOnByDefaultAndKept() {
    val values = HashMap<String, Boolean>()
    val settings = MainWindowSettings({ k, d -> values[k] ?: d }, { k, v -> values[k] = v })
    assertTrue(settings.vaultAnimation)
    settings.vaultAnimation = false
    assertEquals(false, values[MainWindowSettings.VAULT_ANIMATION])
    assertFalse(settings.vaultAnimation)
  }
}
