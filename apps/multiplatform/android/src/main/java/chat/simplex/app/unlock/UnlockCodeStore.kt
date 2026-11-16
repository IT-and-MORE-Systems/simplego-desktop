package chat.simplex.app.unlock

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Encrypts and decrypts the stored record; see [KeystoreRecordCipher]. */
interface RecordCipher {
  fun encrypt(plaintext: ByteArray): ByteArray
  fun decrypt(ciphertext: ByteArray): ByteArray
}

/**
 * Stores the Argon2id record of the unlock code, encrypted with [cipher], in [file].
 * The code itself is never stored. The same store with its own file and key keeps the
 * activation code; [isValid] is the format the store accepts.
 */
class UnlockCodeStore(
  private val file: File,
  private val cipher: RecordCipher,
  private val hasher: UnlockCodeHasher = UnlockCodeHasher(),
  private val isValid: (String) -> Boolean = UnlockCode::isValid
) {
  fun hasCode(): Boolean = file.isFile

  /** Stores the record for [normalized], which must pass [isValid]. */
  fun setCode(normalized: String) {
    require(isValid(normalized)) { "invalid code" }
    val record = hasher.hash(normalized).toByteArray(Charsets.US_ASCII)
    val blob = cipher.encrypt(record)
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeBytes(blob)
    // Atomic, and replaces an existing record (a second activation code) on every platform
    try {
      Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (e: Exception) {
      tmp.delete()
      throw IOException("cannot store the code record")
    }
  }

  /** True only if a record exists and [normalized] is the code it was made from. */
  fun verify(normalized: String): Boolean {
    if (!isValid(normalized) || !file.isFile) return false
    val record = try {
      String(cipher.decrypt(file.readBytes()), Charsets.US_ASCII)
    } catch (e: Exception) {
      return false
    }
    return hasher.verify(normalized, record)
  }

  /** Deletes the record. True if no record is left. */
  fun clear(): Boolean {
    File(file.parentFile, file.name + ".tmp").delete()
    return !file.exists() || file.delete()
  }
}
