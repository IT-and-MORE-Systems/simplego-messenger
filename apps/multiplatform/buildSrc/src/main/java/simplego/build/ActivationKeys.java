package simplego.build;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The Ed25519 public keys the phone trusts for activation and update files (activation file
 * format, section 9), per build type, compiled into BuildConfig.SIMPLEGO_ACTIVATION_KEYS.
 *
 * Debug and staging (our test builds) trust the TEST ONLY key of the test vectors. The release
 * list is empty until the real activation key exists (B19b); a release build fails if the test
 * key is in its list.
 */
public final class ActivationKeys {
    /** The TEST ONLY public key of the test vectors (keys/sxact-TEST-ONLY-signing-key.pub). */
    public static final String TEST_KEY_HEX = "7e632f9ed88c102d35eb087388cdc7601b9c9f70d24bb81c921fc22d651a51d4";

    /** The keys of a release build, as 64 lowercase hex characters each. */
    public static final List<String> RELEASE = Collections.emptyList();

    private ActivationKeys() {
    }

    /** The keys of a test build (debug, staging): the release keys and the test key. */
    public static List<String> testBuild() {
        List<String> keys = new ArrayList<>(RELEASE);
        keys.add(TEST_KEY_HEX);
        return keys;
    }

    /** The BuildConfig value: the keys joined by ",". */
    public static String field(List<String> keys) {
        for (String k : keys) {
            if (!k.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("an activation key must be 64 lowercase hex characters");
            }
        }
        return String.join(",", keys);
    }

    /** Fails if the list of a release build contains the TEST ONLY key. */
    public static void checkRelease(List<String> releaseKeys) {
        for (String k : releaseKeys) {
            if (k.trim().toLowerCase(Locale.ROOT).equals(TEST_KEY_HEX)) {
                throw new IllegalStateException(
                    "the TEST ONLY activation key is in the release key list: a release build must not trust it");
            }
        }
    }
}
