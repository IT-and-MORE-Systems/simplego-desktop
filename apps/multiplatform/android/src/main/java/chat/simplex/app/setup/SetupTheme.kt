package chat.simplex.app.setup

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.Inter
import chat.simplex.common.ui.theme.SentinelGold
import chat.simplex.common.ui.theme.SentinelOnGold
import chat.simplex.common.ui.theme.SpaceGrotesk

/**
 * Colours of the approved setup design. The setup screens are always dark, independent of
 * the system light or dark mode; the Light* colours are for the white calculator display in
 * setup mode.
 */
object SetupColors {
  val Background = Color(0xFF0A0A0B)
  val Card = Color(0xFF161618)
  val IconTile = Color(0xFF2A2416)
  val DigitTile = Color(0xFF2A2A2D)
  val Divider = Color(0xFF222225)
  val Text = Color(0xFFF2F2F2)
  val Secondary = Color(0xFFB4B4BA)
  val Hint = Color(0xFF8E8E95)
  val Warning = Color(0xFFFB923C)
  val Gold = SentinelGold
  val OnGold = SentinelOnGold
  val Node = Color(0xFFF5D77A)

  val LightBackground = Color(0xFFFFFFFF)
  val LightButton = Color(0xFFF2F2F3)
  val LightText = Color(0xFF0A0A0B)
  val LightSecondary = Color(0xFF5C5C62)
  val LightCard = Color(0xFFFBF6E8)
  val LightCardText = Color(0xFF3D3D42)
  val LightBarEmpty = Color(0xFFE6E6E8)
  val LightGoldText = Color(0xFF6B5317)
  val LightGoldIcon = Color(0xFF8C6D1F)
  // "Weak" on the white display: 5.2:1 against white (at least 4.5:1), where Warning has 2.3:1
  val LightWarning = Color(0xFFC2410C)
}

/** Headings and the "SENTINEL X" wordmark. */
val SetupHeadingFont: FontFamily = SpaceGrotesk

/**
 * A text style of the design: [size] in sp, [lineHeight] as a multiple of the size as in CSS,
 * no font padding, so that the boxes match the design.
 */
fun setupTextStyle(
  size: Int,
  color: Color,
  weight: FontWeight = FontWeight.Normal,
  lineHeight: Float? = null,
  family: FontFamily = Inter,
  letterSpacing: TextUnit = TextUnit.Unspecified,
  align: TextAlign = TextAlign.Center
): TextStyle = TextStyle(
  fontFamily = family,
  fontSize = size.sp,
  fontWeight = weight,
  color = color,
  lineHeight = if (lineHeight != null) (size * lineHeight).sp else TextUnit.Unspecified,
  letterSpacing = letterSpacing,
  textAlign = align,
  platformStyle = PlatformTextStyle(includeFontPadding = false),
  lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)
