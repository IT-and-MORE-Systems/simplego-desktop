package chat.simplex.app.unlock

import android.content.Context
import android.os.Process
import java.io.File

/**
 * The activation code is stored at delivery with one adb command (see [ActivationProvider]).
 * Only its Argon2id record is kept, in the same design as the unlock code but with its own
 * file and Keystore key. Typing the activation code and "=" in the calculator starts the
 * setup; without a stored activation code the app is only a calculator.
 */
object Activation {
  const val FILE = "activation_code.bin"
  const val KEY_ALIAS = "activation_code_record"

  fun cipher(context: Context) = KeystoreRecordCipher(context, KEY_ALIAS)

  fun store(context: Context) =
    UnlockCodeStore(File(context.noBackupFilesDir, FILE), cipher(context), isValid = UnlockCode::isActivationCode)

  /** The setup is done once an unlock code is stored; installs that already have one count as done. */
  fun setupDone(context: Context): Boolean = File(context.noBackupFilesDir, Unlock.UNLOCK_CODE_FILE).isFile
}

/**
 * The delivery commands of [ActivationProvider], without Android types.
 * The activation code is never logged and never returned.
 */
class ActivationCommands(private val store: UnlockCodeStore, private val setupDone: () -> Boolean) {
  /** Stores the record of [arg] while the setup is not done; a second call replaces it. */
  fun activate(arg: String?): String {
    if (setupDone()) return ERROR_SETUP_DONE
    val code = UnlockCode.normalize(arg ?: "")
    if (!UnlockCode.isActivationCode(code)) return ERROR_FORMAT
    return try {
      store.setCode(code)
      OK
    } catch (e: Exception) {
      ERROR_STORE
    }
  }

  fun status(): Map<String, String> = linkedMapOf(
    "activation" to if (store.hasCode()) "yes" else "no",
    "setup" to if (setupDone()) "done" else "open"
  )

  companion object {
    const val METHOD_ACTIVATE = "activate"
    const val METHOD_STATUS = "status"
    const val RESULT = "result"
    const val OK = "ok"
    const val ERROR_SETUP_DONE = "error: the setup is already done"
    const val ERROR_FORMAT = "error: the activation code must be 6 digits, an operator (+ - * / or x :) and 6 digits, each number starting with 1 to 9"
    const val ERROR_STORE = "error: the activation code could not be stored"
    const val ERROR_METHOD = "error: unknown method"

    private const val ROOT_UID = 0

    /** Only the adb shell and root may call the provider. */
    fun isShellCaller(uid: Int): Boolean = uid == Process.SHELL_UID || uid == ROOT_UID
  }
}
