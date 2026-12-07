package chat.simplex.common.simplego.activation

import chat.simplex.common.simplego.activation.ActivationPayloadTest.Companion.FP_SMP
import chat.simplex.common.simplego.activation.ActivationPayloadTest.Companion.FP_XFTP
import kotlin.test.*

class ActivationHostsTest {
  companion object {
    const val ONION_SMP = "testonlysmpatestonlysmpatestonlysmpatestonlysmpatesas6yd.onion"
    const val ONION_XFTP = "testonlyxftpatestonlyxftpatestonlyxftpatestonlyxftpf3iad.onion"
    const val ONION_SUPPORT = "testonlysupporttestonlysupporttestonlysupporttestonoynqd.onion"
    // Computed by the Admin app's own test from the Tor v3 specification.
    const val ONION_REFERENCE = "testonlytestonlytestonlytestonlytestonlytestonlytesf6cyd.onion"

    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"

    fun base32Encode(data: ByteArray): String {
      val out = StringBuilder()
      var acc = 0
      var bits = 0
      for (b in data) {
        acc = (acc shl 8) or (b.toInt() and 0xff)
        bits += 8
        while (bits >= 5) {
          bits -= 5
          out.append(ALPHABET[(acc shr bits) and 31])
        }
        acc = acc and ((1 shl bits) - 1)
      }
      if (bits > 0) out.append(ALPHABET[(acc shl (5 - bits)) and 31])
      return out.toString()
    }

    fun onion(publicKey: ByteArray, version: Byte = 3, checksumVersion: Byte = version): String =
      base32Encode(publicKey + OnionV3.checksum(publicKey, checksumVersion) + byteArrayOf(version)) + ".onion"
  }

  private fun refusedDetail(block: () -> Unit): String {
    val r = refusalsAsResult(block)
    assertTrue(r is ActivationResult.Refused, "expected a refusal")
    assertEquals(RefusalReason.BAD_PAYLOAD, r.reason)
    return r.detail
  }

  @Test
  fun base32Rfc4648Vectors() {
    val cases = mapOf("" to "", "my" to "f", "mzxq" to "fo", "mzxw6" to "foo", "mzxw6yq" to "foob", "mzxw6ytb" to "fooba", "mzxw6ytboi" to "foobar")
    for ((encoded, plain) in cases) {
      assertEquals(plain, String(Base32.decode(encoded)!!, Charsets.US_ASCII), encoded)
      assertEquals(encoded, base32Encode(plain.toByteArray()))
    }
    for (bad in listOf("MZXW6", "mzxw1", "mzxw8", "mzxw6===", "mzx w6", "mzxwé")) assertNull(Base32.decode(bad), bad)
  }

  @Test
  fun onionV3ChecksumAndVersion() {
    for (o in listOf(ONION_SMP, ONION_XFTP, ONION_SUPPORT, ONION_REFERENCE)) {
      assertTrue(OnionV3.isValid(o), o)
      assertTrue(OnionV3.isValid(o.uppercase()), o)
      assertEquals(HostKind.ONION, Hosts.classify(o))
      // simplexmq reads onion names only in lower case
      assertContains(refusedDetail { Hosts.classify(o.uppercase()) }, "must be lower case")
    }
    val key = ByteArray(32) { (it * 13 + 5).toByte() }
    assertTrue(OnionV3.isValid(onion(key)))
    assertFalse(OnionV3.isValid(onion(key, version = 4)), "version 4 with its own checksum")
    assertFalse(OnionV3.isValid(onion(key, version = 4, checksumVersion = 3)), "version byte 4, checksum of version 3")
    // every single changed character breaks the name
    for (i in 0 until 56) {
      val chars = ONION_REFERENCE.toCharArray()
      chars[i] = if (chars[i] == 'a') 'b' else 'a'
      assertFalse(OnionV3.isValid(String(chars)), "character $i")
    }
  }

  @Test
  fun anInvalidOnionIsRefusedAndNeverClearnet() {
    val broken = ONION_REFERENCE.replaceRange(10, 11, if (ONION_REFERENCE[10] == 'a') "b" else "a")
    for (host in listOf(broken, "expyuzz4wqqyqhjn.onion", "sub.$ONION_REFERENCE", "$ONION_REFERENCE.onion", ".onion", "x.onion")) {
      assertContains(refusedDetail { Hosts.classify(host) }, "not a valid v3 onion name", ignoreCase = false, message = host)
    }
    assertEquals(HostKind.CLEARNET, Hosts.classify("smp-a.example.invalid"))
    assertEquals(HostKind.CLEARNET, Hosts.classify("192.0.2.1"))
    assertEquals(HostKind.CLEARNET, Hosts.classify("onion.example.invalid"))
    for (host in listOf("", "bad_host.example.invalid", "höst.example.invalid", "a b", "[::1]", "host:1")) {
      refusedDetail { Hosts.classify(host) }
    }
  }

  @Test
  fun serverAddresses() {
    val s = ServerAddress.parse("smp://$FP_SMP:TESTPASS@$ONION_SMP,smp-a.example.invalid:5223", "smp")
    assertEquals(FP_SMP, s.fingerprint)
    assertTrue(s.hasPassword)
    assertEquals(listOf(ONION_SMP, "smp-a.example.invalid"), s.hosts)
    assertEquals(listOf(HostKind.ONION, HostKind.CLEARNET), s.hostKinds)
    assertEquals(5223, s.port)
    assertNotContains(s.toString(), "TESTPASS")
    assertNotContains(s.toString(), ONION_SMP)
    assertContains(s.toString(), ":<hidden>@test...s6yd.onion,smp-...alid:5223")

    val plain = ServerAddress.parse("xftp://$FP_XFTP@xftp-a.example.invalid", "xftp")
    assertFalse(plain.hasPassword)
    assertNull(plain.port)
    assertEquals(listOf("xftp-a.example.invalid"), plain.hosts)
    // the key hash may carry its one padding character
    assertEquals("$FP_SMP=", ServerAddress.parse("smp://$FP_SMP=@smp-a.example.invalid", "smp").fingerprint)

    val fp = FP_SMP
    for (bad in listOf(
      "xftp://$fp@host.example.invalid", "smp:/$fp@host.example.invalid", "smp://$fp.host.example.invalid",
      "smp://@host.example.invalid", "smp://F.P@host.example.invalid", "smp://$fp:@host.example.invalid",
      "smp://$fp:pa/ss@host.example.invalid", "smp://$fp:pa ss@host.example.invalid", "smp://$fp:a@b@host.example.invalid",
      "smp://$fp:pa:ss@host.example.invalid", "smp://$fp:passé@host.example.invalid",
      "smp://$fp@host.example.invalid:0", "smp://$fp@host.example.invalid:65536", "smp://$fp@host.example.invalid:x1",
      "smp://$fp@host.example.invalid:", "smp://$fp@,host.example.invalid", "smp://$fp@host.example.invalid,",
      "smp://$fp@bad_host.example.invalid", "smp://$fp@expyuzz4wqqyqhjn.onion", "smp://$fp@",
      // fingerprints: the placeholder of the first vectors, 31 bytes, padding twice, not canonical, standard base64
      "smp://TEST-ONLY-FINGERPRINT-SMP@host.example.invalid", "smp://${fp.dropLast(1)}@host.example.invalid",
      "smp://$fp==@host.example.invalid", "smp://${fp.dropLast(1)}p@host.example.invalid", "smp://${fp.replace('-', '+')}@host.example.invalid",
    )) {
      refusedDetail { ServerAddress.parse(bad, "smp") }
    }
    assertNotContains(refusedDetail { ServerAddress.parse("smp://$fp:SECRETPASS@bad_host", "smp") }, "SECRETPASS")
  }

  private fun queue(hosts: String, srv: String? = null) = ActivationPayloadTest.queue(hosts, srv)

  @Test
  fun supportAddressesInTheLongForms() {
    val simplex = SupportAddress.parse("simplex:/contact#/?v=2-7&smp=${queue(ONION_SUPPORT)}")
    assertFalse(simplex.isShortLink)
    assertEquals(listOf(listOf(ONION_SUPPORT)), simplex.queues.map { it.hosts })
    val https = SupportAddress.parse("https://link.example.invalid/contact#/?v=2-7&smp=${queue("$ONION_SUPPORT%2Csupport.example.invalid")}")
    assertEquals(listOf(listOf(ONION_SUPPORT, "support.example.invalid")), https.queues.map { it.hosts })
    // the link host is notation only; the hosts come from the smp parameter
    val viaLink = SupportAddress.parse("https://link.example.invalid/contact#/?v=2-7&smp=${queue(ONION_SUPPORT)}")
    assertEquals(listOf(HostKind.ONION), viaLink.queues.single().hostKinds)
    // queues are separated by ; (%3B); the hosts of srv= count as the queue's hosts
    val two = SupportAddress.parse("simplex:/contact#/?v=2-7&smp=${queue(ONION_SUPPORT)}%3B${queue("support.example.invalid")}")
    assertEquals(2, two.queues.size)
    assertEquals(listOf("support.example.invalid"), two.queues[1].hosts)
    val srv = SupportAddress.parse("simplex:/contact#/?v=2-7&smp=${queue(ONION_SUPPORT, srv = "support.example.invalid")}")
    assertEquals(listOf(HostKind.ONION, HostKind.CLEARNET), srv.queues.single().hostKinds)
  }

  @Test
  fun longFormsOutsideTheGrammarAreRefused() {
    val q = queue(ONION_SUPPORT)
    for (bad in listOf(
      "", "simplex:/invitation#/?v=2-7&smp=$q", "simplex:/contact#/?v=2-7",
      "simplex:/contact#/?v=2-7&smp=xftp%3A%2F%2FFP%40host.example.invalid", "simplex:/contact#/?v=2-7&smp=$q%2",
      "simplex:/contact#/?v=2-7&smp=$q%zz", "simplex:/contact#/?v=2-7&smp=smp%3A%2F%2FFP%40h%C3", "https://bad_host/contact#/?v=2-7&smp=$q",
      "https://link.example.invalid", "https://link.example.invalid/other#/?v=2-7&smp=$q",
      "simplex:/contact#/?v=2-7&smp=${queue("expyuzz4wqqyqhjn.onion")}", "http://link.example.invalid/contact#/?v=2-7&smp=$q",
      // the agent version range, unknown and repeated parameters, a raw ; or +
      "simplex:/contact#/?smp=$q", "simplex:/contact#/?v=7-2&smp=$q", "simplex:/contact#/?v=02-7&smp=$q",
      "simplex:/contact#/?v=2-7&smp=$q&e2e=x", "simplex:/contact#/?v=2-7&v=2-7&smp=$q", "simplex:/contact#/?v=2-7&smp=$q;x",
      // the queue: placeholder key hash, password, sender id, version below 2, dh key, unknown parameter
      "simplex:/contact#/?v=2-7&smp=" + q.replace(ActivationPayloadTest.FP_SUPPORT, "TEST-ONLY-FINGERPRINT-SUPPORT"),
      "simplex:/contact#/?v=2-7&smp=" + q.replace("%40", "%3APASS%40"),
      "simplex:/contact#/?v=2-7&smp=" + q.replace(ActivationPayloadTest.SENDER_ID, "not*base64"),
      "simplex:/contact#/?v=2-7&smp=" + q.replace("v%3D1-4", "v%3D1"),
      "simplex:/contact#/?v=2-7&smp=" + q.replace(ActivationPayloadTest.DH_KEY, "TEST-ONLY-DH-KEY"),
      "simplex:/contact#/?v=2-7&smp=" + q.replace("%26q%3Dc", "%26x%3D1"),
      "simplex:/contact#/?v=2-7&smp=" + q.replace("%26q%3Dc", "%26q%3Dz"),
    )) {
      refusedDetail { SupportAddress.parse(bad) }
    }
  }

  private val linkKey = "L2G4hcVLVIeJsP2SbSumU88gQtvjePVHTj_XtamBWhc"

  @Test
  fun supportShortLinks() {
    val s = SupportAddress.parse("https://$ONION_SMP/a#$linkKey?c=$FP_SMP")
    assertTrue(s.isShortLink)
    assertEquals(listOf(ONION_SMP), s.queues.single().hosts)
    assertEquals(FP_SMP, s.queues.single().fingerprint)
    val more = SupportAddress.parse("https://$ONION_SMP/a#$linkKey?h=smp-a.example.invalid%2Csmp-b.example.invalid&p=5223&c=$FP_SMP")
    assertEquals(listOf(ONION_SMP, "smp-a.example.invalid", "smp-b.example.invalid"), more.queues.single().hosts)
    assertEquals(5223, more.queues.single().port)
    for ((bad, detail) in listOf(
      "https://$ONION_SMP/a#$linkKey" to "c is required",
      "https://$ONION_SMP/a#$linkKey?c=$FP_SMP&x=1" to "only h, p and c",
      "https://$ONION_SMP/a#${linkKey.drop(1)}?c=$FP_SMP" to "43 characters",
      "https://$ONION_SMP/a#$linkKey?c=$FP_SMP&c=$FP_SMP" to "appears twice",
      "https://$ONION_SMP/a#$linkKey?p=0443&c=$FP_SMP" to "no leading zero",
      "https://$ONION_SMP:443/a#$linkKey?c=$FP_SMP" to "a port in front of /a",
      "https://$ONION_SMP/A#$linkKey?c=$FP_SMP" to "upper case",
      "https://$ONION_SMP/a/#$linkKey?c=$FP_SMP" to "/a/#",
      "simplex:/a#$linkKey?c=$FP_SMP" to "simplex:/ short link form",
      "https://$ONION_SMP/i#$linkKey?c=$FP_SMP" to "invitation",
      "https://$ONION_SMP/c#$linkKey?c=$FP_SMP" to "channel",
      "https://$ONION_SMP/g#$linkKey?c=$FP_SMP" to "group link",
      "https://$ONION_SMP/r#$linkKey?c=$FP_SMP" to "relay",
    )) {
      assertContains(refusedDetail { SupportAddress.parse(bad) }, detail, message = bad)
    }
  }

  @Test
  fun groupLinks() {
    val g = GroupLink.parse("https://$ONION_SMP/g#$linkKey?c=$FP_SMP")
    assertTrue(g.server.sameServer(ServerAddress.parse("smp://$FP_SMP:TEST-ONLY-PASSWORD@$ONION_SMP", "smp")))
    assertTrue(g.server.sameServer(ServerAddress.parse("smp://$FP_SMP=@$ONION_SMP", "smp")), "the key hash compared as bytes")
    assertFalse(g.server.sameServer(ServerAddress.parse("smp://$FP_XFTP@$ONION_SMP", "smp")))
    assertFalse(g.server.sameServer(ServerAddress.parse("smp://$FP_SMP@$ONION_SMP:5223", "smp")))
    for ((bad, detail) in listOf(
      "simplex:/contact#/?v=2-7&smp=x&data=y" to "long form",
      "https://link.example.invalid/contact#/?v=2-7&smp=x" to "long form",
      "simplex:/g#$linkKey?c=$FP_SMP" to "simplex:/ short link form",
      "https://$ONION_SMP/G#$linkKey?c=$FP_SMP" to "upper case",
      "https://$ONION_SMP/g/#$linkKey?c=$FP_SMP" to "/g/#",
      "https://$ONION_SMP/a#$linkKey?c=$FP_SMP" to "contact address",
      "https://$ONION_SMP/i#$linkKey?c=$FP_SMP" to "invitation",
      "https://$ONION_SMP/c#$linkKey?c=$FP_SMP" to "channel",
      "https://$ONION_SMP/r#$linkKey?c=$FP_SMP" to "relay",
      "https://$ONION_SMP/g#$linkKey" to "c is required",
    )) {
      assertContains(refusedDetail { GroupLink.parse(bad) }, detail, message = bad)
    }
  }

  @Test
  fun networkModeRulesPerAddress() {
    val onionOnly = listOf(HostKind.ONION)
    val clearOnly = listOf(HostKind.CLEARNET)
    val both = listOf(HostKind.ONION, HostKind.CLEARNET)
    assertNull(NetworkMode.TOR_REQUIRED.check(onionOnly))
    assertNull(NetworkMode.TOR_REQUIRED.check(both))
    assertNotNull(NetworkMode.TOR_REQUIRED.check(clearOnly))
    assertNull(NetworkMode.TOR_OPTIONAL.check(both))
    assertNotNull(NetworkMode.TOR_OPTIONAL.check(onionOnly))
    assertNotNull(NetworkMode.TOR_OPTIONAL.check(clearOnly))
    assertNull(NetworkMode.DIRECT.check(clearOnly))
    assertNull(NetworkMode.DIRECT.check(both))
    assertNotNull(NetworkMode.DIRECT.check(onionOnly))
    // the support address in tor_optional: onion only (section 7, amended 2026-11-23); otherwise as the servers
    assertNull(NetworkMode.TOR_OPTIONAL.checkSupport(onionOnly))
    assertNotNull(NetworkMode.TOR_OPTIONAL.checkSupport(both))
    assertNotNull(NetworkMode.TOR_OPTIONAL.checkSupport(clearOnly))
    for (kinds in listOf(onionOnly, clearOnly, both)) {
      assertEquals(NetworkMode.TOR_REQUIRED.check(kinds), NetworkMode.TOR_REQUIRED.checkSupport(kinds))
      assertEquals(NetworkMode.DIRECT.check(kinds), NetworkMode.DIRECT.checkSupport(kinds))
    }
  }

  @Test
  fun strictnessOrder() {
    assertTrue(NetworkMode.TOR_OPTIONAL.isLessStrictThan(NetworkMode.TOR_REQUIRED))
    assertTrue(NetworkMode.DIRECT.isLessStrictThan(NetworkMode.TOR_REQUIRED))
    assertTrue(NetworkMode.DIRECT.isLessStrictThan(NetworkMode.TOR_OPTIONAL))
    assertFalse(NetworkMode.TOR_REQUIRED.isLessStrictThan(NetworkMode.TOR_OPTIONAL))
    assertFalse(NetworkMode.TOR_OPTIONAL.isLessStrictThan(NetworkMode.DIRECT))
    for (m in NetworkMode.entries) assertFalse(m.isLessStrictThan(m))
  }
}
