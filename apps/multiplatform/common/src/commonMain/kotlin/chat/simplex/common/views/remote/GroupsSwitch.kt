package chat.simplex.common.views.remote

import chat.simplex.common.model.API
import chat.simplex.common.model.CC
import chat.simplex.common.model.CIContent
import chat.simplex.common.model.CR
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatItem
import chat.simplex.common.model.ChatModel
import chat.simplex.common.model.GroupInfo
import chat.simplex.common.model.GroupMember
import chat.simplex.common.model.GroupMemberRole
import chat.simplex.common.model.UserInfo
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.appPlatform
import chat.simplex.common.platform.chatModel
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.views.helpers.AlertManager
import chat.simplex.common.views.helpers.generalGetString
import chat.simplex.res.*

// SimpleGo: on Android groups are the Groups App (B35b): on while the App is on
// in the open root, really off otherwise. Off means that joining is blocked,
// an invitation is not offered, a group link is an invalid link and no group
// is announced; the groups stay in the database. The desktop has no Apps, its
// groups stay off as before. Every entry point checks one of these switches.
val groupsEnabled: Boolean get() = appPlatform.isAndroid && SgApps.isKnownOn(SgApps.GROUPS)

// Channels are an App of their own that this build does not carry; business
// chats stay off. Their links are treated as invalid links.
const val CHANNELS_ENABLED = false
const val BUSINESS_CHATS_ENABLED = false

// Invitations are never accepted by themselves (turnOffGroupInvitationAutoAccept),
// so there is no setting for it.
const val GROUP_INVITATIONS_AUTO_ACCEPT = false

/** The switch behind [g]: a business chat and a channel are kinds of their own. */
fun groupEnabled(g: GroupInfo): Boolean = when {
  g.businessChat != null -> BUSINESS_CHATS_ENABLED
  g.useRelays || g.isChannel -> CHANNELS_ENABLED
  else -> groupsEnabled
}

/** A group of the Groups App: no channel and no business chat. */
val GroupInfo.isPlainGroup: Boolean get() = businessChat == null && !useRelays && !isChannel

/**
 * How many groups have no owner any more once this phone leaves them all: it is their only owner and somebody stays.
 * The core lets the last owner go and makes nobody else the owner: the members go on writing, but the profile and
 * the settings of the group can never be changed again, and nobody can delete it for everyone. A group whose
 * members cannot be read counts, so that the warning never says too little.
 */
suspend fun groupsLeftWithoutOwner(): Int {
  val controller = chatModel.controller
  if (!controller.hasChatCtrl()) return 0
  return chatModel.chats.value.toList().mapNotNull { (it.chatInfo as? ChatInfo.Group)?.groupInfo }
    .filter { it.isPlainGroup && it.isOwner }
    .count { g ->
      val answer = controller.sendCmd(null, CC.ApiListMembers(g.groupId)) as? API.Result
      losesItsOwner(g.membership, (answer?.res as? CR.GroupMembers)?.group?.members)
    }
}

internal fun losesItsOwner(me: GroupMember, members: List<GroupMember>?): Boolean {
  if (me.memberRole != GroupMemberRole.Owner || !me.memberCurrent) return false
  val others = (members ?: return true).filter { it.groupMemberId != me.groupMemberId && it.memberCurrent }
  return others.isNotEmpty() && others.none { it.memberRole == GroupMemberRole.Owner }
}

/**
 * The App behind [chat] is off in the open root (Android only, B35b): the chat is not offered anywhere (search,
 * sharing) and nothing of it is announced. It stays in the database.
 */
fun appBehindIsOff(chat: ChatInfo): Boolean {
  if (!appPlatform.isAndroid || !SgApps.enabled) return false
  // The private notes are the Vault's "Earlier notes"
  val app = (if (chat is ChatInfo.Local) SgApps.byId(SgApps.VAULT) else SgHome.sectionOf(chat)?.let(SgApps::of)) ?: return false
  return !SgApps.isKnownOn(app.id)
}

/** Nothing says that [item] arrived in [chat]: its App is off, or it is an invitation to a group while groups are off. */
fun silencedByApps(chat: ChatInfo, item: ChatItem): Boolean = silencedByApps(chat, item.content is CIContent.RcvGroupInvitation)

internal fun silencedByApps(chat: ChatInfo, groupInvitation: Boolean): Boolean =
  appBehindIsOff(chat) || (appPlatform.isAndroid && SgApps.enabled && groupInvitation && !groupsEnabled)

// The alert of the core for a link it cannot use (InvalidConnReq), so that a
// group link looks like any other invalid link.
fun showGroupLinkAsInvalidAlert() {
  AlertManager.shared.showAlertMsg(
    generalGetString(MR.strings.invalid_connection_link),
    generalGetString(MR.strings.please_check_correct_link_and_maybe_ask_for_a_new_one)
  )
}

// The core joins received group invitations by itself while this setting is
// on. It can only be changed while the chat runs, so it is turned off right
// after the start for every profile that still has it on.
suspend fun turnOffGroupInvitationAutoAccept(chatModel: ChatModel, users: List<UserInfo>) {
  if (GROUP_INVITATIONS_AUTO_ACCEPT) return
  for (u in users) {
    if (!u.user.autoAcceptGroupInvitations) continue
    try {
      chatModel.controller.apiSetUserAutoAcceptGroupInvitations(u.user, false)
      val current = chatModel.currentUser.value
      if (current != null && current.userId == u.user.userId && current.remoteHostId == u.user.remoteHostId) {
        chatModel.currentUser.value = current.copy(autoAcceptGroupInvitations = false)
      }
    } catch (e: Exception) {
      Log.e(TAG, "cannot turn off auto-accept of group invitations: ${e.message}")
    }
  }
}
