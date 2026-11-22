package chat.simplex.common.views.chatlist

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The solid dock: 100 dp above the gesture area, down to the screen edge. */
val SIMPLEGO_DOCK_HEIGHT = 100.dp
private val GO_SIZE = 64.dp
private val GO_BOTTOM = 18.dp
/** Where search, scanner and link open: the centre, and 135 dp right or left of it (the ends of the stretched button). */
private val REVEAL_SIDE = 135.dp

/** Where a board opens from: the centre of the button, or one of its stretched ends. */
enum class GoReveal(val side: Int) { LEFT(-1), CENTRE(0), RIGHT(1) }

/** The centre of the GO button from the bottom edge, for the circle reveal and the shockwave. */
fun goCentreFromBottom(bottomInset: Dp): Dp = bottomInset + GO_BOTTOM + GO_SIZE / 2

fun goRevealOffset(reveal: GoReveal): Dp = REVEAL_SIDE * reveal.side

/**
 * SimpleGo: the solid dock with the round GO button (Main.dc.html). The dock is 100 dp high over
 * the gesture area with a straight 1 dp hairline on top; nothing scrolls behind it. GO is a 64 dp
 * circle 18 dp above the gesture area, with the static chevrons on both sides, a gold glint that
 * runs once around the rim when the screen appears, and a gold shockwave when a drag opens a
 * board. [onAction] gets the decisions of [GoGestures].
 */
@Composable
fun BoxScope.SimpleGoDock(boardOpen: Boolean, showChevrons: Boolean, bottomInset: Dp, onAction: (GoAction) -> Unit) {
  val palette = sentinelPalette()
  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val gestures = remember { GoGestures() }
  val currentBoardOpen by rememberUpdatedState(boardOpen)
  val currentOnAction by rememberUpdatedState(onAction)

  var axis by remember { mutableStateOf(GoAxis.NONE) }
  var dragging by remember { mutableStateOf(false) }
  var pressed by remember { mutableStateOf(false) }
  var dragDown by remember { mutableStateOf(0f) }
  // The stretch (dp) and its side; it springs back after the release
  val stretch = remember { Animatable(0f) }
  var side by remember { mutableStateOf(1) }
  val scale by animateFloatAsState(if (pressed && !dragging) 0.94f else 1f, SimpleGo.press(), label = "goPress")
  // The shockwave
  val wave = remember { Animatable(0f) }
  var waveReveal by remember { mutableStateOf<GoReveal?>(null) }

  fun act(action: GoAction) {
    when (action) {
      GoAction.SEARCH -> waveReveal = GoReveal.CENTRE
      GoAction.SCAN -> waveReveal = GoReveal.RIGHT
      GoAction.LINK -> waveReveal = GoReveal.LEFT
      GoAction.SECURITY_CENTRE -> haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
      else -> {}
    }
    if (action == GoAction.SEARCH || action == GoAction.SCAN || action == GoAction.LINK) {
      scope.launch {
        wave.snapTo(0f)
        wave.animateTo(1f, tween(760, easing = CubicBezierEasing(0.2f, 0.7f, 0.3f, 1f)))
        waveReveal = null
      }
    }
    if (action != GoAction.NONE) currentOnAction(action)
  }

  // The dock
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .fillMaxWidth()
      .height(SIMPLEGO_DOCK_HEIGHT + bottomInset)
      .background(palette.background)
      .drawBehind { drawRect(SimpleGo.Hairline, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
  )

  // The shockwave: a 44 dp gold ring from the button, scaled from 0.3 to 26 in 760 ms
  val reveal = waveReveal
  if (reveal != null) {
    Canvas(Modifier.matchParentSize()) {
      val p = wave.value
      val r = 22.dp.toPx() * (0.3f + 25.7f * p)
      val c = Offset(size.width / 2 + goRevealOffset(reveal).toPx(), size.height - goCentreFromBottom(bottomInset).toPx())
      val a = 1f - p
      drawCircle(SimpleGo.Gold.copy(alpha = 0.35f * a), r, c, style = Stroke(10.dp.toPx()))
      drawCircle(SimpleGo.GoldLight.copy(alpha = a), r, c, style = Stroke(2.dp.toPx()))
    }
  }

  // The chevrons: three per side, brightest nearest the button; hidden while the button is dragged
  val chevronAlpha by animateFloatAsState(if (showChevrons && !dragging) 1f else 0f, tween(200), label = "chevrons")
  if (chevronAlpha > 0f) {
    Row(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = bottomInset + GO_BOTTOM + (GO_SIZE - 18.dp) / 2 - CHEVRON_GLOW_ROOM)
        .graphicsLayer { alpha = chevronAlpha }
        // Room for the glow inside the layer of the fade
        .padding(CHEVRON_GLOW_ROOM),
      verticalAlignment = Alignment.CenterVertically
    ) {
      GoChevrons(left = true)
      Spacer(Modifier.width(GO_SIZE + CHEVRON_GAP * 2))
      GoChevrons(left = false)
    }
  }

  // The button: centred; it stretches towards the side it is pushed to
  val ext = stretch.value
  val width = GO_SIZE + ext.dp
  val shift = if (side > 0) ext / 2 else -ext / 2
  val glint = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(900)
    glint.animateTo(1f, tween(2400, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
  }
  val description = stringResource(MR.strings.sx_go_description)
  // The visible button
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = bottomInset + GO_BOTTOM)
      .offset { IntOffset(with(density) { shift.dp.roundToPx() }, 0) }
      .size(width, GO_SIZE)
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .simpleGoGlow((22f + ext * 0.12f).dp, SimpleGo.Gold.copy(alpha = 0.3f), RoundedCornerShape(50))
      .simpleGoDisc(RoundedCornerShape(50))
      .border(2.5.dp, SimpleGo.Gold, RoundedCornerShape(50))
      .drawWithContent {
        drawContent()
        drawGlint(glint.value)
      },
    contentAlignment = Alignment.Center
  ) {
    GoContent(ext, side, axis, dragDown, dragging)
  }
  // The touch area: the circle at rest, fixed, so that the drag is measured against the screen
  // and not against the stretching button. A drag keeps going to it outside its bounds.
  Box(
    Modifier
      .align(Alignment.BottomCenter)
      .padding(bottom = bottomInset + GO_BOTTOM)
      .size(GO_SIZE)
      .semantics(mergeDescendants = true) {
        contentDescription = description
        role = Role.Button
        onClick { act(if (currentBoardOpen) GoAction.CLOSE_BOARD else GoAction.TOGGLE_MENU); true }
      }
      .pointerInput(Unit) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          val t0 = down.uptimeMillis
          gestures.down(t0, currentBoardOpen)
          pressed = true
          val holdJob: Job = scope.launch {
            delay(gestures.holdMs)
            val a = gestures.holdDue(t0 + gestures.holdMs)
            if (a != GoAction.NONE) {
              pressed = false
              act(a)
            }
          }
          var upTime: Long? = null
          while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
              upTime = change.uptimeMillis
              change.consume()
              break
            }
            val d = (change.position - down.position) / density.density
            gestures.move(d.x, d.y)
            if (gestures.dragging) {
              holdJob.cancel()
              change.consume()
              dragging = true
              axis = gestures.axis
              dragDown = gestures.dragDown
              if (gestures.axis == GoAxis.X) {
                side = if (gestures.dragX >= 0) 1 else -1
                scope.launch { stretch.snapTo(gestures.stretch) }
              }
            }
          }
          holdJob.cancel()
          val action = if (upTime != null) gestures.up(upTime, currentBoardOpen) else {
            gestures.cancel()
            GoAction.NONE
          }
          pressed = false
          dragging = false
          dragDown = 0f
          axis = GoAxis.NONE
          scope.launch { stretch.animateTo(0f, SimpleGo.go()) }
          act(action)
        }
      }
  )
}

private val CHEVRON_GAP = 10.dp
private val GLOW_ROOM = 12.dp

@Composable
private fun GoChevrons(left: Boolean) {
  // Opacity 0.2, 0.45, 0.8 from the outside in, with a gold glow
  val alphas = if (left) listOf(0.2f, 0.45f, 0.8f) else listOf(0.8f, 0.45f, 0.2f)
  Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    for (a in alphas) {
      // Each chevron keeps its 10 x 18 dp place; its layer (the opacity of the whole chevron with
      // its glow, as in CSS) is CHEVRON_GLOW_ROOM larger on every side, so that the glow is not cut off
      Box(Modifier.size(10.dp, 18.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.requiredSize(10.dp + CHEVRON_GLOW_ROOM * 2, 18.dp + CHEVRON_GLOW_ROOM * 2).graphicsLayer { alpha = a }) {
          val s = 1.dp.toPx()
          val o = CHEVRON_GLOW_ROOM.toPx()
          val path = Path().apply {
            if (left) { moveTo(o + 8 * s, o + 2 * s); lineTo(o + 2 * s, o + 9 * s); lineTo(o + 8 * s, o + 16 * s) }
            else { moveTo(o + 2 * s, o + 2 * s); lineTo(o + 8 * s, o + 9 * s); lineTo(o + 2 * s, o + 16 * s) }
          }
          drawChevronGlow(path, s)
          drawPath(path, SimpleGo.GoldLight, style = Stroke(CHEVRON_STROKE * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
      }
    }
  }
}

private val CHEVRON_GLOW_ROOM = 14.dp

private const val CHEVRON_STROKE = 2.2f
private const val CHEVRON_GLOW_SIGMA = 4f
private const val CHEVRON_GLOW_ALPHA = 0.7f
private const val CHEVRON_GLOW_BANDS = 12

/**
 * The glow of the chevrons in the design, CSS "drop-shadow(0 0 4px gold 70 %)": the chevron's
 * alpha blurred with a standard deviation of 4 (drop-shadow takes its length as the standard
 * deviation, unlike box-shadow; checked against Chrome's rendering of the design) in gold at 70 %,
 * under the chevron. Drawn as nested strokes, widest first, whose stacked alpha follows the blurred
 * profile across the line, the same on every platform. [s] is px per design px.
 */
private fun DrawScope.drawChevronGlow(path: Path, s: Float) {
  val reach = CHEVRON_STROKE / 2 + 3 * CHEVRON_GLOW_SIGMA
  var below = 0f
  for (j in 0 until CHEVRON_GLOW_BANDS) {
    val half = reach * (CHEVRON_GLOW_BANDS - j) / CHEVRON_GLOW_BANDS
    val mid = reach * (CHEVRON_GLOW_BANDS - j - 0.5f) / CHEVRON_GLOW_BANDS
    val target = CHEVRON_GLOW_ALPHA * blurredLineAlpha(mid, CHEVRON_STROKE, CHEVRON_GLOW_SIGMA)
    if (target <= below) continue
    val a = 1f - (1f - target) / (1f - below)
    drawPath(path, SimpleGo.Gold.copy(alpha = a), style = Stroke(2 * half * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    below = target
  }
}

/** The alpha at [distance] from the centre of a line [width] wide, blurred with [sigma]. */
internal fun blurredLineAlpha(distance: Float, width: Float, sigma: Float): Float =
  (normalCdf((distance + width / 2) / sigma) - normalCdf((distance - width / 2) / sigma)).coerceIn(0f, 1f)

private fun normalCdf(x: Float): Float = 0.5f * (1f + erf(x / sqrt(2f)))

// Abramowitz and Stegun 7.1.26, error below 1.5e-7
private fun erf(x: Float): Float {
  val t = 1f / (1f + 0.3275911f * abs(x))
  val y = 1f - (((((1.061405429f * t - 1.453152027f) * t) + 1.421413741f) * t - 0.284496736f) * t + 0.254829592f) * t * exp(-x * x)
  return if (x >= 0) y else -y
}

/**
 * The label and the action labels of the button, as in the design: while stretching, "GO"
 * slides out sideways and fades (progress = stretch / 28 dp); the action label wipes in from the
 * stretched end (progress = (stretch - 36 dp) / 64 dp). Dragging down shows the search symbol.
 */
@Composable
private fun BoxScope.GoContent(ext: Float, side: Int, axis: GoAxis, dragDown: Float, dragging: Boolean) {
  val density = LocalDensity.current
  val out = when {
    axis == GoAxis.Y -> (dragDown / 12f).coerceIn(0f, 1f)
    else -> (ext / 28f).coerceIn(0f, 1f)
  }
  val inn = ((ext - 36f) / 64f).coerceIn(0f, 1f)
  val down = if (axis == GoAxis.Y) ((dragDown - 14f) / 18f).coerceIn(0f, 1f) else 0f
  val labelStyle = TextStyle(
    fontFamily = Inter,
    fontSize = 16.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.2.sp,
    color = SimpleGo.GoldLight,
    shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.6f), Offset.Zero, with(density) { 10.dp.toPx() })
  )

  // GO, optically centred (see the report for the measurement)
  Text(
    "GO",
    Modifier
      .graphicsLayer {
        val move = with(density) { if (axis == GoAxis.Y) 0f else (-side * out * 34.dp.toPx()) }
        translationX = move
        translationY = if (axis == GoAxis.Y) with(density) { out * 18.dp.toPx() } else 0f
        val s = 1f - 0.45f * out
        scaleX = s
        scaleY = s
        alpha = 1f - out
      }
      .then(if (out > 0f) Modifier.blur((out * 3f).dp) else Modifier),
    style = TextStyle(
      fontFamily = SpaceGrotesk,
      fontSize = 22.sp,
      fontWeight = FontWeight.Bold,
      letterSpacing = 3.sp,
      color = SimpleGo.GoldLight,
      shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.75f), Offset.Zero, with(density) { 14.dp.toPx() })
    ),
    maxLines = 1
  )

  // Right: "QR scannen" with the scan symbol, wiping in from the right end. The wipe clips with
  // GLOW_ROOM around the label, so that its glow is not cut off
  if (side > 0 && inn > 0f) {
    Row(
      Modifier
        .align(Alignment.CenterEnd)
        .padding(end = 22.dp - GLOW_ROOM)
        .graphicsLayer { translationX = with(density) { (1f - inn) * 26.dp.toPx() } }
        .drawWithContent { clipRect(left = size.width * (1f - inn)) { this@drawWithContent.drawContent() } }
        .padding(GLOW_ROOM),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(stringResource(MR.strings.sx_go_scan), style = labelStyle, maxLines = 1)
      GlowingLineIcon(SentinelIcons.ScanBold, 20.dp, SimpleGo.GoldLight)
    }
  }
  // Left: "Link erzeugen" with the link symbol, wiping in from the left end
  if (side < 0 && inn > 0f) {
    Row(
      Modifier
        .align(Alignment.CenterStart)
        .padding(start = 22.dp - GLOW_ROOM)
        .graphicsLayer { translationX = with(density) { -(1f - inn) * 26.dp.toPx() } }
        .drawWithContent { clipRect(right = size.width * inn) { this@drawWithContent.drawContent() } }
        .padding(GLOW_ROOM),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      GlowingLineIcon(SentinelIcons.LinkBold, 20.dp, SimpleGo.GoldLight)
      Text(stringResource(MR.strings.sx_go_link), style = labelStyle, maxLines = 1)
    }
  }
  // Down: the search symbol
  if (down > 0f) {
    GlowingLineIcon(
      SentinelIcons.Search, 22.dp, SimpleGo.GoldLight,
      Modifier.graphicsLayer {
        translationY = with(density) { -(1f - down) * 18.dp.toPx() }
        val s = 0.6f + 0.4f * down
        scaleX = s
        scaleY = s
        alpha = down
      }
    )
  }
}

/**
 * The glint of the design: one sweep of light around the rim (a conic highlight of 64 degrees,
 * brightest at 28 degrees), fading in over the first 12 % and out over the last 15 %. It plays
 * once and then rests.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlint(p: Float) {
  if (p <= 0f || p >= 1f) return
  val a = when {
    p < 0.12f -> p / 0.12f
    p > 0.85f -> (1f - p) / 0.15f
    else -> 1f
  }
  val w = 2.5.dp.toPx()
  val c = Offset(size.width / 2, size.height / 2)
  val clear = SimpleGo.Glint.copy(alpha = 0f)
  val brush = Brush.sweepGradient(
    0f to clear, (28f / 360f) to SimpleGo.Glint.copy(alpha = 0.95f * a), (64f / 360f) to clear, 1f to clear,
    center = c
  )
  // The conic gradient starts at the top; a sweep gradient at 3 o'clock
  rotate(360f * p - 90f, c) {
    drawRoundRect(
      brush,
      topLeft = Offset(w / 2, w / 2),
      size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
      cornerRadius = androidx.compose.ui.geometry.CornerRadius((size.height - w) / 2),
      style = Stroke(w)
    )
  }
}
