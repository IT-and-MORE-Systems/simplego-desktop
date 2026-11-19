package chat.simplex.common.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.pow

/** The gold gradient of the designs, top to bottom: #E2C25A 0%, #D4AF37 55%, #BE9A2C 100%. */
fun Modifier.sentinelGoldBackground(): Modifier =
  background(Brush.verticalGradient(0f to SentinelDesign.GoldTop, 0.55f to SentinelDesign.Gold, 1f to SentinelDesign.GoldBottom))

/**
 * The slow glow of the Start button: the CSS animation "glow" of the design, 3.2 s, ease in and
 * out, without end. From "0 0 0 0 transparent, 0 8px 24px gold 18%" to "0 0 0 4px gold 16%,
 * 0 8px 28px gold 28%" and back. The blur is drawn as stacked rounded rectangles, the same on
 * every platform. It runs only while the button is on screen.
 */
@Composable
fun Modifier.sentinelGlow(shape: Shape, enabled: Boolean = true): Modifier {
  if (!enabled) return this
  val transition = rememberInfiniteTransition("sentinelGlow")
  val p by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), "glow")
  return drawBehind { drawGlow(shape, p) }
}

private const val GLOW_LAYERS = 32

fun DrawScope.drawGlow(shape: Shape, p: Float, color: Color = SentinelDesign.Gold) {
  val outline = shape.createOutline(size, layoutDirection, this) as? Outline.Rounded ?: return
  val base = outline.roundRect
  // The blurred shadow, 8 dp lower: a CSS blur of B has a standard deviation of B / 2, so the edge
  // fades over about 1.5 B. One layer per step, each with the same share of the alpha.
  val blur = (24f + 4f * p) * density
  val alpha = 0.18f + 0.10f * p
  val layerAlpha = 1f - (1f - alpha).pow(1f / GLOW_LAYERS)
  val range = blur * 1.5f
  translate(top = 8f * density) {
    for (k in 0 until GLOW_LAYERS) {
      val e = range * (k + 0.5f) / GLOW_LAYERS - range / 2
      drawPath(Path().apply { addRoundRect(base.inflate(e)) }, color.copy(alpha = layerAlpha))
    }
  }
  // The 4 dp spread ring
  val spread = 4f * density * p
  if (spread > 0f) drawPath(Path().apply { addRoundRect(base.inflate(spread)) }, color.copy(alpha = 0.16f * p))
}

/** [this] grown by [d] on every side (shrunk for a negative [d]), the corner radii with it. */
fun RoundRect.inflate(d: Float): RoundRect {
  fun r(c: CornerRadius) = CornerRadius((c.x + d).coerceAtLeast(0f), (c.y + d).coerceAtLeast(0f))
  return RoundRect(
    left - d, top - d, right + d, bottom + d,
    topLeftCornerRadius = r(topLeftCornerRadius),
    topRightCornerRadius = r(topRightCornerRadius),
    bottomRightCornerRadius = r(bottomRightCornerRadius),
    bottomLeftCornerRadius = r(bottomLeftCornerRadius)
  )
}
