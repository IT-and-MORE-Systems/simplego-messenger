package chat.simplex.common.simplego

import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.fold.SgFold
import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.simplego.settings.SgAutoLock
import chat.simplex.common.simplego.settings.SgSettingSave
import chat.simplex.common.simplego.settings.SgStorage
import chat.simplex.common.simplego.ui.SgMenus
import chat.simplex.common.simplego.ui.SgWarnings
import chat.simplex.common.views.chat.SimpleGoConversation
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
    // The messenger starts on Messages with no page above it; the Vault starts at its home
    SgHome.home()
    SgMenus.close()
    SgWarnings.open.value = null
    VaultNav.reset()
    SimpleGoVault.openRequest.value = null
    // B35c: the favourites of the open root leave the memory; the next unlock reads its own
    SgFavourites.forget()
    // B35e: no contact stays folded open, no question stays
    SgFold.forget()
    // The sheets of a conversation
    SimpleGoConversation.picker.value = null
    SimpleGoConversation.trayOpen.value = false
    SimpleGoVaultChat.reset()
    SimpleGoFileReach.reset()
    SimpleGoFileExit.reset()
    SimpleGoSettingsNav.reset()
    // B36: what the Lock page showed belongs to the open root
    SgAutoLock.forget()
    SgSettingSave.forget()
    SgStorage.forget()
    // B33: the keyboard and the palette are gone, its layer, caps lock and the `ä ö ü` key start over
    SgTyping.lockReset()
  }
}
