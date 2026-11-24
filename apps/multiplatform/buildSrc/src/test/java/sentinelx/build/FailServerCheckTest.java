package sentinelx.build;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class FailServerCheckTest {
    @Test
    public void readsTheKey() {
        assertFalse(FailServerCheck.parse(null));
        assertFalse(FailServerCheck.parse(""));
        assertFalse(FailServerCheck.parse("false"));
        assertTrue(FailServerCheck.parse("true"));
        assertTrue(FailServerCheck.parse(" true "));
        for (String value : new String[] {"yes", "1", "TRUE", "on"}) {
            try {
                FailServerCheck.parse(value);
                fail("accepted " + value);
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage().contains(FailServerCheck.KEY));
            }
        }
    }

    @Test
    public void failsAReleaseBuildOnlyWithTheSwitchOn() {
        FailServerCheck.checkRelease(false, false);
        FailServerCheck.checkRelease(false, true);
        FailServerCheck.checkRelease(true, false);
        try {
            FailServerCheck.checkRelease(true, true);
            fail("release built with the switch on");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains(FailServerCheck.KEY));
            assertTrue(e.getMessage().contains("debug and staging builds only"));
        }
    }
}
