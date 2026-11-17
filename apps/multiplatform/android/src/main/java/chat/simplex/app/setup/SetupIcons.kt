package chat.simplex.app.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp

/**
 * The line icons of the approved setup design, with the SVG path data of the design files
 * (rect and circle elements written as paths). Drawn with round caps and joins and tinted
 * with one colour.
 */
class SetupIcon(val viewport: Float, val strokeWidth: Float, val paths: List<Pair<String, Float>>)

object SetupIcons {
  val Back = icon(24f, 2f, "M15 18l-6-6 6-6")
  val Close = icon(24f, 2f, "M6 6l12 12M18 6L6 18")
  val Calculator = icon(
    24f, 1.8f,
    rect(5f, 2.5f, 14f, 19f, 2.5f),
    "M8.5 6.5h7M8.5 11h0M12 11h0M15.5 11h0M8.5 14.5h0M12 14.5h0M15.5 14.5h0M8.5 18h0M12 18h0M15.5 18h0"
  )
  val CalculatorSmall = icon(24f, 1.8f, rect(5f, 2.5f, 14f, 19f, 2.5f), "M8.5 6.5h7")
  val Key = icon(24f, 1.8f, circle(8f, 15f, 4f), "M11 12l9-9M17 6l3 3M15 8l2 2")
  val Lock = icon(24f, 1.8f, rect(4.5f, 10.5f, 15f, 10f, 2.5f), "M8 10.5V7.5a4 4 0 0 1 8 0v3")
  val LockBold = icon(24f, 2f, rect(4.5f, 10.5f, 15f, 10f, 2.5f), "M8 10.5V7.5a4 4 0 0 1 8 0v3")
  val Globe = icon(
    24f, 1.8f,
    circle(12f, 12f, 9f),
    "M3 12h18M12 3c2.5 2.7 3.8 5.7 3.8 9s-1.3 6.3-3.8 9c-2.5-2.7-3.8-5.7-3.8-9S9.5 5.7 12 3z"
  )
  val Chats = SetupIcon(
    48f, 2.4f,
    listOf(
      "M8 10h22a4 4 0 0 1 4 4v10a4 4 0 0 1-4 4H17l-7 6v-6H8a4 4 0 0 1-4-4V14a4 4 0 0 1 4-4z" to 1f,
      "M34 18h6a4 4 0 0 1 4 4v10a4 4 0 0 1-4 4h-2v6l-7-6h-9a4 4 0 0 1-4-4v-4" to 1f,
      "M12 19h14M12 23h9" to 0.7f
    )
  )
  val Check = icon(24f, 2.2f, "M20 6L9 17l-5-5")
  val Shield = icon(24f, 1.8f, "M12 3l8 3v6c0 4.5-3.3 8-8 9-4.7-1-8-4.5-8-9V6l8-3z", "M12 8.5v4M12 15.5h0")
  val Bell = icon(24f, 1.6f, "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15L6 16z", "M10 20.5a2 2 0 0 0 4 0")
  val Bulb = icon(24f, 1.8f, "M12 3a6 6 0 0 1 6 6c0 3.5-2.5 5-3 7h-6c-.5-2-3-3.5-3-7a6 6 0 0 1 6-6zM9.5 20h5")

  private fun icon(viewport: Float, strokeWidth: Float, vararg paths: String) =
    SetupIcon(viewport, strokeWidth, paths.map { it to 1f })

  private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
    "M${x + r} ${y}H${x + w - r}A$r $r 0 0 1 ${x + w} ${y + r}V${y + h - r}" +
        "A$r $r 0 0 1 ${x + w - r} ${y + h}H${x + r}A$r $r 0 0 1 $x ${y + h - r}V${y + r}A$r $r 0 0 1 ${x + r} ${y}Z"

  private fun circle(cx: Float, cy: Float, r: Float): String =
    "M${cx - r} ${cy}A$r $r 0 1 0 ${cx + r} ${cy}A$r $r 0 1 0 ${cx - r} ${cy}Z"
}

@Composable
fun SetupIconView(icon: SetupIcon, size: Dp, color: Color, modifier: Modifier = Modifier) {
  val vector = remember(icon, size) {
    val builder = ImageVector.Builder(defaultWidth = size, defaultHeight = size, viewportWidth = icon.viewport, viewportHeight = icon.viewport)
    for ((data, alpha) in icon.paths) {
      builder.addPath(
        pathData = addPathNodes(data),
        stroke = SolidColor(Color.White),
        strokeAlpha = alpha,
        strokeLineWidth = icon.strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
      )
    }
    builder.build()
  }
  Image(rememberVectorPainter(vector), contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(color))
}
