package chat.simplex.app

import chat.simplex.common.model.SMPServerSubs
import chat.simplex.common.views.chatlist.*
import chat.simplex.common.views.chatlist.GoAction.*
import chat.simplex.common.views.chatlist.SentinelShieldState.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The gestures of the GO button (Briefing B13b, 4.3) and the connection state for B14. Made-up times and distances. */
class SentinelDockTest {
  private fun go() = GoGestures()

  @Test
  fun firstTapOpensTheMenuAtOnce() {
    val g = go()
    g.down(1000, boardOpen = false)
    assertEquals(TOGGLE_MENU, g.up(1080, boardOpen = false))
  }

  @Test
  fun tapWithABoardOpenClosesIt() {
    val g = go()
    g.down(1000, boardOpen = true)
    assertEquals(CLOSE_BOARD, g.up(1080, boardOpen = true))
  }

  @Test
  fun secondTapWithin280msLocks() {
    val g = go()
    g.down(1000, false)
    assertEquals(TOGGLE_MENU, g.up(1060, false))
    g.down(1200, false)
    assertEquals(LOCK, g.up(1300, false))
  }

  @Test
  fun secondTapAfter280msIsANewTap() {
    val g = go()
    g.down(1000, false)
    g.up(1060, false)
    g.down(1300, false)
    assertEquals(TOGGLE_MENU, g.up(1360, false))
  }

  @Test
  fun holdOpensTheSecurityCentreAfterTwoSeconds() {
    val g = go()
    g.down(1000, false)
    assertEquals(NONE, g.holdDue(2999))
    assertEquals(SECURITY_CENTRE, g.holdDue(3000))
    assertEquals(NONE, g.up(3500, false))
  }

  @Test
  fun noHoldWhileABoardIsOpen() {
    val g = go()
    g.down(1000, boardOpen = true)
    assertEquals(NONE, g.holdDue(3000))
  }

  @Test
  fun dragRightPastTheThresholdOpensTheScanner() {
    val g = go()
    g.down(1000, false)
    g.move(5f, 0f)
    assertFalse(g.dragging)
    g.move(71f, 3f)
    assertTrue(g.dragging)
    assertEquals(GoAxis.X, g.axis)
    assertEquals(71f, g.stretch)
    assertEquals(NONE, g.holdDue(3000))
    assertEquals(SCAN, g.up(1500, false))
  }

  @Test
  fun dragLeftPastTheThresholdCreatesALink() {
    val g = go()
    g.down(1000, false)
    g.move(-90f, 0f)
    assertEquals(LINK, g.up(1500, false))
  }

  @Test
  fun dragDownPastTheThresholdOpensSearch() {
    val g = go()
    g.down(1000, false)
    g.move(2f, 33f)
    assertEquals(GoAxis.Y, g.axis)
    assertEquals(SEARCH, g.up(1500, false))
  }

  @Test
  fun belowTheThresholdNothingHappens() {
    val g = go()
    g.down(1000, false)
    g.move(69f, 0f)
    assertEquals(NONE, g.up(1500, false))
    g.down(2000, false)
    g.move(0f, 30f)
    assertEquals(NONE, g.up(2500, false))
  }

  @Test
  fun stretchStopsAt150dpWithTheRubberBandBeyond160() {
    val g = go()
    g.down(1000, false)
    g.move(260f, 0f)
    assertEquals(190f, g.dragX)
    assertEquals(150f, g.stretch)
  }

  @Test
  fun axisStaysOnceChosen() {
    val g = go()
    g.down(1000, false)
    g.move(0f, 20f)
    g.move(100f, 20f)
    assertEquals(GoAxis.Y, g.axis)
    assertEquals(0f, g.stretch)
  }

  @Test
  fun noDragWhileABoardIsOpen() {
    val g = go()
    g.down(1000, boardOpen = true)
    g.move(120f, 0f)
    assertFalse(g.dragging)
    assertEquals(CLOSE_BOARD, g.up(1200, boardOpen = true))
  }

  @Test
  fun aDragIsNotTheFirstTapOfADoubleTap() {
    val g = go()
    g.down(1000, false)
    g.move(0f, 40f)
    assertEquals(SEARCH, g.up(1100, false))
    g.down(1200, true)
    assertEquals(CLOSE_BOARD, g.up(1250, true))
  }

  @Test
  fun cancelledTouchDoesNothing() {
    val g = go()
    g.down(1000, false)
    g.cancel()
    assertEquals(NONE, g.holdDue(3000))
    assertEquals(NONE, g.up(3100, false))
  }

  private fun subs(active: Int, pending: Int) = SMPServerSubs(ssActive = active, ssPending = pending)

  @Test
  fun connectionStateFromTheIndicatorData() {
    assertEquals(CONNECTED, sentinelShieldState(true, false, true, subs(3, 0), hasSess = true))
    assertEquals(CONNECTED, sentinelShieldState(true, false, true, subs(0, 0), hasSess = true))
    assertEquals(CONNECTING, sentinelShieldState(null, false, true, subs(0, 0), hasSess = false))
    assertEquals(CONNECTING, sentinelShieldState(true, false, true, subs(0, 2), hasSess = true))
    assertEquals(NO_CONNECTION, sentinelShieldState(false, false, true, subs(3, 0), hasSess = true))
    assertEquals(NO_CONNECTION, sentinelShieldState(true, true, true, subs(3, 0), hasSess = true))
    assertEquals(NO_CONNECTION, sentinelShieldState(true, false, false, subs(3, 0), hasSess = true))
    assertEquals(NO_CONNECTION, sentinelShieldState(true, false, true, subs(0, 2), hasSess = false))
  }
}
