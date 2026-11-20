package chat.simplex.common.simplego.activation

/**
 * A public Ed25519 key the app trusts for activation and update files (section 9). The core has no
 * built-in key: every app passes its own list, and a file whose key_id is not in it is refused.
 */
class TrustedActivationKey(publicKey: ByteArray, val name: String) {
  private val key: ByteArray = publicKey.copyOf()

  init {
    require(key.size == 32) { "an Ed25519 public key has 32 bytes" }
  }

  val publicKey: ByteArray get() = key.copyOf()

  /** The first 16 bytes of SHA-256 over the raw public key, as in the container header. */
  internal val keyId: ByteArray = sha256(key).copyOf(16)

  val publicKeyHex: String get() = key.toHex()
  val keyIdHex: String get() = keyId.toHex()

  override fun equals(other: Any?): Boolean = other is TrustedActivationKey && other.key.contentEquals(key)
  override fun hashCode(): Int = key.contentHashCode()
  override fun toString(): String = "TrustedActivationKey($name, key_id $keyIdHex)"

  companion object {
    fun fromHex(publicKeyHex: String, name: String): TrustedActivationKey =
      TrustedActivationKey(requireNotNull(lowerHexToBytes(publicKeyHex, 32)) { "64 lowercase hex characters expected" }, name)
  }
}
