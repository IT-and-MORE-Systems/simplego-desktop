package chat.simplex.app.setup

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import chat.simplex.app.R
import chat.simplex.common.views.onboarding.sentinelLogo

/**
 * The SENTINEL X logo, shown only on the welcome page of the setup assistant and on the About
 * screen, never in the launcher icon, notifications or anything visible outside the unlocked
 * app. It is the one drawable res/drawable-nodpi/sentinel_logo.png: swapping the logo means
 * replacing that file.
 */
@Composable
fun SentinelLogoImage(modifier: Modifier) {
  Image(painterResource(R.drawable.sentinel_logo), contentDescription = null, modifier = modifier)
}

/** The About screen (common code) shows the logo through this. */
fun installSentinelLogo() {
  sentinelLogo = { modifier -> SentinelLogoImage(modifier) }
}
