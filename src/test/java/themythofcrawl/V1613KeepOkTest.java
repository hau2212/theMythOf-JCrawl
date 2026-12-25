package themythofcrawl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Bridge;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.Config;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;
import themythofcrawl.store.FileStorage;

/** V_16.13 (G2, G3): a resend, an edit or an ID swap never loses the captured 2xx, also after the workspace is reopened. */
public class V1613KeepOkTest {
    static final Service SVC = new Service("api.example.test", 443, true);

    /** A site whose answer to each request is chosen by the test. */
    public static final class Site implements Bridge {
        public final List<String> sent = Collections.synchronizedList(new ArrayList<>());
        public final java.util.concurrent.atomic.AtomicInteger quiet = new java.util.concurrent.atomic.AtomicInteger();
        public volatile Function<String, byte[]> answer = r -> resp(200, "{\"again\":true}");

        @Override
        public boolean inScope(String url) {
            return true;
        }

        @Override
        public Sent send(Service s, byte[] request) {
            String r = new String(request, StandardCharsets.ISO_8859_1);
            sent.add(r);
            byte[] a = answer.apply(r);
            return new Sent(a, 2, a == null ? "timeout" : null);
        }

        @Override
        public Sent sendQuiet(Service s, byte[] request) {
            quiet.incrementAndGet();
            return send(s, request);
        }

        @Override
        public void toRepeater(Service s, byte[] request, String tabName) {
        }

        @Override
        public void out(String line) {
        }

        @Override
        public void err(String line) {
        }
    }

    public static byte[] resp(int status, String body) {
        return ("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)
                .getBytes(StandardCharsets.ISO_8859_1);
    }

    public static byte[] req(String method, String path) {
        return (method + " " + path + " HTTP/1.1\r\nHost: api.example.test\r\nAuthorization: Bearer CRAWL\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1);
    }

    public static Engine engine(Site site, Path dir) {
        Engine e = new Engine(site, Prefs.memory(), null);
        if (dir != null) {
            e.open(new FileStorage(dir, "ws"));
        }
        e.roles().setAll(List.of(new Role("USER", true, List.of(HeaderRule.of("Authorization", "Bearer USER", "REPLACE")))));
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.autoSend = false;
        c.sendProfile = Config.SendProfile.CUSTOM;
        c.sendDelayMs = 0;
        c.sendJitterPct = 0;
        c.maxRetries = 0;
        e.applyConfig(c);
        return e;
    }

    public static ApiGroup capture(Engine e, String method, String path, byte[] response) {
        ApiGroup g = e.process(new Engine.Message(SVC, req(method, path), response, "https://api.example.test" + path), "Proxy", true,
                e.activeBranch().id());
        assertNotNull(g);
        return g;
    }

    public static void waitSends(Engine e) throws Exception {
        long end = System.currentTimeMillis() + 15_000;
        while (e.activeSends() > 0 && System.currentTimeMillis() < end) {
            Thread.sleep(2);
        }
        assertEquals(0, e.activeSends());
    }

    static String text(Blob b) {
        byte[] x = Blob.bytesOf(b);
        return x == null ? null : new String(x, StandardCharsets.ISO_8859_1);
    }

    static final byte[] OK = resp(200, "{\"deleted\":1001}");

    @Test
    void resendThatFailsKeepsTheCaptured200AlsoAfterReopening(@TempDir Path dir) throws Exception {
        Site site = new Site();
        Engine e = engine(site, dir);
        ApiGroup g = capture(e, "DELETE", "/api/orders/1001", OK);
        site.answer = r -> resp(400, "{\"loi\":1}");
        e.forceRawReplay(g, List.of(g.origResult()));
        waitSends(e);
        for (int round = 0; round < 2; round++) {
            assertEquals(200, g.origStatus());
            assertArrayEquals(OK, Blob.bytesOf(g.origResponse()));
            assertEquals(400, g.origResult().status(), "the answer of the resend has its own place");
            assertTrue(g.origResult().sentNote().contains("Do gửi lại"), g.origResult().sentNote());
            assertTrue(text(g.origResult().responseBlob()).contains("loi"));
            assertTrue(g.hasFirstOkSnapshot());
            assertArrayEquals(OK, Blob.bytesOf(g.firstOkResponse()));
            assertFalse(g.recoverableOk(), "nothing was lost");
            e.close();
            e = engine(site, dir);
            g = e.group(g.gid());
            assertNotNull(g);
        }
        e.close();
    }

    @Test
    void aBetterAnswerReplacesAnErrorAndTheErrorIsKept(@TempDir Path dir) throws Exception {
        Site site = new Site();
        Engine e = engine(site, dir);
        ApiGroup g = capture(e, "GET", "/api/orders/7", resp(500, "{\"e\":500}"));
        assertNull(g.firstOk());
        site.answer = r -> resp(200, "{\"id\":7}");
        e.replay(g, List.of(g.origResult()));
        waitSends(e);
        for (int round = 0; round < 2; round++) {
            assertEquals(200, g.origStatus());
            assertTrue(text(g.origResponse()).contains("\"id\":7"));
            assertTrue(text(g.firstOkResponse()).contains("\"id\":7"));
            assertEquals(1, g.versions().size());
            assertEquals(500, g.versions().get(0).exchange().status());
            assertTrue(text(g.versions().get(0).exchange().response()).contains("\"e\":500"));
            e.close();
            e = engine(site, dir);
            g = e.group(g.gid());
        }
        e.close();
    }

    @Test
    void aRedirectAnswerIsNotReplacedByAPageThatAnswers200() throws Exception {
        Site site = new Site();
        Engine e = engine(site, null);
        ApiGroup g = capture(e, "POST", "/api/login", resp(302, "{}"));
        site.answer = r -> resp(200, "<form>sai mat khau</form>");
        for (long at = System.currentTimeMillis(); System.currentTimeMillis() <= at;) {
            Thread.onSpinWait();                                 // which of the two came first is told by the clock
        }
        e.forceRawReplay(g, List.of(g.origResult()));
        waitSends(e);
        assertEquals(302, g.origStatus(), "302 is what the login really answered");
        assertEquals(200, g.origResult().status());
        assertFalse(g.recoverableOk());
        e.close();
    }

    @Test
    void theRequestIsTheOneThatGotTheResponse(@TempDir Path dir) throws Exception {
        Site site = new Site();
        Engine e = engine(site, dir);
        ApiGroup g = capture(e, "DELETE", "/api/orders/1001", OK);
        site.answer = r -> resp(404, "{}");
        assertTrue(e.replaceIdAndSend(g, "1001", "2002", true, List.of(g.origResult())));
        waitSends(e);
        assertEquals("/api/orders/2002", g.path());
        for (int round = 0; round < 2; round++) {
            Exchange now = g.exchange();
            assertEquals("/api/orders/1001", now.path());
            assertTrue(text(now.request()).startsWith("DELETE /api/orders/1001 "), "pair stays together: " + text(now.request()));
            assertArrayEquals(OK, Blob.bytesOf(now.response()));
            assertTrue(text(g.firstOkRequest()).startsWith("DELETE /api/orders/1001 "));
            assertTrue(text(g.origRequest()).startsWith("DELETE /api/orders/2002 "), "the next send uses the new ID");
            assertEquals(now, g.exchangeToPush());
            e.close();
            e = engine(site, dir);
            g = e.group(g.gid());
        }
        e.close();
    }

    @Test
    void savingAnEditedRequestKeepsTheOldOneAndItComesBack(@TempDir Path dir) throws Exception {
        Site site = new Site();
        Engine e = engine(site, dir);
        ApiGroup g = capture(e, "PUT", "/api/users/5", resp(200, "{\"v\":1}"));
        int gid = g.gid();
        assertTrue(e.updateApiRequestFromComposer(g, g.origResult(), SVC, req("PUT", "/api/users/6"), resp(403, "{\"no\":1}")));
        assertEquals(403, g.origStatus());
        assertEquals("/api/users/6", g.path());
        assertTrue(g.recoverableOk(), "the user saved an error over a 200: the 200 is offered back");
        assertEquals("/api/users/5", g.exchangeToPush().path());
        e.close();
        e = engine(site, dir);
        g = e.group(gid);
        assertTrue(g.recoverableOk());
        assertEquals(1, g.versions().size());
        assertTrue(e.useVersion(g, g.versions().get(0).id()));
        assertEquals("/api/users/5", g.path());
        assertEquals(200, g.origStatus());
        assertTrue(text(g.origRequest()).startsWith("PUT /api/users/5 "));
        assertEquals(1, g.versions().size(), "the 403 took its place in the list");
        assertEquals(403, g.versions().get(0).exchange().status());
        assertEquals(200, g.origResult().status());
        e.close();
        assertEquals(0, site.sent.size(), "nothing of this goes to the site");
    }

    @Test
    void aRolesGoodAnswerIsKeptWhenTheNextOneFails(@TempDir Path dir) throws Exception {
        Site site = new Site();
        Engine e = engine(site, dir);
        ApiGroup g = capture(e, "GET", "/api/me", resp(200, "{\"me\":\"crawl\"}"));
        RoleResult user = g.results().get(0);
        site.answer = r -> resp(200, "{\"me\":\"user\"}");
        e.replay(g, List.of(user));
        waitSends(e);
        site.answer = r -> null;
        e.replay(g, List.of(user));
        waitSends(e);
        assertNull(user.status());
        assertEquals(1, g.versions().size());
        ApiVersion v = g.versions().get(0);
        assertEquals("USER", v.row());
        assertTrue(text(v.exchange().request()).contains("Bearer USER"));
        assertTrue(text(g.firstOkRequest()).contains("Bearer CRAWL"));
        assertTrue(e.useVersion(g, v.id()));
        assertEquals(200, user.status());
        assertTrue(new String(e.responseOf(g, user), StandardCharsets.ISO_8859_1).contains("\"user\""));
        assertTrue(new String(e.shownRequestOf(g, user), StandardCharsets.ISO_8859_1).contains("Bearer USER"));
        assertEquals(0, g.versions().size(), "a lost connection leaves nothing to keep");
        e.close();
    }

    @Test
    void rolesAreComparedWithTheGoodAnswerNotWithTheErrorOfAResend() throws Exception {
        Site site = new Site();
        Engine e = engine(site, null);
        String body = "{\"order\":1001,\"owner\":\"crawl\",\"items\":[1,2,3,4,5,6,7,8]}";
        ApiGroup g = capture(e, "GET", "/api/orders/1001", resp(200, body));
        site.answer = r -> r.contains("Bearer USER") ? resp(200, body) : resp(500, "x");
        e.replay(g, List.of(g.results().get(0)));
        waitSends(e);
        AccessMatrix.Verdict before = AccessMatrix.build(e, List.of(g)).rows().get(0).cells().get("USER").verdict();
        e.forceRawReplay(g, List.of(g.origResult()));
        waitSends(e);
        assertEquals(500, g.origResult().status());
        assertEquals(before, AccessMatrix.build(e, List.of(g)).rows().get(0).cells().get("USER").verdict());
        assertArrayEquals(resp(200, body), e.baselineOf(g));
        assertEquals(body.length(), g.baseLength());
        e.close();
    }

    @Test
    void versionsAreCappedAndErrorsGoFirst(@TempDir Path dir) throws Exception {
        Site site = new Site();
        Engine e = engine(site, dir);
        ApiGroup g = capture(e, "GET", "/api/n", resp(200, "{\"n\":0}"));
        for (int i = 1; i <= 80; i++) {
            int st = i % 3 == 0 ? 200 : 400;
            assertTrue(e.useExchange(g, null, new Exchange(SVC, "GET", "/api/n", Blob.of(req("GET", "/api/n")), Blob.of(resp(st, "{\"n\":" + i + "}")),
                    st, null, i, null), "lan " + i));
        }
        List<ApiVersion> v = g.versions();
        assertEquals(30, v.size());
        long good = v.stream().filter(x -> x.exchange().ok()).count();
        assertEquals(27, good, "26 good ones and the captured one stay, errors make room");
        assertTrue(text(g.firstOkResponse()).contains("\"n\":0"));
        Path files = dir.resolve("apis").resolve(String.valueOf(g.gid()));
        try (var s = Files.list(files)) {
            assertEquals(60, s.filter(p -> p.getFileName().toString().matches("v\\d+\\.(req|resp)")).count(), "no file of a dropped version");
        }
        e.close();
        e = engine(site, dir);
        assertEquals(30, e.group(g.gid()).versions().size());
        e.close();
    }

    /** Thousands of random sends, edits, swaps, restores and reopenings against a simple model of what must be true. */
    @Test
    void randomWorkNeverLosesTheFirst200(@TempDir Path dir) throws Exception {
        for (int seed = 0; seed < 12; seed++) {
            Random rnd = new Random(seed);
            Path ws = dir.resolve("s" + seed);
            Site site = new Site();
            Engine e = engine(site, ws);
            int first = new int[] {200, 201, 404, 500, 302}[rnd.nextInt(5)];
            ApiGroup g = capture(e, "DELETE", "/api/items/1000", resp(first, "{\"seq\":0}"));
            int gid = g.gid();
            String firstOk = first / 100 == 2 ? "{\"seq\":0}" : null;
            int seq = 0;
            for (int step = 0; step < 120; step++) {
                String at = "seed " + seed + " step " + step;
                int n = ++seq;
                int st = new int[] {200, 204, 302, 400, 404, 500, 0}[rnd.nextInt(7)];
                String body = "{\"seq\":" + n + "}";
                site.answer = r -> st == 0 ? null : resp(st, body);
                Integer shownBefore = g.origStatus();
                String respBefore = text(g.origResponse());
                boolean sentOk = false;
                switch (rnd.nextInt(8)) {
                    case 0, 1, 2 -> {
                        e.forceRawReplay(g, List.of(g.origResult()));
                        waitSends(e);
                        sentOk = st / 100 == 2;
                        if (respBefore != null && shownBefore / 100 == 2) {
                            assertEquals(respBefore, text(g.origResponse()), at + ": a send never replaces a 2xx");
                        }
                    }
                    case 3 -> {
                        e.forceRawReplay(g, List.of(g.results().get(0)));
                        waitSends(e);
                        sentOk = st / 100 == 2;
                        assertEquals(respBefore, text(g.origResponse()), at + ": a role never changes the API");
                    }
                    case 4 -> {
                        e.replaceIdAndSend(g, null, String.valueOf(2000 + n), true, List.of(g.origResult()));
                        waitSends(e);
                        sentOk = st / 100 == 2;
                    }
                    case 5 -> {
                        int save = st == 0 ? 400 : st;
                        e.updateApiRequestFromComposer(g, g.origResult(), SVC, req("DELETE", "/api/items/" + (5000 + n)), resp(save, body));
                        sentOk = save / 100 == 2;
                    }
                    case 6 -> {
                        if (!g.versions().isEmpty()) {
                            ApiVersion v = g.versions().get(rnd.nextInt(g.versions().size()));
                            String want = text(v.exchange().response());
                            if (v.row() == null) {
                                assertTrue(e.useVersion(g, v.id()), at);
                                assertEquals(want, text(g.origResponse()), at);
                            }
                        }
                    }
                    default -> {
                        if (rnd.nextBoolean()) {
                            assertEquals(g.hasFirstOkSnapshot(), e.restoreInitial2xx(g), at);
                        } else {
                            e.close();
                            e = engine(site, ws);
                            g = e.group(gid);
                            assertNotNull(g, at);
                            assertEquals(shownBefore, g.origStatus(), at);
                            assertEquals(respBefore, text(g.origResponse()), at + ": same after reopening");
                        }
                    }
                }
                if (firstOk == null && sentOk) {
                    firstOk = body;
                }
                assertEquals(firstOk != null, g.hasFirstOkSnapshot(), at);
                if (firstOk != null) {
                    assertTrue(text(g.firstOkResponse()).endsWith(firstOk), at + ": first 2xx is " + text(g.firstOkResponse()));
                    assertTrue(g.exchangeToPush().ok(), at + ": a push always finds a 2xx");
                }
                Exchange now = g.exchange();
                assertEquals(HttpBytes.statusCode(Blob.bytesOf(now.response())), now.status(), at + ": status belongs to the bytes");
                assertEquals(now.status(), g.origStatus(), at);
                String rq = text(now.request());
                assertTrue(rq.startsWith(now.method() + " " + now.path() + " "), at + ": request line " + rq + " / " + now.path());
                for (ApiVersion v : g.versions()) {
                    assertEquals(HttpBytes.statusCode(Blob.bytesOf(v.exchange().response())), v.exchange().status(), at);
                }
            }
            e.close();
        }
    }
}
