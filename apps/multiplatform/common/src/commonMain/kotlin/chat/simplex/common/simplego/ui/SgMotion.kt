package chat.simplex.common.simplego.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode

/**
 * One keyframe of a CSS animation for one property: [at] from 0 to 1, the [value] there, and the
 * timing function of the segment that starts here (CSS: the keyframe's animation-timing-function,
 * else the animation's own).
 */
class SgKey(val at: Float, val value: Float, val easing: Easing = LinearEasing)

/** The value of a CSS keyframe animation at [t] (0 to 1), segment by segment, as a browser computes it. */
fun sgKeyframes(t: Float, keys: List<SgKey>): Float {
  if (t <= keys.first().at) return keys.first().value
  for (i in 0 until keys.size - 1) {
    val a = keys[i]
    val b = keys[i + 1]
    if (t <= b.at) {
      val span = b.at - a.at
      if (span <= 0f) return b.value
      val f = a.easing.transform(((t - a.at) / span).coerceIn(0f, 1f))
      return a.value + (b.value - a.value) * f
    }
  }
  return keys.last().value
}

/**
 * A CSS transition from [from] to [to], [duration] ms long, starting [delay] ms after the time
 * origin, at [elapsed] ms.
 */
fun sgTransition(elapsed: Float, delay: Float, duration: Float, easing: Easing, from: Float, to: Float): Float {
  val p = ((elapsed - delay) / duration).coerceIn(0f, 1f)
  return from + (to - from) * easing.transform(p)
}

/**
 * CSS `filter: blur(x)` and the blur of box-shadow and drop-shadow, as a Compose render effect.
 * CSS gives the standard deviation (blur(x): x; shadows: half the blur radius); Compose takes a
 * radius that it converts with sigma = 0.57735 r + 0.5 (BlurEffect.convertRadiusToSigma, the same
 * on every platform), so the radius is converted back here.
 */
fun sgBlurEffect(sigmaPx: Float): RenderEffect? {
  if (sigmaPx <= 0.5f) return null
  val r = (sigmaPx - 0.5f) / 0.57735f
  return BlurEffect(r, r, TileMode.Decal)
}
