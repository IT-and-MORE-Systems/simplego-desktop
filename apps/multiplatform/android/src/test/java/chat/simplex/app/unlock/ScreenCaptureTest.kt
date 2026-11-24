package chat.simplex.app.unlock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenCaptureTest {
  @Test
  fun releaseIsAlwaysSecure() {
    assertFalse(ScreenCapture.allowed("release", switchOn = true))
    assertFalse(ScreenCapture.allowed("release", switchOn = false))
  }

  @Test
  fun debugAndStagingOnlyWithTheSwitch() {
    assertTrue(ScreenCapture.allowed("debug", switchOn = true))
    assertTrue(ScreenCapture.allowed("staging", switchOn = true))
    assertFalse(ScreenCapture.allowed("debug", switchOn = false))
    assertFalse(ScreenCapture.allowed("staging", switchOn = false))
  }

  @Test
  fun unknownBuildTypesAreSecure() {
    assertFalse(ScreenCapture.allowed("benchmark", switchOn = true))
    assertFalse(ScreenCapture.allowed("", switchOn = true))
  }
}
