package chat.simplex.app

import chat.simplex.common.model.*
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SimpleGoSecurityTest {
  @Test
  fun serversPassOnlyWhenAllAreReachable() {
    assertTrue(SecurityResult.Servers(2, 2).passed)
    assertFalse(SecurityResult.Servers(1, 2).passed)
    assertFalse(SecurityResult.Servers(0, 2).passed)
    assertFalse(SecurityResult.Servers(0, 0).passed)
  }

  @Test
  fun notificationsPassWhenTheRuleHoldsOrTheyAreOff() {
    assertTrue(SecurityResult.Notifications(NotificationsCheck.CALCULATOR_ONLY).passed)
    assertTrue(SecurityResult.Notifications(NotificationsCheck.OFF).passed)
    assertFalse(SecurityResult.Notifications(NotificationsCheck.FAILED).passed)
  }

  @Test
  fun deviceOnlyPassesWhenPassed() {
    assertTrue(SecurityResult.Device(DeviceCheck.PASSED).passed)
    for (c in listOf(DeviceCheck.BOOTLOADER_OPEN, DeviceCheck.NOT_GRAPHENEOS, DeviceCheck.NOT_CHECKABLE)) assertFalse(SecurityResult.Device(c).passed)
  }

  @Test
  fun defaultHooksFail() {
    assertFalse(SimpleGoSecurityHooks.lockInstalled())
    assertEquals(NotificationsCheck.FAILED, SimpleGoSecurityHooks.notifications())
    assertEquals(DeviceCheck.NOT_CHECKABLE, SimpleGoSecurityHooks.device())
  }

  @Test
  fun socksReplies() {
    assertTrue(SocksCheck.isAccepted(byteArrayOf(0x05, 0x00)))
    assertTrue(SocksCheck.isAccepted(byteArrayOf(0x05, 0x02)))
    assertFalse(SocksCheck.isAccepted(byteArrayOf(0x05, 0xFF.toByte())))
    assertFalse(SocksCheck.isAccepted(byteArrayOf(0x04, 0x00)))
    assertFalse(SocksCheck.isAccepted(byteArrayOf(0x05)))
    assertFalse(SocksCheck.isAccepted(byteArrayOf()))
  }

  @Test
  fun socksHandshakeWithALocalServer() {
    ServerSocket(0).use { server ->
      val t = thread {
        server.accept().use { s ->
          val greeting = ByteArray(4)
          s.getInputStream().read(greeting)
          s.getOutputStream().write(byteArrayOf(0x05, 0x00))
        }
      }
      assertTrue(SocksCheck.handshake("127.0.0.1", server.localPort))
      t.join()
    }
    // Nothing listens on the port
    val closed = ServerSocket(0).use { it.localPort }
    assertFalse(SocksCheck.handshake("127.0.0.1", closed))
  }

  @Test
  fun activeServers() {
    fun server(address: String, enabled: Boolean = true, deleted: Boolean = false) =
      UserServer(remoteHostId = null, serverId = null, server = address, preset = false, tested = null, enabled = enabled, deleted = deleted)
    val groups = listOf(
      UserOperatorServers(operator = null, smpServers = listOf(server("smp://a"), server("smp://b", enabled = false), server("smp://c", deleted = true)), xftpServers = listOf(server("xftp://d"))),
    )
    assertEquals(listOf("smp://a", "xftp://d"), sentinelActiveServersOf(groups))
  }
}
