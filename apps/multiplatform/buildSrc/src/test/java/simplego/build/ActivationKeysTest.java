package simplego.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class ActivationKeysTest {
    private static final String OTHER = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    public void theReleaseListIsEmptyAndPassesTheCheck() {
        assertEquals(Collections.emptyList(), ActivationKeys.RELEASE);
        ActivationKeys.checkRelease(ActivationKeys.RELEASE);
        assertEquals("", ActivationKeys.field(ActivationKeys.RELEASE));
    }

    @Test
    public void testBuildsTrustTheTestKey() {
        assertTrue(ActivationKeys.testBuild().contains(ActivationKeys.TEST_KEY_HEX));
        assertEquals(ActivationKeys.TEST_KEY_HEX, ActivationKeys.field(ActivationKeys.testBuild()));
    }

    @Test
    public void aReleaseListWithTheTestKeyFails() {
        ActivationKeys.checkRelease(Collections.singletonList(OTHER));
        for (String k : new String[] {ActivationKeys.TEST_KEY_HEX, " " + ActivationKeys.TEST_KEY_HEX.toUpperCase() + " "}) {
            try {
                ActivationKeys.checkRelease(Arrays.asList(OTHER, k));
                fail("release list with the test key accepted");
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage().contains("TEST ONLY"));
            }
        }
    }

    @Test
    public void aMalformedKeyIsRefused() {
        for (String k : new String[] {"", "abc", OTHER.toUpperCase(), OTHER + "0"}) {
            try {
                ActivationKeys.field(Collections.singletonList(k));
                fail("accepted " + k);
            } catch (IllegalArgumentException e) {
                // expected
            }
        }
    }
}
