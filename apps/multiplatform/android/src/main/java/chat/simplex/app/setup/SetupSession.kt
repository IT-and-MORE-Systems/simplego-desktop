package chat.simplex.app.setup

import androidx.compose.runtime.mutableStateOf

/**
 * State of the setup assistant, in memory only and on the main thread. It outlives the
 * assistant activity while the calculator is shown in setup mode, and is dropped when the app
 * locks or the user leaves the setup before its commit point, so that nothing is kept: the
 * setup then starts again from the activation code.
 */
object SetupSession {
  enum class Page { WELCOME, PROTECTION, NAME, SYSTEM_CALCULATOR, CODE, CONFIRM, FINISH, ERROR }

  /** The calculator in setup mode: which entry of the personal code it asks for. */
  enum class CalculatorStep { NONE, SET, CONFIRM }

  /** Shown on top of a page after the calculator returned a code. */
  enum class Dialog { WEAK_CODE, MISMATCH }

  var active = false
    private set

  val page = mutableStateOf(Page.WELCOME)
  val name = mutableStateOf("")
  val dialog = mutableStateOf<Dialog?>(null)
  val activationCodeChosen = mutableStateOf(false)
  val busy = mutableStateOf(false)

  // Decided when the name page is left: the package exists and is enabled
  var showSystemCalculatorPage = false

  var calculatorStep = CalculatorStep.NONE
    private set

  // The code the calculator handed over and the assistant has not processed yet
  private var enteredCode: String? = null

  // The first entry of the personal code, never shown
  private var firstCode: String? = null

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
    activationCodeChosen.value = false
    busy.value = false
    showSystemCalculatorPage = false
    calculatorStep = CalculatorStep.NONE
    enteredCode = null
    firstCode = null
    committed = false
  }

  /** The assistant hands over to the calculator for the first ([CalculatorStep.SET]) or second entry. */
  fun askCalculator(step: CalculatorStep) {
    dialog.value = null
    activationCodeChosen.value = false
    if (step == CalculatorStep.SET) firstCode = null
    calculatorStep = step
  }

  /** "=" in the calculator in setup mode with a valid code formula. */
  fun codeEntered(code: String) {
    enteredCode = code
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
