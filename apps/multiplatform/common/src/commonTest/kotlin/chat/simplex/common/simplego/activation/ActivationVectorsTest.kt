package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.*

/** The test vectors of sentinelx-provisioning c78e906, as far as the container goes. */
class ActivationVectorsTest {
  private val vectors = SxactVectors.all

  @Test
  fun theVectorsAreTheExpectedSet() {
    assertEquals(49, vectors.size)
    assertEquals(TEST_KEY_ID_HEX, TrustedActivationKey.fromHex(TEST_PUBLIC_KEY_HEX, "test").keyIdHex)
    for (v in vectors) {
      assertEquals(TEST_PUBLIC_KEY_HEX, v.trustedPublicKeyHex, v.name)
      if (v.expected != "ok") assertNotNull(RefusalReason.fromCode(v.expected), "${v.name}: no reason for ${v.expected}")
    }
  }

  /** Kind `any`: refused in steps 1 to 3, before any code or update key is used. */
  @Test
  fun containerCasesAreRefusedBeforeAnyKeyIsUsed() {
    val cases = vectors.filter { it.kind == "any" }
    assertEquals(20, cases.size)
    for (v in cases) {
      assertRefused(RefusalReason.fromCode(v.expected)!!, VerifiedActivationFile.read(v.bytes, v.trustedKeys), v.name)
    }
  }

  @Test
  fun activationCasesPassTheContainerOrStopAtTheCode() {
    for (v in vectors.filter { it.kind == "activation" }) {
      val verified = assertSuccess(VerifiedActivationFile.read(v.bytes, v.trustedKeys), v.name)
      assertEquals(ActivationFileKind.ACTIVATION, verified.kind, v.name)
      val result = refusalsAsResult { verified.decryptWithCode(ActivationCode.parseOrRefuse(v.code!!), BouncyCastleArgon2idKdf) }
      when (v.expected) {
        "bad_code", "wrong_code" -> assertRefused(RefusalReason.fromCode(v.expected)!!, result, v.name)
        else -> assertDecryptedPayloadIsTheFilesOwn(v, assertSuccess(result, v.name))
      }
    }
  }

  @Test
  fun updateCasesPassTheContainerOrStopAtTheUpdateKey() {
    for (v in vectors.filter { it.kind == "update" }) {
      val verified = assertSuccess(VerifiedActivationFile.read(v.bytes, v.trustedKeys), v.name)
      val installation = v.installation!!
      assertEquals(installation.updateKeyIdHex, updateKeyId(hex(installation.updateKeyHex)).toHex(), v.name)
      val result = refusalsAsResult { verified.decryptWithUpdateKeys(listOf(hex(installation.updateKeyHex))) }
      when (v.expected) {
        "wrong_update_key" -> assertRefused(RefusalReason.WRONG_UPDATE_KEY, result, v.name)
        "kind_mismatch" -> assertSuccess(result, v.name)
        else -> {
          assertEquals(ActivationFileKind.UPDATE, verified.kind, v.name)
          assertDecryptedPayloadIsTheFilesOwn(v, assertSuccess(result, v.name))
        }
      }
    }
  }

  private fun assertDecryptedPayloadIsTheFilesOwn(v: SxactVectors.Vector, plaintext: ByteArray) {
    val json = Json.parseToJsonElement(String(plaintext, Charsets.UTF_8)).jsonObject
    val expected = v.expectedPayload ?: return
    assertEquals(expected.getValue("file_id").jsonPrimitive.content, json.getValue("file_id").jsonPrimitive.content, v.name)
  }
}
