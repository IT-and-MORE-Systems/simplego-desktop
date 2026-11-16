package chat.simplex.app.unlock

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import chat.simplex.app.R
import chat.simplex.app.setup.CodeStrength
import chat.simplex.app.setup.SetupCode
import chat.simplex.app.setup.SetupLanguage
import chat.simplex.app.setup.SetupSession
import chat.simplex.app.setup.SetupSession.CalculatorStep
import chat.simplex.common.ui.theme.SentinelGold
import chat.simplex.common.ui.theme.SentinelOnGold
import com.android.calculator2.FormulaHook
import java.lang.ref.WeakReference
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Checks the formula on "=" against a stored code. Every other formula is left to the
 * calculator, which calculates as usual: there are no wrong attempts, no counter and no delay.
 *
 * - An unlock code is stored: a formula in the unlock code format is checked against it; a
 *   match opens the messenger.
 * - No unlock code, but an activation record (stored at delivery): a formula in the
 *   activation code format is checked against it; a match starts the setup assistant.
 * - Neither: the calculator only calculates.
 * - Setup mode (the assistant asks for the personal code): "=" with a formula in the unlock
 *   code format hands it to the assistant without evaluating it; no check runs then.
 *
 * Argon2id takes a noticeable time, so the check starts on one worker thread as soon as the
 * formula has the form of a code. Nothing waits on the main thread: "=" uses the result if it
 * is ready, otherwise it leaves the formula on screen and the result decides when it arrives.
 * Only the latest formula counts; results of older formulas are ignored.
 * All methods except the worker task run on the main thread.
 */
class UnlockHook(
  private val context: Context,
  private val store: UnlockCodeStore,
  private val activation: UnlockCodeStore,
  private val onUnlocked: (Activity) -> Unit,
  private val onActivated: (Activity) -> Unit,
  private val onSetupCode: (Activity, String) -> Unit,
  private val onSetupCancelled: () -> Unit
) : FormulaHook {
  private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
    Thread(r, "formula").apply { isDaemon = true }
  }
  private val main = Handler(Looper.getMainLooper())

  // Incremented for every new candidate, so that results of older candidates are ignored
  private var generation = 0
  private var candidate: String? = null
  private var candidateStore: UnlockCodeStore? = null
  private var running: Future<*>? = null
  private var result: Boolean? = null
  private var pending: Pending? = null

  private class Pending(val activity: WeakReference<Activity>, val callback: FormulaHook.EqualsCallback)

  private val setupMode: Boolean get() = SetupSession.calculatorStep != CalculatorStep.NONE

  /** The store [code] is checked against, or null if it is not checked at all. */
  private fun target(code: String): UnlockCodeStore? = when {
    setupMode -> null
    store.hasCode() -> if (UnlockCode.isValid(code)) store else null
    UnlockCode.isActivationCode(code) && activation.hasCode() -> activation
    else -> null
  }

  override fun onFormulaChanged(formula: String, groupingSeparator: Char, decimalSeparator: Char) {
    val code = UnlockCode.normalize(formula, groupingSeparator, decimalSeparator)
    val target = target(code)
    if (target == null) {
      clear()
    } else if (code != candidate || target !== candidateStore) {
      check(code, target)
    }
  }

  override fun onEquals(
    activity: Activity,
    formula: String,
    groupingSeparator: Char,
    decimalSeparator: Char,
    callback: FormulaHook.EqualsCallback
  ): Int {
    val code = UnlockCode.normalize(formula, groupingSeparator, decimalSeparator)
    if (setupMode) {
      if (!UnlockCode.isValid(code)) return FormulaHook.EVALUATE
      clear()
      onSetupCode(activity, code)
      return FormulaHook.CONSUMED
    }
    val target = target(code) ?: return FormulaHook.EVALUATE
    if (code != candidate || target !== candidateStore) check(code, target)
    return when (result) {
      true -> {
        clear()
        onMatch(activity, target)
        FormulaHook.CONSUMED
      }
      false -> FormulaHook.EVALUATE
      null -> {
        pending = Pending(WeakReference(activity), callback)
        FormulaHook.PENDING
      }
    }
  }

  override fun banner(formula: String, groupingSeparator: Char, decimalSeparator: Char): FormulaHook.Banner? {
    val title = when (SetupSession.calculatorStep) {
      CalculatorStep.NONE -> return null
      CalculatorStep.SET -> R.string.setup_banner_set
      CalculatorStep.CONFIRM -> R.string.setup_banner_confirm
    }
    val strength = SetupCode.strength(UnlockCode.normalize(formula, groupingSeparator, decimalSeparator))
    val label = when (strength) {
      CodeStrength.NONE -> ""
      CodeStrength.WEAK -> SetupLanguage.string(context, R.string.setup_strength_weak)
      CodeStrength.MEDIUM -> SetupLanguage.string(context, R.string.setup_strength_medium)
      CodeStrength.STRONG -> SetupLanguage.string(context, R.string.setup_strength_strong)
    }
    return FormulaHook.Banner(
      SetupLanguage.string(context, title),
      label,
      strength.bar,
      SetupLanguage.string(context, R.string.setup_banner_cancel),
      Runnable { onSetupCancelled() },
      SentinelGold.toArgb(),
      SentinelOnGold.toArgb()
    )
  }

  /** Drops a check in progress and a pending "=", for example when the messenger is locked. */
  fun clear() {
    generation++
    running?.cancel(false)
    running = null
    candidate = null
    candidateStore = null
    result = null
    pending = null
  }

  private fun onMatch(activity: Activity, target: UnlockCodeStore) {
    if (target === store) onUnlocked(activity) else onActivated(activity)
  }

  private fun check(code: String, target: UnlockCodeStore) {
    clear()
    val gen = generation
    candidate = code
    candidateStore = target
    running = executor.submit {
      val ok = try {
        target.verify(code)
      } catch (e: Exception) {
        false
      }
      main.post { onResult(gen, target, ok) }
    }
  }

  private fun onResult(gen: Int, target: UnlockCodeStore, ok: Boolean) {
    if (gen != generation) return
    running = null
    result = ok
    val p = pending ?: return
    pending = null
    val activity = p.activity.get()
    // Never start the messenger or the setup from the background or into a closed calculator
    val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    if (activity == null || activity.isFinishing || activity.isDestroyed || !inFront) return
    if (ok) {
      clear()
      p.callback.consume()
      onMatch(activity, target)
    } else {
      p.callback.evaluate()
    }
  }
}
