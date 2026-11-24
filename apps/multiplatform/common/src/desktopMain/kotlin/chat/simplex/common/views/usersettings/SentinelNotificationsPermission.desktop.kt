package chat.simplex.common.views.usersettings

import androidx.compose.runtime.Composable

@Composable
actual fun NotificationsPermissionHint() {}

@Composable
actual fun rememberSimpleGoNotificationsSwitch(): SimpleGoNotificationsSwitch = SimpleGoNotificationsSwitch(on = false, set = {})
