package chat.simplex.common.simplego.desktop

import chat.simplex.common.BuildConfigCommon
import chat.simplex.res.*
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SimpleGoBuildTest {
  @Test
  fun theVersionLineIsSimpleGosOwnInEnglishAndGerman() {
    val before = SimpleGoBuild.version to SimpleGoBuild.commit
    try {
      SimpleGoBuild.configure("0.1.0-alpha", "69ee29155")
      assertEquals("0.1.0 alpha", SimpleGoBuild.shownVersion)
      assertEquals("0.1.0", SimpleGoBuild.numericVersion)
      val en = SimpleGoBuild.versionLine(MRdesktopMain.strings.sg_set_version.localized(Locale.ENGLISH))
      val de = SimpleGoBuild.versionLine(MRdesktopMain.strings.sg_set_version.localized(Locale.GERMAN))
      // the repository standard: "SimpleGo <app> 0.1.0 alpha (build N)"
      assertEquals("SimpleGo Messenger 0.1.0 alpha (build 69ee29155)", en)
      assertEquals("SimpleGo Messenger 0.1.0 alpha (Build 69ee29155)", de)
      // under the wordmark: the version only, never "SimpleGo" twice
      assertEquals("Version 0.1.0 alpha (build 69ee29155)", SimpleGoBuild.versionLine(MRdesktopMain.strings.sg_version.localized(Locale.ENGLISH)))
      assertEquals("Version 0.1.0 alpha (Build 69ee29155)", SimpleGoBuild.versionLine(MRdesktopMain.strings.sg_version.localized(Locale.GERMAN)))
      // upstream's version is no longer shown as SimpleGo's; the about card names it as the base
      for (line in listOf(en, de)) assertFalse(line.contains(BuildConfigCommon.DESKTOP_VERSION_NAME), line)
      assertEquals(BuildConfigCommon.DESKTOP_VERSION_NAME, SimpleGoBuild.upstreamVersion)
      assertEquals(
        "Based on SimpleX Chat ${BuildConfigCommon.DESKTOP_VERSION_NAME}",
        String.format(MRdesktopMain.strings.sg_set_based_on.localized(Locale.ENGLISH), SimpleGoBuild.upstreamVersion)
      )
    } finally {
      SimpleGoBuild.configure(before.first, before.second)
    }
  }

  @Test
  fun theSchemeOfTheRepositoryStandard() {
    for (v in listOf("0.1.0-alpha", "1.2.3-beta", "2.0.0-rc.1")) assertTrue(SimpleGoBuild.SCHEME.matches(v), v)
    for (v in listOf("0.1.0", "0.1.0 Alpha", "0.1.0-Alpha", "01.1.0-alpha", "0.1-alpha")) assertFalse(SimpleGoBuild.SCHEME.matches(v), v)
  }
}
