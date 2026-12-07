package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.*
import kotlin.test.*

/** All 119 cases of the test vectors of SimpleGo's provisioning tool (format sections 7, 12 and 13). */
class ActivationVectorsTest {
  private val vectors = SxactVectors.all

  @Test
  fun theVectorsAreTheExpectedSet() {
    assertEquals(119, vectors.size)
    assertEquals(TEST_KEY_ID_HEX, TrustedActivationKey.fromHex(TEST_PUBLIC_KEY_HEX, "test").keyIdHex)
    for (v in vectors) {
      assertEquals(TEST_PUBLIC_KEY_HEX, v.trustedPublicKeyHex, v.name)
      if (v.expected != "ok") assertNotNull(RefusalReason.fromCode(v.expected), "${v.name}: no reason for ${v.expected}")
    }
    assertEquals(20, vectors.count { it.kind == "any" })
    assertEquals(70, vectors.count { it.kind == "activation" })
    assertEquals(29, vectors.count { it.kind == "update" })
  }

  /** Kind `any`: refused in steps 1 to 3, before any code or update key is used. */
  @Test
  fun containerCasesAreRefusedBeforeAnyKeyIsUsed() {
    for (v in vectors.filter { it.kind == "any" }) {
      assertRefused(RefusalReason.fromCode(v.expected)!!, VerifiedActivationFile.read(v.bytes, v.trustedKeys), v.name)
    }
  }

  @Test
  fun activationCasesGiveTheirPayloadOrTheirReason() {
    for (v in vectors.filter { it.kind == "activation" }) {
      val device = DeviceClass.fromJson(v.appDeviceClass!!)!!
      val result = ActivationImport.importActivation(v.bytes, v.trustedKeys, v.code!!, device)
      if (v.expected == "ok") {
        val p = assertSuccess(result, v.name)
        assertPayloadIs(v, p)
        v.expectedFeaturesProfile?.let { assertEquals(it, p.features!!.profile, v.name) }
        v.expectedFeaturesFixed?.let { assertEquals(it, p.features!!.fixed, v.name) }
        if (v.expectedFeaturesProfile == null) assertNull(p.features, v.name)
        v.expectedSupportContact?.let { assertEquals(it == "present", p.hasSupportAddress, v.name) }
      } else {
        assertRefused(RefusalReason.fromCode(v.expected)!!, result, v.name)
      }
    }
  }

  @Test
  fun updateCasesGiveTheirPayloadOrTheirReason() {
    for (v in vectors.filter { it.kind == "update" }) {
      val i = v.installation!!
      assertEquals(i.updateKeyIdHex, updateKeyId(hex(i.updateKeyHex)).toHex(), v.name)
      val installation = ActivationInstallation(i.customerRef, DeviceClass.fromJson(i.deviceClass)!!, listOf(hex(i.updateKeyHex)), i.lastSequence)
      val result = ActivationImport.importUpdate(v.bytes, v.trustedKeys, installation)
      if (v.expected == "ok") {
        val p = assertSuccess(result, v.name)
        assertPayloadIs(v, p)
        // The installation's profile after the update: replaced by the update's, or kept without one (12.4).
        val installed = i.features?.let { Features.parse(it) }
        installed?.let { assertEquals(i.featuresProfile, it.profile, v.name) }
        val after = p.features ?: installed
        assertEquals(v.expectedFeaturesProfile, after?.profile, v.name)
        assertEquals(v.expectedFeaturesFixed, after?.fixed, v.name)
        v.expectedSupportContact?.let { assertEquals(it == "present", p.hasSupportAddress, v.name) }
      } else {
        assertRefused(RefusalReason.fromCode(v.expected)!!, result, v.name)
      }
    }
  }

  @Test
  fun anActivationIsRefusedByTheDeviceClassOfTheOtherApp() {
    val phone = vectors.first { it.name == "activation-phone" }
    val desktop = vectors.first { it.name == "activation-desktop" }
    assertRefused(RefusalReason.DEVICE_CLASS_MISMATCH, ActivationImport.importActivation(phone.bytes, phone.trustedKeys, phone.code!!, DeviceClass.DESKTOP))
    assertSuccess(ActivationImport.importActivation(desktop.bytes, desktop.trustedKeys, desktop.code!!, DeviceClass.DESKTOP))
  }

  @Test
  fun anUpdateFileIsNotAnActivationFile() {
    val update = vectors.first { it.name == "update-phone" }
    val code = vectors.first { it.name == "activation-phone" }.code!!
    assertRefused(RefusalReason.NOT_AN_ACTIVATION_FILE, ActivationImport.importActivation(update.bytes, update.trustedKeys, code, DeviceClass.PHONE))
  }

  /** After an ok activation and update the installation keeps the update key and the sequence (README). */
  @Test
  fun activationThenUpdatesInOrder() {
    val activation = vectors.first { it.name == "activation-phone" }
    val p = assertSuccess(ActivationImport.importActivation(activation.bytes, activation.trustedKeys, activation.code!!, DeviceClass.PHONE))
    var installation = ActivationInstallation(p.customerRef, p.deviceClass, listOf(p.updateKey()!!), p.sequence)
    var applied = AppliedConfiguration.of(p)

    val first = vectors.first { it.name == "update-phone" }
    val u1 = assertSuccess(ActivationImport.importUpdate(first.bytes, first.trustedKeys, installation))
    assertFalse(summariseUpdate(applied, u1).hasChanges)
    installation = ActivationInstallation(installation.customerRef, installation.deviceClass, installation.updateKeys, u1.sequence)
    applied = AppliedConfiguration.after(applied, u1)
    assertRefused(RefusalReason.REPLAYED_SEQUENCE, ActivationImport.importUpdate(first.bytes, first.trustedKeys, installation))

    val rotate = vectors.first { it.name == "update-phone-rotate-key" }
    val u3 = assertSuccess(ActivationImport.importUpdate(rotate.bytes, rotate.trustedKeys, installation))
    val summary = summariseUpdate(applied, u3)
    assertEquals(NetworkMode.TOR_REQUIRED, summary.oldNetworkMode)
    assertEquals(NetworkMode.TOR_OPTIONAL, summary.newNetworkMode)
    assertTrue(summary.networkModeLessStrict)
    assertEquals(listOf("smp", "xftp"), summary.serversAdded.map { it.protocol })
    assertEquals(listOf("smp-a.example.invalid"), summary.serversAdded[0].hosts.drop(1))
    assertEquals(2, summary.serversRemoved.size)
    val newKey = u3.updateKey()!!
    assertEquals(rotate.expectedPayload!!.getValue("update_key").jsonPrimitive.content, newKey.toHex())
    // after the rotation an update under the old key is no longer for this installation
    installation = ActivationInstallation(installation.customerRef, installation.deviceClass, listOf(newKey), u3.sequence)
    val sequence3 = vectors.first { it.name == "update-phone-sequence-3" }
    assertRefused(RefusalReason.WRONG_UPDATE_KEY, ActivationImport.importUpdate(sequence3.bytes, sequence3.trustedKeys, installation))
  }

  /** Section 13: an update without a support address removes the contact, one with it adds it; both are named. */
  @Test
  fun theSupportContactIsRemovedAndAddedByUpdates() {
    val activation = vectors.first { it.name == "activation-phone" }
    val withSupport = AppliedConfiguration.of(
      assertSuccess(ActivationImport.importActivation(activation.bytes, activation.trustedKeys, activation.code!!, DeviceClass.PHONE))
    )
    val removes = vectors.single { it.name == "update-phone-removes-support" }
    val r = removes.installation!!
    val u = assertSuccess(
      ActivationImport.importUpdate(
        removes.bytes, removes.trustedKeys,
        ActivationInstallation(r.customerRef, DeviceClass.PHONE, listOf(hex(r.updateKeyHex)), r.lastSequence)
      )
    )
    assertNull(u.supportAddress)
    val removal = summariseUpdate(withSupport, u)
    assertEquals(SupportAddressChange.REMOVED, removal.supportAddressChange)
    assertTrue(removal.supportAddressRemoved)
    assertTrue(removal.hasChanges)

    val desktopNoSupport = vectors.single { it.name == "activation-desktop-no-support" }
    val d = assertSuccess(ActivationImport.importActivation(desktopNoSupport.bytes, desktopNoSupport.trustedKeys, desktopNoSupport.code!!, DeviceClass.DESKTOP))
    assertFalse(d.hasSupportAddress)
    val adds = vectors.single { it.name == "update-desktop-adds-support" }
    val a = adds.installation!!
    val u2 = assertSuccess(
      ActivationImport.importUpdate(adds.bytes, adds.trustedKeys, ActivationInstallation(a.customerRef, DeviceClass.DESKTOP, listOf(hex(a.updateKeyHex)), a.lastSequence))
    )
    assertEquals(SupportAddressChange.ADDED, summariseUpdate(AppliedConfiguration.of(d), u2).supportAddressChange)
  }

  /** Section 12.1: a switch that goes from off to ask is named first and explicitly. */
  @Test
  fun aFeatureChangeIsNamed() {
    val v = vectors.single { it.name == "update-phone-features-change" }
    val i = v.installation!!
    val u = assertSuccess(
      ActivationImport.importUpdate(v.bytes, v.trustedKeys, ActivationInstallation(i.customerRef, DeviceClass.PHONE, listOf(hex(i.updateKeyHex)), i.lastSequence))
    )
    val stored = AppliedConfiguration(NetworkMode.TOR_REQUIRED, u.smpServers, u.xftpServers, u.supportAddress, Features.parse(i.features!!))
    assertEquals(listOf("groups: off -> ask (NO LONGER FIXED OFF)", "calls: on -> off"), summariseUpdate(stored, u).featureChanges)

    val without = vectors.single { it.name == "update-phone-without-features" }
    val w = without.installation!!
    val u2 = assertSuccess(
      ActivationImport.importUpdate(without.bytes, without.trustedKeys, ActivationInstallation(w.customerRef, DeviceClass.PHONE, listOf(hex(w.updateKeyHex)), w.lastSequence))
    )
    assertFalse(u2.hasFeatures)
    val storedW = AppliedConfiguration(NetworkMode.TOR_REQUIRED, u2.smpServers, u2.xftpServers, u2.supportAddress, Features.parse(w.features!!))
    assertEquals(emptyList(), summariseUpdate(storedW, u2).featureChanges)
    assertEquals(w.featuresProfile, AppliedConfiguration.after(storedW, u2).features!!.profile)
  }

  /** Every field of `expected_payload`, and no update key where it has none. */
  private fun assertPayloadIs(v: SxactVectors.Vector, p: ActivationPayload) {
    val e = v.expectedPayload!!
    fun s(name: String) = e.getValue(name).jsonPrimitive.content
    fun list(name: String) = e.getValue("servers").jsonObject.getValue(name).jsonArray.map { it.jsonPrimitive.content }
    assertEquals(s("payload_version").toInt(), p.payloadVersion, v.name)
    assertEquals(s("kind"), p.kind.json, v.name)
    assertEquals(s("file_id"), p.fileId, v.name)
    assertEquals(s("issued_at"), p.issuedAt, v.name)
    assertEquals(s("customer_ref"), p.customerRef, v.name)
    assertEquals(s("device_class"), p.deviceClass.json, v.name)
    assertEquals(s("network_mode"), p.networkMode.json, v.name)
    assertEquals(s("sequence").toLong(), p.sequence, v.name)
    assertEquals(list("smp"), p.smpServers, v.name)
    assertEquals(list("xftp"), p.xftpServers, v.name)
    assertEquals(e["support_address"]?.jsonPrimitive?.content, p.supportAddress, v.name)
    assertEquals(e["update_key"]?.jsonPrimitive?.content, p.updateKey()?.toHex(), v.name)
    val features = e["features"]?.jsonObject
    if (features == null) assertNull(p.features, v.name) else {
      assertEquals(features.getValue("profile_version").jsonPrimitive.int, p.features!!.profileVersion, v.name)
      assertEquals(features.filterKeys { it != "profile_version" }.mapValues { it.value.jsonPrimitive.content }, p.features!!.switches.mapValues { it.value.json }, v.name)
    }
    val directory = e["directory"]?.jsonObject
    if (directory == null) assertNull(p.directory, v.name) else {
      val d = p.directory!!
      assertEquals(directory.getValue("directory_version").jsonPrimitive.int, d.directoryVersion, v.name)
      assertEquals(directory.getValue("set_id").jsonPrimitive.content, d.setId, v.name)
      assertEquals(directory.getValue("display_name").jsonPrimitive.content, d.displayName, v.name)
      assertEquals(directory.getValue("role").jsonPrimitive.content, d.role.json, v.name)
      val groups = directory.getValue("groups").jsonArray.map { it.jsonObject }
      assertEquals(groups.map { it.getValue("name").jsonPrimitive.content }, d.groups.map { it.name }, v.name)
      assertEquals(groups.map { it.getValue("link").jsonPrimitive.content }, d.groups.map { it.link }, v.name)
      assertEquals(groups.map { it.getValue("direct_contacts").jsonPrimitive.boolean }, d.groups.map { it.directContacts }, v.name)
    }
    val known = setOf("payload_version", "kind", "file_id", "issued_at", "customer_ref", "device_class", "network_mode", "sequence", "servers",
      "support_address", "update_key", "features", "directory")
    assertTrue(known.containsAll(e.keys), "${v.name}: a field this test does not compare: ${e.keys - known}")
  }
}
