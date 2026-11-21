package chat.simplex.common.simplego.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The glow of a round element: CSS box-shadow `0 0 <blur> <spread> <color>` around a circle (and the
 * glow of the stars). A box-shadow is the element's shape grown by the spread and blurred with a
 * Gaussian of standard deviation blur / 2; for a disc that is a radial profile, computed here
 * once per size and drawn as a radial gradient, so it needs no layer.
 */
object SgDiscGlow {
  private const val STOPS = 28
  private val cache = HashMap<Long, FloatArray>()

  /** Intensity (0 to 1) at the stop radii 0 .. radius + 3 sigma, for a disc of [radius] blurred with [sigma]. */
  private fun profile(radius: Float, sigma: Float): FloatArray {
    val key = (radius * 64f).toLong() * 1_000_003L + (sigma * 64f).toLong()
    cache[key]?.let { return it }
    val outer = radius + 3f * sigma
    val out = FloatArray(STOPS) { i -> blurredDisc(outer * i / (STOPS - 1), radius, sigma) }
    cache[key] = out
    return out
  }

  // The disc convolved with a 2D Gaussian, at distance r from its centre (Simpson's rule over the radius)
  private fun blurredDisc(r: Float, radius: Float, sigma: Float): Float {
    val n = 200
    val h = radius / n
    var sum = 0.0
    for (k in 0..n) {
      val rho = k * h
      val w = if (k == 0 || k == n) 1.0 else if (k % 2 == 1) 4.0 else 2.0
      val s2 = (sigma * sigma).toDouble()
      val x = r * rho / s2
      val d = (r - rho).toDouble()
      sum += w * (rho / s2) * exp(-d * d / (2 * s2)) * i0e(x)
    }
    return (sum * h / 3.0).toFloat().coerceIn(0f, 1f)
  }

  // exp(-x) I0(x), Abramowitz and Stegun 9.8.1 and 9.8.2
  private fun i0e(x: Double): Double {
    return if (x <= 3.75) {
      val t = (x / 3.75) * (x / 3.75)
      (1 + t * (3.5156229 + t * (3.0899424 + t * (1.2067492 + t * (0.2659732 + t * (0.0360768 + t * 0.0045813)))))) * exp(-x)
    } else {
      val t = 3.75 / x
      (0.39894228 + t * (0.01328592 + t * (0.00225319 + t * (-0.00157565 + t * (0.00916281 + t * (-0.02057706 +
        t * (0.02635537 + t * (-0.01647633 + t * 0.00392377)))))))) / sqrt(x)
    }
  }

  /** box-shadow `0 0 [blur] [spread] [color]` of a circle of [radius] around [center]. */
  fun DrawScope.drawDiscGlow(center: Offset, radius: Float, blur: Float, spread: Float, color: Color, alpha: Float = 1f) {
    val r = radius + spread
    val sigma = max(blur / 2f, 0.01f)
    val p = profile(r, sigma)
    val outer = r + 3f * sigma
    val stops = Array(STOPS) { i -> (i.toFloat() / (STOPS - 1)) to color.copy(alpha = color.alpha * p[i]) }
    drawCircle(Brush.radialGradient(*stops, center = center, radius = outer), radius = outer, center = center, alpha = alpha)
  }
}

/**
 * CSS box-shadow of any shape: the shape grown by [spread], moved by the offsets and blurred with a
 * Gaussian of standard deviation [blur] / 2, in a layer large enough to hold the whole blur. Put
 * it first in a Box, behind the element; it has the element's size.
 */
@Composable
fun BoxScope.SgBoxShadow(
  shape: Shape,
  color: Color,
  offsetX: Dp = 0.dp,
  offsetY: Dp = 0.dp,
  blur: Dp,
  spread: Dp = 0.dp,
  alpha: () -> Float = { 1f },
  modifier: Modifier = Modifier,
) {
  Box(
    modifier
      .matchParentSize()
      .layout { m, c ->
        val pad = (blur.toPx() * 1.5f + spread.toPx() + max(offsetX.toPx(), offsetY.toPx()) + 2f).toInt()
        val w = c.maxWidth
        val h = c.maxHeight
        val p = m.measure(Constraints.fixed(w + 2 * pad, h + 2 * pad))
        layout(w, h) { p.place(-pad, -pad) }
      }
      .graphicsLayer {
        this.alpha = alpha().coerceIn(0f, 1f)
        renderEffect = sgBlurEffect(blur.toPx() / 2f)
      }
      .drawBehind {
        val pad = (blur.toPx() * 1.5f + spread.toPx() + max(offsetX.toPx(), offsetY.toPx()) + 2f).toInt().toFloat()
        val s = spread.toPx()
        val inner = Size(size.width - 2 * pad + 2 * s, size.height - 2 * pad + 2 * s)
        if (inner.width <= 0f || inner.height <= 0f) return@drawBehind
        translate(pad - s + offsetX.toPx(), pad - s + offsetY.toPx()) {
          drawOutline(shape.createOutline(inner, layoutDirection, this), color)
        }
      }
  )
}
