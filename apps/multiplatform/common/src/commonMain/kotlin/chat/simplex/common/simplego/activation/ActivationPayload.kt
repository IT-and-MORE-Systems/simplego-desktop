package chat.simplex.common.simplego.activation

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

enum class DeviceClass(val json: String) {
  PHONE("phone"),
  DESKTOP("desktop");

  companion object {
    fun fromJson(s: String): DeviceClass? = entries.firstOrNull { it.json == s }
  }
}

/** Board request 40. [strictness]: `tor_required` 2, `tor_optional` 1, `direct` 0. */
enum class NetworkMode(val json: String, private val strictness: Int) {
  TOR_REQUIRED("tor_required", 2),
  TOR_OPTIONAL("tor_optional", 1),
  DIRECT("direct", 0);

  fun isLessStrictThan(other: NetworkMode): Boolean = strictness < other.strictness

  /** The host rule of this mode for one address (server or support queue). */
  internal fun check(kinds: List<HostKind>): String? {
    val onion = HostKind.ONION in kinds
    val clearnet = HostKind.CLEARNET in kinds
    return when (this) {
      TOR_REQUIRED -> if (onion) null else "tor_required needs an onion host in every address"
      TOR_OPTIONAL -> if (onion && clearnet) null else "tor_optional needs an onion host and a clearnet host in every address"
      DIRECT -> if (clearnet) null else "direct needs a clearnet host in every address"
    }
  }

  companion object {
    fun fromJson(s: String): NetworkMode? = entries.firstOrNull { it.json == s }
  }
}

/**
 * A decrypted and checked payload (section 7). It holds server passwords, the support address and
 * the update key, so [toString] shows none of them; [wipe] clears the update key bytes. The strings
 * cannot be cleared on the JVM.
 */
class ActivationPayload internal constructor(
  val payloadVersion: Int,
  val kind: ActivationFileKind,
  val fileId: String,
  val issuedAt: String,
  val customerRef: String,
  val deviceClass: DeviceClass,
  val networkMode: NetworkMode,
  val smpServers: List<String>,
  val xftpServers: List<String>,
  val supportAddress: String,
  private val updateKeyBytes: ByteArray?,
  val sequence: Long,
) {
  /** A copy of the 32-byte update key, or null for an update without a new key. The caller wipes it. */
  fun updateKey(): ByteArray? = updateKeyBytes?.copyOf()

  val hasUpdateKey: Boolean get() = updateKeyBytes != null

  fun wipe() {
    updateKeyBytes?.fill(0)
  }

  override fun toString(): String =
    "ActivationPayload(${kind.json}, file_id $fileId, issued_at $issuedAt, customer_ref $customerRef, ${deviceClass.json}, " +
      "${networkMode.json}, sequence $sequence, ${smpServers.size} smp, ${xftpServers.size} xftp, " +
      "update_key ${if (updateKeyBytes != null) "<hidden>" else "none"})"

  internal companion object {
    const val PAYLOAD_VERSION = 1
    private val ISSUED_AT = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z""")

    /**
     * Step 5: parses the UTF-8 JSON object and checks every required field strictly. Unknown fields
     * are ignored. The kind must match the container's kind.
     */
    fun parse(plaintext: ByteArray, container: ActivationFileKind): ActivationPayload {
      val text = strictUtf8(plaintext) ?: throw badPayload("the payload is not UTF-8")
      val obj = try {
        Json.parseToJsonElement(text) as? JsonObject
      } catch (e: SerializationException) {
        null
      } catch (e: IllegalArgumentException) {
        null
      } ?: throw badPayload("the payload is not a JSON object")

      val payloadVersion = obj.number("payload_version")
      val kind = ActivationFileKind.fromJson(obj.string("kind")) ?: throw badPayload("kind must be activation or update")
      val fileId = obj.string("file_id")
      val issuedAt = obj.string("issued_at")
      val customerRef = obj.string("customer_ref")
      val deviceClass = DeviceClass.fromJson(obj.string("device_class")) ?: throw badPayload("device_class must be phone or desktop")
      val networkMode = NetworkMode.fromJson(obj.string("network_mode"))
        ?: throw badPayload("network_mode must be tor_required, tor_optional or direct")
      val servers = obj["servers"] as? JsonObject ?: throw badPayload("servers must be an object")
      val smp = servers.stringList("smp", "servers.smp")
      val xftp = servers.stringList("xftp", "servers.xftp")
      val supportAddress = obj.string("support_address")
      val updateKeyHex = obj["update_key"].let { if (it == null || it is JsonNull) null else obj.string("update_key") }
      val sequence = obj.number("sequence")

      if (payloadVersion != PAYLOAD_VERSION.toLong()) throw badPayload("payload_version must be 1")
      if (kind != container) throw ActivationRefusal(RefusalReason.KIND_MISMATCH, "the payload kind does not match the container")
      if (lowerHexToBytes(fileId, 16) == null) throw badPayload("file_id must be 32 lowercase hex characters")
      if (!isRfc3339UtcSeconds(issuedAt)) throw badPayload("issued_at must be UTC, RFC 3339, seconds, Z")
      if (customerRef.isEmpty() || customerRef.length > 32 || !customerRef.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' }) {
        throw badPayload("customer_ref: only A-Z a-z 0-9 -, 1 to 32 characters")
      }
      if (updateKeyHex == null && kind == ActivationFileKind.ACTIVATION) throw badPayload("update_key is required in an activation file")
      val updateKey = updateKeyHex?.let { lowerHexToBytes(it, 32) ?: throw badPayload("update_key must be 64 lowercase hex characters") }
      if (kind == ActivationFileKind.UPDATE && sequence < 1) throw badPayload("sequence starts at 1 in an update file")
      if (smp.isEmpty() || xftp.isEmpty()) throw badPayload("servers.smp and servers.xftp need at least one address each")
      smp.forEach { ServerAddress.parse(it, "smp") }
      xftp.forEach { ServerAddress.parse(it, "xftp") }
      SupportAddress.parse(supportAddress)

      return ActivationPayload(
        payloadVersion.toInt(), kind, fileId, issuedAt, customerRef, deviceClass, networkMode, smp, xftp, supportAddress, updateKey, sequence
      )
    }

    private fun JsonObject.string(name: String): String {
      val p = this[name] as? JsonPrimitive
      if (p == null || !p.isString) throw badPayload("$name is missing or not a string")
      return p.content
    }

    /** A non-negative JSON integer: no string, no fraction, no exponent, no sign. */
    private fun JsonObject.number(name: String): Long {
      val p = this[name] as? JsonPrimitive
      if (p == null || p.isString || p is JsonNull || p.content.isEmpty() || !p.content.all { it in '0'..'9' }) {
        throw badPayload("$name is missing or not a non-negative integer")
      }
      return p.content.toLongOrNull() ?: throw badPayload("$name is out of range")
    }

    private fun JsonObject.stringList(name: String, label: String): List<String> {
      val a = this[name] as? JsonArray ?: throw badPayload("$label must be a list of addresses")
      return a.map { e ->
        val p = e as? JsonPrimitive
        if (p == null || !p.isString) throw badPayload("$label must be a list of addresses")
        p.content
      }
    }

    /** `YYYY-MM-DDTHH:MM:SSZ` with a real calendar date. */
    fun isRfc3339UtcSeconds(s: String): Boolean {
      if (!ISSUED_AT.matches(s)) return false
      val y = s.substring(0, 4).toInt()
      val mo = s.substring(5, 7).toInt()
      val d = s.substring(8, 10).toInt()
      val leap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
      val days = when (mo) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (leap) 29 else 28
        else -> return false
      }
      return d in 1..days && s.substring(11, 13).toInt() < 24 && s.substring(14, 16).toInt() < 60 && s.substring(17, 19).toInt() < 60
    }
  }

  /**
   * Step 6, after the device class: every server address and every queue of the support address
   * must have the hosts the network mode needs.
   */
  internal fun checkNetworkMode() {
    val addresses = smpServers.mapIndexed { i, a -> "servers.smp[$i]" to ServerAddress.parse(a, "smp") } +
      xftpServers.mapIndexed { i, a -> "servers.xftp[$i]" to ServerAddress.parse(a, "xftp") } +
      SupportAddress.parse(supportAddress).queues.mapIndexed { i, q -> "support_address queue $i" to q }
    for ((name, address) in addresses) {
      val broken = networkMode.check(address.hostKinds)
      if (broken != null) throw ActivationRefusal(RefusalReason.NETWORK_MODE_RULE, "network mode rule broken: $name: $broken")
    }
  }
}
