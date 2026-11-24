package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import chat.simplex.common.ui.theme.*
import kotlinx.coroutines.delay

/** The colours of the design file that the shared SimpleGo palette does not name. */
internal object MainColors {
  val Hover = Color(0xFF111113)
  val Incoming = Color(0xFF1C1C1F)
  val TileText = Color(0xFFEDEDEF)
  val QuoteGround = Color(0x590A0A0B)
  val Dim = Color(0x8C050506)
  val Calculator = Color(0xFF000000)
  val CalcKey = Color(0xFF1C1C1F)
  val CalcFn = Color(0xFF2A2A2D)
  val Grey = Color(0xFF5C5C62)
}

/** The springs of the design (`mkSpring(stiffness, ratio)`). */
internal object MainSprings {
  fun <T> side(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 260f)
  fun <T> tray(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 260f)
  fun <T> card(): SpringSpec<T> = spring(dampingRatio = 0.80f, stiffness = 220f)
}

/** The line icons of the main window that the shared sets do not have, with the design's path data. */
internal object MainIcons {
  private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) = SentinelIcons.rect(x, y, w, h, r)
  private fun circle(cx: Float, cy: Float, r: Float) = SentinelIcons.circle(cx, cy, r)

  val DoubleChevron = SentinelIcon(2.2f, listOf("M11 6l-6 6 6 6M19 6l-6 6 6 6"))
  val Clipboard = SentinelIcon(1.8f, listOf(rect(6f, 5f, 12f, 16f, 2f), "M9 5V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v1", "M9 12h6M9 16h4"))
  val ClipboardBold = SentinelIcon(2f, Clipboard.paths)
  val Info = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), "M12 11v5.5M12 7.5h.01"))
  val Plus = SentinelIcon(2.2f, listOf("M9 2v14M2 9h14"), viewport = 18f)
  val Send = SentinelIcon(2.2f, listOf("M9 15V3M3.5 8.5L9 3l5.5 5.5"), viewport = 18f)
  val Image = SentinelIcon(1.8f, listOf(rect(3f, 5f, 18f, 14f, 2f), circle(9f, 10f, 1.6f), "M21 16l-5-5-8 8"))
  val File = SentinelIcon(1.8f, listOf("M6 3h8l4 4v14H6z", "M14 3v4h4"))
  val Mic = SentinelIcon(1.8f, listOf(rect(9f, 3f, 6f, 11f, 3f), "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"))
  val Clock = SentinelIcon(1.8f, listOf(circle(12f, 12f, 8.5f), "M12 7.5V12l3 2"))
  val Laptop = SentinelIcon(1.75f, listOf(rect(4f, 5f, 16f, 11f, 1.5f), "M2 19h20"))
  val Server = SentinelIcon(1.75f, listOf(rect(4f, 4f, 16f, 7f, 1.5f), rect(4f, 13f, 16f, 7f, 1.5f), "M8 7.5h.01M8 16.5h.01"))
  val Lock = SentinelIcon(1.5f, listOf(rect(1f, 5f, 8f, 6f, 1.5f), "M3 5V3.5a2 2 0 0 1 4 0V5"), viewport = 10f)
  val Close = SentinelIcon(2.2f, listOf("M6 6l12 12M18 6L6 18"))

  // The reactions, as the design's gold symbols
  private val thumb = listOf("M7 11v9H4v-9z", "M7 11l4-7c1.5 0 2.5 1 2.2 2.6L12.5 10H19a2 2 0 0 1 2 2.3l-1.2 6A2 2 0 0 1 17.8 20H7")
  val Up = SentinelIcon(1.8f, thumb)
  val Down = SentinelIcon(1.8f, thumb, viewport = 24f)
  val Smile = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), "M9 10h.01M15 10h.01", "M8.5 14a4 4 0 0 0 7 0"))
  val Laugh = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), "M8 10.5c.7-1 1.8-1 2.5 0M13.5 10.5c.7-1 1.8-1 2.5 0", "M7.5 13.5h9a4.5 4.5 0 0 1-9 0z"))
  val Sad = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), "M9 10h.01M15 10h.01", "M8.5 16.5a4 4 0 0 1 7 0", "M17.5 12.5c0 .9-.5 1.5-1 1.5s-1-.6-1-1.5.5-1.6 1-2.2c.5.6 1 1.3 1 2.2z"))
  val Heart = SentinelIcon(1.8f, listOf("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"))
  val Launch = SentinelIcon(1.8f, listOf("M12 3c3 2 5 5.5 4.5 10.5L12 17l-4.5-3.5C7 8.5 9 5 12 3z", circle(12f, 9.5f, 1.6f), "M7.5 13.5L5 16.5l3 .5M16.5 13.5l2.5 3-3 .5M10.5 19l1.5 2.5 1.5-2.5"))
  val Check = SentinelIcon(1.8f, listOf(circle(12f, 12f, 9f), "M8 12.5l2.7 2.7L16 9.5"))

  /** The filled parts of a reaction symbol (laugh mouth, sad tear, heart), path indexes into [icon]. */
  fun filled(reaction: Reaction): Set<Int> = when (reaction) {
    Reaction.LAUGH -> setOf(2)
    Reaction.SAD -> setOf(3)
    Reaction.HEART -> setOf(0)
    else -> emptySet()
  }

  fun icon(reaction: Reaction): SentinelIcon = when (reaction) {
    Reaction.UP -> Up
    Reaction.DOWN -> Down
    Reaction.SMILE -> Smile
    Reaction.LAUGH -> Laugh
    Reaction.SAD -> Sad
    Reaction.HEART -> Heart
    Reaction.LAUNCH -> Launch
    Reaction.CHECK -> Check
  }
}

internal val TitleStyle: TextStyle
  get() = sentinelTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, align = TextAlign.Center)

/** One rise of the design (`rise(shown, delay)`): from 16 dp lower and invisible, with the spring "item"; out in 140 ms. */
@Composable
internal fun Modifier.mainRise(shown: Boolean, delayMs: Int): Modifier {
  val p = remember { Animatable(0f) }
  LaunchedEffect(shown) {
    if (shown) {
      delay(delayMs.toLong())
      p.animateTo(1f, SimpleGo.item())
    } else {
      p.animateTo(0f, tween(140))
    }
  }
  return graphicsLayer {
    translationY = (1f - p.value) * 16.dp.toPx()
    alpha = p.value.coerceIn(0f, 1f)
  }
}

@Composable
internal fun SimpleText(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
  Text(text, modifier, style = style, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/** A line icon in one colour, with the parts in [filled] also filled (the design's filled heart, mouth and tear). */
@Composable
internal fun MainIcon(icon: SentinelIcon, size: Dp, color: Color, modifier: Modifier = Modifier, filled: Set<Int> = emptySet()) {
  val vector = remember(icon, size, filled) {
    val builder = ImageVector.Builder(defaultWidth = size, defaultHeight = size, viewportWidth = icon.viewport, viewportHeight = icon.viewport)
    icon.paths.forEachIndexed { i, data ->
      builder.addPath(
        pathData = addPathNodes(data),
        fill = if (i in filled) SolidColor(Color.White) else null,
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

/** A reaction's gold symbol; thumbs down is thumbs up turned round. */
@Composable
internal fun ReactionSymbol(reaction: Reaction, size: Dp, modifier: Modifier = Modifier) {
  MainIcon(
    MainIcons.icon(reaction), size, SimpleGo.Gold,
    modifier.graphicsLayer { if (reaction == Reaction.DOWN) rotationZ = 180f },
    MainIcons.filled(reaction)
  )
}
