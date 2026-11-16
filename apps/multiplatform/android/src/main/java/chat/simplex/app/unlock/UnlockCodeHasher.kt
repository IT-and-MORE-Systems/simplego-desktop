package chat.simplex.app.unlock

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import java.security.SecureRandom
import java.util.Base64

/** Raw Argon2id (version 0x13) hash. */
fun interface Argon2idFunction {
  fun hash(password: ByteArray, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int, length: Int): ByteArray
}

/**
 * The reference C implementation of Argon2 through argon2kt (JNI). The hash memory is allocated
 * by the native code, not on the Java heap.
 */
object NativeArgon2id : Argon2idFunction {
  private val argon2 by lazy { Argon2Kt() }

  override fun hash(password: ByteArray, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int, length: Int): ByteArray =
    argon2.hash(
      mode = Argon2Mode.ARGON2_ID,
      password = password,
      salt = salt,
      tCostInIterations = iterations,
      mCostInKibibyte = memoryKiB,
      parallelism = parallelism,
      hashLengthInBytes = length,
      version = Argon2Version.V13
    ).rawHashAsByteArray()
}

/**
 * Argon2id hash of the normalized unlock code. The record keeps algorithm, parameters, salt
 * and hash in one string in the PHC format:
 * `$argon2id$v=19$m=<KiB>,t=<iterations>,p=<parallelism>$<salt>$<hash>` (Base64 without padding).
 */
class UnlockCodeHasher(
  private val argon2: Argon2idFunction = NativeArgon2id,
  private val memoryKiB: Int = MEMORY_KIB,
  private val iterations: Int = ITERATIONS,
  private val parallelism: Int = PARALLELISM,
  private val random: SecureRandom = SecureRandom()
) {
  fun hash(code: String): String {
    val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
    val hash = argon2id(argon2, code, salt, memoryKiB, iterations, parallelism, HASH_BYTES)
    return "\$argon2id\$v=19\$m=$memoryKiB,t=$iterations,p=$parallelism\$${b64(salt)}\$${b64(hash)}"
  }

  /** Verifies [code] against [record] with the parameters stored in the record. */
  fun verify(code: String, record: String): Boolean {
    val r = parse(record) ?: return false
    val actual = argon2id(argon2, code, r.salt, r.memoryKiB, r.iterations, r.parallelism, r.hash.size)
    return constantTimeEquals(actual, r.hash)
  }

  private class Record(val memoryKiB: Int, val iterations: Int, val parallelism: Int, val salt: ByteArray, val hash: ByteArray)

  private fun parse(record: String): Record? {
    val parts = record.split('$')
    if (parts.size != 6 || parts[0].isNotEmpty() || parts[1] != "argon2id" || parts[2] != "v=19") return null
    val params = parts[3].split(',').associate {
      val kv = it.split('=')
      if (kv.size != 2) return null
      kv[0] to (kv[1].toIntOrNull() ?: return null)
    }
    val m = params["m"] ?: return null
    val t = params["t"] ?: return null
    val p = params["p"] ?: return null
    if (params.size != 3 || m !in 8..MAX_MEMORY_KIB || t !in 1..MAX_ITERATIONS || p !in 1..MAX_PARALLELISM) return null
    val salt = unb64(parts[4]) ?: return null
    val hash = unb64(parts[5]) ?: return null
    if (salt.size < 8 || hash.size < 16) return null
    return Record(m, t, p, salt, hash)
  }

  companion object {
    const val MEMORY_KIB = 64 * 1024
    const val ITERATIONS = 3
    const val PARALLELISM = 1
    const val SALT_BYTES = 16
    const val HASH_BYTES = 32
    private const val MAX_MEMORY_KIB = 256 * 1024
    private const val MAX_ITERATIONS = 16
    private const val MAX_PARALLELISM = 4

    private fun argon2id(argon2: Argon2idFunction, code: String, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int, length: Int): ByteArray {
      val password = code.toByteArray(Charsets.US_ASCII)
      try {
        return argon2.hash(password, salt, memoryKiB, iterations, parallelism, length)
      } finally {
        password.fill(0)
      }
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
      if (a.size != b.size) return false
      var diff = 0
      for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
      return diff == 0
    }

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().withoutPadding().encodeToString(bytes)

    private fun unb64(s: String): ByteArray? = try {
      Base64.getDecoder().decode(s)
    } catch (e: IllegalArgumentException) {
      null
    }
  }
}
