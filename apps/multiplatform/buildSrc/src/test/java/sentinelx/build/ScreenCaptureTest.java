package sentinelx.build;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class ScreenCaptureTest {
    @Test
    public void readsTheKey() {
        assertFalse(ScreenCapture.parse(null));
        assertFalse(ScreenCapture.parse(""));
        assertFalse(ScreenCapture.parse("false"));
        assertTrue(ScreenCapture.parse("true"));
        assertTrue(ScreenCapture.parse(" true "));
        for (String value : new String[] {"yes", "1", "TRUE", "on"}) {
            try {
                ScreenCapture.parse(value);
                fail("accepted " + value);
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage().contains(ScreenCapture.KEY));
            }
        }
    }

    @Test
    public void failsAReleaseBuildOnlyWithTheSwitchOn() {
        ScreenCapture.checkRelease(false, false);
        ScreenCapture.checkRelease(false, true);
        ScreenCapture.checkRelease(true, false);
        try {
            ScreenCapture.checkRelease(true, true);
            fail("release built with the switch on");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("debug and staging builds only"));
        }
    }
}
