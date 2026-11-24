package chat.simplex.common.views.usersettings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import chat.simplex.common.platform.appVersionInfo
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chatlist.SimpleGoRoute
import chat.simplex.common.views.chatlist.sentinelTopPadding
import chat.simplex.common.views.chatlist.SIMPLEGO_DOCK_HEIGHT
import chat.simplex.common.views.helpers.ModalManager
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.max

/** The pages of the SimpleGo settings; [MAIN] is always below the others. */
enum class SimpleGoSettingsPage { MAIN, TOR, ABOUT, CODE_HINT, CODE_DONE }

enum class SimpleGoSettingsSheet { NONE, THEME, LANGUAGE }

/**
 * Where the settings are: the stack of pages and an open sheet. In memory, reset whenever the
 * settings open from the menu; GO and back close a sheet first, then a page, then the settings.
 */
object SimpleGoSettingsNav {
  val stack = mutableStateListOf(SimpleGoSettingsPage.MAIN)
  val sheet = mutableStateOf(SimpleGoSettingsSheet.NONE)

  val top: SimpleGoSettingsPage get() = stack.last()

  fun reset() {
    stack.clear()
    stack.add(SimpleGoSettingsPage.MAIN)
    sheet.value = SimpleGoSettingsSheet.NONE
  }

  fun push(page: SimpleGoSettingsPage) {
    if (top != page) stack.add(page)
  }

  /** One step back; false when the main page is shown without a sheet: the settings close. */
  fun back(): Boolean {
    if (sheet.value != SimpleGoSettingsSheet.NONE) {
      sheet.value = SimpleGoSettingsSheet.NONE
      return true
    }
    // The calculator is about to take over or hands back: nothing to go back to
    if (SimpleGoCodeChange.phase.value != SimpleGoCodeChange.Phase.IDLE) return true
    if (stack.size <= 1) return false
    // From the done page back to the settings, not to the hint page
    if (top == SimpleGoSettingsPage.CODE_DONE) stack.remove(SimpleGoSettingsPage.CODE_HINT)
    stack.removeAt(stack.lastIndex)
    return true
  }
}

private val RowDivider = Color(0xFF232326)
private val Chevron = Color(0xFF5C5C62)
private val SwitchOff = Color(0xFF2A2A2D)
private val RadioOff = Color(0xFF3A3A3E)
private val CheckButtonBorder = Color(0xFF3A321C)
private val PlateTop = Color(0xFFE2C25A)
private val PlateBottom = Color(0xFFBE9A2C)

/** The Apple push of the design: 560 ms, cubic-bezier(.32, .72, 0, 1). */
private val PushEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

private fun <T> knobSpring(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 600f)

/**
 * The SimpleGo settings (Einstellungen14.dc.html, "Stand B14") on Android, from the menu tile
 * "Einstellungen": the main page, the Tor page, About SimpleGo, the sheets for the theme and the
 * language, and the hint and done pages of the code change (Rechnercode.dc.html). Every row is
 * backed by a real setting or state; the read-only rows show what is in force.
 */
@Composable
fun SimpleGoSettingsBoard(shown: Boolean, bottomInset: Dp) {
  // The last Tor result is the one of the security centre; without one, checks 1 and 2 run
  LaunchedEffect(shown) {
    if (shown && SimpleGoSecurityCentre.results.value[SecurityCheck.TOR] == null) SimpleGoSecurityCentre.runTor()
  }
  BoxWithConstraints(Modifier.fillMaxSize().background(SimpleGo.Background)) {
    val width = maxWidth
    val stack = SimpleGoSettingsNav.stack
    for (page in SimpleGoSettingsPage.entries) {
      PushLayer(page, stack, width) { pageShown ->
        when (page) {
          SimpleGoSettingsPage.MAIN -> MainPage(shown, bottomInset)
          SimpleGoSettingsPage.TOR -> TorPage(pageShown, bottomInset)
          SimpleGoSettingsPage.ABOUT -> AboutPage(bottomInset)
          SimpleGoSettingsPage.CODE_HINT -> CodeHintPage(bottomInset)
          SimpleGoSettingsPage.CODE_DONE -> CodeDonePage(bottomInset)
        }
      }
    }
    SheetLayer(bottomInset)
    CodeChangeCircle()
  }
}

/**
 * One page of the push: it comes in from the right over the page below, which gives way to the
 * left at a third of the distance and darkens; back is the exact reverse.
 */
@Composable
private fun PushLayer(page: SimpleGoSettingsPage, stack: List<SimpleGoSettingsPage>, width: Dp, content: @Composable (shown: Boolean) -> Unit) {
  val inStack = page in stack
  val covered = inStack && stack.last() != page
  val enter = remember { Animatable(if (page == SimpleGoSettingsPage.MAIN || inStack) 1f else 0f) }
  val cover = remember { Animatable(if (covered) 1f else 0f) }
  LaunchedEffect(inStack) { enter.animateTo(if (inStack) 1f else 0f, tween(560, easing = PushEasing)) }
  LaunchedEffect(covered) { cover.animateTo(if (covered) 1f else 0f, tween(if (covered) 380 else 560, easing = if (covered) CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f) else PushEasing)) }
  if (enter.value <= 0f && !inStack) return
  val density = LocalDensity.current
  Box(
    Modifier
      .fillMaxSize()
      .graphicsLayer {
        val w = with(density) { width.toPx() }
        translationX = w * (1f - enter.value) - 0.3f * w * cover.value
        shadowElevation = if (enter.value < 1f) 24f else 0f
      }
      .background(SimpleGo.Background)
  ) {
    content(inStack && !covered)
    // The darkening of a page that gives way
    if (cover.value > 0f) Box(Modifier.matchParentSize().background(SimpleGo.Background.copy(alpha = 0.92f * cover.value)))
  }
}

// The main page

@Composable
private fun MainPage(shown: Boolean, bottomInset: Dp) {
  val tor = torStatus()
  val ntf = rememberSimpleGoNotificationsSwitch()
  val theme = remember { ChatController.appPrefs.currentTheme.state }.value
  val language = remember { ChatController.appPrefs.appLanguage.state }.value
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_start_settings), back = null) {
    ProfileRow()
    Section(stringResource(MR.strings.sx_settings_section_connection)) {
      SettingsRow(SimpleGoIcons.Tor, stringResource(MR.strings.sx_settings_tor), tor.text, tor.color, chevron = true) { SimpleGoSettingsNav.push(SimpleGoSettingsPage.TOR) }
      SettingsDivider()
      val torOnly = remember { SimpleGoSettingsHooks.torOnly() }
      if (torOnly) {
        SettingsRow(SimpleGoIcons.Mode, stringResource(MR.strings.sx_security_mode_title), stringResource(MR.strings.sx_settings_tor_only), valueIcon = SimpleGoIcons.Lock)
      } else {
        SettingsRow(SimpleGoIcons.Mode, stringResource(MR.strings.sx_security_mode_title), stringResource(MR.strings.sx_security_not_as_intended), SimpleGo.Warning)
      }
    }
    Section(stringResource(MR.strings.sx_settings_section_security)) {
      SettingsRow(SimpleGoIcons.Lock, stringResource(MR.strings.sx_security_lock_title), stringResource(MR.strings.sx_settings_lock_immediately))
      SettingsDivider()
      SettingsRow(SimpleGoIcons.Calculator, stringResource(MR.strings.sx_settings_change_code), "", chevron = true) {
        SimpleGoCodeChange.succeeded.value = false
        SimpleGoSettingsNav.push(SimpleGoSettingsPage.CODE_HINT)
      }
    }
    Section(stringResource(MR.strings.sx_settings_section_notifications)) {
      SwitchRow(SimpleGoIcons.Bell, stringResource(MR.strings.sx_security_ntf_title), ntf.on) { ntf.set(!ntf.on) }
      SettingsDivider()
      SettingsRow(SimpleGoIcons.Eye, stringResource(MR.strings.sx_settings_display), stringResource(MR.strings.sx_settings_display_calculator_only))
    }
    Section(stringResource(MR.strings.sx_settings_section_display)) {
      SettingsRow(SimpleGoIcons.Moon, stringResource(MR.strings.sx_settings_theme), themeLabel(themeMode(theme)), chevron = true) { SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.THEME }
      SettingsDivider()
      SettingsRow(SimpleGoIcons.Globe, stringResource(MR.strings.sx_settings_language), languageLabel(languageOf(language)), chevron = true) { SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.LANGUAGE }
    }
    Section(stringResource(MR.strings.sx_settings_section_about)) {
      SettingsRow(SimpleGoIcons.Info, stringResource(MR.strings.sx_settings_about), SIMPLEGO_VERSION, chevron = true) { SimpleGoSettingsNav.push(SimpleGoSettingsPage.ABOUT) }
    }
  }
}

private class TorStatus(val text: String, val color: Color)

/** "Wird geprüft …" while checks 1 and 2 run, else the last result of check 1. */
@Composable
private fun torStatus(): TorStatus {
  val running = SimpleGoSecurityCentre.runningTor.value
  val result = SimpleGoSecurityCentre.results.value[SecurityCheck.TOR]
  return when {
    running || result == null -> TorStatus(stringResource(MR.strings.sx_security_checking), SimpleGo.Secondary)
    result.passed -> TorStatus(stringResource(MR.strings.sx_settings_tor_connected), SimpleGo.Secondary)
    else -> TorStatus(stringResource(MR.strings.sx_settings_tor_no_connection), SimpleGo.Warning)
  }
}

@Composable
private fun ProfileRow() {
  val user = remember { chatModel.currentUser }.value ?: return
  val stopped = chatModel.chatRunning.value == false
  Row(
    Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(enabled = !stopped, role = Role.Button) {
        ModalManager.start.showCustomModal { closeModal -> UserProfileView(chatModel, closeModal) }
      }
      .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Box(
      Modifier.size(56.dp).clip(CircleShape).background(SimpleGo.DiscTop).border(2.dp, SimpleGo.Gold, CircleShape),
      contentAlignment = Alignment.Center
    ) {
      Text(user.displayName.take(1).uppercase(), style = sentinelTextStyle(22f, SimpleGo.Gold, FontWeight.SemiBold, SpaceGrotesk, align = TextAlign.Center))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(user.displayName, style = sentinelTextStyle(18f, SimpleGo.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(stringResource(MR.strings.sx_settings_edit_profile), style = sentinelTextStyle(13f, SimpleGo.Secondary))
    }
  }
}

private enum class ThemeMode { SYSTEM, LIGHT, DARK }

private fun themeMode(theme: String?): ThemeMode = when (theme) {
  null, DefaultTheme.SYSTEM_THEME_NAME -> ThemeMode.SYSTEM
  DefaultTheme.LIGHT.themeName -> ThemeMode.LIGHT
  else -> ThemeMode.DARK
}

/** The existing theme setting, as the colour mode of the appearance settings sets it. */
private fun applyThemeMode(mode: ThemeMode) {
  ThemeManager.applyTheme(
    when (mode) {
      ThemeMode.SYSTEM -> DefaultTheme.SYSTEM_THEME_NAME
      ThemeMode.LIGHT -> DefaultTheme.LIGHT.themeName
      ThemeMode.DARK -> ChatController.appPrefs.systemDarkTheme.get() ?: DefaultTheme.DARK.themeName
    }
  )
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
  when (mode) {
    ThemeMode.SYSTEM -> MR.strings.sx_settings_theme_system
    ThemeMode.LIGHT -> MR.strings.sx_settings_theme_light
    ThemeMode.DARK -> MR.strings.sx_settings_theme_dark
  }
)

/** The two languages of SimpleGo; an app language of the phone counts as English unless it is German. */
private fun languageOf(appLanguage: String?): String =
  if ((appLanguage ?: java.util.Locale.getDefault().language).startsWith("de")) "de" else "en"

private fun languageLabel(code: String): String = if (code == "de") "Deutsch" else "English"

// The Tor page

@Composable
private fun TorPage(shown: Boolean, bottomInset: Dp) {
  val tor = torStatus()
  val running = SimpleGoSecurityCentre.runningTor.value
  val results = SimpleGoSecurityCentre.results.value
  val bad = results[SecurityCheck.TOR]?.passed == false || results[SecurityCheck.SERVERS]?.passed == false
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_tor), back = { SimpleGoSettingsNav.back() }) {
    // The route plays after the page has arrived
    SimpleGoRoute(Modifier, shown, running, bad, delayMs = 800)
    Section(stringResource(MR.strings.sx_settings_section_connection)) {
      SettingsRow(SimpleGoIcons.Tor, stringResource(MR.strings.sx_settings_tor_status), tor.text, tor.color)
      SettingsDivider()
      SettingsRow(SimpleGoIcons.Layers, stringResource(MR.strings.sx_settings_tor_service), "Orbot")
    }
    Text(
      stringResource(MR.strings.sx_settings_tor_hint),
      Modifier.fillMaxWidth(),
      style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f, align = TextAlign.Center)
    )
    Box(
      Modifier
        .fillMaxWidth()
        .height(52.dp)
        .clip(RoundedCornerShape(14.dp))
        .border(2.dp, CheckButtonBorder, RoundedCornerShape(14.dp))
        .clickable(enabled = !running, role = Role.Button) { SimpleGoSecurityCentre.runTor() },
      contentAlignment = Alignment.Center
    ) {
      Text(
        stringResource(if (running) MR.strings.sx_security_checking else MR.strings.sx_settings_tor_check),
        style = sentinelTextStyle(16f, SimpleGo.Gold, FontWeight.SemiBold, align = TextAlign.Center),
        maxLines = 1
      )
    }
  }
}

// About SimpleGo

@Composable
private fun AboutPage(bottomInset: Dp) {
  PageColumn(bottomInset, title = stringResource(MR.strings.sx_settings_about), back = { SimpleGoSettingsNav.back() }, topGap = 8.dp) {
    Column(
      Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
      SimpleGoMark(88.dp)
      SimpleGoWordmark(30.dp)
    }
    SettingsCard {
      ValueRow(stringResource(MR.strings.sx_settings_about_version), SIMPLEGO_VERSION)
      SettingsDivider(start = 16.dp)
      ValueRow(stringResource(MR.strings.sx_settings_about_base), "SimpleX Chat " + appVersionInfo.first)
      SettingsDivider(start = 16.dp)
      ValueRow(stringResource(MR.strings.sx_settings_about_license), "AGPL-3.0")
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      val style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 19f / 13f, align = TextAlign.Center)
      Text(stringResource(MR.strings.about_app_license_notice), Modifier.fillMaxWidth(), style = style)
      Text(stringResource(MR.strings.about_app_third_party_notice), Modifier.fillMaxWidth(), style = style)
    }
  }
}

@Composable
private fun ValueRow(title: String, value: String) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Text(title, Modifier.weight(1f), style = sentinelTextStyle(16f, SimpleGo.Text))
    Text(value, style = sentinelTextStyle(15f, SimpleGo.Secondary), maxLines = 1)
  }
}

// The code change: hint page and done page

/** Where the plate is, in the board's coordinates: the circle of the calculator opens from there. */
private val platePosition = mutableStateOf(Offset.Zero)

@Composable
private fun CodeHintPage(bottomInset: Dp) {
  CodePane(bottomInset, back = { SimpleGoSettingsNav.back() }, plate = stringResource(MR.strings.sx_code_change_open), onPlate = {
    if (SimpleGoCodeChange.phase.value == SimpleGoCodeChange.Phase.IDLE) SimpleGoCodeChange.phase.value = SimpleGoCodeChange.Phase.OPENING
  }) {
    Leuchtring(KeyIcon, 72.dp, iconSize = 32.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
    PaneTitle(stringResource(MR.strings.sx_code_change_title))
    PaneText(stringResource(MR.strings.sx_code_change_text))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SimpleGo.Surface)) {
      StepRow(1, stringResource(MR.strings.sx_code_change_step1), stringResource(MR.strings.sx_code_change_step1_text))
      SettingsDivider(start = 70.dp)
      StepRow(2, stringResource(MR.strings.sx_code_change_step2), stringResource(MR.strings.sx_code_change_step2_text))
      SettingsDivider(start = 70.dp)
      StepRow(3, stringResource(MR.strings.sx_code_change_step3), stringResource(MR.strings.sx_code_change_step3_text))
    }
  }
}

@Composable
private fun CodeDonePage(bottomInset: Dp) {
  CodePane(bottomInset, back = null, plate = stringResource(MR.strings.sx_code_change_done), onPlate = { SimpleGoSettingsNav.back() }) {
    Leuchtring(SentinelIcons.Check, 96.dp, iconSize = 40.dp, modifier = Modifier.align(Alignment.CenterHorizontally).simpleGoGlow(26.dp, SimpleGo.Gold.copy(alpha = 0.3f)))
    Spacer(Modifier.height(6.dp))
    PaneTitle(stringResource(MR.strings.sx_code_change_done_title))
    PaneText(stringResource(MR.strings.sx_code_change_done_text))
  }
}

private val KeyIcon = SentinelIcon(1.8f, listOf(SentinelIcons.circle(8f, 14f, 4f), "M11 11l8-8M16 6l2 2M14 8l2 2"))
private val PlateArrow = SentinelIcon(2.4f, listOf("M5 12h13M13 6l6 6-6 6"))

/**
 * A pane of Rechnercode.dc.html: the two soft gold lights at the top, the content centred
 * between 112 dp and the plate, the back chevron, and the plate 40 dp above the dock.
 */
@Composable
private fun CodePane(bottomInset: Dp, back: (() -> Unit)?, plate: String, onPlate: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  Box(
    Modifier
      .fillMaxSize()
      .drawBehind {
        for (x in listOf(0.22f, 0.78f)) {
          drawRect(
            Brush.radialGradient(
              listOf(SimpleGo.Gold.copy(alpha = 0.09f), SimpleGo.Gold.copy(alpha = 0f)),
              center = Offset(size.width * x, size.height * 0.16f),
              radius = size.width * 0.7f
            )
          )
        }
      }
  ) {
    Column(
      Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(start = 24.dp, end = 24.dp, top = 112.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 98.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
      content = content
    )
    if (back != null) BackButton(back)
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .padding(start = 24.dp, end = 24.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 20.dp)
        .fillMaxWidth()
        .height(58.dp)
        .onGloballyPositioned { platePosition.value = it.boundsInRoot().center }
        .simpleGoGlow(24.dp, SimpleGo.Gold.copy(alpha = 0.22f), CircleShape)
        .clip(CircleShape)
        .background(Brush.verticalGradient(0f to PlateTop, 0.55f to SimpleGo.Gold, 1f to PlateBottom))
        .clickable(role = Role.Button, onClick = onPlate)
        .padding(horizontal = 22.dp),
      contentAlignment = Alignment.Center
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(plate, style = sentinelTextStyle(17f, SimpleGo.OnGold, FontWeight.SemiBold, align = TextAlign.Center), maxLines = 1)
        SentinelIconView(PlateArrow, 18.dp, SimpleGo.OnGold)
      }
    }
  }
}

@Composable
private fun PaneTitle(text: String) {
  Text(text, Modifier.fillMaxWidth(), style = sentinelTextStyle(28f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 34f / 28f, align = TextAlign.Center))
}

@Composable
private fun PaneText(text: String) {
  Text(text, Modifier.fillMaxWidth(), style = sentinelTextStyle(15f, SimpleGo.Secondary, lineHeight = 22f / 15f, align = TextAlign.Center))
}

@Composable
private fun StepRow(n: Int, title: String, text: String) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Box(Modifier.size(40.dp).simpleGoGlow(14.dp, SimpleGo.Gold.copy(alpha = 0.25f)).simpleGoDisc().border(2.dp, SimpleGo.Gold, CircleShape), contentAlignment = Alignment.Center) {
      Text(
        n.toString(),
        style = sentinelTextStyle(18f, SimpleGo.GoldLight, FontWeight.Bold, SpaceGrotesk, align = TextAlign.Center)
          .copy(shadow = Shadow(SimpleGo.Gold.copy(alpha = 0.8f), blurRadius = 20f))
      )
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = sentinelTextStyle(16f, SimpleGo.Text, FontWeight.SemiBold, lineHeight = 21f / 16f))
      Text(text, style = sentinelTextStyle(13f, SimpleGo.Secondary, lineHeight = 18f / 13f))
    }
  }
}

/**
 * The calculator opens as a circle from the plate (620 ms, cubic-bezier(.65, 0, .35, 1)) in the
 * light ground of its setup mode, then takes over; when it hands back, the circle closes into
 * the plate (520 ms) over the hint page, or over the done page after a new code was set.
 */
@Composable
private fun CodeChangeCircle() {
  val phase = SimpleGoCodeChange.phase.value
  val p = remember { Animatable(0f) }
  LaunchedEffect(phase) {
    when (phase) {
      SimpleGoCodeChange.Phase.OPENING -> {
        p.animateTo(1f, tween(620, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
        SimpleGoCodeChange.calculatorShown()
      }
      SimpleGoCodeChange.Phase.IN_CALCULATOR -> p.snapTo(1f)
      SimpleGoCodeChange.Phase.CLOSING -> {
        if (SimpleGoCodeChange.succeeded.value && SimpleGoSettingsNav.top == SimpleGoSettingsPage.CODE_HINT) {
          SimpleGoSettingsNav.stack.add(SimpleGoSettingsPage.CODE_DONE)
        }
        p.snapTo(1f)
        p.animateTo(0f, tween(520, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)))
        SimpleGoCodeChange.closed()
      }
      SimpleGoCodeChange.Phase.IDLE -> p.snapTo(0f)
    }
  }
  if (p.value <= 0f) return
  val centre = platePosition.value
  Box(
    Modifier
      .fillMaxSize()
      .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
      .drawBehind {
        val far = max(max(hypot(centre.x, centre.y), hypot(size.width - centre.x, centre.y)), max(hypot(centre.x, size.height - centre.y), hypot(size.width - centre.x, size.height - centre.y)))
        drawCircle(Color.White, radius = far * p.value, center = centre)
      }
  )
}

// Sheets

@Composable
private fun SheetLayer(bottomInset: Dp) {
  val sheet = SimpleGoSettingsNav.sheet.value
  val dim by animateFloatAsState(if (sheet != SimpleGoSettingsSheet.NONE) 1f else 0f, tween(220), label = "dim")
  if (dim > 0f) {
    Box(
      Modifier
        .fillMaxSize()
        .graphicsLayer { alpha = dim }
        .background(Color(0x99050506))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.NONE }
    )
  }
  val theme = remember { ChatController.appPrefs.currentTheme.state }.value
  val language = remember { ChatController.appPrefs.appLanguage.state }.value
  val setLanguage = rememberSimpleGoLanguageSetter()
  ChoiceSheet(
    sheet == SimpleGoSettingsSheet.THEME, bottomInset, stringResource(MR.strings.sx_settings_theme),
    ThemeMode.entries.map { it to themeLabel(it) }, themeMode(theme)
  ) { applyThemeMode(it) }
  ChoiceSheet(
    sheet == SimpleGoSettingsSheet.LANGUAGE, bottomInset, stringResource(MR.strings.sx_settings_language),
    listOf("de" to languageLabel("de"), "en" to languageLabel("en")), languageOf(language)
  ) { if (it != languageOf(language)) setLanguage(it) }
}

/**
 * A sheet of the design: it slides up 40 dp and fades in with the stage spring just above the dock,
 * a title and the options with a round mark; a choice closes it after 280 ms.
 */
@Composable
private fun <T> ChoiceSheet(open: Boolean, bottomInset: Dp, title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
  val p by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 1f, stiffness = 260f), label = "sheet")
  if (p <= 0.001f && !open) return
  var picked by remember(open) { mutableStateOf<T?>(null) }
  LaunchedEffect(picked) {
    val value = picked ?: return@LaunchedEffect
    delay(280)
    SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.NONE
    // After the sheet is closed: a new language recreates the activity, which would end this effect
    onPick(value)
  }
  val density = LocalDensity.current
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    Column(
      Modifier
        // Above the dock, which is drawn over every board (in the design it overlaps the dock's edge by 12 px)
        .padding(start = 12.dp, end = 12.dp, bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset + 12.dp)
        .fillMaxWidth()
        .graphicsLayer {
          translationY = (1f - p) * with(density) { 40.dp.toPx() }
          alpha = p.coerceIn(0f, 1f)
        }
        .clip(RoundedCornerShape(24.dp))
        .background(SimpleGo.Sheet)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        .padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Text(title, Modifier.fillMaxWidth(), style = sentinelTextStyle(20f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 26f / 20f, align = TextAlign.Center))
      Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SimpleGo.Surface)) {
        options.forEachIndexed { i, (value, label) ->
          if (i > 0) SettingsDivider(start = 16.dp)
          val on = (picked ?: selected) == value
          Row(
            Modifier
              .fillMaxWidth()
              .heightIn(min = 54.dp)
              .clickable(enabled = picked == null, role = Role.RadioButton) { picked = value }
              .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Text(label, Modifier.weight(1f), style = sentinelTextStyle(16f, SimpleGo.Text))
            RadioMark(on)
          }
        }
      }
    }
  }
}

@Composable
private fun RadioMark(on: Boolean) {
  val bg by animateColorAsState(if (on) SimpleGo.Gold else Color.Transparent, tween(200), label = "radioBg")
  val border by animateColorAsState(if (on) SimpleGo.Gold else RadioOff, tween(200), label = "radioBorder")
  val scale by animateFloatAsState(if (on) 1f else 0.4f, knobSpring(), label = "radioScale")
  val alpha by animateFloatAsState(if (on) 1f else 0f, tween(160), label = "radioAlpha")
  Box(
    Modifier
      .size(24.dp)
      .then(if (on) Modifier.simpleGoGlow(10.dp, SimpleGo.Gold.copy(alpha = 0.5f)) else Modifier)
      .clip(CircleShape)
      .background(bg)
      .border(2.dp, border, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    SentinelIconView(SimpleGoIcons.CheckSmall, 14.dp, SimpleGo.OnGold, Modifier.graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha })
  }
}

// Building blocks

/** A page: the title at 56 dp (with the back chevron on subpages), the content below, above the dock. */
@Composable
private fun PageColumn(bottomInset: Dp, title: String, back: (() -> Unit)?, topGap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
  Box(Modifier.fillMaxSize()) {
    Column(
      Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(bottom = SIMPLEGO_DOCK_HEIGHT + bottomInset)
    ) {
      Box(Modifier.fillMaxWidth().padding(top = sentinelTopPadding(56.dp)).height(44.dp), contentAlignment = Alignment.TopCenter) {
        Text(title, Modifier.fillMaxWidth().padding(horizontal = 60.dp), style = sentinelTextStyle(22f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk, lineHeight = 28f / 22f, align = TextAlign.Center), maxLines = 1)
      }
      Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = topGap, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        content = content
      )
    }
    if (back != null) BackButton(back)
  }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
  val description = stringResource(MR.strings.sx_settings_back)
  Box(
    Modifier
      .padding(start = 10.dp, top = sentinelTopPadding(48.dp))
      .size(44.dp)
      .clip(CircleShape)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center
  ) {
    SentinelIconView(SimpleGoIcons.BackChevron, 20.dp, SimpleGo.Gold)
  }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, Modifier.padding(start = 14.dp), style = sentinelTextStyle(12f, SimpleGo.Secondary, lineHeight = 16f / 12f, letterSpacing = androidx.compose.ui.unit.TextUnit(0.05f, androidx.compose.ui.unit.TextUnitType.Em)))
    SettingsCard(content)
  }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SimpleGo.Surface), content = content)
}

@Composable
private fun SettingsDivider(start: Dp = 58.dp) {
  Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(RowDivider))
}

@Composable
private fun RowIcon(icon: SentinelIcon) {
  Box(
    Modifier
      .size(34.dp)
      .simpleGoGlow(10.dp, SimpleGo.Gold.copy(alpha = 0.22f))
      .simpleGoDisc()
      .border(2.dp, SimpleGo.Gold, CircleShape),
    contentAlignment = Alignment.Center
  ) {
    GlowingLineIcon(icon, 18.dp, SimpleGo.GoldLight)
  }
}

@Composable
private fun SettingsRow(
  icon: SentinelIcon,
  title: String,
  value: String,
  valueColor: Color = SimpleGo.Secondary,
  chevron: Boolean = false,
  valueIcon: SentinelIcon? = null,
  onClick: (() -> Unit)? = null,
) {
  val color by animateColorAsState(valueColor, tween(300), label = "rowValue")
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
      .padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    RowIcon(icon)
    Text(title, Modifier.weight(1f).padding(vertical = 8.dp), style = sentinelTextStyle(16f, SimpleGo.Text))
    if (value.isNotEmpty() || valueIcon != null) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (valueIcon != null) SentinelIconView(valueIcon, 14.dp, SimpleGo.Gold)
        Text(value, style = sentinelTextStyle(15f, color), maxLines = 1)
      }
    }
    if (chevron) SentinelIconView(SimpleGoIcons.RowChevron, 14.dp, Chevron)
  }
}

@Composable
private fun SwitchRow(icon: SentinelIcon, title: String, on: Boolean, onToggle: () -> Unit) {
  val bg by animateColorAsState(if (on) SimpleGo.Gold else SwitchOff, tween(220), label = "switchBg")
  val x by animateDpAsState(if (on) 20.dp else 0.dp, knobSpring(), label = "switchKnob")
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .clickable(role = Role.Switch, onClick = onToggle)
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    RowIcon(icon)
    Text(title, Modifier.weight(1f), style = sentinelTextStyle(16f, SimpleGo.Text, lineHeight = 20f / 16f))
    Box(Modifier.size(51.dp, 31.dp).clip(RoundedCornerShape(16.dp)).background(bg)) {
      Box(
        Modifier
          .padding(start = 2.dp + x, top = 2.dp)
          .size(27.dp)
          .simpleGoGlow(6.dp, Color.Black.copy(alpha = 0.35f))
          .clip(CircleShape)
          .background(SimpleGo.Text)
      )
    }
  }
}
