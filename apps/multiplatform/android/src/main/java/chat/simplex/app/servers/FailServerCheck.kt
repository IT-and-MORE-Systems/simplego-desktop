package chat.simplex.app.servers

import chat.simplex.app.BuildConfig
import chat.simplex.app.unlock.ScreenCapture

/**
 * Test switch `sentinelx.failServerCheck=true` in the git-ignored local.properties: the server
 * check after every chat start fails without applying or touching any server, so that the
 * message of a failed check can be tested on a phone. Same rule as the screen capture switch:
 * debug and staging builds only; the build script fails a release build with the switch on,
 * and a release build ignores it here as well.
 */
object FailServerCheck {
  val on: Boolean
    get() = on(BuildConfig.BUILD_TYPE, BuildConfig.SENTINELX_FAIL_SERVER_CHECK)

  fun on(buildType: String, switchOn: Boolean): Boolean = ScreenCapture.allowed(buildType, switchOn)
}
