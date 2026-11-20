package chat.simplex.common.simplego.activation

import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.*

class ActivationCryptoTest {
  @Test
  fun sha3KnownAnswers() {
    assertEquals("a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a", sha3_256(ByteArray(0)).toHex())
    assertEquals("3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532", sha3_256("abc".toByteArray()).toHex())
    assertEquals(sha3_256("abc".toByteArray()).toHex(), sha3_256("a".toByteArray(), "bc".toByteArray()).toHex())
  }

  @Test
  fun ed25519Rfc8032TestVectors() {
    // RFC 8032, section 7.1, TEST 1 and TEST 2
    val pub1 = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
    val sig1 = hex("e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b")
    assertTrue(ed25519Verify(pub1, ByteArray(0), sig1))
    val pub2 = hex("3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c")
    val sig2 = hex("92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00")
    assertTrue(ed25519Verify(pub2, hex("72"), sig2))
    assertFalse(ed25519Verify(pub2, hex("73"), sig2))
    assertFalse(ed25519Verify(pub1, hex("72"), sig2))
    assertFalse(ed25519Verify(pub1, ByteArray(0), sig1.copyOf(63)))
    assertFalse(ed25519Verify(ByteArray(31), ByteArray(0), sig1))
    // S + L is the same signature in a non-canonical encoding; RFC 8032 requires refusing it.
    val nonCanonical = sig1.copyOf().also { s ->
      val l = hex("edd3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010")
      var carry = 0
      for (i in 0 until 32) {
        val sum = (s[32 + i].toInt() and 0xff) + (l[i].toInt() and 0xff) + carry
        s[32 + i] = sum.toByte()
        carry = sum shr 8
      }
    }
    assertFalse(ed25519Verify(pub1, ByteArray(0), nonCanonical))
  }

  @Test
  fun aesGcmOpensWhatTheJdkSealedAndRefusesAnyChange() {
    val key = ByteArray(32) { it.toByte() }
    val nonce = ByteArray(12) { 9 }
    val aad = "header".toByteArray()
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    cipher.updateAAD(aad)
    val sealed = cipher.doFinal("plaintext".toByteArray())
    assertEquals("plaintext", String(aesGcmOpen(key, nonce, aad, sealed)!!))
    assertNull(aesGcmOpen(key, nonce, "Header".toByteArray(), sealed))
    assertNull(aesGcmOpen(key, nonce, aad, sealed.copyOf().also { it[0] = (it[0] + 1).toByte() }))
    assertNull(aesGcmOpen(key, nonce, aad, sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }))
    assertNull(aesGcmOpen(key.copyOf().also { it[0] = 1 }, nonce, aad, sealed))
  }

  @Test
  fun argon2idDerivesDeterministically() {
    val salt = ByteArray(16) { 7 }
    val a = BouncyCastleArgon2idKdf.derive("482913x105377".toByteArray(), salt, 65_536, 3, 1, 32)
    val b = BouncyCastleArgon2idKdf.derive("482913x105377".toByteArray(), salt, 65_536, 3, 1, 32)
    val c = BouncyCastleArgon2idKdf.derive("482913x105378".toByteArray(), salt, 65_536, 3, 1, 32)
    assertEquals(32, a.size)
    assertContentEquals(a, b)
    assertFalse(a.contentEquals(c))
  }

  @Test
  fun argon2idTimeOfOneActivationDerivation() {
    BouncyCastleArgon2idKdf.derive("123456+654321".toByteArray(), ByteArray(16), 65_536, 3, 1, 32)
    val runs = 3
    val times = (1..runs).map {
      val start = System.nanoTime()
      BouncyCastleArgon2idKdf.derive("123456+654321".toByteArray(), ByteArray(16) { s -> (s + it).toByte() }, 65_536, 3, 1, 32)
      (System.nanoTime() - start) / 1_000_000
    }
    println("ARGON2ID_TIMING m=65536 KiB t=3 p=1: ${times.joinToString(" ")} ms (after one warm-up run), " +
      "java ${System.getProperty("java.version")}, ${System.getProperty("os.name")} ${System.getProperty("os.arch")}, " +
      "${Runtime.getRuntime().availableProcessors()} cpus")
  }

  @Test
  fun trustedKeyIdIsTheFirst16BytesOfSha256() {
    val key = TrustedActivationKey.fromHex(TEST_PUBLIC_KEY_HEX, "test")
    assertEquals(TEST_KEY_ID_HEX, key.keyIdHex)
    assertEquals(TEST_PUBLIC_KEY_HEX, key.publicKeyHex)
    assertFailsWith<IllegalArgumentException> { TrustedActivationKey(ByteArray(31), "short") }
    assertFailsWith<IllegalArgumentException> { TrustedActivationKey.fromHex(TEST_PUBLIC_KEY_HEX.uppercase(), "upper") }
  }

  @Test
  fun theFixturePublicKeyFileHoldsTheTestKey() {
    val line = String(SxactVectors.resource("keys/sxact-TEST-ONLY-signing-key.pub"), Charsets.US_ASCII).trim()
    val blob = java.util.Base64.getDecoder().decode(line.split(' ')[1])
    assertEquals(TEST_PUBLIC_KEY_HEX, blob.copyOfRange(blob.size - 32, blob.size).toHex())
    assertEquals(TEST_PUBLIC_KEY_HEX, SxactVectors.root["test_key"]!!.let { (it as kotlinx.serialization.json.JsonObject)["public_key_hex"].toString().trim('"') })
  }
}
