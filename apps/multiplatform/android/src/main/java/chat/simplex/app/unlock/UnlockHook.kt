package chat.simplex.app.unlock

import android.app.Activity
import com.android.calculator2.FormulaHook
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Checks the formula on "=" against the stored unlock code. Every other formula is left to the
 * calculator, which calculates as usual: there are no wrong attempts, no counter and no delay.
 *
 * Argon2id takes a noticeable time, so the check starts in the background as soon as the
 * formula has the form of a code, and "=" usually finds the result ready. Only the latest
 * formula is checked.
 */
class UnlockHook(
  private val store: UnlockCodeStore,
  private val onUnlocked: (Activity) -> Unit
) : FormulaHook {
  private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
    Thread(r, "formula").apply { isDaemon = true }
  }
  private var candidate: String? = null
  private var result: Future<Boolean>? = null

  override fun onFormulaChanged(formula: String, groupingSeparator: Char, decimalSeparator: Char) {
    val code = UnlockCode.normalize(formula, groupingSeparator, decimalSeparator)
    if (!UnlockCode.isValid(code) || !store.hasCode()) {
      clear()
    } else if (code != candidate) {
      result?.cancel(false)
      candidate = code
      result = executor.submit<Boolean> { store.verify(code) }
    }
  }

  override fun onEquals(activity: Activity, formula: String, groupingSeparator: Char, decimalSeparator: Char): Boolean {
    val code = UnlockCode.normalize(formula, groupingSeparator, decimalSeparator)
    if (!UnlockCode.isValid(code) || !store.hasCode()) return false
    val check = if (code == candidate) result else null
    val ok = try {
      (check ?: executor.submit<Boolean> { store.verify(code) }).get()
    } catch (e: Exception) {
      false
    }
    clear()
    if (ok) onUnlocked(activity)
    return ok
  }

  private fun clear() {
    result?.cancel(false)
    result = null
    candidate = null
  }
}
