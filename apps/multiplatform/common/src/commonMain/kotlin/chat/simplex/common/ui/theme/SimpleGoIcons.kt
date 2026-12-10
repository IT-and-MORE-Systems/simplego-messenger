package chat.simplex.common.ui.theme

import chat.simplex.common.ui.theme.SimpleGoDesignIcons.circle
import chat.simplex.common.ui.theme.SimpleGoDesignIcons.rect

/**
 * The line icons of the B14 artboards (Sicherheit.dc.html, Einstellungen14.dc.html,
 * Rechnercode.dc.html), with their paths unchanged. Arc flags are written apart ("0 0 1"
 * instead of "011"), as in [SimpleGoDesignIcons].
 */
object SimpleGoIcons {
  val Tor = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), circle(12f, 12f, 5.5f), circle(12f, 12f, 2f)))
  val Server = SimpleGoIcon(1.8f, listOf(rect(4f, 4f, 16f, 7f, 1.5f), rect(4f, 13f, 16f, 7f, 1.5f), "M8 7.5h.01M8 16.5h.01"))
  val Mode = SimpleGoIcon(1.8f, listOf("M4 7h11M4 17h7", circle(18f, 7f, 2.5f), circle(14f, 17f, 2.5f), "M16.5 17H20"))
  val Lock = SimpleGoIcon(1.8f, listOf(rect(5f, 10f, 14f, 10f, 2f), "M8 10V7.5a4 4 0 0 1 8 0V10"))
  val Bell = SimpleGoIcon(1.8f, listOf("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0"))
  val Phone = SimpleGoIcon(1.8f, listOf(rect(7f, 3f, 10f, 18f, 2f), "M11 18h2"))
  val ShieldCheck = SimpleGoIcon(1.8f, listOf("M12 3l7.5 3v5.5c0 4.6-3.2 8.3-7.5 9.5-4.3-1.2-7.5-4.9-7.5-9.5V6z", "M8.8 12.2l2.3 2.3 4.3-4.6"))
  val Calculator = SimpleGoIcon(1.8f, listOf(rect(5f, 3f, 14f, 18f, 2f), "M8 7h8M8.5 11.5h.01M12 11.5h.01M15.5 11.5h.01M8.5 15h.01M12 15h.01M15.5 15h.01M8.5 18h.01M12 18h.01"))
  val Eye = SimpleGoIcon(1.8f, listOf("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z", circle(12f, 12f, 3f)))
  val Moon = SimpleGoIcon(1.8f, listOf("M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"))
  val Globe = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M3 12h18", "M12 3c2.5 2.7 3.8 5.7 3.8 9s-1.3 6.3-3.8 9c-2.5-2.7-3.8-5.7-3.8-9s1.3-6.3 3.8-9z"))
  val Info = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M12 11v5.5M12 7.5h.01"))
  /** The connection status row of B28 (ConnSetting.dc.html): three arcs and a dot. */
  val Signal = SimpleGoIcon(1.8f, listOf("M3 9.5a13 13 0 0 1 18 0M6 13a8.5 8.5 0 0 1 12 0M9 16.5a4 4 0 0 1 6 0", "M12 20h.01"))
  val Layers = SimpleGoIcon(1.8f, listOf("M12 3l8 4.5-8 4.5-8-4.5z", "M4 12l8 4.5 8-4.5", "M4 16.5L12 21l8-4.5"))

  /** The row chevron (8 x 14 in the design), centred in a 14 x 14 viewport. */
  val RowChevron = SimpleGoIcon(2f, listOf("M4.5 1.5L9.5 7l-5 5.5"), viewport = 14f)

  /** The back chevron of a subpage (12 x 20 in the design), centred in a 20 x 20 viewport. */
  val BackChevron = SimpleGoIcon(2.2f, listOf("M14 2L6 10l8 8"), viewport = 20f)

  /** The mark of a passed check and of a selected option (14 x 14). */
  val CheckSmall = SimpleGoIcon(2.2f, listOf("M3 7.3l2.6 2.6L11 4.4"), viewport = 14f)

  /** The mark of a failed check (14 x 14). */
  val AlertSmall = SimpleGoIcon(2.2f, listOf("M7 3.5v4.2M7 10.3h.01"), viewport = 14f)

  // Conversation (Gespraech.dc.html)

  /** The lock of the header line (10 x 12 in the design), centred in a 12 x 12 viewport. */
  val LockSmall = SimpleGoIcon(1.5f, listOf(rect(2f, 5f, 8f, 6f, 1.5f), "M4 5V3.5a2 2 0 0 1 4 0V5"), viewport = 12f)

  /** The double tick of a delivered message (16 x 10 in the design), centred in a 16 x 16 viewport. */
  val TickDouble = SimpleGoIcon(1.6f, listOf("M1 8.5l3 3L10 5", "M6.5 11.5L14 5"), viewport = 16f)

  /** The single tick of a sent message: the first stroke of [TickDouble]. */
  val TickSingle = SimpleGoIcon(1.6f, listOf("M1 8.5l3 3L10 5"), viewport = 16f)

  /** The plus of the composer (18 x 18); it turns into an X by a rotation of 45 degrees. */
  val Plus = SimpleGoIcon(2.2f, listOf("M9 2v14M2 9h14"), viewport = 18f)

  /** The arrow of the send button (18 x 18). */
  val SendArrow = SimpleGoIcon(2.2f, listOf("M9 15V3M3.5 8.5L9 3l5.5 5.5"), viewport = 18f)

  val Gallery = SimpleGoIcon(1.8f, listOf(rect(3f, 5f, 18f, 14f, 2f), circle(9f, 10f, 1.6f), "M21 16l-5-5-8 8"))
  val Camera = SimpleGoIcon(1.8f, listOf("M4 8h3l2-3h6l2 3h3v11H4z", circle(12f, 13f, 3.5f)))
  val File = SimpleGoIcon(1.8f, listOf("M6 3h8l4 4v14H6z", "M14 3v4h4"))
  val Mic = SimpleGoIcon(1.8f, listOf(rect(9f, 3f, 6f, 11f, 3f), "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"))

  // The eight reactions, in the order of the picker
  val ReactionUp = SimpleGoIcon(1.8f, listOf("M7 11v9H4v-9z", "M7 11l4-7c1.5 0 2.5 1 2.2 2.6L12.5 10H19a2 2 0 0 1 2 2.3l-1.2 6A2 2 0 0 1 17.8 20H7"))
  /** [ReactionUp] turned by 180 degrees around the centre, as the design's rotate(180 12 12). */
  val ReactionDown = SimpleGoIcon(1.8f, listOf("M17 13v-9H20v9z", "M17 13l-4 7c-1.5 0-2.5-1-2.2-2.6L11.5 14H5a2 2 0 0 1-2-2.3l1.2-6A2 2 0 0 1 6.2 4H17"))
  val ReactionSmile = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M9 10h.01M15 10h.01", "M8.5 14a4 4 0 0 0 7 0"))
  val ReactionLaugh = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M8 10.5c.7-1 1.8-1 2.5 0M13.5 10.5c.7-1 1.8-1 2.5 0", "M7.5 13.5h9a4.5 4.5 0 0 1-9 0z"), filled = setOf(2))
  val ReactionSad = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M9 10h.01M15 10h.01", "M8.5 16.5a4 4 0 0 1 7 0", "M17.5 12.5c0 .9-.5 1.5-1 1.5s-1-.6-1-1.5.5-1.6 1-2.2c.5.6 1 1.3 1 2.2z"), filled = setOf(3))
  val ReactionHeart = SimpleGoIcon(1.8f, listOf("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"), filled = setOf(0))
  val ReactionRocket = SimpleGoIcon(1.8f, listOf("M12 3c3 2 5 5.5 4.5 10.5L12 17l-4.5-3.5C7 8.5 9 5 12 3z", circle(12f, 9.5f, 1.6f), "M7.5 13.5L5 16.5l3 .5M16.5 13.5l2.5 3-3 .5M10.5 19l1.5 2.5 1.5-2.5"))
  val ReactionCheck = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M8 12.5l2.7 2.7L16 9.5"))

  // Send button (Sendeknopf.dc.html)

  /** The tile and the card of the one-time link. */
  val OneTimeLink = SimpleGoIcon(1.8f, listOf("M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"))
  val Play = SimpleGoIcon(0.01f, listOf("M8 5.5v13l11-6.5z"), filled = setOf(0))
  val Pause = SimpleGoIcon(0.01f, listOf("M7 5h3.5v14H7z", "M13.5 5H17v14h-3.5z"), filled = setOf(0, 1))
  /** The lock of the stretched GO while the shackle is still open, and once it snapped in. */
  val LockOpen = SimpleGoIcon(1.9f, listOf("M8.5 11V7.5a3.5 3.5 0 0 1 6.8-1.2", rect(5f, 11f, 14f, 10f, 2.5f)))
  val LockClosed = SimpleGoIcon(1.9f, listOf("M8.5 11V7.5a3.5 3.5 0 0 1 7 0V11", rect(5f, 11f, 14f, 10f, 2.5f)))
  /** The check of "Recording discarded". */
  val Discarded = SimpleGoIcon(2.4f, listOf("M5 12.5l4.5 4.5L19 7.5"))

  // The action list of a message
  val ActReply = SimpleGoIcon(1.8f, listOf("M10 7L4 12l6 5", "M4 12h10a6 6 0 0 1 6 6v1"))
  val ActCopy = SimpleGoIcon(1.8f, listOf("M10 8h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-8a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2z", "M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2"))
  val ActEdit = SimpleGoIcon(1.8f, listOf("M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4"))
  val ActForward = SimpleGoIcon(1.8f, listOf("M14 7l6 5-6 5", "M20 12H10a6 6 0 0 0-6 6v1"))
  val ActShare = SimpleGoIcon(1.8f, listOf("M12 3v12", "M7.5 7.5L12 3l4.5 4.5", "M5 12v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7"))
  val ActInfo = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M12 11v5.5", "M12 7.5h.01"))
  val ActSelect = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M8 12.5l2.7 2.7L16 9.5"))
  val ActDelete = SimpleGoIcon(1.8f, listOf("M4 7h16", "M10 7V4.5h4V7", "M6.5 7l1 13h9l1-13", "M10 11v6", "M14 11v6"))

  // Upstream actions of a message that the action list keeps, drawn in the same line style
  val ActSave = SimpleGoIcon(1.8f, listOf("M12 4v11", "M7.5 10.5L12 15l4.5-4.5", "M5 19.5h14"))
  val ActStop = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 9f), "M9 9l6 6M15 9l-6 6"))
  val ActHide = SimpleGoIcon(1.8f, listOf("M3 3l18 18", "M10.6 6.1A9.6 9.6 0 0 1 12 6c6 0 9.5 6 9.5 6a16 16 0 0 1-2.7 3.4", "M6.6 7.6C4 9.3 2.5 12 2.5 12S6 18 12 18c1.6 0 3-.4 4.2-1", "M9.9 10a3 3 0 0 0 4.2 4.2"))
}
