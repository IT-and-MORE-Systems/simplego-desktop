package chat.simplex.common.simplego.desktop

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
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
  val FlashGround = Color(0xFF1A160C)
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
