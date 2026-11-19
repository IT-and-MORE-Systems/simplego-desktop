package chat.simplex.app

import chat.simplex.common.views.usersettings.networkAndServers.sentinelShownAddress
import chat.simplex.common.views.usersettings.networkAndServers.sentinelShownHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The hosts of the server summary. Only made-up addresses: none of them is a real server. */
class SentinelServerSummaryHostTest {
  private val fp = "B".repeat(42) + "Q"
  private val host = "efgh" + "k".repeat(48) + "stuv.onion"
  private val otherHost = "c".repeat(52) + "9001.onion"
  private val smp = "smp://$fp@$host,$otherHost"
  private val xftp = "xftp://$fp:examplePassword9@$host:443"

  @Test
  fun androidShowsOnlyTheMaskedHostInTheLists() {
    assertEquals("efgh...stuv.onion", sentinelShownHost(smp, masked = true))
    assertEquals("efgh...stuv.onion", sentinelShownHost(xftp, masked = true))
  }

  @Test
  fun androidShowsOnlyTheMaskedHostOnTheServerScreens() {
    for (address in listOf(smp, xftp)) {
      val shown = sentinelShownAddress(address, masked = true)
      assertEquals("efgh...stuv.onion", shown)
      assertFalse(shown.contains(fp))
      assertFalse(shown.contains(host))
      assertFalse(shown.contains(otherHost))
      assertFalse(shown.contains("examplePassword9"))
    }
  }

  // The desktop host in the lists comes from the core's address parser (native, not loaded here)
  @Test
  fun desktopKeepsTheUpstreamAddress() {
    assertEquals(smp, sentinelShownAddress(smp, masked = false))
  }

  @Test
  fun unreadableAddressShowsNothingOnAndroid() {
    assertEquals("...", sentinelShownHost("not an address", masked = true))
    assertEquals("...", sentinelShownAddress("not an address", masked = true))
  }
}
