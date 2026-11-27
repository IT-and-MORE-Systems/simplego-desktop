package chat.simplex.common.simplego.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.simplego.ui.*
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource

private val C = SgColors
private val S = MRdesktopMain.strings

/** The colours of the Briefing Desktop 17b design files that the shared SimpleGo design does not name. */
internal object PageColors {
  val Back = Color(0xFF161618)
  val OptionOn = Color(0xFF17150F)
  val OptionOff = Color(0xFF151517)
  val OptionFrame = Color(0xFF26262A)
  val RadioOff = Color(0xFF3A3A40)
  val GoldTop = Color(0xFFE3C25A)
  val GoldBottom = Color(0xFFC9A22E)
}

/** The icons of the 17b design files (24 view box, stroke 1.8), copied from their SVG markup. */
internal object PageIcons {
  val chat = SgIcon("M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-7l-4 3.5V17H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z")
  val calculator = SgIcon(
    "M7.5 3.5h9A2.5 2.5 0 0 1 19 6v12a2.5 2.5 0 0 1-2.5 2.5h-9A2.5 2.5 0 0 1 5 18V6a2.5 2.5 0 0 1 2.5-2.5z",
    "M8.5 7.5h7M8.5 12h.01M12 12h.01M15.5 12h.01M8.5 16h.01M12 16h.01M15.5 16h.01"
  )
  val back = SgIcon("M15 5l-7 7 7 7")
  val arrow = SgIcon("M5 12h14M13 6l6 6-6 6")
  val servers = SgIcon("M4 5h16v6H4zM4 13h16v6H4zM8 8h.01M8 16h.01")
  val shield = SgIcon("M12 3.5l7 3v5c0 4.5-3 7.8-7 9-4-1.2-7-4.5-7-9v-5zM9.5 12l2 2 3.5-4")
  val person = SgIcon("M15.5 8.5a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0zM5 19.5a7 7 0 0 1 14 0")
  val check = SgIcon("M5 12.5l4.5 4.5L19 7.5")
}

/** `.lab`: Inter 12 / 16 weight 700, 1.6 letter spacing, gold. */
internal fun labelStyle() = SgType.inter(12, 16, FontWeight.Bold, C.gold, align = TextAlign.Start, letterSpacing = 1.6.sp)

/**
 * The content of a two-half page of the 17b files (the choice and the last page): the right half from
 * 92 below the panel's top to 36 above its bottom, a 384 wide column centred in it.
 */
@Composable
internal fun HalfPage(content: @Composable ColumnScope.() -> Unit) {
  Box(Modifier.fillMaxSize().padding(top = 92.dp, bottom = 36.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.width(384.dp), content = content)
  }
}

/** `.back` at the panel's top left (32 / 32): 44, `#161618`, the gold chevron (20, stroke 2.4); it fades in 200 ms. */
@Composable
internal fun PanelBack(visible: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(200, easing = SgEasing.Ease))
  if (alpha <= 0f && !visible) return
  Box(
    modifier
      .size(44.dp)
      .graphicsLayer { this.alpha = alpha }
      .clip(CircleShape)
      .background(PageColors.Back)
      .then(
        if (visible) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }
        else Modifier.clearAndSetSemantics {}
      ),
    contentAlignment = Alignment.Center
  ) {
    SgIconView(PageIcons.back, 20.dp, C.gold, 2.4f)
  }
}

/**
 * The gold button inside a 17b page: 56 high, the gradient `#E3C25A` to `#C9A22E`, Inter 16 weight
 * 600 `#0A0A0B`, the arrow 8 after the label. Pressed it springs to 0.97 as the plate does; disabled
 * it takes the plate's disabled look.
 */
@Composable
internal fun PageButton(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, arrow: Boolean = true, height: Dp = 56.dp) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, tween(200, easing = SgEasing.Press))
  val fg by animateColorAsState(if (enabled) C.onGold else C.disabled, tween(220, easing = SgEasing.Ease))
  val shape = RoundedCornerShape(height / 2)
  Row(
    modifier
      .fillMaxWidth()
      .height(height)
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .clip(shape)
      .then(if (enabled) Modifier.background(Brush.verticalGradient(listOf(PageColors.GoldTop, PageColors.GoldBottom))) else Modifier.background(C.surface))
      .pointerHoverIcon(PointerIcon.Hand)
      .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, style = SgType.inter(16, 22, FontWeight.SemiBold, fg), maxLines = 1, softWrap = false)
    if (arrow) SgIconView(PageIcons.arrow, 18.dp, fg, 2.4f)
  }
}

/** The 48 (or 40) ring of the 17b pages: 2 gold on the radial ground, the icon `#F7E7A6`, no glow. */
@Composable
internal fun PageRing(icon: SgIcon, size: Dp, iconSize: Dp) {
  LeuchtRing(size, glowBlur = 0.dp, glowColor = Color.Transparent) { SgIconView(icon, iconSize, C.goldPale, 1.8f) }
}

/**
 * `protection-mode-choice-desktop.dc.html`, the right half: "OPTIONAL", "Protection mode", the line,
 * the two options (Off preselected, On) and "Continue". No word of the title repeats in the
 * options (Briefing Desktop 17b, section 2).
 */
@Composable
internal fun ColumnScope.ProtectionChoiceScene(flow: ActivationFlow, text: @Composable (StringResource) -> String) {
  Text(text(S.sg_pm_optional), Modifier.sgItem(0), style = labelStyle())
  Text(
    text(S.sg_pm_title), Modifier.padding(top = 12.dp).fillMaxWidth().sgItem(1).semantics { heading() },
    style = SgType.title(28, 34).copy(textAlign = TextAlign.Start)
  )
  BalancedText(text(S.sg_pm_sub), SgType.inter(15, 22, color = C.textSecondary, align = TextAlign.Start), Modifier.padding(top = 10.dp).fillMaxWidth().sgItem(2))
  Column(Modifier.padding(top = 24.dp).fillMaxWidth().selectableGroup().sgItem(3), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    OptionCard(PageIcons.chat, text(S.sg_pm_off), text(S.sg_pm_off_sub), !flow.protection, enabled = !flow.codeSet) { flow.selectProtection(false) }
    OptionCard(PageIcons.calculator, text(S.sg_pm_on), text(S.sg_pm_on_sub), flow.protection) { flow.selectProtection(true) }
  }
  PageButton(text(S.sg_act_p3), enabled = !flow.busy, onClick = { flow.continueProtection() }, modifier = Modifier.padding(top = 28.dp).sgItem(4))
}

/**
 * An option of the choice: radius 20, 18 / 20 padding, a 2 frame (gold on `#17150F` when chosen,
 * `#26262A` on `#151517` else), the 48 ring with its 22 icon, 16 apart from the title (16 / 22, 600)
 * and its line (13 / 18), and the 22 radio (gold with a 10 dot, or `#3A3A40`).
 */
@Composable
private fun OptionCard(icon: SgIcon, title: String, sub: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
  val frame by animateColorAsState(if (selected) C.gold else PageColors.OptionFrame, tween(200, easing = SgEasing.Ease))
  val ground by animateColorAsState(if (selected) PageColors.OptionOn else PageColors.OptionOff, tween(200, easing = SgEasing.Ease))
  val shape = RoundedCornerShape(20.dp)
  Row(
    Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(ground)
      .border(2.dp, frame, shape)
      .pointerHoverIcon(PointerIcon.Hand)
      .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
      .padding(horizontal = 20.dp, vertical = 18.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    PageRing(icon, 48.dp, 22.dp)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(title, style = SgType.inter(16, 22, FontWeight.SemiBold, align = TextAlign.Start))
      BalancedText(sub, SgType.inter(13, 18, color = C.textSecondary, align = TextAlign.Start), Modifier.fillMaxWidth())
    }
    val radio by animateColorAsState(if (selected) C.gold else PageColors.RadioOff, tween(200, easing = SgEasing.Ease))
    Box(Modifier.size(22.dp).border(2.dp, radio, CircleShape), contentAlignment = Alignment.Center) {
      val dot by animateFloatAsState(if (selected) 1f else 0f, tween(200, easing = SgEasing.Ease))
      Box(Modifier.size(10.dp).graphicsLayer { alpha = dot; scaleX = dot; scaleY = dot }.clip(CircleShape).background(C.gold))
    }
  }
}

/** A row of the last page: what it says, its line, and its end (the check, or "Pending"). */
internal class DoneRow(val icon: SgIcon, val title: StringResource, val sub: StringResource, val pending: Boolean = false)

/**
 * The rows of `setup-done-desktop.dc.html`: own servers, Tor (in `direct` the direct connections),
 * the support contact ("Pending" until the support confirmed it), and "Protection mode on" only when
 * it was turned on.
 */
internal fun doneRows(viaTor: Boolean, supportConnected: Boolean, protectionOn: Boolean): List<DoneRow> = listOfNotNull(
  DoneRow(PageIcons.servers, S.sg_act_g1, S.sg_done_srv_sub),
  if (viaTor) DoneRow(PageIcons.shield, S.sg_act_gTor, S.sg_done_tor_sub) else DoneRow(PageIcons.shield, S.sg_act_gDir, S.sg_done_dir_sub),
  DoneRow(PageIcons.person, S.sg_done_support, if (supportConnected) S.sg_conn_support_connected else S.sg_done_support_sub, pending = !supportConnected),
  if (protectionOn) DoneRow(PageIcons.calculator, S.sg_done_pm, S.sg_done_pm_sub) else null,
)

/**
 * `setup-done-desktop.dc.html`, the right half: "READY", "All set", the line, the card of
 * [doneRows] (`#151517`, radius 20, 4 / 18 padding; rows 12 high padding, 14 apart, 1 `#1E1E21`
 * between them; the 40 ring with its 20 icon, the title 15 / 20, the line 13 / 18; the gold check 18,
 * or "Pending" 12 / 600) and "Open SimpleGo". No back button.
 */
@Composable
internal fun ColumnScope.SetupDoneScene(flow: ActivationFlow, text: @Composable (StringResource) -> String) {
  Text(text(S.sg_done_label), Modifier.sgItem(0), style = labelStyle())
  Text(
    text(S.sg_done_title), Modifier.padding(top = 12.dp).fillMaxWidth().sgItem(1).semantics { heading() },
    style = SgType.title(28, 34).copy(textAlign = TextAlign.Start)
  )
  BalancedText(text(S.sg_done_sub), SgType.inter(15, 22, color = C.textSecondary, align = TextAlign.Start), Modifier.padding(top = 8.dp).fillMaxWidth().sgItem(2))
  Column(Modifier.padding(top = 18.dp).fillMaxWidth().sgItem(3).clip(RoundedCornerShape(20.dp)).background(PageColors.OptionOff).padding(horizontal = 18.dp, vertical = 4.dp)) {
    doneRows(flow.readyViaTor(), flow.supportConnected, flow.codeSet).forEachIndexed { i, row ->
      if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(C.rowDivider))
      Row(Modifier.fillMaxWidth().sgRow(i).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PageRing(row.icon, 40.dp, 20.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(text(row.title), style = SgType.inter(15, 20, FontWeight.SemiBold, align = TextAlign.Start))
          BalancedText(text(row.sub), SgType.inter(13, 18, color = C.textSecondary, align = TextAlign.Start), Modifier.fillMaxWidth())
        }
        if (row.pending) Text(text(S.sg_done_pending), style = SgType.inter(12, 16, FontWeight.SemiBold, C.textSecondary))
        else SgIconView(PageIcons.check, 18.dp, C.gold, 2.4f)
      }
    }
  }
  PageButton(text(S.sg_done_open), enabled = true, onClick = { flow.goToChats() }, modifier = Modifier.padding(top = 24.dp).sgItem(4))
}
