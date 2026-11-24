package chat.simplex.app.unlock

import android.view.Window
import android.view.WindowManager
import chat.simplex.app.BuildConfig

/**
 * The calculator and the setup are secure windows (FLAG_SECURE): no screenshots, no screen
 * recording and no recents preview. Only our own debug and staging builds can turn this off,
 * with `sentinelx.allowScreenCapture=true` in the git-ignored local.properties; the build script
 * fails a release build with the switch on, and a release build ignores it here as well.
 */
object ScreenCapture {
  val allowed: Boolean
    get() = allowed(BuildConfig.BUILD_TYPE, BuildConfig.SENTINELX_ALLOW_SCREEN_CAPTURE)

  fun allowed(buildType: String, switchOn: Boolean): Boolean =
    switchOn && (buildType == "debug" || buildType == "staging")

  fun secure(window: Window) {
    if (allowed) {
      window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
      window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    }
  }
}
