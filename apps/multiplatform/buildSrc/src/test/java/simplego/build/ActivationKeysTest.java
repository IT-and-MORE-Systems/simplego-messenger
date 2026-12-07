package simplego.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class ActivationKeysTest {
    private static final String REAL_HEX = "1b7435ca513f0ac6776cc023c60fc48ab93044e1f53059f24321547d1672fa3d";
    private static final String REAL_KEY_ID = "ec1e0a1b8f140a7191ffe7b6a6f71afe";
    private static final String OTHER = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    public void theReleaseListIsTheRealKeyAndPassesTheCheck() {
        assertEquals(1, ActivationKeys.RELEASE.size());
        ActivationKeys.Key k = ActivationKeys.RELEASE.get(0);
        assertEquals("simplego-activation-signing-1", k.name);
        assertEquals(REAL_HEX, k.publicKeyHex);
        assertEquals(REAL_KEY_ID, k.keyIdHex);
        ActivationKeys.checkRelease(ActivationKeys.RELEASE);
        assertEquals("simplego-activation-signing-1=" + REAL_HEX, ActivationKeys.field(ActivationKeys.RELEASE));
    }

    @Test
    public void theKeyIdIsComputedFromThePublicKey() {
        assertEquals(REAL_KEY_ID, ActivationKeys.keyId(REAL_HEX));
        for (ActivationKeys.Key k : ActivationKeys.RELEASE) {
            assertEquals(k.name, ActivationKeys.keyId(k.publicKeyHex), k.keyIdHex);
        }
    }

    @Test
    public void testBuildsTrustTheReleaseKeysAndTheTestKey() {
        List<ActivationKeys.Key> keys = ActivationKeys.testBuild();
        assertEquals(ActivationKeys.RELEASE.size() + 1, keys.size());
        assertTrue(keys.containsAll(ActivationKeys.RELEASE));
        assertTrue(keys.contains(ActivationKeys.TEST_KEY));
        assertEquals("simplego-activation-signing-1=" + REAL_HEX + ",TEST ONLY=" + ActivationKeys.TEST_KEY_HEX,
            ActivationKeys.field(keys));
    }

    @Test
    public void anEmptyReleaseListFails() {
        try {
            ActivationKeys.checkRelease(Collections.<ActivationKeys.Key>emptyList());
            fail("empty release list accepted");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("empty"));
        }
    }

    @Test
    public void aReleaseListWithTheTestKeyFails() {
        ActivationKeys.Key other = new ActivationKeys.Key("other", OTHER, ActivationKeys.keyId(OTHER));
        ActivationKeys.checkRelease(Collections.singletonList(other));
        ActivationKeys.Key[] tests = {
            ActivationKeys.TEST_KEY,
            new ActivationKeys.Key("renamed", " " + ActivationKeys.TEST_KEY_HEX.toUpperCase() + " ", ActivationKeys.TEST_KEY.keyIdHex),
            // the test key's key_id declared for another public key
            new ActivationKeys.Key("other", OTHER, ActivationKeys.TEST_KEY.keyIdHex),
        };
        for (ActivationKeys.Key k : tests) {
            try {
                ActivationKeys.checkRelease(Arrays.asList(other, k));
                fail("release list with the test key accepted: " + k);
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage().contains("TEST ONLY"));
            }
        }
    }

    @Test
    public void aKeyWithTheWrongKeyIdFails() {
        try {
            ActivationKeys.checkRelease(Collections.singletonList(new ActivationKeys.Key("other", OTHER, REAL_KEY_ID)));
            fail("wrong key_id accepted");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("key_id"));
        }
    }

    @Test
    public void aMalformedKeyIsRefused() {
        for (String k : new String[] {"", "abc", OTHER.toUpperCase(), OTHER + "0"}) {
            try {
                ActivationKeys.field(Collections.singletonList(new ActivationKeys.Key("k", k, "")));
                fail("accepted " + k);
            } catch (IllegalArgumentException e) {
                // expected
            }
        }
        try {
            ActivationKeys.field(Collections.singletonList(new ActivationKeys.Key("a=b", OTHER, "")));
            fail("accepted a name with =");
        } catch (IllegalArgumentException e) {
            // expected
        }
    }
}
