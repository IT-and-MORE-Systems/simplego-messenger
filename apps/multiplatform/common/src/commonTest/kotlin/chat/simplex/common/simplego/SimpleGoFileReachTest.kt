package chat.simplex.common.simplego

import chat.simplex.common.model.ChatInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * B32: the rule for a file the contact may not be able to fetch. Only made-up server addresses (lab
 * names under example.invalid and well-formed but invalid onion-like names), never a real host.
 */
class SimpleGoFileReachTest {
  private val key = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG"
  private fun server(scheme: String, vararg hosts: String, port: String = "") = "$scheme://$key@" + hosts.joinToString(",") + port
  private val onionA = "labonionaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion"
  private val onionB = "labonionbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.onion"
  private val publicHost = "xftp.example.invalid"

  @Test
  fun hostsAreReadFromAServerAddressWithOrWithoutPortAndPassword() {
    assertEquals(listOf(publicHost), SimpleGoFileReach.hosts(server("xftp", publicHost)))
    assertEquals(listOf(onionA, publicHost), SimpleGoFileReach.hosts(server("xftp", onionA, publicHost)))
    assertEquals(listOf(publicHost), SimpleGoFileReach.hosts(server("smp", publicHost, port = ":5223")))
    assertEquals(listOf(publicHost), SimpleGoFileReach.hosts("smp://$key:secret@$publicHost"))
    assertEquals(emptyList(), SimpleGoFileReach.hosts("not a server"))
    assertEquals(emptyList(), SimpleGoFileReach.hosts(""))
  }

  @Test
  fun anOnionOnlyServerHasNoPublicHost() {
    assertTrue(SimpleGoFileReach.onionOnly(server("xftp", onionA)))
    assertTrue(SimpleGoFileReach.onionOnly(server("xftp", onionA, onionB)))
    assertFalse(SimpleGoFileReach.onionOnly(server("xftp", onionA, publicHost)))
    assertFalse(SimpleGoFileReach.onionOnly(server("xftp", publicHost)))
    assertFalse(SimpleGoFileReach.onionOnly("garbage"))
    assertTrue(SimpleGoFileReach.hasOnion(server("smp", publicHost, onionA)))
    assertFalse(SimpleGoFileReach.hasOnion(server("smp", publicHost)))
  }

  @Test
  fun aFileOnAnOnionOnlyServerForAContactWithoutOnionIsPossiblyNotFetchable() {
    val ours = listOf(server("xftp", onionA))
    val theirs = listOf(server("smp", publicHost))
    assertTrue(SimpleGoFileReach.notFetchable(ours, theirs))
    // Several of our servers, all onion only
    assertTrue(SimpleGoFileReach.notFetchable(listOf(server("xftp", onionA), server("xftp", onionB)), theirs))
  }

  @Test
  fun nothingShowsWhenTheFileServerHasAPublicHostToo() {
    val theirs = listOf(server("smp", publicHost))
    assertFalse(SimpleGoFileReach.notFetchable(listOf(server("xftp", onionA, publicHost)), theirs))
    // One of two servers public: the file may go either way, so it is not certain; no question before sending
    assertFalse(SimpleGoFileReach.notFetchable(listOf(server("xftp", onionA), server("xftp", publicHost)), theirs))
  }

  @Test
  fun nothingShowsForAContactWhoseServerHasAnOnionHost() {
    val ours = listOf(server("xftp", onionA))
    // Between our two phones: the contact's queue is on our onion relay
    assertFalse(SimpleGoFileReach.notFetchable(ours, listOf(server("smp", onionB))))
    // A contact on a server with both hosts can use Tor
    assertFalse(SimpleGoFileReach.notFetchable(ours, listOf(server("smp", publicHost, onionB))))
    // One queue with an onion host is enough to say that the contact can use Tor
    assertFalse(SimpleGoFileReach.notFetchable(ours, listOf(server("smp", publicHost), server("smp", onionB))))
  }

  @Test
  fun unknownFactsNeverWarn() {
    assertFalse(SimpleGoFileReach.notFetchable(emptyList(), listOf(server("smp", publicHost))))
    assertFalse(SimpleGoFileReach.notFetchable(listOf(server("xftp", onionA)), emptyList()))
    assertFalse(SimpleGoFileReach.notFetchable(listOf("garbage"), listOf(server("smp", publicHost))))
  }

  @Test
  fun theSignatureChangesWhenTheFactsChange() {
    val a = SimpleGoFileReach.signature(listOf(server("xftp", onionA)), listOf(server("smp", publicHost)))
    // The order of the servers does not matter
    assertEquals(a, SimpleGoFileReach.signature(listOf(server("xftp", onionA)), listOf(server("smp", publicHost))))
    assertEquals(
      SimpleGoFileReach.signature(listOf(server("xftp", onionA), server("xftp", onionB)), emptyList()),
      SimpleGoFileReach.signature(listOf(server("xftp", onionB), server("xftp", onionA)), emptyList())
    )
    // Another file server, or another server of the contact: the question comes back
    assertNotEquals(a, SimpleGoFileReach.signature(listOf(server("xftp", onionB)), listOf(server("smp", publicHost))))
    assertNotEquals(a, SimpleGoFileReach.signature(listOf(server("xftp", onionA)), listOf(server("smp", "other.example.invalid"))))
  }

  @Test
  fun theQuestionIsAskedOncePerConversationAndAgainWhenTheFactsChange() {
    val sig = SimpleGoFileReach.signature(listOf(server("xftp", onionA)), listOf(server("smp", publicHost)))
    // The first file of a conversation
    assertTrue(SimpleGoFileReach.needsQuestion(null, sig))
    // After "Send anyway" the same facts do not ask again
    assertFalse(SimpleGoFileReach.needsQuestion(sig, sig))
    // The contact moved to another server: it comes back
    val changed = SimpleGoFileReach.signature(listOf(server("xftp", onionA)), listOf(server("smp", "other.example.invalid")))
    assertTrue(SimpleGoFileReach.needsQuestion(sig, changed))
  }

  @Test
  fun withoutTheSwitchTheSendRunsAtOnceAndNothingIsAsked() {
    SimpleGoFileReach.enabled = false
    var sent = 0
    SimpleGoFileReach.guard(ChatInfo.Direct.sampleData, true) { sent++ }
    assertEquals(1, sent)
    assertNull(SimpleGoFileReach.question.value)
  }

  @Test
  fun aMessageWithoutAFileIsNeverAskedAbout() {
    SimpleGoFileReach.enabled = true
    try {
      var sent = 0
      SimpleGoFileReach.guard(ChatInfo.Direct.sampleData, false) { sent++ }
      assertEquals(1, sent)
      assertNull(SimpleGoFileReach.question.value)
    } finally {
      SimpleGoFileReach.enabled = false
    }
  }

  @Test
  fun sendAnywaySendsOnceAndCancelSendsNothing() {
    var sent = 0
    val q = SimpleGoFileReach.Question("chat", "sig") { sent++ }
    SimpleGoFileReach.question.value = q
    SimpleGoFileReach.cancel()
    assertNull(SimpleGoFileReach.question.value)
    assertEquals(0, sent)
    SimpleGoFileReach.question.value = q
    SimpleGoFileReach.send(q)
    assertNull(SimpleGoFileReach.question.value)
    assertEquals(1, sent)
    // A lock closes an open question without sending
    SimpleGoFileReach.question.value = q
    SimpleGoFileReach.reset()
    assertNull(SimpleGoFileReach.question.value)
    assertEquals(1, sent)
  }
}
