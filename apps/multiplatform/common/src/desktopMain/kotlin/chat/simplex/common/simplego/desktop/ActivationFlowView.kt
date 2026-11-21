package chat.simplex.common.simplego.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.*
import chat.simplex.common.platform.desktopOnExternalDrag
import chat.simplex.common.ui.theme.Inter
import chat.simplex.common.ui.theme.SpaceGrotesk
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.painterResource
import kotlinx.coroutines.delay
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import java.io.File
import java.util.Locale

/** The colours of the approved design (SimpleGo design system), dark only. */
internal object SimpleGoColors {
  val background = Color(0xFF0A0A0B)
  val surface = Color(0xFF161618)
  val sheet = Color(0xFF0F0F11)
  val tileBorder = Color(0xFF232326)
  val line = Color(0xFF1E1E21)
  val routeLine = Color(0xFF3A321C)
  val disc = Color(0xFF2A2416)
  val goldDone = Color(0xFF8C6D1F)
  val gold = Color(0xFFD4AF37)
  val goldLight = Color(0xFFFFF3C4)
  val onGold = Color(0xFF0A0A0B)
  val text = Color(0xFFF2F2F2)
  val textSecondary = Color(0xFF9C9CA3)
  val textSecondaryStrong = Color(0xFFB4B4BA)
  val warning = Color(0xFFFB923C)
}

private val C = SimpleGoColors
private val TileRadius = 14.dp
private val CardRadius = 22.dp
private val EaseEnter = CubicBezierEasing(0.2f, 0.85f, 0.25f, 1f)
private val EasePress = CubicBezierEasing(0.3f, 1.4f, 0.5f, 1f)
private val EasePop = CubicBezierEasing(0.3f, 1.35f, 0.5f, 1f)
private val EaseRun = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

private val LocalLanguage = staticCompositionLocalOf { "de" }
private val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
private fun t(res: StringResource): String {
  val lang = LocalLanguage.current
  return remember(res, lang) { res.localized(Locale.forLanguageTag(lang)) }
}

private fun titleStyle(size: Int = 30, line: Int = 36) =
  TextStyle(fontFamily = SpaceGrotesk, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight.SemiBold, color = C.text, textAlign = TextAlign.Center)

private fun inter(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, color: Color = C.text, align: TextAlign = TextAlign.Center) =
  TextStyle(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, color = color, textAlign = align)

/**
 * SimpleGo: the activation at first start as on the approved canvas "SimpleGo Desktop Aktivierung"
 * (Briefing Desktop 08, section 2): frame with the breathing glow, step dots and the language
 * switch, the mark with its ring, the step content and the one gold button.
 */
@Composable
fun ActivationFlowView(
  flow: ActivationFlow,
  language: String,
  reducedMotion: Boolean,
  setLanguage: (String) -> Unit,
  chooseFile: () -> Unit,
  takeFile: (File) -> Unit,
) {
  val step = flow.step
  val rootFocus = remember { FocusRequester() }
  CompositionLocalProvider(LocalLanguage provides language, LocalReducedMotion provides reducedMotion) {
    val primary = primaryAction(flow, chooseFile)
    Box(
      Modifier
        .fillMaxSize()
        .background(C.background)
        .focusRequester(rootFocus)
        .focusable()
        .onPreviewKeyEvent {
          if ((it.key == Key.Enter || it.key == Key.NumPadEnter) && it.type == KeyEventType.KeyDown && primary.enabled) {
            primary.onClick()
            true
          } else false
        }
    ) {
      BreathingGlow()
      Column(Modifier.fillMaxSize()) {
        TopBar(step.dot, language, setLanguage)
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
          Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            MarkWithRing(flow.busy)
            Spacer(Modifier.height(32.dp))
            StepContent(flow, chooseFile, takeFile)
          }
        }
        Box(Modifier.height(136.dp).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
          MainButton(primary.label, primary.enabled, primary.onClick)
        }
      }
    }
    LaunchedEffect(step) {
      if (step != ActivationStep.CODE && step != ActivationStep.NAME) rootFocus.requestFocus()
    }
  }
}

private class Primary(val label: String, val enabled: Boolean, val onClick: () -> Unit)

@Composable
private fun primaryAction(flow: ActivationFlow, chooseFile: () -> Unit): Primary = when (flow.step) {
  ActivationStep.FILE -> Primary(t(MRdesktopMain.strings.sg_act_choose_file), flow.canChooseFile(), chooseFile)
  ActivationStep.CHECKING -> Primary(t(MRdesktopMain.strings.sg_act_checking), false) {}
  ActivationStep.REFUSED -> Primary(t(MRdesktopMain.strings.sg_act_choose_other_file), flow.canChooseFile(), chooseFile)
  ActivationStep.CODE -> Primary(
    when {
      flow.busy -> t(MRdesktopMain.strings.sg_act_checking)
      flow.coolingDown -> t(MRdesktopMain.strings.sg_act_one_moment)
      else -> t(MRdesktopMain.strings.sg_act_activate)
    },
    flow.canActivate()
  ) { flow.activate() }
  ActivationStep.ACTIVATED -> Primary(t(MRdesktopMain.strings.sg_act_continue), !flow.busy) { flow.continueAfterActivated() }
  ActivationStep.NAME -> Primary(t(MRdesktopMain.strings.sg_act_start), flow.canStart()) { flow.startSimpleGo() }
  ActivationStep.READY -> Primary(t(MRdesktopMain.strings.sg_act_go_to_chats), true) { flow.goToChats() }
  ActivationStep.APPLY_FAILED -> Primary(t(MRdesktopMain.strings.sg_act_try_again), !flow.busy) { flow.retryApply() }
}

@Composable
private fun BreathingGlow() {
  val reduced = LocalReducedMotion.current
  val alpha = if (reduced) 0.6f else {
    val transition = rememberInfiniteTransition()
    transition.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(1300, easing = EaseInOut), RepeatMode.Reverse)).value
  }
  Canvas(Modifier.fillMaxSize()) {
    val radius = 360.dp.toPx()
    val center = Offset(size.width / 2, size.height * 0.38f)
    drawCircle(
      Brush.radialGradient(listOf(C.gold.copy(alpha = 0.10f), C.gold.copy(alpha = 0f)), center = center, radius = radius),
      radius = radius, center = center, alpha = alpha
    )
  }
}

@Composable
private fun TopBar(currentDot: Int?, language: String, setLanguage: (String) -> Unit) {
  Row(Modifier.height(88.dp).fillMaxWidth().padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically) {
    Spacer(Modifier.width(96.dp))
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
      if (currentDot != null) StepDots(currentDot)
    }
    Row(Modifier.width(96.dp), horizontalArrangement = Arrangement.End) {
      LanguageSwitch(language, setLanguage)
    }
  }
}

@Composable
private fun StepDots(current: Int) {
  val label = t(MRdesktopMain.strings.sg_act_steps)
  Row(Modifier.semantics { contentDescription = "$label ${current + 1}/4" }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (i in 0 until 4) {
      val width by animateDpAsState(if (i == current) 24.dp else 6.dp, tween(380, easing = EaseEnter))
      val color by animateColorAsState(
        when {
          i == current -> C.gold
          i < current -> C.goldDone
          else -> C.disc
        },
        tween(300)
      )
      Box(Modifier.size(width, 6.dp).clip(CircleShape).background(color))
    }
  }
}

@Composable
private fun LanguageSwitch(language: String, setLanguage: (String) -> Unit) {
  val label = t(MRdesktopMain.strings.sg_act_language)
  Row(
    Modifier
      .semantics { contentDescription = label }
      .clip(CircleShape)
      .background(C.surface)
      .border(1.dp, C.tileBorder, CircleShape)
      .padding(3.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    for ((code, text) in listOf("de" to "DE", "en" to "EN")) {
      val selected = language == code
      val bg by animateColorAsState(if (selected) C.gold else Color.Transparent, tween(220))
      val fg by animateColorAsState(if (selected) C.onGold else C.textSecondaryStrong, tween(220))
      Box(
        Modifier
          .height(30.dp)
          .widthIn(min = 40.dp)
          .clip(CircleShape)
          .background(bg)
          .clickable(role = Role.Button) { if (!selected) setLanguage(code) }
          .semantics { this.selected = selected }
          .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(text, style = inter(12, 16, FontWeight.SemiBold, fg))
      }
    }
  }
}

@Composable
private fun MarkWithRing(busy: Boolean) {
  val reduced = LocalReducedMotion.current
  Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
    if (busy) {
      val rotation = if (reduced) 0f else {
        val transition = rememberInfiniteTransition()
        transition.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing))).value
      }
      Canvas(Modifier.fillMaxSize()) {
        val unit = size.width / 104f
        val radius = 49f * unit
        val stroke = 3f * unit
        drawCircle(C.disc, radius = radius, style = Stroke(stroke))
        // dash 80 of a circumference of about 308 (2 pi 49), as on the canvas
        val sweep = 80f / (2f * Math.PI.toFloat() * 49f) * 360f
        rotate(rotation) {
          drawArc(
            C.gold, startAngle = 0f, sweepAngle = sweep, useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2, radius * 2),
            style = Stroke(stroke, cap = StrokeCap.Round)
          )
        }
      }
    }
    Image(painterResource(MRdesktopMain.images.simplego_mark), "SimpleGo", Modifier.size(72.dp))
  }
}

@Composable
private fun StepContent(flow: ActivationFlow, chooseFile: () -> Unit, takeFile: (File) -> Unit) {
  val reduced = LocalReducedMotion.current
  val rise = with(LocalDensity.current) { 18.dp.roundToPx() }
  AnimatedContent(
    targetState = flow.step,
    transitionSpec = {
      if (reduced) {
        fadeIn(tween(150)) togetherWith fadeOut(tween(150))
      } else {
        // spring-open: settles without overshoot
        (fadeIn(tween(300, easing = EaseEnter)) +
          slideInVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) { rise } +
          scaleIn(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow), initialScale = 0.985f)) togetherWith ExitTransition.None
      }
    },
    contentAlignment = Alignment.Center
  ) { step ->
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
      when (step) {
        ActivationStep.FILE -> {
          Heading(t(MRdesktopMain.strings.sg_act_activate_title), t(MRdesktopMain.strings.sg_act_activate_body))
          Spacer(Modifier.height(24.dp))
          DropArea(flow.canChooseFile(), chooseFile, takeFile)
        }
        ActivationStep.CHECKING -> {
          Heading(t(MRdesktopMain.strings.sg_act_activate_title), t(MRdesktopMain.strings.sg_act_checking_origin))
          Spacer(Modifier.height(24.dp))
          FileCard(flow.file?.name ?: "", t(MRdesktopMain.strings.sg_act_checking_origin))
        }
        ActivationStep.REFUSED -> {
          Heading(t(MRdesktopMain.strings.sg_act_activate_title), t(MRdesktopMain.strings.sg_act_activate_body))
          Spacer(Modifier.height(24.dp))
          Shaking(flow.shakes, onAppear = true) {
            WarningCard(t(MRdesktopMain.strings.sg_act_refused_title), t(MRdesktopMain.strings.sg_act_refused_body))
          }
        }
        ActivationStep.CODE -> CodeStep(flow)
        ActivationStep.ACTIVATED -> {
          Heading(t(MRdesktopMain.strings.sg_act_activated_title), t(MRdesktopMain.strings.sg_act_activated_body))
          Spacer(Modifier.height(24.dp))
          flow.summary?.let { RouteCard(it) }
        }
        ActivationStep.NAME -> NameStep(flow)
        ActivationStep.READY -> Heading(String.format(t(MRdesktopMain.strings.sg_act_welcome), flow.readyName), t(MRdesktopMain.strings.sg_act_ready_body))
        ActivationStep.APPLY_FAILED -> {
          Heading(t(MRdesktopMain.strings.sg_act_activate_title), null)
          Spacer(Modifier.height(24.dp))
          Shaking(0, onAppear = true) {
            WarningCard(t(MRdesktopMain.strings.sg_act_apply_failed_title), t(MRdesktopMain.strings.sg_act_apply_failed_body))
          }
        }
      }
    }
  }
}

@Composable
private fun Heading(title: String, body: String?) {
  Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(title, style = titleStyle(), modifier = Modifier.semantics { heading() })
    if (body != null) Text(body, style = inter(14, 20, color = C.textSecondary))
  }
}

@Composable
private fun DropArea(enabled: Boolean, chooseFile: () -> Unit, takeFile: (File) -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val border by animateColorAsState(if (hovered) C.routeLine else C.tileBorder, tween(220))
  val shape = RoundedCornerShape(CardRadius)
  Column(
    Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(C.surface)
      .drawBehind {
        val w = 1.dp.toPx()
        drawRoundRect(
          border, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
          cornerRadius = CornerRadius(CardRadius.toPx() - w / 2),
          style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
        )
      }
      .hoverable(interaction)
      .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = chooseFile)
      .desktopOnExternalDrag(enabled = enabled, onFiles = { files -> files.firstOrNull()?.let(takeFile) }, onImage = {}, onText = {})
      .padding(horizontal = 24.dp, vertical = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Disc(56.dp, C.disc) { LineIcon(Icons.upload, C.gold, 24.dp) }
    Text(t(MRdesktopMain.strings.sg_act_drop_title), style = inter(16, 22, FontWeight.SemiBold))
    Text(t(MRdesktopMain.strings.sg_act_drop_caption), style = inter(12, 16, color = C.textSecondary))
  }
}

@Composable
private fun Card(borderColor: Color, padding: PaddingValues, content: @Composable RowScope.() -> Unit) {
  val shape = RoundedCornerShape(CardRadius)
  Row(
    Modifier.fillMaxWidth().clip(shape).background(C.surface).border(1.dp, borderColor, shape).padding(padding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    content = content
  )
}

@Composable
private fun FileCard(name: String, caption: String) {
  Card(C.tileBorder, PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
    Disc(44.dp, C.disc) { LineIcon(Icons.document, C.gold, 24.dp) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(name, style = inter(16, 22, FontWeight.SemiBold, align = TextAlign.Start), maxLines = 1)
      Text(caption, style = inter(12, 16, color = C.textSecondary, align = TextAlign.Start))
    }
  }
}

@Composable
private fun WarningCard(title: String, body: String) {
  Box(Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
    Card(C.warning, PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
      Disc(44.dp, C.warning.copy(alpha = 0.12f)) { LineIcon(Icons.warning, C.warning, 24.dp) }
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = inter(16, 22, FontWeight.SemiBold, align = TextAlign.Start))
        Text(body, style = inter(14, 20, color = C.textSecondary, align = TextAlign.Start))
      }
    }
  }
}

/** Shakes once (2, 4 and 8 px): when it appears if [onAppear], and whenever [trigger] changes later. */
@Composable
private fun Shaking(trigger: Int, onAppear: Boolean, content: @Composable () -> Unit) {
  val reduced = LocalReducedMotion.current
  val offset = remember { Animatable(0f) }
  val first = remember { trigger }
  LaunchedEffect(trigger) {
    if (reduced || (trigger == first && !onAppear)) return@LaunchedEffect
    offset.snapTo(0f)
    offset.animateTo(0f, keyframes {
      durationMillis = 420
      -2f at 42; 4f at 84; -8f at 126; 8f at 168; -8f at 210; 8f at 252; -8f at 294; 4f at 336; -2f at 378
    })
  }
  Box(Modifier.offset(x = offset.value.dp)) { content() }
}

@Composable
private fun CodeStep(flow: ActivationFlow) {
  Heading(t(MRdesktopMain.strings.sg_act_code_title), t(MRdesktopMain.strings.sg_act_code_body))
  Spacer(Modifier.height(24.dp))
  VerifiedFileCard(if (flow.file?.preinstalled == true) t(MRdesktopMain.strings.sg_act_preinstalled) else flow.file?.name ?: "")
  Spacer(Modifier.height(24.dp))
  val focus = remember { FocusRequester() }
  Shaking(flow.shakes, onAppear = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        t(MRdesktopMain.strings.sg_act_code_label),
        style = inter(14, 18, FontWeight.SemiBold, C.textSecondaryStrong, TextAlign.Start),
        modifier = Modifier.fillMaxWidth()
      )
      Field(
        value = flow.code,
        onChange = flow::onCodeChange,
        height = 64.dp,
        placeholder = "482917 + 305186",
        textStyle = TextStyle(
          fontFamily = SpaceGrotesk, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.06.em,
          textAlign = TextAlign.Center, fontFeatureSettings = "tnum", color = C.text
        ),
        focus = focus,
        label = t(MRdesktopMain.strings.sg_act_code_label),
      )
      if (flow.wrongCode) {
        Text(
          t(MRdesktopMain.strings.sg_act_code_wrong), style = inter(14, 20, color = C.warning),
          modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive }
        )
      } else {
        Text(t(MRdesktopMain.strings.sg_act_code_hint), style = inter(12, 16, color = C.textSecondary), modifier = Modifier.fillMaxWidth())
      }
    }
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun VerifiedFileCard(name: String) {
  val reduced = LocalReducedMotion.current
  val pop = remember { Animatable(if (reduced) 1f else 0f) }
  val draw = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) {
    if (reduced) return@LaunchedEffect
    pop.animateTo(1f, tween(520, easing = EasePop))
  }
  LaunchedEffect(Unit) {
    if (reduced) return@LaunchedEffect
    delay(80)
    draw.animateTo(1f, tween(420, easing = EaseEnter))
  }
  Card(C.tileBorder, PaddingValues(horizontal = 20.dp, vertical = 14.dp)) {
    Box(
      Modifier.size(36.dp).graphicsLayer {
        val s = 0.6f + 0.4f * pop.value
        scaleX = s; scaleY = s; alpha = pop.value.coerceIn(0f, 1f)
      }.clip(CircleShape).background(C.disc),
      contentAlignment = Alignment.Center
    ) {
      Canvas(Modifier.size(20.dp)) {
        val path = PathParser().parsePathString("M5 12.5 10 17.5 19 7.5").toPath()
        val measure = PathMeasure().apply { setPath(path, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * draw.value, part, true)
        scale(size.width / 24f, pivot = Offset.Zero) {
          drawPath(part, C.gold, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(name, style = inter(14, 18, FontWeight.SemiBold, align = TextAlign.Start), maxLines = 1)
      Text(t(MRdesktopMain.strings.sg_act_issued_by), style = inter(12, 16, color = C.textSecondary, align = TextAlign.Start))
    }
  }
}

@Composable
private fun Field(
  value: String,
  onChange: (String) -> Unit,
  height: Dp,
  placeholder: String,
  textStyle: TextStyle,
  focus: FocusRequester,
  label: String,
) {
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  val border by animateColorAsState(if (focused) C.gold else C.tileBorder, tween(200))
  val ring by animateFloatAsState(if (focused) 1f else 0f, tween(200))
  val shape = RoundedCornerShape(TileRadius)
  // The text is always shown with the cursor at its end, so formatting while typing cannot move it
  val fieldValue = TextFieldValue(value, TextRange(value.length))
  BasicTextField(
    value = fieldValue,
    onValueChange = { onChange(it.text) },
    singleLine = true,
    textStyle = textStyle,
    cursorBrush = SolidColor(C.gold),
    interactionSource = interaction,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
    modifier = Modifier
      .fillMaxWidth()
      .height(height)
      .focusRequester(focus)
      .semantics { contentDescription = label }
      .drawBehind {
        // the 4 px focus ring outside the field, as the canvas' box-shadow
        if (ring > 0f) {
          val spread = 4.dp.toPx()
          drawRoundRect(
            C.gold.copy(alpha = 0.14f * ring), topLeft = Offset(-spread, -spread),
            size = Size(size.width + spread * 2, size.height + spread * 2), cornerRadius = CornerRadius(TileRadius.toPx() + spread)
          )
        }
      }
      .clip(shape)
      .background(C.sheet)
      .border(1.dp, border, shape),
    decorationBox = { inner ->
      Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        if (value.isEmpty()) Text(placeholder, style = textStyle.copy(color = C.textSecondary), modifier = Modifier.fillMaxWidth())
        inner()
      }
    }
  )
}

@Composable
private fun NameStep(flow: ActivationFlow) {
  Heading(t(MRdesktopMain.strings.sg_act_name_title), t(MRdesktopMain.strings.sg_act_name_body))
  Spacer(Modifier.height(24.dp))
  val focus = remember { FocusRequester() }
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      t(MRdesktopMain.strings.sg_act_name_label),
      style = inter(14, 18, FontWeight.SemiBold, C.textSecondaryStrong, TextAlign.Start),
      modifier = Modifier.fillMaxWidth()
    )
    Field(
      value = flow.name,
      onChange = flow::onNameChange,
      height = 56.dp,
      placeholder = t(MRdesktopMain.strings.sg_act_name_placeholder),
      textStyle = inter(17, 22, FontWeight.Medium),
      focus = focus,
      label = t(MRdesktopMain.strings.sg_act_name_label),
    )
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun RouteCard(summary: ActivationSummary) {
  val shape = RoundedCornerShape(CardRadius)
  Column(
    Modifier.fillMaxWidth().clip(shape).background(C.surface).border(1.dp, C.tileBorder, shape)
      .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)
  ) {
    Route(tor = summary.networkMode != NetworkMode.DIRECT)
    Spacer(Modifier.height(16.dp))
    val mode = when (summary.networkMode) {
      NetworkMode.TOR_REQUIRED -> t(MRdesktopMain.strings.sg_act_mode_tor_required)
      NetworkMode.TOR_OPTIONAL -> t(MRdesktopMain.strings.sg_act_mode_tor_optional)
      NetworkMode.DIRECT -> t(MRdesktopMain.strings.sg_act_mode_direct)
    }
    SummaryRow(t(MRdesktopMain.strings.sg_act_row_connection), mode, locked = summary.networkMode == NetworkMode.TOR_REQUIRED)
    SummaryRow(t(MRdesktopMain.strings.sg_act_row_servers), String.format(t(MRdesktopMain.strings.sg_act_own_servers), summary.serverCount), locked = false)
    SummaryRow(t(MRdesktopMain.strings.sg_act_row_support), t(MRdesktopMain.strings.sg_act_support_request_sent), locked = false)
  }
}

@Composable
private fun SummaryRow(label: String, value: String, locked: Boolean) {
  Column(Modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      Text(label, style = inter(14, 20, color = C.textSecondary, align = TextAlign.Start), modifier = Modifier.weight(1f))
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(value, style = inter(14, 18, FontWeight.SemiBold, align = TextAlign.End))
        if (locked) {
          val fixed = t(MRdesktopMain.strings.sg_act_fixed_setting)
          Box(Modifier.semantics { contentDescription = fixed; role = Role.Image }) { LineIcon(Icons.lock, C.gold, 16.dp) }
        }
      }
    }
  }
}

@Composable
private fun Route(tor: Boolean) {
  val reduced = LocalReducedMotion.current
  val pop = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) pop.animateTo(1f, tween(520, easing = EasePop)) }
  val run = if (reduced) null else {
    val transition = rememberInfiniteTransition()
    transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = EaseRun))).value
  }
  val stations = if (tor) 5 else 2
  Box(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 8.dp)) {
    // the line joins the station centres (22 px from each end, 21 px from the top), with the running light
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
      val start = 22.dp.toPx()
      val end = size.width - 22.dp.toPx()
      val y = 22.dp.toPx()
      drawLine(C.routeLine, Offset(start, y), Offset(end, y), strokeWidth = 2.dp.toPx())
      if (run != null) {
        val a = when {
          run < 0.08f -> run / 0.08f
          run > 0.92f -> (1f - run) / 0.08f
          else -> 1f
        }
        val p = Offset(start + (end - start) * run, y)
        drawCircle(
          Brush.radialGradient(listOf(C.goldLight.copy(alpha = 0.9f * a), C.goldLight.copy(alpha = 0f)), center = p, radius = 12.dp.toPx()),
          radius = 12.dp.toPx(), center = p
        )
        drawCircle(C.goldLight.copy(alpha = a), radius = 4.dp.toPx(), center = p)
      }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      for (i in 0 until stations) {
        val endStation = i == 0 || i == stations - 1
        Column(Modifier.width(44.dp).graphicsLayer {
          val s = 0.6f + 0.4f * pop.value
          scaleX = s; scaleY = s; alpha = pop.value.coerceIn(0f, 1f)
        }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
          if (endStation) {
            Box(
              Modifier.size(44.dp).clip(CircleShape).background(C.disc).border(1.dp, C.routeLine, CircleShape),
              contentAlignment = Alignment.Center
            ) { LineIcon(if (i == 0) Icons.laptop else Icons.server, C.gold, 22.dp) }
          } else {
            // 16 px gold dot with a 5 px ring in the card's colour around it, centred on the line
            Canvas(Modifier.padding(vertical = 14.dp).size(16.dp)) {
              drawCircle(C.surface, radius = size.width / 2 + 5.dp.toPx())
              drawCircle(C.gold, radius = size.width / 2)
            }
          }
          val label = when {
            i == 0 -> t(MRdesktopMain.strings.sg_act_node_laptop)
            i == stations - 1 -> t(MRdesktopMain.strings.sg_act_node_server)
            i == 2 -> t(MRdesktopMain.strings.sg_act_node_tor)
            else -> ""
          }
          Text(label, style = inter(12, 16, color = C.textSecondary), maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true))
        }
      }
    }
  }
}

@Composable
private fun Disc(size: Dp, color: Color, content: @Composable () -> Unit) {
  Box(Modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) { content() }
}

/** The design's line icons, 24 unit view box, stroke 1.75 with round caps and joins. */
private class LineIconData(val paths: List<String>, val rects: List<FloatArray> = emptyList())

private object Icons {
  val upload = LineIconData(listOf("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5", "M12 17v-6", "M9.5 13.5 12 11l2.5 2.5"))
  val document = LineIconData(listOf("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5"))
  val warning = LineIconData(listOf("M12 3 2.5 20h19z", "M12 10v4.5", "M12 17.5v.01"))
  val laptop = LineIconData(listOf("M2 19h20"), listOf(floatArrayOf(4f, 5f, 16f, 11f, 1.5f)))
  val server = LineIconData(listOf("M8 7.5h.01", "M8 16.5h.01"), listOf(floatArrayOf(4f, 4f, 16f, 7f, 1.5f), floatArrayOf(4f, 13f, 16f, 7f, 1.5f)))
  val lock = LineIconData(listOf("M8 11V8a4 4 0 0 1 8 0v3"), listOf(floatArrayOf(5f, 11f, 14f, 10f, 2f)))
}

@Composable
private fun LineIcon(icon: LineIconData, color: Color, size: Dp) {
  val paths = remember(icon) { icon.paths.map { PathParser().parsePathString(it).toPath() } }
  Canvas(Modifier.size(size)) {
    scale(this.size.width / 24f, pivot = Offset.Zero) {
      val stroke = Stroke(1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)
      icon.rects.forEach { (x, y, w, h, r) ->
        drawRoundRect(color, topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(r), style = stroke)
      }
      paths.forEach { drawPath(it, color, style = stroke) }
    }
  }
}

@Composable
private fun MainButton(label: String, enabled: Boolean, onClick: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed && enabled) 0.96f else 1f, tween(200, easing = EasePress))
  val glow by animateFloatAsState(if (hovered && enabled) 1f else 0f, tween(240))
  val alpha by animateFloatAsState(if (enabled) 1f else 0.55f, tween(200))
  val shape = RoundedCornerShape(TileRadius)
  Box(
    Modifier
      .size(360.dp, 56.dp)
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .drawBehind { if (glow > 0f) goldGlow(glow) }
      .alpha(alpha)
      .clip(shape)
      .background(C.gold)
      .hoverable(interaction)
      .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center
  ) {
    Text(label, style = TextStyle(fontFamily = SpaceGrotesk, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = C.onGold))
  }
}

// shadow-gold-glow of the canvas: 0 10px 32px rgba(212,175,55,0.35)
private fun DrawScope.goldGlow(strength: Float) {
  drawIntoCanvas { canvas ->
    val paint = Paint().apply { color = C.gold.copy(alpha = 0.35f * strength) }
    paint.asFrameworkPaint().maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 16.dp.toPx())
    val r = TileRadius.toPx()
    canvas.drawRoundRect(0f, 10.dp.toPx(), size.width, size.height + 10.dp.toPx(), r, r, paint)
  }
}
