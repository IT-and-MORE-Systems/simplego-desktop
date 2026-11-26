package chat.simplex.common.simplego.unlock

import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The phone's `UnlockCodeTest` cases for the code rules, so that both apps accept the same codes.
 * The phone's examples with "+" between two six-digit numbers are written here with codes the
 * repository's secret guard allows (123456+654321, a repeated digit); the rules are the same.
 */
class CalculatorCodeTest {
  private fun normalize(s: String, g: Char? = null, d: Char? = null) = CalculatorCode.normalize(s, g, d)

  @Test
  fun normalizesOperatorsDigitsAndSeparators() {
    assertEquals("123456+654321", normalize("123456+654321"))
    assertEquals("123456-654321", normalize("123456−654321"))
    assertEquals("123456-654321", normalize("123456–654321"))
    assertEquals("123456*654321", normalize("123456×654321"))
    assertEquals("123456*654321", normalize("123456x654321"))
    assertEquals("123456/654321", normalize("123456÷654321"))
    assertEquals("123456/654321", normalize("123456:654321"))
    assertEquals("123456+654321", normalize(" 123 456 + 654 321 = "))
    assertEquals("123456+654321", normalize("123,456+654,321", ',', '.'))
    assertEquals("123456+654321", normalize("123.456+654.321", '.', ','))
    assertEquals("123456+654321", normalize("123 456+654 321"))
    assertEquals("123456-654321", normalize("١٢٣٤٥٦−٦٥٤٣٢١"))
  }

  @Test
  fun keepsTheDecimalSeparator() {
    assertEquals("12345.6+654321", normalize("12345.6+654321", ',', '.'))
    assertEquals("12345,6+654321", normalize("12345,6+654321", '.', ','))
    assertFalse(CalculatorCode.isValid(normalize("12345.6+654321", ',', '.')))
  }

  @Test
  fun recognisesCodesInTheFormulasOfTheCalculator() {
    val en = ',' to '.'
    val de = '.' to ','
    fun code(formula: String, separators: Pair<Char, Char>) = normalize(formula, separators.first, separators.second)

    assertEquals("482917*305186", code("482,917×305,186", en))
    assertEquals("482917*305186", code("482.917×305.186", de))
    assertTrue(CalculatorCode.isActivationCode(code("482,917×305,186", en)))
    assertTrue(CalculatorCode.isActivationCode(code("482.917×305.186", de)))
    assertEquals("123456+654321", code("123,456+654,321", en))
    assertEquals("123456+654321", code("123.456+654.321", de))
    assertTrue(CalculatorCode.isValid(code("735,184−962,371", en)))
    assertTrue(CalculatorCode.isValid(code("735.184−962.371", de)))
    assertTrue(CalculatorCode.isValid(code("4,829+3,051", en)))
    assertTrue(CalculatorCode.isValid(code("4.829+3.051", de)))
    assertTrue(CalculatorCode.isValid(code("482+305", en)))
    assertTrue(CalculatorCode.isValid(code("482+305", de)))
    assertTrue(CalculatorCode.isActivationCode(code("482917×305186", en)))
    assertTrue(CalculatorCode.isActivationCode(code("482917×305186", de)))
    assertTrue(CalculatorCode.isValid(code("735184÷962371", de)))

    assertFalse(CalculatorCode.isValid(code("735,184.5−962,371", en)))
    assertFalse(CalculatorCode.isValid(code("735.184,5−962.371", de)))
    assertFalse(CalculatorCode.isActivationCode(code("482,917×305,186.5", en)))
    assertFalse(CalculatorCode.isActivationCode(code("482.917×305.186,5", de)))
    assertFalse(CalculatorCode.isValid(code("482.5+305", en)))
    assertFalse(CalculatorCode.isValid(code("482,5+305", de)))
    assertFalse(CalculatorCode.isValid(code("735.184−962.371", '.' to '.')))
    assertFalse(CalculatorCode.isActivationCode(code("482,917×305,186", ',' to ',')))
  }

  @Test
  fun recognisesCodesInTheNumberFormatOfEverySystemLanguage() {
    val tags = listOf(
      "en-US", "en-GB", "de-DE", "de-AT", "de-CH", "fr-FR", "fr-CH", "it-IT", "es-ES", "pt-BR", "nl-NL",
      "sv-SE", "nb-NO", "fi-FI", "pl-PL", "cs-CZ", "ru-RU", "uk-UA", "tr-TR", "el-GR", "ar-EG", "fa-IR",
      "hi-IN", "bn-BD", "th-TH", "ja-JP", "zh-CN", "ko-KR"
    )
    for (tag in tags) {
      val s = DecimalFormatSymbols.getInstance(Locale.forLanguageTag(tag))
      val decimal = if (s.decimalSeparator == '٫') ',' else s.decimalSeparator
      fun number(digits: String, fraction: String = ""): String {
        val grouped = StringBuilder()
        digits.forEachIndexed { i, c ->
          if (i > 0 && (digits.length - i) % 3 == 0) grouped.append(s.groupingSeparator)
          grouped.append(s.zeroDigit + (c - '0'))
        }
        if (fraction.isNotEmpty()) grouped.append(decimal).append(fraction.map { s.zeroDigit + (it - '0') }.joinToString(""))
        return grouped.toString()
      }
      fun code(formula: String) = normalize(formula, s.groupingSeparator, decimal)

      assertEquals("123456+654321", code(number("123456") + "+" + number("654321")), tag)
      assertTrue(CalculatorCode.isValid(code(number("4829") + "+" + number("3051"))), tag)
      assertTrue(CalculatorCode.isActivationCode(code(number("482917") + "×" + number("305186"))), tag)
      assertFalse(CalculatorCode.isValid(code(number("735184", "5") + "−" + number("962371"))), tag)
      assertFalse(CalculatorCode.isActivationCode(code(number("482917") + "×" + number("305186", "5"))), tag)
    }
  }

  @Test
  fun validatesStrictly() {
    assertTrue(CalculatorCode.isValid("123456+654321"))
    assertTrue(CalculatorCode.isValid("999999/100000"))
    assertTrue(CalculatorCode.isValid("100000-999999"))
    assertTrue(CalculatorCode.isValid("555555*555555"))
    assertTrue(CalculatorCode.isValid("12+34"))
    assertTrue(CalculatorCode.isValid("10-99"))
    assertTrue(CalculatorCode.isValid("4829+3051"))
    assertTrue(CalculatorCode.isValid("12345+654321"))
    assertTrue(CalculatorCode.isValid("123456+65432"))
    assertTrue(CalculatorCode.isValid("123456/12"))
    assertFalse(CalculatorCode.isValid("1+34"))
    assertFalse(CalculatorCode.isValid("12+3"))
    assertFalse(CalculatorCode.isValid("02+34"))
    assertFalse(CalculatorCode.isValid("12+04"))
    assertFalse(CalculatorCode.isValid("023456+654321"))
    assertFalse(CalculatorCode.isValid("123456+054321"))
    assertFalse(CalculatorCode.isValid("1234567+654321"))
    assertFalse(CalculatorCode.isValid("123456+6543210"))
    assertFalse(CalculatorCode.isValid("123456^654321"))
    assertFalse(CalculatorCode.isValid("123456+-654321"))
    assertFalse(CalculatorCode.isValid("123456+654321+1"))
    assertFalse(CalculatorCode.isValid("123456654321"))
    assertFalse(CalculatorCode.isValid(""))
    assertFalse(CalculatorCode.isValid(normalize("123456+654321)")))
    assertFalse(CalculatorCode.isValid(normalize("sin(123456)+654321")))
  }

  @Test
  fun activationCodesHaveSixDigitsEach() {
    assertTrue(CalculatorCode.isActivationCode("123456+654321"))
    assertFalse(CalculatorCode.isActivationCode("12345+654321"))
    assertFalse(CalculatorCode.isActivationCode("48+73"))
  }

  @Test
  fun strengthFollowsTheShorterNumber() {
    assertEquals(CalculatorCode.Strength.STRONG, CalculatorCode.strength("123456+654321"))
    assertEquals(CalculatorCode.Strength.MEDIUM, CalculatorCode.strength("123456+6543"))
    assertEquals(CalculatorCode.Strength.MEDIUM, CalculatorCode.strength("12345*65432"))
    assertEquals(CalculatorCode.Strength.WEAK, CalculatorCode.strength("48+73"))
    assertEquals(CalculatorCode.Strength.WEAK, CalculatorCode.strength("123456/123"))
    assertEquals(CalculatorCode.Strength.NONE, CalculatorCode.strength("4+73"))
    assertEquals(CalculatorCode.Strength.NONE, CalculatorCode.strength(""))
  }
}
