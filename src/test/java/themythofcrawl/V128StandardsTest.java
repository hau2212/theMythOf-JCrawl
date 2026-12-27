package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * V_12.8: the PortSwigger extension standards this project follows (docs/STANDARDS.md), checked on the sources so a
 * later change cannot quietly break them.
 */
class V128StandardsTest {

    private static List<Path> javaFiles(String root) throws IOException {
        try (Stream<Path> w = Files.walk(Path.of(root))) {
            return w.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    private static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    @Test
    void neverUsesMontoyaInternals() throws IOException {
        List<String> bad = new ArrayList<>();
        for (String root : List.of("src/main/java", "src/test/java")) {
            for (Path p : javaFiles(root)) {
                if (p.getFileName().toString().equals("V128StandardsTest.java")) {
                    continue;
                }
                if (read(p).contains("burp.api.montoya." + "internal")) {
                    bad.add(p.toString());
                }
            }
        }
        assertTrue(bad.isEmpty(), "burp.api.montoya.internal is not a public API: " + bad);
    }

    @Test
    void montoyaIsProvidedByBurpNotBundled() throws IOException {
        String gradle = read(Path.of("build.gradle"));
        assertTrue(gradle.contains("compileOnly 'net.portswigger.burp.extensions:montoya-api:"), "Montoya is compileOnly");
        for (String line : gradle.split("\n")) {
            String l = line.trim();
            if (l.contains("montoya-api")) {
                assertTrue(l.startsWith("compileOnly") || l.startsWith("testImplementation"),
                        "Montoya must never be bundled: " + l);
            }
        }
        assertTrue(gradle.contains("burp/api/montoya/**"), "the jar task checks that no Montoya class is bundled");
    }

    @Test
    void initializeIsOnlyTheCompositionRoot() throws IOException {
        String ext = read(Path.of("src/main/java/themythofcrawl/burp/Extension.java"));
        for (String inline : List.of("new ProxyRequestHandler()", "new ProxyResponseHandler()", "new HttpHandler()",
                "new ContextMenuItemsProvider()", "sendRequest(")) {
            assertFalse(ext.contains(inline), "Extension.initialize wires handler classes, no inline " + inline);
        }
        assertTrue(ext.contains("registerUnloadingHandler"), "an unloading handler stops every thread");
    }

    @Test
    void burpNetworkingGoesThroughOnePlace() throws IOException {
        List<String> users = new ArrayList<>();
        for (Path p : javaFiles("src/main/java")) {
            if (read(p).contains(".http().sendRequest(")) {
                users.add(p.getFileName().toString());
            }
        }
        assertEquals(List.of("MontoyaBridge.java"), users,
                "Burp's HTTP client is used from MontoyaBridge only (Engine -> Bridge), never from a Proxy handler");
    }

    @Test
    void everyExtensionThreadIsNamedSoUnloadCanCheckIt() throws IOException {
        List<String> unnamed = new ArrayList<>();
        for (Path p : javaFiles("src/main/java")) {
            String s = read(p);
            int i = 0;
            while ((i = s.indexOf("new Thread(", i)) >= 0) {
                int end = Math.min(s.length(), s.indexOf(';', i) > 0 ? s.indexOf(';', i) + 1 : s.length());
                // a Thread(Runnable, name) or a factory Thread(r, name): look for the name argument up to the statement end
                String stmt = s.substring(i, end);
                int close = stmt.length();
                String tail = s.substring(i, Math.min(s.length(), i + 4000));
                boolean named = stmt.contains("\"") || tail.matches("(?s).*?\\}, \"[^\"]*[Jj][Cc]rawl[^\"]*\"\\).*");
                if (!named) {
                    unnamed.add(p.getFileName() + "@" + i + " " + stmt.substring(0, Math.min(close, 60)));
                }
                i += 10;
            }
        }
        assertTrue(unnamed.isEmpty(), "threads without a JCrawl name: " + unnamed);
    }

    @Test
    void standardsAreWrittenDown() {
        assertTrue(Files.isRegularFile(Path.of("CLAUDE.md")));
        assertTrue(Files.isRegularFile(Path.of("docs/STANDARDS.md")));
    }

    /** V_16.22: measured beside three other JVMs a time says nothing, and the release was not built because of it. */
    @Test
    void whatMeasuresTimeRunsAlone() throws IOException {
        java.util.regex.Pattern limit = java.util.regex.Pattern.compile("(?m)^(?=.*(?:\\bms\\b|nanoTime|currentTimeMillis|took|worst|best)).*assert\\w*\\(.*<=? ?[\\d_]+|ofSeconds\\(\\d\\), \\(\\)");
        java.util.regex.Pattern clock = java.util.regex.Pattern.compile("nanoTime|currentTimeMillis|ThreadCpuTime|Pulse\\.start|ofSeconds\\(\\d\\)");
        List<String> bad = new ArrayList<>();
        int marked = 0;
        for (Path p : javaFiles("src/test/java")) {
            String s = read(p);
            if (p.getFileName().toString().equals("V128StandardsTest.java") || !clock.matcher(s).find()) {
                continue;
            }
            for (String m : s.split("\n    }\n")) {                                  // one method each, with what stands above it
                int at = m.indexOf("    @Test\n");
                if (at < 0) {
                    continue;
                }
                boolean alone = m.contains("    @Speed\n");
                marked += alone ? 1 : 0;
                if (!alone && clock.matcher(m).find() && limit.matcher(m).find()) {
                    bad.add(p.getFileName() + ": " + m.substring(at + 10).lines().filter(l -> l.contains("(")).findFirst().orElse("").trim());
                }
            }
        }
        assertEquals(List.of(), bad, "mark these with @Speed");
        assertTrue(marked >= 50, "" + marked);
        String build = Files.readString(Path.of("build.gradle"));
        assertTrue(build.contains("excludeTags 'speed'") && build.contains("includeTags 'speed'") && build.contains("check.dependsOn 'speedTest'"), "and all of them run in a build");
    }
}
