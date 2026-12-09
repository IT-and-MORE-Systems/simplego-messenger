package chat.simplex.app.support

import chat.simplex.app.unlock.ActivationConfig
import chat.simplex.app.unlock.ImportedActivation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * There is no built-in support address (B27b, decided 2026-12-01): only an imported activation
 * file brings one. Made-up values only: none of them is a real server or contact address.
 */
class SupportContactTest {
  private fun config(support: String?) = ActivationConfig(
    networkMode = "tor_required",
    smp = listOf("smp://example"),
    xftp = listOf("xftp://example"),
    supportAddress = support,
    sequence = 1,
    customerRef = "TEST-0001",
    deviceClass = "phone",
    fileId = "0".repeat(32),
    issuedAt = "2026-12-09T00:00:00Z",
  )

  @Test
  fun aCodeOnlyActivationHasNoSupportContact() {
    assertNull(SupportContact.supportAddressOf(ImportedActivation.Source.BuiltIn))
  }

  @Test
  fun theSupportAddressOfAnActivationFileIsUsed() {
    val address = "simplex:/contact#/?v=2-7&smp=EXAMPLE-ONLY"
    assertEquals(address, SupportContact.supportAddressOf(ImportedActivation.Source.Imported(config(address))))
  }

  @Test
  fun anActivationFileWithoutSupportOrAnUnreadableImportHasNone() {
    assertNull(SupportContact.supportAddressOf(ImportedActivation.Source.Imported(config(null))))
    assertNull(SupportContact.supportAddressOf(ImportedActivation.Source.Unreadable))
  }
}
