package simplego.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import org.junit.Test;

/**
 * Only made-up addresses: none of them is a real server or contact address (the DNS names are under
 * example.com, the IP address is from the documentation range of RFC 5737).
 */
public class SecretFilesTest {
    private static final String FP = "A".repeat(42) + "Q";
    private static final String HOST_A = "a".repeat(52) + "2345.onion";
    private static final String HOST_B = "b".repeat(52) + "6723.onion";
    private static final String DNS_A = "relay1.example.com";
    private static final String DNS_B = "relay2.example.com";
    private static final String SMP_A = "smp://" + FP + ":examplePassword1@" + HOST_A;
    private static final String SMP_B = "smp://" + FP + "=:example-Password_2@" + HOST_B + ":5223";
    private static final String XFTP_A = "xftp://" + FP + ":examplePassword3@" + DNS_A + "," + HOST_A + ":443";
    private static final String SMP_OPEN = "smp://" + FP + "@" + DNS_B + "," + HOST_B;

    private static SecretFiles.Servers servers(String... lines) {
        return SecretFiles.parseServers(Arrays.asList(lines));
    }

    private static String serversError(String... lines) {
        try {
            servers(lines);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        fail("no error");
        return null;
    }

    @Test
    public void parsesMixedServersWithCommentsAndEmptyLines() {
        SecretFiles.Servers s = servers("# our servers", "", SMP_A, "   ", XFTP_A, "  # second smp", "  " + SMP_B + "  ");
        assertEquals(2, s.smp.size());
        assertEquals(1, s.xftp.size());
        assertEquals(SMP_A, s.smp.get(0).address);
        assertEquals(SMP_B, s.smp.get(1).address);
        assertEquals(XFTP_A, s.xftp.get(0).address);
        assertEquals(SecretFiles.Protocol.XFTP, s.xftp.get(0).protocol);
    }

    @Test
    public void takesAnSmpAddressWithoutPasswordButNoXftpAddressWithout() {
        SecretFiles.Servers s = servers(SMP_OPEN, XFTP_A);
        assertEquals(SMP_OPEN, s.smp.get(0).address);
        assertEquals(SMP_OPEN, servers("smp://" + FP + "@" + HOST_B + ":5223", SMP_OPEN, XFTP_A).smp.get(1).address);
        String error = serversError(SMP_OPEN, "xftp://" + FP + "@" + DNS_A + "," + HOST_A);
        assertTrue(error, error.startsWith("servers.txt line 2: the password is missing (required for xftp://)"));
    }

    @Test
    public void takesAnOnionHostWithADnsNameInEitherOrder() {
        SecretFiles.Servers s = servers(
            "smp://" + FP + ":examplePassword1@" + HOST_A + "," + DNS_A,
            "smp://" + FP + ":examplePassword1@" + DNS_B + "," + HOST_B + ":5223",
            "xftp://" + FP + ":examplePassword3@" + HOST_A,
            XFTP_A);
        assertEquals(2, s.smp.size());
        assertEquals(2, s.xftp.size());
    }

    @Test
    public void refusesInvalidLinesWithTheLineNumberButWithoutTheContent() {
        String[][] cases = {
            {"https://" + HOST_A, "not an smp:// or xftp:// address"},
            {"smp://" + FP + HOST_A, "not an smp:// or xftp:// address"},
            {"xftp://" + FP + "@" + HOST_A, "the password is missing (required for xftp://)"},
            {"xftp://" + FP + ":@" + HOST_A, "the password is missing"},
            {"smp://" + FP + ":@" + HOST_A, "the password is missing"},
            {"smp://" + FP + ":pass/word@" + HOST_A, "the password contains"},
            {"smp://short:examplePassword1@" + HOST_A, "fingerprint is not valid"},
            {"smp://" + FP + ":examplePassword1@" + DNS_A, "not exactly one .onion (v3) host"},
            {"smp://" + FP + ":examplePassword1@" + DNS_A + "," + DNS_B, "not exactly one .onion (v3) host"},
            {"smp://" + FP + "@" + DNS_A + "," + DNS_B, "not exactly one .onion (v3) host"},
            {"smp://" + FP + ":examplePassword1@" + HOST_A + "," + HOST_B, "not exactly one .onion (v3) host"},
            {"smp://" + FP + ":examplePassword1@192.0.2.10," + HOST_A, "an IP address as a host"},
            {"xftp://" + FP + ":examplePassword3@" + HOST_A + ",192.0.2.10:443", "an IP address as a host"},
            {"smp://" + FP + ":examplePassword1@" + DNS_A + ":5223," + HOST_A, "a port inside the host list"},
            {"smp://" + FP + ":examplePassword1@Relay1.Example.com," + HOST_A, "nor a lower-case DNS name"},
            {"smp://" + FP + ":examplePassword1@localhost," + HOST_A, "nor a lower-case DNS name"},
            {"smp://" + FP + ":examplePassword1@relay_1.example.com," + HOST_A, "nor a lower-case DNS name"},
            {"smp://" + FP + ":examplePassword1@," + HOST_A, "nor a lower-case DNS name"},
            {"smp://" + FP + ":examplePassword1@" + "a".repeat(16) + ".onion", "not a .onion (v3) address"},
            {"smp://" + FP + ":examplePassword1@" + HOST_A + ":99999", "the port is not valid"},
            {"smp://" + FP + ":examplePassword1@" + HOST_A + "," + HOST_B + "," + HOST_A, "more than two hosts"},
            {"smp://" + FP + ":examplePässword1@" + HOST_A, "a character that is not allowed"},
            {"SMP://" + FP + ":examplePassword1@" + HOST_A, "not an smp:// or xftp:// address"},
        };
        for (String[] c : cases) {
            String message = serversError("# comment", SMP_A, c[0], XFTP_A);
            assertTrue(message, message.startsWith("servers.txt line 3: "));
            assertTrue(message, message.contains(c[1]));
            assertFalse(message, message.contains("examplePassword") || message.contains("example.com") || message.contains(".onion@"));
            assertFalse(message, message.contains(HOST_A) || message.contains(FP) || message.contains("relay") || message.contains("192.0.2"));
        }
    }

    @Test
    public void refusesDuplicatesAndMissingProtocols() {
        assertTrue(serversError(SMP_A, XFTP_A, SMP_A).startsWith("servers.txt line 3: the same server twice"));
        assertEquals("servers.txt: no valid smp:// server", serversError("# only files", XFTP_A));
        assertEquals("servers.txt: no valid xftp:// server", serversError(SMP_A, SMP_B));
        assertEquals("servers.txt: no valid smp:// server", serversError("", "# nothing"));
    }

    @Test
    public void escapesTheGeneratedJavaStrings() {
        String odd = "smp://" + FP + ":pa\"ss\\word@" + HOST_A;
        String source = SecretFiles.javaSource(servers(odd, XFTP_A));
        assertTrue(source.contains("\"smp://" + FP + ":pa\\\"ss\\\\word@" + HOST_A + "\""));
        assertTrue(source.startsWith("package chat.simplex.app.servers;"));
    }

    @Test
    public void theGeneratedSourceHasNoSupportAddress() {
        // Support is chosen per customer (activation file); the APK has no built-in support address
        String source = SecretFiles.javaSource(servers(SMP_A, XFTP_A));
        assertFalse(source.contains("SUPPORT"));
        assertFalse(source.contains("simplex:/") || source.contains("https://"));
        assertTrue(source.contains("String[] SMP") && source.contains("String[] XFTP"));
    }
}
