package chat.simplex.app.unlock

import android.app.Activity
import java.util.WeakHashMap

/**
 * The calculator never shows in the recent apps screen, neither the stored screenshot nor the
 * live window, whatever is on the display: its window is secure (FLAG_SECURE) for its whole
 * life, which also blocks screenshots of the calculator ([ScreenCapture]).
 * All calls on the main thread.
 */
object RecentsPreview {
  // The calculator activities whose window is already secure
  private val applied = WeakHashMap<Activity, Boolean>()

  fun update(activity: Activity) {
    if (applied.put(activity, true) != null) return
    ScreenCapture.secure(activity.window)
  }
}
