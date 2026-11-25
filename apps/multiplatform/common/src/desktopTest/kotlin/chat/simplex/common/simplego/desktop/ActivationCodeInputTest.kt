package chat.simplex.common.simplego.desktop

import kotlin.test.*

class ActivationCodeInputTest {
  private fun f(s: String) = ActivationCodeInput.format(s)

  @Test
  fun aSpaceOnEachSideOfTheOperator() {
    assertEquals("123456 + 654321", f("123456+654321"))
    assertEquals("123456 + ", f("123456+"))
    assertEquals("123456", f("123456"))
    assertEquals("", f(""))
  }

  @Test
  fun operatorsShowAsOnTheCard() {
    for (op in listOf("x", "X", "*", "×")) assertEquals("123456 × 654321", f("123456${op}654321"), op)
    for (op in listOf(":", "/", "÷")) assertEquals("123456 ÷ 654321", f("123456${op}654321"), op)
    for (op in listOf("-", "−")) assertEquals("123456 − 654321", f("123456${op}654321"), op)
  }

  @Test
  fun digitsAndOneOperatorOnly() {
    assertEquals("123456", f("1234561"), "at most six digits")
    assertEquals("123456 + 654321", f("123456 + 6543211"))
    assertEquals("123456", f("12a34 56"))
    assertEquals("123456", f("+123456"), "no operator before the first number")
    assertEquals("123456 + 3", f("123456++3"))
    assertEquals("123456 + 654", f("123456+65-4"), "a second operator is dropped")
    assertEquals("123456 + 654321", f(" 123456 = + 654321 = "))
  }

  @Test
  fun formattingTheShownTextChangesNothing() {
    for (s in listOf("123456 + 654321", "123456 × 3", "123456 − ", "1")) assertEquals(s, f(s))
  }

  @Test
  fun onlyTheFullFormCanBeTried() {
    assertTrue(ActivationCodeInput.isComplete("123456 + 654321"))
    assertTrue(ActivationCodeInput.isComplete("123456 × 654321"))
    assertTrue(ActivationCodeInput.isComplete("123456 ÷ 654321"))
    assertTrue(ActivationCodeInput.isComplete("123456 − 654321"))
    assertFalse(ActivationCodeInput.isComplete("123456 + 65432"))
    assertFalse(ActivationCodeInput.isComplete("123456 + "))
    assertFalse(ActivationCodeInput.isComplete("023456 + 654321"), "numbers start with 1 to 9")
    assertFalse(ActivationCodeInput.isComplete(""))
  }
}
