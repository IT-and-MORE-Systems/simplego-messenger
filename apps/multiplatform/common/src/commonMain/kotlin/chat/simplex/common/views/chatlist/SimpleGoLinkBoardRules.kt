package chat.simplex.common.views.chatlist

/**
 * SimpleGo: when the one-time link board ([SimpleGoLinkBoard]) closes by itself and when it asks
 * the upstream question "Keep unused invitation?". The board's link is upstream's shown invitation
 * ([chat.simplex.common.model.ChatModel.showingInvitation]); upstream clears or replaces it when the
 * contact connects over the link and when its pending connection is deleted.
 */
internal object SimpleGoLinkBoardRules {
  /**
   * The board's link [createdConnId] was used by the contact (or its pending connection is gone):
   * it is no longer the shown invitation [showingConnId]. The board closes, without a question.
   */
  fun consumed(createdConnId: String?, showingConnId: String?): Boolean =
    createdConnId != null && showingConnId != createdConnId

  /**
   * The question is asked only for a link that was really not used: it is still the shown
   * invitation, upstream has not marked it used ([showingUsed]), and it was neither copied nor
   * shared on the board ([handedOver]).
   */
  fun asksToKeep(createdConnId: String?, handedOver: Boolean, showingConnId: String?, showingUsed: Boolean): Boolean =
    createdConnId != null && !handedOver && showingConnId == createdConnId && !showingUsed
}
