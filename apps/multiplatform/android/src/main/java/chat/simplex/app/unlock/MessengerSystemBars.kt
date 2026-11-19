package chat.simplex.app.unlock

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * While the messenger is in front, Android's navigation bar and its handle are hidden: the
 * handle bar inside the Start segment of the dock takes its place. A swipe from the edge shows
 * the bars for a moment, and the swipe home works as everywhere. The status bar stays. Only the
 * messenger ([chat.simplex.app.MainActivity]) calls this; the calculator and the setup keep the
 * normal system bars, so that the calculator looks like the system calculator.
 */
object MessengerSystemBars {
  fun hideNavigationBar(activity: Activity) {
    val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.navigationBars())
  }
}
