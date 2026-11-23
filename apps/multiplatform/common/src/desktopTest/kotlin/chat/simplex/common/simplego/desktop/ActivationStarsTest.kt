package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.ui.SgStars
import kotlin.math.abs
import kotlin.math.round
import kotlin.test.*

class ActivationStarsTest {
  private val sizes = listOf(1100f to 700f, 1280f to 800f, 1366f to 768f, 1920f to 1080f, 2560f to 1440f, 3840f to 2160f)

  @Test
  fun aWindowOfTheDesignSizeShowsTheDesignFrame() {
    val design = SgStars.make(pairs = 26, height = 800.0).map { Triple(it.left, it.top, (round(it.opacity * 0.6 * 100) / 100).toFloat()) }
    val window = ActivationStars.window(1280f, 800f).map { Triple(it.left, it.top, it.opacity) }
    assertEquals(design.size, window.size)
    for ((d, w) in design.zip(window)) {
      assertEquals(d.first, w.first, 0.001f)
      assertEquals(d.second, w.second, 0.001f)
      assertEquals(d.third, w.third)
    }
    assertTrue(window.all { it.third in 0.18f..0.36f })
  }

  @Test
  fun theStarsReachEveryEdgeOfTheWindow() {
    for ((w, h) in sizes) {
      val stars = ActivationStars.window(w, h).filter { it.left >= 0f && it.top >= 0f && it.left < w && it.top < h }
      // each 320 x 400 cell of the window holds stars, so no edge or corner is plain ground
      var x = 0f
      while (x + 320f <= w) {
        var y = 0f
        while (y + 400f <= h) {
          val x0 = x
          val y0 = y
          assertTrue(stars.any { it.left >= x0 && it.left < x0 + 320f && it.top >= y0 && it.top < y0 + 400f }, "stars in the cell at $x0, $y0 of ${w.toInt()} x ${h.toInt()}")
          y += 400f
        }
        x += 320f
      }
      val corners = listOf(0f to 0f, w - 640f to 0f, 0f to h - 400f, w - 640f to h - 400f)
      for ((cx, cy) in corners) {
        assertTrue(stars.any { it.left >= cx && it.left < cx + 640f && it.top >= cy && it.top < cy + 400f }, "a corner of ${w.toInt()} x ${h.toInt()}")
      }
    }
  }

  @Test
  fun theDensitySizesAndOpacitiesStayAsInTheDesign() {
    val designDensity = 52f / (1280f * 800f)
    for ((w, h) in listOf(1920f to 1080f, 2560f to 1440f, 3840f to 2160f)) {
      val stars = ActivationStars.window(w, h).filter { it.left >= 0f && it.top >= 0f && it.left < w && it.top < h }
      val density = stars.size / (w * h)
      assertTrue(abs(density - designDensity) / designDensity < 0.25f, "density at ${w.toInt()} x ${h.toInt()}: $density, design $designDensity")
      assertTrue(stars.all { it.size == 1f || it.size == 1.5f || it.size == 2f })
      assertTrue(stars.all { it.opacity in 0.18f..0.36f })
    }
  }

  @Test
  fun eachStarHasItsMirrorAroundTheMiddleLine() {
    for ((w, h) in sizes) {
      val stars = ActivationStars.window(w, h)
      for (i in stars.indices step 2) {
        val a = stars[i]
        val b = stars[i + 1]
        assertEquals(a.top, b.top)
        assertEquals(a.size, b.size)
        assertEquals(a.opacity, b.opacity)
        assertEquals(w, a.left + b.left + a.size, 0.11f, "pair $i mirrored at ${w.toInt()} x ${h.toInt()}")
      }
    }
  }

  @Test
  fun aResizeKeepsEveryStarInItsPlaceFromTheCentre() {
    fun fromCentre(w: Float, h: Float) = ActivationStars.window(w, h).map { Triple(round((it.left - w / 2) * 100).toInt(), round((it.top - h / 2) * 100).toInt(), it.opacity) }.toSet()
    val small = fromCentre(1280f, 800f)
    val mid = fromCentre(1920f, 1080f)
    val large = fromCentre(2560f, 1440f)
    assertTrue(mid.containsAll(small), "the stars of 1280 x 800 stay where they were at 1920 x 1080")
    assertTrue(large.containsAll(mid), "the stars of 1920 x 1080 stay where they were at 2560 x 1440")
    assertEquals(ActivationStars.window(1920f, 1080f).map { it.left to it.top }, ActivationStars.window(1920f, 1080f).map { it.left to it.top }, "the same window gives the same sky")
    assertEquals(ActivationStars.DESIGN_SEED, ActivationStars.seed(0, 0))
    val seeds = (-3..3).flatMap { r -> (0..3).map { c -> ActivationStars.seed(c, r) } }
    assertEquals(seeds.size, seeds.toSet().size, "each tile has its own seed")
  }
}
