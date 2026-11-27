package chat.simplex.common.simplego.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import chat.simplex.common.platform.desktopOnExternalDrag
import chat.simplex.common.simplego.activation.NetworkMode
import chat.simplex.common.simplego.ui.*
import chat.simplex.common.ui.theme.SpaceGrotesk
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.painterResource
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.round

private val C = SgColors
private val S = MRdesktopMain.strings

/** The colours of `activation-desktop-v3.dc.html` that the shared SimpleGo design does not have. */
private val PANEL = Color(0xFF111113)
private val CARD = Color(0xFF1A1A1D)
private val BAR_OFF = Color(0xFF2A2A2E)

/**
 * The panel of `activation-desktop-v3.dc.html`: 960 x 640, centred, never larger. A window smaller
 * than the panel plus [MARGIN] on each side scales the whole panel down uniformly.
 */
object ActivationPanel {
  const val WIDTH = 960f
  const val HEIGHT = 640f
  const val HALF = 480f
  const val MARGIN = 40f
  /** `.panel` of the Briefing Desktop 17b design files (`protection-*-desktop`, `setup-done-desktop`). */
  const val RADIUS = 32f

  /** The scale of the panel in a window of [width] x [height] dp: 1, or less in a small window. */
  fun scale(width: Float, height: Float): Float =
    min(1f, min((width - 2 * MARGIN) / WIDTH, (height - 2 * MARGIN) / HEIGHT)).coerceAtLeast(0.1f)
}

/**
 * The quiet star field over the whole window. The window is cut into tiles of 1280 x 800 around its
 * centre: a column of two mirrored 640 wide halves and a row per 800. Each tile holds `makeStars()`
 * of the design file, 26 mirrored pairs at 0.6 of the shared star field's opacity (0.18 to 0.36),
 * with its own seed; the centre tile is the design frame itself (seed 20261121). The innermost
 * column keeps the file's 620 for the half, so the quiet strip on the middle line runs from top to
 * bottom; the outer columns use the full 640. A star keeps its place relative to the window centre,
 * so a resize only shows or hides tiles at the edges and nothing reshuffles.
 */
object ActivationStars {
  const val TILE_WIDTH = 1280f
  const val TILE_HEIGHT = 800f
  const val HALF = 640f
  const val PAIRS = 26
  const val DESIGN_SEED = 20261121L

  /** The seed of the tile in [column] (0 at the middle line, growing outwards) and [row] (0 in the middle). */
  fun seed(column: Int, row: Int): Long {
    if (column == 0 && row == 0) return DESIGN_SEED
    var h = DESIGN_SEED + column * 73856093L + row * 19349663L
    h = (h xor (h ushr 13)) * 1274126177L
    h = h xor (h ushr 16)
    return Math.floorMod(h, 2147483648L)
  }

  /**
   * The stars of one tile, their left and top in dp from the window centre: the left star of each
   * pair [column] halves to the left of the middle line, its mirror as far to the right.
   */
  fun tile(column: Int, row: Int): List<SgStar> {
    val half = if (column == 0) 620.0 else HALF.toDouble()
    val stars = SgStars.make(seed = seed(column, row), pairs = PAIRS, halfWidth = half, height = TILE_HEIGHT.toDouble(), frameWidth = TILE_WIDTH.toDouble())
    val dy = -TILE_HEIGHT / 2 + row * TILE_HEIGHT
    return stars.mapIndexed { i, it ->
      val dx = -TILE_WIDTH / 2 + (if (i % 2 == 0) -column else column) * HALF
      SgStar(it.left + dx, it.top + dy, it.size, (round(it.opacity * 0.6 * 100) / 100).toFloat())
    }
  }

  /** The columns (0 until the first value) and rows (the range) that cover a window of [width] x [height] dp. */
  fun cover(width: Float, height: Float): Pair<Int, IntRange> {
    val columns = kotlin.math.ceil(width / 2 / HALF).toInt().coerceAtLeast(1)
    val rows = kotlin.math.ceil((height / 2 - TILE_HEIGHT / 2) / TILE_HEIGHT).toInt().coerceAtLeast(0)
    return columns to -rows..rows
  }

  /** Every star of a window of [width] x [height] dp, left and top in dp from the window's top left corner. */
  fun window(width: Float, height: Float, tiles: (Int, Int) -> List<SgStar> = ::tile): List<SgStar> {
    val (columns, rows) = cover(width, height)
    val out = ArrayList<SgStar>()
    for (row in rows) for (column in 0 until columns) {
      for (st in tiles(column, row)) out += SgStar(st.left + width / 2, st.top + height / 2, st.size, st.opacity)
    }
    return out
  }
}

private val LocalLanguage = staticCompositionLocalOf { "de" }

@Composable
private fun t(res: StringResource): String {
  val lang = LocalLanguage.current
  return remember(res, lang) { res.localized(Locale.forLanguageTag(lang)) }
}

private fun body(color: Color = C.textSecondary) = SgType.inter(15, 22, color = color)

/**
 * SimpleGo: the activation at first start as drawn in `activation-desktop-v3.dc.html` (Briefing
 * Desktop 10): the quiet star field, one centred panel of two halves, the left half with the mark,
 * the wordmark, the version and the progress, the right half with the step, which changes by the
 * scene cut inside that half only, the continue plate and the back button. The DE / EN switch stands
 * at the panel's top right on every page (Briefing Desktop 17b, section 2). It draws [flow]'s state
 * and nothing else.
 */
@Composable
fun ActivationFlowView(
  flow: ActivationFlow,
  language: String,
  reducedMotion: Boolean,
  setLanguage: (String) -> Unit,
  chooseFile: () -> Unit,
  takeFile: (File) -> Unit,
) {
  // the code pages cover the whole panel; the right half keeps the choice behind them
  val codePages = flow.step == ActivationStep.CALC_CODE
  val scene = if (codePages) ActivationStep.PROTECTION.scene else flow.step.scene
  val rootFocus = remember { FocusRequester() }
  CompositionLocalProvider(LocalLanguage provides language) {
    val cut = rememberSgSceneCut(scene, reducedMotion)
    val plate = flow.plate()
    BoxWithConstraints(
      Modifier
        .fillMaxSize()
        .background(C.ground)
        .focusRequester(rootFocus)
        .focusable()
        .onPreviewKeyEvent {
          // the code pages take their own keys, Enter included
          if (!codePages && (it.key == Key.Enter || it.key == Key.NumPadEnter) && it.type == KeyEventType.KeyDown && plate.enabled) {
            flow.pressPlate(chooseFile)
            true
          } else false
        }
    ) {
      StarField()
      val scale = ActivationPanel.scale(maxWidth.value, maxHeight.value)
      Box(
        Modifier
          .align(Alignment.Center)
          .requiredSize(ActivationPanel.WIDTH.dp, ActivationPanel.HEIGHT.dp)
          .graphicsLayer {
            scaleX = scale
            scaleY = scale
          }
      ) {
        val shape = RoundedCornerShape(ActivationPanel.RADIUS.dp)
        SgBoxShadow(shape, SgColors.rgba(0, 0, 0, .55f), offsetY = 30.dp, blur = 80.dp)
        Box(Modifier.matchParentSize().clip(shape).background(PANEL)) {
          // the two halves and the code pages change by the scene cut over the whole panel
          val layer = rememberSgSceneCut(codePages, reducedMotion)
          Box(Modifier.matchParentSize().panelLayer(layer, false)) {
            LeftHalf(flow, reducedMotion)
            GoldDivider(reducedMotion)
            Box(Modifier.offset(x = ActivationPanel.HALF.dp).width(ActivationPanel.HALF.dp).fillMaxHeight()) {
              SgScenePanes(cut) { s ->
                if (s == ActivationStep.PROTECTION.scene) {
                  // the page of Briefing Desktop 17b: its own column and button
                  HalfPage { ProtectionChoiceScene(flow) { t(it) } }
                } else {
                  Column(
                    Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp, top = 40.dp, bottom = 148.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)
                  ) {
                    when (s) {
                      0 -> Welcome()
                      1 -> FileScene(flow, chooseFile, takeFile)
                      2 -> CodeScene(flow)
                      3 -> ActivatedScene(flow)
                      4 -> NameScene(flow)
                      7 -> ReadyScene(flow)
                      else -> ApplyFailedScene()
                    }
                  }
                }
              }
              if (!reducedMotion) Beam(cut)
              // the 17b pages carry their button in the page: the plate leaves with the cut
              val plateShown = flow.plateShown()
              val plateAlpha by animateFloatAsState(if (plateShown) 1f else 0f, tween(if (reducedMotion) 150 else 420, easing = SgEasing.Ease))
              if (plateShown || plateAlpha > 0f) {
                ContinuePlate(
                  label = plateText(plate.label),
                  enabled = plate.enabled && plateShown,
                  arrow = plate.arrow,
                  onClick = { if (flow.plateShown()) flow.pressPlate(chooseFile) },
                  modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp).width(352.dp).graphicsLayer { alpha = plateAlpha },
                  labelModifier = Modifier.sgPlateLabel(cut),
                  height = 52.dp,
                  labelSize = 16,
                  glow = false,
                )
              }
              BackButton(flow.backVisible(), t(S.sg_act_back), { flow.back() }, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
            }
          }
          val entry = flow.codeEntry
          if (entry != null && (layer.current || layer.previous == true)) {
            CodePages(entry, { t(it) }, footer = true, reducedMotion = reducedMotion, onBack = flow::codeBack, modifier = Modifier.matchParentSize().panelLayer(layer, true))
          }
          if (!reducedMotion) Beam(layer, fromTick = 2)
          PanelBack(flow.topBackVisible(), t(S.sg_act_back), flow::topBack, Modifier.align(Alignment.TopStart).padding(start = 32.dp, top = 32.dp))
          PanelLanguagePill(language, setLanguage, Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 32.dp))
        }
      }
    }
    LaunchedEffect(flow.step) {
      if (flow.step != ActivationStep.CODE && flow.step != ActivationStep.NAME && flow.step != ActivationStep.CALC_CODE) rootFocus.requestFocus()
    }
  }
}

/** `.stars` over the whole window ([ActivationStars]), each star a plain `#F7E7A6` disc. */
@Composable
private fun StarField() {
  val tiles = remember { HashMap<Pair<Int, Int>, List<SgStar>>() }
  Canvas(Modifier.fillMaxSize()) {
    val k = density
    val stars = ActivationStars.window(size.width / k, size.height / k) { column, row ->
      tiles.getOrPut(column to row) { ActivationStars.tile(column, row) }
    }
    for (st in stars) {
      val c = Offset((st.left + st.size / 2f) * k, (st.top + st.size / 2f) * k)
      drawCircle(C.goldPale, radius = st.size / 2f * k, center = c, alpha = st.opacity)
    }
  }
}

/**
 * The left half as the Briefing Desktop 17b design files draw it: the mark (112), 28, "Welcome to"
 * (Inter 17 / 22, 600), 8, the wordmark (120 x 28 scaled 1.5 about its centre), 16, the version line
 * (12 / 16). That block is centred in the half. The progress (16, the caption, 10, the three bars)
 * hangs below it without taking part in the centring, so the block stands where the files draw it on
 * every page, with or without a counter. It never moves while the steps change.
 */
@Composable
private fun LeftHalf(flow: ActivationFlow, reducedMotion: Boolean) {
  val progress = flow.progress()
  val progressAlpha by animateFloatAsState(if (progress == 0) 0f else 1f, tween(400, easing = SgEasing.Ease))
  Column(
    Modifier.width(ActivationPanel.HALF.dp).fillMaxHeight().padding(horizontal = 64.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center
  ) {
    Mark(reducedMotion)
    Spacer(Modifier.height(28.dp))
    Text(t(S.sg_act_wb), style = SgType.inter(17, 22, FontWeight.SemiBold))
    Spacer(Modifier.height(8.dp))
    Wordmark(Modifier.size(120.dp, 28.dp).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
    Spacer(Modifier.height(16.dp))
    Text(SimpleGoBuild.versionLine(t(S.sg_version)), style = SgType.inter(12, 16, color = C.textSecondary), maxLines = 1)
    Column(
      Modifier.layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        // no height of its own: the block above stays centred
        layout(p.width, 0) { p.place(0, 0) }
      },
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Spacer(Modifier.height(16.dp))
      // the welcome hides the progress but keeps its place, so nothing jumps
      val caption = String.format(t(S.sg_act_st), progress.coerceAtLeast(1))
      Box(Modifier.height(18.dp).graphicsLayer { alpha = progressAlpha }.then(if (progress == 0) Modifier.clearAndSetSemantics {} else Modifier)) {
        Text(caption, style = SgType.inter(13, 18, color = C.textSecondary))
      }
      Spacer(Modifier.height(10.dp))
      Row(Modifier.graphicsLayer { alpha = progressAlpha }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (k in 1..ActivationFlow.STEPS) {
          val color by animateColorAsState(if (k <= progress) C.gold else BAR_OFF, tween(600, easing = SgEasing.Ease))
          Box(Modifier.size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(color))
        }
      }
    }
  }
}

/**
 * The DE / EN switch of the Briefing Desktop 17b design files, at the panel's top right (32 from the
 * right, 36 from the top): `#1A1A1D`, 3 padding, 2 apart, buttons 32 high with 13 on each side, Inter
 * 12 weight 700; the chosen one gold with `#0A0A0B`, the other `#9C9CA3`.
 */
@Composable
internal fun PanelLanguagePill(language: String, setLanguage: (String) -> Unit, modifier: Modifier = Modifier) {
  Row(modifier.clip(RoundedCornerShape(50)).background(CARD).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    for ((code, text) in listOf("de" to "DE", "en" to "EN")) {
      val selected = language == code
      Box(
        Modifier
          .height(32.dp)
          .clip(RoundedCornerShape(50))
          .background(if (selected) C.gold else Color.Transparent)
          .pointerHoverIcon(PointerIcon.Hand)
          .clickable(role = Role.Button) { if (!selected) setLanguage(code) }
          .semantics { this.selected = selected }
          .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(text, style = SgType.inter(12, 15, FontWeight.Bold, if (selected) C.onGold else C.textSecondary))
      }
    }
  }
}

/**
 * The mark, 112 (the 17b design files; 104 before, the sheen scales with it), and once on open its
 * sheen (`.mark .sheen`): a 2.5 `#FFF3C4` stroke of radius 50 that draws around the ring from the top
 * in 1600 ms after 500 ms and fades out at the end. Its dash of 640 is longer than the circle (2 pi
 * 50), so the circle is complete well before 80 %.
 */
@Composable
private fun Mark(reducedMotion: Boolean) {
  val sheen = remember { Animatable(if (reducedMotion) 1f else 0f) }
  LaunchedEffect(Unit) {
    if (reducedMotion) return@LaunchedEffect
    kotlinx.coroutines.delay(500)
    sheen.animateTo(1f, tween(1600, easing = LinearEasing))
  }
  Box(Modifier.size(112.dp)) {
    Image(painterResource(MRdesktopMain.images.simplego_mark), "SimpleGo", Modifier.fillMaxSize())
    if (!reducedMotion) {
      Canvas(Modifier.fillMaxSize()) {
        val p = sheen.value
        if (p <= 0f || p >= 1f) return@Canvas
        // the keyframes 0 % to 80 % (dash offset 640 to 0) and 80 % to 100 % (opacity 1 to 0), each with the animation's curve
        val drawn = if (p < 0.8f) SgEasing.Glide.transform(p / 0.8f) else 1f
        val alpha = if (p < 0.8f) 1f else 1f - SgEasing.Glide.transform((p - 0.8f) / 0.2f)
        val k = size.width / 104f
        val circumference = 2f * PI.toFloat() * 50f
        val sweep = (360f * 640f * drawn / circumference).coerceAtMost(360f)
        if (sweep <= 0f) return@Canvas
        val r = 50f * k
        drawArc(
          C.goldLight, -90f, sweep, false, topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r),
          alpha = alpha, style = Stroke(2.5f * k, cap = StrokeCap.Round)
        )
      }
    }
  }
}

/** The divider: 2 x 496 at the panel's middle line, 72 from its top, drawn once from its centre (1200 ms after 300 ms). */
@Composable
private fun GoldDivider(reducedMotion: Boolean) {
  val drawn = remember { Animatable(if (reducedMotion) 1f else 0f) }
  LaunchedEffect(Unit) {
    if (reducedMotion) return@LaunchedEffect
    kotlinx.coroutines.delay(300)
    drawn.animateTo(1f, tween(1200, easing = SgEasing.Open))
  }
  Box(
    Modifier
      .offset(x = (ActivationPanel.HALF - 1f).dp, y = 72.dp)
      .size(2.dp, 496.dp)
      .graphicsLayer {
        scaleY = drawn.value
        transformOrigin = TransformOrigin.Center
      }
      .background(Brush.verticalGradient(0f to SgColors.rgba(212, 175, 55, 0f), 0.5f to SgColors.rgba(212, 175, 55, .5f), 1f to SgColors.rgba(212, 175, 55, 0f)))
  )
}

/** `bm0` of the design file: the line draws out from the centre, holds and fades. */
private val beamOpacity = listOf(
  SgKey(0f, 0f, SgEasing.BeamStart), SgKey(0.05f, 1f, SgEasing.Glide), SgKey(0.38f, 1f), SgKey(0.46f, 1f, SgEasing.BeamFade),
  SgKey(0.72f, 0f), SgKey(1f, 0f)
)
private val beamScale = listOf(
  SgKey(0f, 0f, SgEasing.BeamStart), SgKey(0.05f, 0.02f, SgEasing.Glide), SgKey(0.38f, 1f), SgKey(0.46f, 1f, SgEasing.BeamFade),
  SgKey(0.72f, 1f), SgKey(1f, 1f)
)

/**
 * `.beam`: 2 high on the box's middle line (the right half: 320 from the top), with the content's
 * [padding] of 64 on each side (352 wide in the right half), no glow, no bright points, no bloom.
 * [fromTick] 2 draws it only for real cuts, not when the first scene opens.
 */
@Composable
internal fun BoxScope.Beam(cut: SgSceneCut<*>, padding: Dp = 64.dp, fromTick: Int = 1) {
  Box(
    Modifier
      .align(Alignment.CenterStart)
      .padding(horizontal = padding)
      .fillMaxWidth()
      .height(2.dp)
      .graphicsLayer {
        if (cut.tick < fromTick) {
          alpha = 0f
          return@graphicsLayer
        }
        val p = (cut.elapsed / SgSceneCut.EFFECT_MS).coerceIn(0f, 1f)
        alpha = sgKeyframes(p, beamOpacity)
        scaleX = sgKeyframes(p, beamScale)
        transformOrigin = TransformOrigin.Center
      }
      .background(
        Brush.horizontalGradient(
          0f to SgColors.rgba(212, 175, 55, 0f), 0.18f to C.gold, 0.5f to C.goldLight, 0.82f to C.gold, 1f to SgColors.rgba(212, 175, 55, 0f)
        )
      )
  )
}

/** "Zurück": Inter 14 weight 500 `#B4B4BA`, 36 high, 100 wide; it fades in 200 ms. */
@Composable
private fun BackButton(visible: Boolean, label: String, onClick: () -> Unit, modifier: Modifier) {
  val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(200, easing = SgEasing.Ease))
  Box(
    modifier
      .size(100.dp, 36.dp)
      .graphicsLayer { this.alpha = alpha }
      .clip(RoundedCornerShape(18.dp))
      .then(
        if (visible) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button, onClick = onClick)
        else Modifier.clearAndSetSemantics {}
      ),
    contentAlignment = Alignment.Center
  ) {
    Text(label, style = SgType.inter(14, 18, FontWeight.Medium, C.textMuted), maxLines = 1, softWrap = false)
  }
}

@Composable
private fun plateText(label: PlateLabel): String = t(
  when (label) {
    PlateLabel.LETS_START -> S.sg_act_p0
    PlateLabel.CHOOSE_FILE -> S.sg_act_p1
    PlateLabel.CHECKING -> S.sg_act_pc
    PlateLabel.CHOOSE_OTHER_FILE -> S.sg_act_px
    PlateLabel.ACTIVATE -> S.sg_act_p2
    PlateLabel.ONE_MOMENT -> S.sg_act_pw
    PlateLabel.CONTINUE -> S.sg_act_p3
    PlateLabel.START_SIMPLEGO -> S.sg_act_p4
    PlateLabel.GO_TO_CHATS -> S.sg_act_p5
    PlateLabel.TRY_AGAIN -> S.sg_act_try_again
  }
)

@Composable
private fun Title(text: String, index: Int) {
  BalancedText(text, SgType.title(24, 30), Modifier.fillMaxWidth().sgItem(index).semantics { heading() })
}

@Composable
private fun Body(text: String, index: Int, color: Color = C.textSecondary) {
  BalancedText(text, body(color), Modifier.fillMaxWidth().sgItem(index))
}

/** `.lr` of the design file: the gold ring on its radial ground, without glow. */
@Composable
private fun Ring(size: Dp, modifier: Modifier = Modifier, warn: Boolean = false, ringWidth: Dp = 2.dp, content: @Composable BoxScope.() -> Unit = {}) {
  LeuchtRing(size, modifier, warn = warn, ringWidth = ringWidth, glowBlur = 0.dp, glowColor = Color.Transparent, content = content)
}

/** The icon in a ring: stroke `#D4AF37` (`#FB923C` for a warning), without glow. */
@Composable
private fun RingIcon(icon: SgIcon, size: Dp, strokeWidth: Float, warn: Boolean = false) {
  SgIconView(icon, size, if (warn) C.warning else C.gold, strokeWidth)
}

/** The icons of the welcome's card, copied from the design file. */
private object WelcomeIcons {
  val file = SgIcon("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5")
  val keypad = SgIcon(
    "M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
    "M8 7h8M8.5 12h.01M12 12h.01M15.5 12h.01M8.5 16h.01M12 16h.01M15.5 16h.01"
  )
  val person = SgIcon("M8 8a4 4 0 1 0 8 0a4 4 0 1 0-8 0z", "M4 21a8 8 0 0 1 16 0")
}

/** A card row: a 36 ring with its 17 icon, 12 apart from the text. */
@Composable
private fun IconRow(icon: SgIcon, row: Int, vertical: Dp, iconStroke: Float = 1.8f, content: @Composable RowScope.() -> Unit) {
  Row(
    Modifier.fillMaxWidth().sgRow(row).padding(horizontal = 14.dp, vertical = vertical),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Ring(36.dp) { RingIcon(icon, 17.dp, iconStroke) }
    content()
  }
}

/** Scene 0: what the setup needs, the title, the text and a card with the three things every user does. */
@Composable
private fun Welcome() {
  Title(t(S.sg_act_w0), 0)
  Body(t(S.sg_act_w2), 1)
  SgCard(Modifier.fillMaxWidth().sgItem(2), background = CARD) {
    val rows = listOf(
      WelcomeIcons.file to t(S.sg_act_wa), WelcomeIcons.keypad to t(S.sg_act_wc), WelcomeIcons.person to t(S.sg_act_wn),
    )
    rows.forEachIndexed { i, (icon, text) ->
      if (i > 0) Box(Modifier.sgRow(2 * i - 1).padding(start = 62.dp).fillMaxWidth().height(2.dp).background(C.divider))
      IconRow(icon, 2 * i, 10.dp) {
        Text(text, style = SgType.inter(15, 20, align = TextAlign.Start))
      }
    }
  }
}

/**
 * The wordmark, 171.2 x 40, drawn from the path data of `simplego_wordmark.svg` (the byte copy of
 * `media/simplego-wordmark.svg`): its view box `25 -780 4249 993`, `scale(1 -1)` and each glyph's
 * translate, in its two fills.
 */
@Composable
internal fun Wordmark(modifier: Modifier) {
  val glyphs = remember { SimpleGoWordmark.glyphs() }
  Canvas(modifier.semantics { contentDescription = "SimpleGo"; role = Role.Image }) {
    val sx = size.width / 4249f
    val sy = size.height / 993f
    for (g in glyphs) {
      val m = Matrix().apply {
        // view box to the canvas, then scale(1 -1), then the glyph's translate
        translate(-25f * sx, 780f * sy)
        scale(sx, -sy)
        translate(g.dx, 0f)
      }
      val path = Path().apply { addPath(g.path); transform(m) }
      drawPath(path, g.fill)
    }
  }
}

/** A 64 step ring (2.5 ring) with its 28 icon (stroke 1.8) and, while [drawing], the ring that draws itself once. */
@Composable
private fun StepRing(icon: SgIcon, index: Int, drawing: Boolean = false, warn: Boolean = false) {
  Box(Modifier.size(64.dp).sgItem(index), contentAlignment = Alignment.Center) {
    Ring(64.dp, warn = warn, ringWidth = 2.5.dp) { RingIcon(icon, 28.dp, 1.8f, warn) }
    if (drawing) SgDrawnRing(Modifier.requiredSize(92.dp))
  }
}

@Composable
private fun FileScene(flow: ActivationFlow, chooseFile: () -> Unit, takeFile: (File) -> Unit) {
  StepRing(SgIcons.file, 0, drawing = flow.step == ActivationStep.CHECKING)
  Title(t(S.sg_act_f1), 1)
  Body(t(if (flow.step == ActivationStep.CHECKING) S.sg_act_fc else S.sg_act_f2), 2)
  if (flow.step == ActivationStep.REFUSED) {
    WarningCard(SgIcons.warning, t(S.sg_act_x1), t(S.sg_act_x2), flow.shakes, Modifier.sgItem(3))
  } else {
    DropArea(flow, chooseFile, takeFile, Modifier.sgItem(3))
  }
}

/** The drop area: `#1A1A1D`, radius 18, a 2 dashed `#3A321C` frame, its title and "Ending .sxact". */
@Composable
private fun DropArea(flow: ActivationFlow, chooseFile: () -> Unit, takeFile: (File) -> Unit, modifier: Modifier) {
  val enabled = flow.canChooseFile()
  val title = t(if (flow.dropAreaPreinstalled()) S.sg_act_fp else S.sg_act_f3)
  Column(
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .background(CARD)
      .drawBehind {
        // border: 2px dashed; the dashes three times the border width, as the browser draws them
        val w = 2.dp.toPx()
        drawRoundRect(
          C.fieldBorder, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(18.dp.toPx() - w / 2),
          style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * w, 3 * w)))
        )
      }
      .pointerHoverIcon(PointerIcon.Hand)
      .clickable(enabled = enabled, role = Role.Button, onClick = chooseFile)
      .semantics { contentDescription = title }
      .desktopOnExternalDrag(enabled = enabled, onFiles = { files -> files.firstOrNull()?.let(takeFile) }, onImage = {}, onText = {})
      .padding(horizontal = 14.dp, vertical = 22.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Text(title, style = SgType.inter(16, 21, FontWeight.SemiBold))
    Text(t(S.sg_act_f4), style = SgType.inter(13, 18, color = C.textSecondary))
  }
}

/** The warning card: 2 `#FB923C` frame, a 42 warning ring and two lines; it shakes once. */
@Composable
private fun WarningCard(icon: SgIcon, title: String, text: String, shakes: Int, modifier: Modifier) {
  SgCard(modifier.fillMaxWidth().sgShake(shakes, onAppear = true).semantics { liveRegion = LiveRegionMode.Assertive }, frame = C.warning, background = CARD) {
    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      Ring(42.dp, warn = true) { RingIcon(icon, 20.dp, 1.8f, warn = true) }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BalancedText(title, SgType.inter(16, 21, FontWeight.SemiBold, align = TextAlign.Start), Modifier.fillMaxWidth())
        BalancedText(text, SgType.inter(13, 18, color = C.textSecondary, align = TextAlign.Start), Modifier.fillMaxWidth())
      }
    }
  }
}

@Composable
private fun CodeScene(flow: ActivationFlow) {
  val focus = remember { FocusRequester() }
  StepRing(SgIcons.calculator, 0, drawing = flow.ringDrawing())
  Title(t(S.sg_act_k1), 1)
  Body(t(S.sg_act_k2), 2)
  SgCard(Modifier.fillMaxWidth().sgItem(3), background = CARD) {
    IconRow(SgIcons.check, 0, 9.dp, iconStroke = 2.2f) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(if (flow.fileCardPreinstalled()) t(S.sg_act_fp) else flow.file?.name ?: "", style = SgType.inter(15, 20, FontWeight.SemiBold, align = TextAlign.Start), maxLines = 1)
        Text(t(S.sg_act_k3), style = SgType.inter(13, 18, color = C.textSecondary, align = TextAlign.Start))
      }
    }
  }
  if (flow.otherDevice) {
    WarningCard(SgIcons.phone, t(S.sg_act_o1), t(S.sg_act_o2), flow.shakes, Modifier.sgItem(4))
  } else {
    val state = flow.codeFieldState()
    PillField(
      value = flow.code,
      onChange = flow::onCodeChange,
      height = 56.dp,
      textStyle = TextStyle(
        fontFamily = SpaceGrotesk, fontSize = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp,
        textAlign = TextAlign.Center, fontFeatureSettings = "tnum", color = C.text
      ),
      placeholder = "482917 × 305186",
      borderColor = when (state) {
        CodeFieldState.WRONG -> C.warning
        CodeFieldState.COMPLETE -> C.gold
        CodeFieldState.EMPTY -> C.fieldBorder
      },
      label = t(S.sg_act_k4),
      focus = focus,
      modifier = Modifier.sgItem(4).sgShake(flow.shakes, onAppear = false),
      background = CARD,
    )
    val wrong = state == CodeFieldState.WRONG
    BalancedText(
      t(if (wrong) S.sg_act_kw else S.sg_act_kh), SgType.inter(13, 18, color = if (wrong) C.warning else C.textSecondary),
      Modifier.fillMaxWidth().sgItem(5).semantics { if (wrong) liveRegion = LiveRegionMode.Assertive }
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
  }
}

@Composable
private fun ActivatedScene(flow: ActivationFlow) {
  val row = flow.activatedRow()
  val summary = flow.summary
  StepRing(SgIcons.tor, 0)
  Title(t(S.sg_act_v1), 1)
  Body(t(S.sg_act_v2), 2)
  SgCard(Modifier.fillMaxWidth().sgItem(3), background = CARD) {
    ActivationRoute(viaTor = row?.mode != NetworkMode.DIRECT, Modifier.sgRow(0))
    val rows = listOf(
      Triple(t(S.sg_act_rNet), t(modeText(row?.mode)), row?.locked == true),
      Triple(t(S.sg_act_rSrv), String.format(t(S.sg_act_srv), summary?.serverCount ?: 0), false),
      Triple(t(S.sg_act_rSup), t(S.sg_act_sup), false),
    )
    rows.forEachIndexed { i, (label, value, locked) ->
      Box(Modifier.sgRow(1 + 2 * i).padding(horizontal = 14.dp)) { SgDivider() }
      Row(Modifier.fillMaxWidth().sgRow(2 + 2 * i).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = SgType.inter(15, 20, color = C.textSecondary, align = TextAlign.Start), modifier = Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(value, style = SgType.inter(15, 20, FontWeight.SemiBold, align = TextAlign.End))
          if (locked) {
            val lock = t(S.sg_act_lock)
            Box(Modifier.semantics { contentDescription = lock; role = Role.Image }) { SgIconView(SgIcons.lock, 16.dp, C.gold, 1.8f) }
          }
        }
      }
    }
  }
}

private fun modeText(mode: NetworkMode?): StringResource = when (mode) {
  NetworkMode.TOR_OPTIONAL -> S.sg_act_mOpt
  NetworkMode.DIRECT -> S.sg_act_mDir
  else -> S.sg_act_mReq
}

/**
 * Step 3's route: 96 high, 36 inside the card on each side, so "This laptop" and "Your server" stay
 * inside it; the 42 stations on a 2 `#3A321C` line between their centres, which draws out once from
 * its centre (1200 ms, from 1400 ms after the cut). No glow on the line or the Tor points.
 */
@Composable
private fun ActivationRoute(viaTor: Boolean, modifier: Modifier) {
  val time = sgSceneTime()
  val reduced = sgReducedMotion()
  Box(modifier.fillMaxWidth().padding(horizontal = 36.dp).height(96.dp)) {
    Box(
      Modifier.fillMaxWidth().padding(horizontal = 21.dp).offset(y = 35.dp).height(2.dp).background(C.fieldBorder)
    ) {
      Box(
        Modifier
          .matchParentSize()
          .graphicsLayer {
            scaleX = if (reduced) 1f else sgTransition(time(), 1400f, 1200f, SgEasing.Open, 0f, 1f)
            transformOrigin = TransformOrigin.Center
          }
          .background(Brush.horizontalGradient(0f to C.gold, 0.5f to C.goldLight, 1f to C.gold))
      )
    }
    Row(Modifier.fillMaxWidth().offset(y = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
      val stations = if (viaTor) listOf(0, 1, 2, 3, 4) else listOf(0, 4)
      for (i in stations) {
        Column(Modifier.width(42.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (i == 0 || i == 4) {
            Ring(42.dp) { RingIcon(if (i == 0) SgIcons.laptop else SgIcons.server, 20.dp, 1.8f) }
          } else {
            Canvas(Modifier.padding(vertical = 13.dp).size(16.dp)) {
              drawCircle(
                Brush.radialGradient(listOf(C.goldPale, C.goldShade), center = Offset(size.width * 0.35f, size.height * 0.35f), radius = size.width * 0.65f * kotlin.math.sqrt(2f)),
                radius = size.width / 2f
              )
            }
          }
          val label = when (i) {
            0 -> t(S.sg_act_nl)
            4 -> t(S.sg_act_ns)
            2 -> "Tor"
            else -> ""
          }
          Text(label, style = SgType.inter(12, 16, color = C.textSecondary), maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true))
        }
      }
    }
  }
}

@Composable
private fun ColumnScope.NameScene(flow: ActivationFlow) {
  val focus = remember { FocusRequester() }
  InitialDisc(flow.initial(), Modifier.align(Alignment.CenterHorizontally).sgItem(0))
  Title(t(S.sg_act_n1), 1)
  Body(t(S.sg_act_n2), 2)
  PillField(
    value = flow.name,
    onChange = flow::onNameChange,
    height = 56.dp,
    textStyle = SgType.inter(18, 22),
    placeholder = t(S.sg_act_n3),
    borderColor = if (flow.name.isNotBlank()) C.gold else C.fieldBorder,
    label = t(S.sg_act_n3),
    focus = focus,
    modifier = Modifier.sgItem(3),
    background = CARD,
  )
  LaunchedEffect(Unit) { focus.requestFocus() }
}

/** Step 4's initial: 80, 2.5 gold ring on the radial ground, the letter in Space Grotesk 34, no glow. */
@Composable
private fun InitialDisc(initial: String, modifier: Modifier) {
  Ring(80.dp, modifier, ringWidth = 2.5.dp) {
    Text(
      initial,
      style = TextStyle(fontFamily = SpaceGrotesk, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = C.goldPale, textAlign = TextAlign.Center)
    )
  }
}

/**
 * A layer that the cut [layer] switches (the panel's two halves or the code pages; the settings' code
 * pages and "New code set"), drawn as SgScenePanes draws a pane (the clip to and from the middle line,
 * the scale from 0.985), but kept composed, so the halves keep their state behind the code pages. The
 * scene that stands at the start is not animated: the panel opens as before, only the right half by
 * its own cut.
 */
internal fun <K> Modifier.panelLayer(layer: SgSceneCut<K>, key: K): Modifier = graphicsLayer {
  val current = layer.current == key
  val leaving = layer.previous == key
  if (!current && !leaving) {
    alpha = 0f
    return@graphicsLayer
  }
  if (layer.tick <= 1) return@graphicsLayer
  val t = layer.elapsed
  if (layer.reducedMotion) {
    alpha = if (leaving) sgTransition(t, 0f, SgSceneCut.REDUCED_MS, SgEasing.Ease, 1f, 0f) else sgTransition(t, 0f, SgSceneCut.REDUCED_MS, SgEasing.Ease, 0f, 1f)
    return@graphicsLayer
  }
  val closed = if (leaving) sgTransition(t, 0f, SgSceneCut.LEAVE_MS, SgEasing.Close, 0f, 1f) else sgTransition(t, SgSceneCut.OPEN_DELAY_MS, 900f, SgEasing.Open, 1f, 0f)
  val s = if (leaving) sgTransition(t, 0f, SgSceneCut.LEAVE_MS, SgEasing.Close, 1f, 0.985f) else sgTransition(t, SgSceneCut.OPEN_DELAY_MS, 1200f, SgEasing.Open, 0.985f, 1f)
  clip = true
  shape = MiddleInset(closed)
  scaleX = s
  scaleY = s
  transformOrigin = TransformOrigin.Center
}

/** clip-path: inset(c 0 c 0) with c from 0 (open) to half the height (the line). */
private class MiddleInset(private val closed: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val inset = size.height / 2f * closed
    return Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, inset.coerceAtMost(size.height / 2f), size.width, (size.height - inset).coerceAtLeast(size.height / 2f)))
  }
}

@Composable
private fun ReadyScene(flow: ActivationFlow) {
  Title(String.format("%s, %s", t(S.sg_act_d1), flow.readyName), 0)
  Body(t(S.sg_act_d2), 1)
  SgCard(Modifier.fillMaxWidth().sgItem(2), background = CARD) {
    val rows = listOfNotNull(
      SgIcons.server to t(S.sg_act_g1),
      SgIcons.tor to t(if (flow.readyViaTor()) S.sg_act_gTor else S.sg_act_gDir),
      SgIcons.chat to t(S.sg_act_g3),
      if (flow.codeSet) WelcomeIcons.keypad to t(S.sg_act_g4) else null,
    )
    rows.forEachIndexed { i, (icon, text) ->
      if (i > 0) Box(Modifier.sgRow(2 * i - 1).padding(start = 62.dp)) { SgDivider() }
      IconRow(icon, 2 * i, 9.dp) {
        Text(text, style = SgType.inter(14, 19, align = TextAlign.Start))
      }
    }
  }
}

/** The failed apply: built like step 1's refused state, without a card. */
@Composable
private fun ApplyFailedScene() {
  StepRing(SgIcons.warning, 0, warn = true)
  Title(t(S.sg_act_apply_failed_title), 1)
  Body(t(S.sg_act_apply_failed_body), 2)
}
