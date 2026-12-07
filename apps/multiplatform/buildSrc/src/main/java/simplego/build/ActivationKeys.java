package simplego.build;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The Ed25519 public keys the phone trusts for activation and update files (activation file
 * format, section 9), per build type, compiled into BuildConfig.SIMPLEGO_ACTIVATION_KEYS as
 * "name=hex" entries joined by ",".
 *
 * A release build trusts the keys of {@link #RELEASE}. Debug and staging (our test builds) trust
 * the release keys and the TEST ONLY key of the test vectors. Every release build runs
 * {@link #checkRelease}: it fails if the release list is empty, if it holds the TEST ONLY key (by
 * public key or key_id) or if a key does not have its declared key_id.
 *
 * Rotation (section 9): a new key is added to RELEASE by an app update (one line), the old key is
 * removed by a later update (one line), once every installation has the new one.
 */
public final class ActivationKeys {
    /** A trusted key: its name, its public key and its key_id (first 16 bytes of SHA-256), as lowercase hex. */
    public static final class Key {
        public final String name;
        public final String publicKeyHex;
        public final String keyIdHex;

        public Key(String name, String publicKeyHex, String keyIdHex) {
            this.name = name;
            this.publicKeyHex = publicKeyHex;
            this.keyIdHex = keyIdHex;
        }

        @Override
        public String toString() {
            return name + " (key_id " + keyIdHex + ")";
        }
    }

    /** The TEST ONLY public key of the test vectors (keys/sxact-TEST-ONLY-signing-key.pub). */
    public static final String TEST_KEY_HEX = "7e632f9ed88c102d35eb087388cdc7601b9c9f70d24bb81c921fc22d651a51d4";
    public static final Key TEST_KEY = new Key("TEST ONLY", TEST_KEY_HEX, keyId(TEST_KEY_HEX));

    /** The keys of a release build, one line each. */
    public static final List<Key> RELEASE = Collections.unmodifiableList(Arrays.asList(
        new Key("simplego-activation-signing-1", "1b7435ca513f0ac6776cc023c60fc48ab93044e1f53059f24321547d1672fa3d", "ec1e0a1b8f140a7191ffe7b6a6f71afe")
    ));

    private ActivationKeys() {
    }

    /** The keys of a test build (debug, staging): the release keys and the test key. */
    public static List<Key> testBuild() {
        List<Key> keys = new ArrayList<>(RELEASE);
        keys.add(TEST_KEY);
        return keys;
    }

    /** The BuildConfig value: "name=hex" per key, joined by ",". */
    public static String field(List<Key> keys) {
        List<String> entries = new ArrayList<>();
        for (Key k : keys) {
            if (!k.publicKeyHex.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("an activation key must be 64 lowercase hex characters");
            }
            if (!k.name.matches("[A-Za-z0-9 -]+")) {
                throw new IllegalArgumentException("an activation key name must be letters, digits, spaces and hyphens");
            }
            entries.add(k.name + "=" + k.publicKeyHex);
        }
        return String.join(",", entries);
    }

    /** The key_id of a public key: the first 16 bytes of SHA-256 over the 32 raw bytes, as lowercase hex. */
    public static String keyId(String publicKeyHex) {
        String hex = publicKeyHex.trim().toLowerCase(Locale.ROOT);
        if (!hex.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("an activation key must be 64 hex characters");
        }
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) {
            key[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        }
        byte[] digest;
        try {
            digest = MessageDigest.getInstance("SHA-256").digest(key);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            sb.append(String.format("%02x", digest[i] & 0xff));
        }
        return sb.toString();
    }

    /**
     * The checks of every release build. Fails if the list is empty, if a key does not have its
     * declared key_id, or if the TEST ONLY key is in it by public key or by key_id.
     */
    public static void checkRelease(List<Key> releaseKeys) {
        if (releaseKeys.isEmpty()) {
            throw new IllegalStateException(
                "the release activation key list is empty: a release build must trust the real activation key");
        }
        for (Key k : releaseKeys) {
            String computed = keyId(k.publicKeyHex);
            String declared = k.keyIdHex.trim().toLowerCase(Locale.ROOT);
            if (computed.equals(TEST_KEY.keyIdHex) || declared.equals(TEST_KEY.keyIdHex)
                || k.publicKeyHex.trim().toLowerCase(Locale.ROOT).equals(TEST_KEY_HEX)) {
                throw new IllegalStateException(
                    "the TEST ONLY activation key is in the release key list (" + k.name + "): a release build must not trust it");
            }
            if (!computed.equals(declared)) {
                throw new IllegalStateException(
                    "the release activation key " + k.name + " has key_id " + computed + ", not the declared " + declared);
            }
        }
    }
}
