package themythofcrawl.project;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Assumptions;

/** The Apps Script of the team sheet, run by node as Google would run it. */
public final class RunningHub implements AutoCloseable {
    private final Process node;
    public final String url;

    public RunningHub(Path dir) throws Exception {
        this(dir, SheetHub.script());
    }

    public RunningHub(Path dir, String script) throws Exception {
        boolean has;
        try {
            has = new ProcessBuilder("node", "--version").start().waitFor() == 0;
        } catch (Exception e) {
            has = false;
        }
        Assumptions.assumeTrue(has, "node is not installed");
        Files.createDirectories(dir);
        Path gs = dir.resolve("hub.gs"), harness = dir.resolve("harness.js");
        Files.writeString(gs, script);
        try (var in = RunningHub.class.getResourceAsStream("/hub/harness.js")) {
            Files.write(harness, in.readAllBytes());
        }
        node = new ProcessBuilder("node", harness.toString(), gs.toString(), "0").redirectErrorStream(true).start();
        String line = new BufferedReader(new InputStreamReader(node.getInputStream(), StandardCharsets.UTF_8)).readLine();
        if (line == null || !line.startsWith("READY ")) {
            throw new IllegalStateException(line);
        }
        url = "http://127.0.0.1:" + line.substring(6).trim();
    }

    @Override
    public void close() {
        node.destroyForcibly();
    }
}
