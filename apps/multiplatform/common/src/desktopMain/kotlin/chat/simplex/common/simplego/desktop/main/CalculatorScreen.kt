package chat.simplex.common.simplego.desktop.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource

private val KEYS = listOf("C", "( )", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "0", ",", "⌫", "=")

/**
 * The calculator of the double click on GO, as the design file draws it for now ("Calculator"):
 * the display and the keypad of the phone's calculator on black, over the whole window. The phone's
 * calculator is the Android ExactCalculator (Android views), which does not run on the desktop; the
 * desktop calculator gets its own design and the unlock in a later briefing. Until then, as in the
 * design file, a click anywhere returns to the messenger. [p] is the 220 ms fade of the switch.
 */
@Composable
internal fun CalculatorScreen(p: Float, back: () -> Unit) {
  val label = stringResource(MRdesktopMain.strings.sg_main_calc_back)
  Box(
    Modifier
      .fillMaxSize()
      .graphicsLayer {
        alpha = p
        val s = 1.04f - 0.04f * p
        scaleX = s
        scaleY = s
      }
      .background(MainColors.Calculator)
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = back)
      .semantics { contentDescription = label }
  ) {
    Text(
      "0",
      Modifier.align(Alignment.TopCenter).padding(top = 96.dp).width(400.dp),
      style = sentinelTextStyle(72f, SimpleGo.Text, FontWeight.Normal, SpaceGrotesk, lineHeight = 80f / 72f, align = TextAlign.End)
    )
    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp).width(400.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      for (row in KEYS.chunked(4)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          for (k in row) {
            val op = k in listOf("÷", "×", "−", "+", "=")
            val fn = k in listOf("C", "( )", "%")
            val bg = when {
              k == "=" -> SimpleGo.Gold
              op -> SimpleGo.DiscTop
              fn -> MainColors.CalcFn
              else -> MainColors.CalcKey
            }
            val fg = when {
              k == "=" -> SimpleGo.OnGold
              op -> SimpleGo.Gold
              else -> SimpleGo.Text
            }
            Box(Modifier.weight(1f).height(78.dp).clip(RoundedCornerShape(39.dp)).background(bg), contentAlignment = Alignment.Center) {
              Text(k, style = sentinelTextStyle(28f, fg, FontWeight.Medium, align = TextAlign.Center))
            }
          }
        }
      }
    }
  }
}
