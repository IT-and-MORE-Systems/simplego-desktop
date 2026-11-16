package chat.simplex.app.unlock

import java.io.File
import java.io.IOException

/** Encrypts and decrypts the stored record; see [KeystoreRecordCipher]. */
interface RecordCipher {
  fun encrypt(plaintext: ByteArray): ByteArray
  fun decrypt(ciphertext: ByteArray): ByteArray
}

/**
 * Stores the Argon2id record of the unlock code, encrypted with [cipher], in [file].
 * The code itself is never stored.
 */
class UnlockCodeStore(
  private val file: File,
  private val cipher: RecordCipher,
  private val hasher: UnlockCodeHasher = UnlockCodeHasher()
) {
  fun hasCode(): Boolean = file.isFile

  /** Stores the record for [normalized], which must pass [UnlockCode.isValid]. */
  fun setCode(normalized: String) {
    require(UnlockCode.isValid(normalized)) { "invalid unlock code" }
    val record = hasher.hash(normalized).toByteArray(Charsets.US_ASCII)
    val blob = cipher.encrypt(record)
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeBytes(blob)
    if (!tmp.renameTo(file)) {
      tmp.delete()
      throw IOException("cannot store the unlock code record")
    }
  }

  /** True only if a record exists and [normalized] is the code it was made from. */
  fun verify(normalized: String): Boolean {
    if (!UnlockCode.isValid(normalized) || !file.isFile) return false
    val record = try {
      String(cipher.decrypt(file.readBytes()), Charsets.US_ASCII)
    } catch (e: Exception) {
      return false
    }
    return hasher.verify(normalized, record)
  }
}
