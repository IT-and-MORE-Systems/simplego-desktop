package chat.simplex.common.views.usersettings

import androidx.compose.runtime.Composable

/**
 * SimpleGo: sets the app language (appLanguage, as the appearance settings do) to "de" or "en".
 * The desktop keeps its own language settings and has no SimpleGo settings page.
 */
@Composable
expect fun rememberSimpleGoLanguageSetter(): (String) -> Unit
