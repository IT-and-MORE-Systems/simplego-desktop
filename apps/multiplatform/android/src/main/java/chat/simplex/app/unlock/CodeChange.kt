package chat.simplex.app.unlock

import android.animation.ObjectAnimator
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.compose.runtime.mutableStateOf
import chat.simplex.app.TAG
import chat.simplex.app.setup.CodeStrength
import chat.simplex.app.setup.SetupCode
import chat.simplex.common.model.SimpleGoCodeChange
import com.android.calculator2.FormulaHook
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/**
 * The rules of changing the calculator code, apart from the calculator and the stores so that
 * they can be tested. All codes are normalized ([UnlockCode.normalize]) and stay in this object
 * only; [clear] drops them. [enter] may block (Argon2id), so it runs on a worker thread.
 *
 * 1. CURRENT: the current code, checked with [verifyCurrent].
 * 2. NEW: the same format and strength rules as the setup; the current code and, while an
 *    activation record exists, the activation code are refused; a weak code asks first.
 * 3. CONFIRM: the same code again. Only then [setCode] replaces the old code, in one atomic step.
 */
class CodeChangeFlow(
  private val verifyCurrent: (String) -> Boolean,
  private val isActivationCode: (String) -> Boolean,
  private val setCode: (String) -> Unit,
) {
  enum class Step { CURRENT, NEW, CONFIRM, DONE }

  enum class Hint { NONE, INVALID, WRONG, SAME, ACTIVATION, MISMATCH }

  sealed class Outcome {
    /** Not a calculation in the code format: the formula stays and shakes. */
    object Invalid : Outcome()
    /** Refused with [hint]: the formula is cleared and shakes. */
    class Rejected(val hint: Hint) : Outcome()
    /** A weak new code: the weak-code sheet asks. */
    object Weak : Outcome()
    /** Accepted; the flow is at its next step now. */
    object Accepted : Outcome()
    /** The new code is set. */
    object Done : Outcome()
    /** The new code could not be stored: nothing changed. */
    object Failed : Outcome()
  }

  @Volatile
  var step = Step.CURRENT
    private set

  private var current: String? = null
  private var newCode: String? = null
  private var weak: String? = null

  @Synchronized
  fun enter(code: String): Outcome {
    if (!UnlockCode.isValid(code)) return Outcome.Invalid
    return when (step) {
      Step.CURRENT ->
        if (verifyCurrent(code)) {
          current = code
          step = Step.NEW
          Outcome.Accepted
        } else Outcome.Rejected(Hint.WRONG)
      Step.NEW -> when {
        code == current -> Outcome.Rejected(Hint.SAME)
        isActivationCode(code) -> Outcome.Rejected(Hint.ACTIVATION)
        SetupCode.strength(code) == CodeStrength.WEAK -> {
          weak = code
          Outcome.Weak
        }
        else -> {
          newCode = code
          step = Step.CONFIRM
          Outcome.Accepted
        }
      }
      Step.CONFIRM -> {
        val wanted = newCode
        if (wanted == null || !SetupCode.matches(wanted, code)) {
          Outcome.Rejected(Hint.MISMATCH)
        } else try {
          setCode(wanted)
          step = Step.DONE
          clear()
          Outcome.Done
        } catch (e: Exception) {
          clear()
          Outcome.Failed
        }
      }
      Step.DONE -> Outcome.Done
    }
  }

  /** "Trotzdem diesen Code verwenden": the weak code is the new code. */
  @Synchronized
  fun keepWeak(): Outcome {
    val code = weak ?: return Outcome.Invalid
    weak = null
    newCode = code
    step = Step.CONFIRM
    return Outcome.Accepted
  }

  /** "Längeren Code wählen": the weak code is dropped, step 2 again. */
  @Synchronized
  fun dropWeak() {
    weak = null
  }

  @Synchronized
  fun clear() {
    current = null
    newCode = null
    weak = null
  }
}

/**
 * The code change in the calculator (Rechnercode.dc.html): a calculator of its own on top of
 * the messenger, in the code change mode, with a header for three steps. The calculator root of
 * the task is not moved: the messenger is started singleTask and would close everything above
 * it. Codes reach this object through the formula hook, in memory only; never through an
 * intent, never in a log. "=" never shows a result in this mode. The back chevron, the back
 * gesture, leaving the app, screen off or a lock abort the flow with nothing changed.
 * All methods run on the main thread, except the work of [flow] on [worker].
 */
object CodeChange {
  private val main = Handler(Looper.getMainLooper())
  private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "codechange").apply { isDaemon = true } }

  @Volatile
  var active = false
    private set

  private var flow: CodeChangeFlow? = null
  private var calculator: WeakReference<Activity>? = null
  private var display: WeakReference<View>? = null

  // Incremented on every start and end, so that late results of an older flow are ignored
  private var generation = 0

  /** What the calculator shows. */
  val step = mutableStateOf(CodeChangeFlow.Step.CURRENT)
  val hint = mutableStateOf(CodeChangeFlow.Hint.NONE)
  val weakAsked = mutableStateOf(false)
  val flash = mutableStateOf(false)
  val busy = mutableStateOf(false)

  /** The calculator of the flow is about to be created on top of the messenger. */
  fun begin(store: UnlockCodeStore, activation: UnlockCodeStore) {
    reset()
    generation++
    flow = CodeChangeFlow(
      verifyCurrent = { store.verify(it) },
      isActivationCode = { UnlockCode.isActivationCode(it) && activation.hasCode() && activation.verify(it) },
      setCode = { store.setCode(it) }
    )
    active = true
  }

  fun calculatorCreated(activity: Activity) {
    if (active && calculator == null) calculator = WeakReference(activity)
  }

  fun isFlowCalculator(activity: Activity): Boolean = calculator?.get() === activity

  fun displayShown(view: View) {
    display = WeakReference(view)
  }

  /** The formula changed: a hint of the last "=" goes. */
  fun formulaChanged() {
    if (hint.value != CodeChangeFlow.Hint.NONE) hint.value = CodeChangeFlow.Hint.NONE
  }

  /** "=" in the code change mode; never evaluates. */
  fun onEquals(code: String, callback: FormulaHook.EqualsCallback): Int {
    val f = flow ?: return FormulaHook.CONSUMED
    if (busy.value || flash.value || weakAsked.value) return FormulaHook.PENDING
    if (!UnlockCode.isValid(code)) {
      hint.value = CodeChangeFlow.Hint.INVALID
      shake()
      // The formula stays: no decision is ever sent for it
      return FormulaHook.PENDING
    }
    val gen = generation
    busy.value = true
    worker.execute {
      val outcome = f.enter(code)
      main.post {
        if (gen != generation) return@post
        busy.value = false
        apply(outcome, callback)
      }
    }
    return FormulaHook.PENDING
  }

  private fun apply(outcome: CodeChangeFlow.Outcome, callback: FormulaHook.EqualsCallback?) {
    when (outcome) {
      CodeChangeFlow.Outcome.Invalid -> {
        hint.value = CodeChangeFlow.Hint.INVALID
        shake()
      }
      is CodeChangeFlow.Outcome.Rejected -> {
        callback?.consume()
        hint.value = outcome.hint
        shake()
      }
      CodeChangeFlow.Outcome.Weak -> {
        callback?.consume()
        weakAsked.value = true
      }
      CodeChangeFlow.Outcome.Accepted -> {
        callback?.consume()
        showFlash(900) { step.value = flow?.step ?: step.value }
      }
      CodeChangeFlow.Outcome.Done -> {
        callback?.consume()
        step.value = CodeChangeFlow.Step.CONFIRM
        showFlash(1000) { end(success = true) }
      }
      CodeChangeFlow.Outcome.Failed -> {
        callback?.consume()
        android.util.Log.e(TAG, "CodeChange: the new code could not be stored, nothing changed")
        end(success = false)
      }
    }
  }

  /** The weak-code sheet: "Trotzdem diesen Code verwenden". */
  fun keepWeak() {
    val f = flow ?: return
    weakAsked.value = false
    apply(f.keepWeak(), null)
  }

  /** The weak-code sheet: "Längeren Code wählen". */
  fun chooseLonger() {
    flow?.dropWeak()
    weakAsked.value = false
  }

  /** The back chevron of the calculator: back to the hint page, nothing changed. */
  fun cancel() {
    end(success = false)
  }

  /** The calculator of the flow is gone (back gesture, finished): the flow is over. */
  fun calculatorDestroyed(activity: Activity) {
    if (calculator?.get() !== activity) return
    calculator = null
    if (active) end(success = false)
  }

  /** On lock: the flow ends with nothing changed; its calculator closes, the messenger closes anyway. */
  fun clear() {
    val calc = calculator?.get()
    reset()
    generation++
    SimpleGoCodeChange.clear()
    calc?.finish()
  }

  private fun end(success: Boolean) {
    val calc = calculator?.get()
    reset()
    generation++
    SimpleGoCodeChange.returned(success)
    if (calc != null && !calc.isFinishing) {
      calc.finish()
      @Suppress("DEPRECATION")
      calc.overridePendingTransition(0, 0)
    }
  }

  private fun reset() {
    active = false
    flow?.clear()
    flow = null
    calculator = null
    display = null
    step.value = CodeChangeFlow.Step.CURRENT
    hint.value = CodeChangeFlow.Hint.NONE
    weakAsked.value = false
    flash.value = false
    busy.value = false
  }

  private fun showFlash(ms: Long, then: () -> Unit) {
    val gen = generation
    flash.value = true
    main.postDelayed({
      if (gen != generation) return@postDelayed
      flash.value = false
      then()
    }, ms)
  }

  /** The shake of the design: 420 ms, -10, 9, -6, 4 dp. */
  private fun shake() {
    val view = display?.get() ?: return
    val d = view.resources.displayMetrics.density
    ObjectAnimator.ofFloat(view, View.TRANSLATION_X, 0f, -10 * d, 9 * d, -6 * d, 4 * d, 0f).setDuration(420).start()
  }
}
