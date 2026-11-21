package chat.simplex.common.ui.theme

import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.platform.Font
import chat.simplex.res.*

// SimpleGo: SpaceGrotesk-Variable.ttf is the variable font (weights 300 to 700) bundled with the
// app, never loaded from the network; each weight is an instance of its weight axis. License text:
// licenses/SpaceGrotesk-OFL.txt in the app's resources.
actual val SpaceGrotesk: FontFamily = FontFamily(
  Font(MRdesktopMain.fonts.spacegrotesk_variable.file, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
  Font(MRdesktopMain.fonts.spacegrotesk_variable.file, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600)))
)
