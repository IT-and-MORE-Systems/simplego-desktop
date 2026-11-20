package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.*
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
  fun activationCasesGiveTheirPayloadOrTheirReason() {
    val cases = vectors.filter { it.kind == "activation" }
    assertEquals(17, cases.size)
    for (v in cases) {
      val device = DeviceClass.fromJson(v.appDeviceClass!!)!!
      val result = ActivationImport.importActivation(v.bytes, v.trustedKeys, v.code!!, device)
      if (v.expected == "ok") {
        assertPayloadIs(v, assertSuccess(result, v.name))
      } else {
        assertRefused(RefusalReason.fromCode(v.expected)!!, result, v.name)
      }
    }
  }

  @Test
  fun anActivationIsRefusedByTheDeviceClassOfTheOtherApp() {
    val phone = vectors.single { it.name == "activation-phone" }
    val desktop = vectors.single { it.name == "activation-desktop" }
    assertRefused(RefusalReason.DEVICE_CLASS_MISMATCH, ActivationImport.importActivation(phone.bytes, phone.trustedKeys, phone.code!!, DeviceClass.DESKTOP))
    assertSuccess(ActivationImport.importActivation(desktop.bytes, desktop.trustedKeys, desktop.code!!, DeviceClass.DESKTOP))
  }

  @Test
  fun anUpdateFileIsNotAnActivationFile() {
    val update = vectors.first { it.name == "update-phone" }
    assertRefused(
      RefusalReason.NOT_AN_ACTIVATION_FILE,
      ActivationImport.importActivation(update.bytes, update.trustedKeys, "784822+583218", DeviceClass.PHONE)
    )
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
    assertEquals(s("support_address"), p.supportAddress, v.name)
    assertEquals(e["update_key"]?.jsonPrimitive?.content, p.updateKey()?.toHex(), v.name)
    assertEquals(
      setOf("payload_version", "kind", "file_id", "issued_at", "customer_ref", "device_class", "network_mode", "sequence", "servers", "support_address") +
        (if (e.containsKey("update_key")) setOf("update_key") else emptySet()),
      e.keys, "${v.name}: a field this test does not compare"
    )
  }

  private fun assertDecryptedPayloadIsTheFilesOwn(v: SxactVectors.Vector, plaintext: ByteArray) {
    val json = Json.parseToJsonElement(String(plaintext, Charsets.UTF_8)).jsonObject
    val expected = v.expectedPayload ?: return
    assertEquals(expected.getValue("file_id").jsonPrimitive.content, json.getValue("file_id").jsonPrimitive.content, v.name)
  }
}
