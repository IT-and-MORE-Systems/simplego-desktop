package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.model.Chat
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.views.chatlist.GoAction
import chat.simplex.common.views.chatlist.GoAxis
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * SimpleGo: the sizes of the desktop main window (main-window-desktop-v1.dc.html), in dp. The
 * window is drawn for 1280 x 800 and larger; the pane takes the rest of the width.
 */
object MainLayout {
  const val SIDEBAR_EXPANDED = 360f
  const val SIDEBAR_COLLAPSED = 88f
  const val DOCK_HEIGHT = 100f
  const val HEADER_HEIGHT = 72f
  const val ROW_HEIGHT = 72f
  const val PANE_PADDING = 32f

  fun sidebarWidth(collapsed: Boolean): Float = if (collapsed) SIDEBAR_COLLAPSED else SIDEBAR_EXPANDED

  /** Where the list starts: below the segments, or under the toggle when collapsed. */
  fun listTop(collapsed: Boolean): Float = if (collapsed) 72f else 128f

  /**
   * The content of the pane (messages, composer, the vault's open note): the pane's width with
   * 32 dp on each side (Briefing Desktop 13, section 5; before, a centred column of 760).
   */
  fun columnWidth(paneWidth: Float): Float = paneWidth - 2 * PANE_PADDING

  /** Bubbles take at most 70 % of the pane. */
  fun bubbleMax(paneWidth: Float): Float = (paneWidth * 0.7f).roundToInt().toFloat()
}

/** Where the GO button sits in the dock and how big it is; all in dp from the window's left and bottom. */
data class GoGeometry(val left: Float, val width: Float, val size: Float, val bottom: Float, val border: Float, val font: Float)

object GoLayout {
  /** The outer glow of the button, fixed: 8 dp at 22 % gold, also while it is dragged. */
  const val GLOW = 8f
  const val GLOW_ALPHA = 0.22f

  /** The chevrons sit 44 dp left and 10 dp right of the button's edge. */
  const val CHEVRON_LEFT = 44f
  const val CHEVRON_RIGHT = 10f

  fun size(collapsed: Boolean): Float = if (collapsed) 48f else 56f

  fun chevronLeft(sidebarWidth: Float, size: Float): Float = sidebarWidth / 2 - size / 2 - CHEVRON_LEFT

  fun chevronRight(sidebarWidth: Float, size: Float): Float = sidebarWidth / 2 + size / 2 + CHEVRON_RIGHT

  /**
   * Whether the button at rest, with its glow, stays inside the dock: below the dock's top line and
   * left of the sidebar's right edge (its 1 dp line included).
   */
  fun glowInsideDock(sidebarWidth: Float, collapsed: Boolean): Boolean {
    val g = geometry(sidebarWidth, collapsed, GoAxis.NONE, 0f, 0f)
    val top = MainLayout.DOCK_HEIGHT - g.bottom - g.size
    return top - GLOW >= 1f && g.left + g.width + GLOW <= sidebarWidth - 1f && g.left - GLOW >= 0f && g.bottom - GLOW >= 0f
  }

  /**
   * The button in a sidebar [sidebarWidth] wide: centred in the dock; it stretches by [stretch] to
   * the side it is dragged to. A left drag stops 12 dp from the window edge and grows to the right
   * from there, so that the collapsed button stays in the window.
   */
  fun geometry(sidebarWidth: Float, collapsed: Boolean, axis: GoAxis, dragX: Float, stretch: Float): GoGeometry {
    val size = size(collapsed)
    val centre = sidebarWidth / 2
    val left = if (axis == GoAxis.X && dragX < 0) max(12f, centre - size / 2 - stretch) else centre - size / 2
    return GoGeometry(
      left = left,
      width = size + stretch,
      size = size,
      bottom = (MainLayout.DOCK_HEIGHT - size) / 2,
      border = if (collapsed) 2f else 2.5f,
      font = if (collapsed) 16f else 20f,
    )
  }

  /** The centre of the gold wave: the button's centre, or 70 dp to the side for the side drags. */
  fun waveX(collapsed: Boolean, action: GoAction): Float {
    val c = MainLayout.sidebarWidth(collapsed) / 2
    return when (action) {
      GoAction.SCAN -> c + 70f
      GoAction.LINK -> max(44f, c - 70f)
      else -> c
    }
  }
}

/** The boards over the conversation pane; the menu is separate and can stay open below them. */
enum class MainBoard { NONE, SECURITY, SEARCH, PASTE, LINK }

/**
 * What Esc closes, in this order: the reaction picker; in the vault, while no board and no menu
 * lies over it, its sheet and then the open note; in the settings, likewise, their sheet; a board,
 * the menu, the attachment tray (the vault's tray too); last, when nothing lies over the pane, the
 * settings go back to the chats.
 */
enum class EscTarget { PICKER, VAULT_SHEET, VAULT_NOTE, SETTINGS_SHEET, BOARD, MENU, TRAY, SETTINGS, NOTHING }

object MainEsc {
  fun target(
    picker: Boolean, calculator: Boolean, board: MainBoard, menu: Boolean, tray: Boolean,
    vaultSheet: Boolean = false, vaultNote: Boolean = false,
    settings: Boolean = false, settingsSheet: Boolean = false,
  ): EscTarget = when {
    picker -> EscTarget.PICKER
    calculator -> EscTarget.NOTHING
    vaultSheet && board == MainBoard.NONE && !menu -> EscTarget.VAULT_SHEET
    vaultNote && board == MainBoard.NONE && !menu -> EscTarget.VAULT_NOTE
    settingsSheet && board == MainBoard.NONE && !menu -> EscTarget.SETTINGS_SHEET
    board != MainBoard.NONE -> EscTarget.BOARD
    menu -> EscTarget.MENU
    tray -> EscTarget.TRAY
    settings -> EscTarget.SETTINGS
    else -> EscTarget.NOTHING
  }
}

/**
 * The day labels of a conversation: one before the first item of each day. An item without a valid
 * date (upstream's chat banner carries the epoch) gets none, so the first label comes with the first
 * dated item.
 */
object DayLabels {
  fun hasDate(ts: Instant): Boolean = ts.epochSeconds > 0

  /** For each item's timestamp, the label to show before it, or null. */
  fun labels(timestamps: List<Instant>, zone: TimeZone): List<LocalDate?> {
    var day: LocalDate? = null
    return timestamps.map { t ->
      if (!hasDate(t)) return@map null
      val d = t.toLocalDateTime(zone).date
      if (d == day) null else d.also { day = it }
    }
  }
}

/**
 * The open chat across a change of state: a pending connection (chat id `:<connection id>`) is
 * removed from the chat list when it becomes a contact, for example when the support accepts. The
 * contact that now has that connection takes its place, so the pane stays open on it.
 */
object OpenChat {
  fun replacement(openId: String, chats: List<Chat>): Chat? =
    if (!openId.startsWith(":")) null
    else chats.firstOrNull { (it.chatInfo as? ChatInfo.Direct)?.contact?.activeConn?.id == openId }
}

/**
 * Loading older messages: only a chat with messages loads them. A pending link (or a chat upstream
 * cannot read) has none, and the loaded messages are still the previous chat's while it is open.
 */
object MainOlder {
  fun loads(cInfo: ChatInfo): Boolean = cInfo !is ChatInfo.ContactConnection && cInfo !is ChatInfo.InvalidJSON
}

/** The waiting card of a chat whose contact is not connected yet. */
enum class WaitingCard {
  /** A contact prepared from a short link: nothing is sent until "Verbinden". */
  INVITATION,
  /** The support before it accepted, as in the design. */
  SUPPORT,
  /** Any other contact that has not accepted the invitation yet. */
  CONTACT,
}

object MainWaiting {
  /**
   * [prepared]: upstream prepared the contact from a short link and waits for the user to connect.
   * [connectionId] is the chat's connection, [supportConnectionId] the one the support request recorded.
   */
  fun card(pending: Boolean, prepared: Boolean, connectionId: Long?, supportConnectionId: Long?): WaitingCard? = when {
    prepared -> WaitingCard.INVITATION
    !pending -> null
    connectionId != null && connectionId == supportConnectionId -> WaitingCard.SUPPORT
    else -> WaitingCard.CONTACT
  }
}

/**
 * Following the newest message: while the view is at the bottom, it stays there when messages
 * arrive; scrolled up, it keeps its place and the new messages are counted for the button above the
 * composer. A message the user sends always brings the view down.
 */
object MainFollow {
  /** At the newest message: the first item of the reversed list, scrolled by at most [slackPx]. */
  fun atBottom(index: Int, offsetPx: Int, slackPx: Int): Boolean = index == 0 && offsetPx <= slackPx

  /** [received] and [sent] items arrived: whether the view moves to the newest, and the new count of unseen messages. */
  fun arrived(pinned: Boolean, unseen: Int, received: Int, sent: Int): Pair<Boolean, Int> =
    if (pinned || sent > 0) true to 0 else false to unseen + received
}

/** The segments of the sidebar. */
enum class SidebarFilter { ALL, CONTACTS, VAULT }

object SidebarRows {
  /**
   * The rows for [filter]: "All" every chat, "Contacts" the contacts. The vault (the private notes)
   * is not a chat and never a row (Briefing Desktop 13, section 4.1); "Vault" gives the private
   * notes, which open the vault in the pane. The order of the chats is kept.
   */
  fun <T> rows(chats: List<T>, filter: SidebarFilter, isVault: (T) -> Boolean, isContact: (T) -> Boolean): List<T> {
    val others = chats.filterNot(isVault)
    return when (filter) {
      SidebarFilter.ALL -> others
      SidebarFilter.CONTACTS -> others.filter(isContact)
      SidebarFilter.VAULT -> chats.filter(isVault)
    }
  }

  fun selected(rowId: String, openChatId: String?): Boolean = openChatId != null && rowId == openChatId
}

/**
 * The settings of the main window in the app's settings file (not the database): whether the
 * sidebar is collapsed, whether reactions play their effect, whether the vault plays its opening,
 * the desktop's lock settings and whether notifications are shown.
 */
class MainWindowSettings(
  private val read: (String, Boolean) -> Boolean,
  private val write: (String, Boolean) -> Unit,
  private val readInt: (String, Int) -> Int = { _, d -> d },
  private val writeInt: (String, Int) -> Unit = { _, _ -> },
  private val has: (String) -> Boolean = { false },
) {
  var sidebarCollapsed: Boolean
    get() = read(SIDEBAR_COLLAPSED, false)
    set(value) = write(SIDEBAR_COLLAPSED, value)

  var reactionEffects: Boolean
    get() = read(REACTION_EFFECTS, true)
    set(value) = write(REACTION_EFFECTS, value)

  /** "Tresor-Animation": the lock opens each time the vault is opened. */
  var vaultAnimation: Boolean
    get() = read(VAULT_ANIMATION, true)
    set(value) = write(VAULT_ANIMATION, value)

  /** Lock after inactivity, minutes; 0 never (Settings > Privacy and lock). */
  var lockAfter: Int
    get() = readInt(LOCK_AFTER, SettingsRows.LOCK_DEFAULT)
    set(value) = writeInt(LOCK_AFTER, value)

  /**
   * Once per install (Briefing Desktop 15, section 5b): an install that still has the old default
   * of the lock after inactivity, 15 minutes never chosen by the user, moves to Never. The value is
   * stored only when the user picks one, so an install without a stored value has the old default;
   * a stored value is the user's choice and stays.
   */
  fun moveLockDefaultToNever() {
    if (read(LOCK_DEFAULT_MOVED, false)) return
    if (!has(LOCK_AFTER)) writeInt(LOCK_AFTER, 0)
    write(LOCK_DEFAULT_MOVED, true)
  }

  /** Lock when the lid closes or the screen locks. */
  var lockOnLid: Boolean
    get() = read(LOCK_ON_LID, true)
    set(value) = write(LOCK_ON_LID, value)

  /** "Show message status": off, a sent message shows no ticks. */
  var messageStatus: Boolean
    get() = read(MESSAGE_STATUS, true)
    set(value) = write(MESSAGE_STATUS, value)

  /** "Show notifications": off, the desktop shows no notification of a message. */
  var notificationsShown: Boolean
    get() = read(NOTIFICATIONS_SHOWN, true)
    set(value) = write(NOTIFICATIONS_SHOWN, value)

  companion object {
    const val LOCK_AFTER = "SimpleGoLockAfterMinutes"
    const val LOCK_DEFAULT_MOVED = "SimpleGoLockDefaultNever"
    const val LOCK_ON_LID = "SimpleGoLockOnLid"
    const val NOTIFICATIONS_SHOWN = "SimpleGoNotificationsShown"
    const val MESSAGE_STATUS = "SimpleGoShowMessageStatus"
    const val SIDEBAR_COLLAPSED = "SimpleGoSidebarCollapsed"
    const val REACTION_EFFECTS = "SimpleGoReactionEffects"
    const val VAULT_ANIMATION = "SimpleGoVaultAnimation"
  }
}
