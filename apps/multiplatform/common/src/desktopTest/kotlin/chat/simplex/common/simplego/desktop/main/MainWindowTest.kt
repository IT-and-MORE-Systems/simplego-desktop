package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.views.chatlist.GoAction
import chat.simplex.common.views.chatlist.GoAxis
import chat.simplex.common.views.chatlist.GoGestures
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import chat.simplex.common.model.Chat
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.Connection
import chat.simplex.common.model.Contact
import chat.simplex.common.model.PendingContactConnection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainWindowTest {
  // The gestures of the GO button: the phone's decision (SentinelDockLogic) with the mouse, in both sidebar states

  private fun click(g: GoGestures, at: Long, boardOpen: Boolean = false): GoAction {
    g.down(at, boardOpen)
    return g.up(at + 60, boardOpen)
  }

  private fun drag(g: GoGestures, dx: Float, dy: Float): GoAction {
    g.down(0, false)
    g.move(dx / 2, dy / 2)
    g.move(dx, dy)
    return g.up(400, false)
  }

  @Test
  fun clickOpensTheMenuAndAClickWithABoardClosesIt() {
    for (collapsed in listOf(false, true)) {
      val g = GoGestures()
      assertEquals(GoAction.TOGGLE_MENU, click(g, 0), "collapsed=$collapsed")
      assertEquals(GoAction.CLOSE_BOARD, click(g, 5_000, boardOpen = true), "collapsed=$collapsed")
    }
  }

  @Test
  fun aSecondClickWithin280MsOpensTheCalculator() {
    val g = GoGestures()
    assertEquals(GoAction.TOGGLE_MENU, click(g, 0))
    assertEquals(GoAction.LOCK, click(g, 200))
    val late = GoGestures()
    click(late, 0)
    assertEquals(GoAction.TOGGLE_MENU, click(late, 400))
  }

  @Test
  fun holdingTwoSecondsOpensTheSecurityCentreOnce() {
    val g = GoGestures()
    g.down(0, false)
    assertEquals(GoAction.NONE, g.holdDue(1_999))
    assertEquals(GoAction.SECURITY_CENTRE, g.holdDue(2_000))
    assertEquals(GoAction.NONE, g.up(2_100, true))
    val open = GoGestures()
    open.down(0, boardOpen = true)
    assertEquals(GoAction.NONE, open.holdDue(2_000))
  }

  @Test
  fun theThreeDragsAndTheirThresholds() {
    assertEquals(GoAction.SEARCH, drag(GoGestures(), 0f, 33f))
    assertEquals(GoAction.NONE, drag(GoGestures(), 0f, 32f))
    assertEquals(GoAction.SCAN, drag(GoGestures(), 71f, 0f))
    assertEquals(GoAction.NONE, drag(GoGestures(), 70f, 0f))
    assertEquals(GoAction.LINK, drag(GoGestures(), -71f, 0f))
    assertEquals(GoAction.NONE, drag(GoGestures(), -70f, 0f))
    // up is not a gesture
    assertEquals(GoAction.NONE, drag(GoGestures(), 0f, -120f))
  }

  @Test
  fun theButtonStretchesToTheDraggedSideInBothSidebarStates() {
    // expanded: centred at 180, 56 wide
    val rest = GoLayout.geometry(360f, false, GoAxis.NONE, 0f, 0f)
    assertEquals(GoGeometry(152f, 56f, 56f, 22f, 2.5f, 20f), rest)
    assertEquals(152f, GoLayout.geometry(360f, false, GoAxis.X, 120f, 120f).left)
    assertEquals(176f, GoLayout.geometry(360f, false, GoAxis.X, 120f, 120f).width)
    assertEquals(32f, GoLayout.geometry(360f, false, GoAxis.X, -120f, 120f).left)
    // collapsed: centred at 44, 48 wide; a left drag stops 12 dp from the edge and grows to the right
    val small = GoLayout.geometry(88f, true, GoAxis.NONE, 0f, 0f)
    assertEquals(GoGeometry(20f, 48f, 48f, 26f, 2f, 16f), small)
    val left = GoLayout.geometry(88f, true, GoAxis.X, -150f, 150f)
    assertEquals(12f, left.left)
    assertEquals(198f, left.width)
    assertEquals(20f, GoLayout.geometry(88f, true, GoAxis.X, 150f, 150f).left)
  }

  @Test
  fun theButtonIsSmallerAndItsGlowStaysInsideTheDock() {
    assertEquals(56f, GoLayout.size(false))
    assertEquals(48f, GoLayout.size(true))
    assertEquals(8f, GoLayout.GLOW)
    assertEquals(0.22f, GoLayout.GLOW_ALPHA)
    assertTrue(GoLayout.glowInsideDock(MainLayout.SIDEBAR_EXPANDED, false))
    assertTrue(GoLayout.glowInsideDock(MainLayout.SIDEBAR_COLLAPSED, true))
    // the chevrons: 44 dp left and 10 dp right of the button's edge
    assertEquals(108f, GoLayout.chevronLeft(360f, 56f))
    assertEquals(218f, GoLayout.chevronRight(360f, 56f))
  }

  @Test
  fun theWaveStartsAtTheButtonOrAtTheStretchedEnd() {
    assertEquals(180f, GoLayout.waveX(false, GoAction.SEARCH))
    assertEquals(250f, GoLayout.waveX(false, GoAction.SCAN))
    assertEquals(110f, GoLayout.waveX(false, GoAction.LINK))
    assertEquals(44f, GoLayout.waveX(true, GoAction.LINK))
    assertEquals(114f, GoLayout.waveX(true, GoAction.SCAN))
  }

  // The sidebar

  @Test
  fun theSidebarStateIsKeptInTheSettings() {
    val store = HashMap<String, Boolean>()
    val settings = MainWindowSettings({ k, d -> store[k] ?: d }, { k, v -> store[k] = v })
    assertFalse(settings.sidebarCollapsed)
    assertTrue(settings.reactionEffects)
    settings.sidebarCollapsed = true
    settings.reactionEffects = false
    val again = MainWindowSettings({ k, d -> store[k] ?: d }, { k, v -> store[k] = v })
    assertTrue(again.sidebarCollapsed)
    assertFalse(again.reactionEffects)
    assertEquals(mapOf(MainWindowSettings.SIDEBAR_COLLAPSED to true, MainWindowSettings.REACTION_EFFECTS to false), store)
  }

  @Test
  fun theSidebarSizes() {
    assertEquals(360f, MainLayout.sidebarWidth(false))
    assertEquals(88f, MainLayout.sidebarWidth(true))
    assertEquals(128f, MainLayout.listTop(false))
    assertEquals(72f, MainLayout.listTop(true))
    // full width: the pane less 32 on each side, bubbles at most 70 % of the pane
    assertEquals(856f, MainLayout.columnWidth(1280f - 360f))
    assertEquals(1128f, MainLayout.columnWidth(1280f - 88f))
    assertEquals(1496f, MainLayout.columnWidth(1920f - 360f))
    assertEquals(644f, MainLayout.bubbleMax(920f))
    assertEquals(1092f, MainLayout.bubbleMax(1560f))
  }

  @Test
  fun rowsPerFilterAndTheSelectedRow() {
    val chats = listOf("vault", "anna", "group", "ben")
    val isVault = { c: String -> c == "vault" }
    val isContact = { c: String -> c != "group" }
    // the vault is not a chat: never under All or Contacts
    assertEquals(listOf("anna", "group", "ben"), SidebarRows.rows(chats, SidebarFilter.ALL, isVault, isContact))
    assertEquals(listOf("anna", "ben"), SidebarRows.rows(chats, SidebarFilter.CONTACTS, isVault, isContact))
    assertEquals(listOf("vault"), SidebarRows.rows(chats, SidebarFilter.VAULT, isVault, isContact))
    assertTrue(SidebarRows.selected("@1", "@1"))
    assertFalse(SidebarRows.selected("@1", "@2"))
    assertFalse(SidebarRows.selected("@1", null))
  }

  @Test
  fun escClosesThePickerThenTheBoardThenTheMenuThenTheTray() {
    assertEquals(EscTarget.PICKER, MainEsc.target(true, false, MainBoard.SEARCH, true, true))
    assertEquals(EscTarget.BOARD, MainEsc.target(false, false, MainBoard.SEARCH, true, true))
    assertEquals(EscTarget.MENU, MainEsc.target(false, false, MainBoard.NONE, true, true))
    assertEquals(EscTarget.TRAY, MainEsc.target(false, false, MainBoard.NONE, false, true))
    assertEquals(EscTarget.NOTHING, MainEsc.target(false, false, MainBoard.NONE, false, false))
    assertEquals(EscTarget.NOTHING, MainEsc.target(false, true, MainBoard.NONE, true, true))
  }

  // The reaction effects

  @Test
  fun particleCountsPerReaction() {
    val expected = mapOf(
      Reaction.HEART to 30, Reaction.UP to 16, Reaction.LAUGH to 56, Reaction.SMILE to 11,
      Reaction.SAD to 24, Reaction.DOWN to 10, Reaction.LAUNCH to 17, Reaction.CHECK to 3,
    )
    for ((r, n) in expected) assertEquals(n, ReactionEffects.count(r), r.name)
    val kinds = ReactionEffects.particles(Reaction.LAUNCH, 3, true, 920f, 760f).map { it.kind }
    assertEquals(ParticleKind.ROCKET, kinds.first())
    assertEquals(16, kinds.count { it == ParticleKind.STAR })
    assertEquals(3, ReactionEffects.particles(Reaction.CHECK, 3, true, 920f, 760f).count { it.kind == ParticleKind.RING })
  }

  @Test
  fun particlesFollowTheDesignsRandomSequence() {
    // seq 1: seed 58598, then the design's generator (seed * 9301 + 49297) % 233280
    var seed = 1L * 9301 + 49297
    seed = (seed * 9301 + 49297) % 233280
    val first = seed / 233280.0
    val w = (14 + 20 * first).toFloat()
    val heart = ReactionEffects.particles(Reaction.HEART, 1, false, 920f, 760f).first()
    assertEquals(w, heart.w, 0.0001f)
    assertEquals(810f, heart.y)
    // the same sequence gives the same effect, another one a different one
    assertEquals(ReactionEffects.particles(Reaction.LAUGH, 7, true, 920f, 760f), ReactionEffects.particles(Reaction.LAUGH, 7, true, 920f, 760f))
    assertTrue(ReactionEffects.particles(Reaction.LAUGH, 7, true, 920f, 760f) != ReactionEffects.particles(Reaction.LAUGH, 8, true, 920f, 760f))
    // a taller pane moves the bottom parts down with it
    assertEquals(1090f, ReactionEffects.particles(Reaction.HEART, 1, false, 920f, 760f, 1080f).first().y)
  }

  @Test
  fun everyEffectPlaysOnceAndEnds() {
    for (r in Reaction.entries) {
      val ps = ReactionEffects.particles(r, 2, true, 920f, 760f)
      val end = ParticleMotion.duration(ps)
      // the design clears the effect after 3.4 s; nothing of it starts later than that
      assertTrue(ps.all { it.delayMs < ReactionEffects.CLEAR_MS }, r.name)
      for (p in ps) {
        assertNull(if (p.delayMs > 0) ParticleMotion.frame(p, p.delayMs - 1) else null)
        val last = ParticleMotion.frame(p, end + 100)!!
        if (p.kind != ParticleKind.ROCKET) assertEquals(0f, last.alpha, 0.001f, r.name)
      }
    }
  }

  @Test
  fun theEasingIsTheCssCubicBezier() {
    assertEquals(0.5f, ParticleMotion.ease(Ease.LINEAR, 0.5f))
    // ease-in-out-like curves pass through the middle
    assertEquals(0.5f, ParticleMotion.ease(Ease(.42f, 0f, .58f, 1f), 0.5f), 0.001f)
    assertEquals(0f, ParticleMotion.ease(Ease.DEFAULT, 0f))
    assertEquals(1f, ParticleMotion.ease(Ease.DEFAULT, 1f))
    assertTrue(ParticleMotion.ease(Ease.DEFAULT, 0.3f) > 0.6f)
  }

  // The day labels: none for an item without a valid date (upstream's chat banner at the epoch)

  @Test
  fun dayLabelsSkipItemsWithoutADate() {
    val zone = TimeZone.UTC
    val banner = Instant.fromEpochSeconds(0)
    val a = Instant.parse("2026-11-24T09:00:00Z")
    val b = Instant.parse("2026-11-24T18:30:00Z")
    val c = Instant.parse("2026-11-25T08:00:00Z")
    assertEquals(
      listOf(null, LocalDate(2026, 11, 24), null, LocalDate(2026, 11, 25)),
      DayLabels.labels(listOf(banner, a, b, c), zone)
    )
    assertFalse(DayLabels.hasDate(banner))
    assertTrue(DayLabels.hasDate(a))
    assertEquals(listOf<LocalDate?>(null), DayLabels.labels(listOf(banner), zone))
  }

  // The open chat across a change of state: the contact that took over a pending connection

  @Test
  fun aPendingConnectionIsReplacedByItsContact() {
    val contact = Contact.sampleData.copy(contactId = 4, activeConn = Connection.sampleData.copy(connId = 7))
    val other = Contact.sampleData.copy(contactId = 5, activeConn = Connection.sampleData.copy(connId = 8))
    val chats = listOf(Chat(null, ChatInfo.Direct(other), emptyList()), Chat(null, ChatInfo.Direct(contact), emptyList()))
    assertEquals("@4", OpenChat.replacement(":7", chats)?.id)
    assertNull(OpenChat.replacement(":9", chats))
    // an open contact or note folder is never replaced
    assertNull(OpenChat.replacement("@4", chats))
  }

  // The waiting card by the kind of contact

  @Test
  fun theWaitingCardDependsOnTheContact() {
    assertNull(MainWaiting.card(false, false, 3, 3))
    assertEquals(WaitingCard.SUPPORT, MainWaiting.card(true, false, 3, 3))
    assertEquals(WaitingCard.CONTACT, MainWaiting.card(true, false, 4, 3))
    // before the support request recorded its connection, and for a chat without one
    assertEquals(WaitingCard.CONTACT, MainWaiting.card(true, false, 4, null))
    assertEquals(WaitingCard.CONTACT, MainWaiting.card(true, false, null, null))
    // a contact prepared from a short link waits for "Verbinden"; after it, the card for contacts
    assertEquals(WaitingCard.INVITATION, MainWaiting.card(true, true, null, 3))
    assertEquals(WaitingCard.CONTACT, MainWaiting.card(true, false, 9, 3))
  }

  // Following the newest message

  @Test
  fun newMessagesAreFollowedOnlyAtTheBottom() {
    assertTrue(MainFollow.atBottom(0, 0, 24))
    assertTrue(MainFollow.atBottom(0, 20, 24))
    assertFalse(MainFollow.atBottom(0, 40, 24))
    assertFalse(MainFollow.atBottom(3, 0, 24))
    // at the bottom: the view follows, nothing is counted
    assertEquals(true to 0, MainFollow.arrived(pinned = true, unseen = 0, received = 2, sent = 0))
    // scrolled up: the place stays, the new messages are counted
    assertEquals(false to 2, MainFollow.arrived(pinned = false, unseen = 0, received = 2, sent = 0))
    assertEquals(false to 5, MainFollow.arrived(pinned = false, unseen = 2, received = 3, sent = 0))
    // the user's own message brings the view down
    assertEquals(true to 0, MainFollow.arrived(pinned = false, unseen = 4, received = 0, sent = 1))
  }

  // Loading older messages

  @Test
  fun aPendingLinkLoadsNoOlderMessages() {
    assertFalse(MainOlder.loads(ChatInfo.ContactConnection(PendingContactConnection.getSampleData())))
    assertTrue(MainOlder.loads(ChatInfo.Direct(Contact.sampleData)))
  }
}
