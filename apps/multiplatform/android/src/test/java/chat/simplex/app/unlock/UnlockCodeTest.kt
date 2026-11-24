package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.text.DecimalFormatSymbols
import java.util.Locale

class UnlockCodeTest {
  @get:Rule
  val tmp = TemporaryFolder()

  // Stands in for the Keystore cipher: reversible, and decrypting fails on a changed blob
  private class FakeCipher : RecordCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = byteArrayOf(7) + plaintext.map { (it.toInt() xor 0x5a).toByte() }
    override fun decrypt(ciphertext: ByteArray): ByteArray {
      require(ciphertext[0] == 7.toByte())
      return ciphertext.drop(1).map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
    }
  }

  @Test
  fun normalizesOperatorsDigitsAndSeparators() {
    assertEquals("123456+654321", UnlockCode.normalize("123456+654321"))
    assertEquals("123456-654321", UnlockCode.normalize("123456−654321"))
    assertEquals("123456-654321", UnlockCode.normalize("123456–654321"))
    assertEquals("123456*654321", UnlockCode.normalize("123456×654321"))
    assertEquals("123456*654321", UnlockCode.normalize("123456x654321"))
    assertEquals("123456/654321", UnlockCode.normalize("123456÷654321"))
    assertEquals("123456/654321", UnlockCode.normalize("123456:654321"))
    assertEquals("123456+654321", UnlockCode.normalize(" 123 456 + 654 321 = "))
    assertEquals("123456+654321", UnlockCode.normalize("123,456+654,321", ',', '.'))
    assertEquals("123456+654321", UnlockCode.normalize("123.456+654.321", '.', ','))
    assertEquals("123456+654321", UnlockCode.normalize("123 456+654 321"))
    // Arabic-Indic digits as shown by the calculator in Arabic locales
    assertEquals("123456+654321", UnlockCode.normalize("١٢٣٤٥٦+٦٥٤٣٢١"))
  }

  @Test
  fun keepsTheDecimalSeparator() {
    assertEquals("12345.6+654321", UnlockCode.normalize("12345.6+654321", ',', '.'))
    assertEquals("12345,6+654321", UnlockCode.normalize("12345,6+654321", '.', ','))
    assertFalse(UnlockCode.isValid(UnlockCode.normalize("12345.6+654321", ',', '.')))
  }

  /**
   * Formulas as the calculator passed them to the hook on the phone (Briefing 07c), with the
   * separators it passed along: English (system language, app language English) and German
   * (app language German after the messenger was opened).
   */
  @Test
  fun recognisesCodesInTheFormulasOfTheCalculator() {
    val en = ',' to '.'
    val de = '.' to ','
    fun code(formula: String, separators: Pair<Char, Char>) =
      UnlockCode.normalize(formula, separators.first, separators.second)

    // Activation code, with digit grouping
    assertEquals("482917*305186", code("482,917×305,186", en))
    assertEquals("482917*305186", code("482.917×305.186", de))
    assertTrue(UnlockCode.isActivationCode(code("482,917×305,186", en)))
    assertTrue(UnlockCode.isActivationCode(code("482.917×305.186", de)))
    // Unlock code, with digit grouping
    assertEquals("735184+962371", code("735,184+962,371", en))
    assertEquals("735184+962371", code("735.184+962.371", de))
    assertTrue(UnlockCode.isValid(code("735,184+962,371", en)))
    assertTrue(UnlockCode.isValid(code("735.184+962.371", de)))
    assertTrue(UnlockCode.isValid(code("4,829+3,051", en)))
    assertTrue(UnlockCode.isValid(code("4.829+3.051", de)))
    // Without digit grouping: numbers up to 3 digits, and formulas shown without it
    assertTrue(UnlockCode.isValid(code("482+305", en)))
    assertTrue(UnlockCode.isValid(code("482+305", de)))
    assertTrue(UnlockCode.isActivationCode(code("482917×305186", en)))
    assertTrue(UnlockCode.isActivationCode(code("482917×305186", de)))
    assertTrue(UnlockCode.isValid(code("735184+962371", de)))

    // A decimal number never matches
    assertFalse(UnlockCode.isValid(code("735,184.5+962,371", en)))
    assertFalse(UnlockCode.isValid(code("735.184,5+962.371", de)))
    assertFalse(UnlockCode.isActivationCode(code("482,917×305,186.5", en)))
    assertFalse(UnlockCode.isActivationCode(code("482.917×305.186,5", de)))
    assertFalse(UnlockCode.isValid(code("482.5+305", en)))
    assertFalse(UnlockCode.isValid(code("482,5+305", de)))
    // Before the fix the calculator could write "." both for the grouping and the decimal
    // point; such a formula stays a decimal number for the hook and never matches
    assertFalse(UnlockCode.isValid(code("735.184+962.371", '.' to '.')))
    assertFalse(UnlockCode.isActivationCode(code("482,917×305,186", ',' to ',')))
  }

  @Test
  fun recognisesCodesInTheNumberFormatOfEverySystemLanguage() {
    // The calculator follows the language of the phone, whatever the app language is
    val tags = listOf(
      "en-US", "en-GB", "de-DE", "de-AT", "de-CH", "fr-FR", "fr-CH", "it-IT", "es-ES", "pt-BR", "nl-NL",
      "sv-SE", "nb-NO", "fi-FI", "pl-PL", "cs-CZ", "ru-RU", "uk-UA", "tr-TR", "el-GR", "ar-EG", "fa-IR",
      "hi-IN", "bn-BD", "th-TH", "ja-JP", "zh-CN", "ko-KR"
    )
    for (tag in tags) {
      val s = DecimalFormatSymbols.getInstance(Locale.forLanguageTag(tag))
      // As KeyMaps writes the decimal point: the Arabic decimal separator is shown as ","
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
      fun code(formula: String) = UnlockCode.normalize(formula, s.groupingSeparator, decimal)

      assertEquals(tag, "735184+962371", code(number("735184") + "+" + number("962371")))
      assertTrue(tag, UnlockCode.isValid(code(number("4829") + "+" + number("3051"))))
      assertTrue(tag, UnlockCode.isActivationCode(code(number("482917") + "×" + number("305186"))))
      assertFalse(tag, UnlockCode.isValid(code(number("735184", "5") + "+" + number("962371"))))
      assertFalse(tag, UnlockCode.isActivationCode(code(number("482917") + "×" + number("305186", "5"))))
    }
  }

  @Test
  fun validatesStrictly() {
    assertTrue(UnlockCode.isValid("123456+654321"))
    assertTrue(UnlockCode.isValid("999999/100000"))
    assertTrue(UnlockCode.isValid("100000-999999"))
    assertTrue(UnlockCode.isValid("555555*555555"))
    // 2 to 6 digits per number
    assertTrue(UnlockCode.isValid("12+34"))
    assertTrue(UnlockCode.isValid("10-99"))
    assertTrue(UnlockCode.isValid("4829+3051"))
    assertTrue(UnlockCode.isValid("12345+654321"))
    assertTrue(UnlockCode.isValid("123456+65432"))
    assertTrue(UnlockCode.isValid("123456/12"))
    assertFalse(UnlockCode.isValid("1+34"))
    assertFalse(UnlockCode.isValid("12+3"))
    assertFalse(UnlockCode.isValid("02+34"))
    assertFalse(UnlockCode.isValid("12+04"))
    assertFalse(UnlockCode.isValid("023456+654321"))
    assertFalse(UnlockCode.isValid("123456+054321"))
    assertFalse(UnlockCode.isValid("1234567+654321"))
    assertFalse(UnlockCode.isValid("123456+6543210"))
    assertFalse(UnlockCode.isValid("123456^654321"))
    assertFalse(UnlockCode.isValid("123456+-654321"))
    assertFalse(UnlockCode.isValid("123456+654321+1"))
    assertFalse(UnlockCode.isValid("123456654321"))
    assertFalse(UnlockCode.isValid(""))
    assertFalse(UnlockCode.isValid(UnlockCode.normalize("123456+654321)")))
    assertFalse(UnlockCode.isValid(UnlockCode.normalize("sin(123456)+654321")))
  }

  @Test
  fun verifiesOnlyTheStoredCode() {
    val file = File(tmp.root, "record")
    val store = UnlockCodeStore(file, FakeCipher(), UnlockCodeHasher(BcArgon2id))
    assertFalse(store.hasCode())
    assertFalse(store.verify("123456+654321"))
    store.setCode("123456+654321")
    assertTrue(store.hasCode())
    assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("123456"))
    assertTrue(store.verify("123456+654321"))
    assertTrue(store.verify(UnlockCode.normalize("123.456 + 654.321", '.', ',')))
    assertFalse(store.verify("123456-654321"))
    assertFalse(store.verify("123456+654322"))
    assertFalse(store.verify("654321+123456"))
    assertFalse(store.verify("123456+654321+0"))
  }

  @Test
  fun recordHoldsAlgorithmParametersSaltAndHash() {
    val record = UnlockCodeHasher(BcArgon2id).hash("123456+654321")
    val parts = record.split('$')
    assertEquals("argon2id", parts[1])
    assertEquals("v=19", parts[2])
    assertEquals("m=65536,t=3,p=1", parts[3])
    assertEquals(16, java.util.Base64.getDecoder().decode(parts[4]).size)
    assertEquals(32, java.util.Base64.getDecoder().decode(parts[5]).size)
    // A new random salt for every hash
    assertFalse(record == UnlockCodeHasher(BcArgon2id).hash("123456+654321"))
  }

  @Test
  fun rejectsChangedRecords() {
    val hasher = UnlockCodeHasher(BcArgon2id)
    val record = hasher.hash("123456+654321")
    assertTrue(hasher.verify("123456+654321", record))
    val parts = record.split('$').toMutableList()
    val hash = parts[5].toCharArray()
    hash[0] = if (hash[0] == 'A') 'B' else 'A'
    parts[5] = String(hash)
    assertFalse(hasher.verify("123456+654321", parts.joinToString("$")))
    assertFalse(hasher.verify("123456+654321", record.replace("argon2id", "argon2i")))
    assertFalse(hasher.verify("123456+654321", record.replace("m=65536", "m=1048576")))
    assertFalse(hasher.verify("123456+654321", "garbage"))

    val file = File(tmp.root, "record")
    val store = UnlockCodeStore(file, FakeCipher(), UnlockCodeHasher(BcArgon2id))
    store.setCode("123456+654321")
    val blob = file.readBytes()
    blob[0] = 0
    file.writeBytes(blob)
    assertFalse(store.verify("123456+654321"))
  }

  /**
   * A record stored by the Briefing 05 build (Bouncy Castle Argon2id) must still verify. The same
   * record was checked against the reference C implementation (argon2-cffi), which argon2kt
   * wraps; see the Briefing 05b report.
   */
  @Test
  fun verifiesARecordOfTheBouncyCastleBuild() {
    val record = "\$argon2id\$v=19\$m=65536,t=3,p=1\$diZbgsli0bizbQ21vJQnMQ\$9gUM2lUEVpLeC92JOsqI9KIsxXooFWvmFLmTMgH4/pA"
    val hasher = UnlockCodeHasher(BcArgon2id)
    assertTrue(hasher.verify("123456+654321", record))
    assertFalse(hasher.verify("123456-654321", record))
  }

  @Test
  fun comparesInConstantTime() {
    assertTrue(UnlockCodeHasher.constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 3)))
    assertFalse(UnlockCodeHasher.constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 4)))
    assertFalse(UnlockCodeHasher.constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2)))
  }

  @Test
  fun measuresOneHash() {
    val hasher = UnlockCodeHasher(BcArgon2id)
    hasher.hash("123456+654321") // warm-up
    val runs = 5
    val start = System.nanoTime()
    repeat(runs) { hasher.hash("123456+654321") }
    val ms = (System.nanoTime() - start) / 1_000_000.0 / runs
    // Bouncy Castle on the JVM; the app uses the native implementation, which cannot run here
    println("Argon2id (Bouncy Castle, JVM) m=64 MiB, t=3, p=1: %.0f ms per hash".format(ms))
  }
}
