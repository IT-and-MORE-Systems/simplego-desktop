package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.model.ChatItemTTL
import chat.simplex.common.model.CloseBehavior
import chat.simplex.common.model.FeatureAllowed
import chat.simplex.common.model.Format
import chat.simplex.common.model.FormattedText
import chat.simplex.common.model.FullChatPreferences
import chat.simplex.common.model.HostMode
import chat.simplex.common.model.NetworkProxyAuth
import chat.simplex.common.model.PrivacyChatListOpenLinksMode
import chat.simplex.common.model.SMPProxyFallback
import chat.simplex.common.model.SMPProxyMode
import chat.simplex.common.model.SharedPreference
import chat.simplex.common.model.SimpleChatPreference
import chat.simplex.common.model.SimplexLinkType
import chat.simplex.common.model.TimedMessagesPreference
import chat.simplex.common.model.TransportSessionMode
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.common.simplego.desktop.CodeStep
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
    override fun saveName(name: String) { calls.add("name=$name") }
    override fun openProfiles() { calls.add("profiles") }
    override fun hideProfile() { calls.add("hide") }
    override fun createAddress() { calls.add("address") }
    override fun setAutoAccept(on: Boolean) { calls.add("autoAccept=$on") }
    override fun showAddress() { calls.add("showAddress") }
    override fun saveDefaults(d: ContactDefaults) { calls.add("defaults=$d") }
    override fun setTimeouts(index: Int) { calls.add("timeouts=$index") }
    override fun openNetworkDetails() { calls.add("netDetails") }
    override fun setTtl(ttl: ChatItemTTL) { calls.add("ttl=${ttl.seconds}") }
    override fun startChat() { calls.add("start") }
    override fun openFormatting() { calls.add("formatting") }
    override fun openConsole() { calls.add("console") }
    override fun openCode(mode: CodeSceneMode) { calls.add("code=$mode") }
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
    incognito = store.pref("incognito", false),
    showMessageStatus = store.pref("showMessageStatus", true),
    sanitizeLinks = store.pref("sanitizeLinks", false),
    openLinks = store.pref("openLinks", PrivacyChatListOpenLinksMode.ASK),
    keepAlive = store.pref("keepAlive", true),
    askRelays = store.pref("askRelays", true),
    densityScale = store.pref("densityScale", 1f),
    cornerRadius = store.pref("cornerRadius", 22.5f),
    closeBehavior = store.pref("closeBehavior", CloseBehavior.Ask),
    developerTools = store.pref("developerTools", false),
    confirmDBUpgrades = store.pref("confirmDBUpgrades", false),
  )
  private val facts = SettingsFacts(
    name = "Ada", profiles = 2, contacts = 3, chats = 4, canHide = true, address = true, autoAccept = false,
    networkMode = NetworkMode.TOR_REQUIRED, viaTor = true, route = RouteState.CONNECTED,
    proxy = "127.0.0.1:9050", tor = TorState.RUNNING, hostMode = HostMode.Onion, onionRequired = true,
    servers = listOf(ServerFact(ServerKind.MESSAGES, "abcd…wxyz.onion", true), ServerFact(ServerKind.FILES, "efgh…stuv.onion", null)),
    privateRouting = SMPProxyMode.Unknown, fallback = SMPProxyFallback.Prohibit, operators = emptyList(), connectTimeout = 30_000_000,
    receipts = true, lidLock = true, tray = true, support = "Support", build = "123456789", version = "0.1.0 alpha", upstreamVersion = "7.1.4",
    coreVersion = "SimpleX Chat 7.1.4", storageMessages = 1_000, storageFiles = 2_000, storageVault = 3_000,
  )
  private val actions = Actions()

  private fun page(c: SettingsCategory, f: SettingsFacts = facts) = SettingsRows.page(c, prefs, f, actions)
  private fun ids(c: SettingsCategory, f: SettingsFacts = facts) = page(c, f).rows.map { it.id }

  @Test
  fun theRowsOfEachCategory() {
    // eight categories in the file's order, the calculator's after privacy (Briefing Desktop 17)
    assertEquals(
      listOf(
        SettingsCategory.PROFILE, SettingsCategory.CHATS, SettingsCategory.CONNECTION, SettingsCategory.PRIVACY, SettingsCategory.CALCULATOR,
        SettingsCategory.APPEARANCE, SettingsCategory.DATA, SettingsCategory.ABOUT
      ),
      SettingsCategory.entries
    )
    assertEquals(
      listOf(
        SettingsRowId.DISGUISE, SettingsRowId.CALC_CODE, SettingsRowId.WINDOW_TITLE, SettingsRowId.CALC_LOCK, SettingsRowId.WRONG_CODE,
        SettingsRowId.CALC_PREVIEW, SettingsRowId.CALC_STEP, SettingsRowId.CALC_STEP, SettingsRowId.CALC_STEP
      ),
      ids(SettingsCategory.CALCULATOR)
    )
    assertEquals(listOf(SettingsRowId.NAME, SettingsRowId.PICTURE, SettingsRowId.PROFILES, SettingsRowId.HIDE_PROFILE, SettingsRowId.INCOGNITO, SettingsRowId.ADDRESS, SettingsRowId.ADDRESS_AUTO, SettingsRowId.ADDRESS_SHOW), ids(SettingsCategory.PROFILE))
    assertEquals(listOf(SettingsRowId.DISAPPEAR, SettingsRowId.REACTIONS, SettingsRowId.VOICE, SettingsRowId.FILES, SettingsRowId.DELETE_EVERYONE, SettingsRowId.MSG_STATUS, SettingsRowId.CLEAN_LINKS, SettingsRowId.OPEN_LINKS), ids(SettingsCategory.CHATS))
    assertEquals(
      listOf(
        SettingsRowId.NET_MODE, SettingsRowId.TOR, SettingsRowId.ONION, SettingsRowId.CIRCUIT, SettingsRowId.PRIVATE_ROUTING, SettingsRowId.FALLBACK,
        SettingsRowId.SERVER, SettingsRowId.SERVER, SettingsRowId.OPERATORS, SettingsRowId.ALL_SERVERS, SettingsRowId.TEST, SettingsRowId.TIMEOUTS, SettingsRowId.KEEP_ALIVE, SettingsRowId.NET_DETAILS, SettingsRowId.SUPPORT
      ),
      ids(SettingsCategory.CONNECTION)
    )
    assertEquals(
      listOf(SettingsRowId.LOCK_AFTER, SettingsRowId.LOCK_LID, SettingsRowId.LOCK_GO, SettingsRowId.NOTIFY, SettingsRowId.NOTIFY_PREVIEW, SettingsRowId.LINK_PREVIEWS, SettingsRowId.RECEIPTS, SettingsRowId.BLUR, SettingsRowId.ASK_RELAYS, SettingsRowId.AUTO_IMAGES, SettingsRowId.DRAFTS, SettingsRowId.LAST_MESSAGES),
      ids(SettingsCategory.PRIVACY)
    )
    assertEquals(listOf(SettingsRowId.LANGUAGE, SettingsRowId.TEXT_SIZE, SettingsRowId.ZOOM, SettingsRowId.CORNERS, SettingsRowId.COLOURS, SettingsRowId.REACTION_FX, SettingsRowId.VAULT_FX, SettingsRowId.TRAY, SettingsRowId.PREVIEW), ids(SettingsCategory.APPEARANCE))
    assertEquals(
      // no database passphrase of its own: the calculator code protects the key (Briefing Desktop 17)
      listOf(SettingsRowId.EXPORT, SettingsRowId.IMPORT, SettingsRowId.STORAGE, SettingsRowId.DELETE_FILES, SettingsRowId.DB_ENCRYPTION, SettingsRowId.TTL, SettingsRowId.RUNNING, SettingsRowId.ENCRYPT_FILES, SettingsRowId.DELETE_ALL),
      ids(SettingsCategory.DATA)
    )
    assertEquals(listOf(SettingsRowId.HOW_TO, SettingsRowId.FORMATTING, SettingsRowId.HELP_SUPPORT, SettingsRowId.ACTIVATED, SettingsRowId.UPDATES, SettingsRowId.CORE, SettingsRowId.SOURCE, SettingsRowId.DEV_TOOLS), ids(SettingsCategory.ABOUT))
    // developer tools on: the console and the confirmation of database upgrades
    store.values["developerTools"] = true
    assertEquals(listOf(SettingsRowId.DEV_TOOLS, SettingsRowId.CONSOLE, SettingsRowId.DB_UPGRADES), ids(SettingsCategory.ABOUT).takeLast(3))
  }

  @Test
  fun rowsWithoutABackendAreLeftOut() {
    val bare = facts.copy(lidLock = false, support = null, tray = false, address = false, coreVersion = null, operators = null)
    assertFalse(SettingsRowId.LOCK_LID in ids(SettingsCategory.PRIVACY, bare))
    assertFalse(SettingsRowId.SUPPORT in ids(SettingsCategory.CONNECTION, bare))
    assertFalse(SettingsRowId.HELP_SUPPORT in ids(SettingsCategory.ABOUT, bare))
    assertFalse(SettingsRowId.TRAY in ids(SettingsCategory.APPEARANCE, bare))
    assertFalse(SettingsRowId.CORE in ids(SettingsCategory.ABOUT, bare))
    assertFalse(SettingsRowId.OPERATORS in ids(SettingsCategory.CONNECTION, bare))
    // without an address: only its switch
    assertEquals(listOf(SettingsRowId.ADDRESS), page(SettingsCategory.PROFILE, bare).right.single().rows.map { it.id })
    // the export waits for the backup assistant (B18), whatever passphrase the database has
    val export = page(SettingsCategory.DATA, bare).row(SettingsRowId.EXPORT) as SettingsRow.Button
    assertFalse(export.enabled)
    assertEquals(res(MRdesktopMain.strings.sg_set_export_sub_assistant), export.sub)
    assertFalse((page(SettingsCategory.DATA, facts.copy(exportAllowed = true)).row(SettingsRowId.EXPORT) as SettingsRow.Button).enabled)
    // a profile can be hidden only while another one stays visible
    assertFalse((page(SettingsCategory.PROFILE, facts.copy(canHide = false)).row(SettingsRowId.HIDE_PROFILE) as SettingsRow.Button).enabled)
  }

  private fun toggle(c: SettingsCategory, id: SettingsRowId) = page(c).row(id) as SettingsRow.Toggle
  private fun choice(c: SettingsCategory, id: SettingsRowId) = page(c).row(id) as SettingsRow.Choice
  private fun button(c: SettingsCategory, id: SettingsRowId) = page(c).row(id) as SettingsRow.Button

  @Test
  fun everySwitchWritesAndReadsItsSetting() {
    val bound = listOf(
      Triple(SettingsCategory.PROFILE, SettingsRowId.INCOGNITO, "incognito"),
      Triple(SettingsCategory.CHATS, SettingsRowId.MSG_STATUS, "showMessageStatus"),
      Triple(SettingsCategory.CHATS, SettingsRowId.CLEAN_LINKS, "sanitizeLinks"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.LOCK_LID, "lockOnLid"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.NOTIFY, "notificationsShown"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.LINK_PREVIEWS, "linkPreviews"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.ASK_RELAYS, "askRelays"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.AUTO_IMAGES, "acceptImages"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.DRAFTS, "saveDraft"),
      Triple(SettingsCategory.PRIVACY, SettingsRowId.LAST_MESSAGES, "showChatPreviews"),
      Triple(SettingsCategory.APPEARANCE, SettingsRowId.REACTION_FX, "reactionEffects"),
      Triple(SettingsCategory.APPEARANCE, SettingsRowId.VAULT_FX, "vaultAnimation"),
      Triple(SettingsCategory.ABOUT, SettingsRowId.DEV_TOOLS, "developerTools"),
    )
    for ((c, id, key) in bound) {
      val before = store.values[key] as Boolean
      assertEquals(before, toggle(c, id).on, "$id reads $key")
      toggle(c, id).set(!before)
      assertEquals(!before, store.values[key], "$id writes $key")
      assertEquals(!before, toggle(c, id).on, "$id reads $key again")
    }
    store.values["developerTools"] = true
    toggle(SettingsCategory.ABOUT, SettingsRowId.DB_UPGRADES).set(true)
    assertEquals(true, store.values["confirmDBUpgrades"])
    // blur: on is upstream's soft blur, off no blur
    assertFalse(toggle(SettingsCategory.PRIVACY, SettingsRowId.BLUR).on)
    toggle(SettingsCategory.PRIVACY, SettingsRowId.BLUR).set(true)
    assertEquals(SettingsRows.BLUR_RADIUS, store.values["blurRadius"])
    toggle(SettingsCategory.PRIVACY, SettingsRowId.BLUR).set(false)
    assertEquals(0, store.values["blurRadius"])
    // keep running when closed: upstream's close behaviour, minimize to the tray or quit
    assertFalse(toggle(SettingsCategory.APPEARANCE, SettingsRowId.TRAY).on)
    toggle(SettingsCategory.APPEARANCE, SettingsRowId.TRAY).set(true)
    assertEquals(CloseBehavior.MinimizeToTray, store.values["closeBehavior"])
    toggle(SettingsCategory.APPEARANCE, SettingsRowId.TRAY).set(false)
    assertEquals(CloseBehavior.Quit, store.values["closeBehavior"])
    // the network switches go to the core: the own Tor circuit (transport isolation per entity, else per user), keep-alive
    actions.calls.clear()
    toggle(SettingsCategory.CONNECTION, SettingsRowId.CIRCUIT).set(true)
    assertEquals(TransportSessionMode.Entity, store.values["sessionMode"])
    toggle(SettingsCategory.CONNECTION, SettingsRowId.CIRCUIT).set(false)
    assertEquals(TransportSessionMode.User, store.values["sessionMode"])
    toggle(SettingsCategory.CONNECTION, SettingsRowId.KEEP_ALIVE).set(false)
    assertEquals(false, store.values["keepAlive"])
    assertEquals(listOf("network", "network", "network"), actions.calls)
    // through upstream's API: delivery receipts, the address and its acceptance, what new contacts get
    toggle(SettingsCategory.PRIVACY, SettingsRowId.RECEIPTS).set(false)
    toggle(SettingsCategory.PROFILE, SettingsRowId.ADDRESS_AUTO).set(true)
    toggle(SettingsCategory.PROFILE, SettingsRowId.ADDRESS).set(false)
    toggle(SettingsCategory.PROFILE, SettingsRowId.ADDRESS).copyIn(facts.copy(address = false)).set(true)
    toggle(SettingsCategory.CHATS, SettingsRowId.REACTIONS).set(false)
    toggle(SettingsCategory.CHATS, SettingsRowId.DELETE_EVERYONE).set(true)
    assertEquals(
      listOf(
        "receipts=false", "autoAccept=true", "sheet=DELETE_ADDRESS", "address",
        "defaults=${facts.defaults.copy(reactions = false)}", "defaults=${facts.defaults.copy(fullDelete = true)}",
      ),
      actions.calls.drop(3)
    )
    // the chat stops only after its sheet; it starts at once
    actions.calls.clear()
    toggle(SettingsCategory.DATA, SettingsRowId.RUNNING).set(false)
    toggle(SettingsCategory.DATA, SettingsRowId.RUNNING).copyIn(facts.copy(running = false), SettingsCategory.DATA).set(true)
    assertEquals(listOf("sheet=STOP_CHAT", "start"), actions.calls)
    // a switch that waits for the chat changes nothing
    val stopped = page(SettingsCategory.CHATS, facts.copy(running = false)).row(SettingsRowId.VOICE) as SettingsRow.Toggle
    assertFalse(stopped.enabled)
    stopped.set(false)
    assertEquals(listOf("sheet=STOP_CHAT", "start"), actions.calls)
  }

  private fun SettingsRow.Toggle.copyIn(f: SettingsFacts, c: SettingsCategory = SettingsCategory.PROFILE): SettingsRow.Toggle =
    SettingsRows.page(c, prefs, f, actions).row(id) as SettingsRow.Toggle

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
    // text size, zoom and the corners of profile pictures: upstream's font scale, density and radius
    for ((id, key, values) in listOf(
      Triple(SettingsRowId.TEXT_SIZE, "fontScale", listOf(0.9f, 1f, 1.15f)),
      Triple(SettingsRowId.ZOOM, "densityScale", listOf(0.9f, 1f, 1.25f)),
      Triple(SettingsRowId.CORNERS, "cornerRadius", listOf(50f, 22.5f, 0f)),
    )) {
      for ((i, v) in values.withIndex().reversed()) {
        choice(SettingsCategory.APPEARANCE, id).pick(i)
        assertEquals(v, store.values[key], "$id")
        assertEquals(i, choice(SettingsCategory.APPEARANCE, id).selected, "$id")
      }
    }
    // open links from chats: never, ask, open
    for ((i, mode) in listOf(PrivacyChatListOpenLinksMode.NO, PrivacyChatListOpenLinksMode.ASK, PrivacyChatListOpenLinksMode.YES).withIndex().reversed()) {
      choice(SettingsCategory.CHATS, SettingsRowId.OPEN_LINKS).pick(i)
      assertEquals(mode, store.values["openLinks"])
      assertEquals(i, choice(SettingsCategory.CHATS, SettingsRowId.OPEN_LINKS).selected)
    }
    // language: the same setting as the DE / EN switch; the locale follows
    assertTrue(choice(SettingsCategory.APPEARANCE, SettingsRowId.LANGUAGE).pick(1))
    assertEquals("de", store.values["language"])
    assertEquals("language=de", actions.calls.last())
    SettingsRows.setLanguage(prefs, actions, "en")
    assertEquals(0, choice(SettingsCategory.APPEARANCE, SettingsRowId.LANGUAGE).selected)
    // the selected option again changes nothing
    assertFalse(choice(SettingsCategory.APPEARANCE, SettingsRowId.LANGUAGE).pick(0))
    // what goes to upstream's API: disappearing messages for new contacts, the waiting times, delete messages after
    actions.calls.clear()
    assertEquals(0, choice(SettingsCategory.CHATS, SettingsRowId.DISAPPEAR).selected)
    choice(SettingsCategory.CHATS, SettingsRowId.DISAPPEAR).pick(2)
    assertEquals(1, choice(SettingsCategory.CONNECTION, SettingsRowId.TIMEOUTS).selected)
    choice(SettingsCategory.CONNECTION, SettingsRowId.TIMEOUTS).pick(2)
    choice(SettingsCategory.DATA, SettingsRowId.TTL).pick(4)
    assertEquals(listOf("defaults=${facts.defaults.copy(ttl = 7 * 86400)}", "timeouts=2", "ttl=${365 * 86400L}"), actions.calls)
    assertEquals(3, (page(SettingsCategory.CHATS, facts.copy(defaults = facts.defaults.copy(ttl = 30 * 86400))).row(SettingsRowId.DISAPPEAR) as SettingsRow.Choice).selected)
    assertEquals(2, (page(SettingsCategory.CONNECTION, facts.copy(connectTimeout = 60_000_000)).row(SettingsRowId.TIMEOUTS) as SettingsRow.Choice).selected)
    assertEquals(2, (page(SettingsCategory.DATA, facts.copy(ttl = ChatItemTTL.Week)).row(SettingsRowId.TTL) as SettingsRow.Choice).selected)
  }

  @Test
  fun lockedRowsCannotChange() {
    val net = choice(SettingsCategory.CONNECTION, SettingsRowId.NET_MODE)
    assertTrue(net.locked)
    assertEquals(0, net.selected)
    assertFalse(net.pick(2))
    assertEquals(1, (page(SettingsCategory.CONNECTION, facts.copy(networkMode = NetworkMode.TOR_OPTIONAL)).row(SettingsRowId.NET_MODE) as SettingsRow.Choice).selected)
    assertEquals(2, (page(SettingsCategory.CONNECTION, facts.copy(networkMode = NetworkMode.DIRECT)).row(SettingsRowId.NET_MODE) as SettingsRow.Choice).selected)
    for ((c, id) in listOf(
      SettingsCategory.CONNECTION to SettingsRowId.ONION, SettingsCategory.CONNECTION to SettingsRowId.PRIVATE_ROUTING,
      SettingsCategory.CONNECTION to SettingsRowId.FALLBACK, SettingsCategory.CONNECTION to SettingsRowId.OPERATORS,
      SettingsCategory.APPEARANCE to SettingsRowId.COLOURS, SettingsCategory.DATA to SettingsRowId.ENCRYPT_FILES,
      SettingsCategory.DATA to SettingsRowId.DB_ENCRYPTION,
    )) {
      val row = page(c).row(id)
      assertTrue(row is SettingsRow.Value && row.lock, "$id is a value with the lock")
    }
    // while the chat is stopped, the choices that need it wait
    assertFalse(choice(SettingsCategory.DATA, SettingsRowId.TTL).locked)
    assertTrue((page(SettingsCategory.DATA, facts.copy(running = false)).row(SettingsRowId.TTL) as SettingsRow.Choice).locked)
    // nothing was written
    assertTrue(actions.calls.isEmpty())
  }

  @Test
  fun theValuesOfTheLockedRows() {
    assertEquals(SettingsRows.onionValue(HostMode.Onion, true), (page(SettingsCategory.CONNECTION).row(SettingsRowId.ONION) as SettingsRow.Value).value)
    assertEquals(SettingsRows.routingValue(SMPProxyMode.Unknown), (page(SettingsCategory.CONNECTION).row(SettingsRowId.PRIVATE_ROUTING) as SettingsRow.Value).value)
    assertEquals(res(MRdesktopMain.strings.sg_set_fb_never), (page(SettingsCategory.CONNECTION).row(SettingsRowId.FALLBACK) as SettingsRow.Value).value)
    // operators: none on is "Only ours", else their names
    assertEquals(res(MRdesktopMain.strings.sg_set_operators_own), (page(SettingsCategory.CONNECTION).row(SettingsRowId.OPERATORS) as SettingsRow.Value).value)
    assertEquals(raw("SimpleX Chat, Flux"), SettingsRows.operatorsValue(listOf("SimpleX Chat", "Flux")))
    // Tor on this laptop: the proxy and whether it runs, behind "Change"
    val tor = button(SettingsCategory.CONNECTION, SettingsRowId.TOR)
    assertEquals(res(MRdesktopMain.strings.sg_set_tor_line, "127.0.0.1:9050", res(MRdesktopMain.strings.sg_set_running)), tor.sub)
    assertEquals(res(MRdesktopMain.strings.sg_set_not_used), SettingsRows.torLine(facts.copy(proxy = null)))
    // the updates row shows the installed build, without a status dot; the core its version
    val updates = page(SettingsCategory.ABOUT).row(SettingsRowId.UPDATES) as SettingsRow.Value
    assertEquals(raw("123456789"), updates.value)
    assertNull(updates.dot)
    assertEquals(raw("SimpleX Chat 7.1.4"), (page(SettingsCategory.ABOUT).row(SettingsRowId.CORE) as SettingsRow.Value).sub)
  }

  @Test
  fun buttonsCallTheirActionsAndTheDeletionsAskFirst() {
    for ((c, id) in listOf(
      SettingsCategory.DATA to SettingsRowId.DELETE_FILES, SettingsCategory.DATA to SettingsRowId.IMPORT, SettingsCategory.DATA to SettingsRowId.DELETE_ALL,
      SettingsCategory.CALCULATOR to SettingsRowId.CALC_CODE, SettingsCategory.CONNECTION to SettingsRowId.TEST, SettingsCategory.CONNECTION to SettingsRowId.SUPPORT,
      SettingsCategory.CONNECTION to SettingsRowId.TOR, SettingsCategory.CONNECTION to SettingsRowId.ALL_SERVERS, SettingsCategory.CONNECTION to SettingsRowId.NET_DETAILS,
      SettingsCategory.PROFILE to SettingsRowId.PICTURE, SettingsCategory.PROFILE to SettingsRowId.PROFILES, SettingsCategory.PROFILE to SettingsRowId.HIDE_PROFILE,
      SettingsCategory.PROFILE to SettingsRowId.ADDRESS_SHOW, SettingsCategory.ABOUT to SettingsRowId.HOW_TO, SettingsCategory.ABOUT to SettingsRowId.FORMATTING,
      SettingsCategory.ABOUT to SettingsRowId.SOURCE,
    )) button(c, id).act()
    assertEquals(
      listOf(
        "sheet=DELETE_FILES", "sheet=IMPORT", "sheet=DELETE_ALL", "code=CHANGE", "test", "support", "sheet=PROXY", "sheet=SERVERS", "netDetails",
        "picture", "profiles", "hide", "showAddress", "sheet=HOW_TO", "formatting", "source",
      ),
      actions.calls
    )
    assertTrue(button(SettingsCategory.DATA, SettingsRowId.DELETE_ALL).danger)
    store.values["developerTools"] = true
    button(SettingsCategory.ABOUT, SettingsRowId.CONSOLE).act()
    assertEquals("console", actions.calls.last())
    // the name is saved with upstream's profile update
    (page(SettingsCategory.PROFILE).row(SettingsRowId.NAME) as SettingsRow.Field).save("Ada K.")
    assertEquals("name=Ada K.", actions.calls.last())
    // while a test runs, the button waits
    assertFalse((page(SettingsCategory.CONNECTION, facts.copy(testing = true)).row(SettingsRowId.TEST) as SettingsRow.Button).enabled)
  }

  @Test
  fun theDashboardsShowTheRealFigures() {
    val profile = page(SettingsCategory.PROFILE).hero as SettingsHero.Plain
    assertEquals(HeroMark.AVATAR, profile.mark)
    assertEquals(raw("Ada"), profile.title)
    assertEquals(listOf("2", "3", "4"), profile.stats.map { (it.value as SText.Raw).text })
    assertEquals(
      res(MRdesktopMain.strings.sg_set_h_profile, res(MRdesktopMain.strings.sg_set_n_profiles, 2), res(MRdesktopMain.strings.sg_set_n_contacts, 3), res(MRdesktopMain.strings.sg_set_n_chats, 4)),
      profile.sub
    )
    val one = page(SettingsCategory.PROFILE, facts.copy(profiles = 1, contacts = 1, chats = 1)).hero as SettingsHero.Plain
    assertEquals(
      res(MRdesktopMain.strings.sg_set_h_profile, res(MRdesktopMain.strings.sg_set_n_profiles_one, 1), res(MRdesktopMain.strings.sg_set_n_contacts_one, 1), res(MRdesktopMain.strings.sg_set_n_chats_one, 1)),
      one.sub
    )
    // chats: disappearing and the features on of four
    val chats = page(SettingsCategory.CHATS, facts.copy(defaults = ContactDefaults(86400, reactions = true, voice = false, files = true, fullDelete = false))).hero as SettingsHero.Plain
    assertEquals(listOf(res(MRdesktopMain.strings.sg_set_d1), raw("2 / 4")), chats.stats.map { it.value })
    // connection: the route, the servers that answered the last test (gold when all did), the route's state, the network
    val conn = page(SettingsCategory.CONNECTION, facts.copy(lastTest = TestFact(raw("12:00"), 2, 2, false))).hero as SettingsHero.Route
    assertTrue(conn.viaTor)
    assertEquals(raw("2 / 2"), conn.stats[0].value)
    assertTrue(conn.stats[0].gold)
    assertEquals(res(MRdesktopMain.strings.sg_set_connected), conn.stats[1].value)
    assertEquals(raw("-"), (page(SettingsCategory.CONNECTION).hero as SettingsHero.Route).stats[0].value)
    // privacy: the protections on of all (link previews off, blur, relays, circuit, clean links, lock, lid, notification preview)
    assertEquals(4 to 8, SettingsRows.protections(prefs, facts))
    assertEquals(3 to 7, SettingsRows.protections(prefs, facts.copy(lidLock = false)))
    assertEquals(res(MRdesktopMain.strings.sg_set_h_privacy, 4, 8), (page(SettingsCategory.PRIVACY).hero as SettingsHero.Plain).title)
    // data: the storage on this laptop and the vault
    val data = page(SettingsCategory.DATA).hero as SettingsHero.Plain
    assertEquals(res(MRdesktopMain.strings.sg_set_h_data, SizeText(6_000)), data.title)
    assertEquals(SizeText(3_000).asText(), data.stats[0].value)
    // about: the version text of the repository standard and the base, "SimpleGo" only in the mark
    val about = page(SettingsCategory.ABOUT).hero as SettingsHero.Plain
    assertEquals(HeroMark.LOGO, about.mark)
    assertEquals(res(MRdesktopMain.strings.sg_version, "0.1.0 alpha", "123456789"), about.title)
    assertEquals(res(MRdesktopMain.strings.sg_set_based_on, "7.1.4"), about.sub)
  }

  @Test
  fun whatNewContactsGetIsTheProfilesPreferences() {
    val p = FullChatPreferences(
      timedMessages = TimedMessagesPreference(FeatureAllowed.NO, null),
      fullDelete = SimpleChatPreference(FeatureAllowed.NO),
      reactions = SimpleChatPreference(FeatureAllowed.YES),
      voice = SimpleChatPreference(FeatureAllowed.ALWAYS),
      files = SimpleChatPreference(FeatureAllowed.YES),
      calls = SimpleChatPreference(FeatureAllowed.NO),
      commands = emptyList(),
    )
    val d = ContactDefaultsOf.of(p)
    assertEquals(ContactDefaults(null, reactions = true, voice = true, files = true, fullDelete = false), d)
    val next = ContactDefaultsOf.apply(p, d.copy(ttl = 86400, voice = false, fullDelete = true))
    assertEquals(TimedMessagesPreference(FeatureAllowed.YES, 86400), next.timedMessages)
    assertEquals(FeatureAllowed.NO, next.voice.allow)
    assertEquals(FeatureAllowed.YES, next.fullDelete.allow)
    // what did not change stays as it was (ALWAYS too); the calls preference is not touched
    assertEquals(p.reactions, next.reactions)
    assertEquals(SimpleChatPreference(FeatureAllowed.ALWAYS), ContactDefaultsOf.apply(p, d).voice)
    assertEquals(p.calls, next.calls)
    assertEquals(TimedMessagesPreference(FeatureAllowed.NO, 86400), ContactDefaultsOf.apply(next, ContactDefaultsOf.of(next).copy(ttl = null)).timedMessages)
  }

  @Test
  fun theProxyFormAndTheTtlSheet() {
    assertEquals(9150, ProxyForm.proxy("127.0.0.1", "9150", perProfile = true, user = "", password = "")!!.port)
    assertEquals(NetworkProxyAuth.ISOLATE, ProxyForm.proxy("localhost", "9050", perProfile = true, user = "x", password = "y")!!.auth)
    val user = ProxyForm.proxy(" tor.local ", "9050", false, " ada ", "x")!!
    assertEquals(NetworkProxyAuth.USERNAME, user.auth)
    assertEquals("tor.local", user.host)
    assertEquals("ada", user.username)
    for ((h, p) in listOf("" to "9050", "a b" to "9050", "localhost" to "0", "localhost" to "70000", "localhost" to "")) assertNull(ProxyForm.proxy(h, p, true, "", ""), "$h:$p")
    // a shorter time deletes older messages at once: it asks; a longer one or never does not
    assertTrue(SettingsTtl.asks(ChatItemTTL.None, ChatItemTTL.Month))
    assertTrue(SettingsTtl.asks(ChatItemTTL.Year, ChatItemTTL.Day))
    assertFalse(SettingsTtl.asks(ChatItemTTL.Day, ChatItemTTL.Week))
    assertFalse(SettingsTtl.asks(ChatItemTTL.Week, ChatItemTTL.None))
  }

  @Test
  fun theLinksOfTheConversation() {
    val parts = listOf(
      FormattedText("see "),
      FormattedText("https://example.org/?utm_source=x", Format.Uri()),
      FormattedText(" and "),
      FormattedText("[docs](https://example.org/docs?fbclid=1)", Format.HyperLink("docs", "https://example.org/docs?fbclid=1")),
      FormattedText(" or "),
      FormattedText("simplex:/invitation#x", Format.SimplexLink(null, SimplexLinkType.invitation, "simplex:/invitation#x", emptyList())),
    )
    // only the web links are links of the bubble, at their places
    assertEquals(listOf(Triple(4, 37, "https://example.org/?utm_source=x"), Triple(42, 83, "https://example.org/docs?fbclid=1")), ConversationLinks.links(parts))
    // clean links: the tracking parts go, the shown text of a hyperlink stays
    val cleaned = ConversationLinks.clean(parts) { it.substringBefore('?') }
    assertEquals("see https://example.org/ and [docs](https://example.org/docs) or simplex:/invitation#x", cleaned)
    assertEquals("a https://x.org/?a=1", ConversationLinks.clean(listOf(FormattedText("a "), FormattedText("https://x.org/?a=1", Format.Uri()))) { null })
    // never, ask, open
    assertEquals(LinkClick.NOTHING, ConversationLinks.click(PrivacyChatListOpenLinksMode.NO))
    assertEquals(LinkClick.ASK, ConversationLinks.click(PrivacyChatListOpenLinksMode.ASK))
    assertEquals(LinkClick.OPEN, ConversationLinks.click(PrivacyChatListOpenLinksMode.YES))
  }

  @Test
  fun theCoreVersionNamesTheCommitOnlyWhenThereIsOne() {
    assertEquals("SimpleX Chat 7.1.4 · simplexmq 7.1.0 (2ace1b1)", CoreVersionText.of("7.1.4", "7.1.0", "2ace1b1f00"))
    assertEquals("SimpleX Chat 7.1.4 · simplexmq 7.1.0", CoreVersionText.of("7.1.4", "7.1.0", ""))
  }

  @Test
  fun theCalculatorCategory() {
    val on = facts.copy(disguise = true, codeSetOn = "25 Nov 2026", codeDigits = 6 to 6)
    val hero = page(SettingsCategory.CALCULATOR, on).hero as SettingsHero.Plain
    assertEquals(res(MRdesktopMain.strings.sg_set_h_calc), hero.title)
    assertEquals(res(MRdesktopMain.strings.sg_set_h_calc_sub, raw("25 Nov 2026"), res(MRdesktopMain.strings.sg_set_str_strong)), hero.sub)
    assertEquals(res(MRdesktopMain.strings.sg_set_digits, 6, 6), hero.stats[0].value)
    assertTrue(hero.stats[0].gold)
    assertEquals(res(MRdesktopMain.strings.sg_calc_title), hero.stats[1].value)
    val code = page(SettingsCategory.CALCULATOR, on).row(SettingsRowId.CALC_CODE) as SettingsRow.Button
    assertTrue(code.enabled)
    assertEquals(res(MRdesktopMain.strings.sg_set_code_sub, raw("25 Nov 2026"), res(MRdesktopMain.strings.sg_set_str_strong)), code.sub)
    assertEquals(res(MRdesktopMain.strings.sg_set_str_weak), SettingsRows.strengthText(2 to 6))
    assertEquals(res(MRdesktopMain.strings.sg_set_str_medium), SettingsRows.strengthText(4 to 6))
    // the switch opens the code's scene: off asks for the code, on sets one
    val disguise = page(SettingsCategory.CALCULATOR, on).row(SettingsRowId.DISGUISE) as SettingsRow.Toggle
    assertTrue(disguise.on)
    disguise.set(false)
    assertEquals("code=DISABLE", actions.calls.last())
    val off = facts.copy(disguise = false)
    (page(SettingsCategory.CALCULATOR, off).row(SettingsRowId.DISGUISE) as SettingsRow.Toggle).set(true)
    assertEquals("code=ENABLE", actions.calls.last())
    // off: no code, the window says SimpleGo, the code row waits
    assertFalse((page(SettingsCategory.CALCULATOR, off).row(SettingsRowId.CALC_CODE) as SettingsRow.Button).enabled)
    assertEquals(raw("SimpleGo"), (page(SettingsCategory.CALCULATOR, off).row(SettingsRowId.WINDOW_TITLE) as SettingsRow.Value).value)
    assertEquals(res(MRdesktopMain.strings.sg_set_start_calc), (page(SettingsCategory.CALCULATOR, off).hero as SettingsHero.Plain).title)
    assertEquals(res(MRdesktopMain.strings.sg_set_v_on), SettingsRows.sidebarValue(SettingsCategory.CALCULATOR, on))
    assertNull(SettingsRows.sidebarValue(SettingsCategory.CALCULATOR, off))
  }

  @Test
  fun theLockNeedsTheDisguise() {
    val off = facts.copy(disguise = false)
    assertTrue((page(SettingsCategory.PRIVACY, off).row(SettingsRowId.LOCK_AFTER) as SettingsRow.Choice).locked)
    assertFalse((page(SettingsCategory.PRIVACY, off).row(SettingsRowId.LOCK_LID) as SettingsRow.Toggle).enabled)
    assertEquals(res(MRdesktopMain.strings.sg_set_lock_needs_calc), (page(SettingsCategory.PRIVACY, off).row(SettingsRowId.LOCK_AFTER) as SettingsRow.Choice).sub)
    assertFalse((page(SettingsCategory.PRIVACY, facts).row(SettingsRowId.LOCK_AFTER) as SettingsRow.Choice).locked)
    // a stored choice stays while the disguise is off
    store.values["lockAfter"] = 5
    assertEquals(0, (page(SettingsCategory.PRIVACY, off).row(SettingsRowId.LOCK_AFTER) as SettingsRow.Choice).selected)
  }

  @Test
  fun theDeveloperToolsAreFixedOffInAReleaseBuild() {
    val release = facts.copy(devToolsSwitchable = false)
    store.values["developerTools"] = true
    val row = page(SettingsCategory.ABOUT, release).row(SettingsRowId.DEV_TOOLS)
    assertTrue(row is SettingsRow.Value && row.lock)
    assertEquals(res(MRdesktopMain.strings.sg_set_by_admin), (row as SettingsRow.Value).sub)
    assertFalse(SettingsRowId.CONSOLE in ids(SettingsCategory.ABOUT, release))
    // a test build: the switch
    assertTrue(page(SettingsCategory.ABOUT, facts).row(SettingsRowId.DEV_TOOLS) is SettingsRow.Toggle)
    // at the start: off in a release build; in a test build moved off once, then the user's choice
    val tools = SharedPreference({ store.values["developerTools"] as Boolean }, { store.values["developerTools"] = it })
    var moved = false
    chat.simplex.common.simplego.desktop.DesktopDeveloperTools.apply(false, tools, { moved }, { moved = true })
    assertFalse(tools.get())
    tools.set(true)
    chat.simplex.common.simplego.desktop.DesktopDeveloperTools.apply(true, tools, { moved }, { moved = true })
    assertFalse(tools.get())
    assertTrue(moved)
    tools.set(true)
    chat.simplex.common.simplego.desktop.DesktopDeveloperTools.apply(true, tools, { moved }, { moved = true })
    assertTrue(tools.get())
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
  fun theTitleStandsRightOfTheChatsButton() {
    // the file: the button, 16, then the title (also the German "Einstellungen" beside "Gespräche")
    assertEquals(16f, SettingsLayout.TITLE_GAP)
  }

  @Test
  fun theSidebarFitsWithoutScrolling() {
    // rows of 48, 2 apart, from 76: seven categories end at 424, eight (with the calculator of B16) at 474
    assertEquals(424f, SettingsLayout.categoriesBottom(7))
    assertEquals(474f, SettingsLayout.categoriesBottom(SettingsLayout.CATEGORIES_WITH_CALCULATOR))
    // the footer (wordmark, version, DE / EN) at 500 in 800 as the file, and at 720; lower in a higher window
    assertEquals(500f, SettingsLayout.footerTop(800f))
    assertEquals(500f, SettingsLayout.footerTop(720f))
    assertEquals(780f, SettingsLayout.footerTop(1080f))
    // everything fits 1280 x 720 without scrolling, the dock included: 500 + 102 + 100 = 702
    assertEquals(702f, SettingsLayout.minHeight())
    assertTrue(SettingsLayout.fits(720f))
    assertTrue(SettingsLayout.fits(800f))
    for (h in listOf(720f, 800f, 1080f)) {
      assertTrue(SettingsLayout.categoriesBottom(SettingsLayout.CATEGORIES_WITH_CALCULATOR) <= SettingsLayout.footerTop(h), "height $h")
      assertTrue(SettingsLayout.footerTop(h) + SettingsLayout.FOOTER_HEIGHT <= h - MainLayout.DOCK_HEIGHT, "height $h")
    }
  }

  @Test
  fun theCategoryIsProtectionModeAndUsesTheSetupsCodePages() {
    // the label names the function; the calculator itself stays a calculator
    val label = SettingsRows.label(SettingsCategory.CALCULATOR)
    assertEquals("Protection mode", label.localized(java.util.Locale.ENGLISH))
    assertEquals("Schutzmodus", label.localized(java.util.Locale.GERMAN))
    assertEquals("PROTECTION MODE", MRdesktopMain.strings.sg_set_k_disguise.localized(java.util.Locale.ENGLISH))
    assertEquals("Calculator", MRdesktopMain.strings.sg_calc_title.localized(java.util.Locale.ENGLISH))
    // "Change code": one step more before the setup's two ("Step 1 of 3"); switching on: the setup's two; off: the current code
    assertEquals(listOf(CodeStep.CURRENT, CodeStep.NEW, CodeStep.CONFIRM), codeSteps(CodeSceneMode.CHANGE))
    assertEquals(listOf(CodeStep.NEW, CodeStep.CONFIRM), codeSteps(CodeSceneMode.ENABLE))
    assertEquals(listOf(CodeStep.CURRENT), codeSteps(CodeSceneMode.DISABLE))
  }

  @Test
  fun sourceCodeIsSimpleGosPublicRepository() {
    assertEquals("https://github.com/IT-and-MORE-Systems/simplego-messenger", SOURCE_URL)
  }
}
