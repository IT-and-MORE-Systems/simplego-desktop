package chat.simplex.common.simplego.activation

import org.bouncycastle.crypto.digests.SHA3Digest
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.MessageDigest
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Argon2id, version 0x13, without secret and associated data. An interface, so that a platform can
 * use a native implementation (argon2kt on Android) without changing the core. An implementation
 * must not keep or log [password].
 */
interface Argon2idKdf {
  fun derive(password: ByteArray, salt: ByteArray, memoryKib: Int, iterations: Int, parallelism: Int, outputLength: Int): ByteArray
}

/** The default [Argon2idKdf], BouncyCastle's pure Java implementation. */
object BouncyCastleArgon2idKdf : Argon2idKdf {
  override fun derive(password: ByteArray, salt: ByteArray, memoryKib: Int, iterations: Int, parallelism: Int, outputLength: Int): ByteArray {
    val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
      .withVersion(Argon2Parameters.ARGON2_VERSION_13)
      .withSalt(salt)
      .withMemoryAsKB(memoryKib)
      .withIterations(iterations)
      .withParallelism(parallelism)
      .build()
    val generator = Argon2BytesGenerator()
    generator.init(params)
    val out = ByteArray(outputLength)
    generator.generateBytes(password, out)
    return out
  }
}

internal fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

internal fun sha3_256(vararg parts: ByteArray): ByteArray {
  val digest = SHA3Digest(256)
  for (p in parts) digest.update(p, 0, p.size)
  return ByteArray(32).also { digest.doFinal(it, 0) }
}

/** Pure Ed25519 (RFC 8032). Any malformed key or signature counts as a failed verification. */
internal fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
  if (publicKey.size != 32 || signature.size != 64) return false
  return try {
    val verifier = Ed25519Signer()
    verifier.init(false, Ed25519PublicKeyParameters(publicKey, 0))
    verifier.update(message, 0, message.size)
    verifier.verifySignature(signature)
  } catch (e: IllegalArgumentException) {
    false
  }
}

/** AES-256-GCM with a 16-byte tag; null when the tag does not verify. */
internal fun aesGcmOpen(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertextWithTag: ByteArray): ByteArray? {
  val cipher = Cipher.getInstance("AES/GCM/NoPadding")
  cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
  cipher.updateAAD(aad)
  return try {
    cipher.doFinal(ciphertextWithTag)
  } catch (e: AEADBadTagException) {
    null
  }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

/** Lowercase hex of exactly [length] bytes, or null. */
internal fun lowerHexToBytes(hex: String, length: Int): ByteArray? {
  if (hex.length != length * 2 || hex.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
  return ByteArray(length) { ((hexValue(hex[it * 2]) shl 4) or hexValue(hex[it * 2 + 1])).toByte() }
}

private fun hexValue(c: Char): Int = if (c <= '9') c - '0' else c - 'a' + 10
