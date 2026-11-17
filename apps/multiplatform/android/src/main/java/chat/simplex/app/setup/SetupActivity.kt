package chat.simplex.app.setup

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.app.R
import chat.simplex.app.TAG
import chat.simplex.app.setup.SetupSession.CalculatorStep
import chat.simplex.app.setup.SetupSession.Page
import chat.simplex.app.unlock.Unlock
import chat.simplex.common.platform.Log
import chat.simplex.common.views.mkValidName
import kotlinx.coroutines.launch

/**
 * The setup assistant, started with the activation code in the calculator, in the approved
 * design (.sentinelx/design/setup). Its pages follow [SetupSession]; the personal code is typed
 * in the calculator in setup mode, never here. Back goes one page back. Nothing is stored before
 * the commit point after the confirmation. Always dark, independent of the system mode.
 */
class SetupActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Recreated after the setup was dropped (lock, process death), or the setup is already done
    if (!SetupSession.active || (Unlock.store.hasCode() && !SetupSession.committed)) {
      finish()
      return
    }
    // The name and the setup state are not for screenshots or the recents screen
    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    enableEdgeToEdge(SystemBarStyle.dark(AndroidColor.TRANSPARENT), SystemBarStyle.dark(AndroidColor.TRANSPARENT))
    setContent {
      MaterialTheme(colors = darkColors(primary = SetupColors.Gold, background = SetupColors.Background, surface = SetupColors.Card)) {
        SetupLocale {
          SetupView(
            openCalculator = ::openCalculator,
            commit = { commitSetup(applicationContext) },
            leave = ::leave,
            start = ::start
          )
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    if (!SetupSession.active) return
    processEnteredCode()
  }

  // The calculator is the task root below this activity
  private fun openCalculator(step: CalculatorStep) {
    SetupSession.askCalculator(step)
    finish()
  }

  private fun processEnteredCode() {
    val (step, code) = SetupSession.takeEnteredCode() ?: return
    when (step) {
      // The calculator returns a first entry only if it is weak, see Unlock.setupCodeEntered
      CalculatorStep.SET -> when (SetupCode.checkFirst(code) { false }) {
        FirstEntry.WEAK -> {
          SetupSession.setFirstCode(code)
          SetupSession.page.value = Page.WEAK_CODE
        }
        else -> {
          SetupSession.acceptFirstCode(applicationContext, code) {}
          openCalculator(CalculatorStep.CONFIRM)
        }
      }
      CalculatorStep.CONFIRM -> {
        SetupSession.page.value = Page.WORKING
        val context = applicationContext
        SetupSession.scope.launch {
          val isActivationCode = SetupSession.firstIsActivationCode()
          if (!SetupSession.active) return@launch
          val first = SetupSession.firstCode()
          when {
            isActivationCode -> SetupSession.activationCodeChosen()
            first != null && SetupCode.matches(first, code) -> commitSetup(context)
            else -> SetupSession.page.value = Page.MISMATCH
          }
        }
      }
      CalculatorStep.NONE -> {}
    }
  }

  /** Leaves the setup before the commit point: nothing was stored. */
  private fun leave() {
    SetupSession.clear()
    finish()
  }

  /**
   * The button on the finish page: the setup is done, the messenger opens unlocked on top of
   * the calculator, without the detour through the calculator. It locks as always when the app
   * is left or the screen turns off.
   */
  private fun start() {
    val committed = SetupSession.committed
    SetupSession.clear()
    if (committed) Unlock.openMessenger(this)
    finish()
  }
}

/** The commit point ([SetupCommit]): from here the setup counts as done. */
private fun commitSetup(context: Context) {
  val code = SetupSession.firstCode() ?: return
  val name = SetupSession.name.value
  SetupSession.page.value = Page.WORKING
  SetupSession.scope.launch {
    val ok = try {
      SetupCommit.run(context, name, code)
    } catch (e: Exception) {
      Log.e(TAG, "SetupActivity: setup not completed: ${e.javaClass.simpleName}")
      false
    }
    if (ok) {
      SetupSession.committed = true
      SetupSession.page.value = if (SetupNotifications.shouldAsk(context)) Page.NOTIFICATIONS else Page.FINISH
    } else {
      SetupSession.page.value = Page.ERROR
    }
  }
}

@Composable
private fun SetupView(
  openCalculator: (CalculatorStep) -> Unit,
  commit: () -> Unit,
  leave: () -> Unit,
  start: () -> Unit
) {
  val page = SetupSession.page.value

  fun back() {
    SetupSession.page.value = when (page) {
      Page.WELCOME -> return leave()
      Page.PROTECTION -> Page.WELCOME
      Page.NAME -> Page.PROTECTION
      Page.CODE -> Page.NAME
      Page.WEAK_CODE, Page.MISMATCH, Page.ACTIVATION_CODE -> Page.CODE
      // After the commit point: as "Später in den Einstellungen"
      Page.NOTIFICATIONS -> Page.FINISH
      Page.FINISH -> return start()
      Page.WORKING, Page.ERROR -> return
    }
  }
  BackHandler { back() }

  when (page) {
    Page.WELCOME -> WelcomePage()
    Page.PROTECTION -> ProtectionPage(::back)
    Page.NAME -> NamePage(::back)
    Page.CODE -> CodePage(::back) { openCalculator(CalculatorStep.SET) }
    Page.WEAK_CODE -> WeakCodePage(openCalculator)
    Page.MISMATCH -> MessagePage(
      SetupIcons.Shield,
      setupString(R.string.setup_mismatch_title),
      setupString(R.string.setup_mismatch_text),
      primary = setupString(R.string.setup_mismatch_retry),
      onPrimary = { openCalculator(CalculatorStep.CONFIRM) },
      secondary = setupString(R.string.setup_mismatch_new_code),
      onSecondary = { openCalculator(CalculatorStep.SET) }
    )
    Page.ACTIVATION_CODE -> MessagePage(
      SetupIcons.Key,
      setupString(R.string.setup_activation_title),
      setupString(R.string.setup_activation_text),
      primary = setupString(R.string.setup_activation_button),
      onPrimary = { openCalculator(CalculatorStep.SET) }
    )
    Page.WORKING -> SetupScreen(primary = null, onPrimary = {}, gap = 0.dp) {
      CircularProgressIndicator(Modifier.size(32.dp), color = SetupColors.Gold, strokeWidth = 3.dp)
    }
    Page.NOTIFICATIONS -> NotificationsPage { SetupSession.page.value = Page.FINISH }
    Page.FINISH -> FinishPage(start)
    Page.ERROR -> MessagePage(
      SetupIcons.Shield,
      setupString(R.string.setup_error_title),
      setupString(R.string.setup_error_text),
      primary = setupString(R.string.setup_try_again),
      onPrimary = commit
    )
  }
}

/** Schwach.dc.html: the first code is short. */
@Composable
private fun WeakCodePage(openCalculator: (CalculatorStep) -> Unit) {
  SetupScreen(
    primary = setupString(R.string.setup_weak_longer),
    onPrimary = { openCalculator(CalculatorStep.SET) },
    gap = 28.dp
  ) {
    CircleTile(SetupIcons.Shield, 88.dp, 40.dp)
    TitleBlock(setupString(R.string.setup_weak_title), setupString(R.string.setup_weak_text), 30, 10.dp)
    Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      StrengthBar(CodeStrength.WEAK.bar, SetupColors.Warning, SetupColors.DigitTile)
      val label = buildAnnotatedString {
        append(setupString(R.string.setup_strength_label))
        append(" ")
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = SetupColors.Warning)) {
          append(setupString(R.string.setup_strength_weak))
        }
      }
      Text(label, style = setupTextStyle(14, SetupColors.Secondary))
    }
    SecondaryPill(setupString(R.string.setup_weak_use_anyway)) { openCalculator(CalculatorStep.CONFIRM) }
  }
}

/**
 * The layout of the code messages, as Schwach.dc.html: centred icon, title, one line, the
 * primary button at the bottom and, if there is a second choice, a secondary pill in the content.
 */
@Composable
private fun MessagePage(
  icon: SetupIcon,
  title: String,
  text: String,
  primary: String,
  onPrimary: () -> Unit,
  secondary: String? = null,
  onSecondary: () -> Unit = {}
) {
  SetupScreen(primary = primary, onPrimary = onPrimary, gap = 28.dp) {
    CircleTile(icon, 88.dp, 40.dp)
    TitleBlock(title, text, 30, 10.dp)
    if (secondary != null) SecondaryPill(secondary, onSecondary)
  }
}

/** Main.dc.html */
@Composable
private fun WelcomePage() {
  SetupScreen(
    primary = setupString(R.string.setup_welcome_button),
    onPrimary = { SetupSession.page.value = Page.PROTECTION },
    gap = 40.dp
  ) {
    SetupGlobe()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text("SENTINEL X", style = setupTextStyle(15, SetupColors.Gold, FontWeight.SemiBold, family = SetupHeadingFont, letterSpacing = 4.sp))
      Text(setupString(R.string.setup_welcome_title), style = setupTextStyle(34, SetupColors.Text, FontWeight.SemiBold, 1.15f, SetupHeadingFont))
      Text(
        setupString(R.string.setup_welcome_text),
        Modifier.widthIn(max = 300.dp),
        style = setupTextStyle(17, SetupColors.Secondary, lineHeight = 1.5f)
      )
    }
  }
}

/** Schutz.dc.html */
@Composable
private fun ProtectionPage(back: () -> Unit) {
  SetupScreen(
    primary = setupString(R.string.setup_protection_button),
    onPrimary = { SetupSession.page.value = Page.NAME },
    onBack = back,
    gap = 22.dp
  ) {
    TitleBlock(setupString(R.string.setup_protection_title), setupString(R.string.setup_protection_text), 28, 8.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      ProtectionCard(SetupIcons.Calculator, R.string.setup_protection_calculator_title, R.string.setup_protection_calculator_text)
      ProtectionCard(SetupIcons.Key, R.string.setup_protection_code_title, R.string.setup_protection_code_text)
      ProtectionCard(SetupIcons.Lock, R.string.setup_protection_lock_title, R.string.setup_protection_lock_text)
      ProtectionCard(SetupIcons.Globe, R.string.setup_protection_network_title, R.string.setup_protection_network_text)
    }
  }
}

@Composable
private fun ProtectionCard(icon: SetupIcon, title: Int, text: Int) {
  Row(
    Modifier
      .fillMaxWidth()
      .background(SetupColors.Card, RoundedCornerShape(18.dp))
      .padding(horizontal = 16.dp, vertical = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(Modifier.size(44.dp).background(SetupColors.IconTile, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
      SetupIconView(icon, 22.dp, SetupColors.Gold)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(setupString(title), style = setupTextStyle(16, SetupColors.Text, FontWeight.SemiBold, align = TextAlign.Start))
      Text(setupString(text), style = setupTextStyle(14, SetupColors.Secondary, lineHeight = 1.4f, align = TextAlign.Start))
    }
  }
}

/** Name.dc.html */
@Composable
private fun NamePage(back: () -> Unit) {
  val name = SetupSession.name.value.trim()
  val valid = name.isNotEmpty() && mkValidName(name) == name
  val next = {
    if (valid) {
      SetupSession.name.value = name
      SetupSession.page.value = Page.CODE
    }
  }
  SetupScreen(
    primary = setupString(R.string.setup_continue),
    onPrimary = next,
    primaryEnabled = valid,
    onBack = back,
    gap = 32.dp
  ) {
    CircleTile(SetupIcons.Chats, 112.dp, 56.dp)
    TitleBlock(setupString(R.string.setup_name_title), setupString(R.string.setup_name_text), 30, 10.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(setupString(R.string.setup_name_label), style = setupTextStyle(13, SetupColors.Hint))
      val shape = RoundedCornerShape(16.dp)
      BasicTextField(
        value = SetupSession.name.value,
        onValueChange = { SetupSession.name.value = it },
        singleLine = true,
        textStyle = setupTextStyle(18, SetupColors.Text),
        cursorBrush = SolidColor(SetupColors.Gold),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { next() }),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
          Box(
            Modifier
              .fillMaxWidth()
              .height(58.dp)
              .background(SetupColors.Card, shape)
              .border(1.5.dp, SetupColors.Gold, shape)
              .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
          ) {
            Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) { inner() }
          }
        }
      )
      if (name.isNotEmpty() && !valid) {
        Text(setupString(R.string.setup_name_invalid), style = setupTextStyle(13, SetupColors.Warning, lineHeight = 1.4f))
      }
    }
  }
}

/** CodeIntro.dc.html */
@Composable
private fun CodePage(back: () -> Unit, openCalculator: () -> Unit) {
  SetupScreen(
    primary = setupString(R.string.setup_code_button),
    onPrimary = openCalculator,
    onBack = back,
    gap = 24.dp
  ) {
    TitleBlock(setupString(R.string.setup_code_title), setupString(R.string.setup_code_text), 30, 8.dp)
    Column(
      Modifier
        .fillMaxWidth()
        .background(SetupColors.Card, RoundedCornerShape(20.dp))
        .padding(horizontal = 18.dp, vertical = 20.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Text(setupString(R.string.setup_code_example), Modifier.padding(bottom = 6.dp), style = setupTextStyle(13, SetupColors.Hint))
      DigitTiles("4829")
      ExampleOperator("+")
      DigitTiles("3051")
      ExampleOperator("=")
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      CodeHint(R.string.setup_code_hint_digits)
      CodeHint(R.string.setup_code_hint_activation)
    }
  }
}

@Composable
private fun DigitTiles(digits: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    for (d in digits) {
      Box(Modifier.size(34.dp, 42.dp).background(SetupColors.DigitTile, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
        Text(d.toString(), style = setupTextStyle(21, SetupColors.Text, FontWeight.Medium))
      }
    }
  }
}

@Composable
private fun ExampleOperator(op: String) {
  Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) {
    Text(op, style = setupTextStyle(26, SetupColors.Gold, FontWeight.SemiBold))
  }
}

@Composable
private fun CodeHint(text: Int) {
  Row(
    Modifier
      .fillMaxWidth()
      .height(48.dp)
      .background(SetupColors.Card, RoundedCornerShape(14.dp)),
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically
  ) {
    SetupIconView(SetupIcons.Check, 18.dp, SetupColors.Gold)
    Text(setupString(text), style = setupTextStyle(15, SetupColors.Text))
  }
}

/** Fertig.dc.html */
@Composable
private fun FinishPage(start: () -> Unit) {
  SetupScreen(
    primary = setupString(R.string.setup_finish_button),
    onPrimary = start,
    gap = 28.dp
  ) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      SetupDoneCheck()
      TitleBlock(setupString(R.string.setup_finish_title, SetupSession.name.value), setupString(R.string.setup_finish_text), 32, 8.dp)
    }
    Column(
      Modifier
        .fillMaxWidth()
        .background(SetupColors.Card, RoundedCornerShape(20.dp))
        .padding(horizontal = 18.dp, vertical = 6.dp)
    ) {
      FinishRow(SetupIcons.CalculatorSmall, R.string.setup_finish_open, divider = true)
      FinishRow(SetupIcons.Lock, R.string.setup_finish_close, divider = true)
      FinishRow(SetupIcons.Bulb, R.string.setup_finish_remember, divider = false)
    }
  }
}

@Composable
private fun FinishRow(icon: SetupIcon, text: Int, divider: Boolean) {
  Row(
    Modifier.fillMaxWidth().padding(vertical = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    SetupIconView(icon, 24.dp, SetupColors.Gold)
    Text(setupString(text), Modifier.weight(1f), style = setupTextStyle(15, SetupColors.Text, lineHeight = 1.4f, align = TextAlign.Start))
  }
  if (divider) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(SetupColors.Divider))
  }
}
