package chat.simplex.common.simplego.desktop

import chat.simplex.common.BuildConfigCommon

/**
 * SimpleGo: what the app shows about the build (Briefing Desktop 13 and 14). The desktop app's main
 * sets [commit], [version] and [stage] from its generated build config at the start; SimpleGo's
 * version is defined only in desktop/build.gradle.kts.
 */
object SimpleGoBuild {
  /** The first 9 characters of the commit the app is built from; "unknown" when the build had none. */
  var commit: String = "unknown"

  /** SimpleGo's numeric version, as the packages carry it; empty until the desktop main sets it. */
  var version: String = ""

  /** The stage of the version ("Alpha"); only part of the shown text. */
  var stage: String = ""

  /** The version as it stands under the wordmark: "0.1.0 Alpha". */
  val shownVersion: String get() = listOf(version, stage).filter { it.isNotEmpty() }.joinToString(" ")

  /** The version of SimpleX Chat the fork is based on. */
  val upstreamVersion: String get() = BuildConfigCommon.DESKTOP_VERSION_NAME

  fun configure(version: String, stage: String, commit: String) {
    this.version = version
    this.stage = stage
    this.commit = commit
  }

  /** The version line from its template `sg_set_version` ("Version %1$s · build %2$s"). */
  fun versionLine(template: String): String = String.format(template, shownVersion, commit)
}
