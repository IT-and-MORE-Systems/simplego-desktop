package sentinelx.build;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The secret files of sentinelx.secretsDir: servers.txt (one smp:// or xftp:// address with its
 * password per line) and support-address.txt (one SimpleX contact address). Empty lines and
 * lines starting with "#" are ignored. Every error names the file, the line number and the
 * reason, never the content of a line.
 */
public final class SecretFiles {
    public static final String SERVERS_FILE = "servers.txt";
    public static final String SUPPORT_FILE = "support-address.txt";

    public enum Protocol { SMP, XFTP }

    public static final class Server {
        public final Protocol protocol;
        public final String address;

        Server(Protocol protocol, String address) {
            this.protocol = protocol;
            this.address = address;
        }
    }

    public static final class Servers {
        public final List<Server> smp;
        public final List<Server> xftp;

        Servers(List<Server> smp, List<Server> xftp) {
            this.smp = Collections.unmodifiableList(smp);
            this.xftp = Collections.unmodifiableList(xftp);
        }
    }

    // scheme://fingerprint:password@hosts[:port]
    private static final Pattern ADDRESS = Pattern.compile("^(smp|xftp)://([^:@]*):([^@]*)@(.*)$");
    // The SHA-256 fingerprint of the server's CA certificate, base64url (with or without padding)
    private static final Pattern FINGERPRINT = Pattern.compile("^[A-Za-z0-9_-]{43}=?$");
    private static final Pattern ONION = Pattern.compile("^[a-z2-7]{56}\\.onion$");
    private static final Pattern PORT = Pattern.compile("^[0-9]{1,5}$");

    private SecretFiles() {
    }

    private static boolean ignored(String line) {
        return line.isEmpty() || line.startsWith("#");
    }

    private static boolean printableAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x21 || c > 0x7e) return false;
        }
        return true;
    }

    /** The servers of servers.txt; at least one SMP and one XFTP server. */
    public static Servers parseServers(List<String> lines) {
        List<Server> smp = new ArrayList<>();
        List<Server> xftp = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (ignored(line)) continue;
            String where = SERVERS_FILE + " line " + (i + 1) + ": ";
            Server server = parseServer(line, where);
            if (!seen.add(line)) throw new IllegalArgumentException(where + "the same server twice");
            (server.protocol == Protocol.SMP ? smp : xftp).add(server);
        }
        if (smp.isEmpty()) throw new IllegalArgumentException(SERVERS_FILE + ": no valid smp:// server");
        if (xftp.isEmpty()) throw new IllegalArgumentException(SERVERS_FILE + ": no valid xftp:// server");
        return new Servers(smp, xftp);
    }

    private static Server parseServer(String line, String where) {
        if (!printableAscii(line)) throw new IllegalArgumentException(where + "a character that is not allowed");
        Matcher m = ADDRESS.matcher(line);
        if (!m.matches()) {
            throw new IllegalArgumentException(where + "not an smp:// or xftp:// address with a password");
        }
        if (!FINGERPRINT.matcher(m.group(2)).matches()) {
            throw new IllegalArgumentException(where + "the server fingerprint is not valid");
        }
        String password = m.group(3);
        if (password.isEmpty()) throw new IllegalArgumentException(where + "the password is missing");
        if (password.contains("/")) throw new IllegalArgumentException(where + "the password contains \"/\"");
        String hosts = m.group(4);
        int colon = hosts.lastIndexOf(':');
        if (colon >= 0) {
            String port = hosts.substring(colon + 1);
            if (!PORT.matcher(port).matches() || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535) {
                throw new IllegalArgumentException(where + "the port is not valid");
            }
            hosts = hosts.substring(0, colon);
        }
        String[] names = hosts.split(",", -1);
        if (names.length > 2) throw new IllegalArgumentException(where + "more than two hosts");
        for (String name : names) {
            if (!ONION.matcher(name).matches()) {
                throw new IllegalArgumentException(where + "a host that is not a .onion (v3) address");
            }
        }
        return new Server(m.group(1).equals("smp") ? Protocol.SMP : Protocol.XFTP, line);
    }

    /** The one contact address of support-address.txt. */
    public static String parseSupportAddress(List<String> lines) {
        String address = null;
        for (String raw : lines) {
            String line = raw.trim();
            if (ignored(line)) continue;
            if (address != null) throw new IllegalArgumentException(SUPPORT_FILE + ": more than one address");
            address = line;
        }
        if (address == null) throw new IllegalArgumentException(SUPPORT_FILE + ": no address");
        boolean scheme = address.startsWith("simplex:/") || address.startsWith("https://");
        if (!scheme || !address.contains("#") || !printableAscii(address)) {
            throw new IllegalArgumentException(SUPPORT_FILE + ": not a SimpleX contact address");
        }
        return address;
    }

    private static String javaString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String javaArray(List<Server> servers) {
        StringBuilder b = new StringBuilder("{");
        for (int i = 0; i < servers.size(); i++) {
            b.append(i == 0 ? "\n        " : ",\n        ").append(javaString(servers.get(i).address));
        }
        return b.append("\n    }").toString();
    }

    /** The generated Java source of chat.simplex.app.servers.BuiltInSecrets. */
    public static String javaSource(Servers servers, String supportAddress) {
        return "package chat.simplex.app.servers;\n\n"
                + "// Generated at build time from sentinelx.secretsDir (buildSrc GenerateBuiltInSecrets).\n"
                + "// Never in the source tree.\n"
                + "public final class BuiltInSecrets {\n"
                + "    private BuiltInSecrets() {\n    }\n\n"
                + "    public static final String[] SMP = " + javaArray(servers.smp) + ";\n\n"
                + "    public static final String[] XFTP = " + javaArray(servers.xftp) + ";\n\n"
                + "    public static final String SUPPORT_ADDRESS = " + javaString(supportAddress) + ";\n"
                + "}\n";
    }
}
