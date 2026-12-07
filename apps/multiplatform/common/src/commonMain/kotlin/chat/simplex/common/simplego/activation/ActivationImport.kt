package chat.simplex.common.simplego.activation

/**
 * Steps 4 to 6 of section 6 for an activation file that passed [VerifiedActivationFile.read]: maps
 * and checks the code, derives the key, decrypts, checks the payload (step 5), then step 6 in the
 * order of the format document: the app's [deviceClass], the switch rule of section 12.1, the
 * network mode value, the addresses with the network mode rules and the group link servers. The code and the plaintext are cleared before this returns. A wrong code
 * is refused at once; the short delay after it is the caller's.
 */
fun VerifiedActivationFile.openActivation(
  code: CharSequence,
  deviceClass: DeviceClass,
  kdf: Argon2idKdf = BouncyCastleArgon2idKdf,
): ActivationResult<ActivationPayload> = refusalsAsResult {
  if (kind != ActivationFileKind.ACTIVATION) {
    throw ActivationRefusal(RefusalReason.NOT_AN_ACTIVATION_FILE, "this is an update file, not an activation file")
  }
  val activationCode = ActivationCode.parseOrRefuse(code)
  val plaintext = try {
    decryptWithCode(activationCode, kdf)
  } finally {
    activationCode.wipe()
  }
  val raw = try {
    RawPayload.parse(plaintext, ActivationFileKind.ACTIVATION)
  } finally {
    plaintext.fill(0)
  }
  try {
    if (raw.deviceClass != deviceClass) {
      throw ActivationRefusal(RefusalReason.DEVICE_CLASS_MISMATCH, "the file is for another device class")
    }
    raw.checkClassRules()
    raw.finish()
  } catch (e: ActivationRefusal) {
    raw.wipe()
    throw e
  }
}

object ActivationImport {
  /** Steps 1 to 6 for an activation file in one call, for a caller that has file and code together. */
  fun importActivation(
    file: ByteArray,
    trustedKeys: List<TrustedActivationKey>,
    code: CharSequence,
    deviceClass: DeviceClass,
    kdf: Argon2idKdf = BouncyCastleArgon2idKdf,
  ): ActivationResult<ActivationPayload> = when (val verified = VerifiedActivationFile.read(file, trustedKeys)) {
    is ActivationResult.Refused -> verified
    is ActivationResult.Success -> verified.value.openActivation(code, deviceClass, kdf)
  }
}
