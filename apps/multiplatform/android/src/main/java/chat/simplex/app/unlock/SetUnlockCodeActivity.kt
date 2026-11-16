package chat.simplex.app.unlock

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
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
import chat.simplex.common.ui.theme.SimpleXTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormatSymbols

/**
 * First start: the user enters the unlock code twice; only its Argon2id hash is stored.
 * Then the messenger starts unlocked with its own onboarding.
 * A separate screen, to be replaced by the setup assistant.
 */
class SetUnlockCodeActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Unlock.store.hasCode()) {
      finish()
      return
    }
    // The code is typed here: no screenshots, no recents snapshot
    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    // Until a code is set, back leaves the app instead of showing the calculator
    onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
      override fun handleOnBackPressed() {
        moveTaskToBack(true)
      }
    })
    setContent {
      SimpleXTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
          SetUnlockCodeView(::save)
        }
      }
    }
  }

  private fun save(code: String, done: (Boolean) -> Unit) {
    lifecycleScope.launch {
      val ok = withContext(Dispatchers.Default) {
        try {
          Unlock.store.setCode(code)
          true
        } catch (e: Exception) {
          Log.e(TAG, "SetUnlockCodeActivity: cannot store the code: ${e.javaClass.simpleName}")
          false
        }
      }
      done(ok)
      if (ok) {
        Unlock.openMessenger(this@SetUnlockCodeActivity)
        finish()
      }
    }
  }
}

@Composable
private fun SetUnlockCodeView(save: (String, (Boolean) -> Unit) -> Unit) {
  // Not saveable: the code must not go into the saved instance state
  var first by remember { mutableStateOf("") }
  var second by remember { mutableStateOf("") }
  var error by remember { mutableStateOf<Int?>(null) }
  var saving by remember { mutableStateOf(false) }
  val symbols = remember { DecimalFormatSymbols.getInstance() }
  fun normalize(s: String) = UnlockCode.normalize(s, symbols.groupingSeparator, symbols.decimalSeparator)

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
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Next)
    OutlinedTextField(
      value = first,
      onValueChange = { first = it; error = null },
      label = { Text(stringResource(R.string.unlock_setup_code)) },
      singleLine = true,
      enabled = !saving,
      visualTransformation = PasswordVisualTransformation(),
      keyboardOptions = keyboard,
      modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
      value = second,
      onValueChange = { second = it; error = null },
      label = { Text(stringResource(R.string.unlock_setup_repeat)) },
      singleLine = true,
      enabled = !saving,
      visualTransformation = PasswordVisualTransformation(),
      keyboardOptions = keyboard.copy(imeAction = ImeAction.Done),
      modifier = Modifier.fillMaxWidth()
    )
    val e = error
    if (e != null) {
      Text(stringResource(e), color = MaterialTheme.colors.error)
    }
    Button(
      onClick = {
        val code = normalize(first)
        error = when {
          !UnlockCode.isValid(code) -> R.string.unlock_setup_invalid
          normalize(second) != code -> R.string.unlock_setup_mismatch
          else -> null
        }
        if (error == null) {
          saving = true
          save(code) { ok ->
            if (!ok) {
              saving = false
              error = R.string.unlock_setup_failed
            }
          }
        }
      },
      enabled = !saving && first.isNotBlank() && second.isNotBlank(),
      modifier = Modifier.fillMaxWidth()
    ) {
      Text(stringResource(R.string.unlock_setup_save))
    }
    if (saving) {
      LinearProgressIndicator(Modifier.fillMaxWidth())
    }
  }
}
