package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.ActivationCode
import chat.simplex.common.simplego.activation.ActivationResult

/**
 * SimpleGo: the activation code field as the customer types it (design section 2.5). Only digits
 * and one operator are kept, at most six digits on each side; x, X, * and the multiplication sign
 * show as the multiplication sign, :, / and the division sign as the division sign, - and U+2212 as
 * the minus sign U+2212, + as +, with a space on each side of the operator. The canonical form and
 * the real check are the core's ([ActivationCode]), which reads this display form directly.
 */
object ActivationCodeInput {
  const val TIMES = '×'
  const val DIVIDE = '÷'
  const val MINUS = '−'
  private const val MAX_DIGITS = 6

  private fun operator(c: Char): Char? = when (c) {
    'x', 'X', '*', TIMES -> TIMES
    ':', '/', DIVIDE -> DIVIDE
    '-', MINUS -> MINUS
    '+' -> '+'
    else -> null
  }

  fun format(raw: CharSequence): String {
    val first = StringBuilder()
    val second = StringBuilder()
    var op: Char? = null
    for (c in raw) {
      when {
        c in '0'..'9' -> {
          val side = if (op == null) first else second
          if (side.length < MAX_DIGITS) side.append(c)
        }
        // one operator, and only after the first number has begun
        op == null && first.isNotEmpty() -> op = operator(c)
      }
    }
    return if (op == null) first.toString() else "$first $op $second"
  }

  /** True when the field holds a code of the full form, so the main button may try it. */
  fun isComplete(view: CharSequence): Boolean = when (val r = ActivationCode.parse(view)) {
    is ActivationResult.Success -> {
      r.value.wipe()
      true
    }
    is ActivationResult.Refused -> false
  }
}
