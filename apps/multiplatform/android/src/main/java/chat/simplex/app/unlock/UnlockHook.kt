package chat.simplex.app.unlock

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.android.calculator2.FormulaHook
import java.lang.ref.WeakReference
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Checks the formula on "=" against the stored unlock code. Every other formula is left to the
 * calculator, which calculates as usual: there are no wrong attempts, no counter and no delay.
 * While no code is stored, a formula in the code format followed by "=" starts the setup with
 * this formula as the new code; no check runs then.
 *
 * Argon2id takes a noticeable time, so the check starts on one worker thread as soon as the
 * formula has the form of a code. Nothing waits on the main thread: "=" uses the result if it
 * is ready, otherwise it leaves the formula on screen and the result decides when it arrives.
 * Only the latest formula counts; results of older formulas are ignored.
 * All methods except the worker task run on the main thread.
 */
class UnlockHook(
  private val store: UnlockCodeStore,
  private val onUnlocked: (Activity) -> Unit,
  private val onSetup: (Activity, String) -> Unit
) : FormulaHook {
  private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
    Thread(r, "formula").apply { isDaemon = true }
  }
  private val main = Handler(Looper.getMainLooper())

  // Incremented for every new candidate, so that results of older candidates are ignored
  private var generation = 0
  private var candidate: String? = null
  private var running: Future<*>? = null
  private var result: Boolean? = null
  private var pending: Pending? = null

  private class Pending(val activity: WeakReference<Activity>, val callback: FormulaHook.EqualsCallback)

  override fun onFormulaChanged(formula: String, groupingSeparator: Char, decimalSeparator: Char) {
    val code = UnlockCode.normalize(formula, groupingSeparator, decimalSeparator)
    if (!UnlockCode.isValid(code) || !store.hasCode()) {
      clear()
    } else if (code != candidate) {
      check(code)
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
    if (!UnlockCode.isValid(code)) return FormulaHook.EVALUATE
    if (!store.hasCode()) {
      clear()
      onSetup(activity, code)
      return FormulaHook.CONSUMED
    }
    if (code != candidate) check(code)
    return when (result) {
      true -> {
        clear()
        onUnlocked(activity)
        FormulaHook.CONSUMED
      }
      false -> FormulaHook.EVALUATE
      null -> {
        pending = Pending(WeakReference(activity), callback)
        FormulaHook.PENDING
      }
    }
  }

  /** Drops a check in progress and a pending "=", for example when the messenger is locked. */
  fun clear() {
    generation++
    running?.cancel(false)
    running = null
    candidate = null
    result = null
    pending = null
  }

  private fun check(code: String) {
    clear()
    val gen = generation
    candidate = code
    running = executor.submit {
      val ok = try {
        store.verify(code)
      } catch (e: Exception) {
        false
      }
      main.post { onResult(gen, ok) }
    }
  }

  private fun onResult(gen: Int, ok: Boolean) {
    if (gen != generation) return
    running = null
    result = ok
    val p = pending ?: return
    pending = null
    val activity = p.activity.get()
    // Never start the messenger from the background or into a closed calculator
    val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    if (activity == null || activity.isFinishing || activity.isDestroyed || !inFront) return
    if (ok) {
      clear()
      p.callback.consume()
      onUnlocked(activity)
    } else {
      p.callback.evaluate()
    }
  }
}
