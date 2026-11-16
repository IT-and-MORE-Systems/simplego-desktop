package chat.simplex.app.unlock

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import chat.simplex.common.platform.Log
import chat.simplex.app.TAG
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM under a non-exportable key in the Android Keystore, in StrongBox if the device
 * has it, otherwise in the TEE. Without the device the record cannot be decrypted, so the
 * Argon2id hash cannot be attacked offline.
 * Format: version (1 byte), IV length (1 byte), IV, ciphertext with tag.
 * Each record has its own key [alias]; the additional data binds the record to it.
 */
class KeystoreRecordCipher(private val context: Context, private val alias: String = UNLOCK_CODE_ALIAS) : RecordCipher {
  private val aad = "${alias}_v1".toByteArray(Charsets.US_ASCII)

  override fun encrypt(plaintext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key())
    cipher.updateAAD(aad)
    val iv = cipher.iv
    val ct = cipher.doFinal(plaintext)
    return byteArrayOf(VERSION, iv.size.toByte()) + iv + ct
  }

  override fun decrypt(ciphertext: ByteArray): ByteArray {
    require(ciphertext.size > 2 && ciphertext[0] == VERSION) { "unknown record format" }
    val ivLen = ciphertext[1].toInt()
    require(ivLen in 12..16 && ciphertext.size > 2 + ivLen) { "bad record" }
    val iv = ciphertext.copyOfRange(2, 2 + ivLen)
    val key = existingKey() ?: throw IllegalStateException("no key")
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
    cipher.updateAAD(aad)
    return cipher.doFinal(ciphertext, 2 + ivLen, ciphertext.size - 2 - ivLen)
  }

  private fun existingKey(): SecretKey? {
    val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    return ks.getKey(alias, null) as? SecretKey
  }

  private fun key(): SecretKey = existingKey() ?: generateKey()

  /** Deletes the key; records encrypted with it can no longer be decrypted. */
  fun deleteKey() {
    val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    if (ks.containsAlias(alias)) ks.deleteEntry(alias)
  }

  private fun generateKey(): SecretKey {
    val strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    if (strongBox) {
      try {
        return generateKey(true)
      } catch (e: StrongBoxUnavailableException) {
        Log.w(TAG, "StrongBox unavailable, using the TEE for the unlock code key")
      }
    }
    return generateKey(false)
  }

  private fun generateKey(strongBox: Boolean): SecretKey {
    val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
      .setKeySize(256)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setRandomizedEncryptionRequired(true)
      .apply { if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true) }
      .build()
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
    generator.init(spec)
    return generator.generateKey()
  }

  companion object {
    private const val KEYSTORE = "AndroidKeyStore"
    const val UNLOCK_CODE_ALIAS = "unlock_code_record"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val VERSION: Byte = 1
  }
}
