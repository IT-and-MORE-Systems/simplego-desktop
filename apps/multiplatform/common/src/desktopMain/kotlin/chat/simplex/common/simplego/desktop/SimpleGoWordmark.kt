package chat.simplex.common.simplego.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import chat.simplex.res.*

/**
 * SimpleGo: the glyphs of the wordmark, read from the bundled `simplego_wordmark.svg` (a byte copy
 * of `media/simplego-wordmark.svg`): every `<path>` with its `translate(x 0)` and the fill of its
 * group. The SVG painter does not draw the file's flipped view box correctly, so the paths are drawn
 * directly.
 */
internal object SimpleGoWordmark {
  class Glyph(val path: Path, val dx: Float, val fill: Color)

  private val group = Regex("""<g fill="#([0-9a-fA-F]{6})">(.*?)</g>""", RegexOption.DOT_MATCHES_ALL)
  private val pathTag = Regex("""<path transform="translate\(([-0-9.]+) 0\)" d="([^"]+)"/>""")

  fun glyphs(): List<Glyph> {
    val svg = MRdesktopMain.images.simplego_wordmark.let { res ->
      res.resourcesClassLoader.getResourceAsStream(res.filePath)!!.use { it.readBytes().toString(Charsets.UTF_8) }
    }
    return group.findAll(svg).flatMap { g ->
      val fill = Color(0xFF000000 or g.groupValues[1].toLong(16))
      pathTag.findAll(g.groupValues[2]).map { p -> Glyph(PathParser().parsePathString(p.groupValues[2]).toPath(), p.groupValues[1].toFloat(), fill) }
    }.toList()
  }
}
