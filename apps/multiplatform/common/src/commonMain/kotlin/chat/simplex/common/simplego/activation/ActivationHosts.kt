package chat.simplex.common.simplego.activation

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

// Server and support addresses and their hosts (section 7, amended 2026-11-19 23:10).

enum class HostKind { ONION, CLEARNET }

internal object Base32 {
  private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"

  /** RFC 4648 base32 without padding, lowercase, as in onion names; null for any other character. */
  fun decode(s: String): ByteArray? {
    val out = java.io.ByteArrayOutputStream(s.length * 5 / 8)
    var acc = 0
    var bits = 0
    for (c in s) {
      val v = ALPHABET.indexOf(c)
      if (v < 0) return null
      acc = (acc shl 5) or v
      bits += 5
      if (bits >= 8) {
        bits -= 8
        out.write((acc shr bits) and 0xff)
      }
      acc = acc and ((1 shl bits) - 1)
    }
    return out.toByteArray()
  }
}

internal object OnionV3 {
  private val CHECKSUM_PREFIX = ".onion checksum".toByteArray(Charsets.US_ASCII)
  private const val VERSION: Byte = 3

  fun checksum(publicKey: ByteArray, version: Byte): ByteArray = sha3_256(CHECKSUM_PREFIX, publicKey, byteArrayOf(version)).copyOf(2)

  /**
   * 56 base32 characters plus `.onion`, decoding to a 32-byte public key, the 2-byte checksum (the
   * first bytes of SHA3-256 over ".onion checksum", the key and the version) and the version 0x03.
   * Case-insensitive, like DNS.
   */
  fun isValid(host: String): Boolean {
    val label = host.lowercase().removeSuffix(".onion")
    if (label.length != 56 || !host.lowercase().endsWith(".onion")) return false
    val raw = Base32.decode(label) ?: return false
    if (raw.size != 35 || raw[34] != VERSION) return false
    return raw.copyOfRange(32, 34).contentEquals(checksum(raw.copyOfRange(0, 32), VERSION))
  }
}

internal object Hosts {
  /** A host ending in `.onion` that is not a valid v3 name is refused; it never counts as clearnet. */
  fun classify(host: String): HostKind {
    if (host.isEmpty()) throw badPayload("empty host")
    if (!host.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-' }) {
      throw badPayload("host ${mask(host)} has an invalid character")
    }
    return if (host.lowercase().endsWith(".onion")) {
      if (OnionV3.isValid(host)) HostKind.ONION else throw badPayload("${mask(host)} is not a valid v3 onion name")
    } else {
      HostKind.CLEARNET
    }
  }

  /** `abcd...wxyz.onion` for onion hosts, `abcd...wxyz` for others. */
  fun mask(host: String): String {
    val onion = host.endsWith(".onion")
    val label = if (onion) host.removeSuffix(".onion") else host
    val suffix = if (onion) ".onion" else ""
    return if (label.length <= 8) "*".repeat(maxOf(label.length, 1)) + suffix
    else label.take(4) + "..." + label.takeLast(4) + suffix
  }
}

/**
 * An `smp://` or `xftp://` server address: fingerprint, optional password, one or more hosts
 * separated by commas, optional port. [toString] masks the hosts and never shows the password.
 */
class ServerAddress internal constructor(
  val scheme: String,
  val fingerprint: String,
  private val password: String?,
  val hosts: List<String>,
  val port: Int?,
) {
  val hasPassword: Boolean get() = password != null
  val hostKinds: List<HostKind> get() = hosts.map { Hosts.classify(it) }

  override fun toString(): String =
    "$scheme://${Hosts.mask(fingerprint)}${if (password != null) ":<hidden>" else ""}@" +
      hosts.joinToString(",") { Hosts.mask(it) } + (port?.let { ":$it" } ?: "")

  companion object {
    /** `scheme://fingerprint[:password]@host[,host...][:port]` */
    internal fun parse(address: String, scheme: String): ServerAddress {
      val prefix = "$scheme://"
      if (!address.startsWith(prefix)) throw badPayload("a $scheme server address must start with $prefix")
      val rest = address.substring(prefix.length)
      val at = rest.lastIndexOf('@')
      if (at < 0) throw badPayload("$scheme address without @")
      val credentials = rest.substring(0, at)
      val hostPart = rest.substring(at + 1)
      val colon = credentials.indexOf(':')
      val fingerprint = if (colon < 0) credentials else credentials.substring(0, colon)
      val password = if (colon < 0) null else credentials.substring(colon + 1)
      if (fingerprint.isEmpty() || !fingerprint.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-_=" }) {
        throw badPayload("$scheme address: invalid fingerprint")
      }
      if (password != null && (password.isEmpty() || password.any { it == '@' || it == '/' || it == ' ' })) {
        throw badPayload("$scheme address: invalid password")
      }
      val portColon = hostPart.lastIndexOf(':')
      val hostList = if (portColon < 0) hostPart else hostPart.substring(0, portColon)
      val port = if (portColon < 0) null else {
        val p = hostPart.substring(portColon + 1)
        p.takeIf { it.isNotEmpty() && it.length <= 5 && it.all { c -> c in '0'..'9' } }?.toInt()?.takeIf { it in 1..65535 }
          ?: throw badPayload("$scheme address: invalid port")
      }
      val hosts = hostList.split(',')
      for (h in hosts) {
        try {
          Hosts.classify(h)
        } catch (e: ActivationRefusal) {
          throw badPayload("$scheme address: ${e.message}")
        }
      }
      return ServerAddress(scheme, fingerprint, password, hosts, port)
    }
  }
}

/**
 * The SMP queues of the support contact address in one of the long forms
 * `simplex:/contact#/?v=...&smp=...` or `https://<host>/contact#/?v=...&smp=...`. The hosts come only
 * from the decoded `smp` parameter; the host in front of `/contact` is link notation. Short links are
 * refused in version 1.
 */
class SupportAddress internal constructor(val queues: List<ServerAddress>) {
  override fun toString(): String = "SupportAddress(${queues.joinToString()})"

  companion object {
    private const val SHORT_LINK = "support address: short links (/a#, /c#) are not accepted in version 1; use the long contact address"

    internal fun parse(address: String): SupportAddress {
      val query = when {
        address.startsWith("simplex:/contact#/?") -> address.removePrefix("simplex:/contact#/?")
        address.startsWith("https://") -> {
          val rest = address.removePrefix("https://")
          val slash = rest.indexOf('/')
          if (slash < 0) throw badPayload("support address: no path")
          val host = rest.substring(0, slash)
          val path = rest.substring(slash + 1)
          if (path.startsWith("a#") || path.startsWith("c#")) throw badPayload(SHORT_LINK)
          if (!path.startsWith("contact#/?")) throw badPayload("support address: expected https://<host>/contact#/?...")
          val validHost = try {
            Hosts.classify(host); true
          } catch (e: ActivationRefusal) {
            false
          }
          if (!validHost) throw badPayload("support address: invalid link host")
          path.removePrefix("contact#/?")
        }
        address.startsWith("simplex:/a#") || address.startsWith("simplex:/c#") -> throw badPayload(SHORT_LINK)
        else -> throw badPayload("support address: expected simplex:/contact#/?... or https://<host>/contact#/?...")
      }
      val queues = ArrayList<ServerAddress>()
      for (pair in query.split('&')) {
        if (!pair.startsWith("smp=")) continue
        // Several queues are separated by an unencoded comma; the commas between the hosts of one
        // queue are percent-encoded.
        for (q in pair.removePrefix("smp=").split(',')) {
          val uri = percentDecode(q)
          if (!uri.startsWith("smp://")) throw badPayload("support address: the smp parameter is not an smp:// queue address")
          val server = uri.removePrefix("smp://").takeWhile { it != '/' && it != '#' && it != '?' }
          queues += try {
            ServerAddress.parse("smp://$server", "smp")
          } catch (e: ActivationRefusal) {
            throw badPayload("support address queue: ${e.message}")
          }
        }
      }
      if (queues.isEmpty()) throw badPayload("support address: no smp parameter")
      return SupportAddress(queues)
    }

    private fun percentDecode(s: String): String {
      val out = java.io.ByteArrayOutputStream(s.length)
      var i = 0
      while (i < s.length) {
        val c = s[i]
        if (c == '%') {
          val v = s.substring(i + 1, minOf(i + 3, s.length))
            .takeIf { it.length == 2 && it.all { h -> h in '0'..'9' || h in 'a'..'f' || h in 'A'..'F' } }?.toInt(16)
            ?: throw badPayload("support address: invalid percent encoding")
          out.write(v)
          i += 3
        } else {
          out.write(c.toString().toByteArray(Charsets.UTF_8))
          i++
        }
      }
      return strictUtf8(out.toByteArray()) ?: throw badPayload("support address: percent encoding is not UTF-8")
    }
  }
}

/** UTF-8 that refuses malformed input instead of replacing it. */
internal fun strictUtf8(bytes: ByteArray): String? = try {
  Charsets.UTF_8.newDecoder()
    .onMalformedInput(CodingErrorAction.REPORT)
    .onUnmappableCharacter(CodingErrorAction.REPORT)
    .decode(ByteBuffer.wrap(bytes))
    .toString()
} catch (e: CharacterCodingException) {
  null
}

internal fun badPayload(detail: String) = ActivationRefusal(RefusalReason.BAD_PAYLOAD, detail)
