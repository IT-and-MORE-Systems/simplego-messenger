package chat.simplex.common.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Settings > Relays (B36): what is shown of an address, and the states of the rows. Every name here is made up. */
class SimpleGoRelayTest {
  private val name = "abcd" + "m".repeat(48) + "wxyz"
  private val fingerprint = "fingerprint-of-the-test"
  private val password = "password-of-the-test"

  @Test
  fun ofAnOnionNameOnlyTheFirstAndTheLastFourAreShown() {
    val host = simpleGoRelayHost("smp://$fingerprint:$password@$name.onion:5223")
    assertEquals("abcd…wxyz.onion", host)
    assertEquals("abcd…wxyz.onion", simpleGoRelayHost("xftp://$fingerprint@$name.onion"))
    // The label before .onion, whatever stands in front of it
    assertEquals("abcd…wxyz.onion", simpleGoRelayHost("smp://$fingerprint@sub.$name.onion"))
  }

  @Test
  fun anyOtherHostIsShownInFull() {
    assertEquals("relay.example.org", simpleGoRelayHost("smp://$fingerprint:$password@relay.example.org:5223"))
    assertEquals("relay.example.org", simpleGoRelayHost("xftp://$fingerprint@relay.example.org/"))
    assertEquals("relay.example.org", simpleGoRelayHost("smp://$fingerprint@relay.example.org?mode=x"))
  }

  @Test
  fun ofSeveralHostsTheOnionOneIsShown() {
    assertEquals("abcd…wxyz.onion", simpleGoRelayHost("smp://$fingerprint@relay.example.org,$name.onion:5223"))
  }

  @Test
  fun neverTheFingerprintAPasswordOrAPort() {
    for (address in listOf(
      "smp://$fingerprint:$password@$name.onion:5223",
      "xftp://$fingerprint:$password@relay.example.org:443",
    )) {
      val host = simpleGoRelayHost(address)
      assertFalse(fingerprint in host, host)
      assertFalse(password in host, host)
      assertFalse(':' in host, host)
    }
    // What is not an address is not shown at all
    assertEquals("", simpleGoRelayHost("$name.onion"))
    assertEquals("….onion", simpleGoRelayHost("smp://$fingerprint@abc.onion"))
  }

  @Test
  fun theRowsHaveTheirStatesAndTheCountIsTheNumberOfReachableOnes() {
    val list = listOf("smp://$fingerprint@$name.onion", "smp://$fingerprint@relay.example.org", "xftp://$fingerprint@$name.onion")
    val checking = simpleGoRelays(list)
    assertTrue(checking.all { it.state == SimpleGoRelayState.CHECKING })
    assertEquals(listOf(false, false, true), checking.map { it.files })

    val done = simpleGoRelays(list, listOf(true, false, true), torReady = true)
    assertEquals(listOf(SimpleGoRelayState.REACHABLE, SimpleGoRelayState.NOT_REACHABLE, SimpleGoRelayState.REACHABLE), done.map { it.state })
    assertEquals(2, done.count { it.state == SimpleGoRelayState.REACHABLE })
    assertEquals(2, SecurityResult.Servers(2, list.size).reachable)

    val noTor = simpleGoRelays(list, listOf(false, false, false), torReady = false)
    assertTrue(noTor.all { it.state == SimpleGoRelayState.CANT_CHECK })
  }
}
