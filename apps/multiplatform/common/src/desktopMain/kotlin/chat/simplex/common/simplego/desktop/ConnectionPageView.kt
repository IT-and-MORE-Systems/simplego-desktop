package chat.simplex.common.simplego.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import chat.simplex.common.simplego.ui.*
import chat.simplex.common.simplego.ui.SgDiscGlow.drawDiscGlow
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import java.util.Locale

private val C = SgColors
private val S = MRdesktopMain.strings

/** What the page's controls do; the page itself decides nothing. */
class ConnectionPageActions(
  val test: () -> Unit,
  val switchTor: () -> Unit,
  val leaveTor: () -> Unit,
  val keepTor: () -> Unit,
)

private val LocalPageLanguage = staticCompositionLocalOf { "de" }

@Composable
private fun t(res: StringResource): String {
  val lang = LocalPageLanguage.current
  return remember(res, lang) { res.localized(Locale.forLanguageTag(lang)) }
}

/**
 * SimpleGo: the connection page of the settings as drawn in `settings-connection-desktop.dc.html`
 * (Briefing Desktop 09, section 5): the glow, the title, the route card, the sections NETZ, IHRE
 * SERVER, SUPPORT and AKTIVIERUNG, the test plate in the footer and the warning before leaving Tor.
 * It draws [page] and nothing else.
 */
@Composable
fun ConnectionPageView(page: ConnectionPage, language: String, reducedMotion: Boolean, actions: ConnectionPageActions) {
  CompositionLocalProvider(LocalPageLanguage provides language) {
    Box(Modifier.fillMaxSize().background(C.ground)) {
      PageGlow(reducedMotion)
      Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(88.dp), contentAlignment = Alignment.Center) {
          Text(t(S.sg_conn_title), style = SgType.title(), modifier = Modifier.semantics { heading() })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
          val scroll = rememberScrollState()
          Column(
            Modifier.fillMaxSize().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
              RouteCard(page, reducedMotion)
              NetSection(page, actions)
              ServerSection(page, reducedMotion)
              Section(t(S.sg_conn_section_support)) {
                ValueRow(t(S.sg_conn_support_name)) {
                  Text(
                    t(
                      when (page.support) {
                        SupportState.CONNECTED -> S.sg_conn_support_connected
                        SupportState.NOT_SENT -> S.sg_conn_support_not_sent
                        SupportState.PENDING -> S.sg_conn_support_pending
                      }
                    ),
                    style = SgType.inter(14, 18, FontWeight.SemiBold, if (page.support == SupportState.CONNECTED) C.text else C.textSecondary)
                  )
                }
              }
              Section(t(S.sg_conn_section_activation)) {
                ValueRow(t(S.sg_conn_customer_number)) {
                  Text(page.customerRef, style = SgType.inter(14, 18, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"))
                }
                RowDivider()
                ValueRow(t(S.sg_conn_activated_on)) {
                  Text(page.activatedOn?.let { ConnectionPageModel.formatDate(it, language) } ?: "", style = SgType.inter(14, 18, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"))
                }
              }
            }
          }
          VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight(), style = ScrollbarStyle(
            minimalHeight = 16.dp, thickness = 8.dp, shape = RoundedCornerShape(4.dp), hoverDurationMillis = 200,
            unhoverColor = C.divider, hoverColor = C.divider
          ))
        }
        Box(Modifier.fillMaxWidth().height(122.dp).padding(start = 24.dp, end = 24.dp, top = 24.dp), contentAlignment = Alignment.TopCenter) {
          ContinuePlate(
            label = t(
              when (page.plate) {
                TestPlateLabel.TEST -> S.sg_conn_test
                TestPlateLabel.TEST_AGAIN -> S.sg_conn_test_again
                TestPlateLabel.CHECKING -> S.sg_conn_checking
              }
            ),
            enabled = page.plateEnabled,
            arrow = false,
            onClick = { if (page.plateEnabled) actions.test() },
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
            leading = if (page.plate == TestPlateLabel.CHECKING) ({ TestRing(reducedMotion) }) else null,
            pressScale = 0.96f,
            pressWhenDisabled = false,
          )
        }
      }
      if (page.dialog) LeaveTorDialog(reducedMotion, actions)
    }
  }
}

/** The glow behind the content: 640 px at 50 % / 22 %, it fades in once to 60 % in 1600 ms. */
@Composable
private fun PageGlow(reduced: Boolean) {
  val alpha = remember { Animatable(if (reduced) 0.6f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) alpha.animateTo(0.6f, tween(1600, easing = SgEasing.Ease)) }
  Canvas(Modifier.fillMaxSize()) {
    val c = Offset(size.width / 2f, size.height * 0.22f)
    val r = 320.dp.toPx()
    drawCircle(Brush.radialGradient(0f to SgColors.rgba(212, 175, 55, .10f), 1f to SgColors.rgba(212, 175, 55, 0f), center = c, radius = r), radius = r, center = c, alpha = alpha.value)
  }
}

@Composable
private fun RouteCard(page: ConnectionPage, reduced: Boolean) {
  val frame by animateColorAsState(if (page.warn) C.warning else C.surface, tween(300, easing = SgEasing.Ease))
  SgCard(Modifier.fillMaxWidth(), radius = 22.dp, frame = frame) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)) {
      Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(76.dp)) {
        val line by animateColorAsState(if (page.warn) C.warning else C.fieldBorder, tween(300, easing = SgEasing.Ease))
        Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp).offset(y = 21.dp).height(2.dp).background(line)) {
          if (page.showRun) key(page.runGeneration) { RunLine(reduced) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          for (station in page.route) Station(station)
        }
      }
      if (page.hint != null) {
        val enter = remember { Animatable(if (reduced) 1f else 0f) }
        LaunchedEffect(Unit) { if (!reduced) enter.animateTo(1f, tween(420, easing = SgEasing.Enter)) }
        BalancedText(
          t(if (page.hint == PageHint.TOR_DOWN) S.sg_conn_hint_tor_down else S.sg_conn_hint_server_down),
          SgType.inter(14, 20, color = C.warning),
          Modifier.fillMaxWidth().padding(top = 16.dp).graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 14.dp.toPx() }
            .semantics { liveRegion = LiveRegionMode.Assertive }
        )
      }
    }
  }
}

/** The gold line over the route: it draws out once from its centre in 1200 ms. */
@Composable
private fun BoxScope.RunLine(reduced: Boolean) {
  val run = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) run.animateTo(1f, tween(1200, easing = SgEasing.Open)) }
  Box(Modifier.matchParentSize().graphicsLayer { scaleX = run.value; transformOrigin = TransformOrigin.Center }) {
    SgBoxShadow(RectangleShape, SgColors.rgba(212, 175, 55, .55f), blur = 10.dp)
    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to C.gold, 0.5f to C.goldLight, 1f to C.gold)))
  }
}

/** One station: 64 px wide with -10 px margins; the end discs 44 px, the Tor discs 16 px with a 5 px ring in the card's colour. */
@Composable
private fun Station(s: RouteStation) {
  Column(Modifier.width(44.dp).wrapContentWidth(unbounded = true).width(64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (s.kind == StationKind.TOR) TorDisc(s.look) else EndDisc(s)
    val label = when (s.kind) {
      StationKind.LAPTOP -> t(S.sg_act_nl)
      StationKind.SERVER -> t(S.sg_act_ns)
      StationKind.TOR -> if (s.torLabel) t(if (s.labelWarn) S.sg_conn_tor_unreachable else S.sg_conn_tor) else ""
    }
    Text(label, style = SgType.inter(12, 16, color = if (s.labelWarn) C.warning else C.textSecondary), maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true))
  }
}

@Composable
private fun EndDisc(s: RouteStation) {
  val on by animateFloatAsState(if (s.look == StationLook.ON) 1f else 0f, tween(300, easing = SgEasing.Ease))
  val warn by animateFloatAsState(if (s.look == StationLook.WARN) 1f else 0f, tween(300, easing = SgEasing.Ease))
  val iconColor by animateColorAsState(if (s.iconDim) C.goldDim else C.gold, tween(300, easing = SgEasing.Ease))
  Box(Modifier.size(44.dp).graphicsLayer { alpha = 1f - 0.3f * warn }, contentAlignment = Alignment.Center) {
    // off: #161618 with a 2 px #3A321C ring; on: the Leuchtring; warn: a dashed 2 px #FB923C frame at 70 %
    Canvas(Modifier.matchParentSize()) {
      val w = 2.dp.toPx()
      val r = size.width / 2f
      drawCircle(C.surface)
      drawCircle(C.fieldBorder, radius = r - w / 2, style = Stroke(w), alpha = (1f - on) * (1f - warn))
      drawRoundRect(
        C.warning, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(r - w / 2),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * w, 3 * w))), alpha = warn
      )
    }
    if (on > 0f) LeuchtRing(44.dp, Modifier.graphicsLayer { alpha = on })
    SgIconView(if (s.kind == StationKind.LAPTOP) SgIcons.laptop else SgIcons.server, 22.dp, iconColor, 1.75f)
  }
}

@Composable
private fun TorDisc(look: StationLook) {
  val color by animateColorAsState(
    when (look) {
      StationLook.DIMMED -> C.ringGround
      StationLook.ON -> C.gold
      else -> C.goldDim
    },
    tween(300, easing = SgEasing.Ease)
  )
  val scale by animateFloatAsState(if (look == StationLook.ON) 1.12f else 1f, tween(300, easing = SgEasing.Pop))
  Canvas(Modifier.padding(vertical = 14.dp).size(16.dp).graphicsLayer { scaleX = scale; scaleY = scale }) {
    // box-shadow: 0 0 0 5px #161618
    drawCircle(C.surface, radius = size.width / 2f + 5.dp.toPx())
    drawCircle(color)
  }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, style = SgType.inter(12, 16, color = C.textSecondary, align = TextAlign.Start, letterSpacing = 0.6.sp), modifier = Modifier.padding(start = 14.dp))
    SgCard(Modifier.fillMaxWidth(), radius = 14.dp, content = content)
  }
}

@Composable
private fun RowDivider() {
  Box(Modifier.padding(start = 16.dp)) { SgDivider(C.rowDivider) }
}

@Composable
private fun ValueRow(label: String, value: @Composable () -> Unit) {
  Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(label, style = SgType.inter(16, 22, FontWeight.Medium, align = TextAlign.Start), modifier = Modifier.weight(1f))
    value()
  }
}

@Composable
private fun TwoLineRow(title: String, note: String, noteEllipsis: Boolean = false, end: @Composable () -> Unit) {
  Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = SgType.inter(16, 22, FontWeight.Medium, align = TextAlign.Start))
      Text(note, style = SgType.inter(12, 16, color = C.textSecondary, align = TextAlign.Start), maxLines = if (noteEllipsis) 1 else Int.MAX_VALUE, overflow = if (noteEllipsis) TextOverflow.Ellipsis else TextOverflow.Clip)
    }
    end()
  }
}

@Composable
private fun LockedValue(text: String) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(text, style = SgType.inter(14, 18, FontWeight.SemiBold))
    val lock = t(S.sg_act_lock)
    Box(Modifier.semantics { contentDescription = lock; role = Role.Image }) { SgIconView(SgIcons.lock, 16.dp, C.gold, 1.75f) }
  }
}

@Composable
private fun NetSection(page: ConnectionPage, actions: ConnectionPageActions) {
  Section(t(S.sg_conn_section_net)) {
    when (page.netRow) {
      NetRow.TOR_REQUIRED -> ValueRow(t(S.sg_conn_net_mode)) { LockedValue(t(S.sg_act_mReq)) }
      NetRow.DIRECT -> ValueRow(t(S.sg_conn_net_mode)) { LockedValue(t(S.sg_act_mDir)) }
      NetRow.TOR_OPTIONAL -> TwoLineRow(t(S.sg_conn_tor_switch), t(S.sg_conn_tor_switch_note)) {
        TorSwitch(page.torSwitchOn, t(S.sg_conn_tor_switch), actions.switchTor)
      }
    }
    if (page.torStatus != null) {
      RowDivider()
      TwoLineRow(t(S.sg_conn_tor_row), t(S.sg_conn_tor_row_note)) { StatusText(page.torStatus) }
    }
  }
}

/** The switch: 51 x 31, gold when on, `#232326` when off; the knob 27 px moves 20 px in 320 ms. */
@Composable
private fun TorSwitch(on: Boolean, label: String, onClick: () -> Unit) {
  val track by animateColorAsState(if (on) C.gold else C.divider, tween(220, easing = SgEasing.Ease))
  val x by animateFloatAsState(if (on) 20f else 0f, tween(320, easing = SgEasing.Pop))
  Box(
    Modifier
      .size(51.dp, 31.dp)
      .clip(CircleShape)
      .background(track)
      .pointerHoverIcon(PointerIcon.Hand)
      .clickable(role = Role.Switch, onClick = onClick)
      .semantics { contentDescription = label; toggleableState = androidx.compose.ui.state.ToggleableState(on) }
  ) {
    Box(Modifier.offset(x = 2.dp, y = 2.dp).graphicsLayer { translationX = x * density }) {
      SgBoxShadow(CircleShape, SgColors.rgba(0, 0, 0, .35f), offsetY = 2.dp, blur = 6.dp)
      Box(Modifier.size(27.dp).clip(CircleShape).background(C.text))
    }
  }
}

@Composable
private fun StatusText(status: CheckStatus) {
  val (res, color) = when (status) {
    CheckStatus.NOT_CHECKED -> S.sg_conn_not_checked to C.textSecondary
    CheckStatus.CHECKING -> S.sg_conn_checking to C.textSecondary
    CheckStatus.REACHABLE -> S.sg_conn_reachable to C.text
    CheckStatus.UNREACHABLE -> S.sg_conn_unreachable to C.warning
  }
  Text(t(res), style = SgType.inter(14, 18, FontWeight.SemiBold, color))
}

@Composable
private fun ServerSection(page: ConnectionPage, reduced: Boolean) {
  Section(t(S.sg_conn_section_servers)) {
    page.servers.forEachIndexed { i, server ->
      if (i > 0) RowDivider()
      TwoLineRow(t(if (server.kind == ServerKind.MESSAGES) S.sg_conn_server_messages else S.sg_conn_server_files), server.host, noteEllipsis = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (server.status == CheckStatus.REACHABLE) {
            val pop = remember { Animatable(if (reduced) 1f else 0f) }
            LaunchedEffect(Unit) { if (!reduced) pop.animateTo(1f, tween(420, easing = SgEasing.Pop)) }
            SgIconView(SgIcons.check, 16.dp, C.gold, 2f, Modifier.graphicsLayer {
              val s = 0.6f + 0.4f * pop.value
              scaleX = s; scaleY = s; alpha = pop.value.coerceIn(0f, 1f)
            })
          }
          StatusText(server.status)
        }
      }
    }
  }
}

/** The ring in the plate while testing: r 9 on `#232326`, a `#5C5C62` stroke that draws itself once in 1800 ms. */
@Composable
private fun TestRing(reduced: Boolean) {
  val p = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) p.animateTo(1f, tween(1800, easing = SgEasing.Glide)) }
  Canvas(Modifier.size(18.dp)) {
    val k = size.width / 24f
    val r = 9f * k
    val w = 2.5f * k
    drawCircle(C.divider, radius = r, style = Stroke(w))
    // stroke-dasharray 57 on a circumference of 2 pi 9 (56.5): the whole circle is one dash
    val sweep = (360f * 57f / (2f * kotlin.math.PI.toFloat() * 9f) * p.value).coerceAtMost(360f)
    if (sweep > 0f) rotate(-90f) {
      drawArc(C.disabled, 0f, sweep, false, topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r), style = Stroke(w, cap = StrokeCap.Round))
    }
  }
}

/** The warning before leaving Tor: the dim, the card and its two buttons; Esc and the dim keep Tor. */
@Composable
private fun LeaveTorDialog(reduced: Boolean, actions: ConnectionPageActions) {
  val fade = remember { Animatable(if (reduced) 1f else 0f) }
  val rise = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) fade.animateTo(1f, tween(220, easing = SgEasing.Ease)) }
  LaunchedEffect(Unit) { if (!reduced) rise.animateTo(1f, tween(380, easing = SgEasing.Enter)) }
  val focus = remember { FocusRequester() }
  Box(
    Modifier
      .fillMaxSize()
      .graphicsLayer { alpha = fade.value }
      .background(SgColors.rgba(5, 5, 6, .72f))
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = actions.keepTor)
      .focusRequester(focus)
      .focusable()
      .onPreviewKeyEvent {
        // the window closes the settings on Esc's key-up, so the dialog takes both and closes on the key-up
        if (it.key != Key.Escape) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyUp) actions.keepTor()
        true
      }
      .padding(24.dp),
    contentAlignment = Alignment.Center
  ) {
    Box(
      Modifier
        .widthIn(max = 440.dp)
        .fillMaxWidth()
        .graphicsLayer {
          alpha = rise.value
          translationY = (1f - rise.value) * 24.dp.toPx()
          val s = 0.97f + 0.03f * rise.value
          scaleX = s; scaleY = s
        }
        .semantics { liveRegion = LiveRegionMode.Assertive }
    ) {
      SgBoxShadow(RoundedCornerShape(22.dp), SgColors.rgba(0, 0, 0, .55f), offsetY = (-12).dp, blur = 48.dp)
      Column(
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(22.dp))
          .background(C.surface)
          .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
          .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(SgColors.rgba(251, 146, 60, .12f)), contentAlignment = Alignment.Center) {
          SgIconView(SgIcons.warning, 24.dp, C.warning, 1.75f)
        }
        BalancedText(t(S.sg_conn_dialog_title), SgType.title(22, 28), Modifier.fillMaxWidth().semantics { heading() })
        BalancedText(t(S.sg_conn_dialog_body), SgType.inter(14, 20, color = C.textSecondary), Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          OutlinedPill(t(S.sg_conn_dialog_leave), actions.leaveTor, Modifier.weight(1f))
          ContinuePlate(
            label = t(S.sg_conn_dialog_keep), enabled = true, arrow = false, onClick = actions.keepTor,
            modifier = Modifier.weight(1f).height(56.dp), pressScale = 0.96f, pressWhenDisabled = false,
          )
        }
      }
    }
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

/** "Ohne Tor": 56 px pill with a 2 px `#FB923C` frame, its text in `#FB923C`; hover rgba(251,146,60,.08). */
@Composable
private fun OutlinedPill(label: String, onClick: () -> Unit, modifier: Modifier) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val bg by animateColorAsState(if (hovered) SgColors.rgba(251, 146, 60, .08f) else SgColors.rgba(251, 146, 60, 0f), tween(200, easing = SgEasing.Ease))
  Box(
    modifier
      .height(56.dp)
      .clip(CircleShape)
      .background(bg)
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(C.warning, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius((size.height - w) / 2), style = Stroke(w))
      }
      .hoverable(interaction)
      .pointerHoverIcon(PointerIcon.Hand)
      .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center
  ) {
    Text(label, style = SgType.inter(16, 20, FontWeight.SemiBold, C.warning))
  }
}
