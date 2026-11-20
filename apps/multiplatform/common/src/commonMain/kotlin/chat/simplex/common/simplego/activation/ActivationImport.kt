package chat.simplex.common.simplego.activation

/**
 * Steps 4 to 6 of section 6 for an activation file that passed [VerifiedActivationFile.read]: maps
 * and checks the code, derives the key, decrypts, checks the payload, the app's [deviceClass] and
 * the network mode rules. The code and the plaintext are cleared before this returns. A wrong code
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
  val payload = try {
    ActivationPayload.parse(plaintext, ActivationFileKind.ACTIVATION)
  } finally {
    plaintext.fill(0)
  }
  try {
    if (payload.deviceClass != deviceClass) {
      throw ActivationRefusal(RefusalReason.DEVICE_CLASS_MISMATCH, "the file is for another device class")
    }
    payload.checkNetworkMode()
  } catch (e: ActivationRefusal) {
    payload.wipe()
    throw e
  }
  payload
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
