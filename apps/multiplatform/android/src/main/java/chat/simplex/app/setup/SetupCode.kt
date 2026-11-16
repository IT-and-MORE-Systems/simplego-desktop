package chat.simplex.app.setup

import chat.simplex.app.unlock.UnlockCode

/** Strength of a personal code by the number of digits of both numbers. */
enum class CodeStrength(val bar: Int) {
  NONE(0),
  WEAK(1),
  MEDIUM(2),
  STRONG(3)
}

/** Outcome of the first entry of the personal code. */
enum class FirstEntry {
  /** Same as the activation code: not allowed, back to step 1. */
  ACTIVATION_CODE,
  /** Easy to guess: warn, the user may continue anyway or change it. */
  WEAK,
  OK
}

/** Rules for choosing the personal code; all inputs are normalized with [UnlockCode.normalize]. */
object SetupCode {
  // A code while it is typed: the first number, then the operator, then the second number
  private val PARTIAL = Regex("^[1-9][0-9]{0,5}([+\\-*/]([1-9][0-9]{0,5})?)?$")

  /**
   * 12 digits: strong, 8 to 11: medium, 4 to 7: weak. [NONE] for fewer digits and for
   * formulas that cannot become a code.
   */
  fun strength(normalized: String): CodeStrength {
    if (!PARTIAL.matches(normalized)) return CodeStrength.NONE
    val digits = normalized.count { it in '0'..'9' }
    return when {
      digits >= 12 -> CodeStrength.STRONG
      digits >= 8 -> CodeStrength.MEDIUM
      digits >= 4 -> CodeStrength.WEAK
      else -> CodeStrength.NONE
    }
  }

  /** [code] passed [UnlockCode.isValid]; [isActivationCode] checks it against the activation record. */
  fun checkFirst(code: String, isActivationCode: (String) -> Boolean): FirstEntry = when {
    isActivationCode(code) -> FirstEntry.ACTIVATION_CODE
    strength(code) == CodeStrength.WEAK -> FirstEntry.WEAK
    else -> FirstEntry.OK
  }

  fun matches(first: String, second: String): Boolean = first == second
}
