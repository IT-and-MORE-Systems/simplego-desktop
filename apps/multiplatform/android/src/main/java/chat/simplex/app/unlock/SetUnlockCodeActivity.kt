package chat.simplex.app.unlock

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import chat.simplex.app.R
import chat.simplex.app.TAG
import chat.simplex.common.platform.Log
import chat.simplex.common.ui.theme.SentinelGold
import chat.simplex.common.ui.theme.SentinelOnGold
import chat.simplex.common.ui.theme.SimpleXTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormatSymbols

/**
 * First start, confirmation step: the user typed a calculation in the code format and "=" in
 * the calculator, and types it here again. On a match only its Argon2id hash is stored and the
 * messenger starts unlocked with its own onboarding; on a mismatch nothing is stored.
 * A separate screen, to be replaced by the setup assistant.
 */
class SetUnlockCodeActivity : ComponentActivity() {
  // The calculation from the calculator, in memory only; never shown
  private var code: String? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    code = Unlock.takeSetupCode()
    // Recreated without the calculation (for example after process death), or a code exists already
    if (code == null || Unlock.store.hasCode()) {
      finish()
      return
    }
    // The code is typed here: no screenshots, no recents snapshot
    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    setContent {
      SimpleXTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
          ConfirmUnlockCodeView(matches = ::matches, save = ::save, cancel = ::finish)
        }
      }
    }
  }

  private fun matches(input: String): Boolean {
    val symbols = DecimalFormatSymbols.getInstance()
    return UnlockCode.normalize(input, symbols.groupingSeparator, symbols.decimalSeparator) == code
  }

  private fun save(done: (Boolean) -> Unit) {
    val c = code ?: return done(false)
    lifecycleScope.launch {
      val ok = withContext(Dispatchers.Default) {
        try {
          Unlock.store.setCode(c)
          true
        } catch (e: Exception) {
          Log.e(TAG, "SetUnlockCodeActivity: cannot store the code: ${e.javaClass.simpleName}")
          false
        }
      }
      done(ok)
      if (ok) {
        code = null
        Unlock.openMessenger(this@SetUnlockCodeActivity)
        finish()
      }
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    code = null
  }
}

@Composable
private fun ConfirmUnlockCodeView(matches: (String) -> Boolean, save: ((Boolean) -> Unit) -> Unit, cancel: () -> Unit) {
  // Not saveable: the code must not go into the saved instance state
  var input by remember { mutableStateOf("") }
  var error by remember { mutableStateOf<Int?>(null) }
  var saving by remember { mutableStateOf(false) }

  fun confirm() {
    if (!matches(input)) {
      input = ""
      error = R.string.unlock_setup_mismatch
      return
    }
    error = null
    saving = true
    save { ok ->
      if (!ok) {
        saving = false
        error = R.string.unlock_setup_failed
      }
    }
  }

  Column(
    Modifier
      .fillMaxSize()
      .systemBarsPadding()
      .imePadding()
      .verticalScroll(rememberScrollState())
      .padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    Text(stringResource(R.string.unlock_setup_title), style = MaterialTheme.typography.h5)
    Text(stringResource(R.string.unlock_setup_text))
    OutlinedTextField(
      value = input,
      onValueChange = { input = it; error = null },
      label = { Text(stringResource(R.string.unlock_setup_code)) },
      singleLine = true,
      enabled = !saving,
      visualTransformation = PasswordVisualTransformation(),
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
      modifier = Modifier.fillMaxWidth()
    )
    val e = error
    if (e != null) {
      Text(stringResource(e), color = MaterialTheme.colors.error)
    }
    Button(
      onClick = { confirm() },
      enabled = !saving && input.isNotBlank(),
      modifier = Modifier.fillMaxWidth(),
      colors = ButtonDefaults.buttonColors(backgroundColor = SentinelGold, contentColor = SentinelOnGold)
    ) {
      Text(stringResource(R.string.unlock_setup_save))
    }
    TextButton(
      onClick = cancel,
      enabled = !saving,
      modifier = Modifier.fillMaxWidth()
    ) {
      Text(stringResource(R.string.unlock_setup_cancel))
    }
    if (saving) {
      LinearProgressIndicator(Modifier.fillMaxWidth())
    }
  }
}
