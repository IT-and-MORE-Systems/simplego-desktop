package chat.simplex.app.unlock

/**
 * The unlock code is a calculation `A<op>B` of two numbers with 2 to 6 digits each, the first
 * digit 1 to 9. [normalize] reduces what the user typed to digits and one canonical operator,
 * [isValid] is the strict check for a code that may be set.
 * The activation code, stored at delivery, always has the full format of two six-digit
 * numbers ([isActivationCode]).
 */
object UnlockCode {
  private val VALID = Regex("^[1-9][0-9]{1,5}[+\\-*/][1-9][0-9]{1,5}$")
  private val ACTIVATION = Regex("^[1-9][0-9]{5}[+\\-*/][1-9][0-9]{5}$")

  private val PLUS = setOf('+', '＋', '﹢', '➕')
  private val MINUS = setOf('-', '−', '‐', '‑', '‒', '–', '﹣', '－', '➖')
  private val TIMES = setOf('*', '×', '✕', '✖', '⋅', '∗', '·', '＊', 'x', 'X')
  private val DIVIDE = setOf('/', '÷', '∕', '⁄', '／', ':', '∶', '➗')

  // Characters used to group digits in some locale; dropped unless one of them is the decimal separator
  private val GROUPING = setOf(',', '.', '\'', '’', '٬', '_')

  /**
   * Reduces [input] to digits (any Unicode decimal digit becomes 0-9) and operators in the
   * canonical form `+ - * /`. Whitespace, digit grouping and trailing "=" are dropped.
   * [decimalSeparator] is kept, so that a decimal number never matches a code.
   * Other characters are kept as they are, so that the result is not valid.
   */
  fun normalize(input: CharSequence, groupingSeparator: Char? = null, decimalSeparator: Char? = null): String {
    val s = input.trim().trimEnd('=', ' ')
    val out = StringBuilder(s.length)
    for (c in s) {
      when {
        Character.isWhitespace(c) || Character.isSpaceChar(c) -> {}
        c == groupingSeparator && c != decimalSeparator -> {}
        c in GROUPING && c != decimalSeparator -> {}
        Character.isDigit(c) -> out.append('0' + Character.digit(c, 10))
        c in PLUS -> out.append('+')
        c in MINUS -> out.append('-')
        c in TIMES -> out.append('*')
        c in DIVIDE -> out.append('/')
        else -> out.append(c)
      }
    }
    return out.toString()
  }

  fun isValid(normalized: String): Boolean = VALID.matches(normalized)

  fun isActivationCode(normalized: String): Boolean = ACTIVATION.matches(normalized)
}
