package chat.simplex.common.simplego.activation

import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_SMP
import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_SUPPORT
import chat.simplex.common.simplego.activation.ActivationHostsTest.Companion.ONION_XFTP
import kotlinx.serialization.json.*
import kotlin.test.*

class ActivationPayloadTest {
  companion object {
    const val UPDATE_KEY_HEX = "338553416a8fce785932b6a0cd61c688f9678f4dcfe7a4167d75d74709c9a882"

    fun supportAddress(vararg hosts: String) =
      "simplex:/contact#/?v=2-7&smp=smp%3A%2F%2FTEST-ONLY-FINGERPRINT-SUPPORT%40${hosts.joinToString("%2C")}%2FTESTONLYQUEUE%23%2F%3Fv%3D1-3%26dh%3DTEST-ONLY-DH-KEY"

    fun servers(mode: NetworkMode): Triple<String, String, String> = when (mode) {
      NetworkMode.TOR_REQUIRED -> Triple(
        "smp://TEST-ONLY-FINGERPRINT-SMP:TEST-ONLY-PASSWORD@$ONION_SMP",
        "xftp://TEST-ONLY-FINGERPRINT-XFTP:TEST-ONLY-PASSWORD@$ONION_XFTP:443",
        supportAddress(ONION_SUPPORT),
      )
      NetworkMode.TOR_OPTIONAL -> Triple(
        "smp://TEST-ONLY-FINGERPRINT-SMP:TEST-ONLY-PASSWORD@$ONION_SMP,smp-a.example.invalid",
        "xftp://TEST-ONLY-FINGERPRINT-XFTP:TEST-ONLY-PASSWORD@$ONION_XFTP,xftp-a.example.invalid:443",
        supportAddress(ONION_SUPPORT, "support.example.invalid"),
      )
      NetworkMode.DIRECT -> Triple(
        "smp://TEST-ONLY-FINGERPRINT-SMP:TEST-ONLY-PASSWORD@smp-a.example.invalid",
        "xftp://TEST-ONLY-FINGERPRINT-XFTP:TEST-ONLY-PASSWORD@xftp-a.example.invalid:443",
        supportAddress("support.example.invalid"),
      )
    }

    fun sample(kind: ActivationFileKind = ActivationFileKind.ACTIVATION, mode: NetworkMode = NetworkMode.TOR_REQUIRED, device: DeviceClass = DeviceClass.DESKTOP): JsonObject {
      val (smp, xftp, support) = servers(mode)
      return buildJsonObject {
        put("payload_version", 1)
        put("kind", kind.json)
        put("file_id", "0123456789abcdef0123456789abcdef")
        put("issued_at", "2026-11-19T18:00:00Z")
        put("customer_ref", "TEST-CUSTOMER-0001")
        put("device_class", device.json)
        put("network_mode", mode.json)
        putJsonObject("servers") {
          putJsonArray("smp") { add(smp) }
          putJsonArray("xftp") { add(xftp) }
        }
        put("support_address", support)
        if (kind == ActivationFileKind.ACTIVATION) put("update_key", UPDATE_KEY_HEX)
        put("sequence", if (kind == ActivationFileKind.ACTIVATION) 0 else 1)
      }
    }

    fun JsonObject.with(name: String, value: JsonElement?): JsonObject =
      JsonObject(if (value == null) this - name else this + (name to value))

    fun parse(json: JsonElement, container: ActivationFileKind = ActivationFileKind.ACTIVATION) =
      refusalsAsResult { ActivationPayload.parse(json.toString().toByteArray(), container) }
  }

  @Test
  fun aSamplePayloadParsesInEveryModeAndKind() {
    for (mode in NetworkMode.entries) for (kind in ActivationFileKind.entries) {
      val p = assertSuccess(parse(sample(kind, mode), kind), "$kind $mode")
      assertEquals(mode, p.networkMode)
      assertEquals(kind, p.kind)
      assertEquals(DeviceClass.DESKTOP, p.deviceClass)
      assertEquals(1, p.smpServers.size)
      assertEquals(kind == ActivationFileKind.ACTIVATION, p.hasUpdateKey)
      p.checkNetworkMode()
      val other = if (kind == ActivationFileKind.ACTIVATION) ActivationFileKind.UPDATE else ActivationFileKind.ACTIVATION
      assertRefused(RefusalReason.KIND_MISMATCH, parse(sample(kind, mode), other))
    }
  }

  @Test
  fun unknownFieldsAreIgnored() {
    val p = assertSuccess(parse(sample().with("valid_until", JsonPrimitive("2030-01-01T00:00:00Z")).with("extra", buildJsonObject { put("a", 1) })))
    assertEquals("TEST-CUSTOMER-0001", p.customerRef)
  }

  @Test
  fun everyRequiredFieldIsRequired() {
    for (name in listOf("payload_version", "kind", "file_id", "issued_at", "customer_ref", "device_class", "network_mode", "servers", "support_address", "update_key", "sequence")) {
      assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample().with(name, null)), name)
      assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample().with(name, JsonNull)), "$name null")
    }
    // update_key is optional in an update, sequence is not
    assertSuccess(parse(sample(ActivationFileKind.UPDATE).with("update_key", JsonNull), ActivationFileKind.UPDATE))
    assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample(ActivationFileKind.UPDATE).with("sequence", null), ActivationFileKind.UPDATE))
  }

  @Test
  fun fieldsAreCheckedStrictly() {
    val bad = mapOf(
      "payload_version" to listOf(JsonPrimitive(2), JsonPrimitive(0), JsonPrimitive("1"), JsonPrimitive(1.0), JsonPrimitive(-1), JsonPrimitive(true)),
      "kind" to listOf(JsonPrimitive("Activation"), JsonPrimitive("upgrade"), JsonPrimitive(1)),
      "file_id" to listOf(JsonPrimitive("0123456789ABCDEF0123456789abcdef"), JsonPrimitive("0123456789abcdef"), JsonPrimitive("0123456789abcdef0123456789abcdeg"), JsonPrimitive(1)),
      "issued_at" to listOf(
        "2026-11-19T18:00:00", "2026-11-19T18:00:00.000Z", "2026-11-19T18:00:00+00:00", "2026-11-19 18:00:00Z", "2026-02-29T00:00:00Z",
        "2026-13-01T00:00:00Z", "2026-04-31T00:00:00Z", "2026-11-19T24:00:00Z", "2026-11-19T23:60:00Z", "2026-11-19T23:59:60Z", "2026-11-19t18:00:00z",
        "٢026-11-19T18:00:00Z",
      ).map { JsonPrimitive(it) },
      "customer_ref" to listOf("", "A".repeat(33), "TEST CUSTOMER", "TEST_CUSTOMER", "kundé", "a@b").map { JsonPrimitive(it) },
      "device_class" to listOf(JsonPrimitive("tablet"), JsonPrimitive("Desktop")),
      "network_mode" to listOf(JsonPrimitive("tor"), JsonPrimitive("TOR_REQUIRED")),
      "update_key" to listOf(JsonPrimitive(UPDATE_KEY_HEX.uppercase()), JsonPrimitive(UPDATE_KEY_HEX.dropLast(2)), JsonPrimitive(UPDATE_KEY_HEX + "00"), JsonPrimitive(1)),
      "sequence" to listOf(JsonPrimitive(-1), JsonPrimitive("0"), JsonPrimitive(0.5), JsonPrimitive("18446744073709551616".toBigInteger())),
      "support_address" to listOf(JsonPrimitive("simplex:/a#abc"), JsonPrimitive(1)),
      "servers" to listOf(
        buildJsonObject { putJsonArray("smp") {}; putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject { putJsonArray("smp") { add(servers(NetworkMode.TOR_REQUIRED).first) }; putJsonArray("xftp") {} },
        buildJsonObject { putJsonArray("smp") { add(servers(NetworkMode.TOR_REQUIRED).first) } },
        buildJsonObject { put("smp", servers(NetworkMode.TOR_REQUIRED).first); putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject { putJsonArray("smp") { add(1) }; putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject { putJsonArray("smp") { add(servers(NetworkMode.TOR_REQUIRED).second) }; putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) } },
        buildJsonObject {
          putJsonArray("smp") { add("smp://FP@expyuzz4wqqyqhjn.onion") }
          putJsonArray("xftp") { add(servers(NetworkMode.TOR_REQUIRED).second) }
        },
        JsonArray(emptyList()),
      ),
    )
    for ((name, values) in bad) for (value in values) {
      assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample().with(name, value)), "$name = $value")
    }
    assertRefused(RefusalReason.BAD_PAYLOAD, parse(sample(ActivationFileKind.UPDATE).with("sequence", JsonPrimitive(0)), ActivationFileKind.UPDATE))
    assertSuccess(parse(sample().with("sequence", JsonPrimitive(5))))
    assertSuccess(parse(sample().with("issued_at", JsonPrimitive("2024-02-29T23:59:59Z"))))
    assertSuccess(parse(sample().with("customer_ref", JsonPrimitive("A".repeat(32)))))
  }

  @Test
  fun onlyAUtf8JsonObjectIsAPayload() {
    for (text in listOf("", "[]", "\"x\"", "null", "{", "{\"a\":1}}", "{'a':1}")) {
      assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { ActivationPayload.parse(text.toByteArray(), ActivationFileKind.ACTIVATION) }, text)
    }
    val invalidUtf8 = sample().toString().toByteArray().let { it.copyOf(it.size + 1).also { b -> b[b.size - 1] = 0xc3.toByte() } }
    assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { ActivationPayload.parse(invalidUtf8, ActivationFileKind.ACTIVATION) })
  }

  @Test
  fun everyModeRuleForServersAndTheSupportAddress() {
    fun check(mode: NetworkMode, smp: String, xftp: String, support: String) = refusalsAsResult {
      val json = sample(mode = mode)
        .with("servers", buildJsonObject { putJsonArray("smp") { add(smp) }; putJsonArray("xftp") { add(xftp) } })
        .with("support_address", JsonPrimitive(support))
      ActivationPayload.parse(json.toString().toByteArray(), ActivationFileKind.ACTIVATION).checkNetworkMode()
    }
    val onion = servers(NetworkMode.TOR_REQUIRED)
    val both = servers(NetworkMode.TOR_OPTIONAL)
    val clear = servers(NetworkMode.DIRECT)
    val sets = mapOf("onion" to onion, "both" to both, "clear" to clear)
    val allowed = mapOf(
      NetworkMode.TOR_REQUIRED to setOf("onion", "both"),
      NetworkMode.TOR_OPTIONAL to setOf("both"),
      NetworkMode.DIRECT to setOf("both", "clear"),
    )
    for (mode in NetworkMode.entries) for ((smpName, smpSet) in sets) for ((xftpName, xftpSet) in sets) for ((supName, supSet) in sets) {
      val ok = listOf(smpName, xftpName, supName).all { it in allowed.getValue(mode) }
      val result = check(mode, smpSet.first, xftpSet.second, supSet.third)
      val case = "$mode smp $smpName xftp $xftpName support $supName"
      if (ok) assertSuccess(result, case) else assertRefused(RefusalReason.NETWORK_MODE_RULE, result, case)
    }
    // the rule is checked for every address, not for the list as a whole
    val mixed = refusalsAsResult {
      val json = sample(mode = NetworkMode.TOR_REQUIRED).with("servers", buildJsonObject {
        putJsonArray("smp") { add(onion.first); add(clear.first) }
        putJsonArray("xftp") { add(onion.second) }
      })
      ActivationPayload.parse(json.toString().toByteArray(), ActivationFileKind.ACTIVATION).checkNetworkMode()
    }
    assertRefused(RefusalReason.NETWORK_MODE_RULE, mixed)
    assertContains((mixed as ActivationResult.Refused).detail, "servers.smp[1]")
  }

  @Test
  fun thePayloadShowsNoSecret() {
    val p = assertSuccess(parse(sample()))
    val text = p.toString()
    for (secret in listOf("TEST-ONLY-PASSWORD", UPDATE_KEY_HEX, ONION_SMP, ONION_SUPPORT, "TESTONLYQUEUE")) assertNotContains(text, secret)
    assertContentEquals(hex(UPDATE_KEY_HEX), p.updateKey())
    p.wipe()
    assertContentEquals(ByteArray(32), p.updateKey())
  }
}
