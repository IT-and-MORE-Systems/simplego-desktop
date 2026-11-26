package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.model.HostMode
import chat.simplex.common.model.SMPProxyMode
import chat.simplex.common.model.SharedPreference
import chat.simplex.common.model.TransportSessionMode
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.res.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsTest {
  /** The preferences as plain values, as the app's settings file would hold them. */
  private class Store {
    val values = HashMap<String, Any?>()
    fun <T> pref(key: String, default: T): SharedPreference<T> {
      if (key !in values) values[key] = default
      @Suppress("UNCHECKED_CAST")
      return SharedPreference({ values[key] as T }, { values[key] = it })
    }
  }

  private class Actions : SettingsActions {
    val calls = ArrayList<String>()
    override fun setReceipts(on: Boolean) { calls.add("receipts=$on") }
    override fun applyNetwork() { calls.add("network") }
    override fun applyLanguage(code: String) { calls.add("language=$code") }
    override fun choosePicture() { calls.add("picture") }
    override fun runTest() { calls.add("test") }
    override fun openSupport() { calls.add("support") }
    override fun confirm(sheet: SettingsSheet) { calls.add("sheet=$sheet") }
    override fun export() { calls.add("export") }
    override fun showSource() { calls.add("source") }
  }

  private val store = Store()
  private val prefs = SettingsPrefs(
    lockAfter = store.pref("lockAfter", 15),
    lockOnLid = store.pref("lockOnLid", true),
    notificationsShown = store.pref("notificationsShown", true),
    notificationPreview = store.pref<String?>("notificationPreview", "MESSAGE"),
    linkPreviews = store.pref("linkPreviews", false),
    blurRadius = store.pref("blurRadius", 0),
    acceptImages = store.pref("acceptImages", true),
    saveDraft = store.pref("saveDraft", true),
    showChatPreviews = store.pref("showChatPreviews", true),
    language = store.pref<String?>("language", "en"),
    fontScale = store.pref("fontScale", 1f),
    reactionEffects = store.pref("reactionEffects", true),
    vaultAnimation = store.pref("vaultAnimation", true),
    sessionMode = store.pref("sessionMode", TransportSessionMode.Session),
  )
  private val facts = SettingsFacts(
    name = "Ada", contacts = 3, networkMode = NetworkMode.TOR_REQUIRED, viaTor = true, route = RouteState.CONNECTED,
    proxy = "127.0.0.1:9050", tor = TorState.RUNNING, hostMode = HostMode.Onion, onionRequired = true,
    servers = listOf(ServerFact(ServerKind.MESSAGES, "abcd…wxyz.onion", true), ServerFact(ServerKind.FILES, "efgh…stuv.onion", null)),
    privateRouting = SMPProxyMode.Unknown, receipts = true, lidLock = true, support = "Support", build = "123456789",
  )
  private val actions = Actions()

  private fun page(c: SettingsCategory, f: SettingsFacts = facts) = SettingsRows.page(c, prefs, f, actions)
  private fun ids(c: SettingsCategory, f: SettingsFacts = facts) = page(c, f).rows.map { it.id }

  @Test
  fun theRowsOfEachCategory() {
    assertEquals(6, SettingsCategory.entries.size)
    assertEquals(
      listOf(SettingsRowId.PROFILE, SettingsRowId.PICTURE, SettingsRowId.CONTACTS, SettingsRowId.ADD_CONTACT, SettingsRowId.PASTE_LINK, SettingsRowId.CONTACTS_SEE),
      ids(SettingsCategory.PROFILE)
    )
    assertEquals(
      listOf(
        SettingsRowId.ROUTE, SettingsRowId.NET_MODE, SettingsRowId.TOR, SettingsRowId.ONION, SettingsRowId.CIRCUIT,
        SettingsRowId.SERVER, SettingsRowId.SERVER, SettingsRowId.PRIVATE_ROUTING, SettingsRowId.TEST, SettingsRowId.SUPPORT
      ),
      ids(SettingsCategory.CONNECTION)
    )
    assertEquals(
      listOf(
        SettingsRowId.LOCK_AFTER, SettingsRowId.LOCK_LID, SettingsRowId.LOCK_GO, SettingsRowId.NOTIFY, SettingsRowId.NOTIFY_PREVIEW,
        SettingsRowId.LINK_PREVIEWS, SettingsRowId.RECEIPTS, SettingsRowId.BLUR, SettingsRowId.AUTO_IMAGES, SettingsRowId.DRAFTS, SettingsRowId.LAST_MESSAGES
      ),
      ids(SettingsCategory.PRIVACY)
    )
    assertEquals(
      listOf(SettingsRowId.LANGUAGE, SettingsRowId.TEXT_SIZE, SettingsRowId.COLOURS, SettingsRowId.REACTION_FX, SettingsRowId.VAULT_FX, SettingsRowId.PREVIEW),
      ids(SettingsCategory.APPEARANCE)
    )
    assertEquals(
      listOf(
        SettingsRowId.STORAGE, SettingsRowId.DELETE_FILES, SettingsRowId.ENCRYPT_FILES, SettingsRowId.VAULT_FOLDERS,
        SettingsRowId.DB_ENCRYPTION, SettingsRowId.IMPORT, SettingsRowId.DELETE_ALL
      ),
      ids(SettingsCategory.DATA)
    )
    assertEquals(
      listOf(SettingsRowId.ABOUT, SettingsRowId.ACTIVATED, SettingsRowId.UPDATES, SettingsRowId.HELP_SUPPORT, SettingsRowId.SOURCE),
      ids(SettingsCategory.ABOUT)
    )
  }

  @Test
  fun rowsWithoutABackendAreLeftOut() {
    val bare = facts.copy(lidLock = false, support = null, exportAllowed = false)
    assertFalse(SettingsRowId.LOCK_LID in ids(SettingsCategory.PRIVACY, bare))
    assertFalse(SettingsRowId.SUPPORT in ids(SettingsCategory.CONNECTION, bare))
    assertFalse(SettingsRowId.HELP_SUPPORT in ids(SettingsCategory.ABOUT, bare))
    // upstream refuses the export while the database has its random first-start passphrase
    assertFalse(SettingsRowId.EXPORT in ids(SettingsCategory.DATA, bare))
    assertTrue(SettingsRowId.EXPORT in ids(SettingsCategory.DATA, facts.copy(exportAllowed = true)))
  }

  private fun toggle(c: SettingsCategory, id: SettingsRowId) = page(c).row(id) as SettingsRow.Toggle
  private fun choice(c: SettingsCategory, id: SettingsRowId) = page(c).row(id) as SettingsRow.Choice

  @Test
  fun everySwitchWritesAndReadsItsSetting() {
    val bound = listOf(
      Triple(SettingsCategory.PRIVACY, SettingsRowId.LOCK_LID, "lockOnLid"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.NOTIFY, "notificationsShown"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.LINK_PREVIEWS, "linkPreviews"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.AUTO_IMAGES, "acceptImages"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.DRAFTS, "saveDraft"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.LAST_MESSAGES, "showChatPreviews"),
      Triple(SettingsCategory.APPEARANCE, SettingsRowId.REACTION_FX, "reactionEffects"),
      Triple(SettingsCategory.APPEARANCE, SettingsRowId.VAULT_FX, "vaultAnimation"),
    )
    for ((c, id, key) in bound) {
      val before = store.values[key] as Boolean
      assertEquals(before, toggle(c, id).on, "$id reads $key")
      toggle(c, id).set(!before)
      assertEquals(!before, store.values[key], "$id writes $key")
      assertEquals(!before, toggle(c, id).on, "$id reads $key again")
    }
    // blur: on is upstream's soft blur, off no blur
    assertFalse(toggle(SettingsCategory.PRIVACY, SettingsRowId.BLUR).on)
    toggle(SettingsCategory.PRIVACY, SettingsRowId.BLUR).set(true)
    assertEquals(SettingsRows.BLUR_RADIUS, store.values["blurRadius"])
    assertTrue(toggle(SettingsCategory.PRIVACY, SettingsRowId.BLUR).on)
    toggle(SettingsCategory.PRIVACY, SettingsRowId.BLUR).set(false)
    assertEquals(0, store.values["blurRadius"])
    // the own Tor circuit per contact: upstream's transport isolation per entity, else per user; sent to the core
    assertFalse(toggle(SettingsCategory.CONNECTION, SettingsRowId.CIRCUIT).on)
    toggle(SettingsCategory.CONNECTION, SettingsRowId.CIRCUIT).set(true)
    assertEquals(TransportSessionMode.Entity, store.values["sessionMode"])
    assertTrue(toggle(SettingsCategory.CONNECTION, SettingsRowId.CIRCUIT).on)
    toggle(SettingsCategory.CONNECTION, SettingsRowId.CIRCUIT).set(false)
    assertEquals(TransportSessionMode.User, store.values["sessionMode"])
    assertEquals(listOf("network", "network"), actions.calls)
    // delivery receipts go through upstream's API
    toggle(SettingsCategory.PRIVACY, SettingsRowId.RECEIPTS).set(false)
    assertEquals("receipts=false", actions.calls.last())
    assertFalse(toggle(SettingsCategory.PRIVACY, SettingsRowId.RECEIPTS).copyOn(facts.copy(receipts = false)))
  }

  private fun SettingsRow.Toggle.copyOn(f: SettingsFacts): Boolean = (SettingsRows.page(SettingsCategory.PRIVACY, prefs, f, actions).row(id) as SettingsRow.Toggle).on

  @Test
  fun everyChoiceWritesAndReadsItsSetting() {
    // lock after inactivity: 5 min, 15 min, 1 hour, never
    assertEquals(1, choice(SettingsCategory.PRIVACY, SettingsRowId.LOCK_AFTER).selected)
    for ((i, minutes) in listOf(5, 15, 60, 0).withIndex().reversed()) {
      choice(SettingsCategory.PRIVACY, SettingsRowId.LOCK_AFTER).pick(i)
      assertEquals(minutes, store.values["lockAfter"])
      assertEquals(i, choice(SettingsCategory.PRIVACY, SettingsRowId.LOCK_AFTER).selected)
    }
    // the notification shows name and text, the name only, nothing
    for ((i, mode) in listOf("MESSAGE", "CONTACT", "HIDDEN").withIndex().reversed()) {
      choice(SettingsCategory.PRIVACY, SettingsRowId.NOTIFY_PREVIEW).pick(i)
      assertEquals(mode, store.values["notificationPreview"])
      assertEquals(i, choice(SettingsCategory.PRIVACY, SettingsRowId.NOTIFY_PREVIEW).selected)
    }
    // text size: upstream's font scale 0.9 / 1.0 / 1.15
    for ((i, scale) in listOf(0.9f, 1f, 1.15f).withIndex().reversed()) {
      choice(SettingsCategory.APPEARANCE, SettingsRowId.TEXT_SIZE).pick(i)
      assertEquals(scale, store.values["fontScale"])
      assertEquals(i, choice(SettingsCategory.APPEARANCE, SettingsRowId.TEXT_SIZE).selected)
    }
    // language: the same setting as the DE / EN switch; the locale follows
    assertTrue(choice(SettingsCategory.APPEARANCE, SettingsRowId.LANGUAGE).pick(1))
    assertEquals("de", store.values["language"])
    assertEquals(1, choice(SettingsCategory.APPEARANCE, SettingsRowId.LANGUAGE).selected)
    assertEquals("language=de", actions.calls.last())
    SettingsRows.setLanguage(prefs, actions, "en")
    assertEquals("en", store.values["language"])
    assertEquals(0, choice(SettingsCategory.APPEARANCE, SettingsRowId.LANGUAGE).selected)
    // the selected option again changes nothing
    assertFalse(choice(SettingsCategory.APPEARANCE, SettingsRowId.LANGUAGE).pick(0))
  }

  @Test
  fun lockedRowsCannotChange() {
    val net = choice(SettingsCategory.CONNECTION, SettingsRowId.NET_MODE)
    assertTrue(net.locked)
    assertEquals(0, net.selected)
    assertFalse(net.pick(2))
    assertEquals(0, choice(SettingsCategory.CONNECTION, SettingsRowId.NET_MODE).selected)
    assertEquals(1, SettingsRows.page(SettingsCategory.CONNECTION, prefs, facts.copy(networkMode = NetworkMode.TOR_OPTIONAL), actions).let { (it.row(SettingsRowId.NET_MODE) as SettingsRow.Choice).selected })
    assertEquals(2, SettingsRows.page(SettingsCategory.CONNECTION, prefs, facts.copy(networkMode = NetworkMode.DIRECT), actions).let { (it.row(SettingsRowId.NET_MODE) as SettingsRow.Choice).selected })
    for ((c, id) in listOf(
      SettingsCategory.CONNECTION to SettingsRowId.ONION, SettingsCategory.CONNECTION to SettingsRowId.PRIVATE_ROUTING,
      SettingsCategory.APPEARANCE to SettingsRowId.COLOURS, SettingsCategory.DATA to SettingsRowId.ENCRYPT_FILES,
      SettingsCategory.DATA to SettingsRowId.VAULT_FOLDERS, SettingsCategory.DATA to SettingsRowId.DB_ENCRYPTION,
    )) {
      val row = page(c).row(id)
      assertTrue(row is SettingsRow.Value && row.lock, "$id is a value with the lock")
    }
    // nothing was written
    assertTrue(actions.calls.isEmpty())
  }

  @Test
  fun theValuesOfTheLockedRows() {
    assertEquals(SettingsRows.onionValue(HostMode.Onion, true), (page(SettingsCategory.CONNECTION).row(SettingsRowId.ONION) as SettingsRow.Value).value)
    assertEquals(SettingsRows.routingValue(SMPProxyMode.Unknown), (page(SettingsCategory.CONNECTION).row(SettingsRowId.PRIVATE_ROUTING) as SettingsRow.Value).value)
    assertTrue(SettingsRows.onionValue(HostMode.Public, true) != SettingsRows.onionValue(HostMode.Onion, true))
    // Tor on this laptop: the proxy as the sub line; without a proxy only the value "Not used"
    assertEquals(raw("127.0.0.1:9050"), (page(SettingsCategory.CONNECTION).row(SettingsRowId.TOR) as SettingsRow.Value).sub)
    val direct = SettingsRows.page(SettingsCategory.CONNECTION, prefs, facts.copy(proxy = null, tor = TorState.NOT_USED), actions).row(SettingsRowId.TOR) as SettingsRow.Value
    assertNull(direct.sub)
    assertEquals(res(MRdesktopMain.strings.sg_set_not_used), direct.value)
    // the updates row shows the installed build, without a status dot
    val updates = page(SettingsCategory.ABOUT).row(SettingsRowId.UPDATES) as SettingsRow.Value
    assertEquals(raw("123456789"), updates.value)
    assertNull(updates.dot)
  }

  @Test
  fun buttonsCallTheirActionsAndTheDeletionsAskFirst() {
    (page(SettingsCategory.DATA).row(SettingsRowId.DELETE_FILES) as SettingsRow.Button).act()
    (page(SettingsCategory.DATA).row(SettingsRowId.IMPORT) as SettingsRow.Button).act()
    val wipe = page(SettingsCategory.DATA).row(SettingsRowId.DELETE_ALL) as SettingsRow.Button
    assertTrue(wipe.danger)
    wipe.act()
    (page(SettingsCategory.CONNECTION).row(SettingsRowId.TEST) as SettingsRow.Button).act()
    (page(SettingsCategory.CONNECTION).row(SettingsRowId.SUPPORT) as SettingsRow.Button).act()
    (page(SettingsCategory.PROFILE).row(SettingsRowId.PICTURE) as SettingsRow.Button).act()
    (page(SettingsCategory.ABOUT).row(SettingsRowId.SOURCE) as SettingsRow.Button).act()
    assertEquals(listOf("sheet=DELETE_FILES", "sheet=IMPORT", "sheet=DELETE_ALL", "test", "support", "picture", "source"), actions.calls)
    // while a test runs, the button waits
    assertFalse((page(SettingsCategory.CONNECTION, facts.copy(testing = true)).row(SettingsRowId.TEST) as SettingsRow.Button).enabled)
  }

  @Test
  fun theSidebarValues() {
    assertEquals(raw("Ada"), SettingsRows.sidebarValue(SettingsCategory.PROFILE, facts))
    assertEquals(res(MRdesktopMain.strings.sg_set_v_tor), SettingsRows.sidebarValue(SettingsCategory.CONNECTION, facts))
    assertEquals(res(MRdesktopMain.strings.sg_set_v_direct), SettingsRows.sidebarValue(SettingsCategory.CONNECTION, facts.copy(viaTor = false)))
    assertEquals(res(MRdesktopMain.strings.sg_set_v_dark), SettingsRows.sidebarValue(SettingsCategory.APPEARANCE, facts))
    assertNull(SettingsRows.sidebarValue(SettingsCategory.DATA, facts))
  }

  @Test
  fun theCategoryIsRememberedForTheSessionAndStartsWithProfile() {
    assertEquals(SettingsCategory.PROFILE, SettingsSession.category)
    val s = MainState(false)
    assertEquals(SettingsCategory.PROFILE, s.settingsCategory)
    s.openSettings()
    s.pickCategory(SettingsCategory.DATA)
    assertEquals(1, s.settingsSlides)
    s.leaveSettings()
    assertEquals(SettingsCategory.DATA, MainState(false).settingsCategory)
    SettingsSession.category = SettingsCategory.PROFILE
  }

  @Test
  fun escClosesTheSheetThenGoesBackToTheChats() {
    assertEquals(EscTarget.SETTINGS_SHEET, MainEsc.target(false, false, MainBoard.NONE, false, false, settings = true, settingsSheet = true))
    assertEquals(EscTarget.SETTINGS, MainEsc.target(false, false, MainBoard.NONE, false, false, settings = true))
    // a board or the menu over the pane closes first
    assertEquals(EscTarget.BOARD, MainEsc.target(false, false, MainBoard.SEARCH, false, false, settings = true, settingsSheet = true))
    assertEquals(EscTarget.MENU, MainEsc.target(false, false, MainBoard.NONE, true, false, settings = true))
    assertEquals(EscTarget.NOTHING, MainEsc.target(false, true, MainBoard.NONE, false, false, settings = true))
    // in the window: the sheet, then the chats
    val s = MainState(false)
    s.openSettings()
    s.settingsSheet = SettingsSheet.DELETE_ALL
    s.escape()
    assertNull(s.settingsSheet)
    assertTrue(s.settings)
    s.escape()
    assertFalse(s.settings)
    // the sheet after a deletion stays until its button
    s.openSettings()
    s.settingsSheet = SettingsSheet.RESTART
    s.escape()
    assertEquals(SettingsSheet.RESTART, s.settingsSheet)
  }

  @Test
  fun theServersAreMasked() {
    assertEquals("abcd…wxyz.onion", ServerMask.mask("smp://fingerprint=@abcdefghijklmnopqrstuvwxyz.onion:5223"))
    assertEquals("abcd…wxyz.onion", ServerMask.mask("xftp://fp@abcdefghijklmnopqrstuvwxyz.onion,other.example:443"))
    assertEquals("serv…mple", ServerMask.mask("smp://fp@server.example"))
    assertEquals("short.onion", ServerMask.mask("smp://fp@short.onion"))
  }

  @Test
  fun theTestLineAndTheRoute() {
    val at = raw("17:58")
    assertEquals(res(MRdesktopMain.strings.sg_set_test_line_ok, at), SettingsRows.testLine(TestFact(at, 2, 2, false), false))
    assertEquals(res(MRdesktopMain.strings.sg_set_test_line_some, at, 1, 2), SettingsRows.testLine(TestFact(at, 2, 1, false), false))
    assertEquals(res(MRdesktopMain.strings.sg_set_test_line_tor, at), SettingsRows.testLine(TestFact(at, 2, 0, true), false))
    assertEquals(res(MRdesktopMain.strings.sg_set_testing), SettingsRows.testLine(null, true))
    assertEquals(RouteState.CONNECTED, RouteStates.of(2, 1, 0))
    assertEquals(RouteState.CONNECTING, RouteStates.of(0, 0, 1))
    assertEquals(RouteState.NOT_CONNECTED, RouteStates.of(0, 2, 0))
    assertEquals(RouteState.UNKNOWN, RouteStates.of(0, 0, 0))
  }

  @Test
  fun theLockAfterInactivity() {
    assertFalse(InactivityLock.due(0, 14 * 60_000L, 15))
    assertTrue(InactivityLock.due(0, 15 * 60_000L, 15))
    assertTrue(InactivityLock.due(1_000, 1_000 + 5 * 60_000L, 5))
    assertFalse(InactivityLock.due(0, Long.MAX_VALUE / 2, 0))
  }

  @Test
  fun theLockAfterInactivityIsNeverUntilTheCalculatorAndTheOldDefaultMovesOnce() {
    fun settingsOf(values: MutableMap<String, Any>) = MainWindowSettings(
      read = { k, d -> values[k] as? Boolean ?: d },
      write = { k, v -> values[k] = v },
      readInt = { k, d -> values[k] as? Int ?: d },
      writeInt = { k, v -> values[k] = v },
      has = { k -> k in values },
    )
    // a fresh install: Never
    assertEquals(0, settingsOf(mutableMapOf()).lockAfter)
    assertEquals(3, SettingsRows.lockIndex(SettingsRows.LOCK_DEFAULT))
    // an install that kept the old default of 15 minutes (nothing stored): Never, once
    val old = mutableMapOf<String, Any>()
    settingsOf(old).moveLockDefaultToNever()
    assertEquals(0, old[MainWindowSettings.LOCK_AFTER])
    assertEquals(true, old[MainWindowSettings.LOCK_DEFAULT_MOVED])
    // a value the user chose stays, also 15 minutes, and the move runs only once
    for (chosen in listOf(5, 15, 60)) {
      val v = mutableMapOf<String, Any>(MainWindowSettings.LOCK_AFTER to chosen)
      settingsOf(v).moveLockDefaultToNever()
      assertEquals(chosen, settingsOf(v).lockAfter)
    }
    val later = mutableMapOf<String, Any>(MainWindowSettings.LOCK_DEFAULT_MOVED to true)
    settingsOf(later).moveLockDefaultToNever()
    assertFalse(MainWindowSettings.LOCK_AFTER in later)
    later[MainWindowSettings.LOCK_AFTER] = 15
    settingsOf(later).moveLockDefaultToNever()
    assertEquals(15, settingsOf(later).lockAfter)
  }

  @Test
  fun theLidAndTheScreenLockOverDBus() {
    val session = LidLockSignals.sessionPath("2")
    assertEquals("/org/freedesktop/login1/session/_32", session)
    assertEquals("/org/freedesktop/login1/session/c1", LidLockSignals.sessionPath("c1"))
    assertNull(LidLockSignals.sessionPath(null))
    assertTrue(LidLockSignals.locks("/org/freedesktop/login1: org.freedesktop.login1.Manager.PrepareForSleep (true,)", session))
    assertFalse(LidLockSignals.locks("/org/freedesktop/login1: org.freedesktop.login1.Manager.PrepareForSleep (false,)", session))
    assertTrue(LidLockSignals.locks("/org/freedesktop/login1/session/_32: org.freedesktop.login1.Session.Lock ()", session))
    assertFalse(LidLockSignals.locks("/org/freedesktop/login1/session/_33: org.freedesktop.login1.Session.Lock ()", session))
    assertTrue(LidLockSignals.locks("/org/freedesktop/login1/session/_33: org.freedesktop.login1.Session.Lock ()", null))
    assertFalse(LidLockSignals.locks("/org/freedesktop/login1/session/_32: org.freedesktop.login1.Session.Unlock ()", session))
  }

  @Test
  fun theTitleIsCentredUnlessItRunsIntoTheChatsButton() {
    // "Settings" (about 88 wide) beside "Chats" (ending at 117): centred
    assertEquals(136, SettingsLayout.titleLeft(360, 88, 117, 12))
    // "Einstellungen" (about 150) beside "Gespräche" (ending at 147): right of the button
    assertEquals(159, SettingsLayout.titleLeft(360, 150, 147, 12))
  }

  @Test
  fun theSidebarFitsWithoutScrolling() {
    // six categories: 80 + 6 x 56 + 5 x 4 = 436; the footer of 102 ends 36 above the dock
    assertEquals(436f, SettingsLayout.categoriesBottom(6))
    assertEquals(562f, SettingsLayout.footerTop(800f))
    assertEquals(690f, SettingsLayout.minHeight(6))
    assertTrue(SettingsLayout.fits(720f, 6))
    assertTrue(SettingsLayout.fits(800f, 6))
    // with the calculator of B14 (seven categories) 720 is too low by 30
    assertEquals(750f, SettingsLayout.minHeight(7))
    assertFalse(SettingsLayout.fits(720f, 7))
  }
}
