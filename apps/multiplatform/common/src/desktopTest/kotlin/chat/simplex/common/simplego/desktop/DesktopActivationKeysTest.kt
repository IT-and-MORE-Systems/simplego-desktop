package chat.simplex.common.simplego.desktop

import kotlin.test.*

class DesktopActivationKeysTest {
  private val testKeyId = "dbbf11596d8029cbde96c679267d911e"

  @Test
  fun theReleaseListNeverHoldsTheTestKey() {
    assertEquals(testKeyId, DesktopActivationKeys.testKey.keyIdHex)
    assertFalse(DesktopActivationKeys.testKey in DesktopActivationKeys.releaseKeys)
    assertFalse(DesktopActivationKeys.releaseKeys.any { it.keyIdHex == testKeyId || it.publicKeyHex == DesktopActivationKeys.TEST_KEY_HEX })
    assertEquals(DesktopActivationKeys.releaseKeys, DesktopActivationKeys.trustedKeys(trustTestKey = false))
    assertFalse(DesktopActivationKeys.trustedKeys(trustTestKey = false).any { it.keyIdHex == testKeyId })
  }

  @Test
  fun aTestBuildAddsTheTestKeyOnly() {
    assertEquals(DesktopActivationKeys.releaseKeys + DesktopActivationKeys.testKey, DesktopActivationKeys.trustedKeys(trustTestKey = true))
  }

  @Test
  fun theTestsRunWithoutTheTestKeyTrusted() {
    // nothing in the test process calls configure, so the app's default holds: not trusted
    assertFalse(DesktopActivationKeys.testKeyTrusted)
    assertFalse(DesktopActivationKeys.trusted().any { it.keyIdHex == testKeyId })
  }
}
