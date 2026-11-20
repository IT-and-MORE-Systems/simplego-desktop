package chat.simplex.common.simplego.activation

import kotlin.test.*

class ActivationContainerTest {
  private val signer = TestSigner()
  private val trusted = listOf(signer.trusted)
  private val plaintext = "{\"test\":true}".toByteArray()
  private val updateKey = ByteArray(32) { (it * 7).toByte() }

  private val activation: ByteArray by lazy { signer.activationFile(plaintext, "482913x105377") }
  private val update: ByteArray by lazy { signer.updateFile(plaintext, updateKey) }

  private fun read(file: ByteArray, keys: List<TrustedActivationKey> = trusted) = VerifiedActivationFile.read(file, keys)

  private fun decrypt(file: ByteArray, code: String): ActivationResult<ByteArray> = refusalsAsResult {
    VerifiedActivationFile.readOrRefuse(file, trusted).decryptWithCode(ActivationCode.parseOrRefuse(code), BouncyCastleArgon2idKdf)
  }

  @Test
  fun anActivationFileOpensWithItsCodeOnly() {
    val verified = assertSuccess(read(activation))
    assertEquals(ActivationFileKind.ACTIVATION, verified.kind)
    assertEquals("own test key", verified.signerName)
    assertContentEquals(plaintext, assertSuccess(decrypt(activation, "482913 × 105377")))
    assertRefused(RefusalReason.WRONG_CODE, decrypt(activation, "482913x105378"))
  }

  @Test
  fun anUpdateFileOpensWithAStoredUpdateKeyOnly() {
    val verified = assertSuccess(read(update))
    assertEquals(ActivationFileKind.UPDATE, verified.kind)
    val other = ByteArray(32) { 1 }
    assertContentEquals(plaintext, assertSuccess(refusalsAsResult { verified.decryptWithUpdateKeys(listOf(other, updateKey)) }))
    assertRefused(RefusalReason.WRONG_UPDATE_KEY, refusalsAsResult { verified.decryptWithUpdateKeys(listOf(other)) })
    assertRefused(RefusalReason.WRONG_UPDATE_KEY, refusalsAsResult { verified.decryptWithUpdateKeys(emptyList()) })
  }

  @Test
  fun aFileOfTheOtherKindIsNotOpened() {
    val code = ActivationCode.parseOrRefuse("482913x105377")
    assertRefused(RefusalReason.NOT_AN_ACTIVATION_FILE, refusalsAsResult { assertSuccess(read(update)).decryptWithCode(code, BouncyCastleArgon2idKdf) })
    assertRefused(RefusalReason.NOT_AN_UPDATE_FILE, refusalsAsResult { assertSuccess(read(activation)).decryptWithUpdateKeys(listOf(updateKey)) })
  }

  @Test
  fun theSignatureCoversEveryByteOfHeaderAndCiphertext() {
    // Each changed byte must stop the file before any key derivation, at the signature or at an earlier check.
    for (i in 0 until update.size - 64) {
      val changed = update.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
      val result = read(changed)
      assertTrue(result is ActivationResult.Refused, "byte $i changed, but the file was accepted")
    }
    for (i in update.size - 64 until update.size) {
      val changed = update.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
      assertRefused(RefusalReason.BAD_SIGNATURE, read(changed), "signature byte $i")
    }
    // The salt and nonce are not range checked, so a change there is caught by the signature itself.
    for (i in listOf(16, 31, 33, 44, 66, update.size - 65)) {
      val changed = update.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
      assertRefused(RefusalReason.BAD_SIGNATURE, read(changed), "byte $i")
    }
  }

  @Test
  fun theKeyMustBeInTheCallersList() {
    assertRefused(RefusalReason.UNKNOWN_KEY, read(update, emptyList()))
    assertRefused(RefusalReason.UNKNOWN_KEY, read(update, listOf(TrustedActivationKey.fromHex(TEST_PUBLIC_KEY_HEX, "test"))))
    // A key_id of a trusted key with another key's signature
    val other = TestSigner()
    val h = other.header(2, 0, 0, 0, updateKeyId(updateKey), ByteArray(12), 16, keyId = signer.trusted.keyId)
    assertRefused(RefusalReason.BAD_SIGNATURE, read(other.sign(h, ByteArray(16))))
  }

  @Test
  fun structureAndBoundsAreCheckedInOrder() {
    fun file(kdf: Int = 2, m: Long = 0, t: Long = 0, p: Int = 0, version: Int = 1, aead: Int = 1, sig: Int = 1, ctLen: Int = 16, ct: Int = 16) =
      signer.sign(signer.header(kdf, m, t, p, ByteArray(16), ByteArray(12), ctLen, version, aead, sig), ByteArray(ct))
    assertSuccess(read(file()))
    assertSuccess(read(file(kdf = 1, m = 65_536, t = 3, p = 1)))
    assertSuccess(read(file(kdf = 1, m = 262_144, t = 10, p = 4)))
    assertRefused(RefusalReason.TOO_LARGE, read(ByteArray(64 * 1024 + 1)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read(ByteArray(0)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read("SXACT".toByteArray()))
    assertRefused(RefusalReason.BAD_MAGIC, read(file().also { it[0] = 'X'.code.toByte() }))
    assertRefused(RefusalReason.UNSUPPORTED_VERSION, read(file(version = 2)))
    assertRefused(RefusalReason.UNSUPPORTED_VERSION, read(file(version = 0)))
    assertRefused(RefusalReason.UNKNOWN_KDF_ALG, read(file(kdf = 0)))
    assertRefused(RefusalReason.UNKNOWN_KDF_ALG, read(file(kdf = 3)))
    for ((m, t, p) in listOf(Triple(65_535L, 3L, 1), Triple(262_145L, 3L, 1), Triple(65_536L, 2L, 1), Triple(65_536L, 11L, 1),
      Triple(65_536L, 3L, 0), Triple(65_536L, 3L, 5), Triple(0xffffffffL, 3L, 1))) {
      assertRefused(RefusalReason.KDF_PARAMS_OUT_OF_BOUNDS, read(file(kdf = 1, m = m, t = t, p = p)), "m $m t $t p $p")
    }
    assertRefused(RefusalReason.KDF_PARAMS_OUT_OF_BOUNDS, read(file(m = 1)))
    assertRefused(RefusalReason.KDF_PARAMS_OUT_OF_BOUNDS, read(file(t = 1)))
    assertRefused(RefusalReason.KDF_PARAMS_OUT_OF_BOUNDS, read(file(p = 1)))
    assertRefused(RefusalReason.UNKNOWN_AEAD_ALG, read(file(aead = 2)))
    assertRefused(RefusalReason.UNKNOWN_SIG_ALG, read(file(sig = 2)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read(file(ctLen = 15, ct = 15)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read(file(ctLen = 17)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read(file(ctLen = 15)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read(file(ctLen = -1)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read(file() + ByteArray(1)))
    assertRefused(RefusalReason.LENGTH_MISMATCH, read(file().copyOf(66 + 16 + 63)))
  }

  @Test
  fun resultsNameNoSecret() {
    val verified = assertSuccess(read(activation))
    assertEquals("VerifiedActivationFile(activation, signed by own test key)", verified.toString())
    assertEquals("Success", ActivationResult.Success(plaintext).toString())
  }
}
