package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.ui.theme.*

/**
 * The dashboards on top of the vault's views and the settings' categories (vault-desktop-v2 and
 * settings-desktop-v3.dc.html): a surface of radius 24 with the radial gold ground, one pass of the
 * sheen when the view opens, bars that grow once, figures in small tiles.
 */
internal object DashboardColors {
  val Top = Color(0xFF2A2416)
  val Mid = Color(0xFF141312)
  val End = Color(0xFF111113)
  val Tile = Color(0x8C0A0A0B)
  val Muted = Color(0xFFC9C9CE)
  val Sheen = Color(0x12FFF3C4)
  /** The parts of a bar: gold, light gold, dark gold, then grey. */
  val Parts = listOf(Color(0xFFD4AF37), Color(0xFFF7E7A6), Color(0xFF8C7425), Color(0xFF5C5C62))
  val Empty = Color(0xFF1E1E21)
}

object DashboardMotion {
  /** The sheen: 1600 ms after 300 ms, a band 30 % wide from -30 % to 126 % of the surface, in over 20 %. */
  const val SHEEN_MS = 1600
  const val SHEEN_DELAY = 300
  /** The bars grow from the left: 900 ms after 200 ms. */
  const val GROW_MS = 900
  const val GROW_DELAY = 200
  val ease = CubicBezierEasing(.16f, 1f, .3f, 1f)

  /** The sheen's left edge and opacity at [p] (0 to 1). */
  fun sheen(p: Float): Pair<Float, Float> {
    val x = -0.3f + 1.56f * p
    val a = if (p < 0.2f) p / 0.2f else 1f - (p - 0.2f) / 0.8f
    return x to a.coerceIn(0f, 1f)
  }

  /**
   * The share of each part of a bar: a part with something in it gets at least [min] of the bar so
   * that it stays visible; empty parts get none. All zero: no parts.
   */
  fun shares(values: List<Long>, min: Float = 0.02f): List<Float> {
    val total = values.sumOf { it.coerceAtLeast(0) }
    if (total <= 0) return values.map { 0f }
    val raw = values.map { if (it <= 0) 0f else maxOf(it.toFloat() / total, min) }
    val sum = raw.sum()
    return raw.map { it / sum }
  }
}

/** The radial gold ground of a dashboard: radial-gradient(140% 160% at 0% 0%, #2A2416, #141312 45%, #111113). */
@Composable
internal fun Modifier.dashboardSurface(): Modifier = this
  .clip(RoundedCornerShape(24.dp))
  .drawBehind {
    val rx = size.width * 1.4f
    val ry = size.height * 1.6f
    drawRect(DashboardColors.End)
    scale(1f, ry / rx, Offset.Zero) {
      drawRect(
        Brush.radialGradient(0f to DashboardColors.Top, 0.45f to DashboardColors.Mid, 1f to DashboardColors.End, center = Offset.Zero, radius = rx),
        size = Size(size.width, size.height * rx / ry)
      )
    }
  }

/** One pass of the sheen over the surface, when it is first shown. */
@Composable
internal fun Modifier.dashboardSheen(): Modifier {
  val p = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    p.animateTo(1f, tween(DashboardMotion.SHEEN_MS, DashboardMotion.SHEEN_DELAY, DashboardMotion.ease))
  }
  return drawWithContent {
    drawContent()
    val v = p.value
    if (v <= 0f || v >= 1f) return@drawWithContent
    val (x, a) = DashboardMotion.sheen(v)
    val left = x * size.width
    val w = 0.3f * size.width
    drawRect(
      Brush.horizontalGradient(listOf(Color.Transparent, DashboardColors.Sheen, Color.Transparent), startX = left, endX = left + w),
      topLeft = Offset(left, 0f), size = Size(w, size.height), alpha = a
    )
  }
}

/** A bar of parts that grows once from the left; 10 high, 4 between the parts, round ends. */
@Composable
internal fun GrowBar(values: List<Long>, colors: List<Color>, modifier: Modifier = Modifier, height: Float = 10f, gap: Float = 4f) {
  val p = remember { Animatable(0f) }
  LaunchedEffect(Unit) { p.animateTo(1f, tween(DashboardMotion.GROW_MS, DashboardMotion.GROW_DELAY, DashboardMotion.ease)) }
  val shares = DashboardMotion.shares(values)
  Row(
    modifier.fillMaxWidth().height(height.dp).graphicsLayer {
      scaleX = p.value
      transformOrigin = TransformOrigin(0f, 0.5f)
    },
    horizontalArrangement = Arrangement.spacedBy(gap.dp)
  ) {
    if (shares.all { it <= 0f }) {
      Box(Modifier.fillMaxSize().clip(RoundedCornerShape((height / 2).dp)).background(DashboardColors.Empty))
    } else {
      shares.forEachIndexed { i, s ->
        if (s > 0f) Box(Modifier.weight(s).fillMaxHeight().clip(RoundedCornerShape((height / 2).dp)).background(colors[i % colors.size]))
      }
    }
  }
}

/** The legend of a bar: a dot, the label and the value, 24 apart. */
@Composable
internal fun BarLegend(items: List<Triple<Color, String, String>>, modifier: Modifier = Modifier) {
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
    for ((c, label, value) in items) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(c))
        Text(label, style = sentinelTextStyle(13f, DashboardColors.Muted), maxLines = 1)
        Text(value, style = sentinelTextStyle(13f, SimpleGo.Secondary), maxLines = 1)
      }
    }
  }
}

/** A figure: the value (24, Space Grotesk) over its label (12, grey). */
@Composable
internal fun DashFigure(value: String, label: String, color: Color = SimpleGo.Text, size: Float = 24f, modifier: Modifier = Modifier) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(value, style = sentinelTextStyle(size, color, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / size), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(label, style = sentinelTextStyle(12f, SimpleGo.Secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** The dark tile of a figure on a dashboard (rgba(10,10,11,.55)). */
internal fun Modifier.dashTile(radius: Float = 16f): Modifier = clip(RoundedCornerShape(radius.dp)).background(DashboardColors.Tile)
