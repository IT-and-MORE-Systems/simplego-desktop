package chat.simplex.common.views.chatlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val RingTrack = Color(0xFF1E1E21)
private val RingDiscBorder = Color(0xFF3A321C)
private val RouteBorder = Color(0xFF2A2416)
private val RouteLineBad = Color(0xFF4A2A14)
private val NodeGrey = Color(0xFF5C5C62)
private val RowDivider = Color(0xFF232326)

/** The ring's spring of the design: stiffness 60, damping ratio 1. */
private fun <T> ringSpring(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 60f)

/**
 * The security centre (Sicherheit.dc.html): the chip, the ring with the passed checks, the route
 * from the phone through three Tor relays to the server, the six checks and "Verbindung testen".
 * The parts rise in the order of the design. Results live in [SimpleGoSecurityCentre], in memory
 * until the next lock: with results of this unlock the centre opens with them, otherwise the
 * full test starts at once. The centre never shows 6 / 6 before the checks really passed.
 */
@Composable
fun SimpleGoSecurityBoard(shown: Boolean, bottomInset: Dp) {
  val results = SimpleGoSecurityCentre.results.value
  val current = SimpleGoSecurityCentre.running.value
  val running = SimpleGoSecurityCentre.runningAll.value
  val passed = results.values.count { it.passed }
  val anyBad = results.values.any { !it.passed }
  val routeBad = results[SecurityCheck.TOR]?.passed == false || results[SecurityCheck.SERVERS]?.passed == false

  LaunchedEffect(shown) {
    if (shown && !SimpleGoSecurityCentre.complete && !running) SimpleGoSecurityCentre.runAll()
  }

  // The checks whose result arrived while the centre was open pop in
  val popped = remember { mutableStateListOf<SecurityCheck>() }
  var previous by remember { mutableStateOf(results.keys) }
  LaunchedEffect(results) {
    if (results.isEmpty()) popped.clear() else popped.addAll(results.keys - previous - popped.toSet())
    previous = results.keys
  }

  // The light ring at the end of a run in which all six passed
  var halo by remember { mutableStateOf(0) }
  var wasRunning by remember { mutableStateOf(running) }
  LaunchedEffect(running) {
    if (wasRunning && !running && SimpleGoSecurityCentre.complete && passed == SecurityCheck.entries.size) halo++
    wasRunning = running
  }

  Column(
    Modifier
      .fillMaxSize()
      .background(SimpleGo.Background)
      .verticalScroll(rememberScrollState())
      .padding(top = sentinelTopPadding(56.dp), start = 16.dp, end = 16.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 24.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp)
  ) {
    Column(Modifier.fillMaxWidth().simpleGoRise(shown, 0), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(stringResource(MR.strings.sx_security_title), style = sentinelTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, align = TextAlign.Center))
      StatusChip(running || !SimpleGoSecurityCentre.complete, anyBad)
    }
    Ring(Modifier.align(Alignment.CenterHorizontally).simpleGoRise(shown, 80), shown, running, results.size, passed, anyBad, halo)
    SimpleGoRoute(Modifier.simpleGoRise(shown, 160), shown, running, routeBad)
    Column(Modifier.fillMaxWidth().simpleGoRise(shown, 240).clip(RoundedCornerShape(16.dp)).background(SimpleGo.Surface)) {
      SecurityCheck.entries.forEachIndexed { i, check ->
        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
        CheckRow(check, results[check], current == check, check in popped)
      }
    }
    TestButton(Modifier.simpleGoRise(shown, 320), running)
  }
}

@Composable
private fun StatusChip(running: Boolean, anyBad: Boolean) {
  val text = when {
    running -> stringResource(MR.strings.sx_security_status_running)
    anyBad -> stringResource(MR.strings.sx_security_status_check)
    else -> stringResource(MR.strings.sx_security_status_ok)
  }
  val bg by animateColorAsState(
    when {
      running -> SimpleGo.DiscTop
      anyBad -> SimpleGo.Warning.copy(alpha = 0.14f)
      else -> SimpleGo.Gold.copy(alpha = 0.16f)
    },
    tween(300), label = "chipBg"
  )
  val fg by animateColorAsState(if (anyBad) SimpleGo.Warning else SimpleGo.Gold, tween(300), label = "chipFg")
  Box(Modifier.height(26.dp).clip(CircleShape).background(bg).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
    Text(text, style = sentinelTextStyle(13f, fg, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
  }
}

/**
 * The ring: 200 dp, track and arc 10 dp wide. While the test runs it fills one sixth per
 * finished check (380 ms, ease-out); otherwise it fills to the passed checks with the ring
 * spring, from empty when the centre opens. Orange as soon as a check failed.
 */
@Composable
private fun Ring(modifier: Modifier, shown: Boolean, running: Boolean, done: Int, passed: Int, anyBad: Boolean, halo: Int) {
  val total = SecurityCheck.entries.size
  val target = if (!shown) 0f else if (running) done.toFloat() / total else passed.toFloat() / total
  val fill = remember { Animatable(0f) }
  LaunchedEffect(target, running, shown) {
    if (!shown) {
      fill.snapTo(0f)
      return@LaunchedEffect
    }
    // On opening the ring fills from empty, 260 ms after the board is shown
    if (!running && fill.value == 0f) delay(260)
    fill.animateTo(target, if (running) tween(380, easing = FastOutSlowInEasing) else ringSpring())
  }
  val color by animateColorAsState(if (anyBad) SimpleGo.Warning else SimpleGo.Gold, tween(300), label = "ringColor")
  Box(modifier.size(200.dp), contentAlignment = Alignment.Center) {
    Halo(halo)
    Canvas(Modifier.fillMaxSize()) {
      val stroke = 10.dp.toPx()
      val r = 88.dp.toPx()
      val topLeft = Offset(center.x - r, center.y - r)
      val arcSize = Size(2 * r, 2 * r)
      drawCircle(RingTrack, radius = r, style = Stroke(stroke))
      val sweep = 360f * fill.value
      if (sweep > 0f) {
        // The glow of the design (drop-shadow 6 px, gold at 60 %), as wider strokes behind the arc
        for (k in 1..4) {
          drawArc(SimpleGo.Gold.copy(alpha = 0.10f), -90f, sweep, false, topLeft, arcSize, style = Stroke(stroke + k * 3.dp.toPx(), cap = StrokeCap.Round))
        }
        drawArc(color, -90f, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
      }
    }
    Column(
      // Not clipped to the circle, and the edge drawn behind the content: as in the design, a longer
      // label ("Prüfungen bestanden") may reach over the disc's edge and stays readable
      Modifier.size(124.dp).drawBehind {
        drawCircle(SimpleGo.discBrush(size.width, size.height))
        val w = 2.dp.toPx()
        drawCircle(RingDiscBorder, radius = size.minDimension / 2 - w / 2, style = Stroke(w))
      },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
    ) {
      Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        GlowingLineIcon(SimpleGoIcons.ShieldCheck, 30.dp, SimpleGo.Gold)
      }
      Text(
        stringResource(MR.strings.sx_security_score, passed, total),
        style = sentinelTextStyle(26f, SimpleGo.GoldLight, FontWeight.Bold, SpaceGrotesk, lineHeight = 30f / 26f, align = TextAlign.Center)
          .copy(shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.6f), blurRadius = 24f))
      )
      Text(stringResource(MR.strings.sx_security_passed_label), style = sentinelTextStyle(11f, SimpleGo.Secondary, lineHeight = 14f / 11f, align = TextAlign.Center))
    }
  }
}

/** The golden light ring: once, 900 ms, from 0.8 to 1.35 of the ring, fading in and out. */
@Composable
private fun Halo(trigger: Int) {
  if (trigger == 0) return
  val p = remember(trigger) { Animatable(0f) }
  LaunchedEffect(trigger) { p.animateTo(1f, tween(900, easing = LinearOutSlowInEasing)) }
  val v = p.value
  if (v >= 1f) return
  val alpha = if (v < 0.4f) v / 0.4f * 0.9f else 0.9f * (1f - (v - 0.4f) / 0.6f)
  Box(
    Modifier
      .fillMaxSize()
      .graphicsLayer {
        val s = 0.8f + 0.55f * v
        scaleX = s
        scaleY = s
        this.alpha = alpha
      }
      .simpleGoGlow(40.dp, SimpleGo.Gold.copy(alpha = 0.6f))
      .border(2.dp, SimpleGo.Gold, CircleShape)
  )
}

/**
 * The route card: phone, three Tor relays, server. The relays pulse once on opening and while
 * a test runs (a state indicator); the glint runs once, or while the test runs. With a failed Tor
 * or server check the relays turn grey and the line orange, without the glint.
 */
@Composable
fun SimpleGoRoute(modifier: Modifier, shown: Boolean, running: Boolean, bad: Boolean, delayMs: Int = 0) {
  Box(
    modifier
      .fillMaxWidth()
      .height(120.dp)
      .clip(RoundedCornerShape(22.dp))
      .drawBehind {
        drawRect(
          Brush.radialGradient(
            0f to Color(0xFF1D190E), 0.6f to Color(0xFF111113), 1f to Color(0xFF111113),
            center = Offset(size.width / 2, 0f), radius = maxOf(size.width * 1.2f, size.height * 0.9f)
          )
        )
      }
      .border(2.dp, RouteBorder, RoundedCornerShape(22.dp))
  ) {
    val line by animateColorAsState(if (bad) RouteLineBad else SimpleGo.RouteLine, tween(300), label = "routeLine")
    Box(Modifier.padding(start = 44.dp, end = 44.dp, top = 50.dp).fillMaxWidth().height(2.dp).background(line))
    if (!bad) Glint(shown, running, 600 + delayMs)
    Row(
      Modifier.padding(start = 22.dp, end = 22.dp, top = 28.dp).fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Leuchtring(SimpleGoIcons.Phone, 46.dp, iconSize = 20.dp)
      RouteNode(shown, running, bad, 700 + delayMs)
      RouteNode(shown, running, bad, 1000 + delayMs)
      RouteNode(shown, running, bad, 700 + delayMs)
      Leuchtring(SimpleGoIcons.Server, 46.dp, iconSize = 20.dp)
    }
    Row(
      Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = 12.dp).fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      val style = sentinelTextStyle(12f, SimpleGo.Secondary)
      Text(stringResource(MR.strings.sx_security_route_phone), style = style, maxLines = 1)
      Text(stringResource(MR.strings.sx_security_route_tor), style = style, maxLines = 1)
      Text(stringResource(MR.strings.sx_security_route_server), style = style, maxLines = 1)
    }
  }
}

/** A relay: 16 dp, pulsing to 1.25 and 55 % in 900 ms, once (or while running). */
@Composable
private fun RouteNode(shown: Boolean, running: Boolean, bad: Boolean, delayMs: Int) {
  val p = remember { Animatable(0f) }
  LaunchedEffect(shown, running) {
    if (!shown) return@LaunchedEffect
    if (running) {
      while (true) {
        p.snapTo(0f)
        p.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
      }
    } else {
      delay(delayMs.toLong())
      p.snapTo(0f)
      p.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
  }
  val wave = if (p.value <= 0.5f) p.value * 2 else (1f - p.value) * 2
  Box(
    Modifier
      .size(16.dp)
      .graphicsLayer {
        val s = 1f + 0.25f * wave
        scaleX = s
        scaleY = s
        alpha = 1f - 0.45f * wave
      }
      .clip(CircleShape)
      .drawBehind {
        if (bad) drawRect(NodeGrey)
        else drawRect(Brush.radialGradient(listOf(SimpleGo.GoldLight, Color(0xFFC9A232)), center = Offset(size.width * 0.35f, size.height * 0.35f), radius = size.width * 0.75f))
      }
  )
}

/** The glint along the route: from the middle out, 1400 ms once (900 ms repeated while running), after 600 ms. */
@Composable
private fun BoxScope.Glint(shown: Boolean, running: Boolean, delayMs: Int) {
  val p = remember { Animatable(1f) }
  LaunchedEffect(shown, running) {
    if (!shown) return@LaunchedEffect
    delay(delayMs.toLong())
    do {
      p.snapTo(0f)
      p.animateTo(1f, tween(if (running) 900 else 1400, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
    } while (running)
  }
  val v = p.value
  val alpha = if (v < 0.3f) v / 0.3f else 1f - (v - 0.3f) / 0.7f
  Box(
    Modifier
      .padding(start = 44.dp, top = 44.dp)
      .width(280.dp)
      .height(14.dp)
      .graphicsLayer {
        scaleX = v
        this.alpha = alpha.coerceIn(0f, 1f)
      }
      .clip(RoundedCornerShape(7.dp))
      .background(Brush.horizontalGradient(listOf(SimpleGo.Glint.copy(alpha = 0f), SimpleGo.Glint, SimpleGo.Glint.copy(alpha = 0f))))
  )
}

@Composable
private fun CheckRow(check: SecurityCheck, result: SecurityResult?, checking: Boolean, pop: Boolean) {
  val waiting = result == null && !checking
  val alpha by animateFloatAsState(if (waiting) 0.45f else 1f, tween(200), label = "rowAlpha")
  Row(
    Modifier.fillMaxWidth().heightIn(min = 62.dp).graphicsLayer { this.alpha = alpha }.padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Leuchtring(checkIcon(check), 38.dp, iconSize = 20.dp)
    Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(checkTitle(check), style = sentinelTextStyle(15f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 15f))
      val sub = when {
        checking -> stringResource(MR.strings.sx_security_checking)
        result == null -> stringResource(MR.strings.sx_security_waiting)
        else -> resultText(result)
      }
      Text(sub, style = sentinelTextStyle(12f, if (result?.passed == false && !checking) SimpleGo.Warning else SimpleGo.Secondary, lineHeight = 16f / 12f))
    }
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
      when {
        checking -> CheckSpinner()
        result != null -> ResultMark(result.passed, pop)
      }
    }
  }
}

/** The spinner of a running check: 20 dp, a 2 dp ring with a gold quarter, while the check runs. */
@Composable
private fun CheckSpinner() {
  val angle by rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "spinAngle")
  Canvas(Modifier.size(20.dp)) {
    val w = 2.dp.toPx()
    val inset = w / 2
    val s = Size(size.width - w, size.height - w)
    drawArc(RingDiscBorder, 0f, 360f, false, Offset(inset, inset), s, style = Stroke(w))
    drawArc(SimpleGo.Gold, angle - 135f, 90f, false, Offset(inset, inset), s, style = Stroke(w))
  }
}

/** The check pop of the design: 420 ms, from 0.3 over 1.2 to 1. */
@Composable
private fun ResultMark(passed: Boolean, pop: Boolean) {
  val p = remember { Animatable(if (pop) 0f else 1f) }
  LaunchedEffect(pop) { if (pop) p.animateTo(1f, tween(420, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.2f))) }
  val v = p.value
  val scale = if (v < 0.6f) 0.3f + (1.2f - 0.3f) * (v / 0.6f) else 1.2f - 0.2f * ((v - 0.6f) / 0.4f)
  val fill = if (passed) SimpleGo.Gold else SimpleGo.Warning
  Box(
    Modifier
      .size(24.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = (v / 0.6f).coerceIn(0f, 1f)
      }
      .then(if (passed) Modifier.simpleGoGlow(10.dp, SimpleGo.Gold.copy(alpha = 0.5f)) else Modifier)
      .clip(CircleShape)
      .background(fill),
    contentAlignment = Alignment.Center
  ) {
    SentinelIconView(if (passed) SimpleGoIcons.CheckSmall else SimpleGoIcons.AlertSmall, 14.dp, SimpleGo.OnGold)
  }
}

@Composable
private fun TestButton(modifier: Modifier, running: Boolean) {
  Box(
    modifier
      .fillMaxWidth()
      .height(52.dp)
      .clip(CircleShape)
      .border(2.dp, SimpleGo.Gold, CircleShape)
      .clickable(enabled = !running, role = Role.Button) { SimpleGoSecurityCentre.runAll() },
    contentAlignment = Alignment.Center
  ) {
    Text(
      stringResource(if (running) MR.strings.sx_security_testing else MR.strings.sx_security_test),
      style = sentinelTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold, align = TextAlign.Center),
      maxLines = 1
    )
  }
}

private fun checkIcon(check: SecurityCheck): SentinelIcon = when (check) {
  SecurityCheck.TOR -> SimpleGoIcons.Tor
  SecurityCheck.SERVERS -> SimpleGoIcons.Server
  SecurityCheck.NETWORK_MODE -> SimpleGoIcons.Mode
  SecurityCheck.LOCK -> SimpleGoIcons.Lock
  SecurityCheck.NOTIFICATIONS -> SimpleGoIcons.Bell
  SecurityCheck.DEVICE -> SimpleGoIcons.Phone
}

@Composable
private fun checkTitle(check: SecurityCheck): String = stringResource(
  when (check) {
    SecurityCheck.TOR -> MR.strings.sx_security_tor_title
    SecurityCheck.SERVERS -> MR.strings.sx_security_servers_title
    SecurityCheck.NETWORK_MODE -> MR.strings.sx_security_mode_title
    SecurityCheck.LOCK -> MR.strings.sx_security_lock_title
    SecurityCheck.NOTIFICATIONS -> MR.strings.sx_security_ntf_title
    SecurityCheck.DEVICE -> MR.strings.sx_security_device_title
  }
)

@Composable
private fun resultText(result: SecurityResult): String = when (result) {
  SecurityResult.TorConnected -> stringResource(MR.strings.sx_security_tor_ok)
  SecurityResult.TorNoConnection -> stringResource(MR.strings.sx_security_tor_failed)
  is SecurityResult.Servers ->
    if (result.reachable == 0) stringResource(MR.strings.sx_security_servers_none)
    else stringResource(MR.strings.sx_security_servers_count, result.reachable, result.total)
  SecurityResult.ModeLocked -> stringResource(MR.strings.sx_security_mode_ok)
  SecurityResult.ModeWrong -> stringResource(MR.strings.sx_security_not_as_intended)
  SecurityResult.LockOnLeave -> stringResource(MR.strings.sx_security_lock_ok)
  SecurityResult.LockMissing -> stringResource(MR.strings.sx_security_not_as_intended)
  is SecurityResult.Notifications -> when (result.check) {
    NotificationsCheck.CALCULATOR_ONLY -> stringResource(MR.strings.sx_security_ntf_ok)
    NotificationsCheck.OFF -> stringResource(MR.strings.sx_security_ntf_off)
    NotificationsCheck.FAILED -> stringResource(MR.strings.sx_security_not_as_intended)
  }
  is SecurityResult.Device -> when (result.check) {
    DeviceCheck.PASSED -> stringResource(MR.strings.sx_security_device_ok)
    DeviceCheck.BOOTLOADER_OPEN -> stringResource(MR.strings.sx_security_device_unlocked)
    DeviceCheck.NOT_GRAPHENEOS -> stringResource(MR.strings.sx_security_device_not_grapheneos)
    DeviceCheck.NOT_CHECKABLE -> stringResource(MR.strings.sx_security_device_not_checkable)
  }
}
