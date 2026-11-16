package chat.simplex.app.setup

import chat.simplex.app.unlock.UnlockCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupCodeTest {
  @Test
  fun strengthCountsTheDigitsOfBothNumbers() {
    assertEquals(CodeStrength.STRONG, SetupCode.strength("482917+305186"))
    assertEquals(CodeStrength.MEDIUM, SetupCode.strength("48291+305186"))
    assertEquals(CodeStrength.MEDIUM, SetupCode.strength("4829+3051"))
    assertEquals(CodeStrength.MEDIUM, SetupCode.strength("482917+30"))
    assertEquals(CodeStrength.WEAK, SetupCode.strength("482+3051"))
    assertEquals(CodeStrength.WEAK, SetupCode.strength("12+34"))
    assertEquals(CodeStrength.WEAK, SetupCode.strength("4829+305"))
    assertEquals(CodeStrength.STRONG.bar, 3)
    assertEquals(CodeStrength.NONE.bar, 0)
  }

  @Test
  fun strengthUpdatesWhileTyping() {
    assertEquals(CodeStrength.NONE, SetupCode.strength(""))
    assertEquals(CodeStrength.NONE, SetupCode.strength("4"))
    assertEquals(CodeStrength.NONE, SetupCode.strength("482"))
    assertEquals(CodeStrength.WEAK, SetupCode.strength("4829"))
    assertEquals(CodeStrength.WEAK, SetupCode.strength("4829+"))
    assertEquals(CodeStrength.MEDIUM, SetupCode.strength("482917+30"))
    assertEquals(CodeStrength.STRONG, SetupCode.strength("482917+305186"))
  }

  @Test
  fun noStrengthForFormulasThatCannotBecomeACode() {
    assertEquals(CodeStrength.NONE, SetupCode.strength("0482+3051"))
    assertEquals(CodeStrength.NONE, SetupCode.strength("4829+0351"))
    assertEquals(CodeStrength.NONE, SetupCode.strength("4829173+305186"))
    assertEquals(CodeStrength.NONE, SetupCode.strength("482917+3051867"))
    assertEquals(CodeStrength.NONE, SetupCode.strength("4829+3051+1"))
    assertEquals(CodeStrength.NONE, SetupCode.strength("48.29+3051"))
    assertEquals(CodeStrength.NONE, SetupCode.strength("sin(4829)"))
  }

  @Test
  fun strengthOfWhatTheCalculatorShows() {
    assertEquals(CodeStrength.STRONG, SetupCode.strength(UnlockCode.normalize("482,917×305,186", ',', '.')))
    assertEquals(CodeStrength.MEDIUM, SetupCode.strength(UnlockCode.normalize("4 829 − 3 051")))
  }

  @Test
  fun weakCodeGetsAWarning() {
    assertEquals(FirstEntry.WEAK, SetupCode.checkFirst("12+34") { false })
    assertEquals(FirstEntry.WEAK, SetupCode.checkFirst("4829+305") { false })
    assertEquals(FirstEntry.OK, SetupCode.checkFirst("4829+3051") { false })
    assertEquals(FirstEntry.OK, SetupCode.checkFirst("482917/305186") { false })
  }

  @Test
  fun activationCodeIsNotAPersonalCode() {
    val activation = "482917*305186"
    val isActivation: (String) -> Boolean = { it == activation }
    assertEquals(FirstEntry.ACTIVATION_CODE, SetupCode.checkFirst(activation, isActivation))
    assertEquals(FirstEntry.OK, SetupCode.checkFirst("482917*305187", isActivation))
  }

  @Test
  fun confirmationMustMatchTheFirstEntry() {
    assertTrue(SetupCode.matches("4829+3051", "4829+3051"))
    assertTrue(SetupCode.matches("4829+3051", UnlockCode.normalize("4 829 + 3 051 =")))
    assertFalse(SetupCode.matches("4829+3051", "4829-3051"))
    assertFalse(SetupCode.matches("4829+3051", "3051+4829"))
  }

  @Test
  fun everyValidUnlockCodeHasAStrength() {
    for (code in listOf("12+34", "123456+12", "99/10", "123456*654321")) {
      assertTrue(UnlockCode.isValid(code))
      assertTrue(SetupCode.strength(code) != CodeStrength.NONE)
    }
  }
}
