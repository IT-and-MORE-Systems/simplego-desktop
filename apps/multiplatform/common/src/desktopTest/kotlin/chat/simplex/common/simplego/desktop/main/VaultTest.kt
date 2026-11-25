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

  private val tree = VaultFolderTree()
    .create("Projects", null, 1, "p", 1)!!
    .create("Laptop", "p", 1, "l", 2)!!
    .create("Server", "p", 1, "s", 3)!!
    .create("Rack", "s", 1, "r", 4)!!
    .create("Travel", null, 1, "t", 5)!!
    .assign(2, "p").assign(5, "p").assign(8, "l").assign(1, "t")

  @Test
  fun theViewsFilterTheSections() {
    assertEquals(listOf(VaultKind.PHOTO, VaultKind.NOTE, VaultKind.FILE), VaultContent.sections(VaultNav.OVERVIEW))
    assertEquals(listOf(VaultKind.PHOTO, VaultKind.NOTE, VaultKind.FILE), VaultContent.sections(VaultNav.FOLDER))
    assertEquals(listOf(4L, 3L, 2L, 1L), VaultContent.filter(sample, VaultView(VaultNav.NOTES), tree).map { it.id })
    assertEquals(listOf(7L, 6L, 5L), VaultContent.filter(sample, VaultView(VaultNav.PHOTOS), tree).map { it.id })
    assertEquals(listOf(10L, 9L, 8L), VaultContent.filter(sample, VaultView(VaultNav.FILES), tree).map { it.id })
    assertEquals(10, VaultContent.filter(sample, VaultView.OVERVIEW, tree).size)
    // a folder shows its own items, newest first
    assertEquals(listOf(5L, 2L), VaultContent.filter(sample, VaultView.folder("p"), tree).map { it.id })
    assertEquals(listOf(8L), VaultContent.filter(sample, VaultView.folder("l"), tree).map { it.id })
    assertTrue(VaultContent.filter(sample, VaultView.folder("r"), tree).isEmpty())
    // photos are bigger in Photos and in a folder, notes only in Notes
    assertFalse(VaultContent.bigPhotos(VaultNav.OVERVIEW))
    assertTrue(VaultContent.bigPhotos(VaultNav.PHOTOS))
    assertTrue(VaultContent.bigPhotos(VaultNav.FOLDER))
    assertTrue(VaultContent.bigNotes(VaultNav.NOTES))
    assertFalse(VaultContent.bigNotes(VaultNav.FOLDER))
  }

  @Test
  fun theNavigationCounts() {
    assertEquals(10, VaultContent.navCount(sample, VaultNav.OVERVIEW))
    assertEquals(3, VaultContent.navCount(sample, VaultNav.PHOTOS))
    assertEquals(4, VaultContent.navCount(sample, VaultNav.NOTES))
    assertEquals(3, VaultContent.navCount(sample, VaultNav.FILES))
    assertEquals(0, VaultContent.navCount(emptyList(), VaultNav.OVERVIEW))
  }

  @Test
  fun theTreeExpandsAndCollapses() {
    // closed: the top level only, chevrons where there are subfolders
    val closed = VaultTree.rows(tree, 1, emptySet())
    assertEquals(listOf("p", "t"), closed.map { it.folder.id })
    assertEquals(listOf(true, false), closed.map { it.hasChildren })
    assertEquals(listOf(false, false), closed.map { it.open })
    // the chevron opens a branch, one level
    val one = VaultTree.toggle(emptySet(), "p")
    assertEquals(listOf("p" to 0, "l" to 1, "s" to 1, "t" to 0), VaultTree.rows(tree, 1, one).map { it.folder.id to it.depth })
    // and closes it again
    assertEquals(listOf("p", "t"), VaultTree.rows(tree, 1, VaultTree.toggle(one, "p")).map { it.folder.id })
    // a selected folder opens its branch: every folder above it and itself
    val opened = VaultTree.open(tree, emptySet(), "r")
    assertEquals(setOf("p", "s", "r"), opened)
    assertEquals(listOf("p", "l", "s", "r", "t"), VaultTree.rows(tree, 1, opened).map { it.folder.id })
    // a closed parent hides an open child
    assertEquals(listOf("p", "t"), VaultTree.rows(tree, 1, opened - "p").map { it.folder.id })
    // 24 dp per level
    assertEquals(listOf(14f, 38f, 62f), listOf(0, 1, 2).map { VaultTree.indent(it) })
    // another note folder (another profile) has its own tree
    assertTrue(VaultTree.rows(tree, 2, opened).isEmpty())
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
  fun theColumnsGrowWithThePaneWidth() {
    // the pane: 1280 expanded 920, 1280 collapsed 1192, 1560 at 1920 expanded; content = pane - 64
    assertEquals(856f, VaultLayout.contentWidth(920f))
    // overview photos: tiles at least 132 wide with a gap of 12, never fewer than 4
    assertEquals(6, VaultLayout.photoColumns(920f, big = false))
    assertEquals(7, VaultLayout.photoColumns(1200f, big = false))
    assertEquals(10, VaultLayout.photoColumns(1560f, big = false))
    assertEquals(4, VaultLayout.photoColumns(500f, big = false))
    // Photos and folders: tiles of 196, at least 4 columns
    assertEquals(4, VaultLayout.photoColumns(920f, big = true))
    assertEquals(5, VaultLayout.photoColumns(1200f, big = true))
    assertEquals(7, VaultLayout.photoColumns(1560f, big = true))
    // notes: 3 columns below a pane of 1200, 4 from 1200
    assertEquals(3, VaultLayout.noteColumns(920f))
    assertEquals(3, VaultLayout.noteColumns(1199f))
    assertEquals(4, VaultLayout.noteColumns(1200f))
    assertEquals(4, VaultLayout.noteColumns(1560f))
    // heights and lines
    assertEquals(132f, VaultLayout.photoHeight(false))
    assertEquals(196f, VaultLayout.photoHeight(true))
    assertEquals(136f, VaultLayout.noteHeight(false))
    assertEquals(200f, VaultLayout.noteHeight(true))
    assertEquals(3, VaultLayout.noteLines(false))
    assertEquals(6, VaultLayout.noteLines(true))
    // the storage line ends 20 above the dock: from 636 at 800, as the file
    assertEquals(636f, VaultLayout.footerTop(800f))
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
