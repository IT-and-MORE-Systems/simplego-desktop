package chat.simplex.common.simplego.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.*

/**
 * SimpleGo: the calculator's arithmetic, as `evaluate` of `calculator-desktop-v2.dc.html`:
 * + − × ÷ ^ (right-associative), %, ², !, brackets (an open one closes at the end), sin cos tan in
 * degrees or radians, ln log √, π e and the decimal comma. [evaluate] is null for anything that does
 * not end as one finite number.
 */
object CalculatorEngine {
  private val FUNCTIONS: List<Pair<String, (Double, Boolean) -> Double>> = listOf(
    "sin" to { x, deg -> sin(angle(x, deg)) },
    "cos" to { x, deg -> cos(angle(x, deg)) },
    "tan" to { x, deg -> tan(angle(x, deg)) },
    "ln" to { x, _ -> ln(x) },
    "log" to { x, _ -> log10(x) },
    "√" to { x, _ -> sqrt(x) },
  )

  private fun angle(x: Double, deg: Boolean) = if (deg) x * PI / 180 else x

  private class Fail : Exception()

  fun evaluate(expr: String, deg: Boolean): Double? {
    val src = expr.replace('×', '*').replace('÷', '/').replace('−', '-').replace(',', '.')
    var i = 0
    fun peek(): Char? = src.getOrNull(i)
    fun eat(): Char = src[i++]
    lateinit var sum: () -> Double
    fun fact(n: Double): Double {
      if (n < 0 || n > 170 || n != floor(n)) throw Fail()
      var r = 1.0
      for (k in 2..n.toInt()) r *= k
      return r
    }
    fun bracket(): Double {
      eat()
      val v = sum()
      if (peek() == ')') eat()
      return v
    }
    lateinit var primary: () -> Double
    primary = {
      when {
        peek() == '(' -> bracket()
        peek() == 'π' -> { eat(); PI }
        else -> {
          val f = FUNCTIONS.firstOrNull { src.startsWith(it.first, i) }
          if (f != null) {
            i += f.first.length
            val arg = if (peek() == '(') bracket() else primary()
            f.second(arg, deg)
          } else if (peek() == 'e') {
            eat()
            E
          } else {
            val start = i
            while (i < src.length && (src[i].isDigit() || src[i] == '.')) i++
            val t = src.substring(start, i)
            if (t.isEmpty()) throw Fail()
            t.toDoubleOrNull() ?: throw Fail()
          }
        }
      }
    }
    fun postfix(): Double {
      var v = primary()
      while (true) {
        when (peek()) {
          '²' -> { eat(); v *= v }
          '!' -> { eat(); v = fact(v) }
          '%' -> { eat(); v /= 100 }
          else -> return v
        }
      }
    }
    lateinit var unary: () -> Double
    fun power(): Double {
      val b = postfix()
      if (peek() == '^') {
        eat()
        return b.pow(unary())
      }
      return b
    }
    unary = {
      if (peek() == '-') {
        eat()
        -unary()
      } else power()
    }
    fun prod(): Double {
      var v = unary()
      while (peek() == '*' || peek() == '/') {
        val o = eat()
        val r = unary()
        v = if (o == '*') v * r else v / r
      }
      return v
    }
    sum = {
      var v = prod()
      while (peek() == '+' || peek() == '-') {
        val o = eat()
        val r = prod()
        v = if (o == '+') v + r else v - r
      }
      v
    }
    return try {
      val v = sum()
      if (i != src.length || !v.isFinite()) null else v
    } catch (e: Fail) {
      null
    } catch (e: StackOverflowError) {
      null
    }
  }

  /** The design's `fmt`: rounded to 10 decimals, a decimal comma, the minus sign U+2212. */
  fun format(v: Double?): String {
    if (v == null) return "Error"
    val r = Math.round(v * 1e10) / 1e10
    val rounded = if (abs(v) < 1e8) r else v
    val text = when {
      rounded == 0.0 -> "0"
      abs(rounded) >= 1e21 || abs(rounded) < 1e-7 -> {
        val s = BigDecimal(rounded).round(MathContext(16)).stripTrailingZeros()
        val exp = s.precision() - s.scale() - 1
        val mantissa = s.movePointLeft(exp).stripTrailingZeros().toPlainString()
        mantissa + "e" + (if (exp >= 0) "+" else "-") + abs(exp)
      }
      else -> BigDecimal(rounded).round(MathContext(16)).stripTrailingZeros().toPlainString()
    }
    return text.replace('.', ',').replace('-', '−')
  }
}

/** One line of the history: the calculation and its result. */
data class HistoryEntry(val expr: String, val result: String)

/**
 * The calculator's state and keys (`lpress` of `calculator-desktop-v2.dc.html`). It is a real
 * calculator: what it shows never depends on the code. [onEquals] gets every input that "=" ended
 * with a result, so the disguise can check it in the background.
 */
class CalculatorState {
  var expr by mutableStateOf("")
    private set
  var result by mutableStateOf("0")
    private set
  /** The last calculation with "=", shown above the result once the input is empty. */
  var last by mutableStateOf("")
    private set
  var history by mutableStateOf<List<HistoryEntry>>(emptyList())
    private set
  var memory by mutableStateOf<Double?>(null)
    private set
  var degrees by mutableStateOf(true)
  /** Counts the shakes of an input that is not a calculation. */
  var shakes by mutableStateOf(0)
    private set

  var onEquals: (String) -> Unit = {}

  /** The line above the result: the last calculation while nothing is typed. */
  val upperLine: String get() = if (expr.isNotEmpty()) "" else last

  /** The big line: the input, or the last result. */
  val display: String get() = expr.ifEmpty { result }

  private fun add(s: String) {
    if (expr.length < MAX_LENGTH) expr += s
  }

  fun press(k: String) {
    val e = expr
    when (k) {
      "C" -> { expr = ""; result = "0"; last = "" }
      "⌫" -> expr = BACKSPACE.replace(e, "")
      "( )" -> add(if (e.count { it == '(' } > e.count { it == ')' }) ")" else "(")
      "MC" -> memory = null
      "MR" -> memory?.let { add(CalculatorEngine.format(it)) }
      "M+", "M−" -> {
        val v = CalculatorEngine.evaluate(e.ifEmpty { result.replace(".", "") }, degrees)
        if (v != null) memory = (memory ?: 0.0) + (if (k == "M+") v else -v)
      }
      "1/x" -> expr = "1÷(" + e.ifEmpty { result } + ")"
      "+/−" -> expr = if (e.startsWith("−(") && e.endsWith(")")) e.substring(2, e.length - 1) else "−(" + e.ifEmpty { result } + ")"
      "=" -> equals()
      else -> {
        val mapped = FUNCTION_KEYS[k]
        if (mapped != null) add(mapped) else add(k)
      }
    }
  }

  private fun equals() {
    val e = expr
    if (e.isEmpty()) return
    val v = CalculatorEngine.evaluate(e, degrees)
    if (v == null) {
      shakes++
      return
    }
    val shown = CalculatorEngine.format(v)
    history = (history + HistoryEntry(e, shown)).takeLast(HISTORY_SIZE)
    expr = ""
    result = shown
    last = "$e ="
    onEquals(e)
  }

  /** A history line's result continues the input. */
  fun useHistory(entry: HistoryEntry) {
    add(entry.result.replace(".", ""))
  }

  fun clearHistory() {
    history = emptyList()
  }

  /** The display starts empty, as after C. */
  fun clearDisplay() {
    expr = ""
    result = "0"
    last = ""
  }

  /** The code opened the messenger: its line leaves the history and the display. */
  fun forget(input: String) {
    history = history.filter { it.expr != input }
    clearDisplay()
  }

  /** The keyboard as the design file maps it; null for a key the calculator does not take. */
  fun keyOf(key: String): String? = if (key.length == 1 && key[0] in '0'..'9') key else KEYBOARD[key]

  companion object {
    const val MAX_LENGTH = 32
    const val HISTORY_SIZE = 6
    private val BACKSPACE = Regex("(sin\\(|cos\\(|tan\\(|ln\\(|log\\(|√\\(|.)$")
    private val FUNCTION_KEYS = mapOf("sin" to "sin(", "cos" to "cos(", "tan" to "tan(", "ln" to "ln(", "log" to "log(", "√x" to "√(", "x²" to "²", "xʸ" to "^", "n!" to "!")
    val KEYBOARD = mapOf(
      "*" to "×", "x" to "×", "X" to "×", "/" to "÷", ":" to "÷", "-" to "−", "Enter" to "=", "=" to "=",
      "Backspace" to "⌫", "Delete" to "C", "," to ",", "." to ",", "%" to "%", "+" to "+", "(" to "( )", ")" to "( )",
    )
    val KEYS = listOf("C", "( )", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "0", ",", "⌫", "=")
    val FUNCTIONS = listOf("sin", "cos", "tan", "ln", "log", "√x", "x²", "xʸ", "1/x", "π", "e", "n!", "(", ")", "+/−", "MC", "MR", "M+")
  }
}
