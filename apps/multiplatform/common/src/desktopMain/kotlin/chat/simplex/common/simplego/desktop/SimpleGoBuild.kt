package chat.simplex.common.simplego.desktop

import chat.simplex.common.BuildConfigCommon

/**
 * SimpleGo: what the settings show about the build (Briefing Desktop 13). The desktop app's main
 * sets [commit] from its generated build config at the start.
 */
object SimpleGoBuild {
  /** The first 9 characters of the commit the app is built from; "unknown" when the build had none. */
  var commit: String = "unknown"

  /** The app's version; SimpleGo has no version of its own yet, so it is the desktop version of the build. */
  val version: String get() = BuildConfigCommon.DESKTOP_VERSION_NAME

  /** The version of SimpleX Chat the fork is based on. */
  val upstreamVersion: String get() = BuildConfigCommon.DESKTOP_VERSION_NAME
}
