package chat.simplex.common.simplego.desktop.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.ChatController
import chat.simplex.common.model.NetworkProxy
import chat.simplex.common.model.NetworkProxyAuth
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.launch

/** The proxy's form: host and port are needed, the port is 1 to 65535; a user name only for the user name mode. */
object ProxyForm {
  fun port(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..65535 }

  fun proxy(host: String, port: String, perProfile: Boolean, user: String, password: String): NetworkProxy? {
    val h = host.trim()
    val p = port(port) ?: return null
    if (h.isEmpty() || h.any { it.isWhitespace() }) return null
    return if (perProfile) NetworkProxy(host = h, port = p, auth = NetworkProxyAuth.ISOLATE)
    else NetworkProxy(username = user.trim(), password = password, auth = NetworkProxyAuth.USERNAME, host = h, port = p)
  }
}

/** A field of a sheet: its label above, 46 high, radius 14 (settings-desktop-v3.dc.html). */
@Composable
internal fun SheetField(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(label, style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f), maxLines = 1)
    Box(
      Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(SettingsColors.Field).padding(horizontal = 16.dp),
      contentAlignment = Alignment.CenterStart
    ) {
      BasicTextField(
        value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = sentinelTextStyle(15f, SimpleGo.Text), singleLine = true, cursorBrush = SolidColor(SimpleGo.Gold),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None
      )
    }
  }
}

/** "Tor on this laptop" > Change: host, port, and per profile an own Tor circuit or a user name (upstream's SOCKS proxy settings). */
@Composable
internal fun ColumnScope.ProxySheet(state: MainState) {
  val S = MRdesktopMain.strings
  val current = remember { ChatController.appPrefs.networkProxy.get() }
  var host by remember { mutableStateOf(current.host) }
  var port by remember { mutableStateOf(current.port.toString()) }
  var perProfile by remember { mutableStateOf(current.auth == NetworkProxyAuth.ISOLATE) }
  var user by remember { mutableStateOf(current.username) }
  var password by remember { mutableStateOf(current.password) }
  val error = stringResource(MRdesktopMain.strings.sg_set_proxy_error)
  val saved = stringResource(MRdesktopMain.strings.sg_set_proxy_saved)
  MainSheetHead(SettingsIcons.Connection, stringResource(S.sg_set_proxy_title), stringResource(S.sg_set_proxy_text))
  SheetField(stringResource(S.sg_set_proxy_host), host) { host = it }
  SheetField(stringResource(S.sg_set_proxy_port), port) { port = it.filter { c -> c.isDigit() }.take(5) }
  val choice = SettingsRow.Choice(
    SettingsRowId.TOR, res(S.sg_set_proxy_per_profile), null,
    listOf(res(S.sg_set_proxy_isolate), res(S.sg_set_proxy_user)), if (perProfile) 0 else 1, locked = false
  ) { perProfile = it == 0 }
  ChoicePill(choice)
  if (!perProfile) {
    SheetField(stringResource(S.sg_set_proxy_username), user) { user = it }
    SheetField(stringResource(S.sg_set_proxy_password), password, secret = true) { password = it }
  }
  val proxy = ProxyForm.proxy(host, port, perProfile, user, password)
  MainSheetButtons(stringResource(S.sg_set_cancel), stringResource(S.sg_set_save), proxy != null, danger = false, { state.settingsSheet = null }) {
    val p = proxy ?: return@MainSheetButtons
    state.settingsSheet = null
    DesktopSettings.saveProxy(p) { ok -> state.toast.show(if (ok) saved else error) }
  }
}

/** "All servers": every server of the profile, read only, with a test per server (upstream's server test). */
@Composable
internal fun ColumnScope.ServersSheet(state: MainState) {
  val S = MRdesktopMain.strings
  var servers by remember { mutableStateOf<List<ServerEntry>?>(null) }
  val results = remember { mutableStateMapOf<String, String?>() }
  val testing = remember { mutableStateMapOf<String, Boolean>() }
  val scope = rememberCoroutineScope()
  LaunchedEffect(Unit) { servers = DesktopSettings.allServers() }
  MainSheetHead(SettingsIcons.Connection, stringResource(S.sg_set_all_servers), stringResource(S.sg_set_servers_text))
  Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val list = servers
    if (list == null) {
      Text(stringResource(S.sg_set_checking), style = sentinelTextStyle(14f, SimpleGo.Secondary))
    } else if (list.isEmpty()) {
      Text(stringResource(S.sg_set_servers_none), style = sentinelTextStyle(14f, SimpleGo.Secondary))
    }
    for (s in list.orEmpty()) {
      Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SettingsColors.Field).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            stringResource(if (s.kind == ServerKind.MESSAGES) S.sg_set_messages else S.sg_set_files) + " · " + (s.operator ?: stringResource(S.sg_set_servers_own)),
            style = sentinelTextStyle(14f, SimpleGo.Text, FontWeight.Medium), maxLines = 1
          )
          Text(ServerMask.mask(s.address), style = sentinelTextStyle(13f, SimpleGo.Secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
          val tested = s.address in results
          val failure = results[s.address]
          val line = when {
            testing[s.address] == true -> stringResource(S.sg_set_checking)
            !s.enabled -> stringResource(S.sg_set_servers_off)
            !tested -> null
            failure == null -> stringResource(S.sg_set_online)
            else -> stringResource(S.sg_set_offline) + ": " + failure
          }
          if (line != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              if (tested && testing[s.address] != true) Box(Modifier.size(8.dp).clip(CircleShape).background(if (failure == null) SimpleGo.Gold else SimpleGo.Warning))
              Text(line, style = sentinelTextStyle(12f, if (tested && failure != null) SimpleGo.Warning else SimpleGo.Secondary), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
        }
        SettingsButton(stringResource(S.sg_set_test_btn), danger = false, enabled = testing[s.address] != true && chat.simplex.common.platform.chatModel.chatRunning.value != false) {
          testing[s.address] = true
          scope.launch {
            val r = DesktopSettings.testServer(s.address)
            results[s.address] = r
            testing[s.address] = false
          }
        }
      }
    }
  }
  MainSheetButtons(null, stringResource(S.sg_set_close), true, danger = false, {}) { state.settingsSheet = null }
}

/** "How to use SimpleGo": GO and its gestures, the vault, the lock. */
@Composable
internal fun ColumnScope.HowToSheet(state: MainState) {
  val S = MRdesktopMain.strings
  MainSheetHead(SettingsIcons.About, stringResource(S.sg_set_how_to), null)
  Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    for ((icon, title, text) in listOf(
      Triple(GoMenuIcons.Settings, S.sg_set_howto_go, S.sg_set_howto_go_text),
      Triple(GoMenuIcons.Paste, S.sg_set_howto_drag, S.sg_set_howto_drag_text),
      Triple(VaultIcons.Lock, S.sg_set_howto_vault, S.sg_set_howto_vault_text),
      Triple(GoMenuIcons.Security, S.sg_set_howto_lock, S.sg_set_howto_lock_text),
    )) {
      Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Leuchtring(icon, 36.dp, iconSize = 18.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(stringResource(title), style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.Medium, lineHeight = 20f / 15f))
          Text(stringResource(text), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f))
        }
      }
    }
  }
  MainSheetButtons(null, stringResource(S.sg_set_close), true, danger = false, {}) { state.settingsSheet = null }
}
