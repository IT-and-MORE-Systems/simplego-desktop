package chat.simplex.desktop

import chat.simplex.common.simplego.desktop.SimpleGoBuild
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SimpleGoVersionTest {
  @Test
  fun theBuildCarriesSimpleGosOwnVersion() {
    // defined once in desktop/build.gradle.kts, after the repository standard, and generated into the build config
    assertEquals("0.1.0-alpha", ActivationBuildConfig.VERSION)
    assertTrue(SimpleGoBuild.SCHEME.matches(ActivationBuildConfig.VERSION))
    assertNotEquals(SimpleGoBuild.upstreamVersion, ActivationBuildConfig.VERSION)
    configureSimpleGoBuild()
    assertEquals("0.1.0-alpha", SimpleGoBuild.version)
    assertEquals("0.1.0 alpha", SimpleGoBuild.shownVersion)
    assertEquals("0.1.0", SimpleGoBuild.numericVersion)
    assertEquals(ActivationBuildConfig.BUILD_COMMIT, SimpleGoBuild.commit)
  }
}
