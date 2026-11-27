package chat.simplex.common.simplego.desktop

import chat.simplex.common.BuildConfigCommon

/**
 * SimpleGo: what the app shows about the build (Briefing Desktop 13, 14 and 15). The desktop app's
 * main sets [version] and [commit] from its generated build config at the start; SimpleGo's version
 * is defined only in desktop/build.gradle.kts, as MAJOR.MINOR.PATCH-stage (the repository standard).
 */
object SimpleGoBuild {
  /** The first 9 characters of the commit the app is built from; "unknown" when the build had none. */
  var commit: String = "unknown"

  /** SimpleGo's version, "0.1.0-alpha"; empty until the desktop main sets it. */
  var version: String = ""

  /** The scheme of the repository standard: MAJOR.MINOR.PATCH-stage. */
  val SCHEME = Regex("""^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)-(alpha|beta|rc)(\.[0-9]+)?$""")

  /** The numeric part, as packaging tools need it: "0.1.0". */
  val numericVersion: String get() = version.substringBefore('-')

  /** The version as the app shows it: "0.1.0 alpha". */
  val shownVersion: String get() = version.replaceFirst('-', ' ')

  /** The version of SimpleX Chat the fork is based on. */
  val upstreamVersion: String get() = BuildConfigCommon.DESKTOP_VERSION_NAME

  fun configure(version: String, commit: String) {
    this.version = version
    this.commit = commit
  }

  /**
   * The version line from its template: `sg_version` ("Version %1$s (build %2$s)") under the wordmark,
   * so "SimpleGo" never stands twice (Briefing Desktop 17b, section 2), or `sg_set_version` ("SimpleGo
   * Messenger %1$s (build %2$s)") where no wordmark stands above it.
   */
  fun versionLine(template: String): String = String.format(template, shownVersion, commit)
}
