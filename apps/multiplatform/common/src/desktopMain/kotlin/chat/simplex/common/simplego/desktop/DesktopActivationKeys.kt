package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.TrustedActivationKey
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SimpleGo: the activation keys the desktop app trusts (activation file format, section 9).
 *
 * Release keys: none yet, because the activation signing key does not exist yet; a new key comes
 * with an app update. The TEST ONLY key of the test vectors is trusted only when the app was built
 * with the Gradle property simplego.activation.trustTestKey=true, which our test packages set and
 * every release packaging task refuses (desktop/build.gradle.kts). The desktop module passes that
 * build flag in [configure] once at start.
 */
object DesktopActivationKeys {
  val releaseKeys: List<TrustedActivationKey> = emptyList()

  const val TEST_KEY_HEX = "7e632f9ed88c102d35eb087388cdc7601b9c9f70d24bb81c921fc22d651a51d4"
  val testKey: TrustedActivationKey = TrustedActivationKey.fromHex(TEST_KEY_HEX, "TEST ONLY")

  private val configured = AtomicBoolean(false)
  private val trustTestKey = AtomicBoolean(false)

  /** Only the first call counts, so nothing later in the process can start trusting the test key. */
  fun configure(trustTestKey: Boolean) {
    if (configured.compareAndSet(false, true)) this.trustTestKey.set(trustTestKey)
  }

  val testKeyTrusted: Boolean get() = trustTestKey.get()

  /** The list every activation and update import of the desktop passes to the core. */
  fun trusted(): List<TrustedActivationKey> = trustedKeys(testKeyTrusted)

  internal fun trustedKeys(trustTestKey: Boolean): List<TrustedActivationKey> =
    if (trustTestKey) releaseKeys + testKey else releaseKeys
}
