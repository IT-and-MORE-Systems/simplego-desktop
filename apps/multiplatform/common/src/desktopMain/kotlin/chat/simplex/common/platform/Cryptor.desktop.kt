package chat.simplex.common.platform

import chat.simplex.common.simplego.desktop.DataKey
import chat.simplex.common.simplego.desktop.DataKeyCrypto

/**
 * SimpleGo (Briefing Desktop 17): the desktop's keystore for the passphrases upstream keeps in the
 * settings file (`DatabaseUtils.KeyStoreItem`). A value is sealed under the data key K
 * ([DataKey], AES-256-GCM, the alias as its purpose), so settings.properties holds only ciphertext;
 * the "initialization vector" upstream stores beside it is a fixed marker, the nonce is part of the
 * sealed value.
 *
 * Before the first unlock there is no K: nothing can be read, and writing fails instead of storing a
 * plain value. Upstream's no-op cryptor stored the plain value in both fields; such a value is still
 * read, once, so that the start of this build can move it under K (DataKeyStart).
 */
actual val cryptor: CryptorInterface = object : CryptorInterface {
  override fun decryptData(data: ByteArray, iv: ByteArray, alias: String): String? {
    if (DataKeyCrypto.isSealed(data)) {
      val plain = DataKey.open(purpose(alias), data) ?: return null
      try {
        return String(plain, Charsets.UTF_8)
      } finally {
        plain.fill(0)
      }
    }
    return if (isLegacyPlain(data, iv)) String(data, Charsets.UTF_8) else null
  }

  override fun encryptText(text: String, alias: String): Pair<ByteArray, ByteArray> {
    val plain = text.toByteArray(Charsets.UTF_8)
    try {
      return DataKey.seal(purpose(alias), plain) to SEALED_MARKER.copyOf()
    } finally {
      plain.fill(0)
    }
  }

  override fun deleteKey(alias: String) {}

  override fun keyStorage(alias: String): String? = null
}

private val SEALED_MARKER = "SGK1".toByteArray(Charsets.US_ASCII)

private fun purpose(alias: String) = "settings/$alias"

/** A value of upstream's no-op cryptor: the plain text in both fields. */
internal fun isLegacyPlain(data: ByteArray, iv: ByteArray): Boolean = data.isNotEmpty() && data.contentEquals(iv)
