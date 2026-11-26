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

  private val P = VaultKind.PHOTO
  private val N = VaultKind.NOTE
  private val F = VaultKind.FILE

  /** Photos: Projects with Laptop and Server, Server with Rack; Notes: Travel; Files: Contracts. */
  private val tree = VaultFolderTree()
    .create("Projects", P, null, 1, "p", 1)!!
    .create("Laptop", P, "p", 1, "l", 2)!!
    .create("Server", P, "p", 1, "s", 3)!!
    .create("Rack", P, "s", 1, "r", 4)!!
    .create("Travel", N, null, 1, "t", 5)!!
    .create("Contracts", F, null, 1, "c", 6)!!
    .assign(5, "p", P)!!.assign(6, "l", P)!!.assign(2, "t", N)!!.assign(8, "c", F)!!

  @Test
  fun theViewsFilterTheSections() {
    assertEquals(listOf(P, N, F), VaultContent.sections(VaultView.OVERVIEW, tree))
    // a kind and its folders show only that kind
    assertEquals(listOf(P), VaultContent.sections(VaultView(VaultNav.PHOTOS), tree))
    assertEquals(listOf(P), VaultContent.sections(VaultView.folder("l"), tree))
    assertEquals(listOf(N), VaultContent.sections(VaultView.folder("t"), tree))
    assertEquals(listOf(4L, 3L, 2L, 1L), VaultContent.filter(sample, VaultView(VaultNav.NOTES), tree).map { it.id })
    assertEquals(listOf(7L, 6L, 5L), VaultContent.filter(sample, VaultView(VaultNav.PHOTOS), tree).map { it.id })
    assertEquals(listOf(10L, 9L, 8L), VaultContent.filter(sample, VaultView(VaultNav.FILES), tree).map { it.id })
    assertEquals(10, VaultContent.filter(sample, VaultView.OVERVIEW, tree).size)
    // a folder shows what is in its branch, newest first (the file)
    assertEquals(listOf(6L, 5L), VaultContent.filter(sample, VaultView.folder("p"), tree).map { it.id })
    assertEquals(listOf(6L), VaultContent.filter(sample, VaultView.folder("l"), tree).map { it.id })
    assertTrue(VaultContent.filter(sample, VaultView.folder("r"), tree).isEmpty())
    assertEquals(listOf(8L), VaultContent.filter(sample, VaultView.folder("c"), tree).map { it.id })
    // the overview shows the newest: 6 photos, 3 notes, 3 files; a kind shows all
    val photos = (1L..9L).map { entry(100 + it, P) }
    assertEquals(6, VaultContent.shown(photos, P, overview = true).size)
    assertEquals(9, VaultContent.shown(photos, P, overview = false).size)
    assertEquals(3, VaultContent.shown(VaultContent.of(sample, N), N, overview = true).size)
    assertEquals(3, VaultContent.shown(VaultContent.of(sample, F), F, overview = true).size)
    // the folders as tiles: a kind its top level, a folder its own, the overview none
    assertEquals(listOf("p"), VaultContent.subfolders(VaultView(VaultNav.PHOTOS), tree, 1)!!.map { it.id })
    assertEquals(listOf("l", "s"), VaultContent.subfolders(VaultView.folder("p"), tree, 1)!!.map { it.id })
    assertEquals(emptyList(), VaultContent.subfolders(VaultView(VaultNav.FILES), tree, 2))
    assertNull(VaultContent.subfolders(VaultView.OVERVIEW, tree, 1))
    // what is added goes into the open folder of its kind, else to the kind's top level
    assertEquals("t", VaultContent.target(VaultView.folder("t"), tree, N))
    assertNull(VaultContent.target(VaultView.folder("t"), tree, P))
    assertNull(VaultContent.target(VaultView(VaultNav.NOTES), tree, N))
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
  fun eachKindOpensItsOwnTree() {
    fun keys(expanded: Set<String>) = VaultTree.rows(tree, 1, expanded, sample).map { it.key }
    // closed: Overview and the three kinds, each with its count and a chevron
    val closed = VaultTree.rows(tree, 1, emptySet(), sample)
    assertEquals(listOf("overview", "kind:photos", "kind:notes", "kind:files"), closed.map { it.key })
    assertEquals(listOf(10, 3, 4, 3), closed.map { it.count })
    assertEquals(listOf(false, true, true, true), closed.map { it.chevron })
    // a kind opens its tree: its top-level folders, then its "New folder"
    val photos = VaultTree.toggle(emptySet(), VaultTree.kindKey(P))
    assertEquals(listOf("overview", "kind:photos", "p", "new:kind:photos", "kind:notes", "kind:files"), keys(photos))
    // a folder with subfolders has a chevron and opens one level; 18 per level from 28
    val p = VaultTree.toggle(photos, "p")
    val rows = VaultTree.rows(tree, 1, p, sample)
    assertEquals(listOf("p" to 1, "l" to 2, "s" to 2), rows.filter { it.type == VaultNavRowType.FOLDER }.map { it.key to it.depth })
    assertEquals(listOf(true, false, true), rows.filter { it.type == VaultNavRowType.FOLDER }.map { it.chevron })
    // a folder counts the items of its branch
    assertEquals(2, rows.first { it.key == "p" }.count)
    assertEquals(listOf(12f, 46f, 64f, 82f), listOf(0, 1, 2, 3).map { VaultTree.indent(it) })
    // and closes again
    assertEquals(keys(photos), keys(VaultTree.toggle(p, "p")))
    // the kinds open independently
    val both = VaultTree.toggle(p, VaultTree.kindKey(F))
    assertEquals(listOf("overview", "kind:photos", "p", "l", "s", "new:kind:photos", "kind:notes", "kind:files", "c", "new:kind:files"), keys(both))
    // a selected folder opens its kind and its branch
    val opened = VaultTree.open(tree, emptySet(), "r")
    assertEquals(setOf("p", "s", "r", "kind:photos"), opened)
    assertEquals(listOf("overview", "kind:photos", "p", "l", "s", "r", "new:kind:photos", "kind:notes", "kind:files"), keys(opened))
    // a closed kind hides its open folders
    assertEquals(listOf("overview", "kind:photos", "kind:notes", "kind:files"), keys(opened - "kind:photos"))
    // a view opens its kind
    assertEquals(setOf("kind:notes"), VaultTree.openFor(VaultView(VaultNav.NOTES), tree, emptySet()))
    assertEquals(emptySet(), VaultTree.openFor(VaultView.OVERVIEW, tree, emptySet()))
    // "New folder" goes into the selected folder of that kind, else to the kind's top level
    assertEquals("s", VaultTree.newFolderParent(VaultView.folder("s"), tree, P))
    assertNull(VaultTree.newFolderParent(VaultView.folder("s"), tree, N))
    assertNull(VaultTree.newFolderParent(VaultView(VaultNav.PHOTOS), tree, P))
    // another note folder (another profile) has its own trees
    assertTrue(VaultTree.rows(tree, 2, opened, emptyList()).none { it.type == VaultNavRowType.FOLDER })
  }

  @Test
  fun aClickOnTheNavigation() {
    val s = MainState(collapsed = false)
    val kindRow = VaultTree.rows(VaultFolderTree(), 1, emptySet(), sample).first { it.key == "kind:notes" }
    // a kind opens its view and its tree
    s.clickVaultRow(kindRow)
    assertEquals(VaultView(VaultNav.NOTES), s.vaultView)
    assertTrue("kind:notes" in s.vaultExpanded)
    // a click on the selected kind closes and opens its tree
    s.clickVaultRow(kindRow.copy(open = true))
    assertFalse("kind:notes" in s.vaultExpanded)
    s.clickVaultRow(kindRow)
    assertTrue("kind:notes" in s.vaultExpanded)
    // "New folder" opens the sheet for that kind at its top level
    s.clickVaultRow(VaultNavRow(VaultNavRowType.NEW_FOLDER, F, null, 1, 0, chevron = false, open = false))
    assertEquals(VaultSheet(VaultSheetKind.NEW_FOLDER, null, folderKind = F), s.vaultSheet)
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
  fun theSizesOfThePane() {
    // the pane: 1280 expanded 920, 1560 at 1920 expanded; content = pane - 64
    assertEquals(856f, VaultLayout.contentWidth(920f))
    // the overview: the newest photos in 6 columns of 132; a kind and a folder: 4 columns of 180
    assertEquals(6, VaultLayout.photoColumns(overview = true))
    assertEquals(4, VaultLayout.photoColumns(overview = false))
    assertEquals(132f, VaultLayout.photoHeight(overview = true))
    assertEquals(180f, VaultLayout.photoHeight(overview = false))
    // notes in 3 columns, 136 high, 3 lines; folder tiles 84 in 4 columns
    assertEquals(3, VaultLayout.NOTE_COLUMNS)
    assertEquals(136f, VaultLayout.NOTE_HEIGHT)
    assertEquals(3, VaultLayout.NOTE_LINES)
    assertEquals(84f, VaultLayout.FOLDER_HEIGHT)
    assertEquals(4, VaultLayout.FOLDER_COLUMNS)
    // the storage line ends 8 above the dock (from 652 at 800, as the file); the navigation ends 8 above it
    assertEquals(652f, VaultLayout.footerTop(800f))
    assertEquals(644f - 128f, VaultLayout.navHeight(800f, 128f))
  }

  @Test
  fun theDashboardFiguresComeFromTheEntries() {
    // the overview: the storage per kind (a note counts its text), the last addition
    val storage = VaultFigures.storageByKind(sample)
    assertEquals(listOf(P, N, F), storage.map { it.first })
    assertEquals(1_500_000L, storage[0].second)
    val noteBytes = sample.filter { it.kind == N }.sumOf { it.text.toByteArray(Charsets.UTF_8).size.toLong() }
    assertEquals(noteBytes, storage[1].second)
    assertEquals(1_258_291L + 253_952 + 32_768, storage[2].second)
    assertEquals(Instant.fromEpochSeconds(10), VaultFigures.lastAdded(sample))
    assertNull(VaultFigures.lastAdded(emptyList()))
    // notes: the words and the last edited note
    val notes = VaultContent.of(sample, N)
    assertEquals(7 + 4 + 1 + 2, VaultFigures.words(notes))
    val edited = notes.map { if (it.id == 2L) it.copy(edited = Instant.fromEpochSeconds(99)) else it }
    assertEquals(2L, VaultFigures.lastEdited(edited)!!.id)
    // photos: the three newest for the mosaic
    assertEquals(listOf(7L, 6L, 5L), VaultFigures.mosaic(VaultContent.of(sample, P)).map { it.id })
    // files: the largest and the storage per type, the largest first
    val files = VaultContent.of(sample, F)
    assertEquals("Angebot_SimpleGo.pdf", VaultFigures.largest(files)!!.fileName)
    assertEquals(listOf("PDF" to 1_258_291L, "DOC" to 253_952L, "XLS" to 32_768L), VaultFigures.byType(files))
    // beyond three types the rest is one part
    val many = files + listOf(entry(20, F, file = "a.zip", size = 10), entry(21, F, file = "b.mp3", size = 5))
    assertEquals(listOf("PDF", "DOC", "XLS", null), VaultFigures.byType(many).map { it.first })
    assertEquals(15L, VaultFigures.byType(many).last().second)
    // a folder: the items of its branch and its subfolders
    assertEquals(2 to 2, VaultFigures.folder(tree, "p", sample))
    assertEquals(0 to 0, VaultFigures.folder(tree, "r", sample))
    // the bars: every part with something in it stays visible; empty parts get nothing
    val shares = DashboardMotion.shares(listOf(1_000_000, 10, 0))
    assertEquals(0f, shares[2])
    assertTrue(shares[1] >= 0.019f)
    assertEquals(1f, shares.sum(), 0.0001f)
    assertEquals(listOf(0f, 0f), DashboardMotion.shares(listOf(0, 0)))
    // the sheen runs once across the surface
    assertEquals(-0.3f to 0f, DashboardMotion.sheen(0f))
    assertEquals(1f, DashboardMotion.sheen(0.2f).second, 0.001f)
    assertEquals(1.26f, DashboardMotion.sheen(1f).first, 0.001f)
    assertEquals(0f, DashboardMotion.sheen(1f).second, 0.001f)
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
