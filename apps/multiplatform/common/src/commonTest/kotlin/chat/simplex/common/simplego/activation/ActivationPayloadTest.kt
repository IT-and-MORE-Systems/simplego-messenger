package chat.simplex.common.simplego.activation

import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_SMP
import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_SUPPORT
import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_XFTP
import kotlinx.serialization.json.*
import kotlin.test.*

class ActivationPayloadTest {
  companion object {
    const val UPDATE_KEY_HEX = "338553416a8fce785932b6a0cd61c688f9678f4dcfe7a4167d75d74709c9a882"

    // The synthetic key hashes, sender id and dh key of the test vectors (SHA-256 over TEST-ONLY seeds).
    const val FP_SMP = "os7IKbgdoplFy6EPkFG1zg-dKNmnf2hgIymkyhAOlUo"
    const val FP_XFTP = "bHRK7qr8MA41K9dw3wVjRVkHUh2GkB5H9H3Hl2EP8Gg"
    const val FP_SUPPORT = "9s73H6gTl877RjGQ5pn339wJvGtjnkpedCq9FvmSmyY"
    const val SENDER_ID = "zTSDY5LhYCOu2DuNwnglcNxtLEOCkfnr"
    const val DH_KEY = "MCowBQYDK2VuAyEAmLdt0a_L7q3_CKhTVm76_kQOlcDo0lY98hBaG7och3A%253D"

    /** One queue of the smp parameter, percent-encoded once, with [hosts] and optional `srv` hosts. */
    fun queue(hosts: String, srv: String? = null) =
      "smp%3A%2F%2F$FP_SUPPORT%40$hosts%2F$SENDER_ID%23%2F%3Fv%3D1-4%26dh%3D$DH_KEY${if (srv != null) "%26srv%3D$srv" else ""}%26q%3Dc"

    fun supportAddress(vararg hosts: String) = "simplex:/contact#/?v=2-7&smp=${queue(hosts.joinToString("%2C"))}"

    fun servers(mode: NetworkMode): Triple<String, String, String> = when (mode) {
      NetworkMode.TOR_REQUIRED -> Triple(
        "smp://$FP_SMP:TEST-ONLY-PASSWORD@$ONION_SMP",
        "xftp://$FP_XFTP:TEST-ONLY-PASSWORD@$ONION_XFTP:443",
        supportAddress(ONION_SUPPORT),
      )
      NetworkMode.TOR_OPTIONAL -> Triple(
        "smp://$FP_SMP:TEST-ONLY-PASSWORD@$ONION_SMP,smp-a.example.invalid",
        "xftp://$FP_XFTP:TEST-ONLY-PASSWORD@$ONION_XFTP,xftp-a.example.invalid:443",
        // support only over Tor in tor_optional (section 7, amended 2026-11-23)
        supportAddress(ONION_SUPPORT),
      )
      NetworkMode.DIRECT -> Triple(
        "smp://$FP_SMP:TEST-ONLY-PASSWORD@smp-a.example.invalid",
        "xftp://$FP_XFTP:TEST-ONLY-PASSWORD@xftp-a.example.invalid:443",
        supportAddress("support.example.invalid"),
      )
    }

    fun sample(kind: ActivationFileKind = ActivationFileKind.ACTIVATION, mode: NetworkMode = NetworkMode.TOR_REQUIRED, device: DeviceClass = DeviceClass.DESKTOP): JsonObject {
      val (smp, xftp, support) = servers(mode)
      return buildJsonObject {
        put("payload_version", 1)
        put("kind", kind.json)
        put("file_id", "0123456789abcdef0123456789abcdef")
        put("issued_at", "2026-11-19T18:00:00Z")
        put("customer_ref", "TEST-CUSTOMER-0001")
        put("device_class", device.json)
        put("network_mode", mode.json)
        putJsonObject("servers") {
          putJsonArray("smp") { add(smp) }
          putJsonArray("xftp") { add(xftp) }
        }
        put("support_address", support)
        if (kind == ActivationFileKind.ACTIVATION) put("update_key", UPDATE_KEY_HEX)
        put("sequence", if (kind == ActivationFileKind.ACTIVATION) 0 else 1)
      }
    }

    fun JsonObject.with(name: String, value: JsonElement?): JsonObject =
      JsonObject(if (value == null) this - name else this + (name to value))

    fun parse(json: JsonElement, container: ActivationFileKind = ActivationFileKind.ACTIVATION) =
      refusalsAsResult { RawPayload.parse(json.toString().toByteArray(), container).finish() }
  }

  @Test
  fun aSamplePayloadParsesInEveryModeAndKind() {
    for (mode in NetworkMode.entries) for (kind in ActivationFileKind.entries) {
      val p = assertSuccess(parse(sample(kind, mode), kind), "$kind $mode")
      assertEquals(mode, p.networkMode)
      assertEquals(kind, p.kind)
      assertEquals(DeviceClass.DESKTOP, p.deviceClass)
      assertEquals(1, p.smpServers.size)
      assertEquals(kind == ActivationFileKind.ACTIVATION, p.hasUpdateKey)
      val other = if (kind == ActivationFileKind.ACTIVATION) ActivationFileKind.UPDATE else ActivationFileKind.ACTIVATION
      assertRefused(RefusalReason.KIND_MISMATCH, parse(sample(kind, mode), other))
    }
  }

  @Test
  fun unknownFieldsAreIgnored() {
    val p = assertSuccess(parse(sample().with("valid_until", JsonPrimitive("2030-01-01T00:00:00Z")).with("extra", buildJsonObject { put("a", 1) })))
    assertEquals("TEST-CUSTOMER-0001", p.customerRef)
  }

  @Test
  fun everyRequiredFieldIsRequired() {
    for (name in listOf("payload_version", "kind", "file_id", "issued_at", "customer_ref", "device_class", "network_mode", "servers", "update_key", "sequence")) {
      assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample().with(name, null)), name)
      assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample().with(name, JsonNull)), "$name null")
    }
    // update_key is optional in an update, sequence is not
    assertSuccess(parse(sample(ActivationFileKind.UPDATE).with("update_key", JsonNull), ActivationFileKind.UPDATE))
    assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample(ActivationFileKind.UPDATE).with("sequence", null), ActivationFileKind.UPDATE))
  }

  /** Section 13: absent means no support contact; "", null and any other type are refused, each with its own reason. */
  @Test
  fun theSupportAddressIsOptional() {
    for (kind in ActivationFileKind.entries) {
      val p = assertSuccess(parse(sample(kind).with("support_address", null), kind))
      assertNull(p.supportAddress)
      assertFalse(p.hasSupportAddress)
      assertContains(p.toString(), "support address none")
    }
    val cases = mapOf(
      JsonPrimitive("") to ActivationPayload.SUPPORT_EMPTY,
      JsonNull to ActivationPayload.SUPPORT_NULL,
      JsonPrimitive(1) to ActivationPayload.SUPPORT_TYPE,
      JsonPrimitive(true) to ActivationPayload.SUPPORT_TYPE,
      JsonArray(listOf(JsonPrimitive(supportAddress(ONION_SUPPORT)))) to ActivationPayload.SUPPORT_TYPE,
      buildJsonObject { put("a", 1) } to ActivationPayload.SUPPORT_TYPE,
    )
    for ((value, reason) in cases) {
      val r = parse(sample().with("support_address", value))
      assertRefused(RefusalReason.BAD_PAYLOAD, r, "$value")
      assertEquals(reason, (r as ActivationResult.Refused).detail, "$value")
    }
  }

  /** Section 12: hasFeatures and hasDirectory; a duplicate key is refused, never read as the last value. */
  @Test
  fun featuresDirectoryAndDuplicateKeys() {
    val plain = assertSuccess(parse(sample()))
    assertFalse(plain.hasFeatures)
    assertFalse(plain.hasDirectory)
    val features = buildJsonObject { put("profile_version", 1); put("groups", "off") }
    val withFeatures = assertSuccess(parse(sample().with("features", features)))
    assertTrue(withFeatures.hasFeatures)
    assertEquals("groups:off", withFeatures.features!!.fixed)
    val text = sample().toString().dropLast(1) + ",\"sequence\":0}"
    assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { RawPayload.parse(text.toByteArray(), ActivationFileKind.ACTIVATION) })
    val inner = sample().with("features", features).toString().replace("\"groups\":\"off\"", "\"groups\":\"off\",\"groups\":\"on\"")
    assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { RawPayload.parse(inner.toByteArray(), ActivationFileKind.ACTIVATION) })
    // escaped keys are compared decoded
    val escaped = sample().toString().dropLast(1) + ",\"sequenc\\u0065\":0}"
    assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { RawPayload.parse(escaped.toByteArray(), ActivationFileKind.ACTIVATION) })
  }

  @Test
  fun fieldsAreCheckedStrictly() {
    val bad = mapOf(
      "payload_version" to listOf(JsonPrimitive(2), JsonPrimitive(0), JsonPrimitive("1"), JsonPrimitive(1.0), JsonPrimitive(-1), JsonPrimitive(true)),
      "kind" to listOf(JsonPrimitive("Activation"), JsonPrimitive("upgrade"), JsonPrimitive(1)),
      "file_id" to listOf(JsonPrimitive("0123456789ABCDEF0123456789abcdef"), JsonPrimitive("0123456789abcdef"), JsonPrimitive("0123456789abcdef0123456789abcdeg"), JsonPrimitive(1)),
      "issued_at" to listOf(
        "2026-11-19T18:00:00", "2026-11-19T18:00:00.000Z", "2026-11-19T18:00:00+00:00", "2026-11-19 18:00:00Z", "2026-02-29T00:00:00Z",
        "2026-13-01T00:00:00Z", "2026-04-31T00:00:00Z", "2026-11-19T24:00:00Z", "2026-11-19T23:60:00Z", "2026-11-19T23:59:60Z", "2026-11-19t18:00:00z",
        "٢026-11-19T18:00:00Z",
      ).map { JsonPrimitive(it) },
      "customer_ref" to listOf("", "A".repeat(33), "TEST CUSTOMER", "TEST_CUSTOMER", "kundé", "a@b").map { JsonPrimitive(it) },
      "device_class" to listOf(JsonPrimitive("tablet"), JsonPrimitive("Desktop")),
      "network_mode" to listOf(JsonPrimitive("tor"), JsonPrimitive("TOR_REQUIRED")),
      "update_key" to listOf(JsonPrimitive(UPDATE_KEY_HEX.uppercase()), JsonPrimitive(UPDATE_KEY_HEX.dropLast(2)), JsonPrimitive(UPDATE_KEY_HEX + "00"), JsonPrimitive(1)),
      "sequence" to listOf(JsonPrimitive(-1), JsonPrimitive("0"), JsonPrimitive(0.5), JsonPrimitive("18446744073709551616".toBigInteger())),
      "support_address" to listOf(JsonPrimitive("simplex:/a#abc"), JsonPrimitive(1), JsonPrimitive(""), JsonNull),
      "servers" to listOf(
        buildJsonObject { putJsonArray("smp") {}; putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject { putJsonArray("smp") { add(servers(NetworkMode.TOR_REQUIRED).first) }; putJsonArray("xftp") {} },
        buildJsonObject { putJsonArray("smp") { add(servers(NetworkMode.TOR_REQUIRED).first) } },
        buildJsonObject { put("smp", servers(NetworkMode.TOR_REQUIRED).first); putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject { putJsonArray("smp") { add(1) }; putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject { putJsonArray("smp") { add(servers(NetworkMode.TOR_REQUIRED).second) }; putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject {
          putJsonArray("smp") { add("smp://FP@expyuzz4wqqyqhjn.onion") }
          putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) }
        },
        JsonArray(emptyList()),
      ),
    )
    for ((name, values) in bad) for (value in values) {
      assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample().with(name, value)), "$name = $value")
    }
    assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample(ActivationFileKind.UPDATE).with("sequence", JsonPrimitive(0)), ActivationFileKind.UPDATE))
    assertSuccess(parse(sample().with("sequence", JsonPrimitive(5))))
    assertSuccess(parse(sample().with("issued_at", JsonPrimitive("2024-02-29T23:59:59Z"))))
    assertSuccess(parse(sample().with("customer_ref", JsonPrimitive("A".repeat(32)))))
  }

  @Test
  fun onlyAUtf8JsonObjectIsAPayload() {
    for (text in listOf("", "[]", "\"x\"", "null", "{", "{\"a\":1}}", "{'a':1}", "{\"a\":01}", "{\"a\":1,}", "{\"a\":tru}")) {
      assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { RawPayload.parse(text.toByteArray(), ActivationFileKind.ACTIVATION) }, text)
    }
    val invalidUtf8 = sample().toString().toByteArray().let { it.copyOf(it.size + 1).also { b -> b[b.size - 1] = 0xc3.toByte() } }
    assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { RawPayload.parse(invalidUtf8, ActivationFileKind.ACTIVATION) })
  }

  @Test
  fun everyModeRuleForServersAndTheSupportAddress() {
    fun check(mode: NetworkMode, smp: String, xftp: String, support: String) = refusalsAsResult {
      val json = sample(mode = mode)
        .with("servers", buildJsonObject { putJsonArray("smp") { add(smp) }; putJsonArray("xftp") { add(xftp) } })
        .with("support_address", JsonPrimitive(support))
      RawPayload.parse(json.toString().toByteArray(), ActivationFileKind.ACTIVATION).finish()
    }
    val onion = servers(NetworkMode.TOR_REQUIRED)
    val both = servers(NetworkMode.TOR_OPTIONAL)
    val clear = servers(NetworkMode.DIRECT)
    val sets = mapOf("onion" to onion, "both" to both, "clear" to clear)
    val supports = mapOf(
      "onion" to supportAddress(ONION_SUPPORT),
      "both" to supportAddress(ONION_SUPPORT, "support.example.invalid"),
      "clear" to supportAddress("support.example.invalid"),
    )
    val allowed = mapOf(
      NetworkMode.TOR_REQUIRED to setOf("onion", "both"),
      NetworkMode.TOR_OPTIONAL to setOf("both"),
      NetworkMode.DIRECT to setOf("both", "clear"),
    )
    // in tor_optional the support address has an onion host and no clearnet host (section 7, amended 2026-11-23)
    val supportAllowed = allowed + (NetworkMode.TOR_OPTIONAL to setOf("onion"))
    for (mode in NetworkMode.entries) for ((smpName, smpSet) in sets) for ((xftpName, xftpSet) in sets) for ((supName, sup) in supports) {
      val ok = smpName in allowed.getValue(mode) && xftpName in allowed.getValue(mode) && supName in supportAllowed.getValue(mode)
      val result = check(mode, smpSet.first, xftpSet.second, sup)
      val case = "$mode smp $smpName xftp $xftpName support $supName"
      if (ok) assertSuccess(result, case) else assertRefused(RefusalReason.NETWORK_MODE_RULE, result, case)
    }
    // the rule is checked for every address, not for the list as a whole
    val mixed = refusalsAsResult {
      val json = sample(mode = NetworkMode.TOR_REQUIRED).with("servers", buildJsonObject {
        putJsonArray("smp") { add(onion.first); add(clear.first) }
        putJsonArray("xftp") { add(onion.second) }
      })
      RawPayload.parse(json.toString().toByteArray(), ActivationFileKind.ACTIVATION).finish()
    }
    assertRefused(RefusalReason.NETWORK_MODE_RULE, mixed)
    assertContains((mixed as ActivationResult.Refused).detail, "servers.smp[1]")
    // a clearnet host in srv= counts too
    val srv = refusalsAsResult {
      val json = sample(mode = NetworkMode.TOR_OPTIONAL)
        .with("support_address", JsonPrimitive("simplex:/contact#/?v=2-7&smp=${queue(ONION_SUPPORT, srv = "support.example.invalid")}"))
      RawPayload.parse(json.toString().toByteArray(), ActivationFileKind.ACTIVATION).finish()
    }
    assertRefused(RefusalReason.NETWORK_MODE_RULE, srv)
    assertContains((srv as ActivationResult.Refused).detail, "support_address queue 0")
  }

  @Test
  fun thePayloadShowsNoSecret() {
    val p = assertSuccess(parse(sample()))
    val text = p.toString()
    for (secret in listOf("TEST-ONLY-PASSWORD", UPDATE_KEY_HEX, ONION_SMP, ONION_SUPPORT, SENDER_ID)) assertNotContains(text, secret)
    assertContentEquals(hex(UPDATE_KEY_HEX), p.updateKey())
    p.wipe()
    assertContentEquals(ByteArray(32), p.updateKey())
  }
}
