package chat.simplex.common.views.chatlist

import androidx.compose.runtime.Composable

/**
 * SimpleGo: the desktop's own main window after the activation. When [view] is set, MainScreen
 * shows it on the desktop in place of upstream's chat list, user picker and chat view. The desktop
 * sets it before the window opens; Android keeps the default and is not affected.
 */
object SimpleGoMainWindow {
  @Volatile
  var view: (@Composable () -> Unit)? = null
}
