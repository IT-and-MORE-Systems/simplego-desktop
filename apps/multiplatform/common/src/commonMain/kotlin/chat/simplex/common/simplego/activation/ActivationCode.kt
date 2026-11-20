package chat.simplex.common.simplego.activation

/**
 * An activation code in its canonical form (section 3): the first number, the ASCII operator
 * (`+ - x :`), the second number, 13 ASCII bytes. It is the Argon2id password and is never stored.
 * [wipe] clears it; [toString] never shows it.
 */
class ActivationCode private constructor(private val bytes: ByteArray) {
  internal val canonical: ByteArray get() = bytes

  fun wipe() = bytes.fill(0)

  override fun toString(): String = "ActivationCode(*************)"

  companion object {
    const val LENGTH = 13
    private const val OPERATORS = "+-x:"

    /**
     * Maps typed input as the card shows it and checks it: `×`, `X` and `*` become `x`, `÷` and `/`
     * become `:`, U+2212 becomes `-`, spaces and one trailing `=` are dropped. Anything that is not
     * then two numbers from 100000 to 999999 around one operator is refused without a key derivation.
     */
    fun parse(input: CharSequence): ActivationResult<ActivationCode> = refusalsAsResult { parseOrRefuse(input) }

    internal fun parseOrRefuse(input: CharSequence): ActivationCode {
      val mapped = CharArray(input.length)
      try {
        var n = 0
        for (c in input) {
          when (c) {
            '×', 'X', '*' -> mapped[n++] = 'x'
            '÷', '/' -> mapped[n++] = ':'
            '−' -> mapped[n++] = '-'
            ' ' -> {}
            else -> mapped[n++] = c
          }
        }
        if (n > 0 && mapped[n - 1] == '=') n--
        if (n != LENGTH) {
          throw ActivationRefusal(
            RefusalReason.BAD_CODE,
            "the code must be two six-digit numbers and one operator ($n characters after mapping, need $LENGTH)"
          )
        }
        if (!isNumber(mapped, 0) || mapped[6] !in OPERATORS || !isNumber(mapped, 7)) {
          throw ActivationRefusal(
            RefusalReason.BAD_CODE,
            "the code has an invalid character (numbers 100000 to 999999, operator + - x :)"
          )
        }
        return ActivationCode(ByteArray(LENGTH) { mapped[it].code.toByte() })
      } finally {
        mapped.fill('\u0000')
      }
    }

    private fun isNumber(c: CharArray, from: Int): Boolean =
      c[from] in '1'..'9' && (from + 1 until from + 6).all { c[it] in '0'..'9' }
  }
}
