package chat.simplex.common.views.chatlist

import chat.simplex.common.model.SMPServerSubs

/** What a gesture on the Start segment of the dock does. */
enum class SentinelStartAction { NONE, OPEN_MENU, LOCK, OPEN_SECURITY_CENTRE }

/**
 * SENTINEL X: the gesture decision of the Start segment, from the times of the touches alone.
 *
 * - Tap (released within [tapMaxMs]): opens the Start menu, but only once [doubleTapMs] passed
 *   without a second touch.
 * - Double tap (a second touch within [doubleTapMs] after a tap): locks at once, on the second
 *   touch.
 * - Hold ([holdMs]): opens the security centre when the time is reached, while the finger is
 *   still down.
 * - Early release (after [tapMaxMs], before [holdMs]): nothing; the hold is cancelled.
 *
 * The caller reports [down] and [up] with the event times and calls [tick] when a timer ends:
 * [holdMs] after the touch and just after [doubleTapMs] after a tap.
 */
class SentinelStartGestures(
  val tapMaxMs: Long = 400,
  val doubleTapMs: Long = 300,
  val holdMs: Long = 2000,
) {
  private var downAt: Long? = null
  private var tapUpAt: Long? = null
  private var holdFired = false

  /** A finger is down and the hold has not fired yet: the ring runs. */
  val holding: Boolean get() = downAt != null && !holdFired

  /** A tap waits for the end of the double tap time. */
  val tapPending: Boolean get() = tapUpAt != null

  fun down(now: Long): SentinelStartAction {
    val tap = tapUpAt
    tapUpAt = null
    if (tap != null && now - tap <= doubleTapMs) {
      downAt = null
      holdFired = false
      return SentinelStartAction.LOCK
    }
    downAt = now
    holdFired = false
    // A tap whose timer has not run yet, followed by a later touch: the tap still opens the menu
    return if (tap != null) SentinelStartAction.OPEN_MENU else SentinelStartAction.NONE
  }

  fun up(now: Long): SentinelStartAction {
    val d = downAt ?: return SentinelStartAction.NONE
    downAt = null
    if (holdFired) return SentinelStartAction.NONE
    if (now - d >= holdMs) {
      holdFired = true
      return SentinelStartAction.OPEN_SECURITY_CENTRE
    }
    if (now - d <= tapMaxMs) tapUpAt = now
    return SentinelStartAction.NONE
  }

  fun tick(now: Long): SentinelStartAction {
    val d = downAt
    if (d != null && !holdFired && now - d >= holdMs) {
      holdFired = true
      return SentinelStartAction.OPEN_SECURITY_CENTRE
    }
    val tap = tapUpAt
    if (d == null && tap != null && now - tap > doubleTapMs) {
      tapUpAt = null
      return SentinelStartAction.OPEN_MENU
    }
    return SentinelStartAction.NONE
  }

  /** The touch was taken over (for example by a scroll): nothing happens. */
  fun cancel() {
    downAt = null
    tapUpAt = null
    holdFired = false
  }
}

/** The state of the "Sicher" segment and of the security centre. */
enum class SentinelShieldState { CONNECTED, CONNECTING, NO_CONNECTION }

/**
 * The shield from the same data as the upstream subscription indicator
 * ([subscriptionStatusColorAndPercentage]) plus the state of the chat and of the server check
 * of Briefing 08.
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
