package chat.simplex.common.simplego.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay

/**
 * The SimpleGo scene cut (the CSS of `.pane`, `.pane.on`, `.beam`, `.gl`, `.bloom` and `.lbl` in the
 * design files), as a clock: [elapsed] is the time in ms since the last cut started. Everything
 * that moves with the cut reads it while drawing, so a cut redraws but does not recompose.
 *
 * - 0 to 560 ms: the old scene closes into the line at the vertical centre; its elements blur to
 *   10 px and fade in 420 ms.
 * - 0 to 1600 ms: the line draws out from the centre, holds and fades, with the two bright points and
 *   the bloom (drawn by [SimpleGoStage]).
 * - from 620 ms: the new scene opens out of the line; its elements arrive one by one (700 ms, then
 *   every 110 ms; rows of a card from 980 ms, every 70 ms).
 * The first scene opens the same way, [FIRST_OPEN_DELAY_MS] after the first frame.
 * Reduced motion: no line, no bloom, no blur, no clip; the scenes cross-fade in 150 ms.
 */
@Stable
class SgSceneCut<K>(initial: K, val reducedMotion: Boolean) {
  var current by mutableStateOf(initial)
    private set
  var previous by mutableStateOf<K?>(null)
    private set
  /** 0 until the first scene opens; every cut adds one. */
  var tick by mutableIntStateOf(0)
    private set
  internal val clock = mutableFloatStateOf(0f)
  val elapsed: Float get() = clock.floatValue

  internal fun cutTo(key: K) {
    if (tick == 0) {
      current = key
      return
    }
    if (key == current) return
    previous = current
    current = key
    clock.floatValue = 0f
    tick++
  }

  internal fun open() {
    if (tick == 0) {
      clock.floatValue = 0f
      tick = 1
    }
  }

  internal fun dropPrevious() {
    previous = null
  }

  companion object {
    const val FIRST_OPEN_DELAY_MS = 150L
    const val LEAVE_MS = 560f
    const val OPEN_DELAY_MS = 620f
    const val EFFECT_MS = 1600f
    const val ITEM_DELAY_MS = 700f
    const val ITEM_STEP_MS = 110f
    const val ROW_DELAY_MS = 980f
    const val ROW_STEP_MS = 70f
    /** The last value that changes: the eighth element's scale ends at 1470 + 1100 ms; the route at 2600. */
    const val SETTLED_MS = 2700f
    const val REDUCED_MS = 150f
  }
}

/** The cut for [key]: a new key starts a cut; the first scene opens after its delay. */
@Composable
fun <K> rememberSgSceneCut(key: K, reducedMotion: Boolean): SgSceneCut<K> {
  val cut = remember { SgSceneCut(key, reducedMotion) }
  LaunchedEffect(Unit) {
    delay(SgSceneCut.FIRST_OPEN_DELAY_MS)
    cut.open()
  }
  SideEffect { if (cut.current != key) cut.cutTo(key) }
  LaunchedEffect(cut.tick) {
    if (cut.tick == 0) return@LaunchedEffect
    val start = withFrameNanos { it }
    while (true) {
      val t = withFrameNanos { it }
      val ms = (t - start) / 1_000_000f
      cut.clock.floatValue = ms
      if (ms >= SgSceneCut.LEAVE_MS + 60f && cut.previous != null) cut.dropPrevious()
      if (ms >= SgSceneCut.SETTLED_MS) break
    }
  }
  return cut
}

/** Which of the two scenes a pane draws. */
enum class SgPanePhase { OPENING, LEAVING }

private class SgPaneClock(val cut: SgSceneCut<*>, val phase: SgPanePhase)

private val LocalSgPane = staticCompositionLocalOf<SgPaneClock?> { null }

/**
 * The panes of the cut: the leaving scene while it closes, and the current one. [content] draws
 * one scene for its key; mark its elements with [sgItem] and the rows of its cards with [sgRow].
 */
@Composable
fun <K> SgScenePanes(cut: SgSceneCut<K>, modifier: Modifier = Modifier, content: @Composable BoxScope.(K) -> Unit) {
  Box(modifier.fillMaxSize()) {
    val prev = cut.previous
    val panes = listOfNotNull(
      prev?.let { Triple(it, cut.tick - 1, SgPanePhase.LEAVING) },
      Triple(cut.current, cut.tick.coerceAtLeast(1), SgPanePhase.OPENING)
    )
    // One call site, so the scene that leaves keeps its state while it closes
    for ((sceneKey, sceneTick, phase) in panes) {
      key(sceneKey, sceneTick) { Pane(cut, phase) { content(sceneKey) } }
    }
  }
}

@Composable
private fun Pane(cut: SgSceneCut<*>, phase: SgPanePhase, content: @Composable BoxScope.() -> Unit) {
  val clock = remember(cut, phase) { SgPaneClock(cut, phase) }
  CompositionLocalProvider(LocalSgPane provides clock) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer {
          if (cut.reducedMotion) return@graphicsLayer
          // clip-path: inset(c 0 c 0), c from 0 (open) to half the height (the line); scale around the centre
          val (closed, scale) = paneValues(cut, phase)
          val inset = size.height / 2f * closed
          clip = true
          shape = InsetShape(inset)
          scaleX = scale
          scaleY = scale
          transformOrigin = TransformOrigin.Center
        },
      content = content
    )
  }
}

/** How far the pane is closed (0 open, 1 a line) and its scale. */
private fun paneValues(cut: SgSceneCut<*>, phase: SgPanePhase): Pair<Float, Float> {
  if (cut.tick == 0) return 1f to 0.985f
  val t = cut.elapsed
  return when (phase) {
    SgPanePhase.LEAVING -> sgTransition(t, 0f, 560f, SgEasing.Close, 0f, 1f) to sgTransition(t, 0f, 560f, SgEasing.Close, 1f, 0.985f)
    SgPanePhase.OPENING -> sgTransition(t, 620f, 900f, SgEasing.Open, 1f, 0f) to sgTransition(t, 620f, 1200f, SgEasing.Open, 0.985f, 1f)
  }
}

private class InsetShape(private val inset: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
    Outline.Rectangle(Rect(0f, inset.coerceAtMost(size.height / 2f), size.width, (size.height - inset).coerceAtLeast(size.height / 2f)))
}

/**
 * The [index]th element of a scene (0 based, the CSS nth-child order): it leaves with the cut and
 * arrives from 700 ms, 110 ms after the one before it, from scale 0.96 and 10 px blur.
 */
fun Modifier.sgItem(index: Int): Modifier = sgElement(SgSceneCut.ITEM_DELAY_MS + SgSceneCut.ITEM_STEP_MS * index)

/** The [index]th row of a card in a scene: from 980 ms, 70 ms apart. */
fun Modifier.sgRow(index: Int): Modifier = sgElement(SgSceneCut.ROW_DELAY_MS + SgSceneCut.ROW_STEP_MS * index)

private fun Modifier.sgElement(delay: Float): Modifier = composed {
  val pane = LocalSgPane.current ?: return@composed this
  graphicsLayer {
    val cut = pane.cut
    val t = cut.elapsed
    if (cut.reducedMotion) {
      alpha = when {
        cut.tick == 0 -> 0f
        pane.phase == SgPanePhase.LEAVING -> sgTransition(t, 0f, SgSceneCut.REDUCED_MS, SgEasing.Ease, 1f, 0f)
        else -> sgTransition(t, 0f, SgSceneCut.REDUCED_MS, SgEasing.Ease, 0f, 1f)
      }
      return@graphicsLayer
    }
    val (a, s, blur) = when {
      cut.tick == 0 -> Triple(0f, 0.96f, 10f)
      pane.phase == SgPanePhase.LEAVING -> Triple(
        sgTransition(t, 0f, 420f, SgEasing.Ease, 1f, 0f),
        sgTransition(t, 0f, 560f, SgEasing.Close, 1f, 0.96f),
        sgTransition(t, 0f, 420f, SgEasing.Ease, 0f, 10f)
      )
      else -> Triple(
        sgTransition(t, delay, 760f, SgEasing.Ease, 0f, 1f),
        sgTransition(t, delay, 1100f, SgEasing.Open, 0.96f, 1f),
        sgTransition(t, delay, 760f, SgEasing.Ease, 10f, 0f)
      )
    }
    alpha = a
    scaleX = s
    scaleY = s
    renderEffect = sgBlurEffect(blur * density)
  }
}

/**
 * The time in ms since the current scene's cut, for effects of a scene that start with it (the
 * route line of the activated step: 1400 ms after the cut). Read it only while drawing.
 */
@Composable
fun sgSceneTime(): () -> Float {
  val pane = LocalSgPane.current ?: return { Float.MAX_VALUE }
  return { if (pane.cut.tick == 0) 0f else pane.cut.elapsed }
}

/** Whether motion is reduced for the scene being drawn. */
@Composable
fun sgReducedMotion(): Boolean = LocalSgPane.current?.cut?.reducedMotion ?: false

/**
 * The label of the continue plate (`.lbl` and `lb0`): it leaves with the cut and comes back with the
 * new scene, hidden until 40 % of 1600 ms, then up from 12 px and 6 px blur by 70 %. Before the first
 * scene opens it is hidden.
 */
fun Modifier.sgPlateLabel(cut: SgSceneCut<*>): Modifier = graphicsLayer {
  if (cut.tick == 0) {
    alpha = 0f
    return@graphicsLayer
  }
  if (cut.reducedMotion) return@graphicsLayer
  val p = (cut.elapsed / SgSceneCut.EFFECT_MS).coerceIn(0f, 1f)
  val k = listOf(SgKey(0f, 0f, SgEasing.Ease), SgKey(0.4f, 0f, SgEasing.Ease), SgKey(0.7f, 1f, SgEasing.Ease), SgKey(1f, 1f))
  val f = sgKeyframes(p, k)
  alpha = f
  translationY = (1f - f) * 12f * density
  renderEffect = sgBlurEffect((1f - f) * 6f * density)
}
