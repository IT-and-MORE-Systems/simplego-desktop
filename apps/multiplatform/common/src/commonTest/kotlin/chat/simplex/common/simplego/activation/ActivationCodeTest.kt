package chat.simplex.common.simplego.activation

import kotlin.test.Test
import kotlin.test.assertEquals

class ActivationCodeTest {
  private fun canonical(input: String): String = String(assertSuccess(ActivationCode.parse(input), input).canonical, Charsets.US_ASCII)

  @Test
  fun canonicalFormsPassUnchanged() {
    assertEquals("784822+583218", canonical("784822+583218"))
    assertEquals("100000-999999", canonical("100000-999999"))
    assertEquals("482913x105377", canonical("482913x105377"))
    assertEquals("482913:105377", canonical("482913:105377"))
  }

  @Test
  fun cardFormsAreMapped() {
    assertEquals("482913x105377", canonical("482913 × 105377"))
    assertEquals("482913x105377", canonical("482913X105377"))
    assertEquals("482913x105377", canonical("482913*105377"))
    assertEquals("482913:105377", canonical("482913 ÷ 105377"))
    assertEquals("482913:105377", canonical("482913/105377"))
    assertEquals("482913-105377", canonical("482913 − 105377"))
    assertEquals("784822+583218", canonical("784822 + 583218 ="))
    assertEquals("784822+583218", canonical("  78 48 22+583 218=  "))
  }

  @Test
  fun badCodesAreRefusedWithoutTrying() {
    for (input in listOf(
      "", "784822+58321", "784822+5832188", "784822+58321a", "084822+583218", "784822+083218",
      "784822=583218", "784822++83218", "784822+583218==", "=784822+583218", "784822\t+583218",
      "784822–583218", "７８４８２２+583218", "784822 x 583218 x",
    )) {
      assertRefused(RefusalReason.BAD_CODE, ActivationCode.parse(input), input)
    }
  }

  @Test
  fun wipeClearsAndToStringHidesTheCode() {
    val code = assertSuccess(ActivationCode.parse("784822+583218"))
    assertNotContains(code.toString(), "784822")
    assertNotContains(code.toString(), "583218")
    code.wipe()
    assertEquals(List(13) { 0.toByte() }, code.canonical.toList())
  }
}
