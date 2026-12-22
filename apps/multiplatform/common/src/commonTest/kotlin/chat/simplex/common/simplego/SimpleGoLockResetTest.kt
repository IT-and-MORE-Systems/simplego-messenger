package chat.simplex.common.simplego

import chat.simplex.common.simplego.home.SgHome
import chat.simplex.common.simplego.home.SgPlace
import chat.simplex.common.simplego.home.SgSection
import chat.simplex.common.views.usersettings.SimpleGoSettingsNav
import chat.simplex.common.views.usersettings.SimpleGoSettingsPage
import chat.simplex.common.views.vault.VaultDialog
import chat.simplex.common.views.vault.VaultNav
import chat.simplex.common.views.vault.VaultPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** B32: after a lock the messenger starts on its start page and the Vault at its home. */
class SimpleGoLockResetTest {
  private fun vaultOpenedDeep() {
    SgHome.place.value = SgPlace(SgSection.GROUPS, SgSection.VAULT)
    VaultNav.entries.clear()
    VaultNav.push(VaultPage.Area(VaultArea.DOCUMENTS))
    VaultNav.push(VaultPage.Item(7L))
    VaultNav.dialog.value = VaultDialog("Question", confirm = "OK") {}
    VaultNav.toast.value = "Saved"
    SimpleGoVault.openRequest.value = VaultOpenRequest(itemId = 7L)
  }

  @Test
  fun aLockLeavesNoVaultPageItemOrQuestion() {
    vaultOpenedDeep()
    assertTrue(VaultNav.isOpen)
    SimpleGoLockReset.apply {}
    assertTrue(VaultNav.entries.isEmpty())
    assertTrue(!VaultNav.isOpen)
    assertNull(VaultNav.dialog.value)
    assertNull(VaultNav.toast.value)
    assertNull(SimpleGoVault.openRequest.value)
  }

  @Test
  fun theChatListStartsOnContactsNotOnTheVaultTab() {
    vaultOpenedDeep()
    SimpleGoLockReset.apply {}
    assertEquals(SgPlace(SgSection.MESSAGES), SgHome.place.value)
  }

  @Test
  fun theOpenConversationIsClosed() {
    var closed = 0
    SimpleGoLockReset.apply { closed++ }
    assertEquals(1, closed)
  }

  @Test
  fun aSettingsPageOfBeforeIsNotShownAgain() {
    SimpleGoSettingsNav.push(SimpleGoSettingsPage.entries.last())
    SimpleGoLockReset.apply {}
    assertEquals(listOf(SimpleGoSettingsPage.MAIN), SimpleGoSettingsNav.stack.toList())
  }
}
