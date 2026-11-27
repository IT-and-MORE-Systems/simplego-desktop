package chat.simplex.common.simplego.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import chat.simplex.common.simplego.unlock.CalculatorCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A step of the code's calculator: the current code, a new code, the new code once more. */
enum class CodeStep { CURRENT, NEW, CONFIRM }

/** What the hint says instead of the step's text. */
enum class CodeMessage { NONE, INVALID, WRONG, SAME, MISMATCH, FAILED }

/**
 * The calculator that sets or checks the code (`press` and `equals` of activation-desktop-v4 and of
 * the code change of calculator-desktop-v2): the activation's two steps (new, confirm), the
 * settings' three (current, new, confirm), or the current code alone (switching off).
 *
 * - A calculation that is not a valid code by the shared rules shakes with "Please enter a
 *   calculation". A weak code opens the short-code sheet: a longer one, or this one anyway.
 * - The current code is checked in the background ([verify]); a wrong one clears and shakes.
 * - A new code equal to the current one is refused; a confirmation that differs clears and shakes.
 * - Each accepted step flashes "Set" or "Confirmed" for [FLASH_MS]; after the last one [finish]
 *   gets the new code (or the current one, when there is no new step) and writes it.
 */
class CodeEntry(
  val steps: List<CodeStep>,
  private val scope: CoroutineScope,
  private val verify: suspend (String) -> Boolean,
  private val finish: suspend (String) -> Boolean,
  private val pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
  private val onDone: () -> Unit = {},
) {
  var index by mutableStateOf(0)
    private set
  var message by mutableStateOf(CodeMessage.NONE)
    private set
  var weak by mutableStateOf(false)
    private set
  var flash by mutableStateOf(false)
    private set
  var busy by mutableStateOf(false)
    private set
  var shakes by mutableStateOf(0)
    private set
  /** The last step was accepted and written. */
  var done by mutableStateOf(false)
    private set
  private var fields by mutableStateOf(steps.associateWith { "" })
  private var current: String? = null

  val step: CodeStep get() = steps[index]
  val field: String get() = fields[step] ?: ""

  private fun normalized(raw: String) = CalculatorCode.normalize(raw, null, ',')

  private fun set(step: CodeStep, value: String) {
    fields = fields + (step to value)
  }

  /** A key of the calculator ([CalculatorState.KEYS] and the keyboard's). */
  fun press(k: String) {
    if (flash || weak || busy || done) return
    if (k == "=") {
      equals()
      return
    }
    var v = field
    when (k) {
      "C" -> v = ""
      "⌫" -> v = v.dropLast(1)
      "( )" -> if (v.length < MAX_LENGTH) v += if (v.count { it == '(' } > v.count { it == ')' }) ")" else "("
      else -> if (v.length < MAX_LENGTH) v += k
    }
    set(step, v)
    message = CodeMessage.NONE
  }

  private fun shake(m: CodeMessage, clear: Boolean) {
    message = m
    if (clear) set(step, "")
    shakes++
  }

  fun equals(): Job? {
    if (flash || weak || busy || done) return null
    val code = normalized(field)
    if (!CalculatorCode.isValid(code)) {
      shake(CodeMessage.INVALID, clear = false)
      return null
    }
    return when (step) {
      CodeStep.CURRENT -> {
        busy = true
        scope.launch {
          val ok = verify(code)
          busy = false
          if (ok) {
            current = code
            accept()
          } else {
            shake(CodeMessage.WRONG, clear = true)
          }
        }
      }
      CodeStep.NEW -> {
        if (current != null && code == current) {
          shake(CodeMessage.SAME, clear = true)
          return null
        }
        if (CalculatorCode.strength(code) == CalculatorCode.Strength.WEAK) {
          weak = true
          return null
        }
        accept()
      }
      CodeStep.CONFIRM -> {
        if (code != normalized(fields[CodeStep.NEW] ?: "")) {
          shake(CodeMessage.MISMATCH, clear = true)
          return null
        }
        accept()
      }
    }
  }

  /** The short-code sheet: back to the new code, empty. */
  fun chooseLonger() {
    if (!weak) return
    weak = false
    set(CodeStep.NEW, "")
  }

  /** The short-code sheet: this code anyway. */
  fun useAnyway(): Job? {
    if (!weak) return null
    weak = false
    return accept()
  }

  private fun accept(): Job {
    flash = true
    message = CodeMessage.NONE
    return scope.launch {
      val last = index == steps.lastIndex
      if (last) {
        val code = if (CodeStep.NEW in steps) normalized(fields[CodeStep.NEW] ?: "") else current ?: ""
        val written = finish(code)
        pause(FLASH_MS)
        flash = false
        if (written) {
          // the typed codes are not kept once they were written
          fields = steps.associateWith { "" }
          current = null
          done = true
          onDone()
        } else {
          message = CodeMessage.FAILED
          shakes++
        }
      } else {
        pause(FLASH_MS)
        flash = false
        index++
        set(step, "")
      }
    }
  }

  /**
   * What the display shows: the new code as typed; nothing of every other step, not even dots, so
   * nobody can read it over the user's shoulder (Briefing Desktop 17b, section 4). Empty: only the cursor.
   */
  fun display(): String = if (step == CodeStep.NEW) field else ""

  /** Whether the back button can act: not while a code is checked, flashes or was written. */
  fun canGoBack(): Boolean = !busy && !flash && !done

  /** One step back, that step and the ones after it empty again; false on the first step (the pages are left). */
  fun back(): Boolean {
    if (!canGoBack() || index == 0) return false
    weak = false
    message = CodeMessage.NONE
    index--
    for (i in index until steps.size) set(steps[i], "")
    if (step == CodeStep.CURRENT) current = null
    return true
  }

  /** The strength of the new code while it is typed; the meter shows only then. */
  fun strength(): CalculatorCode.Strength = CalculatorCode.strength(normalized(fields[CodeStep.NEW] ?: ""))

  fun meterShown(): Boolean = step == CodeStep.NEW && !flash && field.isNotEmpty()

  companion object {
    const val MAX_LENGTH = 16
    const val FLASH_MS = 900L
  }
}
