package chat.simplex.common.simplego.desktop

import kotlin.test.*

class ActivationCodeInputTest {
  private fun f(s: String) = ActivationCodeInput.format(s)

  @Test
  fun aSpaceOnEachSideOfTheOperator() {
    assertEquals("482917 + 305186", f("482917+305186"))
    assertEquals("482917 + ", f("482917+"))
    assertEquals("482917", f("482917"))
    assertEquals("", f(""))
  }

  @Test
  fun operatorsShowAsOnTheCard() {
    for (op in listOf("x", "X", "*", "×")) assertEquals("482917 × 305186", f("482917${op}305186"), op)
    for (op in listOf(":", "/", "÷")) assertEquals("482917 ÷ 305186", f("482917${op}305186"), op)
    for (op in listOf("-", "−")) assertEquals("482917 − 305186", f("482917${op}305186"), op)
  }

  @Test
  fun digitsAndOneOperatorOnly() {
    assertEquals("482917", f("4829171"), "at most six digits")
    assertEquals("482917 + 305186", f("482917 + 3051861"))
    assertEquals("482917", f("48a29 17"))
    assertEquals("482917", f("+482917"), "no operator before the first number")
    assertEquals("482917 + 3", f("482917++3"))
    assertEquals("482917 + 305", f("482917+30-5"), "a second operator is dropped")
    assertEquals("482917 + 305186", f(" 482917 = + 305186 = "))
  }

  @Test
  fun formattingTheShownTextChangesNothing() {
    for (s in listOf("482917 + 305186", "482917 × 3", "482917 − ", "1")) assertEquals(s, f(s))
  }

  @Test
  fun onlyTheFullFormCanBeTried() {
    assertTrue(ActivationCodeInput.isComplete("482917 + 305186"))
    assertTrue(ActivationCodeInput.isComplete("482917 × 305186"))
    assertTrue(ActivationCodeInput.isComplete("482917 ÷ 305186"))
    assertTrue(ActivationCodeInput.isComplete("482917 − 305186"))
    assertFalse(ActivationCodeInput.isComplete("482917 + 30518"))
    assertFalse(ActivationCodeInput.isComplete("482917 + "))
    assertFalse(ActivationCodeInput.isComplete("082917 + 305186"), "numbers start with 1 to 9")
    assertFalse(ActivationCodeInput.isComplete(""))
  }
}
