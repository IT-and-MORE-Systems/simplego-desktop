package sentinelx.build;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;

/**
 * Reads the secret files of sentinelx.secretsDir (git-ignored local.properties) and writes the
 * Java source chat.simplex.app.servers.BuiltInSecrets into the build directory. Fails with a
 * message without content if the key, the folder, a file or a valid line is missing. Runs on
 * every build, because the files are outside the project; the source is rewritten only when
 * it changed.
 */
public abstract class GenerateBuiltInSecrets extends DefaultTask {
    public static final String KEY = "sentinelx.secretsDir";

    /** The value of the key, empty if it is not set. */
    @Input
    public abstract Property<String> getSecretsDir();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDir();

    public GenerateBuiltInSecrets() {
        getOutputs().upToDateWhen(task -> false);
    }

    @TaskAction
    public void generate() throws IOException {
        String dirName = getSecretsDir().get().trim();
        if (dirName.isEmpty()) {
            throw new GradleException(KEY + " is missing in apps/multiplatform/local.properties");
        }
        File dir = new File(dirName);
        if (!dir.isDirectory()) throw new GradleException("the folder of " + KEY + " does not exist");
        SecretFiles.Servers servers;
        String support;
        try {
            servers = SecretFiles.parseServers(read(dir, SecretFiles.SERVERS_FILE));
            support = SecretFiles.parseSupportAddress(read(dir, SecretFiles.SUPPORT_FILE));
        } catch (IllegalArgumentException e) {
            throw new GradleException(KEY + ": " + e.getMessage());
        }
        File out = new File(getOutputDir().get().getAsFile(), "chat/simplex/app/servers/BuiltInSecrets.java");
        String source = SecretFiles.javaSource(servers, support);
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        if (!out.isFile() || !java.util.Arrays.equals(Files.readAllBytes(out.toPath()), bytes)) {
            Files.createDirectories(out.getParentFile().toPath());
            Files.write(out.toPath(), bytes);
        }
        getLogger().lifecycle("SENTINEL X secrets: " + servers.smp.size() + " SMP, " + servers.xftp.size()
                + " XFTP, support address present");
    }

    private static List<String> read(File dir, String name) throws IOException {
        File file = new File(dir, name);
        if (!file.isFile()) throw new GradleException(KEY + ": " + name + " is missing");
        return Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
    }
}
