package chat.simplex.app.setup

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.app.R
import chat.simplex.app.unlock.CodeChange
import chat.simplex.app.unlock.CodeChangeFlow.Hint
import chat.simplex.app.unlock.CodeChangeFlow.Step

/**
 * The calculator in the code change mode (Rechnercode.dc.html), in the light colours of the
 * setup mode, as decided for the real calculator, which is always light: in the header the back
 * chevron, "SCHRITT x VON 3" with three bars, the title of the step and its hint (or the hint of
 * the last "="); in the footer the strength meter of the setup (step 2) and the chip
 * "Festgelegt" / "Bestätigt" after an accepted entry.
 */
@Composable
internal fun CodeChangeHeader() {
  val step = CodeChange.step.value
  val hint = CodeChange.hint.value
  val index = when (step) {
    Step.CURRENT -> 0
    Step.NEW -> 1
    Step.CONFIRM, Step.DONE -> 2
  }
  Column(
    Modifier
      .fillMaxWidth()
      .background(SetupColors.LightBackground)
      .padding(start = 20.dp, end = 20.dp, top = setupTopPadding(), bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Box(Modifier.fillMaxWidth().height(44.dp)) {
      Box(Modifier.align(Alignment.CenterStart).size(44.dp)) {
        RoundButton(SetupIcons.Back, setupString(R.string.code_change_back), light = true) { CodeChange.cancel() }
      }
    }
    StepLabels(index, 18) { i -> Text(setupString(R.string.code_change_step, i + 1), style = setupTextStyle(13, SetupColors.LightGoldText, FontWeight.SemiBold, letterSpacing = 2.5.sp)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      for (i in 0 until 3) {
        val on = i <= index
        val color by animateColorAsState(if (on) SetupColors.Gold else SetupColors.LightBarEmpty, tween(500, delayMillis = 300), label = "bar$i")
        Box(Modifier.size(44.dp, 5.dp).background(color, RoundedCornerShape(3.dp)))
      }
    }
    StepLabels(index, 40) { i ->
      val title = when (i) {
        0 -> R.string.code_change_title_current
        1 -> R.string.code_change_title_new
        else -> R.string.code_change_title_confirm
      }
      Text(setupString(title), style = setupTextStyle(30, SetupColors.LightText, FontWeight.SemiBold, lineHeight = 40f / 30f, family = SetupHeadingFont))
    }
    val message = when (hint) {
      Hint.NONE -> null
      Hint.INVALID -> R.string.code_change_invalid
      Hint.WRONG -> R.string.code_change_wrong
      Hint.SAME -> R.string.code_change_same
      Hint.ACTIVATION -> R.string.code_change_activation
      Hint.MISMATCH -> R.string.code_change_mismatch
    }
    val text = when {
      message != null -> setupString(message)
      index == 0 -> setupString(R.string.code_change_hint_current)
      index == 1 -> setupString(R.string.code_change_hint_new)
      else -> setupString(R.string.code_change_hint_confirm) + "\n" + setupString(R.string.code_change_hint_hidden)
    }
    val color by animateColorAsState(if (message != null) SetupColors.LightWarning else SetupColors.LightSecondary, tween(200), label = "hint")
    Text(
      text,
      Modifier.fillMaxWidth().heightIn(min = 44.dp),
      style = setupTextStyle(15, color, lineHeight = 22f / 15f).copy(textAlign = TextAlign.Center)
    )
  }
}

/**
 * The three labels of a header line, one shown: the shown one moves in from 18 dp below, the
 * others leave upwards (passed) or wait below (900 ms, cubic-bezier(.16, 1, .3, 1); opacity 500 ms).
 */
@Composable
private fun StepLabels(active: Int, height: Int, label: @Composable (Int) -> Unit) {
  val density = LocalDensity.current
  Box(Modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.Center) {
    for (i in 0 until 3) {
      val alpha by animateFloatAsState(if (i == active) 1f else 0f, tween(500), label = "labelAlpha$i")
      val y by animateFloatAsState(if (i < active) -18f else if (i > active) 18f else 0f, tween(900, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)), label = "labelY$i")
      if (alpha > 0f) {
        Box(Modifier.graphicsLayer { this.alpha = alpha; translationY = with(density) { y.dp.toPx() } }) { label(i) }
      }
    }
  }
}

@Composable
internal fun CodeChangeFooter(strength: CodeStrength, meter: @Composable (CodeStrength) -> Unit) {
  val flash = CodeChange.flash.value
  val step = CodeChange.step.value
  Box(
    Modifier
      .fillMaxWidth()
      .background(SetupColors.LightBackground)
      .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp)
      .heightIn(min = 40.dp),
    contentAlignment = Alignment.Center
  ) {
    if (step == Step.NEW && !flash) meter(strength)
    FlashChip(flash, if (step == Step.NEW) R.string.code_change_flash_set else R.string.code_change_flash_confirmed)
  }
}

/** The chip after an accepted entry: pops in with the spring (420, 0.55) of the design. */
@Composable
private fun FlashChip(shown: Boolean, text: Int) {
  val scale by animateFloatAsState(if (shown) 1f else 0.4f, spring(dampingRatio = 0.55f, stiffness = 420f), label = "chipScale")
  val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "chipAlpha")
  if (alpha <= 0f) return
  Row(
    Modifier
      .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
      .height(34.dp)
      .background(SetupColors.LightCard, CircleShape)
      .border(2.dp, SetupColors.Gold, CircleShape)
      .padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    SetupIconView(SetupIcons.Check, 14.dp, SetupColors.LightGoldIcon)
    Text(setupString(text), style = setupTextStyle(13, SetupColors.LightGoldText, FontWeight.SemiBold))
  }
}

/**
 * The weak-code sheet of the design over the calculator: the dim layer (62 %), the sheet from the
 * bottom with the spring (220, 0.92), the key, the title, the text, "Längeren Code wählen" and
 * "Trotzdem diesen Code verwenden". In the light colours of the calculator.
 */
@Composable
internal fun CodeChangeWeakSheet() {
  val open = CodeChange.weakAsked.value
  val p by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.92f, stiffness = 220f), label = "weak")
  val dim by animateFloatAsState(if (open) 1f else 0f, tween(260), label = "weakDim")
  if (dim <= 0f && !open) return
  val density = LocalDensity.current
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { alpha = dim }
        .background(Color.Black.copy(alpha = 0.62f))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    )
    Column(
      Modifier
        .fillMaxWidth()
        .graphicsLayer { translationY = (1f - p) * with(density) { 420.dp.toPx() } }
        .background(SetupColors.LightBackground, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        .navigationBarsPadding()
        .padding(start = 24.dp, end = 24.dp, top = 30.dp, bottom = 40.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      Box(Modifier.size(60.dp).background(SetupColors.LightCard, CircleShape).border(2.dp, SetupColors.Gold, CircleShape), contentAlignment = Alignment.Center) {
        SetupIconView(SetupIcons.Key, 28.dp, SetupColors.LightGoldIcon)
      }
      Text(setupString(R.string.code_change_weak_title), style = setupTextStyle(24, SetupColors.LightText, FontWeight.SemiBold, lineHeight = 30f / 24f, family = SetupHeadingFont).copy(textAlign = TextAlign.Center))
      Text(setupString(R.string.code_change_weak_text), style = setupTextStyle(15, SetupColors.LightSecondary, lineHeight = 22f / 15f).copy(textAlign = TextAlign.Center))
      Box(
        Modifier
          .padding(top = 6.dp)
          .fillMaxWidth()
          .height(58.dp)
          .background(Brush.verticalGradient(0f to Color(0xFFE2C25A), 0.55f to SetupColors.Gold, 1f to Color(0xFFBE9A2C)), CircleShape)
          .clickable(role = Role.Button) { CodeChange.chooseLonger() },
        contentAlignment = Alignment.Center
      ) {
        Text(setupString(R.string.code_change_weak_longer), style = setupTextStyle(17, SetupColors.OnGold, FontWeight.SemiBold))
      }
      Box(
        Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button) { CodeChange.keepWeak() },
        contentAlignment = Alignment.Center
      ) {
        Text(setupString(R.string.code_change_weak_keep), style = setupTextStyle(15, SetupColors.LightSecondary))
      }
    }
  }
}
