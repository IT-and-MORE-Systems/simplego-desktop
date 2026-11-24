package chat.simplex.app.servers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailServerCheckTest {
  @Test
  fun releaseNeverFailsTheCheck() {
    assertFalse(FailServerCheck.on("release", switchOn = true))
    assertFalse(FailServerCheck.on("release", switchOn = false))
  }

  @Test
  fun debugAndStagingOnlyWithTheSwitch() {
    assertTrue(FailServerCheck.on("debug", switchOn = true))
    assertTrue(FailServerCheck.on("staging", switchOn = true))
    assertFalse(FailServerCheck.on("debug", switchOn = false))
    assertFalse(FailServerCheck.on("staging", switchOn = false))
  }

  @Test
  fun unknownBuildTypesNeverFailTheCheck() {
    assertFalse(FailServerCheck.on("benchmark", switchOn = true))
    assertFalse(FailServerCheck.on("", switchOn = true))
  }
}
