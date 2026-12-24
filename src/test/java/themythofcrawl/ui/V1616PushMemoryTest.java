package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Json;
import themythofcrawl.core.PushMemory;
import themythofcrawl.model.Service;
import themythofcrawl.server.AutoPush;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.TrackingClient;

/** V_16.16: what went to the server is remembered on the disk, and nothing is written twice because a connection broke. */
class V1616PushMemoryTest {
    static final Service S = new Service("api.example.test", 443, true);

    @TempDir
    Path dir;
    FakeTracking t;
    /** Every POST that reached Elastic, as method and path of the document. */
    final List<String> posts = Collections.synchronizedList(new ArrayList<>());
    final List<String> not = Collections.synchronizedList(new ArrayList<>());
    final List<String> there = Collections.synchronizedList(new ArrayList<>());
    volatile AutoPushService.Sum sum;
    /** What happens to the POST with this number (from 1): null = written and answered. */
    volatile Function<Integer, Fate> fate = n -> null;
    private int tries;

    /** {@code written}: the server has it all the same. */
    record Fate(boolean written, IOException broken, int status) {
    }

    static final Fate LOST_ANSWER = new Fate(true, new SocketTimeoutException("quá giờ"), 0);
    static final Fate LOST = new Fate(false, new IOException("Connection reset"), 0);
    static final Fate NO_LINE = new Fate(false, new ConnectException("refused"), 0);

    private void open() throws Exception {
        t = new FakeTracking().open(dir, "4903");
        wire();
        t.fetch();
    }

    private void wire() throws Exception {
        FakeTracking.edt(() -> {
            AutoPushService a = t.ui.autoPush;
            a.elasticFactory = c -> new ElasticPush((m, url, h, b) -> {
                if (!"POST".equals(m)) {
                    return new TrackingClient.Page(404, "", "");
                }
                Fate f = fate.apply(++tries);
                if (f == null || f.written) {
                    write(b);
                }
                if (f != null && f.broken != null) {
                    throw f.broken;
                }
                return new TrackingClient.Page(f == null ? 201 : f.status, "{}", "");
            });
            a.setElastic(new ElasticPush.Config("https", "elastic.example.test", 443, "BASIC", "tester", "", ""));
            a.secret.set("synthetic-pw", true);
            a.retryMs = 1;
            a.arriveMs = 1;
        });
    }

    /** The round shows it the next time it is read. */
    private void write(String doc) {
        Map<?, ?> d = (Map<?, ?>) Json.parse(doc);
        String req = new String(java.util.Base64.getDecoder().decode((String) d.get("Request.AsBase64")), StandardCharsets.ISO_8859_1);
        String[] rl = req.split(" ");
        posts.add(rl[0] + " " + rl[1]);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "s" + posts.size());
        m.put("method", rl[0]);
        m.put("url", "https://api.example.test" + rl[1]);
        m.put("status_code", "200");
        m.put("round", "4903");
        m.put("user", "an");
        m.put("status", "Todo");
        m.put("es_requests_len", 1);
        t.put("4903", m);
    }

    @AfterEach
    void close() throws Exception {
        if (t != null) {
            t.close();
        }
    }

    static LoggerExportDialog.Row row(String method, String path) {
        return new LoggerExportDialog.Row(S, (method + " " + path + " HTTP/1.1\r\nHost: api.example.test\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1),
                V1613PushStoredTest.resp(200, "{\"p\":\"" + path + "\"}"), 1, 2, "PROXY", "");
    }

    private AutoPushService.Job push(LoggerExportDialog.Row... rows) throws Exception {
        AutoPushService.Job j = start(rows);
        assertTrue(t.ui.autoPush.awaitIdle(20_000));
        t.settle();
        return j;
    }

    private AutoPushService.Job start(LoggerExportDialog.Row... rows) {
        sum = null;
        not.clear();
        there.clear();
        return t.ui.autoPush.push(List.of(rows), false, new AutoPushService.Steps() {
            @Override
            public void there(LoggerExportDialog.Row r, String round) {
                there.add(new String(r.request(), StandardCharsets.ISO_8859_1).split(" ")[1]);
            }

            @Override
            public void not(LoggerExportDialog.Row r, String why) {
                not.add(new String(r.request(), StandardCharsets.ISO_8859_1).split(" ")[1] + ": " + why);
            }

            @Override
            public void end(AutoPushService.Sum s) {
                sum = s;
            }
        });
    }

    private long reads() {
        return t.calls.stream().filter(c -> c.startsWith("GET") && c.endsWith("/path/")).count() - 1;
    }

    @Test
    void closedAndOpenedItIsStillKnown() throws Exception {
        open();
        push(row("DELETE", "/api/don/7"));
        assertEquals(List.of("DELETE /api/don/7"), posts);
        assertEquals("Đã đẩy 1 request lên round 4903", sum.say());
        String where = t.engine.workspaceLocation();
        assertTrue(t.engine.flush());
        t.close();
        t = null;

        Engine e = new Engine(new V1613KeepOkTest.Site(), themythofcrawl.app.Prefs.memory(), null);
        try {
            e.open(new themythofcrawl.store.FileStorage(Path.of(where), "x"));
            assertTrue(e.pushes().has("4903", ElasticPush.fingerprint(S, row("DELETE", "/api/don/7").request(), row("DELETE", "/api/don/7").response())));
            assertFalse(e.pushes().has("4904", ElasticPush.fingerprint(S, row("DELETE", "/api/don/7").request(), row("DELETE", "/api/don/7").response())));
            assertEquals(java.util.Set.of("DELETE|https://api.example.test:443|/api/don/7"), e.pushes().sent("4903").keySet());
        } finally {
            e.close();
        }
        String state = java.nio.file.Files.readString(Path.of(where).resolve("state.json"));
        assertTrue(state.contains("/api/don/7"));
        assertFalse(state.contains("Host: api.example.test"), "không lưu nội dung");
    }

    @Test
    void theSameCopyIsNotWrittenTwiceAndTheRulesKnowIt() throws Exception {
        open();
        LoggerExportDialog.Row r = row("GET", "/api/a");
        push(r);
        push(r);
        assertEquals(1, posts.size());
        assertEquals("Round 4903 đã có đúng các bản này, không ghi thêm", sum.say());
        AutoPush.Decision d = t.ui.autoPush.decide(new Engine.Message(S, r.request(), V1613PushStoredTest.resp(200, "{\"khac\":1}"), "https://api.example.test/api/a"));
        assertTrue(d.kind() != AutoPush.Kind.PUSH, "trùng thì hỏi: " + d);
    }

    @Test
    void theAnswerWasLostButItArrived() throws Exception {
        open();
        fate = n -> n == 2 ? LOST_ANSWER : null;
        push(row("POST", "/api/a"), row("POST", "/api/b"), row("POST", "/api/c"));
        assertEquals(List.of("POST /api/a", "POST /api/b", "POST /api/c"), posts, "mỗi API một lần");
        assertEquals("Đã đẩy 3 request lên round 4903", sum.say());
        assertEquals(1, reads(), "đọc lại round để biết " + t.calls);
        assertEquals(List.of("/api/a", "/api/c", "/api/b"), there);
        assertEquals(List.of(), not);
    }

    @Test
    void itWasLostOnTheWay() throws Exception {
        open();
        fate = n -> n == 1 ? LOST : null;
        push(row("POST", "/api/a"), row("POST", "/api/b"));
        assertEquals(List.of("POST /api/b", "POST /api/a"), posts);
        assertEquals(2, sum.pushed());
        assertEquals(1, reads());
    }

    @Test
    void nobodyCanTell() throws Exception {
        open();
        fate = n -> LOST_ANSWER;
        t.down = true;
        push(row("POST", "/api/a"));
        assertEquals(1, posts.size(), "không ghi lại khi chưa đọc được round");
        assertEquals(1, sum.left());
        assertTrue(not.get(0).contains("Chưa rõ server đã nhận chưa"), not.toString());
        // the round can be read again: the copy is found there, a second push is up to the user
        t.down = false;
        t.fetch();
        assertEquals(1, t.ui.tracking.items().size());
    }

    /** The round was never read: a line of this API there may be an older one, so it says so and does not guess. */
    @Test
    void theRoundWasNeverRead() throws Exception {
        t = new FakeTracking().open(dir, "4903");
        wire();
        fate = n -> n == 1 ? LOST : null;
        write("{\"Request.AsBase64\":\"" + java.util.Base64.getEncoder().encodeToString("GET /api/a HTTP/1.1".getBytes(StandardCharsets.ISO_8859_1)) + "\"}");
        posts.clear();
        push(row("GET", "/api/a"));
        assertEquals(List.of(), posts);
        assertTrue(not.get(0).contains("Chưa rõ server đã nhận chưa"), not.toString());
        fate = n -> n == 2 ? LOST : null;
        push(row("GET", "/api/b"));
        assertEquals(List.of("GET /api/b"), posts, "chưa có dòng nào thì ghi được");
    }

    @Test
    void anotherCopyOfTheSameApiIsNotTakenForThisOne() throws Exception {
        open();
        push(row("POST", "/api/a"));
        t.fetch();
        LoggerExportDialog.Row second = new LoggerExportDialog.Row(S, row("POST", "/api/a").request(), V1613PushStoredTest.resp(200, "{\"ban\":2}"), 1, 2, "PROXY", "");
        fate = n -> n == 2 ? LOST : null;
        push(second);
        assertEquals(List.of("POST /api/a", "POST /api/a"), posts, "bản cũ có sẵn không phải là bản vừa mất");
        assertEquals(1, sum.pushed());
    }

    @Test
    void withoutAConnectionItIsTriedAgainAndThenLeft() throws Exception {
        open();
        fate = n -> n < 3 ? NO_LINE : null;
        push(row("GET", "/api/a"));
        assertEquals(1, posts.size());
        assertEquals(0, reads(), "chưa rời máy thì không cần đọc round");
        fate = n -> NO_LINE;
        push(row("GET", "/api/b"), row("GET", "/api/c"), row("GET", "/api/d"), row("GET", "/api/e"), row("GET", "/api/f"));
        assertEquals(5, sum.left());
        assertEquals(5, not.size());
        assertEquals(3 + 9, tries, "sau 3 dòng lỗi liền thì không thử nữa");
    }

    @Test
    void refusedIsNotTriedAgain() throws Exception {
        open();
        fate = n -> new Fate(false, null, 403);
        push(row("GET", "/api/a"), row("GET", "/api/b"));
        assertEquals(1, tries);
        assertEquals(2, sum.left());
        fate = n -> new Fate(false, null, 400);
        push(row("GET", "/api/a"), row("GET", "/api/b"));
        assertEquals(3, tries, "mỗi dòng một lần");
        fate = n -> n == 4 ? new Fate(false, null, 429) : null;
        push(row("GET", "/api/a"));
        assertEquals(1, posts.size());
    }

    @Test
    void anotherRoundInTheMiddle() throws Exception {
        open();
        fate = n -> {
            if (n == 2) {
                try {
                    FakeTracking.edt(() -> t.ui.tracking.setConfig(FakeTracking.cfg("4904")));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            return null;
        };
        push(row("GET", "/api/a"), row("GET", "/api/b"), row("GET", "/api/c"), row("GET", "/api/d"));
        assertEquals(List.of("GET /api/a", "GET /api/b"), posts);
        assertEquals("Đã đẩy 2 request lên round 4903. Còn 2 chưa đẩy: round đã đổi", sum.say());
        assertEquals(List.of("/api/c: round đã đổi", "/api/d: round đã đổi"), not);
        assertEquals(java.util.Map.of(), t.engine.pushes().sent("4904"));
    }

    @Test
    void stoppedByTheUser() throws Exception {
        open();
        AutoPushService.Job[] j = new AutoPushService.Job[1];
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        fate = n -> {
            try {
                go.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            j[0].stop();
            return null;
        };
        j[0] = start(row("GET", "/api/a"), row("GET", "/api/b"), row("GET", "/api/c"));
        go.countDown();
        assertTrue(t.ui.autoPush.awaitIdle(10_000));
        t.settle();
        assertEquals(List.of("GET /api/a"), posts, "dòng đang ghi thì ghi xong");
        assertEquals("Đã đẩy 1 request lên round 4903. Còn 2 chưa đẩy: bạn đã dừng", sum.say());
    }

    @Test
    void readingTheRoundCounts() throws Exception {
        open();
        push(row("GET", "/api/a"));
        t.rounds.clear();                        // the server does not show it
        String a = "GET|https://api.example.test:443|/api/a";
        for (int n = 1; n <= 5; n++) {
            t.fetch();
            assertEquals(Math.min(n, PushMemory.LONG), t.engine.pushes().sent("4903").get(a));
        }
        assertEquals(-1, PushMemory.since(t.engine.pushes().sent("4903"), List.of("GET|https://api.example.test:443|/api/b")));
        assertEquals(3, PushMemory.since(t.engine.pushes().sent("4903"), List.of("x", a)));
    }

    @Test
    void bothComputersAndAPart() {
        PushMemory a = new PushMemory(() -> { }), b = new PushMemory(() -> { });
        a.add("1", "h1", "A", 5);
        b.add("1", "h2", "B", 6);
        b.add("2", "h3", "A", 7);
        PushMemory c = new PushMemory(() -> { });
        c.open(PushMemory.join(a.toMap(), b.toMap()), Map.of());
        assertEquals(java.util.Set.of("A", "B"), c.sent("1").keySet());
        assertTrue(c.has("2", "h3"));
        c.open(PushMemory.only(c.toMap(), java.util.Set.of("A")), Map.of());
        assertFalse(c.has("1", "h2"));
        assertTrue(c.has("1", "h1") && c.has("2", "h3"));
    }
}
