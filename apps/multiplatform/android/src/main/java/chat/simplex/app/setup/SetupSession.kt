package chat.simplex.app.setup

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import chat.simplex.app.unlock.Activation
import chat.simplex.app.unlock.UnlockCode
import kotlinx.coroutines.*

/**
 * State of the setup assistant, in memory only and on the main thread. It outlives the
 * assistant activity while the calculator is shown in setup mode, and is dropped when the app
 * locks or the user leaves the setup before its commit point, so that nothing is kept: the
 * setup then starts again from the activation code.
 */
object SetupSession {
  enum class Page { WELCOME, PROTECTION, NAME, CODE, WORKING, FINISH, ERROR }

  /** The calculator in setup mode: which entry of the personal code it asks for. */
  enum class CalculatorStep { NONE, SET, CONFIRM }

  /** Shown on top of a page after the calculator returned a code. */
  enum class Dialog { WEAK_CODE, MISMATCH, ACTIVATION_CODE }

  /** Not bound to an activity: a lock or a recreated activity does not cut off its work. */
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  var active = false
    private set

  val page = mutableStateOf(Page.WELCOME)
  val name = mutableStateOf("")
  val dialog = mutableStateOf<Dialog?>(null)

  var calculatorStep = CalculatorStep.NONE
    private set

  // The code the calculator handed over and the assistant has not processed yet
  private var enteredCode: String? = null

  // The first entry of the personal code, never shown
  private var firstCode: String? = null

  // Check of the first entry against the activation record, only for the activation format
  private var firstCheck: Deferred<Boolean>? = null

  // The profile and the unlock code are stored; from here the setup counts as done
  var committed = false

  fun start() {
    clear()
    active = true
  }

  fun clear() {
    active = false
    page.value = Page.WELCOME
    name.value = ""
    dialog.value = null
    calculatorStep = CalculatorStep.NONE
    enteredCode = null
    firstCode = null
    firstCheck?.cancel()
    firstCheck = null
    committed = false
  }

  /**
   * The assistant hands over to the calculator for the first ([CalculatorStep.SET]) or second
   * entry; closing the calculator returns to the code page.
   */
  fun askCalculator(step: CalculatorStep) {
    dialog.value = null
    if (step == CalculatorStep.SET) {
      firstCode = null
      firstCheck?.cancel()
      firstCheck = null
    }
    calculatorStep = step
    page.value = Page.CODE
  }

  /** "=" in the calculator in setup mode with a valid code formula. */
  fun codeEntered(code: String) {
    enteredCode = code
  }

  /**
   * A first entry that is not weak: the calculator asks for the confirmation at once. A code in
   * the activation code format is checked against the activation record meanwhile; if it is the
   * activation code, the entry is dropped and [onActivationCode] runs while the calculator
   * still asks for the confirmation (otherwise the confirmation finds out, [firstIsActivationCode]).
   */
  fun acceptFirstCode(context: Context, code: String, onActivationCode: () -> Unit) {
    firstCode = code
    firstCheck?.cancel()
    firstCheck = null
    calculatorStep = CalculatorStep.CONFIRM
    if (!UnlockCode.isActivationCode(code)) return
    // Argon2id: never on the main thread
    val check = scope.async(Dispatchers.Default) {
      try {
        Activation.store(context).verify(code)
      } catch (e: Exception) {
        false
      }
    }
    firstCheck = check
    scope.launch {
      if (check.await() && firstCheck === check && calculatorStep == CalculatorStep.CONFIRM) {
        activationCodeChosen()
        onActivationCode()
      }
    }
  }

  /** Whether the first entry is the activation code; waits for its check if it still runs. */
  suspend fun firstIsActivationCode(): Boolean =
    try {
      firstCheck?.await() ?: false
    } catch (e: CancellationException) {
      false
    }

  /** The activation code was chosen as personal code: not allowed, back to the first entry. */
  fun activationCodeChosen() {
    firstCode = null
    firstCheck = null
    enteredCode = null
    calculatorStep = CalculatorStep.NONE
    page.value = Page.CODE
    dialog.value = Dialog.ACTIVATION_CODE
  }

  /** Back from the calculator without a code. */
  fun cancelCalculator() {
    calculatorStep = CalculatorStep.NONE
    enteredCode = null
  }

  /** The code from the calculator with the step it was entered for, at most once. */
  fun takeEnteredCode(): Pair<CalculatorStep, String>? {
    val code = enteredCode ?: return null
    val step = calculatorStep
    enteredCode = null
    calculatorStep = CalculatorStep.NONE
    return if (step == CalculatorStep.NONE) null else step to code
  }

  fun setFirstCode(code: String) {
    firstCode = code
  }

  fun firstCode(): String? = firstCode
}
