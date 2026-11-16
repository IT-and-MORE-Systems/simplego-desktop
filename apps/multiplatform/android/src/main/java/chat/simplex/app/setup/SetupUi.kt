package chat.simplex.app.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import chat.simplex.app.R

/**
 * Top padding of a setup screen: the design's 56 dp from the top edge, but always below the
 * status bar.
 */
@Composable
fun setupTopPadding(): Dp {
  val density = LocalDensity.current
  val statusBar = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
  return max(56.dp, statusBar + 8.dp)
}

/**
 * The frame of every dark setup screen: the top row (a back button or nothing in the left
 * 44 dp slot, the language switch centred, an empty 44 dp slot on the right), the content
 * centred in the remaining space (it scrolls only if it does not fit), and the one primary
 * button 36 dp above the bottom edge plus the navigation bar or keyboard inset.
 */
@Composable
fun SetupScreen(
  primary: String?,
  onPrimary: () -> Unit,
  primaryEnabled: Boolean = true,
  onBack: (() -> Unit)? = null,
  gap: Dp,
  centerItems: Boolean = true,
  content: @Composable ColumnScope.() -> Unit
) {
  val bottomInset = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
  Column(
    Modifier
      .fillMaxSize()
      .background(SetupColors.Background)
      .padding(start = 24.dp, end = 24.dp, top = setupTopPadding(), bottom = 36.dp + bottomInset)
  ) {
    SetupTopRow(left = if (onBack != null) { { RoundButton(SetupIcons.Back, setupString(R.string.setup_back), light = false, onBack) } } else null)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
      Column(
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .heightIn(min = maxHeight),
        verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
        horizontalAlignment = if (centerItems) Alignment.CenterHorizontally else Alignment.Start,
        content = content
      )
    }
    if (primary != null) {
      Spacer(Modifier.height(20.dp))
      PrimaryButton(primary, primaryEnabled, onPrimary)
    }
  }
}

/** Language switch exactly centred; [left] in a 44 dp slot, the right slot stays empty. */
@Composable
fun SetupTopRow(left: (@Composable () -> Unit)?, light: Boolean = false) {
  Box(Modifier.fillMaxWidth().height(44.dp)) {
    if (left != null) {
      Box(Modifier.align(Alignment.CenterStart).size(44.dp)) { left() }
    }
    Box(Modifier.align(Alignment.Center).padding(horizontal = 44.dp)) {
      LanguageSwitch(light)
    }
  }
}

/** The 44 dp round back button (dark screens) or close button (calculator display). */
@Composable
fun RoundButton(icon: SetupIcon, description: String, light: Boolean, onClick: () -> Unit) {
  Box(
    Modifier
      .size(44.dp)
      .clip(CircleShape)
      .background(if (light) SetupColors.LightButton else SetupColors.Card)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center
  ) {
    SetupIconView(icon, 20.dp, if (light) SetupColors.LightText else SetupColors.Text)
  }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean, onClick: () -> Unit) {
  Box(
    Modifier
      .fillMaxWidth()
      .height(56.dp)
      .alpha(if (enabled) 1f else 0.4f)
      .clip(RoundedCornerShape(16.dp))
      .background(SetupColors.Gold)
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center
  ) {
    Text(text, style = setupTextStyle(17, SetupColors.OnGold, FontWeight.SemiBold))
  }
}

/** The secondary choice of a screen, a pill in the content. */
@Composable
fun SecondaryPill(text: String, onClick: () -> Unit) {
  Box(
    Modifier
      .height(44.dp)
      .clip(RoundedCornerShape(22.dp))
      .background(SetupColors.Card)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 20.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(text, style = setupTextStyle(15, SetupColors.Text, FontWeight.Medium))
  }
}

/** A round tile with a gold border and an icon, as on the name and the code message screens. */
@Composable
fun CircleTile(icon: SetupIcon, size: Dp, iconSize: Dp) {
  Box(
    Modifier
      .size(size)
      .clip(CircleShape)
      .background(SetupColors.IconTile)
      .border(2.dp, SetupColors.Gold, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    SetupIconView(icon, iconSize, SetupColors.Gold)
  }
}

/** Heading and one line below it, centred. */
@Composable
fun TitleBlock(title: String, text: String, titleSize: Int, gap: Dp) {
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(title, style = setupTextStyle(titleSize, SetupColors.Text, FontWeight.SemiBold, 1.2f, SetupHeadingFont))
    Text(text, style = setupTextStyle(16, SetupColors.Secondary, lineHeight = 1.5f))
  }
}

/** Three segments of 6 dp, the first [filled] in [color]. */
@Composable
fun StrengthBar(filled: Int, color: Color, empty: Color, modifier: Modifier = Modifier) {
  Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    for (i in 0 until 3) {
      Box(Modifier.weight(1f).height(6.dp).background(if (i < filled) color else empty, RoundedCornerShape(3.dp)))
    }
  }
}
