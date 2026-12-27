package themythofcrawl.burp;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.proxy.http.InterceptedRequest;
import burp.api.montoya.proxy.http.ProxyRequestReceivedAction;
import burp.api.montoya.proxy.http.ProxyRequestToBeSentAction;
import themythofcrawl.Speed;
import themythofcrawl.app.Bridge;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Config;
import themythofcrawl.core.ForwardDeliveryGuard;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.model.Service;

/**
 * V_12.8 adapter-contract test of the Proxy gate: Montoya types are JDK-proxy fakes, Montoya's static factories
 * come in through {@link ProxyGateHandler.Actions}; no running Burp and no Montoya internals.
 */
class V128GateTest {

    private static final Service SVC = new Service("api.shop.vn", 443, true);
    private static final String OK = "HTTP/1.1 201 Created\r\nContent-Length: 2\r\n\r\nok";

    // ------------------------------------------------------------------ fakes

    static class StubBridge implements Bridge {
        final AtomicInteger sends = new AtomicInteger();
        final AtomicInteger quiet = new AtomicInteger();
        final List<String> sentOn = new CopyOnWriteArrayList<>();
        final List<String> sentReq = new CopyOnWriteArrayList<>();
        final List<String> log = new CopyOnWriteArrayList<>();
        volatile long delayMs;
        volatile CountDownLatch sentLatch = new CountDownLatch(1);

        @Override public boolean inScope(String url) { return true; }

        @Override public Sent send(Service s, byte[] req) {
            sends.incrementAndGet();
            return answer(req);
        }

        @Override public Sent sendQuiet(Service s, byte[] req) {
            quiet.incrementAndGet();
            return answer(req);
        }

        private Sent answer(byte[] req) {
            sentOn.add(Thread.currentThread().getName());
            sentReq.add(new String(req, StandardCharsets.ISO_8859_1));
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            sentLatch.countDown();
            return new Sent(OK.getBytes(StandardCharsets.ISO_8859_1), 3, null);
        }

        @Override public void toRepeater(Service service, byte[] request, String tabName) { }
        @Override public void out(String line) { log.add(line); }
        @Override public void err(String line) { log.add(line); }

        boolean logged(String part) {
            return log.stream().anyMatch(l -> l.contains(part));
        }
    }

    /** Records which Montoya action the gate chose. */
    static final class FakeActions implements ProxyGateHandler.Actions {
        final List<String> calls = new CopyOnWriteArrayList<>();
        volatile boolean spoof = true;

        private ProxyRequestReceivedAction token(String kind, HttpRequest r) {
            calls.add(kind);
            return (ProxyRequestReceivedAction) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {ProxyRequestReceivedAction.class}, (p, m, a) -> switch (m.getName()) {
                        case "toString" -> kind;
                        case "request" -> r;
                        case "hashCode" -> System.identityHashCode(p);
                        case "equals" -> p == a[0];
                        default -> throw new UnsupportedOperationException(m.getName());
                    });
        }

        @Override public ProxyRequestReceivedAction continueWith(HttpRequest request) { return token("continue", request); }
        @Override public ProxyRequestReceivedAction doNotIntercept(HttpRequest request) { return token("doNotIntercept", request); }
        @Override public ProxyRequestReceivedAction drop() { return token("drop", null); }
        @Override public ProxyRequestToBeSentAction continueToBeSent(InterceptedRequest request) {
            calls.add("toBeSent");
            return null;
        }
        @Override public HttpRequest rebuild(InterceptedRequest original, byte[] bytes) {
            return request(new String(bytes, StandardCharsets.ISO_8859_1), 0, null);
        }
        @Override public boolean supportsSpoof() { return spoof; }
    }

    static byte[] raw(String method, String path, String body) {
        return (method + " " + path + " HTTP/1.1\r\nHost: api.shop.vn\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)
                .getBytes(StandardCharsets.ISO_8859_1);
    }

    /** A Proxy request fake: answers what the gate reads; {@code addedHeader} records withAddedHeader. */
    static InterceptedRequest request(String rawText, int messageId, AtomicReference<String> addedHeader) {
        byte[] bytes = rawText.getBytes(StandardCharsets.ISO_8859_1);
        String[] rl = rawText.split(" ", 3);
        HttpService svc = (HttpService) Proxy.newProxyInstance(V128GateTest.class.getClassLoader(),
                new Class<?>[] {HttpService.class}, (p, m, a) -> switch (m.getName()) {
                    case "host" -> SVC.host();
                    case "port" -> SVC.port();
                    case "secure" -> SVC.secure();
                    case "toString" -> SVC.host();
                    case "hashCode" -> 1;
                    case "equals" -> p == a[0];
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        ByteArray ba = (ByteArray) Proxy.newProxyInstance(V128GateTest.class.getClassLoader(),
                new Class<?>[] {ByteArray.class}, (p, m, a) -> switch (m.getName()) {
                    case "getBytes" -> bytes.clone();
                    case "length" -> bytes.length;
                    case "toString" -> rawText;
                    case "hashCode" -> 2;
                    case "equals" -> p == a[0];
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        return (InterceptedRequest) Proxy.newProxyInstance(V128GateTest.class.getClassLoader(),
                new Class<?>[] {InterceptedRequest.class}, (p, m, a) -> switch (m.getName()) {
                    case "httpService" -> svc;
                    case "toByteArray" -> ba;
                    case "url" -> "https://" + SVC.host() + rl[1];
                    case "method" -> rl[0];
                    case "path" -> rl[1];
                    case "messageId" -> messageId;
                    case "withAddedHeader" -> {
                        if (addedHeader != null && a != null && a.length == 2) {
                            addedHeader.set(a[0] + ": " + a[1]);
                        }
                        yield p;
                    }
                    case "toString" -> rawText;
                    case "hashCode" -> 3;
                    case "equals" -> p == a[0];
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static Engine engine(StubBridge b, boolean ask) {
        Engine e = new Engine(b, Prefs.memory(), null);
        e.open(new MemoryStorage());
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.apiRegexEnabled = false;
        c.inScopeOnly = false;
        e.applyConfig(c);
        if (ask) {
            e.setProxyGate(new ProxyGate.Settings(true, ProxyGate.Scope.ALL_HOSTS, "", "", "",
                    java.util.Set.of("POST", "DELETE"), ProxyGate.Effect.ASK));
        }
        return e;
    }

    private static PendingRequest awaitPending(Engine e) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000;
        while (e.proxyQueue().pendingCount() == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(1, e.proxyQueue().pendingCount(), "the Proxy thread must be waiting in Chờ duyệt");
        return e.proxyQueue().pending().get(0);
    }

    /** Runs handleRequestReceived the way Burp does: on its own Proxy thread. */
    private static Thread proxyThread(ProxyGateHandler gate, InterceptedRequest req, AtomicReference<String> chosen) {
        Thread t = new Thread(() -> chosen.set(String.valueOf(gate.handleRequestReceived(req))), "burp-proxy-worker");
        t.setDaemon(true);
        t.start();
        return t;
    }

    // ------------------------------------------------------------------ tests

    @Test
    void ungatedRequestGoesStraightThrough() {
        StubBridge b = new StubBridge();
        Engine e = engine(b, false);
        FakeActions act = new FakeActions();
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err)) {
            String got = String.valueOf(gate.handleRequestReceived(request(new String(raw("GET", "/api/a", ""),
                    StandardCharsets.ISO_8859_1), 1, null)));
            assertEquals("continue", got);
            assertEquals(0, b.sends.get(), "the gate itself never sends an ungated request");
        } finally {
            e.close();
        }
    }

    @Test
    void forwardSendsOffTheProxyThreadAndHandsTheRealAnswerBack() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, true);
        FakeActions act = new FakeActions();
        byte[] post = raw("POST", "/api/orders", "{\"a\":1}");
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err)) {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(post, StandardCharsets.ISO_8859_1), 7, null), chosen);
            PendingRequest pr = awaitPending(e);
            assertEquals(0, b.sends.get(), "nothing reaches the server while the user decides");
            assertEquals(Engine.HeldRelease.RELEASED, e.releaseHeld(pr, ResolutionKind.FORWARD, null));
            t.join(5000);
            assertEquals("doNotIntercept", chosen.get(), "the browser gets the real answer through the spoof bridge");
            assertEquals(1, b.sends.get(), "sent exactly once, through Burp (Logger++ sees it)");
            assertEquals(0, b.quiet.get());
            assertTrue(b.sentOn.get(0).startsWith("JCrawl-held-send"), "never on the Proxy thread: " + b.sentOn);
            assertEquals(new String(post, StandardCharsets.ISO_8859_1), b.sentReq.get(0));
            assertTrue(gate.hasPendingSpoof());
            byte[] ready = gate.takeSpoof(SVC, post);
            assertNotNull(ready);
            String spoof = new String(ready, StandardCharsets.ISO_8859_1);
            assertTrue(spoof.contains("X-JCrawl-Sent: 1") && spoof.startsWith("HTTP/1.1 201"), spoof);
            assertNull(gate.takeSpoof(SVC, post), "a ready answer is used once");
            assertTrue(b.logged("Đang gửi [POST /api/orders]"), b.log.toString());
            assertTrue(b.logged("Đã gửi tới site [POST /api/orders]") && b.logged("HTTP 201"), b.log.toString());
        } finally {
            e.close();
        }
    }

    @Test
    void forwardWithoutSpoofSupportDropsTheBrowserCopyAndQuietSendStaysQuiet() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, true);
        FakeActions act = new FakeActions();
        act.spoof = false;
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err)) {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(raw("POST", "/api/a", "x"), StandardCharsets.ISO_8859_1), 1, null),
                    chosen);
            assertEquals(Engine.HeldRelease.RELEASED, e.releaseHeld(awaitPending(e), ResolutionKind.FORWARD, null));
            t.join(5000);
            assertEquals("drop", chosen.get());
            assertEquals(1, b.sends.get());

            Thread t2 = proxyThread(gate, request(new String(raw("POST", "/api/b", "y"), StandardCharsets.ISO_8859_1), 2, null),
                    chosen);
            assertEquals(Engine.HeldRelease.RELEASED, e.releaseHeld(awaitPending(e), ResolutionKind.FORWARD_QUIET, null));
            t2.join(5000);
            assertEquals(1, b.quiet.get(), "Gửi riêng goes outside Burp");
            assertEquals(1, b.sends.get());
            assertTrue(b.logged("Đã gửi riêng [POST /api/b]"), b.log.toString());
        } finally {
            e.close();
        }
    }

    @Test
    void editedRequestIsWhatGetsSent() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, true);
        FakeActions act = new FakeActions();
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err)) {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(raw("POST", "/api/p", "{\"n\":\"old\"}"),
                    StandardCharsets.ISO_8859_1), 1, null), chosen);
            byte[] edited = raw("POST", "/api/p", "{\"n\":\"new\"}");
            e.releaseHeld(awaitPending(e), ResolutionKind.FORWARD, edited);
            t.join(5000);
            assertEquals(new String(edited, StandardCharsets.ISO_8859_1), b.sentReq.get(0));
            assertTrue(b.logged("đã sửa"), b.log.toString());
        } finally {
            e.close();
        }
    }

    @Test
    void timeoutKeepsTheRequestOnTheTreeAndALateSendGoesOnce() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, true);
        FakeActions act = new FakeActions();
        byte[] del = raw("DELETE", "/api/orders/9", "");
        // the queue tells its listeners on enqueue: catch the item even if it times out before a poll would see it
        List<PendingRequest> seen = new CopyOnWriteArrayList<>();
        e.proxyQueue().addListener(() -> seen.addAll(e.proxyQueue().pending()));
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err, new ForwardDeliveryGuard(), 5_000L, 300L)) {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(del, StandardCharsets.ISO_8859_1), 3, null), chosen);
            t.join(5000);
            assertFalse(seen.isEmpty(), "the request waited in Chờ duyệt");
            PendingRequest pr = seen.get(0);
            assertEquals("drop", chosen.get(), "the browser is freed, nothing reached the server");
            assertEquals(0, b.sends.get());
            assertEquals(0, e.proxyQueue().pendingCount());
            assertTrue(pr.timedOut());
            assertEquals(ResolutionKind.DROP_AND_SAVE, pr.resolution().kind());
            assertTrue(b.logged("Hết giờ chờ [DELETE /api/orders/9]"), b.log.toString());
            e.awaitCaptures();
            assertTrue(e.groups().stream().anyMatch(g -> "/api/orders/9".equals(g.path())),
                    "kept on the tree (unsent) instead of disappearing");

            // the user presses Gửi on the card that was still open: it is sent once, late, through Burp
            b.sentLatch = new CountDownLatch(1);
            assertEquals(Engine.HeldRelease.SENT_LATE, e.releaseHeld(pr, ResolutionKind.FORWARD, null));
            assertTrue(b.sentLatch.await(5, TimeUnit.SECONDS));
            assertEquals(1, b.sends.get());
            assertEquals(Engine.HeldRelease.ALREADY_HANDLED, e.releaseHeld(pr, ResolutionKind.FORWARD, null),
                    "a double click never sends twice");
            assertEquals(Engine.HeldRelease.KEPT_ON_TREE, e.releaseHeld(pr, ResolutionKind.DROP, null));
            Thread.sleep(150);
            assertEquals(1, b.sends.get());
            assertTrue(Engine.releaseNote(Engine.HeldRelease.SENT_LATE, ResolutionKind.FORWARD, pr).contains("gửi muộn"));
        } finally {
            e.close();
        }
    }

    @Test
    void aDecisionThatWasAlreadyMadeIsNotReportedAsASend() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, true);
        FakeActions act = new FakeActions();
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err)) {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(raw("POST", "/api/x", "1"), StandardCharsets.ISO_8859_1), 1, null),
                    chosen);
            PendingRequest pr = awaitPending(e);
            assertEquals(Engine.HeldRelease.RELEASED, e.releaseHeld(pr, ResolutionKind.DROP, null));
            t.join(5000);
            assertEquals("drop", chosen.get());
            assertEquals(Engine.HeldRelease.ALREADY_HANDLED, e.releaseHeld(pr, ResolutionKind.FORWARD, null));
            Thread.sleep(100);
            assertEquals(0, b.sends.get(), "Hủy then Gửi on a stale card sends nothing");
            assertTrue(Engine.releaseNote(Engine.HeldRelease.ALREADY_HANDLED, ResolutionKind.FORWARD, pr)
                    .contains("đã được xử lý trước đó"));
        } finally {
            e.close();
        }
    }

    @Test
    @Speed
    void slowServerFreesTheProxyThreadAndStillCapturesTheAnswer() throws Exception {
        StubBridge b = new StubBridge();
        b.delayMs = 700;
        Engine e = engine(b, true);
        FakeActions act = new FakeActions();
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err, new ForwardDeliveryGuard(), 100L, 0L)) {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(raw("POST", "/api/slow", "1"), StandardCharsets.ISO_8859_1), 1, null),
                    chosen);
            PendingRequest pr = awaitPending(e);
            long t0 = System.currentTimeMillis();
            e.releaseHeld(pr, ResolutionKind.FORWARD, null);
            t.join(5000);
            assertTrue(System.currentTimeMillis() - t0 < 600, "the Proxy thread waits at most the send wait");
            assertEquals("drop", chosen.get());
            assertTrue(b.sentLatch.await(5, TimeUnit.SECONDS));
            long deadline = System.currentTimeMillis() + 3000;
            while (!b.logged("Đã gửi tới site [POST /api/slow]") && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            assertTrue(b.logged("Server chưa trả lời [POST /api/slow]"), b.log.toString());
            assertTrue(b.logged("Đã gửi tới site [POST /api/slow]"), "the late answer is still recorded: " + b.log);
        } finally {
            e.close();
        }
    }

    @Test
    void proxyModeHandsItBackAndSendsItItselfWhenTheProxyNeverDoes() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, true);
        Config c = e.config().copy();
        c.heldForwardViaProxy = true;
        e.applyConfig(c);
        FakeActions act = new FakeActions();
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err, new ForwardDeliveryGuard(100), 5_000L, 0L)) {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(raw("POST", "/api/via", "1"), StandardCharsets.ISO_8859_1), 42, null),
                    chosen);
            e.releaseHeld(awaitPending(e), ResolutionKind.FORWARD, null);
            t.join(5000);
            assertEquals("doNotIntercept", chosen.get(), "handed back to the Proxy");
            assertTrue(b.sentLatch.await(5, TimeUnit.SECONDS), "the Proxy never sent it: JCrawl sends it itself");
            assertEquals(1, b.sends.get());

            // normal case: the Proxy sends it and the server answers -> no second send
            b.sentLatch = new CountDownLatch(1);
            Thread t2 = proxyThread(gate, request(new String(raw("POST", "/api/via2", "1"), StandardCharsets.ISO_8859_1), 43, null),
                    chosen);
            e.releaseHeld(awaitPending(e), ResolutionKind.FORWARD, null);
            t2.join(5000);
            gate.handleRequestToBeSent(request(new String(raw("POST", "/api/via2", "1"), StandardCharsets.ISO_8859_1), 43, null));
            gate.onProxyResponse(43);
            Thread.sleep(400);
            assertEquals(1, b.sends.get(), "no fallback after a normal Proxy round trip");
        } finally {
            e.close();
        }
    }

    @Test
    void closeStopsEveryGateThread() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, true);
        FakeActions act = new FakeActions();
        ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err);
        try {
            AtomicReference<String> chosen = new AtomicReference<>();
            Thread t = proxyThread(gate, request(new String(raw("POST", "/api/c", "1"), StandardCharsets.ISO_8859_1), 1, null),
                    chosen);
            e.releaseHeld(awaitPending(e), ResolutionKind.FORWARD, null);
            t.join(5000);
            assertEquals(1, b.sends.get());
        } finally {
            gate.close();
            e.close();
        }
        assertTrue(gate.isClosed());
        long deadline = System.currentTimeMillis() + 3000;
        while (liveThreads("JCrawl-held-send") + liveThreads("JCrawl-forward-watchdog") > 0
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(0, liveThreads("JCrawl-held-send"), "unload leaves no gate thread behind");
    }

    static long liveThreads(String prefix) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(th -> th.isAlive() && th.getName().startsWith(prefix)).count();
    }

    @Test
    void spoofBridgeMatchesExactThenRouteAndExpires() {
        long[] now = {1_000};
        SpoofBridge sb = new SpoofBridge(() -> now[0]);
        byte[] a = raw("POST", "/api/z?x=1", "{}");
        sb.record(SVC, a, "R1".getBytes());
        assertEquals("R1", new String(sb.consume(SVC, a)));
        assertNull(sb.consume(SVC, a));
        // Burp re-encoded a header: the route (host + method + path) still matches
        sb.record(SVC, a, "R2".getBytes());
        byte[] reencoded = ("POST /api/z?x=1 HTTP/1.1\r\nhost: api.shop.vn\r\nContent-Length: 2\r\n\r\n{}")
                .getBytes(StandardCharsets.ISO_8859_1);
        assertEquals("R2", new String(sb.consume(SVC, reencoded)));
        sb.record(SVC, a, "R3".getBytes());
        now[0] += SpoofBridge.TTL_MS + 1;
        assertNull(sb.consume(SVC, a), "an old answer never answers a later request");
        assertTrue(sb.isEmpty());
    }

    @Test
    void timedOutQueueResultIsDropAndSaveOnlyWhenAsked() {
        ProxyInterceptQueue q = new ProxyInterceptQueue();
        byte[] r = raw("PUT", "/a", "1");
        var plain = q.enqueueAndAwait(SVC, "PUT", "/a", null, "B", "R", null, r, 30);
        assertEquals(ResolutionKind.DROP, plain.kind());
        assertTrue(plain.timedOut());
        var kept = q.enqueueAndAwait(SVC, "PUT", "/a", null, "B", "R", null, r, 30, ResolutionKind.DROP_AND_SAVE);
        assertEquals(ResolutionKind.DROP_AND_SAVE, kept.kind());
        assertArrayEquals(r, kept.editedRequest());
        var never = q.enqueueAndAwait(SVC, "PUT", "/a", null, "B", "R", null, r, 30, ResolutionKind.FORWARD);
        assertEquals(ResolutionKind.DROP, never.kind(), "a timeout never sends");
        assertEquals(0, q.pendingCount());
        Config c = Config.fromMap(java.util.Map.of("held_wait_minutes", 500));
        assertEquals(120, c.heldWaitMinutes);
        assertEquals(10, new Config().heldWaitMinutes);
    }
}
