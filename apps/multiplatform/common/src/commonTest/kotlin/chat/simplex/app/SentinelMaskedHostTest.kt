package chat.simplex.app

import chat.simplex.common.views.usersettings.networkAndServers.sentinelMaskedHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Only made-up addresses: none of them is a real server. */
class SentinelMaskedHostTest {
  private val fp = "A".repeat(42) + "Q"
  private val host = "abcd" + "e".repeat(48) + "wxyz.onion"
  private val otherHost = "b".repeat(52) + "6723.onion"

  @Test
  fun showsFourCharactersOnEachSide() {
    assertEquals("abcd...wxyz.onion", sentinelMaskedHost("smp://$fp:examplePassword1@$host"))
  }

  @Test
  fun dropsPortAndFurtherHosts() {
    assertEquals("abcd...wxyz.onion", sentinelMaskedHost("xftp://$fp:examplePassword3@$host:443"))
    assertEquals("abcd...wxyz.onion", sentinelMaskedHost("smp://$fp:examplePassword1@$host,$otherHost:5223"))
  }

  @Test
  fun neverShowsFingerprintOrPassword() {
    val masked = sentinelMaskedHost("smp://$fp:examplePassword1@$host")
    assertFalse(masked.contains("examplePassword1"))
    assertFalse(masked.contains(fp))
  }

  @Test
  fun shortOrMissingHostsShowNothing() {
    assertEquals("....onion", sentinelMaskedHost("smp://$fp:pw@abcdefgh.onion"))
    assertEquals("...", sentinelMaskedHost("smp://$fp:pw@"))
    assertEquals("...", sentinelMaskedHost("not an address"))
  }
}
