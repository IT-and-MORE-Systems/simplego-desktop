package chat.simplex.common.simplego.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A line icon of the design files: SVG path data in its view box, drawn with a round stroke. */
class SgIcon(val viewWidth: Float, val viewHeight: Float, val paths: List<String>) {
  constructor(vararg paths: String) : this(24f, 24f, paths.toList())
}

/** SVG `<rect>` and `<circle>` of the design files as path data. */
private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
  "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 -$r ${r}h${-(w - 2 * r)}a$r $r 0 0 1 -$r -${r}v${-(h - 2 * r)}a$r $r 0 0 1 $r -${r}z"

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

/** The icons of the activation flow and the connection page, copied from their SVG markup. */
object SgIcons {
  val file = SgIcon("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5", "M12 17v-6", "M9.5 13.5 12 11l2.5 2.5")
  val calculator = SgIcon(
    rect(5f, 3f, 14f, 18f, 2f),
    "M8 7h8M8.5 11.5h.01M12 11.5h.01M15.5 11.5h.01M8.5 15h.01M12 15h.01M15.5 15h.01M8.5 18h.01M12 18h.01"
  )
  val tor = SgIcon(circle(12f, 12f, 9f), circle(12f, 12f, 5.5f), circle(12f, 12f, 2f))
  val check = SgIcon("M5 12.5 10 17.5 19 7.5")
  val warning = SgIcon("M12 3 2.5 20h19z", "M12 10v4.5", "M12 17.5v.01")
  val phone = SgIcon(rect(7f, 3f, 10f, 18f, 2f), "M11 18h2")
  val laptop = SgIcon(rect(4f, 5f, 16f, 11f, 1.5f), "M2 19h20")
  val server = SgIcon(rect(4f, 4f, 16f, 7f, 1.5f), rect(4f, 13f, 16f, 7f, 1.5f), "M8 7.5h.01M8 16.5h.01")
  val chat = SgIcon("M21 12a8 8 0 0 1-11.6 7.1L4 20.5l1.4-4.9A8 8 0 1 1 21 12z")
  val lock = SgIcon(rect(5f, 11f, 14f, 10f, 2f), "M8 11V8a4 4 0 0 1 8 0v3")
  val arrow = SgIcon("M5 12h13M13 6l6 6-6 6")
  val back = SgIcon(12f, 20f, listOf("M10 2L2 10l8 8"))
}

/**
 * Draws [icon] [size] wide in [color] with the SVG's stroke width (in view box units). [glow] is
 * CSS drop-shadow `0 0 <glowBlur> <glow>`: the strokes blurred with a standard deviation of half the
 * blur radius, under the icon.
 */
@Composable
fun SgIconView(
  icon: SgIcon,
  size: Dp,
  color: Color,
  strokeWidth: Float,
  modifier: Modifier = Modifier,
  height: Dp = size * (icon.viewHeight / icon.viewWidth),
  glow: Color? = null,
  glowBlur: Dp = 4.dp,
) {
  val paths = remember(icon) { icon.paths.map { PathParser().parsePathString(it).toPath() } }
  Box(modifier.size(size, height), contentAlignment = Alignment.Center) {
    if (glow != null) {
      Canvas(
        Modifier
          .size(size, height)
          .layout { m, c ->
            val pad = (glowBlur.toPx() * 1.5f + 2f).toInt()
            val p = m.measure(Constraints.fixed(c.maxWidth + 2 * pad, c.maxHeight + 2 * pad))
            layout(c.maxWidth, c.maxHeight) { p.place(-pad, -pad) }
          }
          .graphicsLayer { renderEffect = sgBlurEffect(glowBlur.toPx() / 2f) }
      ) {
        val pad = (glowBlur.toPx() * 1.5f + 2f).toInt().toFloat()
        drawIconPaths(paths, icon, Offset(pad, pad), size.toPx(), glow, strokeWidth)
      }
    }
    Canvas(Modifier.size(size, height)) {
      drawIconPaths(paths, icon, Offset.Zero, this.size.width, color, strokeWidth)
    }
  }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawIconPaths(
  paths: List<Path>, icon: SgIcon, origin: Offset, width: Float, color: Color, strokeWidth: Float,
) {
  val k = width / icon.viewWidth
  scale(k, k, pivot = origin) {
    paths.forEach { p ->
      val moved = Path().apply { addPath(p, origin) }
      drawPath(moved, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
  }
}
