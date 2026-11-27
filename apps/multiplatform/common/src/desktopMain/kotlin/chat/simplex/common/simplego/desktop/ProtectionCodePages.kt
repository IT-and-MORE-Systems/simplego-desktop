package chat.simplex.common.simplego.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import chat.simplex.common.simplego.ui.*
import chat.simplex.common.simplego.unlock.CalculatorCode
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource

private val C = SgColors
private val S = MRdesktopMain.strings

/** The version line of the footer: Inter 11 / 14 `#6E6E76`. */
private val FOOTER = Color(0xFF6E6E76)

/** The colours of the code pages of Briefing Desktop 17b that the shared SimpleGo design does not name. */
internal object CodePageColors {
  val Frame = Color(0xFF2E2E33)
  val KeyFn = Color(0xFF26262A)
  val TipFrame = Color(0xFF3A321C)
  val TipText = Color(0xFFC9C9CF)
  val TipGround = Color(0xFF1A1A1D)
  val Dim = Color(0xB8050506)
  val SheetButton = Color(0xFFC9C9CF)
}

/** The icons of the code pages (24 view box), copied from their SVG markup. */
private object CodePageIcons {
  val delete = SgIcon("M9 6h11v12H9l-6-6zM12.5 9.5l5 5M17.5 9.5l-5 5")
  val warning = SgIcon("M12 8v5M12 16.5h.01M10.3 3.9L2.6 17.5A2 2 0 0 0 4.3 20.5h15.4a2 2 0 0 0 1.7-3l-7.7-13.6a2 2 0 0 0-3.4 0z")
}

/** The texts of a code step: its title, its one hint line and its help text behind the question mark. */
internal fun codeTitle(step: CodeStep): StringResource = when (step) {
  CodeStep.CURRENT -> S.sg_pm_t_current
  CodeStep.NEW -> S.sg_pm_t_new
  CodeStep.CONFIRM -> S.sg_pm_t_confirm
}

internal fun codeHelp(step: CodeStep): StringResource = when (step) {
  CodeStep.CURRENT -> S.sg_pm_help_current
  CodeStep.NEW -> S.sg_pm_help_new
  CodeStep.CONFIRM -> S.sg_pm_help_confirm
}

internal fun codeHint(message: CodeMessage, step: CodeStep): StringResource = when (message) {
  CodeMessage.INVALID -> S.sg_pm_m_invalid
  CodeMessage.WRONG -> S.sg_pm_m_wrong
  CodeMessage.SAME -> S.sg_pm_m_same
  CodeMessage.MISMATCH -> S.sg_pm_m_mismatch
  CodeMessage.FAILED -> S.sg_pm_m_failed
  CodeMessage.NONE -> when (step) {
    CodeStep.CURRENT -> S.sg_pm_h_current
    CodeStep.NEW -> S.sg_pm_h_new
    CodeStep.CONFIRM -> S.sg_pm_h_confirm
  }
}

/** The code's keyboard: the digits, the operators, Enter for =, Backspace and Delete. */
private val CODE_KEYBOARD = mapOf(
  "*" to "×", "x" to "×", "X" to "×", "/" to "÷", ":" to "÷", "-" to "−", "Enter" to "=", "=" to "=",
  "Backspace" to "⌫", "Delete" to "C", "," to ",", "." to ",", "%" to "%", "+" to "+",
)

/**
 * The code pages of `protection-code-step1/2-desktop.dc.html`, the same in the setup and in Settings >
 * Protection mode: the back button at the top left, the step in a 384 wide column in the middle of
 * [modifier]'s box (36 from its top, 40 from its bottom), the version only small in the footer
 * where [footer], and the framed sheet for a short code over everything. No logo and no wordmark.
 * Each step comes in by the scene cut; the keys and the focus stay with the pages. [text] resolves a
 * string in the page's language. [onBack] is the back button and Esc (the sheet closes first).
 */
@Composable
internal fun CodePages(
  entry: CodeEntry,
  text: @Composable (StringResource) -> String,
  footer: Boolean,
  reducedMotion: Boolean,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val focus = remember { FocusRequester() }
  Box(
    modifier
      .fillMaxSize()
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
      .focusRequester(focus)
      .focusable()
      .onPreviewKeyEvent {
        // Esc acts once, on its press; its release is kept from the window's back stack
        if (it.key == Key.Escape) {
          if (it.type == KeyEventType.KeyDown) {
            if (entry.weak) entry.chooseLonger() else onBack()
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
    val cut = rememberSgSceneCut(entry.index, reducedMotion)
    SgScenePanes(cut) { index ->
      Box(Modifier.fillMaxSize().padding(top = 36.dp, bottom = 40.dp), contentAlignment = Alignment.Center) {
        CodeStepColumn(entry, index, text)
      }
    }
    if (!reducedMotion) Beam(cut, fromTick = 2)
    if (footer) {
      Text(
        text(S.sg_pm_footer).format(SimpleGoBuild.versionLine(text(S.sg_version))),
        Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
        style = SgType.inter(11, 14, color = FOOTER), maxLines = 1
      )
    }
    PanelBack(entry.canGoBack(), text(S.sg_act_back), onBack, Modifier.padding(start = 32.dp, top = 32.dp))
    ShortCodeSheet(entry, text)
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
  // a click on the sheet takes the focus with it when the sheet leaves: the keys come back to the pages
  LaunchedEffect(entry.weak) { if (!entry.weak) focus.requestFocus() }
}

/**
 * One step: "PROTECTION MODE" and "Step n of m" with its bars, 10, the title with the question mark
 * at the end of its line, 6, the hint, 16, the display, 12, the keypad. [index] is the step the pane
 * shows; a pane that leaves keeps its step's texts and shows an empty display.
 */
@Composable
private fun CodeStepColumn(entry: CodeEntry, index: Int, text: @Composable (StringResource) -> String) {
  val step = entry.steps[index]
  val live = index == entry.index
  Column(Modifier.width(384.dp)) {
    Row(Modifier.fillMaxWidth().sgItem(0), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Text(text(S.sg_pm_label), style = labelStyle())
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(String.format(text(S.sg_pm_step), index + 1, entry.steps.size), style = SgType.inter(12, 16, FontWeight.SemiBold, C.textSecondary))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          for (i in entry.steps.indices) {
            Box(Modifier.size(24.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= index) C.gold else CodePageColors.Frame))
          }
        }
      }
    }
    Row(
      Modifier.padding(top = 10.dp).fillMaxWidth().zIndex(1f).sgItem(1),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(text(codeTitle(step)), Modifier.weight(1f).semantics { heading() }, style = SgType.title(26, 32).copy(textAlign = TextAlign.Start), maxLines = 1)
      HelpTip(text(codeHelp(step)), text(S.sg_pm_help))
    }
    val message = live && entry.message != CodeMessage.NONE
    val hintColor by animateColorAsState(if (message) C.warning else C.textSecondary, tween(200, easing = SgEasing.Ease))
    Text(
      text(codeHint(if (live) entry.message else CodeMessage.NONE, step)),
      Modifier.padding(top = 6.dp).fillMaxWidth().sgItem(2).semantics { if (message) liveRegion = LiveRegionMode.Assertive },
      style = SgType.inter(14, 20, color = hintColor, align = TextAlign.Start)
    )
    CodeDisplay(entry, live, step, text, Modifier.padding(top = 16.dp).sgItem(3))
    CodeKeys(entry, Modifier.padding(top = 12.dp).sgItem(4))
  }
}

/**
 * The display directly above the keypad: 80 high, radius 18, `#0A0A0B` with a 2 `#2E2E33` frame, 8 / 20
 * padding. The new code as typed (Inter 34 / 38 weight 300) with its strength inside (three bars 28 x 3
 * and the word); every other step shows nothing of what is typed, only the cursor (2 x 34, gold),
 * which also stands in an empty display. An accepted step flashes "Set" or "Confirmed" at the
 * display's start.
 */
@Composable
private fun CodeDisplay(entry: CodeEntry, live: Boolean, step: CodeStep, text: @Composable (StringResource) -> String, modifier: Modifier) {
  val shown = if (live) entry.display() else ""
  val shape = RoundedCornerShape(18.dp)
  Box(
    modifier
      .fillMaxWidth()
      .height(80.dp)
      .sgShake(if (live) entry.shakes else 0, onAppear = false)
      .clip(shape)
      .background(C.ground)
      .border(2.dp, CodePageColors.Frame, shape)
      .padding(horizontal = 20.dp, vertical = 8.dp)
  ) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
      if (shown.isEmpty()) {
        Box(Modifier.size(2.dp, 34.dp).background(C.gold))
      } else {
        Text(shown, style = SgType.inter(34, 38, FontWeight.Light, align = TextAlign.End), maxLines = 1, softWrap = false)
        if (entry.meterShown()) Strength(entry.strength(), text)
      }
    }
    if (live) Flash(entry, step, text, Modifier.align(Alignment.CenterStart))
  }
}

/** The strength inside the display: three bars 28 x 3, 4 apart, in the strength's colour, 8, the word (12, 700). */
@Composable
private fun Strength(strength: CalculatorCode.Strength, text: @Composable (StringResource) -> String) {
  val color = when (strength) {
    CalculatorCode.Strength.WEAK -> C.warning
    CalculatorCode.Strength.MEDIUM -> C.goldBright
    else -> C.gold
  }
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      for (i in 1..3) {
        val c by animateColorAsState(if (strength.ordinal >= i) color else CodePageColors.Frame, tween(200, easing = SgEasing.Ease))
        Box(Modifier.size(28.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(c))
      }
    }
    val word = when (strength) {
      CalculatorCode.Strength.NONE -> null
      CalculatorCode.Strength.WEAK -> S.sg_calc_weak
      CalculatorCode.Strength.MEDIUM -> S.sg_calc_medium
      CalculatorCode.Strength.STRONG -> S.sg_calc_strong
    }
    if (word != null) Text(text(word), style = SgType.inter(12, 16, FontWeight.Bold, color))
  }
}

/** "Set" or "Confirmed" of an accepted step (the pill of activation-desktop-v4): it springs in and fades out. */
@Composable
private fun Flash(entry: CodeEntry, step: CodeStep, text: @Composable (StringResource) -> String, modifier: Modifier) {
  val alpha by animateFloatAsState(if (entry.flash) 1f else 0f, tween(200, easing = SgEasing.Ease))
  val scale by animateFloatAsState(if (entry.flash) 1f else 0.4f, tween(380, easing = SgEasing.Pop))
  if (alpha <= 0f) return
  Row(
    modifier.height(34.dp).graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale }
      .clip(RoundedCornerShape(17.dp)).background(CalcColors.FlashGround).border(2.dp, C.gold, RoundedCornerShape(17.dp)).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    SgIconView(SgIcons.check, 14.dp, C.gold, 3f)
    Text(text(if (step == CodeStep.NEW) S.sg_calc_set else S.sg_calc_ok), style = SgType.inter(13, 18, FontWeight.SemiBold, C.goldPale), maxLines = 1, softWrap = false)
  }
}

/**
 * The keypad: four columns of 87, 12 apart, keys 46 high with radius 16 and Inter 21 weight 500:
 * `#1C1C1F` digits, `#26262A` C ( ) %, `#2A2416` gold operators, the delete key's icon, and = on the
 * gold gradient (`#E3C25A` to `#C9A22E`, weight 600).
 */
@Composable
private fun CodeKeys(entry: CodeEntry, modifier: Modifier) {
  Column(modifier.width(384.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    for (row in CalculatorState.KEYS.chunked(4)) {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (k in row) {
          val shape = RoundedCornerShape(16.dp)
          val m = Modifier.size(87.dp, 46.dp)
          when {
            k == "=" -> CalcKey(k, shape, null, Brush.verticalGradient(listOf(PageColors.GoldTop, PageColors.GoldBottom)), C.onGold, 21, m, weight = FontWeight.SemiBold) { entry.press(k) }
            k == "⌫" -> CalcKey(k, shape, CalcColors.Key, null, C.text, 21, m, icon = CodePageIcons.delete) { entry.press(k) }
            k in listOf("÷", "×", "−", "+") -> CalcKey(k, shape, C.ringGround, null, C.gold, 21, m) { entry.press(k) }
            k in listOf("C", "( )", "%") -> CalcKey(k, shape, CodePageColors.KeyFn, null, C.text, 21, m) { entry.press(k) }
            else -> CalcKey(k, shape, CalcColors.Key, null, C.text, 21, m) { entry.press(k) }
          }
        }
      }
    }
  }
}

/**
 * The question mark at the end of the title line: 26, `#161618` with a 2 `#3A321C` frame (gold under
 * the mouse or with the keyboard focus), "?" gold Inter 13 weight 700. Its help text shows on mouse
 * hover and on keyboard focus: 300 wide, 38 below the mark's top and 2 past its right edge, `#1A1A1D`
 * with a 2 `#3A321C` frame, radius 16, 14 / 16 padding, Inter 13 / 19 `#C9C9CF`, shadow 0 18 40
 * rgba(0,0,0,.5); it fades in 160 ms.
 */
@Composable
internal fun HelpTip(help: String, label: String) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val focused by interaction.collectIsFocusedAsState()
  val shown = hovered || focused
  val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(160, easing = SgEasing.Ease))
  val frame by animateColorAsState(if (shown) C.gold else CodePageColors.TipFrame, tween(160, easing = SgEasing.Ease))
  Box(
    Modifier
      .size(26.dp)
      .background(PageColors.Back, CircleShape)
      .border(2.dp, frame, CircleShape)
      .hoverable(interaction)
      .focusable(interactionSource = interaction)
      .semantics { role = Role.Button; contentDescription = label },
    contentAlignment = Alignment.Center
  ) {
    Text("?", style = SgType.inter(13, 16, FontWeight.Bold, C.gold))
    if (alpha > 0f) {
      val shape = RoundedCornerShape(16.dp)
      Box(
        Modifier
          .align(Alignment.TopStart)
          .layout { measurable, _ ->
            val width = 300.dp.roundToPx()
            val p = measurable.measure(Constraints(minWidth = width, maxWidth = width))
            // right: -2px, top: 38px of the 26 wide mark; no size of its own, so nothing moves
            layout(0, 0) { p.place(26.dp.roundToPx() + 2.dp.roundToPx() - width, 38.dp.roundToPx()) }
          }
          .graphicsLayer { this.alpha = alpha }
          .semantics { contentDescription = help }
      ) {
        SgBoxShadow(shape, SgColors.rgba(0, 0, 0, .5f), offsetY = 18.dp, blur = 40.dp)
        Box(Modifier.fillMaxWidth().clip(shape).background(CodePageColors.TipGround).border(2.dp, CodePageColors.TipFrame, shape).padding(horizontal = 16.dp, vertical = 14.dp)) {
          BalancedText(help, SgType.inter(13, 19, color = CodePageColors.TipText, align = TextAlign.Start), Modifier.fillMaxWidth())
        }
      }
    }
  }
}

/**
 * `protection-code-short-warning-desktop.dc.html`: the page dimmed with rgba(5,5,6,.72), a framed
 * sheet in the middle, 440 wide, radius 28, `#161618` with a 2 `#3A321C` frame and the shadow
 * 0 30 80 rgba(0,0,0,.6), 32 padding, 14 apart: the 64 warning ring, "Your code is short", the two
 * lines, "Choose a longer code" (52, 8 more above it) and "Use this code anyway" (44, `#C9C9CF`).
 * The dim fades in 260 ms, the sheet springs in from 0.96.
 */
@Composable
private fun BoxScope.ShortCodeSheet(entry: CodeEntry, text: @Composable (StringResource) -> String) {
  val dim by animateFloatAsState(if (entry.weak) 1f else 0f, tween(260, easing = SgEasing.Ease))
  val scale by animateFloatAsState(if (entry.weak) 1f else 0.96f, tween(380, easing = SgEasing.Pop))
  if (dim <= 0f && !entry.weak) return
  Box(
    Modifier.matchParentSize().graphicsLayer { alpha = dim }.background(CodePageColors.Dim)
      .then(if (entry.weak) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} else Modifier)
  )
  val title = text(S.sg_calc_w_t)
  val shape = RoundedCornerShape(28.dp)
  Box(Modifier.align(Alignment.Center).width(440.dp).graphicsLayer { alpha = dim; scaleX = scale; scaleY = scale }) {
    SgBoxShadow(shape, SgColors.rgba(0, 0, 0, .6f), offsetY = 30.dp, blur = 80.dp)
    Column(
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(C.surface)
        .border(2.dp, CodePageColors.TipFrame, shape)
        .semantics { paneTitle = title }
        .padding(32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Box(Modifier.size(64.dp).border(2.dp, C.warning, CircleShape), contentAlignment = Alignment.Center) {
        SgIconView(CodePageIcons.warning, 28.dp, C.warning, 2f)
      }
      Text(title, Modifier.semantics { heading() }, style = SgType.title(24, 30))
      Text(text(S.sg_calc_w_p), style = SgType.inter(15, 22, color = C.textSecondary))
      PageButton(text(S.sg_calc_w_a), enabled = entry.weak, onClick = { entry.chooseLonger() }, modifier = Modifier.padding(top = 8.dp), arrow = false, height = 52.dp)
      Box(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).pointerHoverIcon(PointerIcon.Hand)
          .clickable(enabled = entry.weak, role = Role.Button) { entry.useAnyway() },
        contentAlignment = Alignment.Center
      ) {
        Text(text(S.sg_calc_w_b), style = SgType.inter(14, 18, FontWeight.SemiBold, CodePageColors.SheetButton))
      }
    }
  }
}
