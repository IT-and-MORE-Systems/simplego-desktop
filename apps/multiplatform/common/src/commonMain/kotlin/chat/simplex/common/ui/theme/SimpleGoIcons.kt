package chat.simplex.common.ui.theme

import chat.simplex.common.ui.theme.SentinelIcons.circle
import chat.simplex.common.ui.theme.SentinelIcons.rect

/**
 * The line icons of the B14 artboards (Sicherheit.dc.html, Einstellungen14.dc.html,
 * Rechnercode.dc.html), with their paths unchanged. Arc flags are written apart ("0 0 1"
 * instead of "011"), as in [SentinelIcons].
 */
object SimpleGoIcons {
  val Tor = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), circle(12f, 12f, 5.5f), circle(12f, 12f, 2f)))
  val Server = SentinelIcon(1.8f, listOf(rect(4f, 4f, 16f, 7f, 1.5f), rect(4f, 13f, 16f, 7f, 1.5f), "M8 7.5h.01M8 16.5h.01"))
  val Mode = SentinelIcon(1.8f, listOf("M4 7h11M4 17h7", circle(18f, 7f, 2.5f), circle(14f, 17f, 2.5f), "M16.5 17H20"))
  val Lock = SentinelIcon(1.8f, listOf(rect(5f, 10f, 14f, 10f, 2f), "M8 10V7.5a4 4 0 0 1 8 0V10"))
  val Bell = SentinelIcon(1.8f, listOf("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0"))
  val Phone = SentinelIcon(1.8f, listOf(rect(7f, 3f, 10f, 18f, 2f), "M11 18h2"))
  val ShieldCheck = SentinelIcon(1.8f, listOf("M12 3l7.5 3v5.5c0 4.6-3.2 8.3-7.5 9.5-4.3-1.2-7.5-4.9-7.5-9.5V6z", "M8.8 12.2l2.3 2.3 4.3-4.6"))
  val Calculator = SentinelIcon(1.8f, listOf(rect(5f, 3f, 14f, 18f, 2f), "M8 7h8M8.5 11.5h.01M12 11.5h.01M15.5 11.5h.01M8.5 15h.01M12 15h.01M15.5 15h.01M8.5 18h.01M12 18h.01"))
  val Eye = SentinelIcon(1.8f, listOf("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z", circle(12f, 12f, 3f)))
  val Moon = SentinelIcon(1.8f, listOf("M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"))
  val Globe = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), "M3 12h18", "M12 3c2.5 2.7 3.8 5.7 3.8 9s-1.3 6.3-3.8 9c-2.5-2.7-3.8-5.7-3.8-9s1.3-6.3 3.8-9z"))
  val Info = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), "M12 11v5.5M12 7.5h.01"))
  val Layers = SentinelIcon(1.8f, listOf("M12 3l8 4.5-8 4.5-8-4.5z", "M4 12l8 4.5 8-4.5", "M4 16.5L12 21l8-4.5"))

  /** The row chevron (8 x 14 in the design), centred in a 14 x 14 viewport. */
  val RowChevron = SentinelIcon(2f, listOf("M4.5 1.5L9.5 7l-5 5.5"), viewport = 14f)

  /** The back chevron of a subpage (12 x 20 in the design), centred in a 20 x 20 viewport. */
  val BackChevron = SentinelIcon(2.2f, listOf("M14 2L6 10l8 8"), viewport = 20f)

  /** The mark of a passed check and of a selected option (14 x 14). */
  val CheckSmall = SentinelIcon(2.2f, listOf("M3 7.3l2.6 2.6L11 4.4"), viewport = 14f)

  /** The mark of a failed check (14 x 14). */
  val AlertSmall = SentinelIcon(2.2f, listOf("M7 3.5v4.2M7 10.3h.01"), viewport = 14f)
}
