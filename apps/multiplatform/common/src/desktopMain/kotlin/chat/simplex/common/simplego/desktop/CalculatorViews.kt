package chat.simplex.common.simplego.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import chat.simplex.common.simplego.ui.*
import chat.simplex.common.simplego.unlock.CalculatorCode
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlin.math.min

private val C = SgColors
private val S = MRdesktopMain.strings

/** The colours of calculator-desktop-v2.dc.html that the shared design does not name. */
internal object CalcColors {
  val Section = Color(0xFF111113)
  val Key = Color(0xFF1C1C1F)
  val KeyFn = Color(0xFF2A2A2D)
  val Row = Color(0xFF1A1A1D)
  val Expr = Color(0xFF7A7A82)
  val Function = Color(0xFFE4E4E8)
  val BarOff = Color(0xFF2A2A2E)
  val FlashGround = Color(0xFF1A160C)
  val Dim = Color(0x9E000000)
}

/** The sizes of the locked calculator: one composition of 1072 x 554, centred, scaled with the window up to 1.35. */
object CalculatorLayout {
  const val WIDTH = 1072f
  const val HEIGHT = 554f
  const val FRAME_WIDTH = 1280f
  const val FRAME_HEIGHT = 800f
  const val MAX_SCALE = 1.35f

  fun scale(width: Float, height: Float): Float = min(MAX_SCALE, min(width / FRAME_WIDTH, height / FRAME_HEIGHT)).coerceAtLeast(0.3f)
}

private val goldPlate = Brush.verticalGradient(0f to C.goldBright, 0.55f to C.gold, 1f to C.goldDeep)

private fun isOp(k: String) = k in listOf("÷", "×", "−", "+")
private fun isFn(k: String) = k in listOf("C", "( )", "%")

/** A key of the calculators: pressed it springs to [pressScale] and lightens, hovered it lightens a little. */
@Composable
internal fun CalcKey(
  label: String, shape: RoundedCornerShape, background: Color?, brush: Brush?, foreground: Color, fontSize: Int, modifier: Modifier,
  pressScale: Float = 0.94f, weight: FontWeight = FontWeight.Medium, icon: SgIcon? = null, onClick: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val hovered by interaction.collectIsHoveredAsState()
  val scale by animateFloatAsState(if (pressed) pressScale else 1f, tween(160, easing = CubicBezierEasing(.3f, 1.4f, .5f, 1f)))
  val light by animateFloatAsState(if (pressed) 0.3f else if (hovered) 0.18f else 0f, tween(160, easing = SgEasing.Ease))
  Box(
    modifier
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .clip(shape)
      .then(if (brush != null) Modifier.background(brush) else Modifier.background(background ?: CalcColors.Key))
      .drawWithLight(light)
      .hoverable(interaction)
      .pointerHoverIcon(PointerIcon.Hand)
      .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center
  ) {
    if (icon != null) SgIconView(icon, 26.dp, foreground, 1.8f)
    else Text(label, style = SgType.inter(fontSize, (fontSize * 1.2f).toInt(), weight, foreground), maxLines = 1, softWrap = false)
  }
}

private fun Modifier.drawWithLight(amount: Float): Modifier = this.drawWithContent {
  drawContent()
  if (amount > 0f) drawRect(Color.White, alpha = amount * 0.22f, blendMode = BlendMode.Screen)
}

@Composable
private fun keyColors(label: String): Triple<Color?, Brush?, Color> = when {
  label == "=" -> Triple(null, goldPlate, C.onGold)
  isOp(label) -> Triple(C.ringGround, null, C.gold)
  isFn(label) -> Triple(CalcColors.KeyFn, null, C.text)
  else -> Triple(CalcColors.Key, null, C.text)
}

/** A key event as the design file's keyboard names it. */
internal fun keyName(e: KeyEvent): String? = when (e.key) {
  Key.Enter, Key.NumPadEnter -> "Enter"
  Key.Backspace -> "Backspace"
  Key.Delete -> "Delete"
  Key.Escape -> "Escape"
  else -> e.utf16CodePoint.takeIf { it > 31 }?.toChar()?.toString()
}

/**
 * The locked calculator of calculator-desktop-v2.dc.html over the whole window: history, the
 * calculator and the functions with the memory, 1072 x 554 centred, the calculation directly above
 * the result. It calculates for real; "=" of a valid code also hands the input to the disguise.
 */
@Composable
fun LockedCalculator(state: CalculatorState, modifier: Modifier = Modifier) {
  val focus = remember { FocusRequester() }
  BoxWithConstraints(
    modifier
      .fillMaxSize()
      .background(C.ground)
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
      .focusRequester(focus)
      .focusable()
      .onPreviewKeyEvent {
        // Esc closes nothing under the calculator (the window's back stack reacts to its release)
        if (it.key == Key.Escape) return@onPreviewKeyEvent true
        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val k = keyName(it)?.let(state::keyOf) ?: return@onPreviewKeyEvent false
        state.press(k)
        true
      }
  ) {
    val s = CalculatorLayout.scale(maxWidth.value, maxHeight.value)
    Row(
      Modifier
        .align(Alignment.Center)
        .requiredSize(CalculatorLayout.WIDTH.dp, CalculatorLayout.HEIGHT.dp)
        .graphicsLayer { scaleX = s; scaleY = s },
      horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      HistorySection(state)
      MainSection(state)
      FunctionsSection(state)
    }
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun SectionHeader(title: String, content: @Composable RowScope.() -> Unit = {}) {
  Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(title, style = SgType.inter(12, 16, FontWeight.SemiBold, C.textSecondary, letterSpacing = 0.8.sp))
    content()
  }
}

@Composable
private fun HistorySection(state: CalculatorState) {
  val title = stringResource(S.sg_calc_history)
  Column(
    Modifier.width(300.dp).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(CalcColors.Section).padding(20.dp)
      .semantics { contentDescription = title }
  ) {
    SectionHeader(title) {
      Text(
        stringResource(S.sg_calc_clear),
        Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button) { state.clearHistory() },
        style = SgType.inter(13, 18, FontWeight.SemiBold, C.gold)
      )
    }
    Column(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
      for (h in state.history) {
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        Column(
          Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (hovered) CalcColors.Row else Color.Transparent)
            .hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) { state.useHistory(h) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalAlignment = Alignment.End,
          verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          Text("${h.expr} =", style = SgType.inter(13, 18, color = CalcColors.Expr, align = TextAlign.End), maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(h.result, style = SgType.inter(20, 26, FontWeight.Medium, align = TextAlign.End), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
    Row(
      Modifier.padding(top = 10.dp).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(CalcColors.Row).padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text(stringResource(S.sg_calc_memory), style = SgType.inter(13, 18, color = C.textSecondary))
      val mem = state.memory
      Text(if (mem == null) "-" else CalculatorEngine.format(mem), style = SgType.inter(13, 18, FontWeight.SemiBold, if (mem == null) C.disabled else C.gold))
    }
  }
}

@Composable
private fun MainSection(state: CalculatorState) {
  val title = stringResource(S.sg_calc_title)
  Column(
    Modifier.width(440.dp).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(CalcColors.Section).padding(20.dp)
      .semantics { contentDescription = title },
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Column(
      Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(18.dp)).background(C.ground).padding(horizontal = 20.dp, vertical = 14.dp),
      horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom)
    ) {
      Text(state.upperLine, Modifier.fillMaxWidth(), style = SgType.inter(18, 24, color = CalcColors.Expr, align = TextAlign.End), maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
      val shown = state.display
      val long = shown.length > 14
      Text(
        shown,
        Modifier.fillMaxWidth().sgShake(state.shakes, onAppear = false).semantics { liveRegion = LiveRegionMode.Polite },
        style = SgType.inter(if (long) 40 else 60, if (long) 48 else 68, FontWeight.Light, align = TextAlign.End),
        maxLines = 1, softWrap = false, overflow = TextOverflow.Clip
      )
    }
    KeyGrid(CalculatorState.KEYS, 4, Modifier.weight(1f), gap = 10.dp) { label, m ->
      val (bg, brush, fg) = keyColors(label)
      CalcKey(label, RoundedCornerShape(18.dp), bg, brush, fg, if (label == "( )") 20 else 24, m) { state.press(label) }
    }
  }
}

@Composable
private fun FunctionsSection(state: CalculatorState) {
  val title = stringResource(S.sg_calc_functions)
  Column(
    Modifier.width(300.dp).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(CalcColors.Section).padding(20.dp)
      .semantics { contentDescription = title },
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    SectionHeader(title) {
      Row(Modifier.clip(RoundedCornerShape(50)).background(CalcColors.Row).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((i, l) in listOf("DEG", "RAD").withIndex()) {
          val on = (i == 0) == state.degrees
          Box(
            Modifier.height(24.dp).clip(RoundedCornerShape(50)).background(if (on) C.gold else Color.Transparent)
              .pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.RadioButton) { state.degrees = i == 0 }
              .semantics { selected = on }
              .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
          ) {
            Text(l, style = SgType.inter(11, 14, FontWeight.Bold, if (on) C.onGold else C.textSecondary))
          }
        }
      }
    }
    KeyGrid(CalculatorState.FUNCTIONS, 3, Modifier.weight(1f), gap = 10.dp) { label, m ->
      val memoryKey = label in listOf("MC", "MR", "M+")
      CalcKey(label, RoundedCornerShape(16.dp), if (memoryKey) C.ringGround else CalcColors.Key, null, if (memoryKey) C.gold else CalcColors.Function, 17, m) { state.press(label) }
    }
  }
}

/** Keys in rows of [columns], each row and key sharing the space equally. */
@Composable
private fun KeyGrid(keys: List<String>, columns: Int, modifier: Modifier, gap: Dp, key: @Composable (String, Modifier) -> Unit) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
    for (row in keys.chunked(columns)) {
      Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (k in row) key(k, Modifier.weight(1f).fillMaxHeight())
      }
    }
  }
}

// The calculator of the code (activation step 5, the code step, Settings > Calculator code)

/** Where the code's calculator is drawn: the activation's right half, or the settings pane. */
enum class CodeKeypadPlace { ACTIVATION, SETTINGS }

/** A circle of [radius] around [center]: the clip of the calculator that opens from the plate. */
private class CircleAt(private val center: Offset, private val radius: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
    Outline.Generic(Path().apply { addOval(Rect(center, radius)) })
}

internal val KeyIcon = SgIcon("M4 14a4 4 0 1 0 8 0a4 4 0 1 0-8 0z", "M11 11l8-8M16 6l2 2M14 8l2 2")

/**
 * The code's calculator as both design files draw it: the step's label and bars, the title, the hint,
 * the code (dots, but the new code itself), the strength while a new code is typed, the flash of an
 * accepted step, the keypad, and the sheet for a short code. It opens as a circle from the plate at
 * [origin] (in the place's own coordinates) and closes into it again.
 */
@Composable
fun BoxScope.CodeKeypad(entry: CodeEntry?, open: Boolean, place: CodeKeypadPlace, origin: Offset, onCancel: () -> Unit) {
  val reduced = ReducedMotion.enabled
  val radius by animateFloatAsState(if (open) 1f else 0f, tween(if (reduced) 0 else if (open) 620 else 520, easing = SgEasing.Glide))
  if (radius <= 0f || entry == null) return
  val activation = place == CodeKeypadPlace.ACTIVATION
  val focus = remember { FocusRequester() }
  BoxWithConstraints(
    Modifier
      .matchParentSize()
      .graphicsLayer {
        clip = true
        val big = if (activation) 900.dp.toPx() else 1200.dp.toPx()
        shape = CircleAt(Offset(origin.x * density, origin.y * density), big * radius)
      }
      .background(if (activation) CalcColors.Section else C.ground)
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
      .focusRequester(focus)
      .focusable()
      .onPreviewKeyEvent {
        // Esc acts once, on its press; its release is kept from the window's back stack
        if (it.key == Key.Escape) {
          if (it.type == KeyEventType.KeyDown) {
            if (entry.weak) entry.chooseLonger() else onCancel()
          }
          return@onPreviewKeyEvent true
        }
        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val name = keyName(it) ?: return@onPreviewKeyEvent false
        val k = if (name.length == 1 && name[0] in '0'..'9') name else CODE_KEYBOARD[name] ?: return@onPreviewKeyEvent false
        entry.press(k)
        true
      }
  ) {
    val total = entry.steps.size
    val cancel = stringResource(S.sg_calc_cancel)
    Box(
      Modifier.offset(x = if (activation) 20.dp else 24.dp, y = 22.dp).size(44.dp).clip(RoundedCornerShape(22.dp))
        .pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button, onClick = onCancel)
        .semantics { contentDescription = cancel },
      contentAlignment = Alignment.Center
    ) {
      SgIconView(SgIcon(12f, 20f, listOf("M10 2L2 10l8 8")), 12.dp, C.gold, 2.2f)
    }
    Column(Modifier.fillMaxWidth().offset(y = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(stringResource(S.sg_calc_step, entry.index + 1, total), style = SgType.inter(12, 16, FontWeight.SemiBold, C.gold, letterSpacing = 2.5.sp), modifier = Modifier.padding(start = 2.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0 until total) {
          val c by animateColorAsState(if (i <= entry.index) C.gold else CalcColors.BarOff, tween(500, delayMillis = 300, easing = SgEasing.Ease))
          Box(Modifier.size(44.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(c))
        }
      }
      Text(
        stringResource(when (entry.step) { CodeStep.CURRENT -> S.sg_calc_current; CodeStep.NEW -> S.sg_calc_new; CodeStep.CONFIRM -> S.sg_calc_confirm }),
        Modifier.padding(top = 4.dp).semantics { heading() }, style = SgType.title(24, 30)
      )
    }
    val hint = codeHint(entry, activation)
    val hintColor by animateColorAsState(if (entry.message != CodeMessage.NONE) C.warning else C.textSecondary, tween(200, easing = SgEasing.Ease))
    Text(
      hint,
      Modifier.fillMaxWidth().padding(horizontal = 48.dp).offset(y = 136.dp).semantics { if (entry.message != CodeMessage.NONE) liveRegion = LiveRegionMode.Assertive },
      style = SgType.inter(14, 20, color = hintColor)
    )
    val width = if (activation) Modifier.fillMaxWidth().padding(horizontal = 48.dp) else Modifier.align(Alignment.TopCenter).width(400.dp)
    val shown = entry.display()
    val n = entry.field.length
    val size = if (activation) (if (n <= 9) 48 else if (n <= 12) 40 else 32) else (if (n <= 10) 48 else 38)
    val dispColor by animateColorAsState(if (entry.flash) C.goldPale else if (n > 0) C.text else C.disabled, tween(250, easing = SgEasing.Ease))
    Box(width.offset(y = 184.dp).height(64.dp).sgShake(entry.shakes, onAppear = false), contentAlignment = Alignment.Center) {
      Text(shown, style = SgType.inter(size, size + 8, color = dispColor), maxLines = 1, softWrap = false)
    }
    StrengthMeter(entry, Modifier.align(Alignment.TopCenter).offset(y = 252.dp))
    Flash(entry, Modifier.align(Alignment.TopCenter).offset(y = 246.dp))
    val keyHeight = if (activation) 56.dp else 76.dp
    val gap = if (activation) 10.dp else 12.dp
    Column(width.offset(y = if (activation) 284.dp else 288.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
      for (row in CalculatorState.KEYS.chunked(4)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
          for (k in row) {
            val (bg, brush, fg) = keyColors(k)
            val fs = if (activation) (if (k == "( )") 20 else 24) else (if (k == "( )") 24 else 28)
            CalcKey(k, RoundedCornerShape(keyHeight / 2), bg, brush, fg, fs, Modifier.weight(1f).height(keyHeight), pressScale = if (activation) 0.92f else 0.94f) { entry.press(k) }
          }
        }
      }
    }
    if (activation) {
      Text(
        stringResource(S.sg_calc_keyboard),
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 14.dp),
        style = SgType.inter(12, 16, color = C.disabled)
      )
    }
    WeakSheet(entry, activation)
  }
  LaunchedEffect(open) { if (open) focus.requestFocus() }
  // a click on the short-code sheet takes the focus with it when the sheet leaves: the keys come back to the keypad
  LaunchedEffect(entry.weak) { if (!entry.weak && open) focus.requestFocus() }
}

private val CODE_KEYBOARD = mapOf(
  "*" to "×", "x" to "×", "X" to "×", "/" to "÷", ":" to "÷", "-" to "−", "Enter" to "=", "=" to "=",
  "Backspace" to "⌫", "Delete" to "C", "," to ",", "." to ",", "%" to "%", "+" to "+",
)

@Composable
private fun codeHint(entry: CodeEntry, activation: Boolean): String = stringResource(
  when (entry.message) {
    CodeMessage.INVALID -> S.sg_calc_invalid
    CodeMessage.WRONG -> S.sg_calc_wrong
    CodeMessage.SAME -> S.sg_calc_same
    CodeMessage.MISMATCH -> S.sg_calc_mismatch
    CodeMessage.FAILED -> S.sg_calc_failed
    CodeMessage.NONE -> when (entry.step) {
      CodeStep.CURRENT -> S.sg_calc_h_current
      CodeStep.NEW -> if (activation || CodeStep.CURRENT !in entry.steps) S.sg_calc_h_new_first else S.sg_calc_h_new
      CodeStep.CONFIRM -> if (activation || CodeStep.CURRENT !in entry.steps) S.sg_calc_h_confirm_first else S.sg_calc_h_confirm
    }
  }
)

/** The strength while a new code is typed: three bars in the strength's colour and its word. */
@Composable
private fun StrengthMeter(entry: CodeEntry, modifier: Modifier) {
  val alpha by animateFloatAsState(if (entry.meterShown()) 1f else 0f, tween(250, easing = SgEasing.Ease))
  val st = entry.strength()
  val color = when (st) {
    CalculatorCode.Strength.NONE -> C.disabled
    CalculatorCode.Strength.WEAK -> C.warning
    CalculatorCode.Strength.MEDIUM -> C.goldBright
    CalculatorCode.Strength.STRONG -> C.gold
  }
  Row(modifier.width(250.dp).height(22.dp).graphicsLayer { this.alpha = alpha }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(stringResource(S.sg_calc_strength), style = SgType.inter(12, 16, color = C.textSecondary))
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      for (i in 1..3) {
        val on = st.ordinal >= i
        val c by animateColorAsState(if (on) color else CalcColors.BarOff, tween(200, easing = SgEasing.Ease))
        Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c))
      }
    }
    val word = when (st) {
      CalculatorCode.Strength.NONE -> " "
      CalculatorCode.Strength.WEAK -> stringResource(S.sg_calc_weak)
      CalculatorCode.Strength.MEDIUM -> stringResource(S.sg_calc_medium)
      CalculatorCode.Strength.STRONG -> stringResource(S.sg_calc_strong)
    }
    Text(word, Modifier.widthIn(min = 48.dp), style = SgType.inter(12, 16, FontWeight.SemiBold, color, align = TextAlign.End))
  }
}

/** "Set" or "Confirmed" of an accepted step: the gold pill springs in and fades out again. */
@Composable
private fun Flash(entry: CodeEntry, modifier: Modifier) {
  val alpha by animateFloatAsState(if (entry.flash) 1f else 0f, tween(200, easing = SgEasing.Ease))
  val scale by animateFloatAsState(if (entry.flash) 1f else 0.4f, tween(380, easing = CubicBezierEasing(.3f, 1.5f, .5f, 1f)))
  if (alpha <= 0f) return
  Row(
    modifier.height(34.dp).graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale }
      .clip(RoundedCornerShape(17.dp)).background(CalcColors.FlashGround).border(2.dp, C.gold, RoundedCornerShape(17.dp)).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    SgIconView(SgIcons.check, 14.dp, C.gold, 3f)
    Text(stringResource(if (entry.step == CodeStep.NEW) S.sg_calc_set else S.sg_calc_ok), style = SgType.inter(13, 18, FontWeight.SemiBold, C.goldPale), maxLines = 1, softWrap = false)
  }
}

/** The sheet for a short code: "Choose a longer code" or "Use this code anyway". */
@Composable
private fun BoxScope.WeakSheet(entry: CodeEntry, activation: Boolean) {
  val dim by animateFloatAsState(if (entry.weak) 1f else 0f, tween(260, easing = SgEasing.Ease))
  val y by animateFloatAsState(if (entry.weak) 0f else if (activation) 400f else 420f, tween(520, easing = CubicBezierEasing(.32f, .72f, 0f, 1f)))
  if (dim <= 0f && !entry.weak) return
  Box(
    Modifier.matchParentSize().graphicsLayer { alpha = dim }.background(CalcColors.Dim)
      .then(if (entry.weak) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} else Modifier)
  )
  val title = stringResource(S.sg_calc_w_t)
  Column(
    Modifier.align(Alignment.BottomCenter).then(if (activation) Modifier.fillMaxWidth() else Modifier.width(480.dp))
      .graphicsLayer { translationY = y * density }
      .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(C.sheet)
      .semantics { contentDescription = title; paneTitle = title }
      .padding(start = 48.dp, end = 48.dp, top = 26.dp, bottom = 28.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    LeuchtRing(56.dp, glowBlur = 0.dp, glowColor = Color.Transparent) { SgIconView(KeyIcon, 26.dp, C.gold, 1.8f) }
    Text(title, style = SgType.title(22, 28))
    BalancedText(stringResource(S.sg_calc_w_p), SgType.inter(14, 20, color = C.textSecondary), Modifier.fillMaxWidth())
    ContinuePlate(stringResource(S.sg_calc_w_a), enabled = true, arrow = false, onClick = { entry.chooseLonger() }, modifier = Modifier.padding(top = 4.dp).fillMaxWidth(), height = 52.dp, labelSize = 16, glow = false)
    Box(
      Modifier.height(36.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button) { entry.useAnyway() },
      contentAlignment = Alignment.Center
    ) {
      Text(stringResource(S.sg_calc_w_b), style = SgType.inter(14, 18, color = C.textSecondary))
    }
  }
}
