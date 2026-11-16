package chat.simplex.common.views.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// SENTINEL X: the logo on the About screen. The Android app sets it to the one
// drawable android/src/main/res/drawable-nodpi/sentinel_logo.png; swapping the
// logo means replacing that file. Not set on desktop.
var sentinelLogo: (@Composable (Modifier) -> Unit)? = null
