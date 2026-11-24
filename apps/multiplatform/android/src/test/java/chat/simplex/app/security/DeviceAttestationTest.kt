package chat.simplex.app.security

import chat.simplex.common.model.DeviceCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.time.Instant
import java.util.Date

/**
 * Fixture chains: public sample chains of Google's android/keyattestation repository (Apache
 * License 2.0, test/resources/attestation/LICENSE-android-keyattestation), as the admin app uses
 * them; they carry no device identifier of ours (see the admin app's SOURCE.md). No chain of our
 * Pixel 6 is used: its Remote Key Provisioning certificate is unique to that phone.
 */
class DeviceAttestationTest {
  private val roots = AttestationRoots.fromPem(
    listOf("google_root_rsa_2022.pem", "google_root_ecdsa_p384_2025.pem").map { File("src/main/res/raw/$it").readBytes() }
  )

  private fun chain(name: String): List<X509Certificate> {
    val text = javaClass.getResource("/attestation/$name")!!.readText()
    val factory = CertificateFactory.getInstance("X.509")
    return Regex("-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----", RegexOption.DOT_MATCHES_ALL).findAll(text)
      .map { factory.generateCertificate(it.value.byteInputStream()) as X509Certificate }.toList()
  }

  // Inside the validity of every certificate of the sample chains
  private val caimanTime = Date.from(Instant.parse("2025-09-26T00:00:00Z"))
  private val frankelTime = Date.from(Instant.parse("2026-11-10T00:00:00Z"))

  private fun assertRejected(block: () -> Unit) {
    try {
      block()
      fail("accepted")
    } catch (e: AttestationFormatException) {
      // expected
    }
  }

  @Test
  fun bundledRootsAreTheExpectedOnes() {
    // The SHA-256 of each certificate as published (AttestationRoots)
    val sha = roots.roots.map { GrapheneOsKeys.hex(java.security.MessageDigest.getInstance("SHA-256").digest(it.encoded)) }
    assertEquals(
      listOf("cedb1cb6dc896ae5ec797348bce9286753c2b38ee71ce0fbe34a9a1248800dfc", "6d9db4ce6c5c0b293166d08986e05774a8776ceb525d9e4329520de12ba4bcc0"),
      sha
    )
  }

  @Test
  fun chainToTheEcdsaRootOf2025() {
    val description = KeyDescription.parse(AttestationChain.verify(chain("frankel_sdk37_TEE_EC_2026.pem"), roots, frankelTime))
    assertEquals(SecurityLevel.TRUSTED_ENVIRONMENT, description.attestationSecurityLevel)
    assertTrue(description.rootOfTrust != null)
  }

  @Test
  fun chainToAnOlderCertificateOfTheRsaRootKey() {
    // Ends in the RSA certificate of 2019, which carries the key of the bundled one of 2022
    val tee = KeyDescription.parse(AttestationChain.verify(chain("caiman_sdk36_TEE_EC_RKP.pem"), roots, caimanTime))
    assertEquals(SecurityLevel.TRUSTED_ENVIRONMENT, tee.attestationSecurityLevel)
    val strongBox = KeyDescription.parse(AttestationChain.verify(chain("caiman_sdk36_SB_EC_RKP.pem"), roots, caimanTime))
    assertEquals(SecurityLevel.STRONG_BOX, strongBox.attestationSecurityLevel)
  }

  @Test
  fun brokenChainsAreRejected() {
    val good = chain("frankel_sdk37_TEE_EC_2026.pem")
    assertRejected { AttestationChain.verify(good.take(1), roots, frankelTime) }
    assertRejected { AttestationChain.verify(emptyList(), roots, frankelTime) }
    // Without the leaf: the KeyDescription is not in the first certificate
    assertRejected { AttestationChain.verify(good.drop(1), roots, frankelTime) }
    // Out of order
    assertRejected { AttestationChain.verify(listOf(good[1], good[0]) + good.drop(2), roots, frankelTime) }
    // Root missing: the last certificate is no pinned root
    assertRejected { AttestationChain.verify(good.dropLast(1), roots, frankelTime) }
    // Not pinned
    assertRejected { AttestationChain.verify(good, AttestationRoots(emptyList()), frankelTime) }
    assertRejected { AttestationChain.verify(good, AttestationRoots(listOf(roots.roots[0])), frankelTime) }
    // Outside the validity of the short-lived certificates
    assertRejected { AttestationChain.verify(good, roots, Date.from(Instant.parse("2026-12-31T00:00:00Z"))) }
    // A leaf from another chain
    val other = chain("caiman_sdk36_TEE_EC_RKP.pem")
    assertRejected { AttestationChain.verify(listOf(other[0]) + good.drop(1), roots, frankelTime) }
  }

  @Test
  fun tamperedLeafIsRejected() {
    val good = chain("frankel_sdk37_TEE_EC_2026.pem")
    val der = good[0].encoded
    // Flip a byte inside the signed part (the TBS certificate starts after the outer header)
    val tampered = der.copyOf().also { it[40] = (it[40].toInt() xor 0x01).toByte() }
    val leaf = try {
      CertificateFactory.getInstance("X.509").generateCertificate(tampered.inputStream()) as X509Certificate
    } catch (e: Exception) {
      return // not even a certificate any more
    }
    assertRejected { AttestationChain.verify(listOf(leaf) + good.drop(1), roots, frankelTime) }
  }

  // DER of untrusted input

  @Test
  fun derViolationsAreRejected() {
    val cases = listOf(
      byteArrayOf(),
      byteArrayOf(0x30), // no length
      byteArrayOf(0x30, 0x80.toByte(), 0x00, 0x00), // indefinite length
      byteArrayOf(0x30, 0x81.toByte(), 0x05, 0, 0, 0, 0, 0), // length not minimal
      byteArrayOf(0x30, 0x82.toByte(), 0x00, 0x05, 0, 0, 0, 0, 0), // length with a leading zero
      byteArrayOf(0x30, 0x84.toByte(), 0x7F, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()), // length too long
      byteArrayOf(0x30, 0x05, 0x02, 0x01), // length beyond the data
      byteArrayOf(0x30, 0x00, 0x00), // trailing data
      byteArrayOf(0x02, 0x01, 0x01), // not a SEQUENCE
      byteArrayOf(0x30, 0x03, 0x02, 0x01, 0x03), // fields missing
    )
    for (c in cases) assertRejected { KeyDescription.parse(c) }
  }

  @Test
  fun derPrimitivesAreStrict() {
    fun read(vararg bytes: Int): Der = DerReader(ByteArray(bytes.size) { bytes[it].toByte() }).read()
    assertEquals(3, read(0x02, 0x01, 0x03).smallInt())
    assertEquals(200, read(0x02, 0x02, 0x00, 0xC8).smallInt())
    assertRejected { read(0x02, 0x01, 0xFF).smallInt() } // negative
    assertRejected { read(0x02, 0x02, 0x00, 0x05).smallInt() } // not minimal
    assertRejected { read(0x02, 0x00).smallInt() } // empty
    assertRejected { read(0x02, 0x05, 0, 1, 0, 0, 0).smallInt() } // too large
    assertTrue(read(0x01, 0x01, 0xFF).boolean())
    assertRejected { read(0x01, 0x01, 0x01).boolean() } // BER, not DER
    assertRejected { read(0x01, 0x02, 0x00, 0x00).boolean() }
    // High tag number form: [704] is BF 85 40
    val e = read(0xBF, 0x85, 0x40, 0x00)
    assertEquals(Der.CONTEXT, e.tagClass)
    assertEquals(704, e.tag)
    assertRejected { read(0xBF, 0x80, 0x05, 0x00) } // tag not minimal
    assertRejected { read(0xBF, 0x1E, 0x00) } // short tag in the long form
    assertRejected { read(0xBF, 0x81, 0x81, 0x81, 0x01, 0x00) } // tag too long
  }

  @Test
  fun keyDescriptionWithBrokenRootOfTrustIsRejected() {
    // KeyDescription with a root of trust whose boot state is out of range
    val rot = seq(octets(ByteArray(32)), bytes(0x01, 0x01, 0xFF), bytes(0x0A, 0x01, 0x07))
    assertRejected { KeyDescription.parse(description(rot)) }
    // Repeated field
    assertRejected { KeyDescription.parse(description(seq(octets(ByteArray(32)), bytes(0x01, 0x01, 0xFF), bytes(0x0A, 0x01, 0x01)), repeat = true)) }
    // A valid one parses
    val ok = KeyDescription.parse(description(seq(octets(ByteArray(32) { 7 }), bytes(0x01, 0x01, 0xFF), bytes(0x0A, 0x01, 0x01))))
    assertEquals(VerifiedBootState.SELF_SIGNED, ok.rootOfTrust!!.verifiedBootState)
    assertTrue(ok.rootOfTrust!!.deviceLocked)
  }

  // The rules

  private val pixel6Key = "f0a890375d1405e62ebfd87e8d3f475f948ef031bbf9ddd516d5f600a23677e8"
  private val keys = GrapheneOsKeys.parse(File("src/main/res/raw/grapheneos_verified_boot_keys.txt").readText())
  private val challenge = ByteArray(32) { it.toByte() }

  private fun described(
    level: SecurityLevel = SecurityLevel.STRONG_BOX,
    challenge: ByteArray = this.challenge,
    root: RootOfTrust? = RootOfTrust(hexBytes(pixel6Key), true, VerifiedBootState.SELF_SIGNED),
  ) = KeyDescription(300, level, level, challenge, root)

  @Test
  fun bundledKeyList() {
    assertEquals(21, keys.size)
    assertTrue(pixel6Key in keys)
  }

  @Test
  fun keyListFormat() {
    assertRejected { GrapheneOsKeys.parse("") }
    assertRejected { GrapheneOsKeys.parse("# only a comment\n") }
    assertRejected { GrapheneOsKeys.parse("F0A890375D1405E62EBFD87E8D3F475F948EF031BBF9DDD516D5F600A23677E8 upper case") }
    assertRejected { GrapheneOsKeys.parse("f0a8 short") }
    assertEquals(setOf(pixel6Key), GrapheneOsKeys.parse("# c\n$pixel6Key Pixel 6\n"))
  }

  @Test
  fun rules() {
    assertEquals(DeviceCheck.PASSED, DeviceCheckRules.evaluate(described(), challenge, keys))
    assertEquals(DeviceCheck.PASSED, DeviceCheckRules.evaluate(described(level = SecurityLevel.TRUSTED_ENVIRONMENT), challenge, keys))
    assertEquals(DeviceCheck.NOT_CHECKABLE, DeviceCheckRules.evaluate(described(level = SecurityLevel.SOFTWARE), challenge, keys))
    assertEquals(DeviceCheck.NOT_CHECKABLE, DeviceCheckRules.evaluate(described(challenge = ByteArray(32)), challenge, keys))
    assertEquals(DeviceCheck.NOT_CHECKABLE, DeviceCheckRules.evaluate(described(root = null), challenge, keys))
    val unlocked = RootOfTrust(hexBytes(pixel6Key), false, VerifiedBootState.SELF_SIGNED)
    assertEquals(DeviceCheck.BOOTLOADER_OPEN, DeviceCheckRules.evaluate(described(root = unlocked), challenge, keys))
    val unlockedUnverified = RootOfTrust(ByteArray(32), false, VerifiedBootState.UNVERIFIED)
    assertEquals(DeviceCheck.BOOTLOADER_OPEN, DeviceCheckRules.evaluate(described(root = unlockedUnverified), challenge, keys))
    // Stock OS: green state with Google's key
    val stock = RootOfTrust(ByteArray(32) { 1 }, true, VerifiedBootState.VERIFIED)
    assertEquals(DeviceCheck.NOT_GRAPHENEOS, DeviceCheckRules.evaluate(described(root = stock), challenge, keys))
    // An official key in the green state is still no GrapheneOS boot
    val verifiedWithKey = RootOfTrust(hexBytes(pixel6Key), true, VerifiedBootState.VERIFIED)
    assertEquals(DeviceCheck.NOT_GRAPHENEOS, DeviceCheckRules.evaluate(described(root = verifiedWithKey), challenge, keys))
    // Another self-signed OS
    val other = RootOfTrust(ByteArray(32) { 9 }, true, VerifiedBootState.SELF_SIGNED)
    assertEquals(DeviceCheck.NOT_GRAPHENEOS, DeviceCheckRules.evaluate(described(root = other), challenge, keys))
  }

  private fun hexBytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

  private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

  private fun tlv(tag: ByteArray, content: ByteArray): ByteArray {
    val len = content.size
    val length = when {
      len < 0x80 -> byteArrayOf(len.toByte())
      len < 0x100 -> byteArrayOf(0x81.toByte(), len.toByte())
      else -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), len.toByte())
    }
    return tag + length + content
  }

  private fun seq(vararg parts: ByteArray) = tlv(byteArrayOf(0x30), parts.fold(ByteArray(0)) { a, b -> a + b })

  private fun octets(b: ByteArray) = tlv(byteArrayOf(0x04), b)

  private fun description(rootOfTrust: ByteArray, repeat: Boolean = false): ByteArray {
    val field = tlv(bytes(0xBF, 0x85, 0x40), rootOfTrust)
    val hardware = seq(*(if (repeat) arrayOf(field, field) else arrayOf(field)))
    return seq(
      bytes(0x02, 0x01, 0x64), bytes(0x0A, 0x01, 0x02), bytes(0x02, 0x01, 0x64), bytes(0x0A, 0x01, 0x02),
      octets(challenge), octets(ByteArray(0)), seq(), hardware
    )
  }
}
