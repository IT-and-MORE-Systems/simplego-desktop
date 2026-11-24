package chat.simplex.common.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import kotlin.math.pow

/**
 * SimpleGo: the tokens and motion of the approved main screen (Briefing B13b, design export
 * `.sentinelx/design/simplego/`). Values are the ones of the design files and the briefing.
 */
object SimpleGo {
  val Gold = Color(0xFFD4AF37)
  val GoldLight = Color(0xFFF7E7A6)
  val Glint = Color(0xFFFFF3C4)
  val Background = Color(0xFF0A0A0B)
  val Surface = Color(0xFF161618)
  val Sheet = Color(0xFF0F0F11)
  val DiscTop = Color(0xFF2A2416)
  val RouteLine = Color(0xFF3A321C)
  val Text = Color(0xFFF2F2F2)
  val Secondary = Color(0xFF9C9CA3)
  val SecondaryStrong = Color(0xFFB4B4BA)
  val Warning = Color(0xFFFB923C)
  val Hairline = Color(0xFF1E1E21)
  val OnGold = Color(0xFF0A0A0B)
  val QrGround = Color(0xFFF2F2F2)
  val ScanGround = Color(0xFF050506)
  val ScanLight = Color(0xFF16140D)

  /** The springs of the briefing (stiffness, damping ratio). */
  fun <T> stage(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 260f)
  fun <T> press(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 700f)
  fun <T> go(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 320f)
  fun <T> item(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 150f)
  fun <T> msg(): SpringSpec<T> = spring(dampingRatio = 0.78f, stiffness = 220f)

  /** The dark ground of round elements: radial from #2A2416 at the top to #0F0F11 (120% x 140% at 50% 0%, 0% to 70%). */
  fun discBrush(width: Float, height: Float): Brush = Brush.radialGradient(
    0f to DiscTop, 0.7f to Sheet, 1f to Sheet,
    center = Offset(width / 2, 0f),
    radius = maxOf(width * 1.2f, height * 1.4f, 1f)
  )
}

/** The dark disc ground as a background. */
fun Modifier.simpleGoDisc(shape: Shape = CircleShape): Modifier =
  clip(shape).drawBehind { drawRect(SimpleGo.discBrush(size.width, size.height)) }

/**
 * A soft glow around [shape] as the CSS "box-shadow: 0 0 [radius] [color]": stacked shapes, the
 * same on every platform. Drawn behind the content, outside the bounds.
 */
fun Modifier.simpleGoGlow(radius: Dp, color: Color, shape: Shape = CircleShape): Modifier = drawBehind {
  val outline = shape.createOutline(size, layoutDirection, this)
  val blur = radius.toPx()
  if (blur <= 0f) return@drawBehind
  val layers = 24
  val layerAlpha = 1f - (1f - color.alpha).pow(1f / layers)
  val range = blur * 1.5f
  for (k in 0 until layers) {
    val e = range * (k + 0.5f) / layers - range / 2
    if (e <= 0f) continue
    val path = Path()
    when (outline) {
      is Outline.Rounded -> path.addRoundRect(outline.roundRect.inflate(e))
      is Outline.Rectangle -> path.addRoundRect(androidx.compose.ui.geometry.RoundRect(outline.rect.inflate(e), androidx.compose.ui.geometry.CornerRadius(e)))
      is Outline.Generic -> path.addPath(outline.path)
    }
    drawPath(path, color.copy(alpha = layerAlpha))
  }
}

/**
 * The "Leuchtring" icon: a circle with a gold ring (2 dp, 2.5 dp from 52 dp up; never thinner
 * than 2 dp), the dark disc ground, a gold glow of 14 dp at 25 %, and the line icon in
 * #F7E7A6 with a small gold glow.
 */
@Composable
fun Leuchtring(icon: SentinelIcon, size: Dp, iconSize: Dp = if (size >= 52.dp) 24.dp else if (size >= 42.dp) 22.dp else 20.dp, modifier: Modifier = Modifier) {
  val ring = if (size >= 52.dp) 2.5.dp else 2.dp
  Box(
    modifier
      .size(size)
      .simpleGoGlow(14.dp, SimpleGo.Gold.copy(alpha = 0.25f))
      .simpleGoDisc()
      .border(ring, SimpleGo.Gold, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    GlowingLineIcon(icon, iconSize, SimpleGo.GoldLight)
  }
}

/** A line icon with a small gold glow (CSS "drop-shadow 0 0 4px gold 80 %"). */
@Composable
fun GlowingLineIcon(icon: SentinelIcon, size: Dp, color: Color, modifier: Modifier = Modifier) {
  Box(modifier.size(size), contentAlignment = Alignment.Center) {
    // The glow: the icon drawn wider in gold at low alpha, behind the icon itself
    SentinelIconView(SentinelIcon(icon.strokeWidth * 3.2f, icon.paths, icon.viewport), size, SimpleGo.Gold.copy(alpha = 0.28f))
    SentinelIconView(icon, size, color)
  }
}

/** The SimpleGo mark: simplego-mark-gold.svg, imported unchanged as an image resource. */
@Composable
fun SimpleGoMark(size: Dp, modifier: Modifier = Modifier) {
  Image(painterResource(MR.images.simplego_mark_gold), contentDescription = null, modifier = modifier.size(size))
}

/** The SimpleGo wordmark: simplego-wordmark.svg, imported unchanged, [height] high at its own aspect ratio. */
@Composable
fun SimpleGoWordmark(height: Dp, modifier: Modifier = Modifier) {
  val painter = painterResource(MR.images.simplego_wordmark)
  val ratio = painter.intrinsicSize.width / painter.intrinsicSize.height
  Image(painter, contentDescription = "SimpleGo", modifier = modifier.height(height).aspectRatio(ratio))
}
