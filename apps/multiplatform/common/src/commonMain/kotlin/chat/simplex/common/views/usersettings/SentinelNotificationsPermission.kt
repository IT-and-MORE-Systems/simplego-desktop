package chat.simplex.common.views.usersettings

import androidx.compose.runtime.Composable

/**
 * SENTINEL X: in the notification settings, while the app may not show notifications, a short
 * hint and the button "Allow notifications". Nothing on the desktop.
 */
@Composable
expect fun NotificationsPermissionHint()

/** SimpleGo: the notifications switch of the settings: whether it is on, and switching it. */
class SimpleGoNotificationsSwitch(val on: Boolean, val set: (Boolean) -> Unit)

/** The switch of the Android settings; the desktop has no such switch and stores nothing. */
@Composable
expect fun rememberSimpleGoNotificationsSwitch(): SimpleGoNotificationsSwitch
