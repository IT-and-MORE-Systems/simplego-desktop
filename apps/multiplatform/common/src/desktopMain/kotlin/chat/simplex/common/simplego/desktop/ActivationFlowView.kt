package chat.simplex.common.simplego.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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

private val C = SgColors
private val S = MRdesktopMain.strings

/** The design frame of `activation-desktop-v2.dc.html`: 1280 x 800, the core light 400 px. */
private val FRAME = SgFrame(1280f, 800f, 400f)

/** `AU` of the design file: the light of each scene. The failed apply (scene 6) is built like step 1. */
private val LIGHTS = listOf(
  SgLight(0f, 150f, 520f, 0.9f, 210f, 1f), SgLight(190f, 190f, 420f, 0.8f, 250f, 0.5f), SgLight(150f, 170f, 440f, 0.8f, 200f, 0.7f),
  SgLight(210f, 230f, 400f, 0.75f, 290f, 0.5f), SgLight(110f, 160f, 440f, 0.85f, 200f, 0.8f), SgLight(230f, 180f, 420f, 0.85f, 220f, 0.6f)
)
private val STARS = SgStars.make()

private fun stageScene(scene: Int) = if (scene == 6) 1 else scene

private val LocalLanguage = staticCompositionLocalOf { "de" }

@Composable
private fun t(res: StringResource): String {
  val lang = LocalLanguage.current
  return remember(res, lang) { res.localized(Locale.forLanguageTag(lang)) }
}

private fun body(color: Color = C.textSecondary) = SgType.inter(15, 22, color = color)

/**
 * SimpleGo: the activation at first start as drawn in `activation-desktop-v2.dc.html` (Briefing
 * Desktop 09, section 4): the stage, the scene cut between the steps, the header with the language
 * pill and the back chevron, and the continue plate. It draws [flow]'s state and nothing else.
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
  val scene = flow.step.scene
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
          if ((it.key == Key.Enter || it.key == Key.NumPadEnter) && it.type == KeyEventType.KeyDown && plate.enabled) {
            flow.pressPlate(chooseFile)
            true
          } else false
        }
    ) {
      val columnLeft = (maxWidth - COLUMN) / 2
      SimpleGoStage(FRAME, LIGHTS[stageScene(cut.current)], -16f * stageScene(cut.current), STARS, cut)
      SgScenePanes(cut) { s ->
        Box(Modifier.fillMaxSize().padding(top = 112.dp, bottom = 168.dp), contentAlignment = Alignment.Center) {
          Column(Modifier.width(COLUMN), horizontalAlignment = Alignment.CenterHorizontally) {
            when (s) {
              0 -> Welcome()
              1 -> FileScene(flow, chooseFile, takeFile)
              2 -> CodeScene(flow)
              3 -> ActivatedScene(flow)
              4 -> NameScene(flow)
              5 -> ReadyScene(flow)
              else -> ApplyFailedScene()
            }
          }
        }
      }
      // the header: back chevron on the content column's left edge, the language pill centred
      Box(Modifier.fillMaxWidth().height(96.dp).padding(top = 48.dp)) {
        BackChevron(
          flow.backVisible(), t(S.sg_act_back), { flow.back() },
          Modifier.offset(x = columnLeft - 12.dp)
        )
        LanguagePill(language, setLanguage, Modifier.align(Alignment.Center))
      }
      ContinuePlate(
        label = plateText(plate.label),
        enabled = plate.enabled,
        arrow = plate.arrow,
        onClick = { flow.pressPlate(chooseFile) },
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).width(COLUMN),
        labelModifier = Modifier.sgPlateLabel(cut),
      )
    }
    LaunchedEffect(flow.step) {
      if (flow.step != ActivationStep.CODE && flow.step != ActivationStep.NAME) rootFocus.requestFocus()
    }
  }
}

private val COLUMN = 440.dp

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
  BalancedText(text, SgType.title(), Modifier.fillMaxWidth().sgItem(index).semantics { heading() })
}

@Composable
private fun Body(text: String, index: Int, color: Color = C.textSecondary) {
  BalancedText(text, body(color), Modifier.fillMaxWidth().sgItem(index))
}

/** Scene 0: the mark with its glow, "Welcome to", the wordmark and the text; 14 px between the elements. */
@Composable
private fun ColumnScope.Welcome() {
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Box(Modifier.size(168.dp).sgItem(0), contentAlignment = Alignment.Center) {
      // inset -36 px: radial-gradient(circle, ...) over 240 px, sized to its farthest corner
      Canvas(Modifier.requiredSize(240.dp)) {
        val r = size.width / 2f
        drawCircle(
          Brush.radialGradient(
            0f to SgColors.rgba(212, 175, 55, .28f), 0.45f to SgColors.rgba(212, 175, 55, .08f), 0.7f to SgColors.rgba(212, 175, 55, 0f),
            center = center, radius = r * kotlin.math.sqrt(2f)
          ),
          radius = r
        )
      }
      Image(painterResource(MRdesktopMain.images.simplego_mark), "SimpleGo", Modifier.size(168.dp))
    }
    Spacer(Modifier.height(24.dp).sgItem(1))
    Title(t(S.sg_act_wb), 2)
    Wordmark(Modifier.size(205.4.dp, 48.dp).sgItem(3))
    Spacer(Modifier.height(10.dp).sgItem(4))
    Body(t(S.sg_act_w2), 5)
  }
}

/**
 * The wordmark, 205.4 x 48, drawn from the path data of `simplego_wordmark.svg` (the byte copy of
 * `media/simplego-wordmark.svg`): its view box `25 -780 4249 993`, `scale(1 -1)` and each glyph's
 * translate, in its two fills.
 */
@Composable
private fun Wordmark(modifier: Modifier) {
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

/** A 72 px Leuchtring with its icon (32 px, stroke 1.8) and, while [drawing], the ring that draws itself once. */
@Composable
private fun BigRing(icon: SgIcon, index: Int, drawing: Boolean = false, warn: Boolean = false) {
  Box(Modifier.size(72.dp).sgItem(index), contentAlignment = Alignment.Center) {
    LeuchtRing(72.dp, warn = warn, ringWidth = 2.5.dp) { LeuchtIcon(icon, 32.dp, 1.8f, warn) }
    if (drawing) SgDrawnRing(Modifier.requiredSize(92.dp))
  }
}

@Composable
private fun ColumnScope.FileScene(flow: ActivationFlow, chooseFile: () -> Unit, takeFile: (File) -> Unit) {
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    BigRing(SgIcons.file, 0, drawing = flow.step == ActivationStep.CHECKING)
    Title(t(S.sg_act_f1), 1)
    Body(t(if (flow.step == ActivationStep.CHECKING) S.sg_act_fc else S.sg_act_f2), 2)
    if (flow.step == ActivationStep.REFUSED) {
      WarningCard(SgIcons.warning, t(S.sg_act_x1), t(S.sg_act_x2), flow.shakes, Modifier.sgItem(3))
    } else {
      DropArea(flow, chooseFile, takeFile, Modifier.sgItem(3))
    }
  }
}

/** The drop area: `#161618`, radius 18, a 2 px dashed `#3A321C` frame, its title and "Ending .sxact". */
@Composable
private fun DropArea(flow: ActivationFlow, chooseFile: () -> Unit, takeFile: (File) -> Unit, modifier: Modifier) {
  val enabled = flow.canChooseFile()
  val title = t(if (flow.dropAreaPreinstalled()) S.sg_act_fp else S.sg_act_f3)
  Column(
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .background(C.surface)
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

/** The warning card: 2 px `#FB923C` frame, a 42 px warning Leuchtring and two lines; it shakes once. */
@Composable
private fun WarningCard(icon: SgIcon, title: String, text: String, shakes: Int, modifier: Modifier) {
  SgCard(modifier.fillMaxWidth().sgShake(shakes, onAppear = true).semantics { liveRegion = LiveRegionMode.Assertive }, frame = C.warning) {
    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      LeuchtRing(42.dp, warn = true) { LeuchtIcon(icon, 20.dp, 1.8f, warn = true) }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BalancedText(title, SgType.inter(16, 21, FontWeight.SemiBold, align = TextAlign.Start), Modifier.fillMaxWidth())
        BalancedText(text, SgType.inter(13, 18, color = C.textSecondary, align = TextAlign.Start), Modifier.fillMaxWidth())
      }
    }
  }
}

@Composable
private fun ColumnScope.CodeScene(flow: ActivationFlow) {
  val focus = remember { FocusRequester() }
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    BigRing(SgIcons.calculator, 0, drawing = flow.ringDrawing())
    Title(t(S.sg_act_k1), 1)
    Body(t(S.sg_act_k2), 2)
    SgCard(Modifier.fillMaxWidth().sgItem(3)) {
      Row(Modifier.fillMaxWidth().sgRow(0).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LeuchtRing(36.dp) { LeuchtIcon(SgIcons.check, 17.dp, 2.2f) }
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
        height = 64.dp,
        textStyle = TextStyle(
          fontFamily = SpaceGrotesk, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp,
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
      )
      val wrong = state == CodeFieldState.WRONG
      BalancedText(
        t(if (wrong) S.sg_act_kw else S.sg_act_kh), SgType.inter(13, 18, color = if (wrong) C.warning else C.textSecondary),
        Modifier.fillMaxWidth().sgItem(5).semantics { if (wrong) liveRegion = LiveRegionMode.Assertive }
      )
      LaunchedEffect(Unit) { focus.requestFocus() }
    }
  }
}

@Composable
private fun ColumnScope.ActivatedScene(flow: ActivationFlow) {
  val row = flow.activatedRow()
  val summary = flow.summary
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    BigRing(SgIcons.tor, 0)
    Title(t(S.sg_act_v1), 1)
    Body(t(S.sg_act_v2), 2)
    SgCard(Modifier.fillMaxWidth().sgItem(3)) {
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
}

private fun modeText(mode: NetworkMode?): StringResource = when (mode) {
  NetworkMode.TOR_OPTIONAL -> S.sg_act_mOpt
  NetworkMode.DIRECT -> S.sg_act_mDir
  else -> S.sg_act_mReq
}

/**
 * Step 3's route: 96 px high, 22 px inside the card; the stations 42 px wide on a 2 px `#3A321C` line
 * between their centres, which draws out once from its centre (1200 ms, from 1400 ms after the cut).
 */
@Composable
private fun ActivationRoute(viaTor: Boolean, modifier: Modifier) {
  val time = sgSceneTime()
  val reduced = sgReducedMotion()
  Box(modifier.fillMaxWidth().padding(horizontal = 22.dp).height(96.dp)) {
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
      ) {
        SgBoxShadow(RectangleShape, SgColors.rgba(212, 175, 55, .55f), blur = 10.dp)
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to C.gold, 0.5f to C.goldLight, 1f to C.gold)))
      }
    }
    Row(Modifier.fillMaxWidth().offset(y = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
      val stations = if (viaTor) listOf(0, 1, 2, 3, 4) else listOf(0, 4)
      for (i in stations) {
        Column(Modifier.width(42.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (i == 0 || i == 4) {
            LeuchtRing(42.dp) { LeuchtIcon(if (i == 0) SgIcons.laptop else SgIcons.server, 20.dp, 1.8f) }
          } else {
            Canvas(Modifier.padding(vertical = 13.dp).size(16.dp)) {
              with(SgDiscGlow) { drawDiscGlow(center, size.width / 2f, 10.dp.toPx(), 0f, SgColors.rgba(212, 175, 55, .6f)) }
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
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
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
    )
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

/** Step 4's initial: 96 px, 2.5 px gold ring, the radial ground, glow 0 0 26px rgba(212,175,55,.3). */
@Composable
private fun InitialDisc(initial: String, modifier: Modifier) {
  LeuchtRing(96.dp, modifier, ringWidth = 2.5.dp, glowBlur = 26.dp, glowColor = SgColors.rgba(212, 175, 55, .3f)) {
    Text(
      initial,
      style = TextStyle(
        fontFamily = SpaceGrotesk, fontSize = 40.sp, fontWeight = FontWeight.SemiBold, color = C.goldPale, textAlign = TextAlign.Center,
        // text-shadow 0 0 12px: the paragraph's shadow takes the standard deviation, half the blur
        shadow = Shadow(SgColors.rgba(212, 175, 55, .7f), Offset.Zero, 6f * androidx.compose.ui.platform.LocalDensity.current.density)
      )
    )
  }
}

@Composable
private fun ColumnScope.ReadyScene(flow: ActivationFlow) {
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    Title(String.format("%s, %s", t(S.sg_act_d1), flow.readyName), 0)
    Body(t(S.sg_act_d2), 1)
    SgCard(Modifier.fillMaxWidth().sgItem(2)) {
      val rows = listOf(
        SgIcons.server to t(S.sg_act_g1),
        SgIcons.tor to t(if (flow.readyViaTor()) S.sg_act_gTor else S.sg_act_gDir),
        SgIcons.chat to t(S.sg_act_g3),
      )
      rows.forEachIndexed { i, (icon, text) ->
        if (i > 0) Box(Modifier.sgRow(2 * i - 1).padding(start = 62.dp)) { SgDivider() }
        Row(Modifier.fillMaxWidth().sgRow(2 * i).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          LeuchtRing(36.dp) { LeuchtIcon(icon, 17.dp, 1.8f) }
          Text(text, style = SgType.inter(14, 19, align = TextAlign.Start))
        }
      }
    }
  }
}

/** The failed apply (section 4.8): built like step 1's refused state, without a card. */
@Composable
private fun ColumnScope.ApplyFailedScene() {
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    BigRing(SgIcons.warning, 0, warn = true)
    Title(t(S.sg_act_apply_failed_title), 1)
    Body(t(S.sg_act_apply_failed_body), 2)
  }
}
