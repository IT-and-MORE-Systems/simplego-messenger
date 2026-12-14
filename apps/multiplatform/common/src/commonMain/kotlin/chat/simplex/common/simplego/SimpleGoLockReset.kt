package chat.simplex.common.simplego

import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.views.chat.SimpleGoConversation
import chat.simplex.common.views.chatlist.SimpleGoChatTab
import chat.simplex.common.views.usersettings.SimpleGoSettingsNav
import chat.simplex.common.views.vault.SimpleGoVaultChat
import chat.simplex.common.views.vault.VaultNav

/**
 * B32: what survives a lock. After every lock (Standby and Deactivated, automatic, the double tap on
 * GO, "Lock now") the messenger opens on its normal start page, the contacts list, and the Vault
 * starts at its home: no Vault page, item, viewer or selection, no open conversation, no sheet and
 * no settings page of before is shown again. In memory only; the lock itself is in the Android app.
 */
object SimpleGoLockReset {
  /**
   * Puts every screen state of the messenger back to its start. [closeConversation] closes the open
   * conversation (the Android app passes the upstream model's close). Called on the main thread.
   */
  fun apply(closeConversation: () -> Unit) {
    closeConversation()
    // The chat list starts on Contacts; the Vault tab starts at its home
    SimpleGoChatTab.tab.value = SimpleGoChatTab.Tab.CONTACTS
    VaultNav.reset()
    SimpleGoVault.openRequest.value = null
    // The sheets of a conversation
    SimpleGoConversation.picker.value = null
    SimpleGoConversation.trayOpen.value = false
    SimpleGoVaultChat.reset()
    SimpleGoFileReach.reset()
    SimpleGoFileExit.reset()
    SimpleGoSettingsNav.reset()
    // B33: the keyboard and the palette are gone, its layer, caps lock and the `ä ö ü` key start over
    SgTyping.lockReset()
  }
}
