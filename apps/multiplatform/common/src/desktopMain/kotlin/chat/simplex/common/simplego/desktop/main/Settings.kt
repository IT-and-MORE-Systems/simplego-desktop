package chat.simplex.common.simplego.desktop.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.platform.chatModel
import chat.simplex.common.platform.rememberFileChooserLauncher
import chat.simplex.common.simplego.desktop.Wordmark
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.ProfileImage
import chat.simplex.common.views.chatlist.sentinelInitials
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.launch

/** The colours of settings-desktop-v2.dc.html that the palette does not name. */
internal object SettingsColors {
  val Card = Color(0xFF111113)
  val Field = Color(0xFF1A1A1D)
  val Frame = Color(0xFF3A3118)
  val TrackOff = Color(0xFF2A2A2E)
  val Option = Color(0xFFC9C9CE)
  val BackHover = Color(0xFF1C1C1F)
  val DangerBg = Color(0xFF2A1A12)
  val RouteMid = Color(0xFF8C7425)
  val Heart = Color(0xFFF2545B)
  val HopRing = Color(0xFF171512)
}

/** The icons of the categories, the lock and the back chevron, with the file's path data. */
internal object SettingsIcons {
  val Profile = SentinelIcon(1.8f, listOf("M15.5 8.5a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0z", "M5 19.5a7 7 0 0 1 14 0"))
  val Chats = SentinelIcon(1.8f, listOf("M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-7l-4 3.5V17H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M8 10h8M8 13.5h5"))
  val Connection = SentinelIcon(1.8f, listOf("M14 12a2 2 0 1 1-4 0 2 2 0 0 1 4 0z", "M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5.6 5.6a9 9 0 0 0 0 12.8M18.4 5.6a9 9 0 0 1 0 12.8"))
  val Privacy = SentinelIcon(1.8f, listOf("M12 3.5l7 3v5c0 4.5-3 7.8-7 9-4-1.2-7-4.5-7-9v-5z", "M9.5 12l2 2 3.5-4"))
  val Appearance = SentinelIcon(1.8f, listOf("M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"))
  val Data = SentinelIcon(1.8f, listOf("M12 3.5l7 3v5c0 4.5-3 7.8-7 9-4-1.2-7-4.5-7-9v-5z", "M12 8.5v6M9.2 11.8L12 14.6l2.8-2.8"))
  val About = SentinelIcon(1.8f, listOf("M20.5 12a8.5 8.5 0 1 1-17 0 8.5 8.5 0 0 1 17 0z", "M12 11v5M12 8h.01"))
  // the file's arc flags written out (Compose's parser misreads "0 0119")
  val Calculator = SentinelIcon(1.8f, listOf(
    "M7.5 3.5h9A2.5 2.5 0 0 1 19 6v12a2.5 2.5 0 0 1-2.5 2.5h-9A2.5 2.5 0 0 1 5 18V6a2.5 2.5 0 0 1 2.5-2.5z",
    "M8.5 7.5h7M8.5 12h.01M12 12h.01M15.5 12h.01M8.5 16h.01M12 16h.01M15.5 16h.01",
  ))
  val Lock = SentinelIcon(2f, listOf(SentinelIcons.rect(5f, 10f, 14f, 10f, 2f), "M8 10V7.5a4 4 0 0 1 8 0V10"))
  val Back = SentinelIcon(2.4f, listOf("M15 5l-7 7 7 7"))

  fun of(c: SettingsCategory): SentinelIcon = when (c) {
    SettingsCategory.PROFILE -> Profile
    SettingsCategory.CHATS -> Chats
    SettingsCategory.CONNECTION -> Connection
    SettingsCategory.PRIVACY -> Privacy
    SettingsCategory.CALCULATOR -> Calculator
    SettingsCategory.APPEARANCE -> Appearance
    SettingsCategory.DATA -> Data
    SettingsCategory.ABOUT -> About
  }
}

/** A row text in the current language; a resource's arguments may be texts themselves. */
@Composable
internal fun settingsText(t: SText): String = when (t) {
  is SText.Raw -> t.text
  is SText.Res -> if (t.args.isEmpty()) stringResource(t.res) else {
    val args = ArrayList<Any>()
    for (a in t.args) args.add(
      when (a) {
        is SText -> settingsText(a)
        is SizeText -> VaultContent.formatSize(a.bytes, java.util.Locale.getDefault())
        else -> a
      }
    )
    stringResource(t.res, *args.toTypedArray())
  }
}

// The sidebar

/**
 * The settings sidebar: the same width as the chat sidebar (360 / 88), its dock and GO stay. The
 * "Chats" button and Esc go back to the chats, the title beside it; the categories (rows 48, 2 apart);
 * the wordmark with the version and the DE / EN switch. It never scrolls and fits 1280 x 720.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SettingsSidebar(state: MainState, width: Float) {
  val expanded = expandedAlpha(state.collapsed)
  val facts = DesktopSettings.facts()
  BoxWithConstraints(
    Modifier
      .width(width.dp)
      .fillMaxHeight()
      .clipToBounds()
      .background(SimpleGo.Background)
      .drawBehind { drawRect(SimpleGo.Hairline, Offset(size.width - 1.dp.toPx(), 0f), Size(1.dp.toPx(), size.height)) }
  ) {
    val h = maxHeight.value
    // the right edge of the "Chats" button, so that a long title ("Einstellungen") does not run into it
    var backRight by remember { mutableStateOf(0) }
    SettingsBack(state, expanded) { backRight = it }
    SettingsTitle(Modifier.offset(y = 22.dp).fixedWidth(360.dp).graphicsLayer { alpha = expanded }, backRight)
    Column(
      Modifier.offset(x = 12.dp, y = SettingsLayout.CATEGORIES_TOP.dp).width((width - 24f).coerceAtLeast(0f).dp),
      verticalArrangement = Arrangement.spacedBy(SettingsLayout.CATEGORY_GAP.dp)
    ) {
      for (c in SettingsCategory.entries) {
        CategoryRow(state, c, width, expanded, facts)
      }
    }
    // the wordmark, the version and the language: only expanded, and only where they fit above the dock
    val footerTop = SettingsLayout.footerTop(h)
    if (footerTop + SettingsLayout.FOOTER_HEIGHT <= h - MainLayout.DOCK_HEIGHT) {
      SettingsFooter(Modifier.offset(y = footerTop.dp).fixedWidth(360.dp).graphicsLayer { alpha = expanded }, enabled = !state.collapsed, facts)
    }
  }
}

/** The title, 16 right of the "Chats" button (settings-desktop-v3.dc.html). */
@Composable
private fun SettingsTitle(modifier: Modifier, backRight: Int) {
  val density = LocalDensity.current
  Layout(
    {
      Text(
        stringResource(MRdesktopMain.strings.sg_set_title),
        style = sentinelTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f),
        maxLines = 1, overflow = TextOverflow.Ellipsis
      )
    },
    modifier.semantics { heading() }
  ) { measurables, constraints ->
    val width = constraints.maxWidth
    val gap = with(density) { SettingsLayout.TITLE_GAP.dp.roundToPx() }
    val edge = with(density) { SettingsLayout.TITLE_EDGE.dp.roundToPx() }
    val title = measurables[0].measure(Constraints(maxWidth = (width - edge - backRight - gap).coerceAtLeast(0)))
    layout(width, title.height) { title.place(backRight + gap, 0) }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsBack(state: MainState, expanded: Float, onRight: (Int) -> Unit) {
  val label = stringResource(MRdesktopMain.strings.sg_set_back)
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val bg by animateColorAsState(if (hovered) SettingsColors.BackHover else SimpleGo.Surface, tween(160), label = "backBg")
  // expanded: the pill with "Chats"; collapsed: a round chevron of 40
  if (expanded > 0f) {
    Row(
      Modifier
        .offset(x = 20.dp, y = SettingsLayout.BACK_TOP.dp)
        .height(SettingsLayout.BACK_HEIGHT.dp)
        .onGloballyPositioned { onRight(it.boundsInParent().right.roundToInt()) }
        .graphicsLayer { alpha = expanded }
        .clip(RoundedCornerShape(20.dp))
        .background(bg)
        .hoverable(hover)
        .clickable(enabled = !state.collapsed, interactionSource = hover, indication = null, role = Role.Button) { state.leaveSettings() }
        .semantics { contentDescription = label }
        .padding(start = 10.dp, end = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      MainIcon(SettingsIcons.Back, 20.dp, SimpleGo.Gold)
      Text(stringResource(MRdesktopMain.strings.sg_set_chats), style = sentinelTextStyle(15f, SimpleGo.GoldLight, FontWeight.SemiBold), maxLines = 1)
    }
  }
  if (expanded < 1f) {
    TooltipArea(
      tooltip = { MainTooltip(label) },
      modifier = Modifier.offset(x = 24.dp, y = SettingsLayout.BACK_TOP.dp).graphicsLayer { alpha = 1f - expanded },
      delayMillis = 400,
      tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp))
    ) {
      Box(
        Modifier
          .size(40.dp)
          .clip(CircleShape)
          .background(bg)
          .hoverable(hover)
          .clickable(enabled = state.collapsed, interactionSource = hover, indication = null, role = Role.Button) { state.leaveSettings() }
          .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
      ) {
        MainIcon(SettingsIcons.Back, 20.dp, SimpleGo.Gold)
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryRow(state: MainState, c: SettingsCategory, width: Float, expanded: Float, facts: SettingsFacts) {
  val selected = state.settingsCategory == c
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val bg by animateColorAsState(
    when {
      selected -> SimpleGo.DiscTop
      hovered -> MainColors.Hover
      else -> Color.Transparent
    },
    tween(200), label = "categoryBg"
  )
  val label = stringResource(SettingsRows.label(c))
  val value = SettingsRows.sidebarValue(c, facts)?.let { settingsText(it) } ?: ""
  val row: @Composable () -> Unit = {
    Row(
      Modifier
        .fillMaxWidth()
        .height(SettingsLayout.CATEGORY_HEIGHT.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(bg)
        .hoverable(hover)
        .clickable(interactionSource = hover, indication = null, role = Role.Tab) { state.pickCategory(c) }
        .semantics {
          contentDescription = label
          this.selected = selected
        }
        .padding(start = 12.dp, end = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Leuchtring(SettingsIcons.of(c), 32.dp, iconSize = 18.dp)
      Row(Modifier.weight(1f).wrapContentWidth(Alignment.Start, unbounded = true).width(264.dp).graphicsLayer { alpha = expanded }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = sentinelTextStyle(15f, if (selected) SimpleGo.GoldLight else SimpleGo.Text, FontWeight.SemiBold, lineHeight = 20f / 15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (value.isNotEmpty()) Text(value, style = sentinelTextStyle(13f, if (selected) SimpleGo.Gold else SimpleGo.Secondary), maxLines = 1)
      }
    }
  }
  if (state.collapsed) {
    TooltipArea(tooltip = { MainTooltip(label) }, delayMillis = 300, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 0.dp))) { row() }
  } else {
    row()
  }
}

@Composable
private fun SettingsFooter(modifier: Modifier, enabled: Boolean, facts: SettingsFacts) {
  val language = DesktopSettings.prefs.language.state.value
  val actions = rememberSettingsLanguage()
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    // the wordmark of the activation, 120 wide, never altered
    Wordmark(Modifier.size(120.dp, (120f * 993f / 4249f).dp))
    // only the version under the wordmark: "SimpleGo" never twice (Briefing Desktop 17b)
    Text(stringResource(MRdesktopMain.strings.sg_version, facts.version, facts.build), style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f), maxLines = 1)
    val de = SettingsRows.languageIndex(language) == 1
    val switchLabel = stringResource(MRdesktopMain.strings.sg_set_language)
    Row(
      Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).background(SimpleGo.Surface).padding(3.dp).semantics { contentDescription = switchLabel },
      horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      LanguageButton("DE", de, enabled) { actions("de") }
      LanguageButton("EN", !de, enabled) { actions("en") }
    }
  }
}

/** The DE / EN switch: the same setting as Appearance > Language. */
@Composable
private fun rememberSettingsLanguage(): (String) -> Unit {
  val apply = remember { { code: String -> DesktopSettings.applyLanguage(code) } }
  return { code ->
    SettingsRows.setLanguage(DesktopSettings.prefs, object : SettingsActions by NoSettingsActions {
      override fun applyLanguage(code: String) = apply(code)
    }, code)
  }
}

private object NoSettingsActions : SettingsActions {
  override fun setReceipts(on: Boolean) {}
  override fun applyNetwork() {}
  override fun applyLanguage(code: String) {}
  override fun choosePicture() {}
  override fun runTest() {}
  override fun openSupport() {}
  override fun confirm(sheet: SettingsSheet) {}
  override fun export() {}
  override fun showSource() {}
}

@Composable
private fun LanguageButton(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
  val bg by animateColorAsState(if (selected) SimpleGo.Gold else Color.Transparent, tween(200), label = "langBg")
  Box(
    Modifier
      .height(30.dp)
      .clip(RoundedCornerShape(50))
      .background(bg)
      .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
      .semantics { this.selected = selected }
      .padding(horizontal = 12.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(label, style = sentinelTextStyle(12f, if (selected) SimpleGo.OnGold else SimpleGo.Secondary, FontWeight.Bold), maxLines = 1)
  }
}

// The pane

/**
 * The chosen category: its dashboard across the pane, then every setting in two columns of cards
 * (padding 16 / 32, gap 24, no title). The content scrolls without a visible bar when it is taller
 * than the window. A category change slides the content in from 24 dp right with a fade, 420 ms, once.
 */
@Composable
internal fun BoxScope.SettingsPane(state: MainState) {
  val category = state.settingsCategory
  LaunchedEffect(category) { DesktopSettings.follow(category) }
  DesktopSettings.observe()
  val facts = DesktopSettings.facts()
  val actions = rememberSettingsActions(state)
  val page = SettingsRows.page(category, DesktopSettings.prefs, facts, actions)
  Box(Modifier.matchParentSize().background(SimpleGo.Background).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {})
  key(category) {
    val p = remember { Animatable(if (state.settingsSlides == 0) 1f else 0f) }
    LaunchedEffect(Unit) { if (p.value < 1f) p.animateTo(1f, tween(SettingsLayout.SLIDE_MS, easing = CubicBezierEasing(.32f, .72f, 0f, 1f))) }
    Column(
      Modifier
        .matchParentSize()
        .verticalScroll(rememberScrollState())
        .padding(start = MainLayout.PANE_PADDING.dp, end = MainLayout.PANE_PADDING.dp, top = SettingsLayout.PANE_TOP.dp, bottom = SettingsLayout.PANE_BOTTOM.dp)
        .graphicsLayer {
          translationX = (1f - p.value) * SettingsLayout.SLIDE.dp.toPx()
          alpha = p.value.coerceIn(0f, 1f)
        },
      verticalArrangement = Arrangement.spacedBy(SettingsLayout.HERO_GAP.dp)
    ) {
      SettingsHeroView(category, page.hero, facts)
      Row(horizontalArrangement = Arrangement.spacedBy(SettingsLayout.COLUMN_GAP.dp), verticalAlignment = Alignment.Top) {
        for (cards in listOf(page.left, page.right)) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SettingsLayout.CARD_GAP.dp)) {
            for (card in cards) SettingsCardView(state, card)
          }
        }
      }
    }
  }
  SettingsSheetView(state)
  // Calculator: the code's scene beside the settings list (calculator-desktop-v2.dc.html)
  state.codeScene?.let { mode -> CalculatorCodeScene(state, mode) }
}

@Composable
private fun SettingsCardView(state: MainState, card: SettingsCard) {
  val label = settingsText(card.label)
  Column(
    Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .background(SettingsColors.Card)
      .semantics { contentDescription = label }
      .padding(start = 20.dp, end = 20.dp, bottom = 6.dp)
  ) {
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = sentinelTextStyle(12f, SimpleGo.Secondary, FontWeight.SemiBold, lineHeight = 16f / 12f, letterSpacing = 0.8.sp), maxLines = 1)
      card.note?.let {
        Text(settingsText(it), style = sentinelTextStyle(12f, if (card.noteDot == StatusDot.WARNING) SimpleGo.Warning else SimpleGo.Gold, FontWeight.Medium, letterSpacing = 0.2.sp), maxLines = 1)
      }
    }
    card.rows.forEachIndexed { i, row ->
      Box(Modifier.fillMaxWidth().drawBehind { if (i > 0) drawRect(SimpleGo.Hairline, size = Size(size.width, 1.dp.toPx())) }) {
        SettingsRowView(state, row)
      }
    }
  }
}

@Composable
private fun SettingsRowView(state: MainState, row: SettingsRow) {
  when (row) {
    is SettingsRow.Toggle -> ToggleRowView(row)
    is SettingsRow.Choice -> ChoiceRowView(row)
    is SettingsRow.Value -> ValueRowView(row)
    is SettingsRow.Button -> ButtonRowView(state, row)
    is SettingsRow.Field -> FieldRowView(row)
    is SettingsRow.Storage -> StorageRowView(row)
    is SettingsRow.Preview -> PreviewRowView()
    is SettingsRow.CalcPreview -> CalcPreviewRowView()
    is SettingsRow.Step -> StepRowView(row)
  }
}

/** A numbered step of "How it works": the 36 ring with its number, the label and its line. */
@Composable
private fun StepRowView(row: SettingsRow.Step) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    chat.simplex.common.simplego.ui.LeuchtRing(36.dp, glowBlur = 0.dp, glowColor = Color.Transparent) {
      Text("${row.n}", style = sentinelTextStyle(16f, SimpleGo.GoldLight, FontWeight.Bold, SpaceGrotesk))
    }
    RowLabels(settingsText(row.label), settingsText(row.sub), Modifier.weight(1f))
  }
}

private val MINI_KEYS = listOf("C", "( )", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "0", ",", "⌫", "=")

/** "What others see when SimpleGo starts": the small calculator of the design file (236 wide, keys 30). */
@Composable
private fun CalcPreviewRowView() {
  Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Column(
      Modifier.width(236.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp).clearAndSetSemantics {},
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("1.250 + 380", style = sentinelTextStyle(12f, chat.simplex.common.simplego.ui.SgColors.disabled, lineHeight = 16f / 12f))
        Text("1.630", style = sentinelTextStyle(34f, SimpleGo.Text, FontWeight.Light, lineHeight = 40f / 34f))
      }
      Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (row in MINI_KEYS.chunked(4)) {
          Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            for (k in row) {
              val op = k in listOf("÷", "×", "−", "+")
              val fn = k in listOf("C", "( )", "%")
              val bg = when {
                k == "=" -> SimpleGo.Gold
                op -> SimpleGo.DiscTop
                fn -> MainColors.CalcFn
                else -> MainColors.CalcKey
              }
              val fg = when {
                k == "=" -> SimpleGo.OnGold
                op -> SimpleGo.Gold
                else -> SimpleGo.Text
              }
              Box(Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(15.dp)).background(bg), contentAlignment = Alignment.Center) {
                Text(k, style = sentinelTextStyle(13f, fg, FontWeight.Medium, align = TextAlign.Center), maxLines = 1, softWrap = false)
              }
            }
          }
        }
      }
    }
    Text(stringResource(MRdesktopMain.strings.sg_set_calc_seen), style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f))
  }
}

@Composable
private fun RowLabels(label: String, sub: String?, modifier: Modifier, labelColor: Color = SimpleGo.Text, subLines: Int = Int.MAX_VALUE) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(label, style = sentinelTextStyle(15f, labelColor, FontWeight.Medium, lineHeight = 20f / 15f))
    if (!sub.isNullOrEmpty()) Text(sub, style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f), maxLines = subLines, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun RowFrame(content: @Composable RowScope.() -> Unit) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    content = content
  )
}

@Composable
private fun ToggleRowView(row: SettingsRow.Toggle) {
  val label = settingsText(row.label)
  RowFrame {
    RowLabels(label, row.sub?.let { settingsText(it) }, Modifier.weight(1f))
    SettingsSwitch(row.on, label, row.enabled) { row.set(it) }
  }
}

/** The switch of the file: 46 x 28; on, a gold track and a dark knob; off, #2A2A2E and a grey knob; the knob springs. */
@Composable
internal fun SettingsSwitch(on: Boolean, label: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
  val x by animateFloatAsState(if (on) 21f else 3f, tween(260, easing = CubicBezierEasing(.3f, 1.3f, .5f, 1f)), label = "knobX")
  val track by animateColorAsState(if (on) SimpleGo.Gold else SettingsColors.TrackOff, tween(220), label = "track")
  val knob by animateColorAsState(if (on) SimpleGo.OnGold else SimpleGo.Secondary, tween(220), label = "knob")
  Box(
    Modifier
      .size(46.dp, 28.dp)
      .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
      .clip(RoundedCornerShape(14.dp))
      .background(track)
      .toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
      .semantics { contentDescription = label }
  ) {
    Box(Modifier.offset(x = x.dp, y = 3.dp).size(22.dp).clip(CircleShape).background(knob))
  }
}

@Composable
private fun ChoiceRowView(row: SettingsRow.Choice) {
  val label = settingsText(row.label)
  Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      RowLabels(label, row.sub?.let { settingsText(it) }, Modifier.weight(1f))
      if (row.locked) MainIcon(SettingsIcons.Lock, 14.dp, SimpleGo.Gold)
    }
    ChoicePill(row)
  }
}

/** The options of a choice in the pill (#1A1A1D, 4 apart); the selected one gold. */
@Composable
internal fun ChoicePill(row: SettingsRow.Choice) {
  val label = settingsText(row.label)
  run {
    Row(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(SettingsColors.Field).padding(4.dp).selectableGroup().semantics { contentDescription = label },
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      row.options.forEachIndexed { i, o ->
        val on = i == row.selected
        val bg by animateColorAsState(if (on) SimpleGo.Gold else Color.Transparent, tween(200), label = "optBg")
        val fg by animateColorAsState(
          when {
            on -> SimpleGo.OnGold
            row.locked -> MainColors.Grey
            else -> SettingsColors.Option
          },
          tween(200), label = "optFg"
        )
        Box(
          Modifier
            .weight(1f)
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .selectable(on, enabled = !row.locked, role = Role.RadioButton) { row.pick(i) }
            .padding(horizontal = 6.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(settingsText(o), style = sentinelTextStyle(13f, fg, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
private fun ValueRowView(row: SettingsRow.Value) {
  RowFrame {
    RowLabels(settingsText(row.label), row.sub?.let { settingsText(it) }, Modifier.weight(1f), subLines = 1)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      row.dot?.let { d -> Box(Modifier.size(8.dp).clip(CircleShape).background(if (d == StatusDot.WARNING) SimpleGo.Warning else SimpleGo.Gold)) }
      row.value?.let { Text(settingsText(it), style = sentinelTextStyle(14f, if (row.muted) SimpleGo.Secondary else SimpleGo.Text, FontWeight.SemiBold), maxLines = 1) }
      if (row.lock) MainIcon(SettingsIcons.Lock, 14.dp, SimpleGo.Gold)
    }
  }
}

@Composable
private fun ButtonRowView(state: MainState, row: SettingsRow.Button) {
  val busy = state.settingsBusy && row.id == SettingsRowId.EXPORT
  RowFrame {
    RowLabels(settingsText(row.label), row.sub?.let { settingsText(it) }, Modifier.weight(1f), labelColor = if (row.danger) SimpleGo.Warning else SimpleGo.Text)
    SettingsButton(if (busy) stringResource(MRdesktopMain.strings.sg_set_working) else settingsText(row.button), row.danger, row.enabled && !busy, row.act)
  }
}

@Composable
internal fun SettingsButton(label: String, danger: Boolean, enabled: Boolean, onClick: () -> Unit) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  Box(
    Modifier
      .height(36.dp)
      .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
      .clip(RoundedCornerShape(18.dp))
      .background(if (danger) SettingsColors.DangerBg else SimpleGo.DiscTop)
      .drawBehind { if (hovered && enabled) drawRect(Color.White.copy(alpha = 0.08f)) }
      .hoverable(hover)
      .clickable(enabled = enabled, interactionSource = hover, indication = null, role = Role.Button, onClick = onClick)
      .padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(label, style = sentinelTextStyle(14f, if (danger) SimpleGo.Warning else SimpleGo.GoldLight, FontWeight.SemiBold), maxLines = 1)
  }
}

@Composable
private fun StorageRowView(row: SettingsRow.Storage) {
  val locale = java.util.Locale.getDefault()
  val parts = listOf(
    Triple(stringResource(MRdesktopMain.strings.sg_set_p_messages), row.messages, SimpleGo.Gold),
    Triple(stringResource(MRdesktopMain.strings.sg_set_p_files), row.files, SettingsColors.RouteMid),
    Triple(stringResource(MRdesktopMain.strings.sg_set_p_vault), row.vault, SimpleGo.GoldLight),
  )
  Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
      Text(VaultContent.formatSize(row.total, locale), style = sentinelTextStyle(28f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 34f / 28f), maxLines = 1)
      Text(stringResource(MRdesktopMain.strings.sg_set_on_laptop), Modifier.padding(bottom = 5.dp), style = sentinelTextStyle(13f, SimpleGo.Secondary), maxLines = 1)
    }
    Row(Modifier.fillMaxWidth().height(12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      val total = row.total.coerceAtLeast(1L)
      for ((_, size, color) in parts) {
        Box(Modifier.weight(maxOf(size.toFloat() / total, 0.01f)).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(color))
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      for ((label, size, color) in parts) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Box(Modifier.size(10.dp).clip(CircleShape).background(color))
          Text(label, Modifier.weight(1f), style = sentinelTextStyle(14f, SimpleGo.Text, lineHeight = 20f / 14f), maxLines = 1)
          Text(VaultContent.formatSize(size, locale), style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f), maxLines = 1)
        }
      }
    }
  }
}

/** A text field with its label (settings-desktop-v3.dc.html): the profile's name, saved on Enter or when it loses the focus. */
@Composable
private fun FieldRowView(row: SettingsRow.Field) {
  var value by remember(row.value) { mutableStateOf(TextFieldValue(row.value)) }
  val label = settingsText(row.label)
  fun save() = row.save(value.text)
  Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    RowLabels(label, row.sub?.let { settingsText(it) }, Modifier)
    Box(
      Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(SettingsColors.Field).padding(horizontal = 16.dp),
      contentAlignment = Alignment.CenterStart
    ) {
      BasicTextField(
        value, { value = it },
        Modifier
          .fillMaxWidth()
          .semantics { contentDescription = label }
          .onFocusChanged { if (!it.isFocused) save() }
          .onPreviewKeyEvent { e ->
            if (e.key == Key.Enter && e.type == KeyEventType.KeyDown) {
              save()
              true
            } else false
          },
        enabled = row.enabled,
        textStyle = sentinelTextStyle(15f, SimpleGo.Text), singleLine = true, cursorBrush = SolidColor(SimpleGo.Gold)
      )
    }
  }
}

/** Real message bubbles at the chosen text size (upstream's font scale applies to them as to the whole app). */
@Composable
private fun PreviewRowView() {
  val S = MRdesktopMain.strings
  Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    PreviewBubble(stringResource(S.sg_set_pv1), out = false)
    PreviewBubble(stringResource(S.sg_set_pv2), out = true)
    PreviewBubble(stringResource(S.sg_set_pv3), out = false)
    PreviewBubble(stringResource(S.sg_set_pv4), out = true, heart = true)
    PreviewBubble(stringResource(S.sg_set_pv5), out = false)
  }
}

@Composable
private fun ColumnScope.PreviewBubble(text: String, out: Boolean, heart: Boolean = false) {
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val max = maxWidth * 0.78f
    Box(Modifier.align(if (out) Alignment.CenterEnd else Alignment.CenterStart).padding(bottom = if (heart) 12.dp else 0.dp)) {
      Text(
        text,
        Modifier
          .widthIn(max = max)
          .clip(if (out) RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp))
          .background(if (out) SimpleGo.DiscTop else MainColors.Incoming)
          .padding(horizontal = 14.dp, vertical = 10.dp),
        style = sentinelTextStyle(15f, SimpleGo.Text, lineHeight = 1.4f)
      )
      if (heart) {
        Box(
          Modifier
            .align(Alignment.BottomStart)
            .offset(x = (-10).dp, y = 14.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(SimpleGo.Surface)
            .border(2.dp, SimpleGo.Background, RoundedCornerShape(13.dp))
            .padding(horizontal = 8.dp),
          contentAlignment = Alignment.Center
        ) {
          MainIcon(MainIcons.Heart, 14.dp, SettingsColors.Heart, filled = setOf(0))
        }
      }
    }
  }
}

// The confirmation sheets

/** A sheet of the main window: centred, 440 wide, over a dim layer, framed (2 dp #3A3118, radius 20). */
@Composable
internal fun BoxScope.MainSheet(shown: Boolean, onDismiss: () -> Unit, dismissLabel: String, content: @Composable ColumnScope.() -> Unit) {
  val p by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 1f, stiffness = 260f), label = "sheet")
  val dim by animateFloatAsState(if (shown) 1f else 0f, tween(220), label = "sheetDim")
  if (dim <= 0f && !shown) return
  Box(
    Modifier
      .matchParentSize()
      .graphicsLayer { alpha = dim }
      .background(Color(0x99050506))
      .clickable(enabled = shown, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onDismiss)
      .semantics { contentDescription = dismissLabel }
  )
  Column(
    Modifier
      .align(Alignment.Center)
      .width(SettingsLayout.SHEET_WIDTH.dp)
      .graphicsLayer {
        translationY = (1f - p) * 40.dp.toPx()
        alpha = if (shown) p.coerceIn(0f, 1f) else dim
      }
      .clip(RoundedCornerShape(20.dp))
      .background(SimpleGo.Sheet)
      .drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(SettingsColors.Frame, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(20.dp.toPx() - w / 2), style = Stroke(w))
      }
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
      .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content
  )
}

@Composable
internal fun MainSheetHead(icon: SentinelIcon, title: String, text: String?) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Leuchtring(icon, 46.dp, iconSize = 24.dp)
    Text(title, style = sentinelTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f), maxLines = 2)
  }
  if (!text.isNullOrEmpty()) Text(text, style = sentinelTextStyle(14f, SimpleGo.Secondary, lineHeight = 20f / 14f))
}

/** Cancel (outlined) and the action: gold, or the danger colours for a deletion. */
@Composable
internal fun MainSheetButtons(cancel: String?, confirm: String?, enabled: Boolean, danger: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    if (cancel != null) {
      Box(
        Modifier
          .weight(1f)
          .height(50.dp)
          .clip(RoundedCornerShape(14.dp))
          .drawBehind {
            val w = 2.dp.toPx()
            drawRoundRect(SimpleGo.RouteLine, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(14.dp.toPx() - w / 2), style = Stroke(w))
          }
          .clickable(role = Role.Button, onClick = onCancel),
        contentAlignment = Alignment.Center
      ) {
        Text(cancel, style = sentinelTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold), maxLines = 1)
      }
    }
    if (confirm != null) {
      val bg by animateColorAsState(
        when {
          !enabled -> SimpleGo.DiscTop
          danger -> SettingsColors.DangerBg
          else -> SimpleGo.Gold
        },
        tween(200), label = "confirmBg"
      )
      val fg = when {
        !enabled -> SimpleGo.Gold.copy(alpha = 0.45f)
        danger -> SimpleGo.Warning
        else -> SimpleGo.OnGold
      }
      Box(
        Modifier
          .weight(1f)
          .height(50.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(bg)
          .clickable(enabled = enabled, role = Role.Button, onClick = onConfirm),
        contentAlignment = Alignment.Center
      ) {
        Text(confirm, style = sentinelTextStyle(16f, fg, FontWeight.SemiBold), maxLines = 1)
      }
    }
  }
}

@Composable
private fun BoxScope.SettingsSheetView(state: MainState) {
  val sheet = state.settingsSheet
  var shown by remember { mutableStateOf<SettingsSheet?>(null) }
  if (sheet != null) shown = sheet
  val s = shown
  val scope = rememberCoroutineScope()
  val S = MRdesktopMain.strings
  val cancel = stringResource(S.sg_set_cancel)
  val error = stringResource(MRdesktopMain.strings.sg_vault_error)
  val deleted = stringResource(S.sg_set_files_deleted)
  var restartText by remember { mutableStateOf(S.sg_set_sh_wiped_text) }
  val importLauncher = rememberFileChooserLauncher(true, null) { uri ->
    if (uri == null) return@rememberFileChooserLauncher
    state.settingsBusy = true
    scope.launch {
      val ok = try {
        DesktopSettings.import(uri)
      } finally {
        state.settingsBusy = false
      }
      if (ok) {
        restartText = S.sg_set_sh_imported_text
        state.settingsSheet = SettingsSheet.RESTART
      } else state.toast.show(error)
    }
  }
  val dismissable = s != SettingsSheet.RESTART
  MainSheet(sheet != null, onDismiss = { if (dismissable) state.settingsSheet = null }, dismissLabel = cancel) {
    when (s) {
      SettingsSheet.DELETE_FILES -> {
        MainSheetHead(SettingsIcons.Data, stringResource(S.sg_set_sh_files_title), stringResource(S.sg_set_sh_files_text))
        MainSheetButtons(cancel, stringResource(S.sg_set_delete), !state.settingsBusy, danger = true, { state.settingsSheet = null }) {
          state.settingsSheet = null
          scope.launch { state.toast.show(if (DesktopSettings.deleteChatFiles()) deleted else error) }
        }
      }
      SettingsSheet.IMPORT -> {
        MainSheetHead(SettingsIcons.Data, stringResource(S.sg_set_sh_import_title), stringResource(S.sg_set_sh_import_text))
        MainSheetButtons(cancel, stringResource(S.sg_set_sh_import_btn), !state.settingsBusy, danger = true, { state.settingsSheet = null }) {
          state.settingsSheet = null
          scope.launch { importLauncher.launch("application/zip") }
        }
      }
      SettingsSheet.DELETE_ALL -> {
        MainSheetHead(SettingsIcons.Data, stringResource(S.sg_set_sh_wipe_title), stringResource(S.sg_set_sh_wipe_text))
        MainSheetButtons(cancel, stringResource(S.sg_set_wipe_btn), !state.settingsBusy, danger = true, { state.settingsSheet = null }) {
          state.settingsBusy = true
          scope.launch {
            val ok = try {
              DesktopSettings.deleteAll()
            } finally {
              state.settingsBusy = false
            }
            if (ok) {
              restartText = S.sg_set_sh_wiped_text
              state.settingsSheet = SettingsSheet.RESTART
            } else {
              state.settingsSheet = null
              state.toast.show(error)
            }
          }
        }
      }
      SettingsSheet.DELETE_ADDRESS -> {
        MainSheetHead(SettingsIcons.Profile, stringResource(S.sg_set_sh_address_title), stringResource(S.sg_set_sh_address_text))
        MainSheetButtons(cancel, stringResource(S.sg_set_delete), true, danger = true, { state.settingsSheet = null }) {
          state.settingsSheet = null
          DesktopSettings.deleteAddress { state.toast.show(error) }
        }
      }
      SettingsSheet.TTL -> {
        MainSheetHead(SettingsIcons.Data, stringResource(S.sg_set_sh_ttl_title), stringResource(S.sg_set_sh_ttl_text))
        MainSheetButtons(cancel, stringResource(S.sg_set_sh_ttl_btn), true, danger = true, { state.settingsSheet = null; state.settingsPendingTtl = null }) {
          val ttl = state.settingsPendingTtl
          state.settingsSheet = null
          state.settingsPendingTtl = null
          if (ttl != null) DesktopSettings.setTtl(ttl) { state.toast.show(error) }
        }
      }
      SettingsSheet.STOP_CHAT -> {
        MainSheetHead(SettingsIcons.Data, stringResource(S.sg_set_sh_stop_title), stringResource(S.sg_set_sh_stop_text))
        MainSheetButtons(cancel, stringResource(S.sg_set_sh_stop_btn), true, danger = true, { state.settingsSheet = null }) {
          state.settingsSheet = null
          DesktopSettings.stopChat()
        }
      }
      SettingsSheet.PROXY -> ProxySheet(state)
      SettingsSheet.SERVERS -> ServersSheet(state)
      SettingsSheet.HOW_TO -> HowToSheet(state)
      SettingsSheet.RESTART -> {
        MainSheetHead(SettingsIcons.About, stringResource(S.sg_set_sh_restart_title), stringResource(restartText))
        MainSheetButtons(null, stringResource(S.sg_set_restart), true, danger = false, {}) {
          state.settingsSheet = null
          state.leaveSettings()
          DesktopSettings.restart()
        }
      }
      null -> {}
    }
  }
}
