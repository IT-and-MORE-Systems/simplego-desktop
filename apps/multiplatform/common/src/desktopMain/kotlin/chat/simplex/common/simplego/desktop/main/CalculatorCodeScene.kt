package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import chat.simplex.common.simplego.desktop.*
import chat.simplex.common.simplego.ui.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val S = MRdesktopMain.strings

/** The steps of each mode: change (current, new, confirm), switch on (new, confirm), switch off (current). */
internal fun codeSteps(mode: CodeSceneMode): List<CodeStep> = when (mode) {
  CodeSceneMode.CHANGE -> listOf(CodeStep.CURRENT, CodeStep.NEW, CodeStep.CONFIRM)
  CodeSceneMode.ENABLE -> listOf(CodeStep.NEW, CodeStep.CONFIRM)
  CodeSceneMode.DISABLE -> listOf(CodeStep.CURRENT)
}

/**
 * Settings > Calculator, beside the settings list (calculator-desktop-v2.dc.html, scene
 * "settings"): "Change calculator code" with its three steps on a page, the plate opens the code's
 * calculator as a circle, and "New code set" after the last step. Switching the disguise on opens the
 * activation's two steps at once, switching it off asks for the current code; both close again.
 */
@Composable
internal fun BoxScope.CalculatorCodeScene(state: MainState, mode: CodeSceneMode) {
  val scope = rememberCoroutineScope()
  var done by remember(mode) { mutableStateOf(false) }
  var open by remember(mode) { mutableStateOf(false) }
  var entry by remember(mode) { mutableStateOf<CodeEntry?>(null) }
  val closeAfter: () -> Unit = {
    open = false
    scope.launch {
      delay(520)
      if (state.codeScene == mode) state.codeScene = null
    }
  }
  fun openCalculator() {
    entry = CodeEntry(
      codeSteps(mode), scope,
      verify = { DesktopDisguise.verify(it) },
      finish = { code ->
        when (mode) {
          CodeSceneMode.CHANGE -> DesktopDisguise.changeCode(code)
          CodeSceneMode.ENABLE -> DesktopDisguise.setCode(code)
          CodeSceneMode.DISABLE -> DesktopDisguise.switchOff(code)
        }
      },
      onDone = {
        if (mode == CodeSceneMode.CHANGE) {
          open = false
          done = true
        } else closeAfter()
      },
    )
    open = true
  }
  LaunchedEffect(mode) { if (mode != CodeSceneMode.CHANGE) openCalculator() }
  BoxWithConstraints(Modifier.matchParentSize()) {
    val w = maxWidth.value
    val h = maxHeight.value
    if (mode == CodeSceneMode.CHANGE) {
      Box(Modifier.matchParentSize().background(SgColors.ground).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {})
      val shift by animateFloatAsState(if (done) 1f else 0f, tween(560, easing = CubicBezierEasing(.32f, .72f, 0f, 1f)))
      val fade by animateFloatAsState(if (done) 1f else 0f, tween(380, easing = SgEasing.Ease))
      CodePage(Modifier.graphicsLayer { translationX = -0.3f * shift * size.width; alpha = 1f - fade }) { IntroPage() }
      CodePage(Modifier.graphicsLayer { translationX = (1f - shift) * size.width; alpha = fade }) { DonePage() }
      ContinuePlate(
        label = stringResource(if (done) S.sg_calc_done else S.sg_calc_open),
        enabled = !open,
        arrow = true,
        onClick = { if (done) state.codeScene = null else openCalculator() },
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp).width(352.dp),
        height = 52.dp,
        labelSize = 16,
        glow = false,
      )
    }
    CodeKeypad(entry, open, CodeKeypadPlace.SETTINGS, Offset(w / 2, h - 72f - 26f)) {
      if (mode == CodeSceneMode.CHANGE) open = false else closeAfter()
    }
  }
}

@Composable
private fun BoxScope.CodePage(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
  Box(modifier.matchParentSize(), contentAlignment = Alignment.Center) {
    Column(Modifier.width(440.dp).offset(y = (-60).dp), verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
  }
}

@Composable
private fun ColumnScope.IntroPage() {
  LeuchtRing(64.dp, Modifier.align(Alignment.CenterHorizontally), ringWidth = 2.5.dp, glowBlur = 0.dp, glowColor = Color.Transparent) {
    SgIconView(KeyIcon, 28.dp, SgColors.gold, 1.8f)
  }
  Text(stringResource(S.sg_calc_i1), Modifier.fillMaxWidth().semantics { heading() }, style = SgType.title(24, 30))
  BalancedText(stringResource(S.sg_calc_i2), SgType.inter(15, 22, color = SgColors.textSecondary), Modifier.fillMaxWidth())
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SgColors.surface)) {
    val rows = listOf(S.sg_calc_r1 to S.sg_calc_r1b, S.sg_calc_r2 to S.sg_calc_r2b, S.sg_calc_r3 to S.sg_calc_r3b)
    rows.forEachIndexed { i, (a, b) ->
      if (i > 0) Box(Modifier.fillMaxWidth().height(2.dp).background(SgColors.divider))
      Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LeuchtRing(36.dp, glowBlur = 0.dp, glowColor = Color.Transparent) {
          Text("${i + 1}", style = SgType.grotesk(16, 20, FontWeight.Bold, SgColors.goldPale))
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(stringResource(a), style = SgType.inter(15, 20, FontWeight.SemiBold, align = TextAlign.Start))
          Text(stringResource(b), style = SgType.inter(13, 18, color = SgColors.textSecondary, align = TextAlign.Start))
        }
      }
    }
  }
}

@Composable
private fun ColumnScope.DonePage() {
  LeuchtRing(80.dp, Modifier.align(Alignment.CenterHorizontally), ringWidth = 2.5.dp, glowBlur = 0.dp, glowColor = Color.Transparent) {
    SgIconView(SgIcons.check, 36.dp, SgColors.gold, 1.8f)
  }
  Text(stringResource(S.sg_calc_d1), Modifier.fillMaxWidth().semantics { heading() }, style = SgType.title(24, 30))
  BalancedText(stringResource(S.sg_calc_d2), SgType.inter(15, 22, color = SgColors.textSecondary), Modifier.fillMaxWidth())
}
