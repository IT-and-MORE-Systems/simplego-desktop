package chat.simplex.common.simplego.desktop

import chat.simplex.common.BuildConfigCommon
import chat.simplex.res.*
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SimpleGoBuildTest {
  @Test
  fun theVersionLineIsSimpleGosOwnInEnglishAndGerman() {
    val before = Triple(SimpleGoBuild.version, SimpleGoBuild.stage, SimpleGoBuild.commit)
    try {
      SimpleGoBuild.configure("0.1.0", "Alpha", "69ee29155")
      assertEquals("0.1.0 Alpha", SimpleGoBuild.shownVersion)
      val en = SimpleGoBuild.versionLine(MRdesktopMain.strings.sg_set_version.localized(Locale.ENGLISH))
      val de = SimpleGoBuild.versionLine(MRdesktopMain.strings.sg_set_version.localized(Locale.GERMAN))
      assertEquals("Version 0.1.0 Alpha · build 69ee29155", en)
      assertEquals("Version 0.1.0 Alpha · Build 69ee29155", de)
      // upstream's version is no longer shown as SimpleGo's; the about card names it as the base
      for (line in listOf(en, de)) assertFalse(line.contains(BuildConfigCommon.DESKTOP_VERSION_NAME), line)
      assertEquals(BuildConfigCommon.DESKTOP_VERSION_NAME, SimpleGoBuild.upstreamVersion)
      assertEquals(
        "Based on SimpleX Chat ${BuildConfigCommon.DESKTOP_VERSION_NAME}",
        String.format(MRdesktopMain.strings.sg_set_based_on.localized(Locale.ENGLISH), SimpleGoBuild.upstreamVersion)
      )
    } finally {
      SimpleGoBuild.configure(before.first, before.second, before.third)
    }
  }
}
