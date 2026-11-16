package chat.simplex.app.unlock

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Argon2id on the JVM for the unit tests; the app uses [NativeArgon2id], which needs the
 * Android native library. Bouncy Castle and the reference C implementation give the same hash
 * (checked for the old record in [UnlockCodeTest.verifiesARecordOfTheBouncyCastleBuild]).
 */
object BcArgon2id : Argon2idFunction {
  override fun hash(password: ByteArray, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int, length: Int): ByteArray {
    val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
      .withVersion(Argon2Parameters.ARGON2_VERSION_13)
      .withMemoryAsKB(memoryKiB)
      .withIterations(iterations)
      .withParallelism(parallelism)
      .withSalt(salt)
      .build()
    val generator = Argon2BytesGenerator()
    generator.init(params)
    val out = ByteArray(length)
    generator.generateBytes(password, out)
    return out
  }
}
