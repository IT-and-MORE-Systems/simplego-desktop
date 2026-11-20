package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.*
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

const val TEST_PUBLIC_KEY_HEX = "7e632f9ed88c102d35eb087388cdc7601b9c9f70d24bb81c921fc22d651a51d4"
const val TEST_KEY_ID_HEX = "dbbf11596d8029cbde96c679267d911e"

/** The test vectors of sentinelx-provisioning c78e906 (commonTest/resources/sxact). */
object SxactVectors {
  class Installation(
    val customerRef: String,
    val deviceClass: String,
    val lastSequence: Long,
    val updateKeyHex: String,
    val updateKeyIdHex: String,
  )

  class Vector(
    val name: String,
    val file: String,
    val kind: String,
    val appDeviceClass: String?,
    val code: String?,
    val expected: String,
    val expectedPayload: JsonObject?,
    val installation: Installation?,
    val trustedPublicKeyHex: String,
  ) {
    val bytes: ByteArray get() = resource(file)
    val trustedKeys: List<TrustedActivationKey> get() = listOf(TrustedActivationKey.fromHex(trustedPublicKeyHex, "test"))
    override fun toString(): String = name
  }

  val root: JsonObject by lazy { Json.parseToJsonElement(String(resource("vectors.json"), Charsets.UTF_8)).jsonObject }

  val all: List<Vector> by lazy {
    root.getValue("vectors").jsonArray.map { e ->
      val v = e.jsonObject
      fun str(k: String) = (v[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
      Vector(
        name = str("name")!!,
        file = str("file")!!,
        kind = str("kind")!!,
        appDeviceClass = str("app_device_class"),
        code = str("code"),
        expected = str("expected")!!,
        expectedPayload = v["expected_payload"] as? JsonObject,
        installation = (v["installation"] as? JsonObject)?.let {
          Installation(
            customerRef = it.getValue("customer_ref").jsonPrimitive.content,
            deviceClass = it.getValue("device_class").jsonPrimitive.content,
            lastSequence = it.getValue("last_sequence").jsonPrimitive.long,
            updateKeyHex = it.getValue("update_key_hex").jsonPrimitive.content,
            updateKeyIdHex = it.getValue("update_key_id_hex").jsonPrimitive.content,
          )
        },
        trustedPublicKeyHex = str("trusted_public_key_hex")!!,
      )
    }
  }

  // The desktop tests find the files on the class path. Android unit tests do not put commonTest
  // resources there, so they are read from the module folder, the working directory of both test tasks.
  fun resource(name: String): ByteArray =
    SxactVectors::class.java.getResourceAsStream("/sxact/$name")?.use { it.readBytes() }
      ?: java.io.File("src/commonTest/resources/sxact/$name").takeIf { it.isFile }?.readBytes()
      ?: fail("missing test resource sxact/$name")
}

fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

fun assertRefused(expected: RefusalReason, result: ActivationResult<*>, case: String = "") {
  when (result) {
    is ActivationResult.Refused -> assertEquals(expected, result.reason, "$case: ${result.detail}")
    is ActivationResult.Success -> fail("$case: expected ${expected.code}, but the file was accepted")
  }
}

fun <T> assertSuccess(result: ActivationResult<T>, case: String = ""): T = when (result) {
  is ActivationResult.Success -> result.value
  is ActivationResult.Refused -> fail("$case: refused with ${result.reason.code}: ${result.detail}")
}

/** Builds .sxact files for the own tests with a signing key generated for the test run. */
class TestSigner {
  private val privateKey: Ed25519PrivateKeyParameters
  val publicKey: ByteArray

  init {
    val generator = Ed25519KeyPairGenerator()
    generator.init(Ed25519KeyGenerationParameters(SecureRandom()))
    val pair = generator.generateKeyPair()
    privateKey = pair.private as Ed25519PrivateKeyParameters
    publicKey = (pair.public as Ed25519PublicKeyParameters).encoded
  }

  val trusted: TrustedActivationKey get() = TrustedActivationKey(publicKey, "own test key")

  fun header(
    kdfAlg: Int, memoryKib: Long, iterations: Long, lanes: Int, salt: ByteArray, nonce: ByteArray, ciphertextLength: Int,
    version: Int = 1, aeadAlg: Int = 1, sigAlg: Int = 1, keyId: ByteArray = trusted.keyId,
  ): ByteArray = ByteBuffer.allocate(66)
    .put("SXACT".toByteArray()).put(version.toByte()).put(kdfAlg.toByte())
    .putInt(memoryKib.toInt()).putInt(iterations.toInt()).put(lanes.toByte())
    .put(salt).put(aeadAlg.toByte()).put(nonce).put(sigAlg.toByte()).put(keyId).putInt(ciphertextLength)
    .array()

  fun sign(header: ByteArray, ciphertext: ByteArray): ByteArray {
    val signer = Ed25519Signer()
    signer.init(true, privateKey)
    val message = "SXACT-v1-SIG\u0000".toByteArray() + header + ciphertext
    signer.update(message, 0, message.size)
    return header + ciphertext + signer.generateSignature()
  }

  fun activationFile(plaintext: ByteArray, code: String, salt: ByteArray = ByteArray(16) { 1 }, nonce: ByteArray = ByteArray(12) { 2 }): ByteArray {
    val h = header(1, 65_536, 3, 1, salt, nonce, plaintext.size + 16)
    val c = assertSuccess(ActivationCode.parse(code))
    val key = BouncyCastleArgon2idKdf.derive(c.canonical, salt, 65_536, 3, 1, 32)
    return sign(h, seal(key, nonce, h, plaintext))
  }

  fun updateFile(plaintext: ByteArray, updateKey: ByteArray, nonce: ByteArray = ByteArray(12) { 3 }): ByteArray {
    val h = header(2, 0, 0, 0, updateKeyId(updateKey), nonce, plaintext.size + 16)
    return sign(h, seal(updateKey, nonce, h, plaintext))
  }

  private fun seal(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    cipher.updateAAD(aad)
    return cipher.doFinal(plaintext)
  }
}

fun assertNotContains(haystack: String, needle: String) =
  assertTrue(!haystack.contains(needle), "\"$needle\" must not appear in: $haystack")
