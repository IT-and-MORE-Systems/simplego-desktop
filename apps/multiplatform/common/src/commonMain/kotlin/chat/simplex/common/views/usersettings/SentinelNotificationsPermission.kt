package chat.simplex.common.views.usersettings

import androidx.compose.runtime.Composable

/**
 * SENTINEL X: in the notification settings, while the app may not show notifications, a short
 * hint and the button "Allow notifications". Nothing on the desktop.
 */
@Composable
expect fun NotificationsPermissionHint()
