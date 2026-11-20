package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.*
import kotlin.test.*

/** All 49 cases of the test vectors of sentinelx-provisioning c78e906. */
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
    assertEquals(49, vectors.count { it.kind == "any" || it.kind == "activation" || it.kind == "update" })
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
  fun updateCasesGiveTheirPayloadOrTheirReason() {
    val cases = vectors.filter { it.kind == "update" }
    assertEquals(12, cases.size)
    for (v in cases) {
      val i = v.installation!!
      assertEquals(i.updateKeyIdHex, updateKeyId(hex(i.updateKeyHex)).toHex(), v.name)
      val installation = ActivationInstallation(i.customerRef, DeviceClass.fromJson(i.deviceClass)!!, listOf(hex(i.updateKeyHex)), i.lastSequence)
      val result = ActivationImport.importUpdate(v.bytes, v.trustedKeys, installation)
      if (v.expected == "ok") {
        assertPayloadIs(v, assertSuccess(result, v.name))
      } else {
        assertRefused(RefusalReason.fromCode(v.expected)!!, result, v.name)
      }
    }
  }

  /** After an ok activation and update the installation keeps the update key and the sequence (README). */
  @Test
  fun activationThenUpdatesInOrder() {
    val activation = vectors.single { it.name == "activation-phone" }
    val p = assertSuccess(ActivationImport.importActivation(activation.bytes, activation.trustedKeys, activation.code!!, DeviceClass.PHONE))
    var installation = ActivationInstallation(p.customerRef, p.deviceClass, listOf(p.updateKey()!!), p.sequence)
    var applied = AppliedConfiguration.of(p)

    val first = vectors.single { it.name == "update-phone" }
    val u1 = assertSuccess(ActivationImport.importUpdate(first.bytes, first.trustedKeys, installation))
    assertFalse(summariseUpdate(applied, u1).hasChanges)
    installation = ActivationInstallation(installation.customerRef, installation.deviceClass, installation.updateKeys, u1.sequence)
    applied = AppliedConfiguration.of(u1)
    assertRefused(RefusalReason.REPLAYED_SEQUENCE, ActivationImport.importUpdate(first.bytes, first.trustedKeys, installation))

    val rotate = vectors.single { it.name == "update-phone-rotate-key" }
    val u3 = assertSuccess(ActivationImport.importUpdate(rotate.bytes, rotate.trustedKeys, installation))
    val summary = summariseUpdate(applied, u3)
    assertEquals(NetworkMode.TOR_REQUIRED, summary.oldNetworkMode)
    assertEquals(NetworkMode.TOR_OPTIONAL, summary.newNetworkMode)
    assertTrue(summary.networkModeLessStrict)
    assertTrue(summary.supportAddressChanged)
    assertEquals(listOf("smp", "xftp"), summary.serversAdded.map { it.protocol })
    assertEquals(listOf("smp-a.example.invalid"), summary.serversAdded[0].hosts.drop(1))
    assertEquals(2, summary.serversRemoved.size)
    val newKey = u3.updateKey()!!
    assertEquals(rotate.expectedPayload!!.getValue("update_key").jsonPrimitive.content, newKey.toHex())
    // after the rotation an update under the old key is no longer for this installation
    installation = ActivationInstallation(installation.customerRef, installation.deviceClass, listOf(newKey), u3.sequence)
    val sequence3 = vectors.single { it.name == "update-phone-sequence-3" }
    assertRefused(RefusalReason.WRONG_UPDATE_KEY, ActivationImport.importUpdate(sequence3.bytes, sequence3.trustedKeys, installation))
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
}
