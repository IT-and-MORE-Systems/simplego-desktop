package chat.simplex.common.simplego.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.Inter
import chat.simplex.common.ui.theme.SpaceGrotesk

/**
 * SimpleGo: the values of the shared SimpleGo design (Claude Design, the phone setup assistant and
 * the desktop screens copied from it). Every value is copied from the design files; nothing here is
 * estimated. Dark only.
 */
object SgColors {
  val ground = Color(0xFF0A0A0B)
  val surface = Color(0xFF161618)
  val sheet = Color(0xFF0F0F11)
  val divider = Color(0xFF232326)
  val rowDivider = Color(0xFF1E1E21)
  val fieldBorder = Color(0xFF3A321C)
  val ringGround = Color(0xFF2A2416)
  val goldDim = Color(0xFF8C6D1F)
  val gold = Color(0xFFD4AF37)
  val goldBright = Color(0xFFE2C25A)
  val goldDeep = Color(0xFFBE9A2C)
  val goldPale = Color(0xFFF7E7A6)
  val goldLight = Color(0xFFFFF3C4)
  val glint = Color(0xFFFFFBEA)
  val goldShade = Color(0xFFC9A232)
  val onGold = Color(0xFF0A0A0B)
  val text = Color(0xFFF2F2F2)
  val textSecondary = Color(0xFF9C9CA3)
  val textMuted = Color(0xFFB4B4BA)
  val disabled = Color(0xFF5C5C62)
  val warning = Color(0xFFFB923C)
  /** The browser's own placeholder colour, which the design files leave at its default. */
  val placeholder = Color(0xFF757575)

  fun rgba(r: Int, g: Int, b: Int, a: Float) = Color(r, g, b, (a * 255f + 0.5f).toInt())
}

/** The curves of the design files: cubic-bezier(...) as written there, and CSS's named ones. */
object SgEasing {
  /** CSS `ease`. */
  val Ease: Easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
  /** The old scene closes into the line. */
  val Close: Easing = CubicBezierEasing(0.7f, 0f, 0.84f, 0f)
  /** The new scene opens out of the line. */
  val Open: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
  /** The light fields, the star field and the drawn rings. */
  val Glide: Easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
  val BeamStart: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
  val BeamFade: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
  val Glint: Easing = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)
  /** The press of the plate (overshoots). */
  val Press: Easing = CubicBezierEasing(0.3f, 1.4f, 0.5f, 1f)
  val Pop: Easing = CubicBezierEasing(0.3f, 1.35f, 0.5f, 1f)
  val Shake: Easing = CubicBezierEasing(0.36f, 0.07f, 0.19f, 0.97f)
  val Enter: Easing = CubicBezierEasing(0.2f, 0.85f, 0.25f, 1f)
}

/** The type of the design files: Space Grotesk for titles and the code, Inter for everything else. */
object SgType {
  /** CSS line boxes: the half-leading above and below each line, nothing trimmed. */
  private val cssLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

  fun title(size: Int = 28, line: Int = 34, color: Color = SgColors.text) = TextStyle(
    fontFamily = SpaceGrotesk, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight.SemiBold, color = color,
    textAlign = TextAlign.Center, lineHeightStyle = cssLines, lineBreak = LineBreak.Heading
  )

  fun grotesk(size: Int, line: Int, weight: FontWeight, color: Color = SgColors.text, letterSpacing: TextUnit = TextUnit.Unspecified, align: TextAlign = TextAlign.Center) = TextStyle(
    fontFamily = SpaceGrotesk, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, color = color, letterSpacing = letterSpacing,
    textAlign = align, lineHeightStyle = cssLines
  )

  fun inter(
    size: Int,
    line: Int,
    weight: FontWeight = FontWeight.Normal,
    color: Color = SgColors.text,
    align: TextAlign = TextAlign.Center,
    letterSpacing: TextUnit = TextUnit.Unspecified,
  ) = TextStyle(
    fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, color = color, textAlign = align,
    letterSpacing = letterSpacing, lineHeightStyle = cssLines, lineBreak = LineBreak.Paragraph
  )
}
