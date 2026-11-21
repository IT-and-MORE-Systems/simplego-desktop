package chat.simplex.common.views.onboarding

import androidx.compose.runtime.Composable

/**
 * SimpleGo: the desktop's own first start, the activation. While [isShown] returns true,
 * MainScreen shows [view] instead of upstream's first-start steps and the chat list. The desktop
 * sets both before the window opens; other platforms keep the defaults, which change nothing.
 * [isShown] is called during composition, so it reads Compose state.
 */
object SimpleGoFirstStart {
  @Volatile
  var isShown: () -> Boolean = { false }

  @Volatile
  var view: @Composable () -> Unit = {}
}
