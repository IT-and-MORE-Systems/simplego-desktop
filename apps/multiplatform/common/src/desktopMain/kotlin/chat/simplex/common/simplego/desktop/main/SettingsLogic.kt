package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.model.HostMode
import chat.simplex.common.model.NotificationPreviewMode
import chat.simplex.common.model.SMPProxyMode
import chat.simplex.common.model.SharedPreference
import chat.simplex.common.model.TransportSessionMode
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import kotlin.math.abs

/**
 * SimpleGo: the desktop settings (Briefing Desktop 13, settings-desktop-v2.dc.html). Not upstream's
 * settings screen: the sidebar shows the categories, the pane every setting of the chosen one in two
 * columns of cards. This file is the model: which cards and rows each category has and what each
 * row reads and writes. The calculator category comes with B14.
 */
enum class SettingsCategory { PROFILE, CONNECTION, PRIVACY, APPEARANCE, DATA, ABOUT }

/** The category shown when the settings open: the last one of this run of the app, Profile at first. */
object SettingsSession {
  var category: SettingsCategory = SettingsCategory.PROFILE
}

/** The sizes of the settings (in dp). */
object SettingsLayout {
  const val BACK_TOP = 16f
  const val BACK_HEIGHT = 40f
  const val CATEGORIES_TOP = 80f
  const val CATEGORY_HEIGHT = 56f
  const val CATEGORY_GAP = 4f
  /** The wordmark, the version line and the DE / EN switch. */
  const val FOOTER_HEIGHT = 102f
  /** The footer ends 36 above the dock (800 high: from 562, as the file). */
  const val FOOTER_BOTTOM = 36f
  const val FOOTER_GAP = 16f
  const val PANE_TOP = 16f
  const val COLUMN_GAP = 24f
  const val CARD_GAP = 20f
  const val SHEET_WIDTH = 440f
  /** A category change slides the content in from 24 dp right, 420 ms. */
  const val SLIDE = 24f
  const val SLIDE_MS = 420

  /** The title keeps 12 from the "Chats" button and 20 from the sidebar's edge. */
  const val TITLE_GAP = 12f
  const val TITLE_EDGE = 20f

  /** The title's left edge in a sidebar [width] wide: centred, or right of the button that ends at [backRight] (all in px). */
  fun titleLeft(width: Int, titleWidth: Int, backRight: Int, gap: Int): Int = maxOf((width - titleWidth) / 2, backRight + gap)

  fun categoriesBottom(count: Int): Float = CATEGORIES_TOP + count * CATEGORY_HEIGHT + (count - 1) * CATEGORY_GAP

  /** The footer's top in a window [height] high. */
  fun footerTop(height: Float): Float = height - MainLayout.DOCK_HEIGHT - FOOTER_BOTTOM - FOOTER_HEIGHT

  /** The lowest window in which the sidebar shows everything without scrolling. */
  fun minHeight(count: Int): Float = categoriesBottom(count) + FOOTER_GAP + FOOTER_HEIGHT + FOOTER_BOTTOM + MainLayout.DOCK_HEIGHT

  fun fits(height: Float, count: Int): Boolean = height >= minHeight(count)
}

/** A text of a row: a resource with its arguments (which may be texts themselves), or a value as it is. */
sealed class SText {
  data class Res(val res: StringResource, val args: List<Any> = emptyList()) : SText()
  data class Raw(val text: String) : SText()
}

internal fun res(r: StringResource, vararg args: Any): SText = SText.Res(r, args.toList())
internal fun raw(s: String): SText = SText.Raw(s)

enum class SettingsRowId {
  PROFILE, PICTURE, CONTACTS, ADD_CONTACT, PASTE_LINK, CONTACTS_SEE,
  ROUTE, NET_MODE, TOR, ONION, CIRCUIT, SERVER, PRIVATE_ROUTING, TEST, SUPPORT,
  LOCK_AFTER, LOCK_LID, LOCK_GO, NOTIFY, NOTIFY_PREVIEW, LINK_PREVIEWS, RECEIPTS, BLUR, AUTO_IMAGES, DRAFTS, LAST_MESSAGES,
  LANGUAGE, TEXT_SIZE, COLOURS, REACTION_FX, VAULT_FX, PREVIEW,
  STORAGE, DELETE_FILES, ENCRYPT_FILES, VAULT_FOLDERS, DB_ENCRYPTION, EXPORT, IMPORT, DELETE_ALL,
  ABOUT, ACTIVATED, UPDATES, HELP_SUPPORT, SOURCE,
}

/** The gold dot of a status value, or the warning dot. */
enum class StatusDot { GOLD, WARNING }

sealed class SettingsRow {
  abstract val id: SettingsRowId

  class Toggle(override val id: SettingsRowId, val label: SText, val sub: SText?, val on: Boolean, private val write: (Boolean) -> Unit) : SettingsRow() {
    fun set(value: Boolean) {
      if (value != on) write(value)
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

  class Route(val viaTor: Boolean) : SettingsRow() {
    override val id = SettingsRowId.ROUTE
  }

  class Storage(val messages: Long, val files: Long, val vault: Long) : SettingsRow() {
    override val id = SettingsRowId.STORAGE
    val total: Long get() = messages + files + vault
  }

  class Profile(val name: String, val image: String?) : SettingsRow() {
    override val id = SettingsRowId.PROFILE
  }

  class About(val version: String, val build: String, val upstreamVersion: String) : SettingsRow() {
    override val id = SettingsRowId.ABOUT
  }

  class Preview(val scale: Float) : SettingsRow() {
    override val id = SettingsRowId.PREVIEW
  }
}

class SettingsCard(val label: SText, val rows: List<SettingsRow>, val note: SText? = null, val noteDot: StatusDot = StatusDot.GOLD)

class SettingsPageModel(val left: List<SettingsCard>, val right: List<SettingsCard>) {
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
)

enum class RouteState { CONNECTED, CONNECTING, NOT_CONNECTED, UNKNOWN }
enum class TorState { CHECKING, RUNNING, NOT_RUNNING, NOT_USED }
enum class ServerKind { MESSAGES, FILES }

/** One server of the profile: its host masked, and the result of the last test (null: not tested). */
data class ServerFact(val kind: ServerKind, val masked: String, val ok: Boolean?)

/** The last connection test: when ([at], a text), how many of the servers answered, whether Tor answered. */
data class TestFact(val at: SText, val total: Int, val reachable: Int, val torDown: Boolean)

/** What the rows show that is not a setting of the app; read by the settings when they open. */
data class SettingsFacts(
  val name: String = "",
  val image: String? = null,
  val contacts: Int = 0,
  val networkMode: NetworkMode? = null,
  val viaTor: Boolean = true,
  val route: RouteState = RouteState.UNKNOWN,
  val proxy: String? = null,
  val tor: TorState = TorState.CHECKING,
  val hostMode: HostMode = HostMode.default,
  val onionRequired: Boolean = true,
  val servers: List<ServerFact> = emptyList(),
  val privateRouting: SMPProxyMode = SMPProxyMode.default,
  val lastTest: TestFact? = null,
  val testing: Boolean = false,
  val receipts: Boolean = true,
  /** Whether the lid and the screen lock can be followed over D-Bus on this laptop. */
  val lidLock: Boolean = false,
  val storageMessages: Long = 0,
  val storageFiles: Long = 0,
  val storageVault: Long = 0,
  val filesEncrypted: Boolean = true,
  val keyStored: Boolean = true,
  /** Upstream refuses the export while the database has the random passphrase of the first start. */
  val exportAllowed: Boolean = false,
  val version: String = "",
  val build: String = "",
  val upstreamVersion: String = "",
  val activated: SText? = null,
  /** The support contact's name; null without a support contact. */
  val support: String? = null,
  val running: Boolean = true,
)

/** The confirmation sheets of the settings. */
enum class SettingsSheet { DELETE_FILES, IMPORT, DELETE_ALL, RESTART }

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
  /** Upstream's "soft" blur, the blur of "Blur photos". */
  const val BLUR_RADIUS = 12
  val PREVIEW_MODES = listOf(NotificationPreviewMode.MESSAGE, NotificationPreviewMode.CONTACT, NotificationPreviewMode.HIDDEN)
  val LANGUAGES = listOf("en", "de")

  fun languageIndex(code: String?): Int = if (code?.startsWith("de") == true) 1 else 0

  fun textIndex(scale: Float): Int = TEXT_SCALES.indices.minByOrNull { abs(TEXT_SCALES[it] - scale) } ?: 1

  fun lockIndex(minutes: Int): Int = LOCK_MINUTES.indexOf(minutes).takeIf { it >= 0 } ?: LOCK_MINUTES.indexOf(LOCK_DEFAULT)

  fun previewIndex(mode: String?): Int = PREVIEW_MODES.indexOfFirst { it.name == mode }.takeIf { it >= 0 } ?: 0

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
    else -> null
  }

  fun label(c: SettingsCategory): StringResource = when (c) {
    SettingsCategory.PROFILE -> MRdesktopMain.strings.sg_set_c_profile
    SettingsCategory.CONNECTION -> MRdesktopMain.strings.sg_set_c_connection
    SettingsCategory.PRIVACY -> MRdesktopMain.strings.sg_set_c_privacy
    SettingsCategory.APPEARANCE -> MRdesktopMain.strings.sg_set_c_appearance
    SettingsCategory.DATA -> MRdesktopMain.strings.sg_set_c_data
    SettingsCategory.ABOUT -> MRdesktopMain.strings.sg_set_c_about
  }

  fun page(c: SettingsCategory, p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel = when (c) {
    SettingsCategory.PROFILE -> profile(f, a)
    SettingsCategory.CONNECTION -> connection(p, f, a)
    SettingsCategory.PRIVACY -> privacy(p, f, a)
    SettingsCategory.APPEARANCE -> appearance(p, a)
    SettingsCategory.DATA -> data(f, a)
    SettingsCategory.ABOUT -> about(f, a)
  }

  private val S = MRdesktopMain.strings

  private fun profile(f: SettingsFacts, a: SettingsActions) = SettingsPageModel(
    left = listOf(
      SettingsCard(res(S.sg_set_k_you), listOf(
        SettingsRow.Profile(f.name, f.image),
        SettingsRow.Button(SettingsRowId.PICTURE, res(S.sg_set_picture), res(S.sg_set_picture_sub), res(S.sg_set_choose), danger = false, enabled = f.running) { a.choosePicture() },
      )),
    ),
    right = listOf(
      SettingsCard(res(S.sg_set_k_contacts), listOf(
        SettingsRow.Value(SettingsRowId.CONTACTS, res(S.sg_set_contacts), null, raw(f.contacts.toString())),
        SettingsRow.Value(SettingsRowId.ADD_CONTACT, res(S.sg_set_add_contact), res(S.sg_set_add_contact_sub), null),
        SettingsRow.Value(SettingsRowId.PASTE_LINK, res(S.sg_set_paste_link), res(S.sg_set_paste_link_sub), null),
      )),
      SettingsCard(res(S.sg_set_k_private), listOf(
        SettingsRow.Value(SettingsRowId.CONTACTS_SEE, res(S.sg_set_see), res(S.sg_set_see_sub), res(S.sg_set_see_v), muted = true),
      )),
    ),
  )

  private fun routeNote(r: RouteState): Pair<SText?, StatusDot> = when (r) {
    RouteState.CONNECTED -> res(S.sg_set_connected) to StatusDot.GOLD
    RouteState.CONNECTING -> res(S.sg_set_connecting) to StatusDot.GOLD
    RouteState.NOT_CONNECTED -> res(S.sg_set_not_connected) to StatusDot.WARNING
    RouteState.UNKNOWN -> null to StatusDot.GOLD
  }

  private fun torValue(t: TorState): Pair<SText, StatusDot?> = when (t) {
    TorState.CHECKING -> res(S.sg_set_checking) to null
    TorState.RUNNING -> res(S.sg_set_running) to StatusDot.GOLD
    TorState.NOT_RUNNING -> res(S.sg_set_not_running) to StatusDot.WARNING
    TorState.NOT_USED -> res(S.sg_set_not_used) to null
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

  fun testLine(t: TestFact?, testing: Boolean): SText = when {
    testing -> res(S.sg_set_testing)
    t == null -> res(S.sg_set_test_never)
    t.torDown -> res(S.sg_set_test_line_tor, t.at)
    t.reachable == t.total -> res(S.sg_set_test_line_ok, t.at)
    else -> res(S.sg_set_test_line_some, t.at, t.reachable, t.total)
  }

  private fun connection(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    val (note, noteDot) = routeNote(f.route)
    val (torV, torDot) = torValue(f.tor)
    val servers = f.servers.map { s ->
      val (v, dot) = when (s.ok) {
        true -> res(S.sg_set_online) to StatusDot.GOLD
        false -> res(S.sg_set_offline) to StatusDot.WARNING
        null -> res(S.sg_set_untested) to null
      }
      SettingsRow.Value(SettingsRowId.SERVER, res(if (s.kind == ServerKind.MESSAGES) S.sg_set_messages else S.sg_set_files), raw(s.masked), v, dot = dot)
    }
    val circuit = p.sessionMode.get() == TransportSessionMode.Entity
    return SettingsPageModel(
      left = listOf(
        SettingsCard(res(S.sg_set_k_route), listOf(SettingsRow.Route(f.viaTor)), note, noteDot),
        SettingsCard(res(S.sg_set_k_net), listOf(
          SettingsRow.Choice(
            SettingsRowId.NET_MODE, res(S.sg_set_net_mode), res(S.sg_set_net_sub),
            listOf(res(S.sg_set_only_tor), res(S.sg_set_tor_opt), res(S.sg_set_direct)), netIndex(f.networkMode), locked = true
          ) {},
          // the proxy's host:port; without a proxy the value alone says "Not used"
          SettingsRow.Value(SettingsRowId.TOR, res(S.sg_set_tor), f.proxy?.let(::raw), torV, dot = torDot),
          SettingsRow.Value(SettingsRowId.ONION, res(S.sg_set_onion), res(S.sg_set_onion_sub), onionValue(f.hostMode, f.onionRequired), lock = true),
          SettingsRow.Toggle(SettingsRowId.CIRCUIT, res(S.sg_set_circuit), res(S.sg_set_circuit_sub), circuit) { on ->
            p.sessionMode.set(if (on) TransportSessionMode.Entity else TransportSessionMode.User)
            a.applyNetwork()
          },
        )),
      ),
      right = buildList {
        add(SettingsCard(res(S.sg_set_k_servers), servers + listOf(
          SettingsRow.Value(SettingsRowId.PRIVATE_ROUTING, res(S.sg_set_private_routing), res(S.sg_set_private_routing_sub), routingValue(f.privateRouting), lock = true),
          SettingsRow.Button(SettingsRowId.TEST, res(S.sg_set_test), testLine(f.lastTest, f.testing), res(S.sg_set_test_now), danger = false, enabled = !f.testing && f.running) { a.runTest() },
        )))
        if (f.support != null) {
          add(SettingsCard(res(S.sg_set_k_support), listOf(
            SettingsRow.Button(SettingsRowId.SUPPORT, raw(f.support), res(S.sg_set_support_sub), res(S.sg_set_open_chat), danger = false, enabled = true) { a.openSupport() },
          )))
        }
      },
    )
  }

  private fun privacy(p: SettingsPrefs, f: SettingsFacts, a: SettingsActions): SettingsPageModel {
    fun toggle(id: SettingsRowId, label: StringResource, sub: StringResource, pref: SharedPreference<Boolean>) =
      SettingsRow.Toggle(id, res(label), res(sub), pref.get()) { pref.set(it) }
    val lock = buildList {
      add(SettingsRow.Choice(
        SettingsRowId.LOCK_AFTER, res(S.sg_set_lock_after), res(S.sg_set_lock_sub),
        listOf(res(S.sg_set_m5), res(S.sg_set_m15), res(S.sg_set_h1), res(S.sg_set_never)), lockIndex(p.lockAfter.get()), locked = false
      ) { p.lockAfter.set(LOCK_MINUTES[it]) })
      if (f.lidLock) add(toggle(SettingsRowId.LOCK_LID, S.sg_set_lock_lid, S.sg_set_lock_lid_sub, p.lockOnLid))
      add(SettingsRow.Value(SettingsRowId.LOCK_GO, res(S.sg_set_lock_go), res(S.sg_set_lock_go_sub), res(S.sg_set_always), muted = true))
    }
    return SettingsPageModel(
      left = listOf(
        SettingsCard(res(S.sg_set_k_lock), lock),
        SettingsCard(res(S.sg_set_k_notif), listOf(
          toggle(SettingsRowId.NOTIFY, S.sg_set_notif, S.sg_set_notif_sub, p.notificationsShown),
          SettingsRow.Choice(
            SettingsRowId.NOTIFY_PREVIEW, res(S.sg_set_notif_shows), null,
            listOf(res(S.sg_set_n_full), res(S.sg_set_n_name), res(S.sg_set_n_none)), previewIndex(p.notificationPreview.get()), locked = false
          ) { p.notificationPreview.set(PREVIEW_MODES[it].name) },
        )),
      ),
      right = listOf(
        SettingsCard(res(S.sg_set_k_privacy), listOf(
          toggle(SettingsRowId.LINK_PREVIEWS, S.sg_set_previews, S.sg_set_previews_sub, p.linkPreviews),
          SettingsRow.Toggle(SettingsRowId.RECEIPTS, res(S.sg_set_receipts), res(S.sg_set_receipts_sub), f.receipts) { a.setReceipts(it) },
          SettingsRow.Toggle(SettingsRowId.BLUR, res(S.sg_set_blur), res(S.sg_set_blur_sub), p.blurRadius.get() > 0) { p.blurRadius.set(if (it) BLUR_RADIUS else 0) },
        )),
        SettingsCard(res(S.sg_set_k_chats), listOf(
          toggle(SettingsRowId.AUTO_IMAGES, S.sg_set_auto_img, S.sg_set_auto_img_sub, p.acceptImages),
          toggle(SettingsRowId.DRAFTS, S.sg_set_drafts, S.sg_set_drafts_sub, p.saveDraft),
          toggle(SettingsRowId.LAST_MESSAGES, S.sg_set_last_msg, S.sg_set_last_msg_sub, p.showChatPreviews),
        )),
      ),
    )
  }

  private fun appearance(p: SettingsPrefs, a: SettingsActions) = SettingsPageModel(
    left = listOf(
      SettingsCard(res(S.sg_set_k_language), listOf(
        SettingsRow.Choice(
          SettingsRowId.LANGUAGE, res(S.sg_set_lang), res(S.sg_set_lang_sub),
          listOf(res(S.sg_set_english), res(S.sg_set_deutsch)), languageIndex(p.language.get()), locked = false
        ) { setLanguage(p, a, LANGUAGES[it]) },
      )),
      SettingsCard(res(S.sg_set_k_text), listOf(
        SettingsRow.Choice(
          SettingsRowId.TEXT_SIZE, res(S.sg_set_text_size), null,
          listOf(res(S.sg_set_small), res(S.sg_set_normal), res(S.sg_set_large)), textIndex(p.fontScale.get()), locked = false
        ) { p.fontScale.set(TEXT_SCALES[it]) },
        SettingsRow.Value(SettingsRowId.COLOURS, res(S.sg_set_colours), res(S.sg_set_colours_sub), res(S.sg_set_v_dark), lock = true),
      )),
      SettingsCard(res(S.sg_set_k_effects), listOf(
        SettingsRow.Toggle(SettingsRowId.REACTION_FX, res(S.sg_set_fx), res(S.sg_set_fx_sub), p.reactionEffects.get()) { p.reactionEffects.set(it) },
        SettingsRow.Toggle(SettingsRowId.VAULT_FX, res(S.sg_set_vault_fx), res(S.sg_set_vault_fx_sub), p.vaultAnimation.get()) { p.vaultAnimation.set(it) },
      )),
    ),
    right = listOf(SettingsCard(res(S.sg_set_k_preview), listOf(SettingsRow.Preview(p.fontScale.get())))),
  )

  /** The language of the app, the same setting for the DE / EN switch and Appearance > Language. */
  fun setLanguage(p: SettingsPrefs, a: SettingsActions, code: String) {
    if (p.language.get() == code) return
    p.language.set(code)
    a.applyLanguage(code)
  }

  private fun data(f: SettingsFacts, a: SettingsActions) = SettingsPageModel(
    left = listOf(
      SettingsCard(res(S.sg_set_k_storage), listOf(
        SettingsRow.Storage(f.storageMessages, f.storageFiles, f.storageVault),
        SettingsRow.Button(SettingsRowId.DELETE_FILES, res(S.sg_set_clear_files), res(S.sg_set_clear_files_sub), res(S.sg_set_delete), danger = false, enabled = true) { a.confirm(SettingsSheet.DELETE_FILES) },
      )),
      SettingsCard(res(S.sg_set_k_files), listOf(
        SettingsRow.Value(SettingsRowId.ENCRYPT_FILES, res(S.sg_set_enc_files), res(S.sg_set_enc_files_sub), res(S.sg_set_always_on), lock = true),
        SettingsRow.Value(SettingsRowId.VAULT_FOLDERS, res(S.sg_set_vault_file), res(S.sg_set_vault_file_sub), res(S.sg_set_encrypted), lock = true),
      )),
    ),
    right = listOf(
      SettingsCard(res(S.sg_set_k_database), buildList {
        add(SettingsRow.Value(SettingsRowId.DB_ENCRYPTION, res(S.sg_set_db_enc), res(if (f.keyStored) S.sg_set_db_enc_sub else S.sg_set_db_enc_sub_entered), res(S.sg_set_encrypted), lock = true))
        if (f.exportAllowed) add(SettingsRow.Button(SettingsRowId.EXPORT, res(S.sg_set_export), res(S.sg_set_export_sub), res(S.sg_set_export_btn), danger = false, enabled = true) { a.export() })
        add(SettingsRow.Button(SettingsRowId.IMPORT, res(S.sg_set_import), res(S.sg_set_import_sub), res(S.sg_set_import_btn), danger = false, enabled = true) { a.confirm(SettingsSheet.IMPORT) })
      }),
      SettingsCard(res(S.sg_set_k_delete), listOf(
        SettingsRow.Button(SettingsRowId.DELETE_ALL, res(S.sg_set_wipe), res(S.sg_set_wipe_sub), res(S.sg_set_wipe_btn), danger = true, enabled = true) { a.confirm(SettingsSheet.DELETE_ALL) },
      )),
    ),
  )

  private fun about(f: SettingsFacts, a: SettingsActions) = SettingsPageModel(
    left = listOf(
      SettingsCard(res(S.sg_set_k_simplego), listOf(SettingsRow.About(f.version, f.build, f.upstreamVersion))),
      SettingsCard(res(S.sg_set_k_laptop), listOf(
        SettingsRow.Value(SettingsRowId.ACTIVATED, res(S.sg_set_activated), res(S.sg_set_activated_sub), f.activated),
        // there is no update check yet: the installed build, without a status dot
        SettingsRow.Value(SettingsRowId.UPDATES, res(S.sg_set_updates), res(S.sg_set_updates_sub), raw(f.build)),
      )),
    ),
    right = listOf(
      SettingsCard(res(S.sg_set_k_help), buildList {
        if (f.support != null) add(SettingsRow.Button(SettingsRowId.HELP_SUPPORT, raw(f.support), res(S.sg_set_support_sub), res(S.sg_set_open_chat), danger = false, enabled = true) { a.openSupport() })
        add(SettingsRow.Button(SettingsRowId.SOURCE, res(S.sg_set_source), res(S.sg_set_source_sub), res(S.sg_set_show), danger = false, enabled = true) { a.showSource() })
      }),
    ),
  )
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
