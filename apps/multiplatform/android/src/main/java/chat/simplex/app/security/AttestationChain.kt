package chat.simplex.app.security

import java.security.PublicKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Date

/**
 * Google's hardware attestation root certificates, bundled (res/raw), never fetched. The chain
 * of an attested key must end in a certificate with the public key of one of them. Google issued
 * the RSA root key in several certificates (2016, 2019, 2021, 2022) and devices chain to
 * different ones, so the root of a chain is matched by its public key, as Google describes it.
 * Devices with Remote Key Provisioning use the ECDSA P-384 root of 2025.
 *
 * Source: https://developer.android.com/privacy-and-security/security-key-attestation
 * (root certificates), byte identical to https://android.googleapis.com/attestation/root.
 * Taken 2026-11-23 from the admin app (sentinelx-provisioning, trust/google-roots, fetched
 * there 2026-11-17); the SHA-256 of each certificate was checked against its SOURCES.md:
 * - google_root_rsa_2022.pem: cedb1cb6dc896ae5ec797348bce9286753c2b38ee71ce0fbe34a9a1248800dfc
 * - google_root_ecdsa_p384_2025.pem: 6d9db4ce6c5c0b293166d08986e05774a8776ceb525d9e4329520de12ba4bcc0
 */
class AttestationRoots(val roots: List<X509Certificate>) {
  fun rootFor(key: PublicKey): X509Certificate? = roots.firstOrNull { it.publicKey.encoded.contentEquals(key.encoded) }

  companion object {
    fun fromPem(pems: List<ByteArray>): AttestationRoots {
      val factory = CertificateFactory.getInstance("X.509")
      return AttestationRoots(pems.map { factory.generateCertificate(it.inputStream()) as X509Certificate })
    }
  }
}

/**
 * Verifies an attestation certificate chain (leaf first) as the admin app does:
 * - at least two certificates; each one names the next as its issuer and is signed by it;
 * - the last one has the public key of a bundled root and is signed by itself with it;
 * - every certificate is valid at [now]; for the root, a valid bundled root with the same key
 *   is enough (the RSA root of 2016 expired on 2026-05-24, with the same key as the one of 2022);
 * - the KeyDescription extension is in the leaf and in no other certificate.
 *
 * There is no check against Google's revocation list: it would need a connection to Google, and
 * the app connects to no one but our own servers. The admin app does the full check, revocation
 * included, at delivery.
 *
 * Returns the DER value of the KeyDescription; throws [AttestationFormatException] otherwise.
 */
object AttestationChain {
  fun verify(chain: List<X509Certificate>, roots: AttestationRoots, now: Date): ByteArray {
    if (chain.size < 2) throw AttestationFormatException("chain too short")
    for (i in 0 until chain.size - 1) {
      val child = chain[i]
      val parent = chain[i + 1]
      if (child.issuerX500Principal != parent.subjectX500Principal) throw AttestationFormatException("issuer of $i")
      verifySignature(child, parent.publicKey, i)
    }
    val last = chain.last()
    val root = roots.rootFor(last.publicKey) ?: throw AttestationFormatException("unknown root")
    if (last.issuerX500Principal != last.subjectX500Principal) throw AttestationFormatException("root not self-issued")
    verifySignature(last, root.publicKey, chain.size - 1)
    chain.forEachIndexed { i, c ->
      if (!validAt(c, now) && !(i == chain.size - 1 && validAt(root, now))) throw AttestationFormatException("validity of $i")
    }
    val withExtension = chain.indices.filter { chain[it].getExtensionValue(KeyDescription.OID) != null }
    if (withExtension != listOf(0)) throw AttestationFormatException("key description not only in the leaf")
    // getExtensionValue returns the extension's OCTET STRING itself
    val wrapped = DerReader(chain[0].getExtensionValue(KeyDescription.OID))
    val value = wrapped.expect(Der.OCTET_STRING)
    wrapped.finish()
    return value.bytes()
  }

  private fun verifySignature(cert: X509Certificate, key: PublicKey, index: Int) {
    try {
      cert.verify(key)
    } catch (e: Exception) {
      throw AttestationFormatException("signature of $index")
    }
  }

  private fun validAt(cert: X509Certificate, now: Date): Boolean =
    try {
      cert.checkValidity(now)
      true
    } catch (e: Exception) {
      false
    }
}
