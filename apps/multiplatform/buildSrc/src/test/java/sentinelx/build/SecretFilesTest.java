package sentinelx.build;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Only made-up addresses: none of them is a real server or contact address. */
public class SecretFilesTest {
    private static final String FP = "A".repeat(42) + "Q";
    private static final String HOST_A = "a".repeat(52) + "2345.onion";
    private static final String HOST_B = "b".repeat(52) + "6723.onion";
    private static final String SMP_A = "smp://" + FP + ":examplePassword1@" + HOST_A;
    private static final String SMP_B = "smp://" + FP + "=:example-Password_2@" + HOST_B + ":5223";
    private static final String XFTP_A = "xftp://" + FP + ":examplePassword3@" + HOST_A + "," + HOST_B + ":443";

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
    public void refusesInvalidLinesWithTheLineNumberButWithoutTheContent() {
        String[][] cases = {
            {"https://" + HOST_A, "not an smp:// or xftp:// address"},
            {"smp://" + FP + "@" + HOST_A, "not an smp:// or xftp:// address"},
            {"smp://" + FP + ":@" + HOST_A, "the password is missing"},
            {"smp://" + FP + ":pass/word@" + HOST_A, "the password contains"},
            {"smp://short:examplePassword1@" + HOST_A, "fingerprint is not valid"},
            {"smp://" + FP + ":examplePassword1@smp.example.com", "not a .onion (v3) address"},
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
            assertFalse(message, message.contains(HOST_A) || message.contains(FP));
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
    public void parsesTheSupportAddress() {
        String longLink = "simplex:/contact#/?v=2-7&smp=smp%3A%2F%2Fexample";
        String shortLink = "https://" + HOST_A + "/a#exampleLinkKey";
        assertEquals(longLink, SecretFiles.parseSupportAddress(Arrays.asList("# support", "", " " + longLink + " ")));
        assertEquals(shortLink, SecretFiles.parseSupportAddress(List.of(shortLink)));
    }

    @Test
    public void refusesSupportFilesWithoutExactlyOneAddress() {
        String[][] cases = {
            {"", "# nothing"},
            {"simplex:/contact#/?v=2-7&smp=a", "simplex:/contact#/?v=2-7&smp=b"},
            {"http://example.com/a#key"},
            {"simplex:/contact"},
            {"simplex:/contact#/?v=2 7"},
        };
        String[] expected = {"no address", "more than one address", "not a SimpleX contact address",
            "not a SimpleX contact address", "not a SimpleX contact address"};
        for (int i = 0; i < cases.length; i++) {
            try {
                SecretFiles.parseSupportAddress(Arrays.asList(cases[i]));
                fail("no error for case " + i);
            } catch (IllegalArgumentException e) {
                assertEquals("support-address.txt: " + expected[i], e.getMessage());
            }
        }
    }

    @Test
    public void escapesTheGeneratedJavaStrings() {
        String odd = "smp://" + FP + ":pa\"ss\\word@" + HOST_A;
        String source = SecretFiles.javaSource(servers(odd, XFTP_A), "simplex:/contact#/?x=\"y\"");
        assertTrue(source.contains("\"smp://" + FP + ":pa\\\"ss\\\\word@" + HOST_A + "\""));
        assertTrue(source.contains("SUPPORT_ADDRESS = \"simplex:/contact#/?x=\\\"y\\\"\";"));
        assertTrue(source.startsWith("package chat.simplex.app.servers;"));
    }
}
