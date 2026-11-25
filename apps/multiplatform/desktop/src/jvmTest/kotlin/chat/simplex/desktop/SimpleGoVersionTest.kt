package chat.simplex.desktop

import chat.simplex.common.simplego.desktop.SimpleGoBuild
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SimpleGoVersionTest {
  @Test
  fun theBuildCarriesSimpleGosOwnVersion() {
    // defined once in desktop/build.gradle.kts and generated into the build config
    assertEquals("0.1.0", ActivationBuildConfig.VERSION)
    assertEquals("Alpha", ActivationBuildConfig.STAGE)
    assertNotEquals(SimpleGoBuild.upstreamVersion, ActivationBuildConfig.VERSION)
    configureSimpleGoBuild()
    assertEquals("0.1.0", SimpleGoBuild.version)
    assertEquals("0.1.0 Alpha", SimpleGoBuild.shownVersion)
    assertEquals(ActivationBuildConfig.BUILD_COMMIT, SimpleGoBuild.commit)
  }
}
