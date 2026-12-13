package chat.simplex.common.simplego

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.*
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * B32 (found in B31): a file sent from our phone goes to one of our XFTP servers, which have an onion
 * host only. A contact without Tor cannot reach an onion host, and XFTP has no private routing, so the
 * file never arrives while the message shows two ticks. The sender is told: a question before the first
 * such file of a conversation and a line under each such file.
 *
 * The rule ([notFetchable]) is plain logic: a file is "possibly not fetchable" when every host of the XFTP
 * server it was uploaded to is an onion host, and no queue server of the contact (from the contact's
 * connection) is onion only. An onion-only queue server shows that the contact uses Tor. An onion host
 * next to a public one shows nothing: SimpleX apps know both hosts of their preset servers and keep
 * both, with or without Tor. When the XFTP server has a public host as well, nothing shows. The Android
 * app switches this on ([enabled]); the desktop shows nothing of it.
 */
object SimpleGoFileReach {
  @Volatile
  var enabled = false

  // The rule

  /** The hosts of a server address `scheme://fingerprint[:password]@host[,host...][:port]`; empty for anything else. */
  fun hosts(server: String): List<String> {
    val at = server.lastIndexOf('@')
    if (at < 0 || !server.contains("://")) return emptyList()
    var part = server.substring(at + 1).trim()
    // A trailing port; a host name never contains a colon here
    val colon = part.lastIndexOf(':')
    if (colon >= 0 && part.substring(colon + 1).all { it in '0'..'9' }) part = part.substring(0, colon)
    return part.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
  }

  fun isOnion(host: String): Boolean = host.endsWith(".onion")

  /** True if the server has at least one host and every host is an onion host. */
  fun onionOnly(server: String): Boolean = hosts(server).let { h -> h.isNotEmpty() && h.all(::isOnion) }

  /**
   * [uploadServers]: the XFTP server(s) the file went to (before sending: every server it may go to).
   * [contactServers]: the servers of the contact's queues. Unknown facts (an empty list) never warn.
   */
  fun notFetchable(uploadServers: List<String>, contactServers: List<String>): Boolean =
    uploadServers.isNotEmpty() && uploadServers.all(::onionOnly) &&
      contactServers.isNotEmpty() && contactServers.none(::onionOnly)

  /** The XFTP servers a profile uploads to: the servers of its enabled operators with the storage role, and its own servers. */
  fun uploadServersOf(groups: List<UserOperatorServers>): List<String> =
    groups.filter { it.operator == null || (it.operator.enabled && it.operator.xftpRoles.storage) }
      .flatMap { g -> g.xftpServers.filter { it.enabled && !it.deleted }.map { it.server } }

  /** What a question was asked for: the same facts do not ask again, other facts do. */
  fun signature(uploadServers: List<String>, contactServers: List<String>): String =
    uploadServers.sorted().joinToString(",") + "|" + contactServers.sorted().joinToString(",")

  // The question before sending

  /** True unless the user was already told these very facts ([told] is the signature of the last question of the conversation). */
  fun needsQuestion(told: String?, signature: String): Boolean = told != signature

  /** The question that waits for the user's answer: [proceed] sends the file. */
  class Question(val chatId: String, val signature: String, val proceed: () -> Unit)

  val question = mutableStateOf<Question?>(null)

  /** The facts the user was already told for each conversation (this run of the app, not stored). */
  private val told = ConcurrentHashMap<String, String>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  /**
   * Runs [proceed] (the send) now, or after the user's "Send anyway": the first time in a conversation
   * that a file would go where [chat]'s contact cannot fetch it, and again if those facts change.
   * Nothing is sent after "Cancel".
   */
  fun guard(chat: ChatInfo, hasFile: Boolean, proceed: () -> Unit) {
    val direct = chat as? ChatInfo.Direct
    if (!enabled || !hasFile || direct == null) {
      proceed()
      return
    }
    scope.launch {
      val facts = runCatching { factsFor(direct) }.getOrNull()
      val upload = facts?.first.orEmpty()
      val contact = facts?.second.orEmpty()
      if (!notFetchable(upload, contact)) {
        proceed()
        return@launch
      }
      val sig = signature(upload, contact)
      if (needsQuestion(told[chat.id], sig)) question.value = Question(chat.id, sig, proceed) else proceed()
    }
  }

  fun send(q: Question) {
    told[q.chatId] = q.signature
    question.value = null
    q.proceed()
  }

  fun cancel() {
    question.value = null
  }

  /** Closes an open question (the messenger locks); what was told stays. */
  fun reset() {
    question.value = null
  }

  /** The upload servers of the profile and the servers of the contact's queues; null if unknown. */
  private suspend fun factsFor(direct: ChatInfo.Direct): Pair<List<String>, List<String>>? {
    val userId = chatModel.currentUser.value?.userId ?: return null
    val upload = uploadServersOf(SimpleGoApi.getUserServers(userId) ?: return null)
    val stats = SimpleGoApi.contactInfo(direct.contact.contactId) ?: return null
    return upload to stats.sndQueuesInfo.map { it.sndServer }
  }

  // The line under a sent file

  private val lineCache = ConcurrentHashMap<String, Boolean>()
  private val contactCache = ConcurrentHashMap<Long, List<String>>()

  /**
   * True if [item], a file this phone sent in [chat], may not reach the contact (the line "May not reach
   * this contact (no Tor)"). The server the file went to comes from the item's details, which the core
   * fills in once the upload is done.
   */
  suspend fun lineFor(chat: ChatInfo, item: ChatItem): Boolean {
    val direct = chat as? ChatInfo.Direct ?: return false
    val file = item.file ?: return false
    if (!enabled || !item.chatDir.sent || file.fileProtocol != FileProtocol.XFTP) return false
    val key = "${direct.id}:${item.id}"
    lineCache[key]?.let { return it }
    return try {
      val servers = SimpleGoApi.chatItemInfo(direct.contact.contactId, item.id)?.fileXftpServers.orEmpty()
      // Not uploaded yet: nothing to judge; ask again when the item changes
      if (servers.isEmpty()) return false
      val contact = contactCache[direct.contact.contactId]
        ?: (SimpleGoApi.contactInfo(direct.contact.contactId)?.sndQueuesInfo?.map { it.sndServer }?.also { if (it.isNotEmpty()) contactCache[direct.contact.contactId] = it }).orEmpty()
      notFetchable(servers, contact).also { lineCache[key] = it }
    } catch (e: Exception) {
      Log.e(TAG, "SimpleGoFileReach: no answer for a file line")
      false
    }
  }

  /** Forgets what was learned about the servers of a contact (the contact's queues changed). */
  fun forgetContact(contactId: Long) {
    contactCache.remove(contactId)
  }
}
