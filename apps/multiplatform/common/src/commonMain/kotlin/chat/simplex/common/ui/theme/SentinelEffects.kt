package chat.simplex.common.ui.theme

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.*

/** The gold gradient of the designs, top to bottom: #E2C25A 0%, #D4AF37 55%, #BE9A2C 100%. */
fun Modifier.sentinelGoldBackground(): Modifier =
  background(Brush.verticalGradient(0f to SentinelDesign.GoldTop, 0.55f to SentinelDesign.Gold, 1f to SentinelDesign.GoldBottom))

/** [this] grown by [d] on every side (shrunk for a negative [d]), the corner radii with it. */
fun RoundRect.inflate(d: Float): RoundRect {
  fun r(c: CornerRadius) = CornerRadius((c.x + d).coerceAtLeast(0f), (c.y + d).coerceAtLeast(0f))
  return RoundRect(
    left - d, top - d, right + d, bottom + d,
    topLeftCornerRadius = r(topLeftCornerRadius),
    topRightCornerRadius = r(topRightCornerRadius),
    bottomRightCornerRadius = r(bottomRightCornerRadius),
    bottomLeftCornerRadius = r(bottomLeftCornerRadius)
  )
}
