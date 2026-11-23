package chat.simplex.common.simplego.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import chat.simplex.common.simplego.ui.SgDiscGlow.drawDiscGlow
import kotlin.math.ceil

/**
 * `.lr`, the Leuchtring: a circle with a gold ring (2 px, 2.5 px at 72 px), the radial ground
 * `radial-gradient(120% 140% at 50% 0%, #2A2416 0%, #0F0F11 70%)`, the glow `0 0 14px
 * rgba(212,175,55,.25)` (or the given one) and the icon in `#F7E7A6` with a 4 px gold glow. The
 * warning variant (`.lr.warn`) has the ring and the icon in `#FB923C`, its own glow and no icon glow.
 */
@Composable
fun LeuchtRing(
  size: Dp,
  modifier: Modifier = Modifier,
  warn: Boolean = false,
  ringWidth: Dp = 2.dp,
  glowBlur: Dp = 14.dp,
  glowColor: Color = if (warn) SgColors.rgba(251, 146, 60, .25f) else SgColors.rgba(212, 175, 55, .25f),
  content: @Composable BoxScope.() -> Unit = {},
) {
  Box(
    modifier
      .size(size)
      .drawBehind {
        val r = this.size.width / 2f
        val c = Offset(r, r)
        drawDiscGlow(c, r, glowBlur.toPx(), 0f, glowColor)
        val bw = ringWidth.toPx()
        val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(0f, 0f, this@drawBehind.size.width, this@drawBehind.size.height)) }
        clipPath(circle) {
          // the gradient's box is the padding box: inside the ring, 120 % x 140 % around its top centre
          val inner = this.size.width - 2 * bw
          val rx = inner * 1.2f
          val top = Offset(r, bw)
          scale(1f, 1.4f / 1.2f, pivot = top) {
            drawRect(
              Brush.radialGradient(0f to SgColors.ringGround, 0.7f to SgColors.sheet, center = top, radius = rx),
              topLeft = Offset(-this.size.width, -this.size.height), size = Size(this.size.width * 3, this.size.height * 3)
            )
          }
        }
        drawCircle(if (warn) SgColors.warning else SgColors.gold, radius = r - bw / 2f, center = c, style = Stroke(bw))
      },
    contentAlignment = Alignment.Center,
    content = content
  )
}

/** The icon inside a [LeuchtRing]: `#F7E7A6` with drop-shadow 0 0 4px rgba(212,175,55,.8), or `#FB923C` without glow. */
@Composable
fun LeuchtIcon(icon: SgIcon, size: Dp, strokeWidth: Float, warn: Boolean = false) {
  SgIconView(
    icon, size,
    color = if (warn) SgColors.warning else SgColors.goldPale,
    strokeWidth = strokeWidth,
    glow = if (warn) null else SgColors.rgba(212, 175, 55, .8f)
  )
}

/**
 * The ring that draws itself once around a 72 px Leuchtring while something is checked (`.spin`):
 * a 2.5 px gold circle of radius 43 in a 92 px box, from the top clockwise in 1400 ms. It does not
 * spin; when it is complete it stays.
 */
@Composable
fun SgDrawnRing(modifier: Modifier = Modifier, durationMs: Int = 1400) {
  val reduced = sgReducedMotion()
  val progress = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) progress.animateTo(1f, tween(durationMs, easing = SgEasing.Glide)) }
  Canvas(modifier.size(92.dp)) {
    val k = size.width / 92f
    val r = 43f * k
    // stroke-dasharray 271 on a circumference of 2 pi 43 (270.2): the whole circle is one dash
    val sweep = (360f * 271f / (2f * kotlin.math.PI.toFloat() * 43f) * progress.value).coerceAtMost(360f)
    if (sweep <= 0f) return@Canvas
    rotate(-90f) {
      drawArc(
        SgColors.gold, 0f, sweep, false, topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r),
        style = Stroke(2.5f * k, cap = StrokeCap.Round)
      )
    }
  }
}

/**
 * The continue plate (`.plate`): 58 px pill. Enabled: the gold gradient, label `#0A0A0B` Inter 17
 * weight 600 with 0.2 px letter spacing, the arrow where [arrow], shadow `0 8px 24px
 * rgba(212,175,55,.22)` and the inner top highlight `rgba(255,243,196,.6)`. Disabled: `#161618`,
 * label `#5C5C62`, no shadow. Pressed: scale [pressScale] in 200 ms with the overshooting curve
 * (the activation: 0.97, also when disabled; the settings page: 0.96, not when disabled).
 * [labelModifier] is the plate label's motion ([sgPlateLabel]). [height], [labelSize] and [glow]
 * (the outer gold shadow) are for the desktop activation's smaller plate without glow.
 */
@Composable
fun ContinuePlate(
  label: String,
  enabled: Boolean,
  arrow: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  labelModifier: Modifier = Modifier,
  leading: (@Composable () -> Unit)? = null,
  pressScale: Float = 0.97f,
  pressWhenDisabled: Boolean = true,
  height: Dp = 58.dp,
  labelSize: Int = 17,
  glow: Boolean = true,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed && (enabled || pressWhenDisabled)) pressScale else 1f, tween(200, easing = SgEasing.Press))
  val fg by animateColorAsState(if (enabled) SgColors.onGold else SgColors.disabled, tween(220, easing = SgEasing.Ease))
  val shadow by animateFloatAsState(if (enabled) 1f else 0f, tween(220, easing = SgEasing.Ease))
  val shape = RoundedCornerShape(50)
  Box(
    modifier
      .height(height)
      .graphicsLayer { scaleX = scale; scaleY = scale }
  ) {
    if (glow) SgBoxShadow(shape, SgColors.rgba(212, 175, 55, .22f), offsetY = 8.dp, blur = 24.dp, alpha = { shadow })
    Row(
      Modifier
        .matchParentSize()
        .clip(shape)
        .drawBehind {
          if (enabled) {
            drawRect(Brush.verticalGradient(0f to SgColors.goldBright, 0.55f to SgColors.gold, 1f to SgColors.goldDeep))
            // inset 0 1px 0: the pill minus itself moved down 1 px
            val o = shape.createOutline(size, layoutDirection, this)
            val pill = Path().apply { addOutline(o) }
            val moved = Path().apply { addPath(pill, Offset(0f, 1.dp.toPx())) }
            val rim = Path().apply { op(pill, moved, PathOperation.Difference) }
            drawPath(rim, SgColors.rgba(255, 243, 196, .6f))
          } else {
            drawRect(SgColors.surface)
          }
        }
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
        .semantics { if (!enabled) disabled() }
        .padding(horizontal = 22.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically
    ) {
      leading?.invoke()
      Box(Modifier.height(24.dp).clip(RectangleShape), contentAlignment = Alignment.Center) {
        Text(label, style = SgType.inter(labelSize, 22, FontWeight.SemiBold, fg, letterSpacing = 0.2.sp), maxLines = 1, softWrap = false, modifier = labelModifier)
      }
      if (arrow) SgIconView(SgIcons.arrow, 18.dp, fg, 2.4f, labelModifier)
    }
  }
}

/** The DE/EN pill of the header: [background] (`#161618`), 3 px padding, buttons 30 px high, Inter 12 weight 700. */
@Composable
fun LanguagePill(language: String, setLanguage: (String) -> Unit, modifier: Modifier = Modifier, background: Color = SgColors.surface) {
  Row(modifier.clip(CircleShape).background(background).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    for ((code, text) in listOf("de" to "DE", "en" to "EN")) {
      val selected = language == code
      Box(
        Modifier
          .height(30.dp)
          .clip(CircleShape)
          .background(if (selected) SgColors.gold else Color.Transparent)
          .pointerHoverIcon(PointerIcon.Hand)
          .clickable(role = Role.Button) { if (!selected) setLanguage(code) }
          .semantics { this.selected = selected }
          .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(text, style = SgType.inter(12, 15, FontWeight.Bold, if (selected) SgColors.onGold else SgColors.textMuted))
      }
    }
  }
}

/** The gold back chevron (12 x 20, stroke 2.2) in a 44 px touch area; it fades in 200 ms. */
@Composable
fun BackChevron(visible: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(200, easing = SgEasing.Ease))
  Box(
    modifier
      .size(44.dp)
      .graphicsLayer { this.alpha = alpha }
      .clip(CircleShape)
      .then(
        if (visible) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }
        else Modifier.clearAndSetSemantics {}
      ),
    contentAlignment = Alignment.Center
  ) {
    SgIconView(SgIcons.back, 12.dp, SgColors.gold, 2.2f, height = 20.dp)
  }
}

/**
 * The pill field: [background] (`#161618`), 2 px border in [borderColor] (changing in 200 ms), padding 0 18 px,
 * the text centred, the caret gold. The text keeps its cursor at the end, so formatting while
 * typing cannot move it.
 */
@Composable
fun PillField(
  value: String,
  onChange: (String) -> Unit,
  height: Dp,
  textStyle: TextStyle,
  placeholder: String,
  borderColor: Color,
  label: String,
  modifier: Modifier = Modifier,
  focus: FocusRequester = remember { FocusRequester() },
  background: Color = SgColors.surface,
) {
  val border by animateColorAsState(borderColor, tween(200, easing = SgEasing.Ease))
  val shape = RoundedCornerShape(50)
  BasicTextField(
    value = TextFieldValue(value, TextRange(value.length)),
    onValueChange = { onChange(it.text) },
    singleLine = true,
    textStyle = textStyle,
    cursorBrush = SolidColor(SgColors.gold),
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
    modifier = modifier
      .fillMaxWidth()
      .height(height)
      .focusRequester(focus)
      .semantics { contentDescription = label }
      .clip(shape)
      .background(background)
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(border, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = androidx.compose.ui.geometry.CornerRadius((size.height - w) / 2), style = Stroke(w))
      },
    decorationBox = { inner ->
      Box(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        if (value.isEmpty()) Text(placeholder, style = textStyle.copy(color = SgColors.placeholder), maxLines = 1, softWrap = false)
        inner()
      }
    }
  )
}

/** A card: radius [radius], [background] (`#161618`), no frame (or a 2 px [frame] that carries meaning). */
@Composable
fun SgCard(modifier: Modifier = Modifier, radius: Dp = 18.dp, frame: Color? = null, background: Color = SgColors.surface, content: @Composable ColumnScope.() -> Unit) {
  val shape = RoundedCornerShape(radius)
  Column(
    modifier
      .clip(shape)
      .background(background)
      .then(
        if (frame == null) Modifier else Modifier.drawBehind {
          val w = 2.dp.toPx()
          drawRoundRect(frame, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius.toPx() - w / 2), style = Stroke(w))
        }
      ),
    content = content
  )
}

/** A straight 1 px divider inside a card. */
@Composable
fun SgDivider(color: Color = SgColors.divider, modifier: Modifier = Modifier) {
  Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/**
 * The shake of a refusal (`@keyframes shake`, 420 ms, cubic-bezier(.36,.07,.19,.97) per segment):
 * once each time [count] changes, and when the element appears with a count above 0 if
 * [onAppear]. Never with reduced motion.
 */
fun Modifier.sgShake(count: Int, onAppear: Boolean): Modifier = composed {
  val reduced = sgReducedMotion()
  val first = remember { count }
  val t = remember { Animatable(1f) }
  LaunchedEffect(count) {
    if (reduced || count == 0 || (count == first && !onAppear)) return@LaunchedEffect
    t.snapTo(0f)
    t.animateTo(1f, tween(420, easing = LinearEasing))
  }
  graphicsLayer {
    val keys = listOf(
      SgKey(0f, 0f, SgEasing.Shake), SgKey(0.2f, -10f, SgEasing.Shake), SgKey(0.4f, 9f, SgEasing.Shake),
      SgKey(0.6f, -6f, SgEasing.Shake), SgKey(0.8f, 4f, SgEasing.Shake), SgKey(1f, 0f)
    )
    translationX = sgKeyframes(t.value, keys) * density
  }
}

/**
 * Text that never leaves a single word alone on a line: each part between hand breaks (`\n`) is
 * set in the narrowest width that keeps its number of lines (CSS `text-wrap: balance`), and the
 * parts are centred or start-aligned as [style] says.
 */
@Composable
fun BalancedText(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
  val measurer = rememberTextMeasurer()
  val align = if (style.textAlign == TextAlign.Start || style.textAlign == TextAlign.Left) Alignment.Start else Alignment.CenterHorizontally
  BoxWithConstraints(modifier) {
    val max = constraints.maxWidth
    Column(Modifier.then(if (constraints.hasBoundedWidth) Modifier.fillMaxWidth() else Modifier), horizontalAlignment = align) {
      for (part in text.split('\n')) {
        val width = remember(part, style, max) {
          if (max == Constraints.Infinity) null else {
            val lines = measurer.measure(part, style, constraints = Constraints(maxWidth = max)).lineCount
            if (lines <= 1) null else {
              var lo = 0
              var hi = max
              while (hi - lo > 1) {
                val mid = (lo + hi) / 2
                if (measurer.measure(part, style, constraints = Constraints(maxWidth = mid)).lineCount > lines) lo = mid else hi = mid
              }
              hi
            }
          }
        }
        val w = width
        Text(
          part, style = style, maxLines = maxLines,
          modifier = if (w == null) Modifier else Modifier.width(with(LocalDensity.current) { ceil(w.toFloat()).toDp() })
        )
      }
    }
  }
}
