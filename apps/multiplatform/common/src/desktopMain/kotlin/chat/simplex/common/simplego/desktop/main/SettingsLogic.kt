package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.model.ChatItemTTL
import chat.simplex.common.model.CloseBehavior
import chat.simplex.common.model.HostMode
import chat.simplex.common.model.NotificationPreviewMode
import chat.simplex.common.model.PrivacyChatListOpenLinksMode
import chat.simplex.common.model.SMPProxyFallback
import chat.simplex.common.model.SMPProxyMode
import chat.simplex.common.model.SharedPreference
import chat.simplex.common.model.TransportSessionMode
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import kotlin.math.abs

/**
 * SimpleGo: the desktop settings (Briefing Desktop 15, settings-desktop-v3.dc.html). Not upstream's
 * settings screen: the sidebar shows the categories, the pane a dashboard and every setting of the
 * chosen one in two columns of cards. This file is the model: which dashboard, cards and rows each
 * category has and what each row reads and writes. The eighth category, the calculator, came with
 * Briefing Desktop 17.
 */
enum class SettingsCategory { PROFILE, CHATS, CONNECTION, PRIVACY, CALCULATOR, APPEARANCE, DATA, ABOUT }

/** What the code's scene beside the settings list does: change the code, switch the disguise on, or off. */
enum class CodeSceneMode { CHANGE, ENABLE, DISABLE }

/** The category shown when the settings open: the last one of this run of the app, Profile at first. */
object SettingsSession {
  var category: SettingsCategory = SettingsCategory.PROFILE
}

/** The sizes of the settings (in dp). */
object SettingsLayout {
  const val BACK_TOP = 16f
  const val BACK_HEIGHT = 40f
  const val CATEGORIES_TOP = 76f
  const val CATEGORY_HEIGHT = 48f
  const val CATEGORY_GAP = 2f
  /** The sidebar's eight categories, the calculator's included. */
  const val CATEGORIES_WITH_CALCULATOR = 8
  /** The wordmark (28), the version line (16), the DE / EN switch (10 + 36), 6 apart. */
  const val FOOTER_HEIGHT = 102f
  /** The footer starts 26 below the eighth category (800 high: at 500, as the file). */
  const val FOOTER_GAP = 26f
  /** At least 200 above the dock (the file: 500 in a window of 800). */
  const val FOOTER_FROM_DOCK = 200f
  const val PANE_TOP = 16f
  const val PANE_BOTTOM = 32f
  const val HERO_GAP = 20f
  const val COLUMN_GAP = 24f
  const val CARD_GAP = 20f
  const val SHEET_WIDTH = 440f
  /** A category change slides the content in from 24 dp right, 420 ms. */
  const val SLIDE = 24f
  const val SLIDE_MS = 420

  /** The title keeps 16 from the "Chats" button and 20 from the sidebar's edge. */
  const val TITLE_GAP = 16f
  const val TITLE_EDGE = 20f

  /** The title's left edge in a sidebar [width] wide: centred, or right of the button that ends at [backRight] (all in px). */
  fun titleLeft(width: Int, titleWidth: Int, backRight: Int, gap: Int): Int = maxOf((width - titleWidth) / 2, backRight + gap)

  fun categoriesBottom(count: Int): Float = CATEGORIES_TOP + count * CATEGORY_HEIGHT + (count - 1) * CATEGORY_GAP

  /** The footer's top in a window [height] high: 26 below the eighth category, or lower in a higher window. */
  fun footerTop(height: Float): Float =
    maxOf(categoriesBottom(CATEGORIES_WITH_CALCULATOR) + FOOTER_GAP, height - MainLayout.DOCK_HEIGHT - FOOTER_FROM_DOCK)

  /** The lowest window in which the sidebar shows everything without scrolling, the calculator's category included. */
  fun minHeight(): Float = footerTop(0f) + FOOTER_HEIGHT + MainLayout.DOCK_HEIGHT

  fun fits(height: Float): Boolean = height >= minHeight()
}

/** A text of a row: a resource with its arguments (which may be texts themselves), or a value as it is. */
sealed class SText {
  data class Res(val res: StringResource, val args: List<Any> = emptyList()) : SText()
  data class Raw(val text: String) : SText()
}

internal fun res(r: StringResource, vararg args: Any): SText = SText.Res(r, args.toList())
internal fun raw(s: String): SText = SText.Raw(s)

enum class SettingsRowId {
  NAME, PICTURE, PROFILES, HIDE_PROFILE, INCOGNITO, ADDRESS, ADDRESS_AUTO, ADDRESS_SHOW,
  DISAPPEAR, REACTIONS, VOICE, FILES, DELETE_EVERYONE, MSG_STATUS, CLEAN_LINKS, OPEN_LINKS,
  NET_MODE, TOR, ONION, CIRCUIT, PRIVATE_ROUTING, FALLBACK, SERVER, OPERATORS, ALL_SERVERS, TEST, TIMEOUTS, KEEP_ALIVE, NET_DETAILS, SUPPORT,
  LOCK_AFTER, LOCK_LID, LOCK_GO, NOTIFY, NOTIFY_PREVIEW, LINK_PREVIEWS, RECEIPTS, BLUR, ASK_RELAYS, AUTO_IMAGES, DRAFTS, LAST_MESSAGES,
  LANGUAGE, TEXT_SIZE, ZOOM, CORNERS, COLOURS, REACTION_FX, VAULT_FX, TRAY, PREVIEW,
  EXPORT, IMPORT, STORAGE, DELETE_FILES, DB_ENCRYPTION, PASSPHRASE, TTL, RUNNING, ENCRYPT_FILES, DELETE_ALL,
  HOW_TO, FORMATTING, HELP_SUPPORT, ACTIVATED, UPDATES, CORE, SOURCE, DEV_TOOLS, CONSOLE, DB_UPGRADES,
  DISGUISE, CALC_CODE, WINDOW_TITLE, CALC_LOCK, WRONG_CODE, CALC_PREVIEW, CALC_STEP,
}

/** The gold dot of a status value, or the warning dot. */
enum class StatusDot { GOLD, WARNING }

sealed class SettingsRow {
  abstract val id: SettingsRowId

  class Toggle(override val id: SettingsRowId, val label: SText, val sub: SText?, val on: Boolean, val enabled: Boolean = true, private val write: (Boolean) -> Unit) : SettingsRow() {
    fun set(value: Boolean) {
      if (enabled && value != on) write(value)
    }
  }

  /** A choice pill; a [locked] choice is set by SimpleGo or the administrator and cannot be changed. */
  class Choice(
    override val id: SettingsRowId, val label: SText, val sub: SText?, val options: List<SText>, val selected: Int,
    val locked: Boolean, private val choose: (Int) -> Unit,
  ) : SettingsRow() {
    /** Whether [index] was taken. */
    fun pick(index: Int): Boolean {
      if (locked || index == selected || index !in options.indices) return false
      choose(index)
      return true
    }
  }

  class Value(
    override val id: SettingsRowId, val label: SText, val sub: SText?, val value: SText?,
    val dot: StatusDot? = null, val lock: Boolean = false, val muted: Boolean = false,
  ) : SettingsRow()

  class Button(override val id: SettingsRowId, val label: SText, val sub: SText?, val button: SText, val danger: Boolean, val enabled: Boolean, val act: () -> Unit) : SettingsRow()

  /** A text field with its label: the profile's name, saved on Enter or when the field loses the focus. */
  class Field(override val id: SettingsRowId, val label: SText, val sub: SText?, val value: String, val enabled: Boolean, val save: (String) -> Unit) : SettingsRow()

  class Storage(val messages: Long, val files: Long, val vault: Long) : SettingsRow() {
    override val id = SettingsRowId.STORAGE
    val total: Long get() = messages + files + vault
  }

  class Preview(val scale: Float) : SettingsRow() {
    override val id = SettingsRowId.PREVIEW
  }

  /** "What others see when SimpleGo starts": the small calculator of the design file. */
  object CalcPreview : SettingsRow() {
    override val id = SettingsRowId.CALC_PREVIEW
  }

  /** A numbered step of "How it works". */
  class Step(val n: Int, val label: SText, val sub: SText) : SettingsRow() {
    override val id = SettingsRowId.CALC_STEP
  }
}

class SettingsCard(val label: SText, val rows: List<SettingsRow>, val note: SText? = null, val noteDot: StatusDot = StatusDot.GOLD)

/** A figure of a dashboard: its value over its label; [gold] for a value that should stand out. */
data class HeroStat(val value: SText, val label: SText, val gold: Boolean = false)

/** What a dashboard shows on its left: the profile's avatar, the SimpleGo mark, or the category's symbol. */
enum class HeroMark { AVATAR, LOGO, ICON }

/** The dashboard across the pane on top of a category (settings-desktop-v3.dc.html). */
sealed class SettingsHero {
  abstract val stats: List<HeroStat>

  data class Plain(val mark: HeroMark, val title: SText, val sub: SText?, override val stats: List<HeroStat>) : SettingsHero()

  /** Connection: the route instead of a symbol and a statement. */
  data class Route(val viaTor: Boolean, override val stats: List<HeroStat>) : SettingsHero()
}

class SettingsPageModel(val hero: SettingsHero, val left: List<SettingsCard>, val right: List<SettingsCard>) {
  val rows: List<SettingsRow> get() = (left + right).flatMap { it.rows }
  fun row(id: SettingsRowId): SettingsRow? = rows.firstOrNull { it.id == id }
}

/** The settings of the app the rows read and write: the app's preferences, or plain values in the tests. */
class SettingsPrefs(
  val lockAfter: SharedPreference<Int>,
  val lockOnLid: SharedPreference<Boolean>,
  val notificationsShown: SharedPreference<Boolean>,
  val notificationPreview: SharedPreference<String?>,
  val linkPreviews: SharedPreference<Boolean>,
  val blurRadius: SharedPreference<Int>,
  val acceptImages: SharedPreference<Boolean>,
  val saveDraft: SharedPreference<Boolean>,
  val showChatPreviews: SharedPreference<Boolean>,
  val language: SharedPreference<String?>,
  val fontScale: SharedPreference<Float>,
  val reactionEffects: SharedPreference<Boolean>,
  val vaultAnimation: SharedPreference<Boolean>,
  val sessionMode: SharedPreference<TransportSessionMode>,
  val incognito: SharedPreference<Boolean>,
  val showMessageStatus: SharedPreference<Boolean>,
  val sanitizeLinks: SharedPreference<Boolean>,
  val openLinks: SharedPreference<PrivacyChatListOpenLinksMode>,
  val keepAlive: SharedPreference<Boolean>,
  val askRelays: SharedPreference<Boolean>,
  val densityScale: SharedPreference<Float>,
  val cornerRadius: SharedPreference<Float>,
  val closeBehavior: SharedPreference<CloseBehavior>,
  val developerTools: SharedPreference<Boolean>,
  val confirmDBUpgrades: SharedPreference<Boolean>,
)

enum class RouteState { CONNECTED, CONNECTING, NOT_CONNECTED, UNKNOWN }
enum class TorState { CHECKING, RUNNING, NOT_RUNNING, NOT_USED }
enum class ServerKind { MESSAGES, FILES }

/** One server of the profile: its host masked, and the result of the last test (null: not tested). */
data class ServerFact(val kind: ServerKind, val masked: String, val ok: Boolean?)

/** The last connection test: when ([at], a text), how many of the servers answered, whether Tor answered. */
data class TestFact(val at: SText, val total: Int, val reachable: Int, val torDown: Boolean)

/**
 * What a new contact gets (upstream's preferences of the profile): disappearing messages after [ttl]
 * seconds (null: never), reactions, voice messages, files and photos, deleting for everyone.
 */
data class ContactDefaults(val ttl: Int?, val reactions: Boolean, val voice: Boolean, val files: Boolean, val fullDelete: Boolean) {
  val featuresOn: Int get() = listOf(reactions, voice, files, fullDelete).count { it }
}

/** What the rows show that is not a setting of the app; read by the settings when they open. */
data class SettingsFacts(
  val name: String = "",
  val image: String? = null,
  /** The profiles the user sees (not hidden ones), the contacts and the chats of the sidebar. */
  val profiles: Int = 1,
  val contacts: Int = 0,
  val chats: Int = 0,
  /** Whether this profile can be hidden: it is not hidden yet and another profile stays visible. */
  val canHide: Boolean = false,
  val address: Boolean = false,
  val autoAccept: Boolean = false,
  val defaults: ContactDefaults = ContactDefaults(null, reactions = true, voice = true, files = true, fullDelete = false),
  val networkMode: NetworkMode? = null,
  val viaTor: Boolean = true,
  val route: RouteState = RouteState.UNKNOWN,
  val proxy: String? = null,
  val tor: TorState = TorState.CHECKING,
  val hostMode: HostMode = HostMode.default,
  val onionRequired: Boolean = true,
  val servers: List<ServerFact> = emptyList(),
  val privateRouting: SMPProxyMode = SMPProxyMode.default,
  val fallback: SMPProxyFallback = SMPProxyFallback.default,
  /** The server operators that are on (upstream's presets); empty: only the own servers. Null: not read. */
  val operators: List<String>? = null,
  /** Upstream's connect timeout for interactive use, in microseconds. */
  val connectTimeout: Long = 0,
  val lastTest: TestFact? = null,
  val testing: Boolean = false,
  val receipts: Boolean = true,
  /** Whether the lid and the screen lock can be followed over D-Bus on this laptop. */
  val lidLock: Boolean = false,
  /** Whether the desktop offers a tray icon, so that SimpleGo can keep running when its window is closed. */
  val tray: Boolean = false,
  val storageMessages: Long = 0,
  val storageFiles: Long = 0,
  val storageVault: Long = 0,
  val filesEncrypted: Boolean = true,
  val keyStored: Boolean = true,
  /** Upstream refuses the export while the database has the random passphrase of the first start. */
  val exportAllowed: Boolean = false,
  val ttl: ChatItemTTL = ChatItemTTL.None,
  val version: String = "",
  val build: String = "",
  val upstreamVersion: String = "",
  /** The chat core's version and its simplexmq commit, as upstream's version info reads them. */
  val coreVersion: String? = null,
  val activated: SText? = null,
  /** The support contact's name; null without a support contact. */
  val support: String? = null,
  val running: Boolean = true,
  /** The calculator disguise is on (a code wrap exists). */
  val disguise: Boolean = true,
  /** When the code was set, as shown ("25 Nov 2026"), and the digits of its two numbers; null without a code. */
  val codeSetOn: String? = null,
  val codeDigits: Pair<Int, Int>? = null,
  /** Whether the developer tools can be switched: only in a test build until the admin tool can fix them. */
  val devToolsSwitchable: Boolean = true,
)

/** The confirmation sheets and the sheets with a form of the settings. */
enum class SettingsSheet { DELETE_FILES, IMPORT, DELETE_ALL, RESTART, DELETE_ADDRESS, TTL, STOP_CHAT, PROXY, SERVERS, HOW_TO }

/** What the rows do beyond writing a preference. */
interface SettingsActions {
  fun setReceipts(on: Boolean)
  /** The network preferences changed: upstream's network configuration is sent to the core. */
  fun applyNetwork()
  /** The app's language is now [code]: the locale follows, the window shows it at once. */
  fun applyLanguage(code: String)
  fun choosePicture()
  fun runTest()
  fun openSupport()
  fun confirm(sheet: SettingsSheet)
  fun export()
  fun showSource()
  fun saveName(name: String) {}
  fun openProfiles() {}
  fun hideProfile() {}
  fun createAddress() {}
  fun setAutoAccept(on: Boolean) {}
  fun showAddress() {}
  fun saveDefaults(d: ContactDefaults) {}
  fun setTimeouts(index: Int) {}
  fun openNetworkDetails() {}
  /** A shorter time asks first (upstream deletes the older messages at once). */
  fun setTtl(ttl: ChatItemTTL) {}
  fun startChat() {}
  fun openFormatting() {}
  fun openConsole() {}
  /** The code's scene beside the settings list (Calculator). */
  fun openCode(mode: CodeSceneMode) {}
}

object SettingsRows {
  /** Lock after inactivity, minutes; 0 is never. */
  val LOCK_MINUTES = listOf(5, 15, 60, 0)
  /**
   * Never, until the real calculator (B16): the lock shows today's placeholder calculator of B11
   * (Briefing Desktop 15, section 5b). It was 15 minutes up to B14.
   */
  const val LOCK_DEFAULT = 0
  /** Upstream's font scale for Small, Normal and Large. */
  val TEXT_SCALES = listOf(0.9f, 1f, 1.15f)
  /** Upstream's zoom of the desktop window (density) for Compact, Normal and Large. */
  val ZOOM_SCALES = listOf(0.9f, 1f, 1.25f)
  /** Upstream's corner radius of profile pictures, in percent: round, rounded (upstream's default), square. */
  val CORNERS = listOf(50f, 22.5f, 0f)
  /** Upstream's "soft" blur, the blur of "Blur photos". */
  const val BLUR_RADIUS = 12
  val PREVIEW_MODES = listOf(NotificationPreviewMode.MESSAGE, NotificationPreviewMode.CONTACT, NotificationPreviewMode.HIDDEN)
  val LANGUAGES = listOf("en", "de")
  /** Disappearing messages for new contacts: never, 1 day, 1 week, 1 month (seconds). */
  val DISAPPEAR = listOf<Int?>(null, 86400, 7 * 86400, 30 * 86400)
  /** Delete messages after: never, 1 day, 1 week, 1 month, 1 year (upstream's chat item TTL). */
  val TTLS = listOf(ChatItemTTL.None, ChatItemTTL.Day, ChatItemTTL.Week, ChatItemTTL.Month, ChatItemTTL.Year)
  val OPEN_LINKS = listOf(PrivacyChatListOpenLinksMode.NO, PrivacyChatListOpenLinksMode.ASK, PrivacyChatListOpenLinksMode.YES)

  /**
   * The waiting times (upstream's network timeouts) for Short, Normal and Long: upstream's defaults
   * without a proxy, its defaults with a proxy, and twice those; in microseconds: connect
   * (background, interactive), transport (background, interactive), per KB.
   */
  val TIMEOUTS: List<List<Long>> = listOf(
    listOf(45_000_000, 15_000_000, 30_000_000, 10_000_000, 10_000),
    listOf(60_000_000, 30_000_000, 40_000_000, 20_000_000, 15_000),
    listOf(120_000_000, 60_000_000, 80_000_000, 40_000_000, 30_000),
  )

  fun languageIndex(code: String?): Int = if (code?.startsWith("de") == true) 1 else 0

  private fun nearest(values: List<Float>, v: Float): Int = values.indices.minByOrNull { abs(values[it] - v) } ?: 1

  fun textIndex(scale: Float): Int = nearest(TEXT_SCALES, scale)
  fun zoomIndex(scale: Float): Int = nearest(ZOOM_SCALES, scale)
  fun cornerIndex(radius: Float): Int = nearest(CORNERS, radius)

  /** The waiting time nearest to upstream's interactive connect timeout. */
  fun timeoutIndex(connectInteractive: Long): Int = TIMEOUTS.indices.minByOrNull { abs(TIMEOUTS[it][1] - connectInteractive) } ?: 1

  fun lockIndex(minutes: Int): Int = LOCK_MINUTES.indexOf(minutes).takeIf { it >= 0 } ?: LOCK_MINUTES.indexOf(LOCK_DEFAULT)

  fun previewIndex(mode: String?): Int = PREVIEW_MODES.indexOfFirst { it.name == mode }.takeIf { it >= 0 } ?: 0

  /** The disappearing time nearest to the profile's (any other time upstream allows: the nearest of ours). */
  fun disappearIndex(ttl: Int?): Int = if (ttl == null) 0 else (1 until DISAPPEAR.size).minByOrNull { abs(DISAPPEAR[it]!! - ttl) } ?: 0

  fun ttlIndex(ttl: ChatItemTTL): Int = TTLS.indexOfFirst { it.seconds == ttl.seconds }.takeIf { it >= 0 }
    ?: if (ttl.seconds == 0L) 0 else TTLS.indices.drop(1).minByOrNull { abs(TTLS[it].seconds - ttl.seconds) } ?: 0

  fun netIndex(mode: NetworkMode?): Int = when (mode) {
    NetworkMode.TOR_REQUIRED, null -> 0
    NetworkMode.TOR_OPTIONAL -> 1
    NetworkMode.DIRECT -> 2
  }

  /** The value beside a category in the sidebar: the profile's name, the network, "Dark". */
  fun sidebarValue(c: SettingsCategory, f: SettingsFacts): SText? = when (c) {
    SettingsCategory.PROFILE -> f.name.takeIf { it.isNotBlank() }?.let(::raw)
    SettingsCategory.CONNECTION -> if (f.networkMode == null) null else res(if (f.viaTor) MRdesktopMain.strings.sg_set_v_tor else MRdesktopMain.strings.sg_set_v_direct)
    SettingsCategory.APPEARANCE -> res(MRdesktopMain.strings.sg_set_v_dark)
    SettingsCategory.CALCULATOR -> if (f.disguise) res(MRdesktopMain.strings.sg_set_v_on) else null
    else -> null
  }

  fun label(c: SettingsCategory): StringResource = when (c) {
    SettingsCategory.PROFILE -> MRdesktopMain.strings.sg_set_c_profile
    SettingsCategory.CHATS -> MRdesktopMain.strings.sg_set_c_chats
    SettingsCategory.CONNECTION -> MRdesktopMain.strings.sg_set_c_connection
    SettingsCategory.PRIVACY -> MRdesktopMain.strings.sg_set_c_privacy
    SettingsCategory.CALCULATOR -> MRdesktopMain.strings.sg_set_c_calc
    SettingsCategory.APPEARANCE -> MRdesktopMain.strings.sg_set_c_appearance
    SettingsCategory.DATA -> MRdesktopMain.strings.sg_set_c_data
    SettingsCategory.ABOUT -> MRdesktopMain.strings.sg_set_c_about
  }

  fun page(c: SettingsCategory, p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel = when (c) {
    SettingsCategory.PROFILE -> profile(p, f, a)
    SettingsCategory.CHATS -> chats(p, f, a)
    SettingsCategory.CONNECTION -> connection(p, f, a)
    SettingsCategory.PRIVACY -> privacy(p, f, a)
    SettingsCategory.CALCULATOR -> calculator(f, a)
    SettingsCategory.APPEARANCE -> appearance(p, f, a)
    SettingsCategory.DATA -> data(f, a)
    SettingsCategory.ABOUT -> about(p, f, a)
  }

  private val S = MRdesktopMain.strings

  private fun count(n: Int, one: StringResource, many: StringResource): SText = if (n == 1) res(one, n) else res(many, n)

  private fun toggle(id: SettingsRowId, label: StringResource, sub: StringResource?, pref: SharedPreference<Boolean>, after: () -> Unit = {}) =
    SettingsRow.Toggle(id, res(label), sub?.let { res(it) }, pref.get()) {
      pref.set(it)
      after()
    }

  // Profile

  private fun profile(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions) = SettingsPageModel(
    hero = SettingsHero.Plain(
      HeroMark.AVATAR, raw(f.name.ifBlank { "?" }),
      res(S.sg_set_h_profile, count(f.profiles, S.sg_set_n_profiles_one, S.sg_set_n_profiles), count(f.contacts, S.sg_set_n_contacts_one, S.sg_set_n_contacts), count(f.chats, S.sg_set_n_chats_one, S.sg_set_n_chats)),
      listOf(HeroStat(raw(f.profiles.toString()), res(S.sg_set_profiles)), HeroStat(raw(f.contacts.toString()), res(S.sg_set_contacts)), HeroStat(raw(f.chats.toString()), res(S.sg_set_chats)))
    ),
    left = listOf(
      SettingsCard(res(S.sg_set_k_you), listOf(
        SettingsRow.Field(SettingsRowId.NAME, res(S.sg_set_name), res(S.sg_set_name_sub), f.name, enabled = f.running) { a.saveName(it) },
        SettingsRow.Button(SettingsRowId.PICTURE, res(S.sg_set_picture), res(S.sg_set_picture_sub), res(S.sg_set_choose), danger = false, enabled = f.running) { a.choosePicture() },
      )),
      SettingsCard(res(S.sg_set_k_profiles), listOf(
        SettingsRow.Button(SettingsRowId.PROFILES, res(S.sg_set_profiles), count(f.profiles, S.sg_set_profiles_sub_one, S.sg_set_profiles_sub), res(S.sg_set_manage), danger = false, enabled = f.running) { a.openProfiles() },
        SettingsRow.Button(
          SettingsRowId.HIDE_PROFILE, res(S.sg_set_hide), res(if (f.canHide) S.sg_set_hide_sub else S.sg_set_hide_sub_only), res(S.sg_set_hide_btn),
          danger = false, enabled = f.running && f.canHide
        ) { a.hideProfile() },
        toggle(SettingsRowId.INCOGNITO, S.sg_set_incognito, S.sg_set_incognito_sub, p.incognito),
      )),
    ),
    right = listOf(
      SettingsCard(res(S.sg_set_k_address), buildList {
        add(SettingsRow.Toggle(SettingsRowId.ADDRESS, res(S.sg_set_address), res(S.sg_set_address_sub), f.address, enabled = f.running) { on ->
          if (on) a.createAddress() else a.confirm(SettingsSheet.DELETE_ADDRESS)
        })
        // the address' own settings, only while there is one
        if (f.address) {
          add(SettingsRow.Toggle(SettingsRowId.ADDRESS_AUTO, res(S.sg_set_auto_accept), res(S.sg_set_auto_accept_sub), f.autoAccept, enabled = f.running) { a.setAutoAccept(it) })
          add(SettingsRow.Button(SettingsRowId.ADDRESS_SHOW, res(S.sg_set_address_show), res(S.sg_set_address_show_sub), res(S.sg_set_show), danger = false, enabled = f.running) { a.showAddress() })
        }
      }),
    ),
  )

  // Chats and calls

  private fun chats(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val d = f.defaults
    val disappear = listOf(res(S.sg_set_never), res(S.sg_set_d1), res(S.sg_set_d7), res(S.sg_set_d30))
    fun pref(id: SettingsRowId, label: StringResource, sub: StringResource?, on: Boolean, copy: (Boolean) -> ContactDefaults) =
      SettingsRow.Toggle(id, res(label), sub?.let { res(it) }, on, enabled = f.running) { a.saveDefaults(copy(it)) }
    return SettingsPageModel(
      hero = SettingsHero.Plain(
        HeroMark.ICON, res(S.sg_set_c_chats), res(S.sg_set_h_chats),
        listOf(HeroStat(disappear[disappearIndex(d.ttl)], res(S.sg_set_hs_disappear)), HeroStat(raw("${d.featuresOn} / 4"), res(S.sg_set_hs_features)))
      ),
      left = listOf(
        SettingsCard(res(S.sg_set_k_new_contacts), listOf(
          SettingsRow.Choice(SettingsRowId.DISAPPEAR, res(S.sg_set_disappear), res(S.sg_set_disappear_sub), disappear, disappearIndex(d.ttl), locked = !f.running) {
            a.saveDefaults(d.copy(ttl = DISAPPEAR[it]))
          },
          pref(SettingsRowId.REACTIONS, S.sg_set_reactions, null, d.reactions) { d.copy(reactions = it) },
          pref(SettingsRowId.VOICE, S.sg_set_voice, null, d.voice) { d.copy(voice = it) },
          pref(SettingsRowId.FILES, S.sg_set_files_photos, null, d.files) { d.copy(files = it) },
          pref(SettingsRowId.DELETE_EVERYONE, S.sg_set_delete_everyone, S.sg_set_delete_everyone_sub, d.fullDelete) { d.copy(fullDelete = it) },
        )),
      ),
      right = listOf(
        SettingsCard(res(S.sg_set_k_messages), listOf(
          toggle(SettingsRowId.MSG_STATUS, S.sg_set_msg_status, S.sg_set_msg_status_sub, p.showMessageStatus),
          toggle(SettingsRowId.CLEAN_LINKS, S.sg_set_clean_links, S.sg_set_clean_links_sub, p.sanitizeLinks),
          SettingsRow.Choice(
            SettingsRowId.OPEN_LINKS, res(S.sg_set_open_links), res(S.sg_set_open_links_sub),
            listOf(res(S.sg_set_never), res(S.sg_set_ask), res(S.sg_set_open)), OPEN_LINKS.indexOf(p.openLinks.get()).coerceAtLeast(0), locked = false
          ) { p.openLinks.set(OPEN_LINKS[it]) },
        )),
      ),
    )
  }

  // Connection

  private fun routeNote(r: RouteState): Pair<SText?, StatusDot> = when (r) {
    RouteState.CONNECTED -> res(S.sg_set_connected) to StatusDot.GOLD
    RouteState.CONNECTING -> res(S.sg_set_connecting) to StatusDot.GOLD
    RouteState.NOT_CONNECTED -> res(S.sg_set_not_connected) to StatusDot.WARNING
    RouteState.UNKNOWN -> null to StatusDot.GOLD
  }

  private fun torValue(t: TorState): SText = when (t) {
    TorState.CHECKING -> res(S.sg_set_checking)
    TorState.RUNNING -> res(S.sg_set_running)
    TorState.NOT_RUNNING -> res(S.sg_set_not_running)
    TorState.NOT_USED -> res(S.sg_set_not_used)
  }

  fun onionValue(mode: HostMode, required: Boolean): SText = when {
    mode == HostMode.Public -> res(S.sg_set_off)
    required -> res(S.sg_set_required)
    else -> res(S.sg_set_preferred)
  }

  fun routingValue(m: SMPProxyMode): SText = res(
    when (m) {
      SMPProxyMode.Always -> S.sg_set_pr_always
      SMPProxyMode.Unknown -> S.sg_set_pr_unknown
      SMPProxyMode.Unprotected -> S.sg_set_pr_unprotected
      SMPProxyMode.Never -> S.sg_set_pr_never
    }
  )

  fun fallbackValue(m: SMPProxyFallback): SText = res(
    when (m) {
      SMPProxyFallback.Allow -> S.sg_set_fb_allow
      SMPProxyFallback.AllowProtected -> S.sg_set_fb_protected
      SMPProxyFallback.Prohibit -> S.sg_set_fb_never
    }
  )

  fun operatorsValue(ops: List<String>?): SText? = when {
    ops == null -> null
    ops.isEmpty() -> res(S.sg_set_operators_own)
    else -> raw(ops.joinToString(", "))
  }

  fun testLine(t: TestFact?, testing: Boolean): SText = when {
    testing -> res(S.sg_set_testing)
    t == null -> res(S.sg_set_test_never)
    t.torDown -> res(S.sg_set_test_line_tor, t.at)
    t.reachable == t.total -> res(S.sg_set_test_line_ok, t.at)
    else -> res(S.sg_set_test_line_some, t.at, t.reachable, t.total)
  }

  /** The sub line of "Tor on this laptop": the proxy and whether it runs; without a proxy, "Not used". */
  fun torLine(f: SettingsFacts): SText = if (f.proxy == null) torValue(TorState.NOT_USED) else res(S.sg_set_tor_line, f.proxy, torValue(f.tor))

  private fun connection(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val (note, noteDot) = routeNote(f.route)
    val servers = f.servers.map { s ->
      val (v, dot) = when (s.ok) {
        true -> res(S.sg_set_online) to StatusDot.GOLD
        false -> res(S.sg_set_offline) to StatusDot.WARNING
        null -> res(S.sg_set_untested) to null
      }
      SettingsRow.Value(SettingsRowId.SERVER, res(if (s.kind == ServerKind.MESSAGES) S.sg_set_messages else S.sg_set_files), raw(s.masked), v, dot = dot)
    }
    val circuit = p.sessionMode.get() == TransportSessionMode.Entity
    val online = f.lastTest?.takeIf { !f.testing }
    return SettingsPageModel(
      hero = SettingsHero.Route(
        f.viaTor,
        listOf(
          HeroStat(online?.let { raw("${it.reachable} / ${it.total}") } ?: raw("-"), res(S.sg_set_hs_servers), gold = online != null && online.reachable == online.total && online.total > 0),
          HeroStat(note ?: res(S.sg_set_unknown), res(S.sg_set_hs_route)),
          HeroStat(res(if (f.viaTor) S.sg_set_v_tor else S.sg_set_v_direct), res(S.sg_set_hs_network)),
        )
      ),
      left = listOf(
        SettingsCard(res(S.sg_set_k_net), listOf(
          SettingsRow.Choice(
            SettingsRowId.NET_MODE, res(S.sg_set_net_mode), res(S.sg_set_net_sub),
            listOf(res(S.sg_set_only_tor), res(S.sg_set_tor_opt), res(S.sg_set_direct)), netIndex(f.networkMode), locked = true
          ) {},
          SettingsRow.Button(SettingsRowId.TOR, res(S.sg_set_tor), torLine(f), res(S.sg_set_change), danger = false, enabled = true) { a.confirm(SettingsSheet.PROXY) },
          SettingsRow.Value(SettingsRowId.ONION, res(S.sg_set_onion), res(S.sg_set_onion_sub), onionValue(f.hostMode, f.onionRequired), lock = true),
          SettingsRow.Toggle(SettingsRowId.CIRCUIT, res(S.sg_set_circuit), res(S.sg_set_circuit_sub), circuit) { on ->
            p.sessionMode.set(if (on) TransportSessionMode.Entity else TransportSessionMode.User)
            a.applyNetwork()
          },
          SettingsRow.Value(SettingsRowId.PRIVATE_ROUTING, res(S.sg_set_private_routing), res(S.sg_set_private_routing_sub), routingValue(f.privateRouting), lock = true),
          SettingsRow.Value(SettingsRowId.FALLBACK, res(S.sg_set_fallback), res(S.sg_set_fallback_sub), fallbackValue(f.fallback), lock = true),
        )),
      ),
      right = buildList {
        add(SettingsCard(res(S.sg_set_k_servers), buildList {
          addAll(servers)
          operatorsValue(f.operators)?.let { add(SettingsRow.Value(SettingsRowId.OPERATORS, res(S.sg_set_operators), res(S.sg_set_operators_sub), it, lock = true)) }
          add(SettingsRow.Button(SettingsRowId.ALL_SERVERS, res(S.sg_set_all_servers), res(S.sg_set_all_servers_sub), res(S.sg_set_show), danger = false, enabled = f.running) { a.confirm(SettingsSheet.SERVERS) })
          add(SettingsRow.Button(SettingsRowId.TEST, res(S.sg_set_test), testLine(f.lastTest, f.testing), res(S.sg_set_test_now), danger = false, enabled = !f.testing && f.running) { a.runTest() })
        }, note, noteDot))
        add(SettingsCard(res(S.sg_set_k_advanced), listOf(
          SettingsRow.Choice(
            SettingsRowId.TIMEOUTS, res(S.sg_set_timeouts), res(S.sg_set_timeouts_sub),
            listOf(res(S.sg_set_short), res(S.sg_set_normal), res(S.sg_set_long)), timeoutIndex(f.connectTimeout), locked = false
          ) { a.setTimeouts(it) },
          toggle(SettingsRowId.KEEP_ALIVE, S.sg_set_keep_alive, S.sg_set_keep_alive_sub, p.keepAlive) { a.applyNetwork() },
          SettingsRow.Button(SettingsRowId.NET_DETAILS, res(S.sg_set_net_details), res(S.sg_set_net_details_sub), res(S.sg_set_show), danger = false, enabled = f.running) { a.openNetworkDetails() },
        )))
        if (f.support != null) {
          add(SettingsCard(res(S.sg_set_k_support), listOf(
            SettingsRow.Button(SettingsRowId.SUPPORT, raw(f.support), res(S.sg_set_support_sub), res(S.sg_set_open_chat), danger = false, enabled = true) { a.openSupport() },
          )))
        }
      },
    )
  }

  // Privacy and lock

  /** The protections of the dashboard: what is on of the settings that keep SimpleGo private (the lid only where it can be followed). */
  fun protections(p: SettingsPrefs, f: SettingsFacts): Pair<Int, Int> {
    val list = buildList {
      add(!p.linkPreviews.get())
      add(p.blurRadius.get() > 0)
      add(p.askRelays.get())
      add(p.sessionMode.get() == TransportSessionMode.Entity)
      add(p.sanitizeLinks.get())
      add(f.disguise && p.lockAfter.get() > 0)
      if (f.lidLock) add(f.disguise && p.lockOnLid.get())
      add(previewIndex(p.notificationPreview.get()) != 0)
    }
    return list.count { it } to list.size
  }

  private fun privacy(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val lockOptions = listOf(res(S.sg_set_m5), res(S.sg_set_m15), res(S.sg_set_h1), res(S.sg_set_never))
    val previewOptions = listOf(res(S.sg_set_n_full), res(S.sg_set_n_name), res(S.sg_set_n_none))
    // the lock shows the calculator: with the disguise off nothing locks, so the rows wait for it
    val needs = res(S.sg_set_lock_needs_calc)
    val lock = buildList {
      add(SettingsRow.Choice(SettingsRowId.LOCK_AFTER, res(S.sg_set_lock_after), if (f.disguise) res(S.sg_set_lock_sub) else needs, lockOptions, lockIndex(p.lockAfter.get()), locked = !f.disguise) {
        p.lockAfter.set(LOCK_MINUTES[it])
      })
      if (f.lidLock) {
        add(SettingsRow.Toggle(SettingsRowId.LOCK_LID, res(S.sg_set_lock_lid), if (f.disguise) res(S.sg_set_lock_lid_sub) else needs, p.lockOnLid.get(), enabled = f.disguise) { p.lockOnLid.set(it) })
      }
      add(SettingsRow.Value(SettingsRowId.LOCK_GO, res(S.sg_set_lock_go), if (f.disguise) res(S.sg_set_lock_go_sub) else needs, if (f.disguise) res(S.sg_set_always) else res(S.sg_set_off), muted = true))
    }
    val (on, of) = protections(p, f)
    return SettingsPageModel(
      hero = SettingsHero.Plain(
        HeroMark.ICON, res(S.sg_set_h_privacy, on, of), res(if (p.linkPreviews.get()) S.sg_set_h_privacy_previews_on else S.sg_set_h_privacy_previews_off),
        listOf(HeroStat(lockOptions[lockIndex(p.lockAfter.get())], res(S.sg_set_hs_lock)), HeroStat(previewOptions[previewIndex(p.notificationPreview.get())], res(S.sg_set_hs_notif)))
      ),
      left = listOf(
        SettingsCard(res(S.sg_set_k_lock), lock),
        SettingsCard(res(S.sg_set_k_notif), listOf(
          toggle(SettingsRowId.NOTIFY, S.sg_set_notif, S.sg_set_notif_sub, p.notificationsShown),
          SettingsRow.Choice(SettingsRowId.NOTIFY_PREVIEW, res(S.sg_set_notif_shows), null, previewOptions, previewIndex(p.notificationPreview.get()), locked = false) {
            p.notificationPreview.set(PREVIEW_MODES[it].name)
          },
        )),
      ),
      right = listOf(
        SettingsCard(res(S.sg_set_k_privacy), listOf(
          toggle(SettingsRowId.LINK_PREVIEWS, S.sg_set_previews, S.sg_set_previews_sub, p.linkPreviews),
          SettingsRow.Toggle(SettingsRowId.RECEIPTS, res(S.sg_set_receipts), res(S.sg_set_receipts_sub), f.receipts) { a.setReceipts(it) },
          SettingsRow.Toggle(SettingsRowId.BLUR, res(S.sg_set_blur), res(S.sg_set_blur_sub), p.blurRadius.get() > 0) { p.blurRadius.set(if (it) BLUR_RADIUS else 0) },
          toggle(SettingsRowId.ASK_RELAYS, S.sg_set_ask_relays, S.sg_set_ask_relays_sub, p.askRelays),
        )),
        SettingsCard(res(S.sg_set_k_chats), listOf(
          toggle(SettingsRowId.AUTO_IMAGES, S.sg_set_auto_img, S.sg_set_auto_img_sub, p.acceptImages),
          toggle(SettingsRowId.DRAFTS, S.sg_set_drafts, S.sg_set_drafts_sub, p.saveDraft),
          toggle(SettingsRowId.LAST_MESSAGES, S.sg_set_last_msg, S.sg_set_last_msg_sub, p.showChatPreviews),
        )),
      ),
    )
  }

  // Calculator

  /** The strength of a code by its digits, as the settings write it ("strong"). */
  fun strengthText(digits: Pair<Int, Int>): SText = res(
    when {
      minOf(digits.first, digits.second) >= 6 -> S.sg_set_str_strong
      minOf(digits.first, digits.second) >= 4 -> S.sg_set_str_medium
      else -> S.sg_set_str_weak
    }
  )

  private fun calculator(f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val digits = f.codeDigits
    val set = if (f.disguise && f.codeSetOn != null && digits != null) Pair(raw(f.codeSetOn), strengthText(digits)) else null
    val title = res(S.sg_calc_title)
    return SettingsPageModel(
      hero = SettingsHero.Plain(
        HeroMark.ICON, res(if (f.disguise) S.sg_set_h_calc else S.sg_set_start_calc),
        if (set != null) res(S.sg_set_h_calc_sub, set.first, set.second) else if (!f.disguise) res(S.sg_set_h_calc_off_sub) else null,
        listOf(
          HeroStat(if (f.disguise && digits != null) res(S.sg_set_digits, digits.first, digits.second) else raw("-"), res(S.sg_set_hs_digits), gold = f.disguise && digits != null),
          HeroStat(if (f.disguise) title else raw("SimpleGo"), res(S.sg_set_hs_title)),
        )
      ),
      left = listOf(
        SettingsCard(res(S.sg_set_k_disguise), listOf(
          SettingsRow.Toggle(SettingsRowId.DISGUISE, res(S.sg_set_start_calc), res(S.sg_set_start_calc_sub), f.disguise) { on ->
            a.openCode(if (on) CodeSceneMode.ENABLE else CodeSceneMode.DISABLE)
          },
          SettingsRow.Button(
            SettingsRowId.CALC_CODE, res(S.sg_set_code),
            if (set != null) res(S.sg_set_code_sub, set.first, set.second) else res(S.sg_set_code_off),
            res(S.sg_set_change_code), danger = false, enabled = f.disguise
          ) { a.openCode(CodeSceneMode.CHANGE) },
          SettingsRow.Value(SettingsRowId.WINDOW_TITLE, res(S.sg_set_win_title), res(S.sg_set_win_title_sub), if (f.disguise) title else raw("SimpleGo")),
          SettingsRow.Value(SettingsRowId.CALC_LOCK, res(S.sg_set_lock_go), res(S.sg_set_lock_go_sub), res(if (f.disguise) S.sg_set_always else S.sg_set_off), muted = true),
        )),
        SettingsCard(res(S.sg_set_k_wrong), listOf(
          SettingsRow.Value(SettingsRowId.WRONG_CODE, res(S.sg_set_wrong), res(S.sg_set_wrong_sub), res(S.sg_set_wrong_v), muted = true),
        )),
      ),
      right = listOf(
        SettingsCard(res(S.sg_set_k_how), listOf(
          SettingsRow.CalcPreview,
          SettingsRow.Step(1, res(S.sg_set_s1), res(S.sg_set_s1b)),
          SettingsRow.Step(2, res(S.sg_set_s2), res(S.sg_set_s2b)),
          SettingsRow.Step(3, res(S.sg_set_s3), res(S.sg_set_s3b)),
        )),
      ),
    )
  }

  // Appearance

  private fun appearance(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val sizes = listOf(res(S.sg_set_small), res(S.sg_set_normal), res(S.sg_set_large))
    return SettingsPageModel(
      hero = SettingsHero.Plain(
        HeroMark.ICON, res(S.sg_set_h_look, res(S.sg_set_v_dark), sizes[textIndex(p.fontScale.get())]), res(S.sg_set_colours_sub),
        listOf(
          HeroStat(res(if (languageIndex(p.language.get()) == 1) S.sg_set_deutsch else S.sg_set_english), res(S.sg_set_hs_language)),
          HeroStat(res(if (p.reactionEffects.get()) S.sg_set_on else S.sg_set_off), res(S.sg_set_hs_effects)),
        )
      ),
      left = listOf(
        SettingsCard(res(S.sg_set_k_language), listOf(
          SettingsRow.Choice(
            SettingsRowId.LANGUAGE, res(S.sg_set_lang), res(S.sg_set_lang_sub),
            listOf(res(S.sg_set_english), res(S.sg_set_deutsch)), languageIndex(p.language.get()), locked = false
          ) { setLanguage(p, a, LANGUAGES[it]) },
        )),
        SettingsCard(res(S.sg_set_k_text), listOf(
          SettingsRow.Choice(SettingsRowId.TEXT_SIZE, res(S.sg_set_text_size), null, sizes, textIndex(p.fontScale.get()), locked = false) { p.fontScale.set(TEXT_SCALES[it]) },
          SettingsRow.Choice(
            SettingsRowId.ZOOM, res(S.sg_set_zoom), res(S.sg_set_zoom_sub),
            listOf(res(S.sg_set_compact), res(S.sg_set_normal), res(S.sg_set_large)), zoomIndex(p.densityScale.get()), locked = false
          ) { p.densityScale.set(ZOOM_SCALES[it]) },
          SettingsRow.Choice(
            SettingsRowId.CORNERS, res(S.sg_set_corners), null,
            listOf(res(S.sg_set_round), res(S.sg_set_rounded), res(S.sg_set_square)), cornerIndex(p.cornerRadius.get()), locked = false
          ) { p.cornerRadius.set(CORNERS[it]) },
          SettingsRow.Value(SettingsRowId.COLOURS, res(S.sg_set_colours), res(S.sg_set_colours_sub), res(S.sg_set_v_dark), lock = true),
        )),
      ),
      right = buildList {
        add(SettingsCard(res(S.sg_set_k_effects), listOf(
          SettingsRow.Toggle(SettingsRowId.REACTION_FX, res(S.sg_set_fx), res(S.sg_set_fx_sub), p.reactionEffects.get()) { p.reactionEffects.set(it) },
          SettingsRow.Toggle(SettingsRowId.VAULT_FX, res(S.sg_set_vault_fx), res(S.sg_set_vault_fx_sub), p.vaultAnimation.get()) { p.vaultAnimation.set(it) },
        )))
        // only where the desktop offers a tray icon (upstream's "minimize to tray")
        if (f.tray) {
          add(SettingsCard(res(S.sg_set_k_window), listOf(
            SettingsRow.Toggle(SettingsRowId.TRAY, res(S.sg_set_tray), res(S.sg_set_tray_sub), p.closeBehavior.get() == CloseBehavior.MinimizeToTray) {
              p.closeBehavior.set(if (it) CloseBehavior.MinimizeToTray else CloseBehavior.Quit)
            },
          )))
        }
        add(SettingsCard(res(S.sg_set_k_preview), listOf(SettingsRow.Preview(p.fontScale.get()))))
      },
    )
  }

  /** The language of the app, the same setting for the DE / EN switch and Appearance > Language. */
  fun setLanguage(p: SettingsPrefs, a: SettingsActions, code: String) {
    if (p.language.get() == code) return
    p.language.set(code)
    a.applyLanguage(code)
  }

  // Backup and data

  private fun data(f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val total = f.storageMessages + f.storageFiles + f.storageVault
    val ttlOptions = listOf(res(S.sg_set_never), res(S.sg_set_d1), res(S.sg_set_d7), res(S.sg_set_d30), res(S.sg_set_y1))
    return SettingsPageModel(
      hero = SettingsHero.Plain(
        HeroMark.ICON, res(S.sg_set_h_data, SizeText(total)), res(S.sg_set_h_data_sub),
        listOf(
          HeroStat(SizeText(f.storageVault).asText(), res(S.sg_set_p_vault)),
          HeroStat(ttlOptions[ttlIndex(f.ttl)], res(S.sg_set_hs_ttl)),
        )
      ),
      left = listOf(
        // what works today: upstream's import; the export comes with the backup assistant (B18), which
        // protects the backup with the recovery key instead of a second passphrase
        SettingsCard(res(S.sg_set_k_backup), listOf(
          SettingsRow.Button(
            SettingsRowId.EXPORT, res(S.sg_set_export), res(S.sg_set_export_sub_assistant), res(S.sg_set_export_btn),
            danger = false, enabled = false
          ) { a.export() },
          SettingsRow.Button(SettingsRowId.IMPORT, res(S.sg_set_import), res(S.sg_set_import_sub), res(S.sg_set_import_btn), danger = false, enabled = true) { a.confirm(SettingsSheet.IMPORT) },
        )),
        SettingsCard(res(S.sg_set_k_storage), listOf(
          SettingsRow.Storage(f.storageMessages, f.storageFiles, f.storageVault),
          SettingsRow.Button(SettingsRowId.DELETE_FILES, res(S.sg_set_clear_files), res(S.sg_set_clear_files_sub), res(S.sg_set_delete), danger = false, enabled = true) { a.confirm(SettingsSheet.DELETE_FILES) },
        )),
      ),
      right = listOf(
        SettingsCard(res(S.sg_set_k_database), listOf(
          SettingsRow.Value(SettingsRowId.DB_ENCRYPTION, res(S.sg_set_db_enc), res(if (f.keyStored) S.sg_set_db_enc_sub else S.sg_set_db_enc_sub_entered), res(S.sg_set_encrypted), lock = true),
          SettingsRow.Choice(SettingsRowId.TTL, res(S.sg_set_ttl), res(S.sg_set_ttl_sub), ttlOptions, ttlIndex(f.ttl), locked = !f.running) { a.setTtl(TTLS[it]) },
          SettingsRow.Toggle(SettingsRowId.RUNNING, res(S.sg_set_running_chat), res(S.sg_set_running_chat_sub), f.running) { on ->
            if (on) a.startChat() else a.confirm(SettingsSheet.STOP_CHAT)
          },
          SettingsRow.Value(SettingsRowId.ENCRYPT_FILES, res(S.sg_set_enc_files), res(S.sg_set_enc_files_sub), res(S.sg_set_always_on), lock = true),
        )),
        SettingsCard(res(S.sg_set_k_delete), listOf(
          SettingsRow.Button(SettingsRowId.DELETE_ALL, res(S.sg_set_wipe), res(S.sg_set_wipe_sub), res(S.sg_set_wipe_btn), danger = true, enabled = true) { a.confirm(SettingsSheet.DELETE_ALL) },
        )),
      ),
    )
  }

  // Help and about

  private fun about(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val dev = p.developerTools.get()
    return SettingsPageModel(
      hero = SettingsHero.Plain(
        HeroMark.LOGO, res(S.sg_set_version, f.version, f.build), res(S.sg_set_based_on, f.upstreamVersion),
        listOfNotNull(f.activated?.let { HeroStat(it, res(S.sg_set_activated)) })
      ),
      left = listOf(
        SettingsCard(res(S.sg_set_k_help), buildList {
          add(SettingsRow.Button(SettingsRowId.HOW_TO, res(S.sg_set_how_to), res(S.sg_set_how_to_sub), res(S.sg_set_open), danger = false, enabled = true) { a.confirm(SettingsSheet.HOW_TO) })
          add(SettingsRow.Button(SettingsRowId.FORMATTING, res(S.sg_set_formatting), res(S.sg_set_formatting_sub), res(S.sg_set_open), danger = false, enabled = true) { a.openFormatting() })
          if (f.support != null) add(SettingsRow.Button(SettingsRowId.HELP_SUPPORT, raw(f.support), res(S.sg_set_support_sub), res(S.sg_set_open_chat), danger = false, enabled = true) { a.openSupport() })
        }),
        SettingsCard(res(S.sg_set_k_laptop), buildList {
          add(SettingsRow.Value(SettingsRowId.ACTIVATED, res(S.sg_set_activated), res(S.sg_set_activated_sub), f.activated))
          // there is no update check yet: the installed build, without a status dot
          add(SettingsRow.Value(SettingsRowId.UPDATES, res(S.sg_set_updates), res(S.sg_set_updates_sub), raw(f.build)))
          if (f.coreVersion != null) add(SettingsRow.Value(SettingsRowId.CORE, res(S.sg_set_core), raw(f.coreVersion), null))
          add(SettingsRow.Button(SettingsRowId.SOURCE, res(S.sg_set_source), res(S.sg_set_source_sub), res(S.sg_set_show), danger = false, enabled = true) { a.showSource() })
        }),
      ),
      right = listOf(
        SettingsCard(res(S.sg_set_k_developer), buildList {
          if (f.devToolsSwitchable) {
            add(toggle(SettingsRowId.DEV_TOOLS, S.sg_set_dev_tools, S.sg_set_dev_tools_sub, p.developerTools))
          } else {
            add(SettingsRow.Value(SettingsRowId.DEV_TOOLS, res(S.sg_set_dev_tools), res(S.sg_set_by_admin), res(S.sg_set_off), lock = true))
          }
          if (dev && f.devToolsSwitchable) {
            add(SettingsRow.Button(SettingsRowId.CONSOLE, res(S.sg_set_console), res(S.sg_set_console_sub), res(S.sg_set_open), danger = false, enabled = f.running) { a.openConsole() })
            add(toggle(SettingsRowId.DB_UPGRADES, S.sg_set_db_upgrades, S.sg_set_db_upgrades_sub, p.confirmDBUpgrades))
          }
        }),
      ),
    )
  }
}

/** A size in bytes as an argument of a row's text, formatted in the current language when it is shown. */
data class SizeText(val bytes: Long) {
  fun asText(): SText = res(MRdesktopMain.strings.sg_set_size, this)
}

/** A server's host for the settings: the first and the last 4 characters before `.onion`. */
object ServerMask {
  fun host(address: String): String {
    val afterAt = address.substringAfter('@', address).substringAfter("://")
    return afterAt.takeWhile { it != ',' && it != ':' && it != '/' && it != '#' }
  }

  fun mask(address: String): String {
    val h = host(address)
    val onion = h.endsWith(".onion")
    val core = if (onion) h.removeSuffix(".onion") else h
    val shown = if (core.length > 8) core.take(4) + "…" + core.takeLast(4) else core
    return if (onion) "$shown.onion" else shown
  }
}

/** The lock after inactivity: after [minutes] without a key or a mouse event the calculator shows; 0 never. */
object InactivityLock {
  fun due(lastActivityMs: Long, nowMs: Long, minutes: Int): Boolean = minutes > 0 && nowMs - lastActivityMs >= minutes * 60_000L
}

/**
 * The lines of `gdbus monitor --system --dest org.freedesktop.login1` that lock SimpleGo: the laptop
 * goes to sleep (the lid closes), or this session's screen locks (logind's `Lock` of the session;
 * every session's when the session is not known).
 */
object LidLockSignals {
  fun sessionPath(sessionId: String?): String? {
    if (sessionId.isNullOrEmpty()) return null
    val escaped = buildString {
      sessionId.forEachIndexed { i, c ->
        if (c.isLetterOrDigit() && c.code < 128 && !(i == 0 && c.isDigit())) append(c) else append('_').append("%02x".format(c.code))
      }
    }
    return "/org/freedesktop/login1/session/$escaped"
  }

  fun locks(line: String, session: String?): Boolean {
    val l = line.trim()
    if (l.contains("org.freedesktop.login1.Manager.PrepareForSleep") && l.contains("(true")) return true
    if (l.contains("org.freedesktop.login1.Session.Lock ")) {
      return session == null || l.startsWith("$session:")
    }
    return false
  }
}
