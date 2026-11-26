package chat.simplex.common.simplego.desktop.main

import androidx.compose.ui.graphics.vector.PathParser
import chat.simplex.common.views.chatlist.GoAction
import chat.simplex.res.*
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GoMenuTest {
  @Test
  fun openingTheListLeavesBeforeTheMenuComesIn() {
    assertEquals(0, GoMenuMotion.listDelay(open = true))
    assertTrue(GoMenuMotion.menuInStart() > GoMenuMotion.listDelay(open = true))
    assertEquals(120, GoMenuMotion.menuInStart())
    assertEquals(420, GoMenuMotion.listMs(open = true))
    // the profile first, then the tiles row by row, 50 ms apart, then the hint
    assertEquals(120, GoMenuMotion.headDelay(open = true))
    assertEquals(listOf(170, 170, 220, 220, 270, 270, 320, 320), GoMenuMotion.tiles.indices.map { GoMenuMotion.tileDelay(it, open = true) })
    assertTrue(GoMenuMotion.hintDelay(open = true) > GoMenuMotion.tiles.indices.maxOf { GoMenuMotion.tileDelay(it, open = true) })
  }

  @Test
  fun closingTheMenuLeavesBeforeTheListComesBack() {
    // the bottom row drops first
    assertEquals(listOf(120, 120, 80, 80, 40, 40, 0, 0), GoMenuMotion.tiles.indices.map { GoMenuMotion.tileDelay(it, open = false) })
    assertEquals(0, GoMenuMotion.hintDelay(open = false))
    assertEquals(200, GoMenuMotion.listDelay(open = false))
    assertTrue(GoMenuMotion.menuOutLast() < GoMenuMotion.listDelay(open = false))
    assertEquals(560, GoMenuMotion.listMs(open = false))
  }

  @Test
  fun eightTilesInTwoColumnsInTheDesignsOrder() {
    assertEquals(
      listOf(GoTile.ONE_TIME_LINK, GoTile.PASTE, GoTile.ADDRESS, GoTile.ARCHIVE, GoTile.LISTS, GoTile.BACKUP, GoTile.SECURITY, GoTile.SETTINGS),
      GoMenuMotion.tiles
    )
    assertEquals(4, GoMenuMotion.rows)
    // 176 + 4 x 100 + 3 x 10 = 606 at 1280 x 800; at 720 the tiles give up height for the hint
    assertEquals(100f, GoMenuMotion.tileHeight(800f - MainLayout.DOCK_HEIGHT))
    assertEquals(606f, GoMenuMotion.tilesBottom(800f - MainLayout.DOCK_HEIGHT))
    assertEquals(87f, GoMenuMotion.tileHeight(720f - MainLayout.DOCK_HEIGHT))
    for (h in listOf(720f, 800f, 1080f)) {
      val region = h - MainLayout.DOCK_HEIGHT
      assertTrue(GoMenuMotion.tilesBottom(region) + 12f + 36f + 18f <= region, "height $h")
    }
  }

  @Test
  fun aTileClosesTheMenuAndOpensItsBoard() {
    val s = MainState(collapsed = false)
    for ((tile, board) in listOf(GoTile.ONE_TIME_LINK to MainBoard.LINK, GoTile.PASTE to MainBoard.PASTE, GoTile.SECURITY to MainBoard.SECURITY)) {
      s.onGo(GoAction.TOGGLE_MENU)
      assertTrue(s.menu)
      s.onTile(tile)
      assertFalse(s.menu, "$tile")
      assertEquals(board, s.board, "$tile")
      s.onGo(GoAction.CLOSE_BOARD)
    }
  }

  @Test
  fun backupOpensTheSettingsAtBackupAndData() {
    val s = MainState(collapsed = false)
    SettingsSession.category = SettingsCategory.PROFILE
    s.settingsCategory = SettingsCategory.PROFILE
    s.menu = true
    s.onTile(GoTile.BACKUP)
    assertFalse(s.menu)
    assertTrue(s.settings)
    assertEquals(SettingsCategory.DATA, s.settingsCategory)
    s.leaveSettings()
    s.menu = true
    s.onTile(GoTile.SETTINGS)
    assertTrue(s.settings)
    // Settings opens the last category of the run
    assertEquals(SettingsCategory.DATA, s.settingsCategory)
    SettingsSession.category = SettingsCategory.PROFILE
  }

  @Test
  fun escAndGoCloseTheMenu() {
    val s = MainState(collapsed = true)
    s.onGo(GoAction.TOGGLE_MENU)
    assertTrue(s.menu)
    s.escape()
    assertFalse(s.menu)
    s.onGo(GoAction.TOGGLE_MENU)
    s.onGo(GoAction.TOGGLE_MENU)
    assertFalse(s.menu)
  }

  @Test
  fun theIconsOfTheTilesAreDrawnWhole() {
    // the file's compact arcs ("a4 4 0 005.7 0") are written out: each icon spans its 24 x 24 box
    for (t in GoTile.entries) {
      val b = PathParser().parsePathString(GoMenuIcons.of(t).paths.single()).toPath().getBounds()
      assertTrue(b.width >= 7f && b.height >= 12f && b.width * b.height >= 120f && b.right <= 24.5f && b.bottom <= 24.5f, "$t: $b")
    }
  }

  @Test
  fun theHintHasTwoLines() {
    for (l in listOf(Locale.ENGLISH, Locale.GERMAN)) assertEquals(2, MRdesktopMain.strings.sg_menu_hint.localized(l).lines().size, "$l")
  }

  @Test
  fun aStoppedChatLeavesOnlyTheSettingsAndTheBackup() {
    for (t in GoTile.entries) {
      assertTrue(GoMenuMotion.usable(t, chatStopped = false))
      assertEquals(t == GoTile.SETTINGS || t == GoTile.BACKUP, GoMenuMotion.usable(t, chatStopped = true), "$t")
    }
  }
}
