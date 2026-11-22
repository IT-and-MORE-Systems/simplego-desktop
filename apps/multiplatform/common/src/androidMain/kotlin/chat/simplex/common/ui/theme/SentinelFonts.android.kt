package chat.simplex.common.ui.theme

import androidx.compose.ui.text.font.*
import chat.simplex.common.R

// res/font/space_grotesk.ttf is the variable font (weights 300 to 700); each weight is an
// instance of its weight axis
actual val SpaceGrotesk: FontFamily = FontFamily(
  Font(R.font.space_grotesk, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
  Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
  // SimpleGo: the GO label
  Font(R.font.space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)
