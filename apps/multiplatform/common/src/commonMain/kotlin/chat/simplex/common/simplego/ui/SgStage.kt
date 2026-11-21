package chat.simplex.common.simplego.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.simplego.ui.SgDiscGlow.drawDiscGlow
import kotlin.math.sqrt

/**
 * The light of one step (a row of the design file's `AU` table): the side offset, centre height,
 * size and opacity of the two mirrored light fields, and the centre height and opacity of the core
 * light, in the design frame's px.
 */
class SgLight(val side: Float, val y: Float, val size: Float, val opacity: Float, val coreY: Float, val coreOpacity: Float)

/** The design frame the stage was drawn for: its size and the core light's size, in px. */
class SgFrame(val width: Float, val height: Float, val coreSize: Float)

/** One star of the star field, in the design frame's px (top relative to the field, which starts 120 px above the frame). */
class SgStar(val left: Float, val top: Float, val size: Float, val opacity: Float)

object SgStars {
  /**
   * `makeStars()` of the design files: [pairs] mirrored pairs from the same linear congruential
   * generator, computed in double precision as the browser does, so every run shows the same sky.
   */
  fun make(seed: Long = 20261121L, pairs: Int = 34, halfWidth: Double = 620.0, height: Double = 1040.0, frameWidth: Double = 1280.0): List<SgStar> {
    var s = seed.toDouble()
    fun rnd(): Double {
      s = (s * 1103515245.0 + 12345.0) % 2147483648.0
      return s / 2147483648.0
    }
    fun fixed(v: Double, digits: Int): Float {
      val k = if (digits == 1) 10.0 else 100.0
      return (kotlin.math.round(v * k) / k).toFloat()
    }
    val out = ArrayList<SgStar>(pairs * 2)
    repeat(pairs) {
      val x = rnd() * halfWidth
      val y = rnd() * height
      val r = rnd()
      val sz = if (r < 0.25) 2.0 else if (r < 0.6) 1.5 else 1.0
      val o = fixed(0.3 + rnd() * 0.3, 2)
      out += SgStar(fixed(x, 1), fixed(y, 1), sz.toFloat(), o)
      out += SgStar(fixed(frameWidth - x - sz, 1), fixed(y, 1), sz.toFloat(), o)
    }
    return out
  }
}

/**
 * The SimpleGo stage (`.stage` of the design files): the ground, two mirrored gold light fields and
 * the core light (`.aur`, `.aur.core`), which glide to each step's [light] in 2000 ms (opacity in
 * 1600 ms), the star field, which moves up by [starShift] px per step in 2000 ms, and the line,
 * the bright points and the bloom of [cut]. The design frame stays centred in the window; the line
 * sits at the window's vertical centre.
 */
@Composable
fun SimpleGoStage(frame: SgFrame, light: SgLight, starShift: Float, stars: List<SgStar>, cut: SgSceneCut<*>, modifier: Modifier = Modifier) {
  val glide = tween<Float>(2000, easing = SgEasing.Glide)
  val fade = tween<Float>(1600, easing = SgEasing.Ease)
  val side by animateFloatAsState(light.side, glide)
  val y by animateFloatAsState(light.y, glide)
  val size by animateFloatAsState(light.size, glide)
  val opacity by animateFloatAsState(light.opacity, fade)
  val coreY by animateFloatAsState(light.coreY, glide)
  val coreOpacity by animateFloatAsState(light.coreOpacity, fade)
  val shift by animateFloatAsState(starShift, glide)

  Box(modifier.fillMaxSize().background(SgColors.ground)) {
    Canvas(Modifier.fillMaxSize()) {
      val k = density
      val ox = (this.size.width - frame.width * k) / 2f
      val oy = (this.size.height - frame.height * k) / 2f
      val cx = frame.width / 2f
      // .aur: radial-gradient(circle, ...) sized to the farthest corner, clipped to the circle
      fun aur(left: Float, top: Float, s: Float, a: Float, stops: List<Pair<Float, Color>>) {
        if (a <= 0f || s <= 0f) return
        val c = Offset(ox + (left + s / 2f) * k, oy + (top + s / 2f) * k)
        val brush = Brush.radialGradient(*stops.toTypedArray(), center = c, radius = s / 2f * sqrt(2f) * k)
        drawCircle(brush, radius = s / 2f * k, center = c, alpha = a)
      }
      val gold = listOf(0f to SgColors.rgba(212, 175, 55, .20f), 0.4f to SgColors.rgba(212, 175, 55, .07f), 0.7f to SgColors.rgba(212, 175, 55, 0f))
      aur(cx - side - size / 2f, y - size / 2f + 100f, size, opacity, gold)
      aur(cx + side - size / 2f, y - size / 2f + 100f, size, opacity, gold)
      val core = listOf(0f to SgColors.rgba(255, 243, 196, .14f), 0.45f to SgColors.rgba(212, 175, 55, .05f), 0.7f to SgColors.rgba(212, 175, 55, 0f))
      aur(cx - frame.coreSize / 2f, coreY - frame.coreSize / 2f + 100f, frame.coreSize, coreOpacity, core)
      // .stars: 120 px above the frame, each star with box-shadow 0 0 4px rgba(247,231,166,.6)
      val starGlow = SgColors.rgba(247, 231, 166, .6f)
      for (st in stars) {
        val c = Offset(ox + (st.left + st.size / 2f) * k, oy + (st.top - 120f + shift + st.size / 2f) * k)
        drawDiscGlow(c, st.size / 2f * k, 4f * k, 0f, starGlow, st.opacity)
        drawCircle(SgColors.goldPale, radius = st.size / 2f * k, center = c, alpha = st.opacity)
      }
    }
    if (!cut.reducedMotion) {
      Bloom(cut)
      Beam(cut)
    }
  }
}

private fun effectProgress(cut: SgSceneCut<*>): Float =
  if (cut.tick == 0) -1f else (cut.elapsed / SgSceneCut.EFFECT_MS).coerceIn(0f, 1f)

private val beamOpacity = listOf(
  SgKey(0f, 0f, SgEasing.BeamStart), SgKey(0.05f, 1f, SgEasing.Glide), SgKey(0.38f, 1f), SgKey(0.46f, 1f, SgEasing.BeamFade),
  SgKey(0.72f, 0f), SgKey(1f, 0f)
)
private val beamScale = listOf(
  SgKey(0f, 0f, SgEasing.BeamStart), SgKey(0.05f, 0.02f, SgEasing.Glide), SgKey(0.38f, 1f), SgKey(0.46f, 1f, SgEasing.BeamFade),
  SgKey(0.72f, 1f), SgKey(1f, 1f)
)
private val glintLeft = listOf(SgKey(0f, 0.5f, SgEasing.Glint), SgKey(0.3f, 0.5f, SgEasing.Glint), SgKey(0.75f, 0.04f, SgEasing.Glint), SgKey(1f, 0.04f))
private val glintOpacity = listOf(
  SgKey(0f, 0f, SgEasing.Glint), SgKey(0.3f, 0f, SgEasing.Glint), SgKey(0.4f, 1f, SgEasing.Glint), SgKey(0.75f, 0f, SgEasing.Glint), SgKey(1f, 0f)
)
private val bloomOpacity = listOf(
  SgKey(0f, 0f, SgEasing.Ease), SgKey(0.25f, 0.5f, SgEasing.Ease), SgKey(0.4f, 1f, SgEasing.Ease), SgKey(0.62f, 0.35f, SgEasing.Ease),
  SgKey(0.85f, 0f), SgKey(1f, 0f)
)
private val bloomScale = listOf(
  SgKey(0f, 0.15f, SgEasing.Ease), SgKey(0.25f, 0.3f, SgEasing.Ease), SgKey(0.4f, 0.6f, SgEasing.Ease), SgKey(0.62f, 1.6f, SgEasing.Ease),
  SgKey(0.85f, 2.2f), SgKey(1f, 2.2f)
)

/** `.beam` with its two `.gl` points: 2 px at the vertical centre, scaled from the centre. */
@Composable
private fun BoxScope.Beam(cut: SgSceneCut<*>) {
  BoxWithConstraints(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(2.dp)) {
    val beamWidth = maxWidth
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer {
          val p = effectProgress(cut)
          if (p < 0f) {
            alpha = 0f
            return@graphicsLayer
          }
          alpha = sgKeyframes(p, beamOpacity)
          scaleX = sgKeyframes(p, beamScale)
          transformOrigin = TransformOrigin.Center
        }
    ) {
      SgBoxShadow(RectangleShape, SgColors.rgba(212, 175, 55, .55f), blur = 14.dp, spread = 2.dp)
      Box(
        Modifier.fillMaxSize().background(
          Brush.horizontalGradient(
            0f to SgColors.rgba(212, 175, 55, 0f), 0.18f to SgColors.gold, 0.5f to SgColors.goldLight, 0.82f to SgColors.gold, 1f to SgColors.rgba(212, 175, 55, 0f)
          )
        )
      )
      Glint(cut, beamWidth, left = true)
      Glint(cut, beamWidth, left = false)
    }
  }
}

/** `.gl`: 22 x 8 px, top -3 px on the beam, from the centre outwards (glL, glR). */
@Composable
private fun BoxScope.Glint(cut: SgSceneCut<*>, beamWidth: Dp, left: Boolean) {
  Box(
    Modifier
      .align(Alignment.CenterStart)
      .requiredSize(22.dp, 8.dp)
      .graphicsLayer {
        val p = effectProgress(cut)
        if (p < 0f) {
          alpha = 0f
          return@graphicsLayer
        }
        val l = sgKeyframes(p, glintLeft)
        alpha = sgKeyframes(p, glintOpacity)
        translationX = (if (left) l else 1f - l) * beamWidth.toPx() - 11.dp.toPx()
      }
  ) {
    SgBoxShadow(RoundedCornerShape(4.dp), SgColors.rgba(255, 243, 196, .85f), blur = 14.dp, spread = 4.dp)
    Box(Modifier.fillMaxSize().background(SgColors.glint, RoundedCornerShape(4.dp)))
  }
}

/** `.bloom`: a flat ellipse 120 px wider than the window and 240 px high on the line, scaled in height. */
@Composable
private fun BoxScope.Bloom(cut: SgSceneCut<*>) {
  Box(
    Modifier
      .align(Alignment.Center)
      .fillMaxWidth()
      .height(240.dp)
      .graphicsLayer {
        val p = effectProgress(cut)
        if (p < 0f) {
          alpha = 0f
          return@graphicsLayer
        }
        alpha = sgKeyframes(p, bloomOpacity)
        scaleY = sgKeyframes(p, bloomScale)
        transformOrigin = TransformOrigin.Center
      }
      .drawBehind {
        // radial-gradient(ellipse at center, ...) sized to the farthest corner of a box 120 px wider than the window
        val w = size.width + 120.dp.toPx()
        val h = size.height
        val c = Offset(size.width / 2f, h / 2f)
        val rx = w / 2f * sqrt(2f)
        scale(1f, h / w, pivot = c) {
          drawCircle(
            Brush.radialGradient(
              0f to SgColors.rgba(255, 243, 196, .42f), 0.28f to SgColors.rgba(212, 175, 55, .16f), 0.62f to SgColors.rgba(212, 175, 55, 0f),
              center = c, radius = rx
            ),
            radius = rx, center = c
          )
        }
      }
  )
}
