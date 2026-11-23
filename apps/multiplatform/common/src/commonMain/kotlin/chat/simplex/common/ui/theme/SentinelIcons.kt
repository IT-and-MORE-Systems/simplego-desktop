package chat.simplex.common.ui.theme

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
 * SENTINEL X: the line icons of the approved messenger designs, with the SVG path data of the
 * design files (rect and circle elements written as paths), drawn with round caps and joins in
 * one colour. The setup assistant has its own copy in the Android module.
 */
class SentinelIcon(val strokeWidth: Float, val paths: List<String>, val viewport: Float = 24f)

object SentinelIcons {
  val Menu = SentinelIcon(2.2f, listOf("M4 7h16M4 12h16M4 17h16"))
  // The arc flags are written apart ("0 0 1" instead of "011"): the path parser misreads the compact form
  val Scan = SentinelIcon(1.8f, listOf("M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3", "M8 12h8"))
  val Shield = SentinelIcon(1.8f, listOf("M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6l7-3z"))
  val ShieldCheck = SentinelIcon(1.8f, listOf("M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6l7-3z", "M9 12l2 2 4-4"))
  // The shield of the warning state: the outline of the design with the exclamation mark of the setup's shield
  val ShieldAlert = SentinelIcon(1.8f, listOf("M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6l7-3z", "M12 8.5v4M12 15.5h0"))
  val Note = SentinelIcon(1.8f, listOf("M6 3h9l3 3v15H6z", "M9 11h6M9 15h6"))
  val Link = SentinelIcon(1.8f, listOf("M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"))
  val Person = SentinelIcon(1.8f, listOf(circle(12f, 9f, 3.5f), "M5 20c1.2-3.5 4-5 7-5s5.8 1.5 7 5"))
  val Archive = SentinelIcon(1.8f, listOf("M4 7h16v12a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z", "M3 4h18v3H3zM10 11h4"))
  val Lists = SentinelIcon(1.8f, listOf("M5 6h14M5 12h14M5 18h9", "M18 16v4M16 18h4"))
  val Settings = SentinelIcon(
    1.8f,
    listOf(circle(12f, 12f, 3f), "M12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M5.6 18.4l1.8-1.8M16.6 7.4l1.8-1.8")
  )
  val Close = SentinelIcon(2.4f, listOf("M6 6l12 12M18 6L6 18"))
  val Back = SentinelIcon(2.2f, listOf("M15 5l-7 7 7 7"))
  val Tor = SentinelIcon(1.8f, listOf(circle(12f, 12f, 8f), circle(12f, 12f, 4f), circle(12f, 12f, 1f)))
  val Servers = SentinelIcon(1.8f, listOf(rect(4f, 4f, 16f, 7f, 2f), rect(4f, 13f, 16f, 7f, 2f), "M8 7.5h.01M8 16.5h.01"))
  val Lock = SentinelIcon(1.8f, listOf(rect(5f, 10.5f, 14f, 10f, 2.5f), "M8.5 10.5V7.5a3.5 3.5 0 0 1 7 0v3"))
  val Bell = SentinelIcon(1.8f, listOf("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15L6 16z"))

  // SimpleGo main screen (Main.dc.html)
  val Search = SentinelIcon(2f, listOf(circle(11f, 11f, 6.5f), "M16 16l4.5 4.5"))
  val Vault = SentinelIcon(1.75f, listOf(rect(3.5f, 5f, 17f, 14f, 2.5f), circle(12f, 12f, 3f), "M12 9v1M12 14v1M9 12h1M14 12h1M17 9.5v5"))
  val Check = SentinelIcon(2f, listOf("M5 12.5l4.5 4.5L19 7.5"))
  val ChevronRight = SentinelIcon(2.4f, listOf("M9 6l6 6-6 6"))
  // The clipboard of "Link aus der Zwischenablage" (Sascha, 2026-11-22: a gold paste symbol without a ring)
  val Paste = SentinelIcon(1.8f, listOf(rect(8.5f, 3f, 7f, 4f, 1.2f), "M8.5 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-1.5", "M9 13h6M9 16.5h4"))
  val ScanBold = SentinelIcon(2f, Scan.paths)
  val LinkBold = SentinelIcon(2f, Link.paths)

  internal fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
    "M${x + r} ${y}H${x + w - r}A$r $r 0 0 1 ${x + w} ${y + r}V${y + h - r}" +
        "A$r $r 0 0 1 ${x + w - r} ${y + h}H${x + r}A$r $r 0 0 1 $x ${y + h - r}V${y + r}A$r $r 0 0 1 ${x + r} ${y}Z"

  internal fun circle(cx: Float, cy: Float, r: Float): String =
    "M${cx - r} ${cy}A$r $r 0 1 0 ${cx + r} ${cy}A$r $r 0 1 0 ${cx - r} ${cy}Z"
}

@Composable
fun SentinelIconView(icon: SentinelIcon, size: Dp, color: Color, modifier: Modifier = Modifier) {
  val vector = remember(icon, size) {
    val builder = ImageVector.Builder(defaultWidth = size, defaultHeight = size, viewportWidth = icon.viewport, viewportHeight = icon.viewport)
    for (data in icon.paths) {
      builder.addPath(
        pathData = addPathNodes(data),
        stroke = SolidColor(Color.White),
        strokeLineWidth = icon.strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
      )
    }
    builder.build()
  }
  Image(rememberVectorPainter(vector), contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(color))
}
