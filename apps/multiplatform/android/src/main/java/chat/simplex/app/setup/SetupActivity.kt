package chat.simplex.app.setup

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import chat.simplex.app.R
import chat.simplex.app.TAG
import chat.simplex.app.setup.SetupSession.CalculatorStep
import chat.simplex.app.setup.SetupSession.Dialog
import chat.simplex.app.setup.SetupSession.Page
import chat.simplex.app.unlock.Activation
import chat.simplex.app.unlock.Unlock
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.rememberLauncherForResult
import chat.simplex.common.ui.theme.SentinelGold
import chat.simplex.common.ui.theme.SentinelOnGold
import chat.simplex.common.ui.theme.SimpleXTheme
import chat.simplex.common.views.mkValidName
import kotlinx.coroutines.*

/**
 * The setup assistant, started with the activation code in the calculator. Its pages follow
 * [SetupSession]; the personal code is typed in the calculator in setup mode, never here.
 * Back goes one page back. Nothing is stored before the commit point after the confirmation.
 */
class SetupActivity : ComponentActivity() {
  private val systemCalculator = mutableStateOf<Boolean?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Recreated after the setup was dropped (lock, process death), or the setup is already done
    if (!SetupSession.active || (Unlock.store.hasCode() && !SetupSession.committed)) {
      finish()
      return
    }
    // The name and the setup state are not for screenshots or the recents screen
    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    systemCalculator.value = systemCalculatorEnabled()
    setContent {
      SimpleXTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
          SetupView(
            systemCalculator = systemCalculator,
            refreshSystemCalculator = { systemCalculator.value = systemCalculatorEnabled() },
            openCalculator = ::openCalculator,
            commit = ::commit,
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
    systemCalculator.value = systemCalculatorEnabled()
    processEnteredCode()
  }

  /** null: not installed (or not visible), true: enabled, false: disabled. */
  private fun systemCalculatorEnabled(): Boolean? {
    val pm = packageManager
    val info = try {
      pm.getApplicationInfo(SYSTEM_CALCULATOR, PackageManager.MATCH_DISABLED_COMPONENTS)
    } catch (e: PackageManager.NameNotFoundException) {
      return null
    }
    return try {
      when (pm.getApplicationEnabledSetting(SYSTEM_CALCULATOR)) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> info.enabled
        else -> false
      }
    } catch (e: IllegalArgumentException) {
      null
    }
  }

  // The calculator is the task root below this activity
  private fun openCalculator(step: CalculatorStep) {
    SetupSession.askCalculator(step)
    finish()
  }

  private fun processEnteredCode() {
    val (step, code) = SetupSession.takeEnteredCode() ?: return
    when (step) {
      CalculatorStep.SET -> {
        SetupSession.page.value = Page.CODE
        SetupSession.busy.value = true
        lifecycleScope.launch {
          // Argon2id: never on the main thread
          val isActivationCode = withContext(Dispatchers.Default) {
            try {
              Activation.store(applicationContext).verify(code)
            } catch (e: Exception) {
              false
            }
          }
          SetupSession.busy.value = false
          when (SetupCode.checkFirst(code) { isActivationCode }) {
            FirstEntry.ACTIVATION_CODE -> SetupSession.activationCodeChosen.value = true
            FirstEntry.WEAK -> {
              SetupSession.setFirstCode(code)
              SetupSession.dialog.value = Dialog.WEAK_CODE
            }
            FirstEntry.OK -> {
              SetupSession.setFirstCode(code)
              SetupSession.page.value = Page.CONFIRM
            }
          }
        }
      }
      CalculatorStep.CONFIRM -> {
        SetupSession.page.value = Page.CONFIRM
        val first = SetupSession.firstCode()
        if (first != null && SetupCode.matches(first, code)) {
          commit()
        } else {
          SetupSession.dialog.value = Dialog.MISMATCH
        }
      }
      CalculatorStep.NONE -> {}
    }
  }

  /** The commit point ([SetupCommit]): from here the setup counts as done. */
  private fun commit() {
    val code = SetupSession.firstCode() ?: return
    val name = SetupSession.name.value
    val context = applicationContext
    SetupSession.busy.value = true
    // Not bound to this activity: once started, the commit is not cut off by a lock
    commitScope.launch {
      val ok = try {
        SetupCommit.run(context, name, code)
      } catch (e: Exception) {
        Log.e(TAG, "SetupActivity: setup not completed: ${e.javaClass.simpleName}")
        false
      }
      SetupSession.busy.value = false
      if (ok) {
        SetupSession.committed = true
        SetupSession.page.value = Page.FINISH
      } else {
        SetupSession.page.value = Page.ERROR
      }
    }
  }

  /** Leaves the setup before the commit point: nothing was stored. */
  private fun leave() {
    SetupSession.clear()
    finish()
  }

  /** "Start" on the finish page: back to the calculator in normal mode, no automatic unlock. */
  private fun start() {
    SetupSession.clear()
    finish()
  }

  companion object {
    const val SYSTEM_CALCULATOR = "com.android.calculator2"
    private val commitScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  }
}

@Composable
private fun SetupView(
  systemCalculator: State<Boolean?>,
  refreshSystemCalculator: () -> Unit,
  openCalculator: (CalculatorStep) -> Unit,
  commit: () -> Unit,
  leave: () -> Unit,
  start: () -> Unit
) {
  val page = SetupSession.page.value
  val busy = SetupSession.busy.value

  fun back() {
    if (busy) return
    SetupSession.page.value = when (page) {
      Page.WELCOME -> return leave()
      Page.PROTECTION -> Page.WELCOME
      Page.NAME -> Page.PROTECTION
      Page.SYSTEM_CALCULATOR -> Page.NAME
      Page.CODE -> if (SetupSession.showSystemCalculatorPage) Page.SYSTEM_CALCULATOR else Page.NAME
      Page.CONFIRM -> Page.CODE
      Page.FINISH -> return start()
      Page.ERROR -> return
    }
  }
  BackHandler { back() }

  when (page) {
    Page.WELCOME -> SetupPage(
      title = stringResource(R.string.setup_welcome_title),
      primary = stringResource(R.string.setup_continue),
      onPrimary = { SetupSession.page.value = Page.PROTECTION },
      // The logo file: res/drawable-nodpi/sentinel_logo.png, see SentinelLogoImage
      top = { SentinelLogoImage(Modifier.align(Alignment.CenterHorizontally).size(200.dp)) }
    ) {
      Text(stringResource(R.string.setup_welcome_text), style = MaterialTheme.typography.body1)
    }

    Page.PROTECTION -> SetupPage(
      title = stringResource(R.string.setup_protection_title),
      primary = stringResource(R.string.setup_continue),
      onPrimary = { SetupSession.page.value = Page.NAME }
    ) {
      Points(R.string.setup_protection_1, R.string.setup_protection_2, R.string.setup_protection_3, R.string.setup_protection_4)
    }

    Page.NAME -> {
      val name = SetupSession.name.value.trim()
      val valid = name.isNotEmpty() && mkValidName(name) == name
      SetupPage(
        title = stringResource(R.string.setup_name_title),
        primary = stringResource(R.string.setup_continue),
        primaryEnabled = valid,
        onPrimary = {
          SetupSession.name.value = name
          SetupSession.showSystemCalculatorPage = systemCalculator.value == true
          SetupSession.page.value = if (SetupSession.showSystemCalculatorPage) Page.SYSTEM_CALCULATOR else Page.CODE
        }
      ) {
        Text(stringResource(R.string.setup_name_hint), style = MaterialTheme.typography.body1)
        OutlinedTextField(
          value = SetupSession.name.value,
          onValueChange = { SetupSession.name.value = it },
          singleLine = true,
          isError = name.isNotEmpty() && !valid,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done),
          modifier = Modifier.fillMaxWidth()
        )
        if (name.isNotEmpty() && !valid) {
          Text(stringResource(R.string.setup_name_invalid), color = MaterialTheme.colors.error)
        }
      }
    }

    Page.SYSTEM_CALCULATOR -> {
      val launcher = rememberLauncherForResult(ActivityResultContracts.StartActivityForResult()) { refreshSystemCalculator() }
      val enabled = systemCalculator.value
      SetupPage(
        title = stringResource(R.string.setup_system_calculator_title),
        primary = stringResource(if (enabled == true) R.string.setup_system_calculator_open_settings else R.string.setup_continue),
        onPrimary = {
          if (enabled == true) {
            try {
              launcher.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", SetupActivity.SYSTEM_CALCULATOR, null)))
            } catch (e: Exception) {
              Log.e(TAG, "SetupActivity: cannot open the app info: ${e.javaClass.simpleName}")
            }
          } else {
            SetupSession.page.value = Page.CODE
          }
        },
        secondary = if (enabled == true) stringResource(R.string.setup_skip) else null,
        onSecondary = { SetupSession.page.value = Page.CODE }
      ) {
        Text(stringResource(R.string.setup_system_calculator_text), style = MaterialTheme.typography.body1)
        if (enabled == true) {
          Text(stringResource(R.string.setup_system_calculator_instruction), style = MaterialTheme.typography.body1, fontWeight = FontWeight.Medium)
        }
        Text(
          stringResource(if (enabled == true) R.string.setup_system_calculator_enabled else R.string.setup_system_calculator_disabled),
          style = MaterialTheme.typography.body2,
          color = MaterialTheme.colors.secondary
        )
      }
    }

    Page.CODE -> SetupPage(
      title = stringResource(R.string.setup_code_title),
      primary = stringResource(R.string.setup_code_button),
      onPrimary = { openCalculator(CalculatorStep.SET) }
    ) {
      Text(stringResource(R.string.setup_code_text), style = MaterialTheme.typography.body1)
      if (SetupSession.activationCodeChosen.value) {
        Text(stringResource(R.string.setup_code_is_activation_code), color = MaterialTheme.colors.error)
      }
    }

    Page.CONFIRM -> SetupPage(
      title = stringResource(R.string.setup_confirm_title),
      primary = stringResource(R.string.setup_confirm_button),
      onPrimary = { openCalculator(CalculatorStep.CONFIRM) }
    ) {
      Text(stringResource(R.string.setup_confirm_text), style = MaterialTheme.typography.body1)
    }

    Page.FINISH -> SetupPage(
      title = stringResource(R.string.setup_finish_title),
      primary = stringResource(R.string.setup_finish_start),
      onPrimary = start
    ) {
      Points(R.string.setup_finish_1, R.string.setup_finish_2, R.string.setup_finish_3, R.string.setup_finish_4)
    }

    Page.ERROR -> SetupPage(
      title = stringResource(R.string.setup_error_title),
      primary = stringResource(R.string.setup_try_again),
      onPrimary = commit
    ) {
      Text(stringResource(R.string.setup_error_text), style = MaterialTheme.typography.body1)
    }
  }

  when (SetupSession.dialog.value) {
    Dialog.WEAK_CODE -> AlertDialog(
      onDismissRequest = {},
      title = { Text(stringResource(R.string.setup_code_weak_title)) },
      text = { Text(stringResource(R.string.setup_code_weak_text)) },
      confirmButton = {
        TextButton({
          SetupSession.dialog.value = null
          SetupSession.page.value = Page.CONFIRM
        }) { Text(stringResource(R.string.setup_code_use_anyway)) }
      },
      dismissButton = {
        TextButton({ openCalculator(CalculatorStep.SET) }) { Text(stringResource(R.string.setup_code_change)) }
      }
    )
    Dialog.MISMATCH -> AlertDialog(
      onDismissRequest = {},
      text = { Text(stringResource(R.string.setup_confirm_mismatch)) },
      confirmButton = {
        TextButton({ openCalculator(CalculatorStep.CONFIRM) }) { Text(stringResource(R.string.setup_try_again)) }
      },
      dismissButton = {
        TextButton({
          SetupSession.page.value = Page.CODE
          openCalculator(CalculatorStep.SET)
        }) { Text(stringResource(R.string.setup_confirm_new_code)) }
      }
    )
    null -> {}
  }
}

@Composable
private fun SetupPage(
  title: String,
  primary: String,
  onPrimary: () -> Unit,
  primaryEnabled: Boolean = true,
  secondary: String? = null,
  onSecondary: () -> Unit = {},
  top: @Composable ColumnScope.() -> Unit = {},
  content: @Composable ColumnScope.() -> Unit
) {
  val busy = SetupSession.busy.value
  Column(
    Modifier
      .fillMaxSize()
      .systemBarsPadding()
      .imePadding()
      .padding(horizontal = 24.dp, vertical = 16.dp)
  ) {
    Column(
      Modifier.weight(1f).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      Spacer(Modifier.height(24.dp))
      top()
      Text(title, style = MaterialTheme.typography.h4, fontWeight = FontWeight.Bold, color = MaterialTheme.colors.onBackground)
      content()
    }
    if (busy) {
      LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 16.dp), color = SentinelGold)
    }
    Button(
      onClick = onPrimary,
      enabled = primaryEnabled && !busy,
      modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
      colors = ButtonDefaults.buttonColors(backgroundColor = SentinelGold, contentColor = SentinelOnGold)
    ) {
      Text(primary, fontWeight = FontWeight.Medium)
    }
    if (secondary != null) {
      TextButton(onClick = onSecondary, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text(secondary)
      }
    }
  }
}

@Composable
private fun Points(vararg texts: Int) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    for (t in texts) {
      Row {
        Box(Modifier.padding(top = 8.dp, end = 12.dp).size(6.dp).background(MaterialTheme.colors.primary, CircleShape))
        Text(stringResource(t), style = MaterialTheme.typography.body1)
      }
    }
  }
}
