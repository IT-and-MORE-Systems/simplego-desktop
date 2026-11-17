package chat.simplex.app.unlock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentsPreviewTest {
  private fun shaped(formula: String, setupMode: Boolean = false) =
    RecentsPreview.isCodeShaped(UnlockCode.normalize(formula, ',', '.'), setupMode)

  @Test
  fun hidesThePreviewOnlyWhileACodeIsShown() {
    // Unlock and activation code format
    assertTrue(shaped("735,184+962,371"))
    assertTrue(shaped("482,917×305,186"))
    assertTrue(shaped("4,829+3,051"))
    assertTrue(shaped("12+75"))
    // Normal calculations, cleared, evaluated (the display passes no formula in the result state)
    assertFalse(shaped(""))
    assertFalse(shaped("12+7"))
    assertFalse(shaped("3.5×2"))
    assertFalse(shaped("735,184"))
    assertFalse(shaped("735,184+962,371.5"))
    assertFalse(shaped("sin(30)"))
    // Setup mode: anything typed
    assertTrue(shaped("7", setupMode = true))
    assertTrue(shaped("12+7", setupMode = true))
    assertFalse(shaped("", setupMode = true))
  }
}
