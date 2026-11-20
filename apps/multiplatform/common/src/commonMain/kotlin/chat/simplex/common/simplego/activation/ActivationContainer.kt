package chat.simplex.common.simplego.activation

import chat.simplex.common.simplego.activation.RefusalReason.*

/** The two kinds of file in the same container (section 1), named as in the payload's `kind`. */
enum class ActivationFileKind(val json: String) {
  ACTIVATION("activation"),
  UPDATE("update");

  companion object {
    fun fromJson(s: String): ActivationFileKind? = entries.firstOrNull { it.json == s }
  }
}

internal object Sxact {
  val MAGIC = "SXACT".toByteArray(Charsets.US_ASCII)
  const val VERSION = 1
  const val HEADER_LENGTH = 66
  const val TAG_LENGTH = 16
  const val SIGNATURE_LENGTH = 64
  const val MAX_FILE_LENGTH = 64 * 1024
  const val KEY_LENGTH = 32
  val SIGNATURE_DOMAIN = "SXACT-v1-SIG\u0000".toByteArray(Charsets.US_ASCII)

  const val KDF_ARGON2ID = 1
  const val KDF_UPDATE_KEY = 2
  const val AEAD_AES_256_GCM = 1
  const val SIG_ED25519 = 1

  const val ARGON2_MEMORY_MIN_KIB = 65_536L
  const val ARGON2_MEMORY_MAX_KIB = 262_144L
  const val ARGON2_ITERATIONS_MIN = 3L
  const val ARGON2_ITERATIONS_MAX = 10L
  const val ARGON2_LANES_MIN = 1
  const val ARGON2_LANES_MAX = 4
}

/** The 66-byte header of section 4, read without any check. */
internal class ContainerHeader(val bytes: ByteArray) {
  val version: Int = u8(5)
  val kdfAlg: Int = u8(6)
  val kdfMemoryKib: Long = u32(7)
  val kdfIterations: Long = u32(11)
  val kdfParallelism: Int = u8(15)
  val salt: ByteArray = bytes.copyOfRange(16, 32)
  val aeadAlg: Int = u8(32)
  val nonce: ByteArray = bytes.copyOfRange(33, 45)
  val sigAlg: Int = u8(45)
  val keyId: ByteArray = bytes.copyOfRange(46, 62)
  val ciphertextLength: Long = u32(62)

  private fun u8(i: Int): Int = bytes[i].toInt() and 0xff
  private fun u32(i: Int): Long = (0 until 4).fold(0L) { acc, k -> (acc shl 8) or (bytes[i + k].toLong() and 0xff) }
}

/** The id of an update key: the first 16 bytes of SHA-256 over the 32-byte key (section 5). */
internal fun updateKeyId(updateKey: ByteArray): ByteArray = sha256(updateKey).copyOf(16)

/**
 * A file that passed steps 1 to 3 of the order of checks (section 6): size, magic, version,
 * algorithms, parameter bounds, exact length, a trusted key_id and a valid signature. Nothing is
 * decrypted yet, so an app asks for the activation code only after [read] succeeded.
 */
class VerifiedActivationFile private constructor(
  internal val header: ContainerHeader,
  private val ciphertext: ByteArray,
  val signerName: String,
) {
  val kind: ActivationFileKind
    get() = if (header.kdfAlg == Sxact.KDF_ARGON2ID) ActivationFileKind.ACTIVATION else ActivationFileKind.UPDATE

  /** Step 4 for an activation file. The caller wipes the returned plaintext. */
  internal fun decryptWithCode(code: ActivationCode, kdf: Argon2idKdf): ByteArray {
    if (kind != ActivationFileKind.ACTIVATION) {
      throw ActivationRefusal(NOT_AN_ACTIVATION_FILE, "this is an update file, not an activation file")
    }
    val key = kdf.derive(
      code.canonical, header.salt, header.kdfMemoryKib.toInt(), header.kdfIterations.toInt(), header.kdfParallelism, Sxact.KEY_LENGTH
    )
    try {
      return aesGcmOpen(key, header.nonce, header.bytes, ciphertext)
        ?: throw ActivationRefusal(WRONG_CODE, "the code does not match this file")
    } finally {
      key.fill(0)
    }
  }

  /**
   * Step 4 for an update file: the update key id in the salt field selects one of the stored update
   * keys. The caller wipes the returned plaintext.
   */
  internal fun decryptWithUpdateKeys(updateKeys: List<ByteArray>): ByteArray {
    if (kind != ActivationFileKind.UPDATE) {
      throw ActivationRefusal(NOT_AN_UPDATE_FILE, "this is an activation file, not an update file")
    }
    val key = updateKeys.firstOrNull { it.size == Sxact.KEY_LENGTH && updateKeyId(it).contentEquals(header.salt) }
      ?: throw ActivationRefusal(WRONG_UPDATE_KEY, "this update is not for this installation")
    return aesGcmOpen(key, header.nonce, header.bytes, ciphertext)
      ?: throw ActivationRefusal(DECRYPT_FAILED, "the update file does not decrypt with the stored update key")
  }

  override fun toString(): String = "VerifiedActivationFile(${kind.json}, signed by $signerName)"

  companion object {
    /** Steps 1 to 3 of section 6. [trustedKeys] is the app's own list; the core trusts no key by itself. */
    fun read(file: ByteArray, trustedKeys: List<TrustedActivationKey>): ActivationResult<VerifiedActivationFile> =
      refusalsAsResult { readOrRefuse(file, trustedKeys) }

    internal fun readOrRefuse(file: ByteArray, trustedKeys: List<TrustedActivationKey>): VerifiedActivationFile {
      if (file.size > Sxact.MAX_FILE_LENGTH) throw ActivationRefusal(TOO_LARGE, "the file is larger than 64 KiB")
      if (file.size < Sxact.HEADER_LENGTH) throw lengthMismatch()
      if (!file.copyOfRange(0, Sxact.MAGIC.size).contentEquals(Sxact.MAGIC)) {
        throw ActivationRefusal(BAD_MAGIC, "not an SXACT file")
      }
      val header = ContainerHeader(file.copyOfRange(0, Sxact.HEADER_LENGTH))
      if (header.version != Sxact.VERSION) throw ActivationRefusal(UNSUPPORTED_VERSION, "unsupported SXACT version")
      when (header.kdfAlg) {
        Sxact.KDF_ARGON2ID ->
          if (header.kdfMemoryKib !in Sxact.ARGON2_MEMORY_MIN_KIB..Sxact.ARGON2_MEMORY_MAX_KIB ||
            header.kdfIterations !in Sxact.ARGON2_ITERATIONS_MIN..Sxact.ARGON2_ITERATIONS_MAX ||
            header.kdfParallelism !in Sxact.ARGON2_LANES_MIN..Sxact.ARGON2_LANES_MAX
          ) throw kdfParamsOutOfBounds()
        Sxact.KDF_UPDATE_KEY ->
          if (header.kdfMemoryKib != 0L || header.kdfIterations != 0L || header.kdfParallelism != 0) throw kdfParamsOutOfBounds()
        else -> throw ActivationRefusal(UNKNOWN_KDF_ALG, "unknown key derivation algorithm")
      }
      if (header.aeadAlg != Sxact.AEAD_AES_256_GCM) throw ActivationRefusal(UNKNOWN_AEAD_ALG, "unknown encryption algorithm")
      if (header.sigAlg != Sxact.SIG_ED25519) throw ActivationRefusal(UNKNOWN_SIG_ALG, "unknown signature algorithm")
      val ciphertextLength = header.ciphertextLength
      if (ciphertextLength < Sxact.TAG_LENGTH ||
        Sxact.HEADER_LENGTH + ciphertextLength + Sxact.SIGNATURE_LENGTH != file.size.toLong()
      ) throw lengthMismatch()
      val ciphertextEnd = Sxact.HEADER_LENGTH + ciphertextLength.toInt()
      val ciphertext = file.copyOfRange(Sxact.HEADER_LENGTH, ciphertextEnd)
      val signature = file.copyOfRange(ciphertextEnd, file.size)

      val key = trustedKeys.firstOrNull { it.keyId.contentEquals(header.keyId) }
        ?: throw ActivationRefusal(UNKNOWN_KEY, "the file is signed with a key that is not in the trusted list")
      val message = Sxact.SIGNATURE_DOMAIN + header.bytes + ciphertext
      if (!ed25519Verify(key.publicKey, message, signature)) {
        throw ActivationRefusal(BAD_SIGNATURE, "this file was not issued by IT & MORE Systems (signature invalid)")
      }
      return VerifiedActivationFile(header, ciphertext, key.name)
    }

    private fun lengthMismatch() =
      ActivationRefusal(LENGTH_MISMATCH, "the file length does not match its header (truncated or trailing bytes)")

    private fun kdfParamsOutOfBounds() = ActivationRefusal(KDF_PARAMS_OUT_OF_BOUNDS, "key derivation parameters out of bounds")
  }
}
