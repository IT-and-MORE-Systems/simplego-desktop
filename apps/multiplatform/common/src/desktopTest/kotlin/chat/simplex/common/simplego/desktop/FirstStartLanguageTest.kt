package chat.simplex.common.simplego.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FirstStartLanguageTest {
  @Test
  fun theFirstStartIsEnglishAndAStoredChoiceIsKept() {
    // a fresh install has no stored language: English, whatever the system's language
    assertEquals("en", FirstStartLanguage.initial(null))
    assertNull(FirstStartLanguage.initial("de"))
    assertNull(FirstStartLanguage.initial("en"))
  }
}
