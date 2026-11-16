package chat.simplex.app.setup

import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// CSS ease-in-out and ease-out of the design's keyframes
private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/**
 * Milliseconds since the animation started, for drawing only. Stays 0 when the system turned
 * animations off (developer options or the accessibility setting to remove animations): the
 * pictures are then shown still.
 */
@Composable
fun setupAnimationTime(): State<Long> {
  val time = remember { mutableLongStateOf(0L) }
  val enabled = remember { ValueAnimator.areAnimatorsEnabled() }
  if (enabled) {
    LaunchedEffect(Unit) {
      val start = withFrameMillis { it }
      while (true) {
        withFrameMillis { time.longValue = it - start }
      }
    }
  }
  return time
}

/**
 * The welcome globe of Main.dc.html, 300 dp, in the design's 300 x 300 coordinates: halo, outer
 * circle, three latitudes, six meridians that turn (horizontal radius as CSS scaleX 1 -> -1 -> 1
 * in 9 s, staggered by 1.5 s) and two dashed arcs with four nodes that pulse (2.6 s) and rotate
 * around the centre (24 s).
 */
@Composable
fun SetupGlobe(modifier: Modifier = Modifier) {
  val time = setupAnimationTime()
  Canvas(modifier.size(300.dp)) {
    val s = size.width / 300f
    val t = time.value
    val gold = SetupColors.Gold
    drawCircle(gold, radius = 140f * s, center = point(150f, 150f, s), alpha = 0.05f)
    drawCircle(gold, radius = 118f * s, center = point(150f, 150f, s), alpha = 0.9f, style = Stroke(1.5f * s))
    ellipse(150f, 150f, 118f, 38f, 0.35f, s)
    ellipse(150f, 104f, 108f, 26f, 0.25f, s)
    ellipse(150f, 196f, 108f, 26f, 0.25f, s)
    for (k in 0 until 6) {
      val p = ((t + k * 1500L) % 9000L) / 9000f
      val scaleX = if (p < 0.5f) 1f - 4f * p else 4f * p - 3f
      ellipse(150f, 150f, 118f * abs(scaleX), 118f, 0.5f, s)
    }
    rotate(degrees = (t % 24000L) / 24000f * 360f, pivot = point(150f, 150f, s)) {
      val dash = PathEffect.dashPathEffect(floatArrayOf(3f * s, 5f * s))
      drawPath(arc(70f, 120f, 150f, 60f, 230f, 130f, s), gold, alpha = 0.7f, style = Stroke(1.2f * s, pathEffect = dash))
      drawPath(arc(95f, 210f, 160f, 150f, 215f, 95f, s), gold, alpha = 0.6f, style = Stroke(1.2f * s, pathEffect = dash))
      node(70f, 120f, 0L, t, s)
      node(230f, 130f, 900L, t, s)
      node(95f, 210f, 1700L, t, s)
      node(215f, 95f, 400L, t, s)
    }
  }
}

/**
 * The check of Fertig.dc.html, 140 dp: a gold disc with the check, and a ring that grows from
 * 0.85 to 1.35 and fades from 0.6 to 0 every 2.4 s (ease-out).
 */
@Composable
fun SetupDoneCheck(modifier: Modifier = Modifier) {
  val time = setupAnimationTime()
  Canvas(modifier.size(140.dp)) {
    val s = size.width / 140f
    val f = EaseOut.transform((time.value % 2400L) / 2400f)
    val scale = 0.85f + 0.5f * f
    drawCircle(SetupColors.Gold, radius = 46f * scale * s, center = point(70f, 70f, s), alpha = 0.6f * (1f - f), style = Stroke(2f * scale * s))
    drawCircle(SetupColors.Gold, radius = 46f * s, center = point(70f, 70f, s))
    val check = Path().apply {
      moveTo(50f * s, 71f * s)
      lineTo(63f * s, 84f * s)
      lineTo(90f * s, 56f * s)
    }
    drawPath(check, SetupColors.OnGold, style = Stroke(6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
  }
}

private fun point(x: Float, y: Float, s: Float) = Offset(x * s, y * s)

private fun DrawScope.ellipse(cx: Float, cy: Float, rx: Float, ry: Float, alpha: Float, s: Float) {
  drawOval(
    SetupColors.Gold,
    topLeft = Offset((cx - rx) * s, (cy - ry) * s),
    size = Size(2f * rx * s, 2f * ry * s),
    alpha = alpha,
    style = Stroke(1f * s)
  )
}

private fun arc(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, s: Float) = Path().apply {
  moveTo(x0 * s, y0 * s)
  quadraticTo(cx * s, cy * s, x1 * s, y1 * s)
}

// Opacity 0.25 -> 1 -> 0.25 and radius 3 -> 4.5 -> 3, ease-in-out between the keyframes
private fun DrawScope.node(x: Float, y: Float, delay: Long, t: Long, s: Float) {
  val p = ((t + delay) % 2600L) / 2600f
  val f = if (p < 0.5f) EaseInOut.transform(p * 2f) else 1f - EaseInOut.transform((p - 0.5f) * 2f)
  drawCircle(SetupColors.Node, radius = (3f + 1.5f * f) * s, center = point(x, y, s), alpha = 0.25f + 0.75f * f)
}
