package chat.simplex.app.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import chat.simplex.app.R
import chat.simplex.app.TAG
import chat.simplex.common.model.DeviceCheck
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date

/**
 * The device check of the security centre: the phone's secure element confirms the boot state
 * through hardware key attestation, and the app checks it locally. The check makes no network
 * connection.
 *
 * A temporary EC key with a fresh random challenge is created in the AndroidKeyStore (StrongBox
 * where the phone has it, else the TEE), under an alias used for this check only, and deleted
 * right after, also on failure. Its certificate chain is checked against Google's bundled roots
 * ([AttestationChain]), then the KeyDescription against [DeviceCheckRules].
 */
object DeviceAttestation {
  private const val ALIAS = "simplego_device_check"
  private const val KEYSTORE = "AndroidKeyStore"

  @Volatile
  private var cached: Pair<AttestationRoots, Set<String>>? = null

  /** Runs the check; blocks for the key generation, so never on the main thread. */
  fun check(context: Context): DeviceCheck {
    val result = try {
      val (roots, keys) = trust(context)
      val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
      val chain = attestedChain(context, challenge)
      val description = KeyDescription.parse(AttestationChain.verify(chain, roots, Date()))
      // What decided, never the key, the challenge or a certificate
      val root = description.rootOfTrust
      android.util.Log.i(
        TAG,
        "DeviceAttestation: version ${description.attestationVersion}, level ${description.attestationSecurityLevel}, " +
            "locked ${root?.deviceLocked}, state ${root?.verifiedBootState}, " +
            "key in list ${root?.let { GrapheneOsKeys.hex(it.verifiedBootKey) in keys }}"
      )
      DeviceCheckRules.evaluate(description, challenge, keys)
    } catch (e: Exception) {
      // Only the kind of failure, never certificate content
      android.util.Log.i(TAG, "DeviceAttestation: not checkable (${e.javaClass.simpleName})")
      DeviceCheck.NOT_CHECKABLE
    }
    android.util.Log.i(TAG, "DeviceAttestation: $result")
    return result
  }

  private fun trust(context: Context): Pair<AttestationRoots, Set<String>> =
    cached ?: run {
      val res = context.resources
      val roots = AttestationRoots.fromPem(listOf(R.raw.google_root_rsa_2022, R.raw.google_root_ecdsa_p384_2025).map { id ->
        res.openRawResource(id).use { it.readBytes() }
      })
      val keys = GrapheneOsKeys.parse(res.openRawResource(R.raw.grapheneos_verified_boot_keys).use { String(it.readBytes(), Charsets.UTF_8) })
      (roots to keys).also { cached = it }
    }

  private fun attestedChain(context: Context, challenge: ByteArray): List<X509Certificate> {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    try {
      val strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
          context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
      try {
        generate(challenge, strongBox)
      } catch (e: Exception) {
        if (!strongBox || !isStrongBoxUnavailable(e)) throw e
        generate(challenge, strongBox = false)
      }
      return store.getCertificateChain(ALIAS)?.map { it as X509Certificate } ?: throw AttestationFormatException("no chain")
    } finally {
      try {
        store.deleteEntry(ALIAS)
      } catch (e: Exception) {
        android.util.Log.i(TAG, "DeviceAttestation: key not deleted (${e.javaClass.simpleName})")
      }
    }
  }

  private fun isStrongBoxUnavailable(e: Throwable): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && generateSequence(e) { it.cause }.any { it is StrongBoxUnavailableException }

  private fun generate(challenge: ByteArray, strongBox: Boolean) {
    val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
      .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
      .setDigests(KeyProperties.DIGEST_SHA256)
      .setAttestationChallenge(challenge)
      .apply { if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true) }
      .build()
    KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).apply { initialize(spec) }.generateKeyPair()
  }
}

/** The rules of the device check for a verified KeyDescription, apart from the keystore so that they can be tested. */
object DeviceCheckRules {
  fun evaluate(description: KeyDescription, challenge: ByteArray, grapheneOsKeys: Set<String>): DeviceCheck {
    if (!description.challenge.contentEquals(challenge)) return DeviceCheck.NOT_CHECKABLE
    if (description.attestationSecurityLevel == SecurityLevel.SOFTWARE) return DeviceCheck.NOT_CHECKABLE
    // Only the hardware enforced root of trust counts
    val root = description.rootOfTrust ?: return DeviceCheck.NOT_CHECKABLE
    if (!root.deviceLocked) return DeviceCheck.BOOTLOADER_OPEN
    // GrapheneOS boots with its own key: the yellow state, SelfSigned
    if (root.verifiedBootState != VerifiedBootState.SELF_SIGNED) return DeviceCheck.NOT_GRAPHENEOS
    if (GrapheneOsKeys.hex(root.verifiedBootKey) !in grapheneOsKeys) return DeviceCheck.NOT_GRAPHENEOS
    return DeviceCheck.PASSED
  }
}

/**
 * The official GrapheneOS verified boot key fingerprints, bundled (res/raw/
 * grapheneos_verified_boot_keys.txt) and never fetched at runtime. Source:
 * https://grapheneos.org/articles/attestation-compatibility-guide, fetched 2026-11-23, 21 keys
 * (the same list as the admin app on 2026-11-17).
 */
object GrapheneOsKeys {
  private val KEY = Regex("^[0-9a-f]{64}$")

  /** Lines "<64 hex digits> <device>"; "#" starts a comment line. Any other line is an error. */
  fun parse(text: String): Set<String> {
    val keys = LinkedHashSet<String>()
    text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
      val key = line.substringBefore(' ')
      if (!KEY.matches(key)) throw AttestationFormatException("key list")
      keys.add(key)
    }
    if (keys.isEmpty()) throw AttestationFormatException("key list empty")
    return keys
  }

  fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
