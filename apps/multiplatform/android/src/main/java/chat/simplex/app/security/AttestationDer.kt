package chat.simplex.app.security

/** Any problem in the attestation data: the device check is then "not checkable", never passed. */
class AttestationFormatException(message: String) : Exception(message)

private fun bad(message: String): Nothing = throw AttestationFormatException(message)

/** One DER element: its tag and the bounds of its value in [data]. */
class Der(val data: ByteArray, val tagClass: Int, val constructed: Boolean, val tag: Int, val start: Int, val end: Int) {
  val length: Int get() = end - start

  fun bytes(): ByteArray = data.copyOfRange(start, end)

  fun reader(): DerReader = DerReader(data, start, end)

  fun isUniversal(number: Int, constructed: Boolean = false): Boolean =
    tagClass == UNIVERSAL && tag == number && this.constructed == constructed

  companion object {
    const val UNIVERSAL = 0
    const val CONTEXT = 2

    const val BOOLEAN = 1
    const val INTEGER = 2
    const val OCTET_STRING = 4
    const val ENUMERATED = 10
    const val SEQUENCE = 16
  }
}

/**
 * A strict reader of DER for the attestation extension, which is untrusted input: definite
 * minimal lengths only, every length within its parent, tag numbers in the high tag number form
 * (the KeyDescription uses [704]) minimal and bounded. Every violation throws
 * [AttestationFormatException].
 */
class DerReader(private val data: ByteArray, private var pos: Int, private val end: Int) {
  init {
    if (pos < 0 || end > data.size || pos > end) bad("bounds")
  }

  constructor(data: ByteArray) : this(data, 0, data.size)

  val isEmpty: Boolean get() = pos >= end

  fun read(): Der {
    val first = byte()
    val tagClass = first ushr 6
    val constructed = first and 0x20 != 0
    var tag = first and 0x1F
    if (tag == 0x1F) {
      tag = 0
      var count = 0
      while (true) {
        val b = byte()
        if (count == 0 && b == 0x80) bad("tag not minimal")
        tag = (tag shl 7) or (b and 0x7F)
        if (++count > 3) bad("tag too long")
        if (b and 0x80 == 0) break
      }
      if (tag < 0x1F) bad("tag not minimal")
    }
    val lengthByte = byte()
    val length = when {
      lengthByte < 0x80 -> lengthByte
      lengthByte == 0x80 -> bad("indefinite length")
      else -> {
        val count = lengthByte and 0x7F
        if (count > 3) bad("length too long")
        var len = 0
        for (i in 0 until count) {
          val b = byte()
          if (i == 0 && b == 0) bad("length not minimal")
          len = (len shl 8) or b
        }
        if (len < 0x80) bad("length not minimal")
        len
      }
    }
    if (length > end - pos) bad("length beyond the data")
    val start = pos
    pos += length
    return Der(data, tagClass, constructed, tag, start, start + length)
  }

  /** The next element, which must be the universal [number] (primitive unless [constructed]). */
  fun expect(number: Int, constructed: Boolean = false): Der {
    val e = read()
    if (!e.isUniversal(number, constructed)) bad("unexpected tag ${e.tagClass}/${e.tag}, expected $number")
    return e
  }

  fun finish() {
    if (!isEmpty) bad("trailing data")
  }

  private fun byte(): Int {
    if (pos >= end) bad("truncated")
    return data[pos++].toInt() and 0xFF
  }
}

/** A small non-negative INTEGER or ENUMERATED (versions, levels, states). */
fun Der.smallInt(): Int {
  if (length < 1 || length > 4) bad("integer size")
  val b = bytes()
  if (b[0].toInt() and 0x80 != 0) bad("negative integer")
  if (b.size > 1 && b[0].toInt() == 0 && b[1].toInt() and 0x80 == 0) bad("integer not minimal")
  var v = 0L
  for (x in b) v = (v shl 8) or (x.toLong() and 0xFF)
  if (v > Int.MAX_VALUE) bad("integer too large")
  return v.toInt()
}

fun Der.boolean(): Boolean {
  if (length != 1) bad("boolean size")
  return when (data[start].toInt() and 0xFF) {
    0x00 -> false
    0xFF -> true
    else -> bad("boolean not DER")
  }
}

enum class SecurityLevel { SOFTWARE, TRUSTED_ENVIRONMENT, STRONG_BOX }

enum class VerifiedBootState { VERIFIED, SELF_SIGNED, UNVERIFIED, FAILED }

class RootOfTrust(
  val verifiedBootKey: ByteArray,
  val deviceLocked: Boolean,
  val verifiedBootState: VerifiedBootState,
)

/**
 * The fields of the KeyDescription (extension 1.3.6.1.4.1.11129.2.1.17) the device check uses.
 * [rootOfTrust] is the one of the hardware enforced list; the software list is not trusted.
 */
class KeyDescription(
  val attestationVersion: Int,
  val attestationSecurityLevel: SecurityLevel,
  val keyMintSecurityLevel: SecurityLevel,
  val challenge: ByteArray,
  val rootOfTrust: RootOfTrust?,
) {
  companion object {
    const val OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val TAG_ROOT_OF_TRUST = 704

    /** Parses the DER value of the extension (the content of its OCTET STRING). */
    fun parse(der: ByteArray): KeyDescription {
      val outer = DerReader(der)
      val seq = outer.expect(Der.SEQUENCE, constructed = true)
      outer.finish()
      val r = seq.reader()
      val attestationVersion = r.expect(Der.INTEGER).smallInt()
      val attestationLevel = securityLevel(r.expect(Der.ENUMERATED).smallInt())
      r.expect(Der.INTEGER).smallInt()
      val keyMintLevel = securityLevel(r.expect(Der.ENUMERATED).smallInt())
      val challenge = r.expect(Der.OCTET_STRING).bytes()
      r.expect(Der.OCTET_STRING)
      authorizationList(r.expect(Der.SEQUENCE, constructed = true))
      val hardware = authorizationList(r.expect(Der.SEQUENCE, constructed = true))
      // Later schema versions may append fields; they are not used here
      return KeyDescription(attestationVersion, attestationLevel, keyMintLevel, challenge, hardware)
    }

    private fun securityLevel(v: Int): SecurityLevel = SecurityLevel.entries.getOrNull(v) ?: bad("security level $v")

    /** Reads every field of an AuthorizationList and returns its root of trust, if present. */
    private fun authorizationList(list: Der): RootOfTrust? {
      val r = list.reader()
      val seen = HashSet<Int>()
      var rootOfTrust: RootOfTrust? = null
      while (!r.isEmpty) {
        val field = r.read()
        if (field.tagClass != Der.CONTEXT || !field.constructed) bad("authorization list field")
        if (!seen.add(field.tag)) bad("authorization list field [${field.tag}] repeated")
        val inner = field.reader()
        if (field.tag == TAG_ROOT_OF_TRUST) {
          rootOfTrust = rootOfTrust(inner.expect(Der.SEQUENCE, constructed = true))
        } else {
          // Other fields are read as one element and not interpreted
          inner.read()
        }
        inner.finish()
      }
      return rootOfTrust
    }

    private fun rootOfTrust(seq: Der): RootOfTrust {
      val r = seq.reader()
      val key = r.expect(Der.OCTET_STRING).bytes()
      val locked = r.expect(Der.BOOLEAN).boolean()
      val stateValue = r.expect(Der.ENUMERATED).smallInt()
      val state = VerifiedBootState.entries.getOrNull(stateValue) ?: bad("verified boot state $stateValue")
      // The verified boot hash (attestation version 3 and later)
      if (!r.isEmpty) r.expect(Der.OCTET_STRING)
      r.finish()
      return RootOfTrust(key, locked, state)
    }
  }
}
