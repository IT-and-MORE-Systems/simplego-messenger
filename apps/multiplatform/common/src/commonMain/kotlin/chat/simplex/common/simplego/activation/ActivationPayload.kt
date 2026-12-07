package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.*

enum class DeviceClass(val json: String) {
  PHONE("phone"),
  DESKTOP("desktop");

  companion object {
    fun fromJson(s: String): DeviceClass? = entries.firstOrNull { it.json == s }
  }
}

/** The network mode of the activation. [strictness]: `tor_required` 2, `tor_optional` 1, `direct` 0. */
enum class NetworkMode(val json: String, private val strictness: Int) {
  TOR_REQUIRED("tor_required", 2),
  TOR_OPTIONAL("tor_optional", 1),
  DIRECT("direct", 0);

  fun isLessStrictThan(other: NetworkMode): Boolean = strictness < other.strictness

  /** The host rule of this mode for one server address or group link. */
  internal fun check(kinds: List<HostKind>): String? {
    val onion = HostKind.ONION in kinds
    val clearnet = HostKind.CLEARNET in kinds
    return when (this) {
      TOR_REQUIRED -> if (onion) null else "tor_required needs an onion host in every address"
      TOR_OPTIONAL -> if (onion && clearnet) null else "tor_optional needs an onion host and a clearnet host in every address"
      DIRECT -> if (clearnet) null else "direct needs a clearnet host in every address"
    }
  }

  /**
   * The host rule for one queue of the support address (its hosts with the `srv` hosts; for a short
   * link the link host and the `h` hosts). As for the servers, except in `tor_optional`: support is
   * reachable only over Tor, so an onion host and no clearnet host (section 7, amended 2026-11-23).
   */
  internal fun checkSupport(kinds: List<HostKind>): String? = when {
    this != TOR_OPTIONAL -> check(kinds)
    HostKind.ONION !in kinds -> "tor_optional needs an onion host in the support address"
    HostKind.CLEARNET in kinds -> "tor_optional allows no clearnet host in the support address (support is reachable only over Tor)"
    else -> null
  }

  companion object {
    fun fromJson(s: String): NetworkMode? = entries.firstOrNull { it.json == s }
  }
}

/**
 * A decrypted and checked payload (section 7, with section 12 and section 13). It holds server
 * passwords, the support address, the update key and the directory, so [toString] shows none of
 * them; [wipe] clears the update key bytes. The strings cannot be cleared on the JVM.
 *
 * [supportAddress] is null when the file carries none (section 13): the installation then has no
 * support contact. [features] and [directory] are null when the file carries none (section 12).
 */
class ActivationPayload internal constructor(
  val payloadVersion: Int,
  val kind: ActivationFileKind,
  val fileId: String,
  val issuedAt: String,
  val customerRef: String,
  val deviceClass: DeviceClass,
  val networkMode: NetworkMode,
  val smpServers: List<String>,
  val xftpServers: List<String>,
  val supportAddress: String?,
  private val updateKeyBytes: ByteArray?,
  val sequence: Long,
  val features: Features?,
  val directory: Directory?,
) {
  /** A copy of the 32-byte update key, or null for an update without a new key. The caller wipes it. */
  fun updateKey(): ByteArray? = updateKeyBytes?.copyOf()

  val hasUpdateKey: Boolean get() = updateKeyBytes != null
  val hasSupportAddress: Boolean get() = supportAddress != null
  val hasFeatures: Boolean get() = features != null
  val hasDirectory: Boolean get() = directory != null

  fun wipe() {
    updateKeyBytes?.fill(0)
  }

  override fun toString(): String =
    "ActivationPayload(${kind.json}, file_id $fileId, issued_at $issuedAt, customer_ref $customerRef, ${deviceClass.json}, " +
      "${networkMode.json}, sequence $sequence, ${smpServers.size} smp, ${xftpServers.size} xftp, " +
      "support address ${if (supportAddress != null) "<hidden>" else "none"}, " +
      "update_key ${if (updateKeyBytes != null) "<hidden>" else "none"}" +
      (if (features != null) ", features ${features.profile}" else "") + (if (directory != null) ", directory" else "") + ")"

  internal companion object {
    const val PAYLOAD_VERSION = 1
    private val ISSUED_AT = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z""")

    const val SUPPORT_NULL = "support_address is null: a file without a support contact leaves the field out"
    const val SUPPORT_EMPTY = "support_address is an empty string: a file without a support contact leaves the field out"
    const val SUPPORT_TYPE = "support_address must be a string"

    /** `YYYY-MM-DDTHH:MM:SSZ` with a real calendar date. */
    fun isRfc3339UtcSeconds(s: String): Boolean {
      if (!ISSUED_AT.matches(s)) return false
      val y = s.substring(0, 4).toInt()
      val mo = s.substring(5, 7).toInt()
      val d = s.substring(8, 10).toInt()
      val leap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
      val days = when (mo) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (leap) 29 else 28
        else -> return false
      }
      return d in 1..days && s.substring(11, 13).toInt() < 24 && s.substring(14, 16).toInt() < 60 && s.substring(17, 19).toInt() < 60
    }
  }

  /**
   * Step 6, last: the server, support address and group link rules. Every address is parsed first
   * (fingerprint, password, hosts, the short link and group link grammar), then the network mode
   * rules are checked over all of them, then every group link's server must be one of servers.smp
   * (section 12.4).
   */
  internal fun checkAddresses() {
    if (smpServers.isEmpty() || xftpServers.isEmpty()) throw badPayload("servers.smp and servers.xftp need at least one address each")
    class Checked(val name: String, val kinds: List<HostKind>, val support: Boolean)
    val addresses = ArrayList<Checked>()
    val smp = smpServers.mapIndexed { i, a -> prefixed("servers.smp[$i]") { ServerAddress.parse(a, "smp") } }
    val xftp = xftpServers.mapIndexed { i, a -> prefixed("servers.xftp[$i]") { ServerAddress.parse(a, "xftp") } }
    smp.forEachIndexed { i, s -> addresses += Checked("servers.smp[$i]", s.hostKinds, false) }
    xftp.forEachIndexed { i, s -> addresses += Checked("servers.xftp[$i]", s.hostKinds, false) }
    if (supportAddress != null) {
      val support = SupportAddress.parse(supportAddress)
      support.queues.forEachIndexed { i, q ->
        addresses += Checked(if (support.isShortLink) "support_address short link server" else "support_address queue $i", q.hostKinds, true)
      }
    }
    val groupServers = directory?.groups.orEmpty().mapIndexed { i, g ->
      val name = "directory.groups[$i].link"
      val link = prefixed(name) { GroupLink.parse(g.link) }
      addresses += Checked(name, link.server.hostKinds, false)
      name to link.server
    }
    for (a in addresses) {
      val broken = if (a.support) networkMode.checkSupport(a.kinds) else networkMode.check(a.kinds)
      if (broken != null) throw ActivationRefusal(RefusalReason.NETWORK_MODE_RULE, "network mode rule broken: ${a.name}: $broken")
    }
    for ((name, server) in groupServers) {
      if (smp.none { server.sameServer(it) }) {
        throw badPayload("$name: the link's server (hosts, port and key hash c) is not one of servers.smp")
      }
    }
  }
}

/**
 * A payload as read in step 5, before step 6: [networkModeValue] is the string as read, its value is
 * checked only after the device class (order of checks, clarified 2026-11-21 11:00).
 */
internal class RawPayload private constructor(
  val payloadVersion: Int,
  val kind: ActivationFileKind,
  val fileId: String,
  val issuedAt: String,
  val customerRef: String,
  val deviceClass: DeviceClass,
  val networkModeValue: String,
  val smpServers: List<String>,
  val xftpServers: List<String>,
  val supportAddress: String?,
  private val updateKeyBytes: ByteArray?,
  val sequence: Long,
  val features: Features?,
  val directory: Directory?,
) {
  fun wipe() {
    updateKeyBytes?.fill(0)
  }

  /** Step 6 right after the device class: a desktop-only switch may be off or ask in a phone file, not on. */
  fun checkClassRules() {
    features?.checkClass(deviceClass)
  }

  /** Step 6 after the device class and its switch rule: the network mode value, then the addresses. */
  fun finish(): ActivationPayload {
    val mode = NetworkMode.fromJson(networkModeValue) ?: throw badPayload("network_mode must be tor_required, tor_optional or direct")
    val p = ActivationPayload(
      payloadVersion, kind, fileId, issuedAt, customerRef, deviceClass, mode, smpServers, xftpServers, supportAddress,
      updateKeyBytes, sequence, features, directory,
    )
    p.checkAddresses()
    return p
  }

  companion object {
    /**
     * Step 5: parses the UTF-8 JSON object and checks the fields strictly (section 7; section 12
     * inside `features` and `directory`; section 13 for `support_address`). Unknown top-level fields
     * are ignored. The kind must match the container's kind.
     */
    fun parse(plaintext: ByteArray, container: ActivationFileKind): RawPayload {
      val text = strictUtf8(plaintext) ?: throw badPayload("the payload is not UTF-8")
      val obj = StrictJson.parseObject(text)

      val payloadVersion = obj.requiredInteger("payload_version")
      val kind = ActivationFileKind.fromJson(obj.requiredString("kind")) ?: throw badPayload("kind must be activation or update")
      val fileId = obj.requiredString("file_id")
      val issuedAt = obj.requiredString("issued_at")
      val customerRef = obj.requiredString("customer_ref")
      val deviceClass = DeviceClass.fromJson(obj.requiredString("device_class")) ?: throw badPayload("device_class must be phone or desktop")
      val networkModeValue = obj.requiredString("network_mode")
      val servers = obj["servers"] as? JsonObject ?: throw badPayload("servers must be an object")
      val smp = servers.stringList("smp", "servers.smp")
      val xftp = servers.stringList("xftp", "servers.xftp")
      val supportAddress = when (val e = obj["support_address"]) {
        null -> null
        is JsonNull -> throw badPayload(ActivationPayload.SUPPORT_NULL)
        is JsonPrimitive -> if (!e.isString) throw badPayload(ActivationPayload.SUPPORT_TYPE) else e.content
        else -> throw badPayload(ActivationPayload.SUPPORT_TYPE)
      }
      // As in the generator, null counts as absent here: optional in an update, refused as missing in an activation.
      val updateKeyHex = when (val e = obj["update_key"]) {
        null, is JsonNull -> null
        else -> (e as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw badPayload("update_key must be a string")
      }
      val sequence = obj.requiredInteger("sequence")
      val features = obj["features"]?.let { Features.parse(it) }
      val directory = obj["directory"]?.let { Directory.parse(it) }

      if (payloadVersion != ActivationPayload.PAYLOAD_VERSION.toLong()) throw badPayload("payload_version must be 1")
      if (kind != container) throw ActivationRefusal(RefusalReason.KIND_MISMATCH, "the payload kind does not match the container")
      if (lowerHexToBytes(fileId, 16) == null) throw badPayload("file_id must be 32 lowercase hex characters")
      if (!ActivationPayload.isRfc3339UtcSeconds(issuedAt)) throw badPayload("issued_at must be UTC, RFC 3339, seconds, Z")
      if (customerRef.isEmpty() || customerRef.length > 32 || !customerRef.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' }) {
        throw badPayload("customer_ref: only A-Z a-z 0-9 -, 1 to 32 characters")
      }
      if (updateKeyHex == null && kind == ActivationFileKind.ACTIVATION) throw badPayload("update_key is required in an activation file")
      val updateKey = updateKeyHex?.let { lowerHexToBytes(it, 32) ?: throw badPayload("update_key must be 64 lowercase hex characters") }
      if (supportAddress == "") throw badPayload(ActivationPayload.SUPPORT_EMPTY)
      if (kind == ActivationFileKind.UPDATE && sequence < 1) throw badPayload("sequence starts at 1 in an update file")
      if (directory != null && kind == ActivationFileKind.UPDATE) {
        throw badPayload("directory is carried only in activation files, never in an update")
      }
      return RawPayload(
        payloadVersion.toInt(), kind, fileId, issuedAt, customerRef, deviceClass, networkModeValue, smp, xftp, supportAddress,
        updateKey, sequence, features, directory,
      )
    }

    private fun JsonObject.stringList(name: String, label: String): List<String> {
      val a = this[name] as? JsonArray ?: throw badPayload("$label must be a list of addresses")
      return a.map { e ->
        val p = e as? JsonPrimitive
        if (p == null || !p.isString) throw badPayload("$label must be a list of addresses")
        p.content
      }
    }
  }
}
