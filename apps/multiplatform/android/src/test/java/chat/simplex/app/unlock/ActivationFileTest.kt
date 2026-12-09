package chat.simplex.app.unlock

import chat.simplex.app.BuildConfig
import chat.simplex.common.simplego.activation.*
import chat.simplex.common.simplego.unlock.CalculatorCode
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

/**
 * The phone's import path ([ActivationFileImport], [PendingActivationFile], [ActivationCommands])
 * with every vector of the shared core (common/src/commonTest/resources/sxact).
 */
class ActivationFileTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private class FakeCipher : RecordCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = byteArrayOf(7) + plaintext.map { (it.toInt() xor 0x5a).toByte() }
    override fun decrypt(ciphertext: ByteArray): ByteArray {
      require(ciphertext[0] == 7.toByte())
      return ciphertext.drop(1).map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
    }
  }

  private class Vector(val json: JsonObject) {
    val name: String = json["name"]!!.jsonPrimitive.content
    val file: String = json["file"]!!.jsonPrimitive.content
    val code: String? = json["code"]?.jsonPrimitive?.contentOrNull
    val expected: String = json["expected"]!!.jsonPrimitive.content
    val payload: JsonObject? = json["expected_payload"] as? JsonObject
    override fun toString() = name
  }

  private val dir = File("../common/src/commonTest/resources/sxact")
  private val vectorsJson = Json.parseToJsonElement(File(dir, "vectors.json").readText()).jsonObject
  private val vectors = vectorsJson["vectors"]!!.jsonArray.map { Vector(it.jsonObject) }
  private val testKey = TrustedActivationKey.fromHex(vectorsJson["test_key"]!!.jsonObject["public_key_hex"]!!.jsonPrimitive.content, "TEST ONLY")
  private fun vector(name: String) = vectors.single { it.name == name }
  private fun bytes(v: Vector) = File(dir, v.file).readBytes()

  private class Recorder : ActivationImportTarget {
    val stored = ArrayList<Pair<ActivationConfig, String>>()
    var fail = false
    override fun store(config: ActivationConfig, normalizedCode: String) {
      if (fail) throw IllegalStateException("store failed")
      stored += config to normalizedCode
    }
  }

  private var delays = 0
  private fun importer(target: ActivationImportTarget, kdf: Argon2idKdf = BouncyCastleArgon2idKdf) =
    ActivationFileImport(listOf(testKey), target, kdf) { delays++ }

  private val stepsOneToThree = setOf(
    "too_large", "length_mismatch", "bad_magic", "unsupported_version", "unknown_kdf_alg", "unknown_aead_alg", "unknown_sig_alg",
    "kdf_params_out_of_bounds", "unknown_key", "bad_signature",
  )

  /** What the phone must answer, from the core's own result for the phone (section 6 and revision 2). */
  private fun phoneExpectation(core: ActivationResult<ActivationPayload>): ImportProblem? = when (core) {
    is ActivationResult.Refused -> when {
      core.reason.code in stepsOneToThree -> ImportProblem.NOT_ISSUED
      core.reason == RefusalReason.WRONG_CODE || core.reason == RefusalReason.BAD_CODE -> ImportProblem.WRONG_CODE
      core.reason == RefusalReason.DEVICE_CLASS_MISMATCH -> ImportProblem.DESKTOP_FILE
      else -> ImportProblem.UNUSABLE
    }
    is ActivationResult.Success -> {
      val p = core.value
      if (p.hasFeatures || p.hasDirectory || p.networkMode != NetworkMode.TOR_REQUIRED) ImportProblem.NEEDS_NEWER_APP else null
    }
  }

  @Test
  fun everyVectorThroughThePhoneImportPath() {
    assertEquals(119, vectors.size)
    val imported = ArrayList<String>()
    for (v in vectors) {
      val code = v.code ?: "123456+654321"
      val core = ActivationImport.importActivation(bytes(v), listOf(testKey), code, DeviceClass.PHONE)
      val target = Recorder()
      val r = importer(target).import(bytes(v), code)
      assertEquals(v.name, phoneExpectation(core), r?.problem)
      assertEquals(v.name, if (r == null) 1 else 0, target.stored.size)
      if (r == null) imported += v.name
      // A file refused in steps 1 to 3 is refused for the phone with the core's reason
      if (v.expected in stepsOneToThree) {
        assertEquals(v.name, ImportProblem.NOT_ISSUED, r?.problem)
        assertEquals(v.name, v.expected, r?.reason)
      }
    }
    // The phone files of tor_required without features and directory
    assertTrue(imported.containsAll(listOf("activation-phone", "activation-phone-no-support", "activation-support-short-link", "activation-phone-sequence-5")))
    assertFalse(imported.any { it.contains("desktop") || it.contains("features") || it.contains("directory") || it.contains("tor-optional") })
  }

  @Test
  fun theImportStoresWhatTheFileBrought() {
    val v = vector("activation-phone")
    val target = Recorder()
    assertNull(importer(target).import(bytes(v), v.code!!))
    val (config, code) = target.stored.single()
    val p = v.payload!!
    assertEquals(CalculatorCode.normalize(v.code!!), code)
    assertEquals("tor_required", config.networkMode)
    assertEquals(p["servers"]!!.jsonObject["smp"]!!.jsonArray.map { it.jsonPrimitive.content }, config.smp)
    assertEquals(p["servers"]!!.jsonObject["xftp"]!!.jsonArray.map { it.jsonPrimitive.content }, config.xftp)
    assertEquals(p["support_address"]!!.jsonPrimitive.content, config.supportAddress)
    assertEquals(p["update_key"]!!.jsonPrimitive.content, config.updateKey)
    assertEquals(p["sequence"]!!.jsonPrimitive.long, config.sequence)
    assertEquals(p["customer_ref"]!!.jsonPrimitive.content, config.customerRef)
    assertEquals("phone", config.deviceClass)
    assertEquals(p["file_id"]!!.jsonPrimitive.content, config.fileId)
    assertEquals(p["issued_at"]!!.jsonPrimitive.content, config.issuedAt)
    // Nothing secret in the text form
    val shown = config.toString()
    for (secret in listOf(config.supportAddress!!, config.updateKey!!, "TEST-ONLY-PASSWORD", config.smp[0])) assertFalse(shown.contains(secret))
  }

  @Test
  fun aFileWithoutSupportAddressImportsWithoutSupport() {
    val v = vector("activation-phone-no-support")
    val target = Recorder()
    assertNull(importer(target).import(bytes(v), v.code!!))
    assertNull(target.stored.single().first.supportAddress)
    assertFalse(v.payload!!.containsKey("support_address"))
  }

  @Test
  fun anEmptyANullAndAWrongTypeSupportAddressAreRefused() {
    for (name in listOf("refused-phone-support-empty", "refused-phone-support-null", "refused-desktop-support-not-a-string")) {
      val v = vector(name)
      val target = Recorder()
      val r = importer(target).import(bytes(v), v.code!!)!!
      assertEquals(name, ImportProblem.UNUSABLE, r.problem)
      assertEquals(name, "bad_payload", r.reason)
      assertTrue(name, target.stored.isEmpty())
    }
  }

  @Test
  fun aDesktopFileIsRefusedWithItsOwnReason() {
    for (name in listOf("activation-desktop", "activation-desktop-no-support", "refused-device-class")) {
      val v = vector(name)
      val target = Recorder()
      assertEquals(name, ImportProblem.DESKTOP_FILE, importer(target).import(bytes(v), v.code!!)?.problem)
      assertTrue(target.stored.isEmpty())
    }
  }

  @Test
  fun featuresDirectoryAndOtherModesNeedANewerApp() {
    for (name in listOf("activation-phone-features", "activation-phone-directory", "activation-mode-tor-optional", "activation-mode-direct")) {
      val v = vector(name)
      val target = Recorder()
      val r = importer(target).import(bytes(v), v.code!!)
      assertEquals(name, ImportProblem.NEEDS_NEWER_APP, r?.problem)
      assertTrue(name, target.stored.isEmpty())
    }
  }

  @Test
  fun aWrongCodeIsAnsweredAfterTheDelayAndStoresNothing() {
    val v = vector("activation-phone")
    val target = Recorder()
    delays = 0
    val r = importer(target).import(bytes(v), "111111+222222")
    assertEquals(ImportProblem.WRONG_CODE, r?.problem)
    assertEquals(1, delays)
    assertTrue(target.stored.isEmpty())
    // A code that is not in the activation form, too
    assertEquals(ImportProblem.WRONG_CODE, importer(target).import(bytes(v), "1234+5678")?.problem)
    assertEquals(2, delays)
    // The real delay is about two seconds
    val real = ActivationFileImport(listOf(testKey), target, BouncyCastleArgon2idKdf)
    val start = System.nanoTime()
    assertEquals(ImportProblem.WRONG_CODE, real.import(bytes(v), "1234+5678")?.problem)
    val ms = (System.nanoTime() - start) / 1_000_000
    assertTrue("delay $ms ms", ms in 1_900..4_000)
  }

  @Test
  fun aFileThatFailsTheSignatureNeverUsesTheCode() {
    val neverCalled = object : Argon2idKdf {
      override fun derive(password: ByteArray, salt: ByteArray, memoryKib: Int, iterations: Int, parallelism: Int, outputLength: Int): ByteArray =
        throw AssertionError("the code was used for a refused file")
    }
    for (name in listOf("refused-altered-signature", "refused-unknown-key", "refused-too-large", "refused-altered-header")) {
      val v = vector(name)
      val imp = importer(Recorder(), neverCalled)
      val checked = imp.check(bytes(v))
      assertTrue(name, checked is ActivationFileImport.Checked.Refused)
      assertEquals(name, ImportProblem.NOT_ISSUED, (checked as ActivationFileImport.Checked.Refused).refusal.problem)
      assertEquals(name, ImportProblem.NOT_ISSUED, imp.import(bytes(v), v.code!!)?.problem)
    }
  }

  @Test
  fun aFailedStoreIsReported() {
    val v = vector("activation-phone")
    val target = Recorder().apply { fail = true }
    assertEquals(ImportProblem.NOT_STORED, importer(target).import(bytes(v), v.code!!)?.problem)
  }

  @Test
  fun theDebugBuildTrustsTheRealKeyAndTheTestKey() {
    val keys = PhoneActivationKeys.trusted()
    assertEquals(listOf(realKey, testKey), keys)
    assertEquals(listOf("simplego-activation-signing-1", "TEST ONLY"), keys.map { it.name })
    assertTrue(BuildConfig.SIMPLEGO_ACTIVATION_KEYS.contains(testKey.publicKeyHex))
    assertEquals(emptyList<TrustedActivationKey>(), PhoneActivationKeys.parse(""))
  }

  @Test
  fun theRealKeyHasItsKeyId() {
    // The key_id of the real activation key, computed from its public key (format section 4)
    assertEquals("ec1e0a1b8f140a7191ffe7b6a6f71afe", realKey.keyIdHex)
    val fromBuild = PhoneActivationKeys.trusted().single { it.name == "simplego-activation-signing-1" }
    assertEquals("ec1e0a1b8f140a7191ffe7b6a6f71afe", fromBuild.keyIdHex)
  }

  @Test
  fun anEntryWithoutANameIsRefused() {
    assertThrows(IllegalArgumentException::class.java) { PhoneActivationKeys.parse(realKey.publicKeyHex) }
  }

  private val realKey = TrustedActivationKey.fromHex("1b7435ca513f0ac6776cc023c60fc48ab93044e1f53059f24321547d1672fa3d", "simplego-activation-signing-1")

  // The pending file of `content write`

  private fun pending() = PendingActivationFile(File(tmp.root, "pending.bin"), FakeCipher())

  @Test
  fun aSecondWriteReplacesThePendingFile() {
    val p = pending()
    assertTrue(p.state() is PendingActivationFile.State.None)
    assertTrue(p.write(ByteArrayInputStream(byteArrayOf(1, 2, 3))))
    assertTrue(p.write(ByteArrayInputStream(byteArrayOf(4, 5))))
    assertArrayEquals(byteArrayOf(4, 5), (p.state() as PendingActivationFile.State.Pending).bytes)
    // Kept encrypted, never as written
    assertFalse(File(tmp.root, "pending.bin").readBytes().contentEquals(byteArrayOf(4, 5)))
    p.clear()
    assertTrue(p.state() is PendingActivationFile.State.None)
  }

  @Test
  fun sixtyFourKibAreKeptOneByteMoreIsRefused() {
    val p = pending()
    assertTrue(p.write(ByteArrayInputStream(ByteArray(64 * 1024) { 1 })))
    assertEquals(64 * 1024, (p.state() as PendingActivationFile.State.Pending).bytes.size)
    assertFalse(p.write(ByteArrayInputStream(ByteArray(64 * 1024 + 1) { 1 })))
    assertTrue(p.state() is PendingActivationFile.State.TooLarge)
    p.clearRefusal()
    assertTrue(p.state() is PendingActivationFile.State.None)
    assertTrue(p.write(ByteArrayInputStream(byteArrayOf(9))))
    assertTrue(p.state() is PendingActivationFile.State.Pending)
  }

  // The provider commands with a file

  private fun activationStore() =
    UnlockCodeStore(File(tmp.root, "activation"), FakeCipher(), UnlockCodeHasher(BcArgon2id, memoryKiB = 1024, iterations = 1), CalculatorCode::isActivationCode)

  @Test
  fun activateImportsThePendingFile() {
    val v = vector("activation-phone-no-support")
    val store = activationStore()
    val p = pending()
    val target = Recorder()
    var cleared = 0
    val commands = ActivationCommands(store, p, { importer(ActivationImportTarget { c, code -> target.store(c, code); store.setCode(code) }) }, { cleared++ }) { false }
    assertEquals(mapOf("activation" to "no", "setup" to "open", "support_optional" to "yes"), commands.status())
    assertFalse(commands.status().containsKey("file_import"))

    assertTrue(p.write(ByteArrayInputStream(bytes(v))))
    delays = 0
    assertEquals(ActivationCommands.ERROR_WRONG_CODE, commands.activate("111111+222222"))
    assertEquals(1, delays)
    assertFalse(store.hasCode())
    assertTrue("the file stays after a wrong code", p.state() is PendingActivationFile.State.Pending)

    assertEquals(ActivationCommands.OK, commands.activate(v.code))
    assertTrue(store.verify(CalculatorCode.normalize(v.code!!)))
    assertNull(target.stored.single().first.supportAddress)
    assertTrue(p.state() is PendingActivationFile.State.None)
    assertEquals(0, cleared)
    assertEquals(mapOf("activation" to "yes", "setup" to "open", "support_optional" to "yes"), commands.status())

    // Without a file again: the code-only activation, which drops the import
    assertEquals(ActivationCommands.OK, commands.activate("123456+654321"))
    assertEquals(1, cleared)
  }

  @Test
  fun activateReportsARefusedFileAndNeverActivatesWithTheCodeAlone() {
    val store = activationStore()
    val p = pending()
    val commands = ActivationCommands(store, p, { importer(Recorder()) }) { false }
    for ((name, expected) in listOf(
      "refused-altered-signature" to ActivationCommands.ERROR_NOT_ISSUED,
      "activation-desktop" to ActivationCommands.ERROR_DESKTOP_FILE,
      "activation-phone-features" to ActivationCommands.ERROR_NEWER_APP,
      "activation-phone-directory" to ActivationCommands.ERROR_NEWER_APP,
      "refused-phone-support-null" to ActivationCommands.ERROR_UNUSABLE,
    )) {
      val v = vector(name)
      assertTrue(p.write(ByteArrayInputStream(bytes(v))))
      assertTrue(name, commands.activate(v.code).startsWith(expected))
      assertFalse(name, store.hasCode())
    }
    // A write of more than 64 KiB: reported once, nothing activated
    assertFalse(p.write(ByteArrayInputStream(ByteArray(64 * 1024 + 1))))
    assertEquals(ActivationCommands.ERROR_FILE_TOO_LARGE, commands.activate("123456+654321"))
    assertFalse(store.hasCode())
    // The code format is checked before the file
    assertEquals(ActivationCommands.ERROR_FORMAT, commands.activate("4829+3051"))
  }

  @Test
  fun aFileRefusedInStepsOneToThreeIsDeletedAndTheCodeAloneWorksAfterIt() {
    val store = activationStore()
    val p = pending()
    var cleared = 0
    // A release build trusts only the real key: the test vector has an unknown key there
    val releaseImporter = { ActivationFileImport(emptyList(), Recorder(), BouncyCastleArgon2idKdf) { delays++ } }
    val v = vector("activation-phone")
    assertTrue(p.write(ByteArrayInputStream(bytes(v))))
    val commands = ActivationCommands(store, p, releaseImporter, { cleared++ }) { false }
    assertTrue(commands.activate(v.code).startsWith("${ActivationCommands.ERROR_NOT_ISSUED} (unknown_key:"))
    assertTrue("the refused file is deleted", p.state() is PendingActivationFile.State.None)
    assertFalse(File(tmp.root, "pending.bin").exists())
    assertFalse(store.hasCode())

    // Right after it, without clearing anything: the code-only activation
    assertEquals(ActivationCommands.OK, commands.activate("123456+654321"))
    assertTrue(store.hasCode())
    assertEquals(1, cleared)

    // A broken signature and a broken form are deleted the same way
    for (name in listOf("refused-altered-signature")) {
      val r = vector(name)
      assertTrue(p.write(ByteArrayInputStream(bytes(r))))
      assertTrue(name, ActivationCommands(activationStore(), p, { importer(Recorder()) }) { false }.activate(r.code).startsWith(ActivationCommands.ERROR_NOT_ISSUED))
      assertTrue(name, p.state() is PendingActivationFile.State.None)
    }
    assertTrue(p.write(ByteArrayInputStream("not an activation file".toByteArray())))
    assertTrue(ActivationCommands(activationStore(), p, { importer(Recorder()) }) { false }.activate("123456+654321").startsWith(ActivationCommands.ERROR_NOT_ISSUED))
    assertTrue(p.state() is PendingActivationFile.State.None)
  }

  @Test
  fun aFileWithAValidSignatureStaysPendingAfterItsRefusal() {
    val p = pending()
    for (name in listOf("activation-desktop", "activation-phone-features", "refused-phone-support-null")) {
      val v = vector(name)
      assertTrue(p.write(ByteArrayInputStream(bytes(v))))
      ActivationCommands(activationStore(), p, { importer(Recorder()) }) { false }.activate(v.code)
      assertTrue(name, p.state() is PendingActivationFile.State.Pending)
    }
  }

  // The encrypted configuration

  @Test
  fun theConfigurationIsStoredEncrypted() {
    val v = vector("activation-phone")
    val target = Recorder()
    importer(target).import(bytes(v), v.code!!)
    val config = target.stored.single().first
    val file = File(tmp.root, "config.bin")
    val store = ActivationConfigStore(file, FakeCipher())
    assertNull(store.load())
    store.save(config)
    val raw = String(file.readBytes(), Charsets.ISO_8859_1)
    assertFalse(raw.contains(config.updateKey!!))
    val back = store.load()!!
    assertEquals(config.smp, back.smp)
    assertEquals(config.supportAddress, back.supportAddress)
    assertEquals(config.updateKey, back.updateKey)
    assertEquals(config.fileId, back.fileId)
    // A file that cannot be read is not a missing file
    file.writeBytes(byteArrayOf(1, 2, 3))
    assertThrows(Exception::class.java) { store.load() }
    assertTrue(store.clear())
    assertNull(store.load())
  }
}
