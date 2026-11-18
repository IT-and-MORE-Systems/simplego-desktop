package chat.simplex.common.views.usersettings.networkAndServers

import SectionItemView
import SectionTextFooter
import SectionView
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.appPlatform
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.launch

/**
 * SENTINEL X: the servers the profile uses, read only: one row per server with its role and a
 * masked host, and the existing server test with its result. Never a password, never a full
 * address. Loaded and tested without the chat console ([SentinelApi]).
 */
@Composable
fun SentinelServersSection() {
  val userId = chatModel.currentUser.value?.userId
  var servers by remember { mutableStateOf<List<SentinelServer>?>(null) }
  val results = remember { mutableStateMapOf<String, SentinelServerTest>() }
  val scope = rememberCoroutineScope()

  LaunchedEffect(userId) {
    if (userId == null) return@LaunchedEffect
    servers = SentinelApi.getUserServers(userId)?.let(::sentinelActiveServers) ?: emptyList()
  }

  SectionView(stringResource(MR.strings.your_servers)) {
    val list = servers
    if (list != null && list.isEmpty()) {
      SectionItemView { Text(stringResource(MR.strings.sx_servers_none), color = MaterialTheme.colors.secondary) }
    }
    list?.forEach { server -> SentinelServerRow(server, results[server.address]) }
    if (!list.isNullOrEmpty() && userId != null) {
      val testing = results.values.any { it is SentinelServerTest.Running }
      SectionItemView(
        click = {
          scope.launch {
            list.forEach { server ->
              results[server.address] = SentinelServerTest.Running
              results[server.address] = try {
                SentinelApi.testServer(userId, server.address)?.let { SentinelServerTest.Failed(it.localizedDescription) } ?: SentinelServerTest.Passed
              } catch (e: Exception) {
                Log.e(TAG, "SentinelServersSection: test without a result")
                SentinelServerTest.Failed(generalGetString(MR.strings.smp_servers_test_failed))
              }
            }
          }
        },
        disabled = testing
      ) {
        Text(stringResource(MR.strings.sx_servers_test), color = if (testing) MaterialTheme.colors.secondary else MaterialTheme.colors.primary)
      }
    }
  }
  results.entries.filter { e -> servers?.any { it.address == e.key } == true }.forEach { (address, result) ->
    if (result is SentinelServerTest.Failed) {
      SectionTextFooter("${sentinelMaskedHost(address)}: ${result.text}")
    }
  }
}

@Composable
private fun SentinelServerRow(server: SentinelServer, result: SentinelServerTest?) {
  SectionItemView {
    Column(Modifier.weight(1f)) {
      Text(
        stringResource(if (server.protocol == ServerProtocol.SMP) MR.strings.sx_server_role_messages else MR.strings.sx_server_role_files),
        color = MaterialTheme.colors.onBackground
      )
      Text(sentinelMaskedHost(server.address), color = MaterialTheme.colors.secondary, fontSize = 14.sp)
    }
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
      when (result) {
        SentinelServerTest.Running -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        SentinelServerTest.Passed -> Icon(painterResource(MR.images.ic_check), stringResource(MR.strings.sx_server_test_passed), tint = SimplexGreen)
        is SentinelServerTest.Failed -> Icon(painterResource(MR.images.ic_error), stringResource(MR.strings.smp_servers_test_failed), tint = MaterialTheme.colors.error)
        null -> {}
      }
    }
  }
}

data class SentinelServer(val protocol: ServerProtocol, val address: String)

sealed class SentinelServerTest {
  object Running : SentinelServerTest()
  object Passed : SentinelServerTest()
  data class Failed(val text: String) : SentinelServerTest()
}

/** The servers the profile uses: enabled, not deleted, without an operator or of an enabled operator. */
fun sentinelActiveServers(groups: List<UserOperatorServers>): List<SentinelServer> =
  groups.filter { it.operator == null || it.operator.enabled }.flatMap { g ->
    g.smpServers.filter { it.enabled && !it.deleted }.map { SentinelServer(ServerProtocol.SMP, it.server) } +
      g.xftpServers.filter { it.enabled && !it.deleted }.map { SentinelServer(ServerProtocol.XFTP, it.server) }
  }

/**
 * The first host of a server address with only the first and the last four characters of its
 * name, for example "abcd...wxyz.onion"; never the fingerprint, the password or the port.
 */
fun sentinelMaskedHost(address: String): String {
  val hosts = address.substringAfter('@', "")
  val host = hosts.substringBefore(',').substringBefore(':').trim()
  val suffix = if (host.endsWith(".onion")) ".onion" else ""
  val name = host.removeSuffix(suffix)
  return if (name.length <= 8) "...$suffix" else "${name.take(4)}...${name.takeLast(4)}$suffix"
}

/**
 * The host of a server address wherever a screen or an alert shows one: masked on Android
 * ([sentinelMaskedHost]), the first host as upstream on the desktop, which keeps the upstream
 * server screen.
 */
fun sentinelShownHost(address: String, masked: Boolean = appPlatform.isAndroid): String =
  if (masked) sentinelMaskedHost(address) else ServerAddress.parseServerAddress(address)?.hostnames?.firstOrNull() ?: address

/** A full server address where upstream shows one: only the masked host on Android, unchanged on the desktop. */
fun sentinelShownAddress(address: String, masked: Boolean = appPlatform.isAndroid): String =
  if (masked) sentinelMaskedHost(address) else address
