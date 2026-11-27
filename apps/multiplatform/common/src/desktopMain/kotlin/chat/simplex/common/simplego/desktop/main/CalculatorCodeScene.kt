package chat.simplex.common.simplego.desktop.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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

/** What the scene beside the settings list shows: the code pages, "New code set", or nothing (it closes). */
internal enum class CodeScenePage { CODE, DONE, CLOSED }

/**
 * Settings > Protection mode, beside the settings list (Briefing Desktop 17b, section 4): the same code
 * pages as the setup ([CodePages], without the footer: the sidebar shows the version). "Change code"
 * has one step more before them, "Current code" ("Step 1 of 3"); after the last step B17's "New code
 * set" with "Done". Switching on shows the setup's two steps, switching off asks for the current code;
 * both close back to the settings. The back button on the first step and Esc close it too. The pages
 * change by the scene cut, and the scene closes into the line over the settings.
 */
@Composable
internal fun BoxScope.CalculatorCodeScene(state: MainState, mode: CodeSceneMode) {
  val scope = rememberCoroutineScope()
  var page by remember(mode) { mutableStateOf(CodeScenePage.CODE) }
  val close: () -> Unit = {
    page = CodeScenePage.CLOSED
    scope.launch {
      delay((SgSceneCut.LEAVE_MS + 60f).toLong())
      if (state.codeScene == mode) state.codeScene = null
    }
  }
  val entry = remember(mode) {
    CodeEntry(
      codeSteps(mode), scope,
      verify = { DesktopDisguise.verify(it) },
      finish = { code ->
        when (mode) {
          CodeSceneMode.CHANGE -> DesktopDisguise.changeCode(code)
          CodeSceneMode.ENABLE -> DesktopDisguise.setCode(code)
          CodeSceneMode.DISABLE -> DesktopDisguise.switchOff(code)
        }
      },
      onDone = { if (mode == CodeSceneMode.CHANGE) page = CodeScenePage.DONE else close() },
    )
  }
  val reduced = ReducedMotion.enabled
  val layer = rememberSgSceneCut(page, reduced)
  Box(Modifier.matchParentSize()) {
    for (p in listOf(CodeScenePage.CODE, CodeScenePage.DONE)) {
      if (layer.current != p && layer.previous != p) continue
      key(p) {
        Box(
          Modifier.matchParentSize().panelLayer(layer, p).background(SgColors.ground)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        ) {
          if (p == CodeScenePage.CODE) {
            CodePages(entry, { stringResource(it) }, footer = false, reducedMotion = reduced, onBack = { if (entry.canGoBack() && !entry.back()) close() })
          } else {
            DonePage(close)
          }
        }
      }
    }
    if (!reduced) Beam(layer, fromTick = 2)
  }
}

/** B17's "New code set" (calculator-desktop-v2, scene "settings"): the 80 ring with the check, the title, the line and "Done". */
@Composable
private fun BoxScope.DonePage(close: () -> Unit) {
  Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
    Column(Modifier.width(440.dp).offset(y = (-60).dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
      LeuchtRing(80.dp, Modifier.align(Alignment.CenterHorizontally).sgItem(0), ringWidth = 2.5.dp, glowBlur = 0.dp, glowColor = Color.Transparent) {
        SgIconView(SgIcons.check, 36.dp, SgColors.gold, 1.8f)
      }
      Text(stringResource(S.sg_calc_d1), Modifier.fillMaxWidth().sgItem(1).semantics { heading() }, style = SgType.title(24, 30))
      BalancedText(stringResource(S.sg_calc_d2), SgType.inter(15, 22, color = SgColors.textSecondary), Modifier.fillMaxWidth().sgItem(2))
    }
  }
  ContinuePlate(
    label = stringResource(S.sg_calc_done),
    enabled = true,
    arrow = true,
    onClick = close,
    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp).width(352.dp),
    height = 52.dp,
    labelSize = 16,
    glow = false,
  )
}
