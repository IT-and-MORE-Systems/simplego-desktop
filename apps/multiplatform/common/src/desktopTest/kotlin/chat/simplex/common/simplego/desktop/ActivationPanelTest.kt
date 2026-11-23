package chat.simplex.common.simplego.desktop

import kotlin.test.*

class ActivationPanelTest {
  @Test
  fun thePanelKeepsItsSizeAndOnlyShrinksInASmallWindow() {
    for ((w, h) in listOf(1280f to 800f, 1366f to 768f, 1920f to 1080f, 2560f to 1440f)) {
      assertEquals(1f, ActivationPanel.scale(w, h), "960 x 640 at ${w.toInt()} x ${h.toInt()}, never larger")
    }
    val small = ActivationPanel.scale(1100f, 700f)
    assertTrue(small < 1f, "1100 x 700 has less than 40 dp above and below the panel")
    assertEquals(620f / 640f, small, 0.0001f, "uniformly scaled to fit with 40 dp on each side")
  }
}
