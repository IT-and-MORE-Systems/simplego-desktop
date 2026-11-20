package chat.simplex.common.simplego.activation

import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_SMP
import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_XFTP
import chat.simplex.common.simplego.activation.ActivationPayloadTest.Companion.UPDATE_KEY_HEX
import chat.simplex.common.simplego.activation.ActivationPayloadTest.Companion.sample
import chat.simplex.common.simplego.activation.ActivationPayloadTest.Companion.servers
import chat.simplex.common.simplego.activation.ActivationPayloadTest.Companion.supportAddress
import chat.simplex.common.simplego.activation.ActivationPayloadTest.Companion.with
import kotlinx.serialization.json.*
import kotlin.test.*

class ActivationUpdateTest {
  private val signer = TestSigner()
  private val trusted = listOf(signer.trusted)
  private val key = hex(UPDATE_KEY_HEX)

  private fun installation(lastSequence: Long = 0, keys: List<ByteArray> = listOf(key), device: DeviceClass = DeviceClass.DESKTOP) =
    ActivationInstallation("TEST-CUSTOMER-0001", device, keys, lastSequence)

  private fun update(json: JsonObject, updateKey: ByteArray = key) = signer.updateFile(json.toString().toByteArray(), updateKey)

  private fun updateJson(sequence: Long = 1, mode: NetworkMode = NetworkMode.TOR_REQUIRED) =
    sample(ActivationFileKind.UPDATE, mode).with("sequence", JsonPrimitive(sequence))

  private fun open(file: ByteArray, inst: ActivationInstallation = installation()) = ActivationImport.importUpdate(file, trusted, inst)

  @Test
  fun theSequenceMustGrow() {
    val file = update(updateJson(sequence = 3))
    assertSuccess(open(file, installation(lastSequence = 0)))
    assertSuccess(open(file, installation(lastSequence = 2)))
    assertRefused(RefusalReason.REPLAYED_SEQUENCE, open(file, installation(lastSequence = 3)))
    assertRefused(RefusalReason.REPLAYED_SEQUENCE, open(file, installation(lastSequence = 4)))
  }

  @Test
  fun customerDeviceAndKeyMustBeTheInstallations() {
    assertRefused(RefusalReason.CUSTOMER_MISMATCH, open(update(updateJson().with("customer_ref", JsonPrimitive("TEST-CUSTOMER-0002")))))
    assertRefused(RefusalReason.CUSTOMER_MISMATCH, open(update(updateJson().with("customer_ref", JsonPrimitive("test-customer-0001")))))
    assertRefused(RefusalReason.DEVICE_CLASS_MISMATCH, open(update(updateJson()), installation(device = DeviceClass.PHONE)))
    assertRefused(RefusalReason.WRONG_UPDATE_KEY, open(update(updateJson()), installation(keys = listOf(ByteArray(32) { 1 }))))
    assertRefused(RefusalReason.WRONG_UPDATE_KEY, open(update(updateJson()), installation(keys = emptyList())))
    // the key id in the salt field picks the stored key
    assertSuccess(open(update(updateJson()), installation(keys = listOf(ByteArray(32) { 1 }, key))))
  }

  @Test
  fun theUpdateRulesHoldToo() {
    assertRefused(RefusalReason.KIND_MISMATCH, open(update(sample(ActivationFileKind.ACTIVATION))))
    assertRefused(RefusalReason.BAD_PAYLOAD, open(update(updateJson(sequence = 0))))
    val clearnetInTorRequired = updateJson().with("servers", buildJsonObject {
      putJsonArray("smp") { add(servers(NetworkMode.DIRECT).first) }
      putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) }
    })
    assertRefused(RefusalReason.NETWORK_MODE_RULE, open(update(clearnetInTorRequired)))
  }

  @Test
  fun anActivationFileIsNotAnUpdate() {
    val activation = signer.activationFile(sample().toString().toByteArray(), "482913x105377")
    assertRefused(RefusalReason.NOT_AN_UPDATE_FILE, open(activation))
  }

  @Test
  fun aNewUpdateKeyIsOptional() {
    assertFalse(assertSuccess(open(update(updateJson()))).hasUpdateKey)
    val newKey = "40d483f71d4dd14c19df85ef5cfe1747b23f87a7eaa4064227475ae0f4750f09"
    val p = assertSuccess(open(update(updateJson().with("update_key", JsonPrimitive(newKey)))))
    assertEquals(newKey, p.updateKey()!!.toHex())
  }

  private fun stored(mode: NetworkMode = NetworkMode.TOR_REQUIRED): AppliedConfiguration {
    val (smp, xftp, support) = servers(mode)
    return AppliedConfiguration(mode, listOf(smp), listOf(xftp), support)
  }

  private fun payload(mode: NetworkMode, smp: List<String>? = null, xftp: List<String>? = null, support: String? = null): ActivationPayload {
    val (s, x, sup) = servers(mode)
    val json = updateJson(mode = mode)
      .with("servers", buildJsonObject {
        putJsonArray("smp") { (smp ?: listOf(s)).forEach { add(it) } }
        putJsonArray("xftp") { (xftp ?: listOf(x)).forEach { add(it) } }
      })
      .with("support_address", JsonPrimitive(support ?: sup))
    return ActivationPayload.parse(json.toString().toByteArray(), ActivationFileKind.UPDATE)
  }

  @Test
  fun summaryOfAnUnchangedConfiguration() {
    val s = summariseUpdate(stored(), payload(NetworkMode.TOR_REQUIRED))
    assertFalse(s.hasChanges)
    assertFalse(s.networkModeLessStrict)
    assertTrue(s.serversAdded.isEmpty() && s.serversRemoved.isEmpty())
  }

  @Test
  fun summaryOfServersShowsHostsOnly() {
    val (smp, xftp, _) = servers(NetworkMode.TOR_REQUIRED)
    val second = "smp://TEST-ONLY-FINGERPRINT-SMP2:TEST-ONLY-PASSWORD-2@smp-b.example.invalid,$ONION_SMP:5223"
    val added = summariseUpdate(stored(), payload(NetworkMode.TOR_REQUIRED, smp = listOf(smp, second)))
    assertEquals(listOf(ServerHosts("smp", listOf("smp-b.example.invalid", ONION_SMP))), added.serversAdded)
    assertTrue(added.serversRemoved.isEmpty())
    assertTrue(added.hasChanges)

    val newXftp = "xftp://TEST-ONLY-FINGERPRINT-XFTP:TEST-ONLY-PASSWORD@$ONION_SMP"
    val replaced = summariseUpdate(stored(), payload(NetworkMode.TOR_REQUIRED, xftp = listOf(newXftp)))
    assertEquals(listOf(ServerHosts("xftp", listOf(ONION_SMP))), replaced.serversAdded)
    assertEquals(listOf(ServerHosts("xftp", listOf(ONION_XFTP))), replaced.serversRemoved)

    // a changed password: the same hosts as removed and added, the password nowhere
    val newPassword = smp.replace("TEST-ONLY-PASSWORD", "TEST-ONLY-NEW-PASSWORD")
    val password = summariseUpdate(stored(), payload(NetworkMode.TOR_REQUIRED, smp = listOf(newPassword)))
    assertEquals(password.serversAdded.map { it.hosts }, password.serversRemoved.map { it.hosts })
    for (text in listOf(password.toString(), added.toString(), replaced.toString())) {
      assertNotContains(text, "PASSWORD")
      assertNotContains(text, "FINGERPRINT")
    }
  }

  @Test
  fun summaryOfTheSupportAddress() {
    val changed = summariseUpdate(stored(), payload(NetworkMode.TOR_REQUIRED, support = supportAddress(ActivationHostsTest.ONION_REFERENCE)))
    assertTrue(changed.supportAddressChanged)
    assertTrue(changed.hasChanges)
    assertNotContains(changed.toString(), ActivationHostsTest.ONION_REFERENCE)
  }

  @Test
  fun summaryNamesEveryLessStrictMode() {
    val lessStrict = setOf(
      NetworkMode.TOR_REQUIRED to NetworkMode.TOR_OPTIONAL,
      NetworkMode.TOR_REQUIRED to NetworkMode.DIRECT,
      NetworkMode.TOR_OPTIONAL to NetworkMode.DIRECT,
    )
    for (old in NetworkMode.entries) for (new in NetworkMode.entries) {
      val s = summariseUpdate(stored(old), payload(new))
      assertEquals(old, s.oldNetworkMode)
      assertEquals(new, s.newNetworkMode)
      assertEquals((old to new) in lessStrict, s.networkModeLessStrict, "$old to $new")
      assertEquals(old != new, s.networkModeChanged)
      assertEquals(s.networkModeLessStrict, s.toString().contains("less strict"))
    }
  }

  @Test
  fun installationAndConfigurationShowNoSecret() {
    val inst = installation()
    assertNotContains(inst.toString(), UPDATE_KEY_HEX)
    val conf = stored(NetworkMode.TOR_OPTIONAL)
    assertNotContains(conf.toString(), "PASSWORD")
    assertNotContains(conf.toString(), ONION_SMP)
    inst.wipe()
    assertContentEquals(ByteArray(32), inst.updateKeys.single())
    // the caller's array is a separate copy
    assertContentEquals(hex(UPDATE_KEY_HEX), key)
  }
}
