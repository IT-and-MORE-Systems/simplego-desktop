package chat.simplex.app.unlock

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import java.util.WeakHashMap

/**
 * Android keeps a screenshot of the calculator for the recent apps screen. While the formula on
 * the display has the shape of a code, that screenshot is turned off, so that a partly or fully
 * typed code never shows there; as soon as the formula is no longer code-shaped (a normal
 * calculation, cleared, evaluated) the calculator shows its preview like any other calculator.
 *
 * API 33 and later: [Activity.setRecentsScreenshotEnabled]. Below API 33 there is no such switch;
 * the calculator window is secure (FLAG_SECURE) while the formula is code-shaped, which also
 * blanks its recents preview, and blocks screenshots for that time.
 * All calls on the main thread.
 */
object RecentsPreview {
  // The state last set per calculator activity, so that the window is changed only on a change
  private val hidden = WeakHashMap<Activity, Boolean>()

  /**
   * Whether [normalized] (the formula reduced by [UnlockCode.normalize]) has the shape of a code:
   * the unlock code format, which includes the activation code format, or, in setup mode,
   * anything typed.
   */
  fun isCodeShaped(normalized: String, setupMode: Boolean): Boolean =
    if (setupMode) normalized.isNotEmpty() else UnlockCode.isValid(normalized)

  fun update(activity: Activity, codeShaped: Boolean) {
    if (hidden[activity] == codeShaped) return
    hidden[activity] = codeShaped
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      activity.setRecentsScreenshotEnabled(!codeShaped)
    } else if (codeShaped) {
      activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
      activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
  }
}
