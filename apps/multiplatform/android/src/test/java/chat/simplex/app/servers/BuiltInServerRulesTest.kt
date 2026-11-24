package chat.simplex.app.servers

import chat.simplex.common.model.ServerProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only made-up addresses: none of them is a real server. */
class BuiltInServerRulesTest {
  private val fp = "A".repeat(42) + "Q"
  private val hostA = "a".repeat(52) + "2345.onion"
  private val hostB = "b".repeat(52) + "6723.onion"
  private val smpA = BuiltInServers.Server(ServerProtocol.SMP, "smp://$fp:examplePassword1@$hostA")
  private val smpB = BuiltInServers.Server(ServerProtocol.SMP, "smp://$fp:examplePassword2@$hostB")
  private val xftpA = BuiltInServers.Server(ServerProtocol.XFTP, "xftp://$fp:examplePassword3@$hostA")

  @Test
  fun hashDoesNotDependOnTheOrder() {
    assertEquals(BuiltInServerRules.hash(listOf(smpA, smpB, xftpA)), BuiltInServerRules.hash(listOf(xftpA, smpB, smpA)))
  }

  @Test
  fun hashChangesWithEveryServerChange() {
    val list = listOf(smpA, xftpA)
    val hash = BuiltInServerRules.hash(list)
    assertEquals(64, hash.length)
    assertTrue(hash.all { it in "0123456789abcdef" })
    val newPassword = BuiltInServers.Server(ServerProtocol.SMP, "smp://$fp:examplePassword9@$hostA")
    assertNotEquals(hash, BuiltInServerRules.hash(listOf(newPassword, xftpA)))
    assertNotEquals(hash, BuiltInServerRules.hash(listOf(smpA)))
    assertNotEquals(hash, BuiltInServerRules.hash(list + smpB))
    val otherProtocol = BuiltInServers.Server(ServerProtocol.XFTP, smpA.address)
    assertNotEquals(hash, BuiltInServerRules.hash(listOf(otherProtocol, xftpA)))
  }

  @Test
  fun hashDoesNotContainTheAddresses() {
    val hash = BuiltInServerRules.hash(listOf(smpA))
    assertFalse(hash.contains("examplePassword1"))
    assertFalse(hash.contains("onion"))
  }

  @Test
  fun appliesAgainOnFirstStartOnNewListAndOnChangedProfile() {
    val builtIn = BuiltInServerRules.hash(listOf(smpA, xftpA))
    val older = BuiltInServerRules.hash(listOf(smpB, xftpA))
    // first start: nothing stored yet
    assertTrue(BuiltInServerRules.mustApply(null, builtIn, appliedNow = false))
    assertTrue(BuiltInServerRules.mustApply(null, builtIn, appliedNow = true))
    // a new APK with another list
    assertTrue(BuiltInServerRules.mustApply(older, builtIn, appliedNow = true))
    // the profile was changed, for example an operator enabled again
    assertTrue(BuiltInServerRules.mustApply(builtIn, builtIn, appliedNow = false))
    // the same list, exactly in use
    assertFalse(BuiltInServerRules.mustApply(builtIn, builtIn, appliedNow = true))
  }
}
