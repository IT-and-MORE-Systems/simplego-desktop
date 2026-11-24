package chat.simplex.common.views.chatlist

import chat.simplex.common.model.SMPServerSubs
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What a gesture on the GO button does (Briefing B13b, 4.3). */
enum class GoAction { NONE, TOGGLE_MENU, CLOSE_BOARD, LOCK, SECURITY_CENTRE, SEARCH, SCAN, LINK }

/** The direction a drag on the GO button locked to after the first [GoGestures.slopDp]. */
enum class GoAxis { NONE, X, Y }

/**
 * SimpleGo: the gesture decision of the GO button, from the times and the drag distances (dp)
 * alone, as in the approved design (Main.dc.html):
 *
 * - Tap: the menu board slides up, or a tap with another board open closes it. The first tap
 *   acts at once.
 * - Double tap (a second tap within [doubleTapMs]): back to the calculator (locks).
 * - Hold ([holdMs], without a drag, no board open): the security centre.
 * - Drag right or left: the button stretches up to [maxStretchDp]; released past [sideDp]: QR
 *   scanner (right) or one-time link (left). Drag down past [downDp]: search. Below a threshold
 *   nothing happens and the button springs back. Drags start only without an open board.
 *
 * The caller reports [down], [move] (distance from the touch), [up] with the event times and
 * calls [holdDue] when [holdMs] has passed since the touch.
 */
class GoGestures(
  val doubleTapMs: Long = 280,
  val holdMs: Long = 2000,
  val slopDp: Float = 10f,
  val sideDp: Float = 70f,
  val downDp: Float = 32f,
  val maxStretchDp: Float = 150f,
) {
  private var downAt: Long? = null
  private var holdFired = false
  private var dragAllowed = false
  private var lastTapAt: Long? = null

  var axis: GoAxis = GoAxis.NONE
    private set
  /** The horizontal drag with the rubber band of the design (beyond 160 dp only 30 %), signed. */
  var dragX: Float = 0f
    private set
  /** The downward drag, never negative. */
  var dragDown: Float = 0f
    private set

  val dragging: Boolean get() = axis != GoAxis.NONE

  /** How far the button stretches sideways, 0 to [maxStretchDp]. */
  val stretch: Float get() = if (axis == GoAxis.X) min(abs(dragX), maxStretchDp) else 0f

  fun down(now: Long, boardOpen: Boolean) {
    downAt = now
    holdFired = false
    dragAllowed = !boardOpen
    resetDrag()
  }

  fun move(dx: Float, dy: Float) {
    if (downAt == null || !dragAllowed || holdFired) return
    if (axis == GoAxis.NONE) {
      if (max(abs(dx), abs(dy)) < slopDp) return
      axis = if (abs(dx) > abs(dy)) GoAxis.X else GoAxis.Y
    }
    if (axis == GoAxis.Y) {
      dragDown = max(0f, dy)
    } else {
      val a = abs(dx)
      val v = if (a < 160f) a else 160f + (a - 160f) * 0.3f
      dragX = if (dx < 0) -v else v
    }
  }

  fun holdDue(now: Long): GoAction {
    val d = downAt ?: return GoAction.NONE
    if (holdFired || dragging || !dragAllowed || now - d < holdMs) return GoAction.NONE
    holdFired = true
    lastTapAt = null
    return GoAction.SECURITY_CENTRE
  }

  fun up(now: Long, boardOpen: Boolean): GoAction {
    downAt ?: return GoAction.NONE
    downAt = null
    if (holdFired) {
      resetDrag()
      return GoAction.NONE
    }
    if (dragging) {
      val action = when {
        axis == GoAxis.Y && dragDown > downDp -> GoAction.SEARCH
        axis == GoAxis.X && dragX > sideDp -> GoAction.SCAN
        axis == GoAxis.X && dragX < -sideDp -> GoAction.LINK
        else -> GoAction.NONE
      }
      resetDrag()
      lastTapAt = null
      return action
    }
    val last = lastTapAt
    if (last != null && now - last <= doubleTapMs) {
      lastTapAt = null
      return GoAction.LOCK
    }
    lastTapAt = now
    return if (boardOpen) GoAction.CLOSE_BOARD else GoAction.TOGGLE_MENU
  }

  /** The touch was taken over: nothing happens, the button springs back. */
  fun cancel() {
    downAt = null
    holdFired = false
    resetDrag()
  }

  private fun resetDrag() {
    axis = GoAxis.NONE
    dragX = 0f
    dragDown = 0f
  }
}

/** The state of the security centre (B14). */
enum class SentinelShieldState { CONNECTED, CONNECTING, NO_CONNECTION }

/**
 * The connection state from the same data as the upstream subscription indicator
 * ([subscriptionStatusColorAndPercentage]) plus the state of the chat and of the server check
 * of Briefing 08. Used by the security centre (B14).
 *
 * - No connection: the chat is stopped, the server check failed, the phone is offline, or
 *   there are subscriptions but no session to a server.
 * - Connecting: the chat is starting, no data yet, or sessions are open but no subscription is
 *   active yet.
 * - Connected: a session is open and at least one subscription is active, or there is nothing
 *   to subscribe.
 */
fun sentinelShieldState(
  chatRunning: Boolean?,
  checkFailed: Boolean,
  online: Boolean,
  subs: SMPServerSubs,
  hasSess: Boolean,
): SentinelShieldState = when {
  chatRunning == false || checkFailed -> SentinelShieldState.NO_CONNECTION
  chatRunning == null -> SentinelShieldState.CONNECTING
  !online -> SentinelShieldState.NO_CONNECTION
  hasSess && (subs.ssActive > 0 || subs.total == 0) -> SentinelShieldState.CONNECTED
  hasSess -> SentinelShieldState.CONNECTING
  subs.total == 0 -> SentinelShieldState.CONNECTING
  else -> SentinelShieldState.NO_CONNECTION
}
