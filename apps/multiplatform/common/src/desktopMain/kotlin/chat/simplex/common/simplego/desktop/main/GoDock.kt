package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.GoAction
import chat.simplex.common.views.chatlist.GoAxis
import chat.simplex.common.views.chatlist.GoGestures
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The dock at the bottom of the sidebar with the GO button (design: "Dock with the GO button").
 * 100 dp high, the sidebar's width, a hairline on top. GO is 56 dp expanded and 48 dp collapsed,
 * its size and place follow the sidebar spring; its fixed 8 dp glow stays inside the dock. The gestures are the phone's ([GoGestures]) with
 * the mouse; the gold wave starts from the button when a drag or the hold opens a board.
 */
@Composable
internal fun BoxScope.GoDock(state: MainState, sidebarWidth: Float) {
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val gestures = remember { GoGestures() }
  val boardOpen = state.board != MainBoard.NONE
  val currentBoardOpen by rememberUpdatedState(boardOpen)
  val currentCollapsed by rememberUpdatedState(state.collapsed)

  var axis by remember { mutableStateOf(GoAxis.NONE) }
  var pressed by remember { mutableStateOf(false) }
  var dragDown by remember { mutableStateOf(0f) }
  val stretch = remember { Animatable(0f) }
  var side by remember { mutableStateOf(1) }
  val scale by animateFloatAsState(if (pressed && !state.dragging) 0.94f else 1f, SimpleGo.press(), label = "goPress")
  val goSize by animateFloatAsState(GoLayout.size(state.collapsed), MainSprings.side(), label = "goSize")
  val wave = remember { Animatable(0f) }
  var waveX by remember { mutableStateOf<Float?>(null) }

  fun act(action: GoAction) {
    if (action == GoAction.SEARCH || action == GoAction.SCAN || action == GoAction.LINK || action == GoAction.SECURITY_CENTRE) {
      waveX = GoLayout.waveX(currentCollapsed, action)
      scope.launch {
        wave.snapTo(0f)
        wave.animateTo(1f, tween(760, easing = CubicBezierEasing(0.2f, 0.7f, 0.3f, 1f)))
        waveX = null
      }
    }
    if (action != GoAction.NONE) state.onGo(action)
  }

  // The dock
  Box(
    Modifier
      .align(Alignment.BottomStart)
      .width(sidebarWidth.dp)
      .height(MainLayout.DOCK_HEIGHT.dp)
      .background(SimpleGo.Background)
      .drawBehind {
        val w = 1.dp.toPx()
        drawRect(SimpleGo.Hairline, size = Size(size.width, w))
        drawRect(SimpleGo.Hairline, Offset(size.width - w, 0f), Size(w, size.height))
      }
  )

  // The chevrons: only expanded, at rest and while no board is open
  val chevrons by animateFloatAsState(if (!boardOpen && !state.dragging && !state.collapsed) 1f else 0f, tween(200), label = "chevrons")
  val centre = sidebarWidth / 2
  if (chevrons > 0f) {
    GoChevrons(Modifier.align(Alignment.BottomStart).offset(x = GoLayout.chevronLeft(sidebarWidth, goSize).dp, y = (-41).dp).graphicsLayer { alpha = chevrons }, left = true)
    GoChevrons(Modifier.align(Alignment.BottomStart).offset(x = GoLayout.chevronRight(sidebarWidth, goSize).dp, y = (-41).dp).graphicsLayer { alpha = chevrons }, left = false)
  }

  // The button
  val ext = stretch.value
  val geo = GoLayout.geometry(sidebarWidth, state.collapsed, if (ext > 0f) GoAxis.X else GoAxis.NONE, side.toFloat(), ext).let {
    // the size follows the sidebar spring
    val left = if (ext > 0f && side < 0) maxOf(12f, centre - goSize / 2 - ext) else centre - goSize / 2
    it.copy(left = left, width = goSize + ext, size = goSize, bottom = (MainLayout.DOCK_HEIGHT - goSize) / 2)
  }
  val glint = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(900)
    glint.animateTo(1f, tween(2400, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
  }
  val shape = RoundedCornerShape(50)
  Box(
    Modifier
      .align(Alignment.BottomStart)
      .offset(x = geo.left.dp, y = (-geo.bottom).dp)
      .size(geo.width.dp, geo.size.dp)
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .simpleGoGlow(GoLayout.GLOW.dp, SimpleGo.Gold.copy(alpha = GoLayout.GLOW_ALPHA), shape)
      .simpleGoDisc(shape)
      .border(geo.border.dp, SimpleGo.Gold, shape)
      .drawWithContent {
        drawContent()
        drawGlint(glint.value, geo.border.dp.toPx())
      },
    contentAlignment = Alignment.Center
  ) {
    GoContent(ext, side, axis, dragDown, geo.font)
  }

  // The gold wave: a 44 dp ring from the button, scaled from 0.3 to 26 in 760 ms
  val wx = waveX
  if (wx != null) {
    Canvas(Modifier.matchParentSize()) {
      val p = wave.value
      val r = 22.dp.toPx() * (0.3f + 25.7f * p)
      val c = Offset(wx.dp.toPx(), size.height - 50.dp.toPx())
      val a = 1f - p
      drawCircle(SimpleGo.Gold.copy(alpha = 0.35f * a), r, c, style = Stroke(10.dp.toPx()))
      drawCircle(SimpleGo.GoldLight.copy(alpha = a), r, c, style = Stroke(2.dp.toPx()))
    }
  }

  // The touch area: the button at rest, so that a drag is measured against the window
  val description = stringResource(MRdesktopMain.strings.sg_main_go_description)
  Box(
    Modifier
      .align(Alignment.BottomStart)
      .offset(x = (centre - goSize / 2).dp, y = (-(MainLayout.DOCK_HEIGHT - goSize) / 2).dp)
      .size(goSize.dp)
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
              state.dragging = true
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
          state.dragging = false
          dragDown = 0f
          axis = GoAxis.NONE
          scope.launch { stretch.animateTo(0f, SimpleGo.go()) }
          act(action)
        }
      }
  )
}

@Composable
private fun GoChevrons(modifier: Modifier, left: Boolean) {
  val alphas = if (left) listOf(0.2f, 0.45f, 0.8f) else listOf(0.8f, 0.45f, 0.2f)
  Row(modifier.height(18.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    for (a in alphas) {
      Canvas(Modifier.size(10.dp, 18.dp).graphicsLayer { alpha = a }) {
        val s = 1.dp.toPx()
        val path = Path().apply {
          if (left) { moveTo(8 * s, 2 * s); lineTo(2 * s, 9 * s); lineTo(8 * s, 16 * s) }
          else { moveTo(2 * s, 2 * s); lineTo(8 * s, 9 * s); lineTo(2 * s, 16 * s) }
        }
        // drop-shadow 0 0 4px gold 70 %, as soft wider strokes under the line
        for ((w, al) in listOf(10f to 0.10f, 7f to 0.16f, 4.5f to 0.24f)) {
          drawPath(path, SimpleGo.Gold.copy(alpha = al), style = Stroke(w * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawPath(path, SimpleGo.GoldLight, style = Stroke(2.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
      }
    }
  }
}

/**
 * The labels of the button: while it stretches, "GO" slides out to the side and fades
 * (stretch / 28 dp); the action wipes in from the stretched end ((stretch - 36 dp) / 64 dp).
 * Right: "Link einfügen" with the clipboard; left: "Link erzeugen" with the link. Down: the search symbol.
 */
@Composable
private fun BoxScope.GoContent(ext: Float, side: Int, axis: GoAxis, dragDown: Float, font: Float) {
  val density = LocalDensity.current
  val out = if (axis == GoAxis.Y) (dragDown / 12f).coerceIn(0f, 1f) else (ext / 28f).coerceIn(0f, 1f)
  val inn = ((ext - 36f) / 64f).coerceIn(0f, 1f)
  val down = if (axis == GoAxis.Y) ((dragDown - 14f) / 18f).coerceIn(0f, 1f) else 0f
  val labelStyle = TextStyle(
    fontFamily = Inter, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, color = SimpleGo.GoldLight,
    shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.6f), Offset.Zero, with(density) { 10.dp.toPx() })
  )
  Text(
    "GO",
    Modifier
      .padding(start = 3.dp)
      .graphicsLayer {
        translationX = if (axis == GoAxis.Y) 0f else -side * out * 34.dp.toPx()
        translationY = if (axis == GoAxis.Y) out * 18.dp.toPx() else 0f
        val s = 1f - 0.45f * out
        scaleX = s
        scaleY = s
        alpha = 1f - out
      }
      .then(if (out > 0f) Modifier.blur((out * 3f).dp) else Modifier),
    style = TextStyle(
      fontFamily = SpaceGrotesk, fontSize = font.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, color = SimpleGo.GoldLight,
      shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.75f), Offset.Zero, with(density) { 14.dp.toPx() })
    ),
    maxLines = 1
  )
  if (side > 0 && inn > 0f) {
    Row(
      Modifier
        .align(Alignment.CenterEnd)
        .padding(end = 22.dp)
        .graphicsLayer { translationX = (1f - inn) * 26.dp.toPx() }
        .drawWithContent { clipRect(left = size.width * (1f - inn) - 12.dp.toPx(), top = -12.dp.toPx(), bottom = size.height + 12.dp.toPx(), right = size.width + 12.dp.toPx()) { this@drawWithContent.drawContent() } },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(stringResource(MRdesktopMain.strings.sg_main_go_paste), style = labelStyle, maxLines = 1)
      GlowingLineIcon(MainIcons.ClipboardBold, 20.dp, SimpleGo.GoldLight)
    }
  }
  if (side < 0 && inn > 0f) {
    Row(
      Modifier
        .align(Alignment.CenterStart)
        .padding(start = 22.dp)
        .graphicsLayer { translationX = -(1f - inn) * 26.dp.toPx() }
        .drawWithContent { clipRect(left = -12.dp.toPx(), top = -12.dp.toPx(), bottom = size.height + 12.dp.toPx(), right = size.width * inn + 12.dp.toPx()) { this@drawWithContent.drawContent() } },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      GlowingLineIcon(SentinelIcons.LinkBold, 20.dp, SimpleGo.GoldLight)
      Text(stringResource(MR.strings.sx_go_link), style = labelStyle, maxLines = 1)
    }
  }
  if (down > 0f) {
    GlowingLineIcon(
      SentinelIcons.Search, 22.dp, SimpleGo.GoldLight,
      Modifier.graphicsLayer {
        translationY = -(1f - down) * 18.dp.toPx()
        val s = 0.6f + 0.4f * down
        scaleX = s
        scaleY = s
        alpha = down
      }
    )
  }
}

/** The sheen of the design: one sweep of light around the rim, once, fading in over 12 % and out over the last 15 %. */
private fun DrawScope.drawGlint(p: Float, w: Float) {
  if (p <= 0f || p >= 1f) return
  val a = when {
    p < 0.12f -> p / 0.12f
    p > 0.85f -> (1f - p) / 0.15f
    else -> 1f
  }
  val c = Offset(size.width / 2, size.height / 2)
  val clear = SimpleGo.Glint.copy(alpha = 0f)
  val brush = Brush.sweepGradient(0f to clear, (28f / 360f) to SimpleGo.Glint.copy(alpha = 0.95f * a), (64f / 360f) to clear, 1f to clear, center = c)
  rotate(360f * p - 90f, c) {
    drawRoundRect(brush, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius((size.height - w) / 2), style = Stroke(w))
  }
}
