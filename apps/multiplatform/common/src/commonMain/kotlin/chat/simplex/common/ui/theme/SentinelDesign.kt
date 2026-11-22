package chat.simplex.common.ui.theme

import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * SENTINEL X: the colours of the approved messenger designs (chat list, dock, Start menu,
 * security centre). The dark values are the ones of the design files; the light values are
 * derived as in Briefing 06: white surfaces, gold buttons with near-black text, darker gold
 * for text and icon accents. The screen background is the one of the current theme, so that
 * the screens match the chats.
 */
data class SentinelPalette(
  val background: Color,
  /** Segments, tiles, the segmented control. */
  val surface: Color,
  /** The Start menu sheet. */
  val sheet: Color,
  /** Separators of the chat list. */
  val line: Color,
  /** Separators of the security centre. */
  val lineStrong: Color,
  val tileBorder: Color,
  /** Discs behind initials and icons. */
  val disc: Color,
  /** Gold for icons, initials and text on [surface] and [background]. */
  val gold: Color,
  /** Gold for filled surfaces (badges, the selected segment). */
  val goldFill: Color,
  val onGold: Color,
  val text: Color,
  val tileText: Color,
  val sideText: Color,
  val secondary: Color,
  val secondaryStrong: Color,
  val dim: Color,
  val closeBorder: Color,
  val handleOnGold: Color,
  val handleOnSurface: Color,
  val routeLine: Color,
  val routeLight: Color,
  val stationHighlight: Color,
  val stationShade: Color,
  val cardTop: Color,
  val cardBottom: Color,
  val cardBorder: Color,
  val ringFilled: Color,
  val ringEmpty: Color,
  val warning: Color,
  val onWarning: Color,
)

object SentinelDesign {
  val GoldTop = Color(0xFFE2C25A)
  val Gold = Color(0xFFD4AF37)
  val GoldBottom = Color(0xFFBE9A2C)

  /** The background of the route card: radial, 120% x 90% at the top centre. */
  fun cardGradient(palette: SentinelPalette, width: Float, height: Float): Brush = Brush.radialGradient(
    0f to palette.cardTop, 0.6f to palette.cardBottom, 1f to palette.cardBottom,
    center = Offset(width / 2, 0f),
    radius = maxOf(width * 1.2f, height * 0.9f).coerceAtLeast(1f)
  )

  val Dark = SentinelPalette(
    background = Color(0xFF0A0A0B),
    surface = Color(0xFF161618),
    sheet = Color(0xFF0F0F11),
    line = Color(0xFF1E1E21),
    lineStrong = Color(0xFF222225),
    tileBorder = Color(0xFF232326),
    disc = Color(0xFF2A2416),
    gold = Gold,
    goldFill = Gold,
    onGold = Color(0xFF0A0A0B),
    text = Color(0xFFF2F2F2),
    tileText = Color(0xFFEDEDEF),
    sideText = Color(0xFFE8E8EA),
    secondary = Color(0xFF9C9CA3),
    secondaryStrong = Color(0xFFB4B4BA),
    dim = Color(0xB8050506),
    closeBorder = Color(0xFF3A321C),
    handleOnGold = Color(0x730A0A0B),
    handleOnSurface = Color(0x59F2F2F2),
    routeLine = Color(0xFF3A321C),
    routeLight = Color(0xFFFFF3C4),
    stationHighlight = Color(0xFFF7E7A6),
    stationShade = Color(0xFFC9A232),
    cardTop = Color(0xFF1D190E),
    cardBottom = Color(0xFF111113),
    cardBorder = Color(0xFF2A2416),
    ringFilled = Color(0xFFF7E7A6),
    ringEmpty = Color(0xFF2E2816),
    warning = Color(0xFFFB923C),
    onWarning = Color(0xFF0A0A0B),
  )

  val Light = SentinelPalette(
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFF2F2F3),
    sheet = Color(0xFFFFFFFF),
    line = Color(0xFFE6E6E8),
    lineStrong = Color(0xFFE6E6E8),
    tileBorder = Color(0xFFE6E6E8),
    disc = Color(0xFFF6EFD9),
    gold = SentinelGoldDark,
    goldFill = Gold,
    onGold = Color(0xFF0A0A0B),
    text = Color(0xFF0A0A0B),
    tileText = Color(0xFF0A0A0B),
    sideText = Color(0xFF0A0A0B),
    secondary = Color(0xFF5C5C62),
    secondaryStrong = Color(0xFF3D3D42),
    dim = Color(0x590A0A0B),
    closeBorder = Color(0xFFEDE2C0),
    handleOnGold = Color(0x730A0A0B),
    handleOnSurface = Color(0x400A0A0B),
    routeLine = Color(0xFFEDE2C0),
    routeLight = Color(0xFF8C6D1F),
    stationHighlight = Color(0xFFF7E7A6),
    stationShade = Color(0xFFB8921F),
    cardTop = Color(0xFFFBF6E8),
    cardBottom = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFEDE2C0),
    ringFilled = SentinelGoldDark,
    ringEmpty = Color(0xFFEDE2C0),
    warning = Color(0xFFC2410C),
    onWarning = Color(0xFFFFFFFF),
  )
}

/** The palette of the current theme, with its background. */
@Composable
fun sentinelPalette(): SentinelPalette {
  val base = if (isInDarkTheme()) SentinelDesign.Dark else SentinelDesign.Light
  val background = MaterialTheme.colors.background
  return if (background == base.background) base else base.copy(background = background)
}

/**
 * A text style of the designs: [size] in sp, [lineHeight] as a multiple of the size as in CSS,
 * centred in its line box as in the browser.
 */
fun sentinelTextStyle(
  size: Float,
  color: Color,
  weight: FontWeight = FontWeight.Normal,
  family: FontFamily = Inter,
  lineHeight: Float? = null,
  letterSpacing: TextUnit = TextUnit.Unspecified,
  align: TextAlign = TextAlign.Start
): TextStyle = TextStyle(
  fontFamily = family,
  fontSize = size.sp,
  fontWeight = weight,
  color = color,
  lineHeight = if (lineHeight != null) (size * lineHeight).sp else TextUnit.Unspecified,
  letterSpacing = letterSpacing,
  textAlign = align,
  lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
  // Balanced lines, never one word alone on a line (SimpleGo design rule)
  lineBreak = LineBreak.Heading
)

