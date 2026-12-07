package chat.simplex.common.simplego.activation

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

// Server, support and group link addresses and their hosts (section 7 with the amendments of
// 2026-11-19 23:10, 2026-11-21 "Short links", "Short link grammar" and "Server fingerprint",
// 2026-11-23, and section 12.4 for group links). A strict subset of what simplexmq parses; the
// reference is the generator of the Admin app (simplego-provisioning src/activation/hosts.rs).

enum class HostKind { ONION, CLEARNET }

internal object Base32 {
  private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"

  /** RFC 4648 base32 without padding, lowercase, as in onion names; null for any other character. */
  fun decode(s: String): ByteArray? {
    val out = java.io.ByteArrayOutputStream(s.length * 5 / 8)
    var acc = 0
    var bits = 0
    for (c in s) {
      val v = ALPHABET.indexOf(c)
      if (v < 0) return null
      acc = (acc shl 5) or v
      bits += 5
      if (bits >= 8) {
        bits -= 8
        out.write((acc shr bits) and 0xff)
      }
      acc = acc and ((1 shl bits) - 1)
    }
    return out.toByteArray()
  }
}

internal object Base64Url {
  private fun value(c: Char): Int = when (c) {
    in 'A'..'Z' -> c - 'A'
    in 'a'..'z' -> c - 'a' + 26
    in '0'..'9' -> c - '0' + 52
    '-' -> 62
    '_' -> 63
    else -> -1
  }

  /**
   * Canonical base64url (RFC 4648 section 5): `A-Z a-z 0-9 - _`, without padding or padded with `=`
   * to a multiple of 4 characters, and the unused low bits of the last character zero. Both padding
   * forms parse in simplexmq (`base64urlP`).
   */
  fun decode(s: String): ByteArray? {
    val body = s.trimEnd('=')
    val pad = s.length - body.length
    val rem = body.length % 4
    if (rem == 1 || (pad > 0 && (s.length % 4 != 0 || pad != (4 - rem) % 4))) return null
    val out = java.io.ByteArrayOutputStream(body.length * 3 / 4)
    var acc = 0
    var bits = 0
    for (c in body) {
      val v = value(c)
      if (v < 0) return null
      acc = (acc shl 6) or v
      bits += 6
      if (bits >= 8) {
        bits -= 8
        out.write((acc shr bits) and 0xff)
        acc = acc and ((1 shl bits) - 1)
      }
    }
    return if (acc == 0) out.toByteArray() else null
  }

  /** A server key hash: 32 bytes, 43 characters without padding or 44 with one trailing `=`. */
  fun isKeyHash(s: String): Boolean = (s.length == 43 || s.length == 44) && decode(s)?.size == 32

  /** Unpadded base64url of exactly 32 bytes: 43 characters, canonical. */
  fun is32Unpadded(s: String): Boolean = s.length == 43 && isKeyHash(s)
}

internal object OnionV3 {
  private val CHECKSUM_PREFIX = ".onion checksum".toByteArray(Charsets.US_ASCII)
  private const val VERSION: Byte = 3

  fun checksum(publicKey: ByteArray, version: Byte): ByteArray = sha3_256(CHECKSUM_PREFIX, publicKey, byteArrayOf(version)).copyOf(2)

  /**
   * 56 base32 characters plus `.onion`, decoding to a 32-byte public key, the 2-byte checksum (the
   * first bytes of SHA3-256 over ".onion checksum", the key and the version) and the version 0x03.
   */
  fun isValid(host: String): Boolean {
    val lower = host.lowercase()
    if (!lower.endsWith(".onion")) return false
    val label = lower.removeSuffix(".onion")
    if (label.length != 56) return false
    val raw = Base32.decode(label) ?: return false
    if (raw.size != 35 || raw[34] != VERSION) return false
    return raw.copyOfRange(32, 34).contentEquals(checksum(raw.copyOfRange(0, 32), VERSION))
  }
}

internal object Hosts {
  /**
   * Onion or clearnet. A host ending in `.onion` that is not a valid v3 name is refused; it never
   * counts as clearnet. Onion names must be lower case: simplexmq reads an onion host only from
   * `a-z 0-9` and refuses any other `.onion` host.
   */
  fun classify(host: String): HostKind {
    if (host.isEmpty()) throw badPayload("empty host")
    if (!host.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-' }) {
      throw badPayload("host ${mask(host)} has an invalid character")
    }
    return if (host.lowercase().endsWith(".onion")) {
      when {
        host.any { it in 'A'..'Z' } -> throw badPayload("${mask(host.lowercase())} is not accepted: onion names must be lower case")
        OnionV3.isValid(host) -> HostKind.ONION
        else -> throw badPayload("${mask(host)} is not a valid v3 onion name")
      }
    } else {
      HostKind.CLEARNET
    }
  }

  /** `abcd...wxyz.onion` for onion hosts, `abcd...wxyz` for others. */
  fun mask(host: String): String {
    val onion = host.endsWith(".onion")
    val label = if (onion) host.removeSuffix(".onion") else host
    val suffix = if (onion) ".onion" else ""
    val cps = label.codePoints().toArray()
    return if (cps.size <= 8) "*".repeat(maxOf(cps.size, 1)) + suffix
    else String(cps, 0, 4) + "..." + String(cps, cps.size - 4, 4) + suffix
  }
}

/** Runs [block] and puts [prefix] in front of the detail of a bad_payload refusal. */
internal inline fun <T> prefixed(prefix: String, block: () -> T): T =
  try {
    block()
  } catch (e: ActivationRefusal) {
    if (e.reason == RefusalReason.BAD_PAYLOAD) throw badPayload("$prefix: ${e.message}") else throw e
  }

/**
 * An `smp://` or `xftp://` server address: fingerprint (the server key hash), optional password,
 * one or more hosts separated by commas, optional port. [toString] masks the hosts and never shows
 * the password.
 */
class ServerAddress internal constructor(
  val scheme: String,
  val fingerprint: String,
  private val password: String?,
  val hosts: List<String>,
  val port: Int?,
) {
  val hasPassword: Boolean get() = password != null
  val hostKinds: List<HostKind> get() = hosts.map { Hosts.classify(it) }

  internal fun withMoreHosts(more: List<String>) = ServerAddress(scheme, fingerprint, password, hosts + more, port)

  /** The same server as [other]: the same hosts in the same order, the same port, the same key hash as bytes. */
  internal fun sameServer(other: ServerAddress): Boolean {
    val fp = Base64Url.decode(fingerprint) ?: return false
    val otherFp = Base64Url.decode(other.fingerprint) ?: return false
    return hosts == other.hosts && port == other.port && fp.contentEquals(otherFp)
  }

  override fun toString(): String =
    "$scheme://${Hosts.mask(fingerprint)}${if (password != null) ":<hidden>" else ""}@" +
      hosts.joinToString(",") { Hosts.mask(it) } + (port?.let { ":$it" } ?: "")

  companion object {
    /** A server password as simplexmq `basicAuth` accepts it, restricted to ASCII: printable, no space, `@`, `:` or `/`. */
    private fun isValidPassword(p: String): Boolean = p.isNotEmpty() && p.all { it in '!'..'~' && it != '@' && it != ':' && it != '/' }

    /** `scheme://fingerprint[:password]@host[,host...][:port]` */
    internal fun parse(address: String, scheme: String): ServerAddress {
      val prefix = "$scheme://"
      if (!address.startsWith(prefix)) throw badPayload("a $scheme server address must start with $prefix")
      val rest = address.substring(prefix.length)
      val at = rest.lastIndexOf('@')
      if (at < 0) throw badPayload("$scheme address without @")
      val credentials = rest.substring(0, at)
      val hostPart = rest.substring(at + 1)
      val colon = credentials.indexOf(':')
      val fingerprint = if (colon < 0) credentials else credentials.substring(0, colon)
      val password = if (colon < 0) null else credentials.substring(colon + 1)
      if (!Base64Url.isKeyHash(fingerprint)) {
        throw badPayload("$scheme address: the fingerprint must be the server key hash, 32 bytes as base64url (43 characters, or 44 with one trailing =)")
      }
      if (password != null && !isValidPassword(password)) {
        throw badPayload("$scheme address: invalid password (printable ASCII without space, @, : and /)")
      }
      val portColon = hostPart.lastIndexOf(':')
      val hostList = if (portColon < 0) hostPart else hostPart.substring(0, portColon)
      val port = if (portColon < 0) null else {
        val p = hostPart.substring(portColon + 1)
        p.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toIntOrNull()?.takeIf { it in 1..65535 }
          ?: throw badPayload("$scheme address: invalid port")
      }
      val hosts = hostList.split(',')
      prefixed("$scheme address") { hosts.forEach { Hosts.classify(it) } }
      return ServerAddress(scheme, fingerprint, password, hosts, port)
    }
  }
}

/** A short link (section 7 short link grammar; 12.4 for group links): its key and its server. */
internal class ShortLink(val host: String, val key: String, val server: ServerAddress)

internal object ShortLinks {
  /** The link type of a short link path `<t>#...` or `<t>/#...`: type, with slash, fragment; null if not one. */
  fun type(path: String): Triple<Int, Boolean, String>? {
    if (path.isEmpty()) return null
    val t = path.codePointAt(0)
    val rest = path.substring(Character.charCount(t))
    return when {
      rest.startsWith("#") -> Triple(t, false, rest.substring(1))
      rest.startsWith("/#") -> Triple(t, true, rest.substring(2))
      else -> null
    }
  }

  /**
   * `https://<host>/<t>#<key43>[?<param>(&<param>)*]` with the parameters `h`, `p` and `c`, each at
   * most once, `c` required. The server is the link host plus the `h` hosts, the `p` port and `c` as
   * the fingerprint. Details start with [what].
   */
  fun parse(what: String, t: Char, host: String, fragment: String): ShortLink {
    if (host.contains(':')) throw badPayload("$what: a port in front of /$t is not accepted; use ?p=<port>")
    prefixed("$what: short link host") { Hosts.classify(host) }
    val q = fragment.indexOf('?')
    val key = if (q < 0) fragment else fragment.substring(0, q)
    val query = if (q < 0) null else fragment.substring(q + 1)
    if (key.isEmpty()) throw badPayload("$what: short link without key")
    if (!Base64Url.is32Unpadded(key)) throw badPayload("$what: the short link key must be 43 characters of unpadded base64url (32 bytes)")
    val hosts = arrayListOf(host)
    var hSeen = false
    var port: Int? = null
    var keyHash: String? = null
    if (query != null) {
      if (query.isEmpty()) throw badPayload("$what: empty parameter list after ?")
      for (pair in query.split('&')) {
        val eq = pair.indexOf('=')
        if (eq < 0) throw badPayload("$what: malformed short link parameter (expected name=value)")
        val name = pair.substring(0, eq)
        val value = pair.substring(eq + 1)
        if (name.isEmpty() || value.isEmpty()) throw badPayload("$what: malformed short link parameter (empty name or value)")
        fun twice() = badPayload("$what: short link parameter $name appears twice")
        when (name) {
          "h" -> {
            if (hSeen) throw twice()
            hSeen = true
            val v = value.replace("%2C", ",").replace("%2c", ",")
            if (v.contains('%')) throw badPayload("$what: h parameter: only %2C is allowed as an escape")
            for (h in v.split(',')) {
              if (h.isEmpty()) throw badPayload("$what: h parameter: empty host")
              prefixed("$what: h parameter") { Hosts.classify(h) }
              hosts += h
            }
          }
          "p" -> {
            if (port != null) throw twice()
            port = value.takeIf { !it.startsWith('0') && it.length <= 5 && it.all { c -> c in '0'..'9' } }?.toInt()?.takeIf { it in 1..65535 }
              ?: throw badPayload("$what: p parameter: the port must be 1 to 65535, decimal, no leading zero")
          }
          "c" -> {
            if (keyHash != null) throw twice()
            if (!Base64Url.is32Unpadded(value)) {
              throw badPayload("$what: c parameter: the server key hash must be 43 characters of unpadded base64url (32 bytes)")
            }
            keyHash = value
          }
          else -> {
            val shown = if (name.length <= 16 && name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }) " \"$name\"" else ""
            throw badPayload("$what: unknown short link parameter$shown; only h, p and c are accepted")
          }
        }
      }
    }
    val fingerprint = keyHash ?: throw badPayload("$what: short link without c (the server key hash); c is required")
    return ShortLink(host, key, ServerAddress("smp", fingerprint, null, hosts, port))
  }
}

/**
 * The support contact address and the SMP servers a client connects to for it. Long form
 * (`simplex:/contact#/?v=...&smp=...` or `https://<host>/contact#/?...`): the queues of the decoded
 * `smp` parameter, with the hosts of `srv`; the host in front of `/contact` is only link notation.
 * Short link (`https://<host>/a#<key>?...`): one server, the link host plus the `h` hosts.
 */
class SupportAddress internal constructor(val isShortLink: Boolean, val queues: List<ServerAddress>) {
  override fun toString(): String = "SupportAddress(${if (isShortLink) "short link" else "long form"}, ${queues.joinToString()})"

  companion object {
    private const val EXPECTED = "support address: expected simplex:/contact#/?..., https://<host>/contact#/?... or https://<host>/a#..."

    private fun shortTypeError(t: Int): ActivationRefusal = badPayload(
      when (t) {
        'i'.code -> "support address: /i# is a one-time invitation link, not a contact address"
        'c'.code, 'C'.code -> "support address: /c# is a channel link, not a contact address"
        'g'.code, 'G'.code -> "support address: /g# is a group link, not a contact address"
        'r'.code, 'R'.code -> "support address: /r# is a chat relay link, not a contact address"
        'A'.code -> "support address: upper case /A# is not accepted; write /a#"
        else -> "support address: unknown short link type"
      }
    )

    internal fun parse(address: String): SupportAddress {
      val query: String
      if (address.startsWith("simplex:/contact#/?")) {
        query = address.removePrefix("simplex:/contact#/?")
      } else if (address.startsWith("https://")) {
        val rest = address.removePrefix("https://")
        val slash = rest.indexOf('/')
        if (slash < 0) throw badPayload("support address: no path")
        val host = rest.substring(0, slash)
        val path = rest.substring(slash + 1)
        if (host.isEmpty()) throw badPayload("support address: invalid link host")
        if (path.startsWith("contact#/?")) {
          val validHost = try {
            Hosts.classify(host); true
          } catch (e: ActivationRefusal) {
            false
          }
          if (!validHost) throw badPayload("support address: invalid link host")
          query = path.removePrefix("contact#/?")
        } else {
          val (t, slashForm, fragment) = ShortLinks.type(path)
            ?: throw badPayload("support address: expected https://<host>/contact#/?... or https://<host>/a#...")
          if (t != 'a'.code) throw shortTypeError(t)
          if (slashForm) throw badPayload("support address: /a/# is not accepted; write /a#")
          val link = ShortLinks.parse("support address", 'a', host, fragment)
          return SupportAddress(true, listOf(link.server))
        }
      } else if (address.startsWith("simplex:/") && ShortLinks.type(address.substring(9)) != null) {
        throw badPayload("support address: the simplex:/ short link form is not accepted; use https://<host>/a#...")
      } else {
        throw badPayload(EXPECTED)
      }
      var v: String? = null
      var smp: String? = null
      for ((name, value) in prefixed("support address") { queryPairs(query) }) {
        when (name) {
          "v" -> v = value
          "smp" -> smp = value
          else -> throw badPayload("support address: unknown parameter; a contact address carries only v and smp")
        }
      }
      if (v == null) throw badPayload("support address: no v parameter (the agent version range)")
      prefixed("support address: v parameter") { parseVersionRange(percentDecode(v)) }
      if (smp == null) throw badPayload("support address: no smp parameter")
      val decoded = prefixed("support address") { percentDecode(smp) }
      // Queues are separated by `;` (`%3B` in the address), because the comma separates the hosts
      // of one server (simplexmq `connReqUriP`).
      val queues = decoded.split(';').mapIndexed { i, q -> prefixed("support address queue $i") { parseQueueUri(q) } }
      return SupportAddress(false, queues)
    }

    /**
     * The `name=value` pairs of a query string, still percent-encoded. Refused: an empty pair, a pair
     * without `=`, an empty name or value, a repeated name, a raw `;` and a raw `+`.
     */
    private fun queryPairs(q: String): List<Pair<String, String>> {
      if (q.contains(';') || q.contains('+')) throw badPayload("a raw ; or + in the parameters; write %3B or %2B")
      val out = ArrayList<Pair<String, String>>()
      for (pair in q.split('&')) {
        val eq = pair.indexOf('=')
        if (eq < 0) throw badPayload("malformed parameter (expected name=value)")
        val name = pair.substring(0, eq)
        val value = pair.substring(eq + 1)
        if (name.isEmpty() || value.isEmpty()) throw badPayload("malformed parameter (empty name or value)")
        if (out.any { it.first == name }) {
          val shown = if (name.length <= 8 && name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }) " $name" else ""
          throw badPayload("parameter$shown appears twice")
        }
        out += name to value
      }
      return out
    }

    /** `n` or `n-m`, decimal 1 to 65535 without leading zeros, `n <= m`. Returns the highest version. */
    private fun parseVersionRange(s: String): Int {
      fun num(p: String): Int? =
        p.takeIf { it.isNotEmpty() && !it.startsWith('0') && it.length <= 5 && it.all { c -> c in '0'..'9' } }?.toInt()?.takeIf { it <= 65535 }
      fun bad() = badPayload("expected a version range like 2-7")
      val dash = s.indexOf('-')
      val lo: Int
      val hi: Int
      if (dash < 0) {
        lo = num(s) ?: throw bad(); hi = lo
      } else {
        lo = num(s.substring(0, dash)) ?: throw bad()
        hi = num(s.substring(dash + 1)) ?: throw bad()
      }
      if (lo > hi) throw badPayload("the lower version is above the upper one")
      return hi
    }

    /** DER prefix of an X25519 SubjectPublicKeyInfo (RFC 8410), the form of the `dh` key. */
    private val X25519_SPKI_PREFIX = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x6e, 0x03, 0x21, 0x00)

    /**
     * One SMP queue URI of the `smp` parameter, already percent-decoded once:
     * `smp://<key hash>@<host>[,<host>...][:<port>]/<sender id>#/?<params>`, params `v` (required,
     * highest version at least 2), `dh` (X25519 key, required), `srv` (further hosts, added to the
     * server's hosts as upstream does), `q` (`m` or `c`) and `k` (`s`).
     */
    private fun parseQueueUri(q: String): ServerAddress {
      if (!q.startsWith("smp://")) throw badPayload("not an smp:// queue address")
      val rest = q.removePrefix("smp://")
      val slash = rest.indexOf('/')
      if (slash < 0) throw badPayload("no sender id after the server")
      var server = ServerAddress.parse("smp://${rest.substring(0, slash)}", "smp")
      if (server.hasPassword) throw badPayload("the queue server must not carry a password")
      val afterServer = rest.substring(slash + 1)
      val sep = afterServer.indexOf("#/?")
      if (sep < 0) throw badPayload("expected <sender id>#/?<parameters> after the server")
      val senderId = afterServer.substring(0, sep)
      if (Base64Url.decode(senderId)?.isNotEmpty() != true) throw badPayload("the sender id must be canonical base64url")
      var version: Int? = null
      var dh: String? = null
      for ((name, raw) in queryPairs(afterServer.substring(sep + 3))) {
        val value = percentDecode(raw)
        when {
          name == "v" -> version = prefixed("v parameter") { parseVersionRange(value) }
          name == "dh" -> dh = value
          name == "srv" -> {
            val more = value.split(',')
            prefixed("srv parameter") { more.forEach { Hosts.classify(it) } }
            server = server.withMoreHosts(more)
          }
          name == "q" && (value == "m" || value == "c") -> {}
          name == "k" && value == "s" -> {}
          name == "q" || name == "k" -> throw badPayload("invalid $name parameter")
          else -> throw badPayload("unknown parameter; a queue carries only v, dh, srv, q and k")
        }
      }
      if (version == null) throw badPayload("no v parameter (the SMP client version range)")
      // Below version 2 the client rewrites the hosts of SimpleX preset servers, so the hosts would
      // not be the ones checked here.
      if (version < 2) throw badPayload("v parameter: the highest version must be at least 2")
      if (dh == null) throw badPayload("no dh parameter (the X25519 key)")
      val key = Base64Url.decode(dh) ?: ByteArray(0)
      if (key.size != 44 || !key.copyOfRange(0, 12).contentEquals(X25519_SPKI_PREFIX)) {
        throw badPayload("dh parameter: expected an X25519 public key (44 bytes DER, base64url)")
      }
      return server
    }
  }
}

/**
 * A group link of `directory.groups[].link` (section 12.4): only the short form
 * `https://<host>/g#<key>?...` with the support short link grammar. The core joins on the link's own
 * server, so the hosts for the mode rules are the link host plus the `h` hosts.
 */
class GroupLink internal constructor(val server: ServerAddress) {
  override fun toString(): String = "GroupLink($server)"

  internal companion object {
    private const val W = "group link"
    private const val LONG_FORM = "group link: the long form is not accepted; a group link is a short link https://<host>/g#..."
    private const val EXPECTED_G = "group link: expected https://<host>/g#..."

    private fun isLong(p: String) = p.startsWith("contact#") || p.startsWith("contact/#")

    fun parse(link: String): GroupLink {
      if (link.startsWith("simplex:/")) {
        val rest = link.removePrefix("simplex:/")
        if (isLong(rest)) throw badPayload(LONG_FORM)
        if (ShortLinks.type(rest) != null) throw badPayload("$W: the simplex:/ short link form is not accepted; use https://<host>/g#...")
        throw badPayload(EXPECTED_G)
      }
      if (!link.startsWith("https://")) throw badPayload(EXPECTED_G)
      val rest = link.removePrefix("https://")
      val slash = rest.indexOf('/')
      if (slash < 0) throw badPayload(EXPECTED_G)
      val host = rest.substring(0, slash)
      val path = rest.substring(slash + 1)
      if (host.isEmpty()) throw badPayload("$W: invalid link host")
      if (isLong(path)) throw badPayload(LONG_FORM)
      val (t, slashForm, fragment) = ShortLinks.type(path) ?: throw badPayload(EXPECTED_G)
      if (t == 'g'.code && !slashForm) return GroupLink(ShortLinks.parse(W, 'g', host, fragment).server)
      throw badPayload(
        when (t) {
          'g'.code -> "$W: /g/# is not accepted; write /g#"
          'G'.code -> "$W: upper case /G# is not accepted; write /g#"
          'a'.code, 'A'.code -> "$W: /a# is a contact address, not a group link"
          'i'.code -> "$W: /i# is a one-time invitation link, not a group link"
          'c'.code, 'C'.code -> "$W: /c# is a channel link; the directory takes only groups"
          'r'.code, 'R'.code -> "$W: /r# is a chat relay link, not a group link"
          else -> "$W: unknown short link type"
        }
      )
    }
  }
}

/** Percent decoding to UTF-8; an invalid escape or malformed UTF-8 is refused. */
internal fun percentDecode(s: String): String {
  val bytes = s.toByteArray(Charsets.UTF_8)
  val out = java.io.ByteArrayOutputStream(bytes.size)
  var i = 0
  while (i < bytes.size) {
    val b = bytes[i]
    if (b == '%'.code.toByte()) {
      val v = if (i + 3 <= bytes.size) {
        String(bytes, i + 1, 2, Charsets.ISO_8859_1).takeIf { h -> h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } }?.toInt(16)
      } else null
      out.write(v ?: throw badPayload("invalid percent encoding"))
      i += 3
    } else {
      out.write(b.toInt())
      i++
    }
  }
  return strictUtf8(out.toByteArray()) ?: throw badPayload("percent encoding is not UTF-8")
}

/** UTF-8 that refuses malformed input instead of replacing it. */
internal fun strictUtf8(bytes: ByteArray): String? = try {
  Charsets.UTF_8.newDecoder()
    .onMalformedInput(CodingErrorAction.REPORT)
    .onUnmappableCharacter(CodingErrorAction.REPORT)
    .decode(ByteBuffer.wrap(bytes))
    .toString()
} catch (e: CharacterCodingException) {
  null
}

internal fun badPayload(detail: String) = ActivationRefusal(RefusalReason.BAD_PAYLOAD, detail)
