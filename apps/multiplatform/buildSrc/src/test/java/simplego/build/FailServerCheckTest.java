package simplego.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class FailServerCheckTest {
    @Test
    public void readsTheKey() {
        assertEquals(FailServerCheck.Mode.OFF, FailServerCheck.parse(null));
        assertEquals(FailServerCheck.Mode.OFF, FailServerCheck.parse(""));
        assertEquals(FailServerCheck.Mode.OFF, FailServerCheck.parse("false"));
        assertEquals(FailServerCheck.Mode.ON, FailServerCheck.parse("true"));
        assertEquals(FailServerCheck.Mode.ON, FailServerCheck.parse(" true "));
        assertEquals(FailServerCheck.Mode.ONCE, FailServerCheck.parse("once"));
        assertEquals(FailServerCheck.Mode.ONCE, FailServerCheck.parse(" once "));
        for (String value : new String[] {"yes", "1", "TRUE", "on", "ONCE", "onse", "twice"}) {
            try {
                FailServerCheck.parse(value);
                fail("accepted " + value);
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage().contains(FailServerCheck.KEY));
                assertTrue(e.getMessage().contains("true, once or false"));
            }
        }
    }

    @Test
    public void theBuildConfigValues() {
        assertEquals("off", FailServerCheck.Mode.OFF.value);
        assertEquals("true", FailServerCheck.Mode.ON.value);
        assertEquals("once", FailServerCheck.Mode.ONCE.value);
    }

    @Test
    public void failsAReleaseBuildOnlyWithTheSwitchOn() {
        FailServerCheck.checkRelease(FailServerCheck.Mode.OFF, false);
        FailServerCheck.checkRelease(FailServerCheck.Mode.OFF, true);
        FailServerCheck.checkRelease(FailServerCheck.Mode.ON, false);
        FailServerCheck.checkRelease(FailServerCheck.Mode.ONCE, false);
        for (FailServerCheck.Mode mode : new FailServerCheck.Mode[] {FailServerCheck.Mode.ON, FailServerCheck.Mode.ONCE}) {
            try {
                FailServerCheck.checkRelease(mode, true);
                fail("release built with " + mode.value);
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage().contains(FailServerCheck.KEY + "=" + mode.value));
                assertTrue(e.getMessage().contains("debug and staging builds only"));
            }
        }
    }
}
