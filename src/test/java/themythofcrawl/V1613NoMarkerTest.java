package themythofcrawl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.13: JCrawl never adds a header or a parameter of its own to what it sends to the tested site. */
class V1613NoMarkerTest {
    private static List<Path> sources() throws IOException {
        try (Stream<Path> w = Files.walk(Path.of("src/main/java"))) {
            return w.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    /**
     * The names JCrawl may still use, each one never on a request to the site: the answers JCrawl makes up itself for a held
     * request, the mark on what Burp shows after JCrawl sent it, the passcode between two JCrawl machines, and the header
     * of old versions that is only ever removed.
     */
    private static final List<String> ALLOWED = List.of("X-JCrawl-Held", "X-JCrawl-Policy", "X-JCrawl-Rule", "X-JCrawl-Sent",
            "X-JCrawl-Status", "X-JCrawl-Branch", "X-JCrawl-Host", "X-JCrawl-Passcode", "X-JCrawl-Skip");

    @Test
    void noSourceBuildsAMarker() throws IOException {
        List<String> bad = new ArrayList<>();
        java.util.regex.Pattern header = java.util.regex.Pattern.compile("X-JCrawl-[A-Za-z]+");
        for (Path p : sources()) {
            String s = Files.readString(p);
            if (s.contains("jcrawl-check") || s.contains("User-Agent: JCrawl")) {
                bad.add(p + ": check request");
            }
            java.util.regex.Matcher m = header.matcher(s);
            while (m.find()) {
                if (!ALLOWED.contains(m.group())) {
                    bad.add(p + ": " + m.group());
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.toString());
    }

    @Test
    void theOldSkipHeaderIsOnlyEverRemoved() throws IOException {
        for (Path p : sources()) {
            for (String line : Files.readAllLines(p)) {
                if (line.contains("SKIP_HEADER") && !line.contains("static final")) {
                    assertTrue(line.contains("withoutHeader(") || line.contains("HttpBytes.header("), p + ": " + line);
                }
            }
        }
    }

    /** Every way a request leaves JCrawl: same bytes, or only what the user's own role rule changes. */
    @Test
    void everySendRouteKeepsTheBytes() throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        Engine e = V1613KeepOkTest.engine(site, null);
        try {
            byte[] req = V1613KeepOkTest.req("POST", "/api/orders?a=1");
            String text = new String(req, StandardCharsets.ISO_8859_1);
            List<String> confirmed = java.util.Collections.synchronizedList(new ArrayList<>());
            e.setTrackingGuard((gid, m, s, p, counted) -> confirmed.add(m + " " + p + " " + counted));
            ApiGroup g = V1613KeepOkTest.capture(e, "POST", "/api/orders?a=1", V1613KeepOkTest.resp(200, "{}"));
            for (boolean quiet : new boolean[] {false, true}) {
                Config c = e.config().copy();
                c.quietSend = quiet;
                e.applyConfig(c);
                site.sent.clear();
                e.forceRawReplay(g, List.of(g.origResult()));
                V1613KeepOkTest.waitSends(e);
                assertEquals(List.of(text), site.sent, "resend of the captured request, quiet=" + quiet);
                site.sent.clear();
                e.replay(g, List.of(g.results().get(0)));
                V1613KeepOkTest.waitSends(e);
                assertEquals(List.of(text.replace("Bearer CRAWL", "Bearer USER")), site.sent, "role send, quiet=" + quiet);
                assertEquals(quiet ? 2 : 0, site.quiet.get(), "Gửi riêng goes around Burp");
                assertEquals(2, confirmed.size(), "only what went through Burp is looked for on the server");
            }
            Config c = e.config().copy();
            c.quietSend = false;
            e.applyConfig(c);
            site.sent.clear();
            e.sendReleased(new Service("api.example.test", 443, true), req, "POST", "/api/orders?a=1",
                    "https://api.example.test/api/orders?a=1", 0, false, "test");
            assertEquals(List.of(text), site.sent, "request let go at the gate");
        } finally {
            e.close();
        }
    }
}
