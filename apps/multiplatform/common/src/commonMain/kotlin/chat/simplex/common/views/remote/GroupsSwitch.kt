package chat.simplex.common.views.remote

import chat.simplex.common.model.ChatModel
import chat.simplex.common.model.UserInfo
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.views.helpers.AlertManager
import chat.simplex.common.views.helpers.generalGetString
import chat.simplex.res.*

// SENTINEL X: groups and channels stay off. Creating, joining and being added
// automatically are blocked; group and channel links and someone else's
// business address are treated as invalid links. Every entry point checks
// this switch, so the feature can come back later.
const val GROUPS_ENABLED = false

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
  if (GROUPS_ENABLED) return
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
