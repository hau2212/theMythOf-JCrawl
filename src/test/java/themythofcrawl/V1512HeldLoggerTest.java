package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Bridge;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Config;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.model.Service;

/** V_15.12: a held request sent through Burp says when Logger++ cannot see it, asks about Scope, and feeds the direct push. */
class V1512HeldLoggerTest {

    private static final class StubBridge implements Bridge {
        final List<String> out = new CopyOnWriteArrayList<>();
        final List<String> added = new CopyOnWriteArrayList<>();
        final AtomicInteger sends = new AtomicInteger();
        volatile byte[] lastReq;
        volatile boolean scope;

        @Override public boolean inScope(String url) { return scope || added.stream().anyMatch(url::startsWith); }
        @Override public boolean includeInScope(String url) { added.add(url); return true; }
        @Override public Sent send(Service s, byte[] req) {
            sends.incrementAndGet();
            lastReq = req;
            return new Sent("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n{}".getBytes(StandardCharsets.ISO_8859_1), 3, null);
        }
        @Override public void toRepeater(Service service, byte[] request, String tabName) { }
        @Override public void out(String line) { out.add(line); }
        @Override public void err(String line) { }
    }

    private static final Service SVC = new Service("api.example.test", 443, true);
    private static final String URL = "https://api.example.test/api/orders/7";
    private static final byte[] REQ = "POST /api/orders/7 HTTP/1.1\r\nHost: api.example.test\r\nContent-Length: 2\r\n\r\n{}"
            .getBytes(StandardCharsets.ISO_8859_1);

    @Test
    void originOfUrl() {
        assertEquals("https://api.example.test/", Engine.urlOrigin(URL));
        assertEquals("http://h.test:8080/", Engine.urlOrigin("http://h.test:8080"));
        assertNull(Engine.urlOrigin("/no/scheme"));
        assertNull(Engine.urlOrigin(null));
    }

    @Test
    void outOfScopeSendWarnsAndNothingIsAdded() {
        StubBridge b = new StubBridge();
        Engine e = new Engine(b, Prefs.memory(), null);
        e.open(new MemoryStorage());
        try {
            AtomicReference<Engine.Message> tapped = new AtomicReference<>();
            e.setReleasedTap((m, at) -> tapped.set(m));
            Engine.ReleasedSend done = e.sendReleased(SVC, REQ, "POST", "/api/orders/7", URL, 0L, false, "test");
            assertEquals(200, done.status());
            assertArrayEquals(REQ, b.lastReq, "JCrawl never adds anything to the request");
            assertTrue(b.out.stream().anyMatch(l -> l.contains("CẢNH BÁO Logger++") && l.contains("Target Scope")), b.out.toString());
            assertNotNull(tapped.get(), "the released tap sees the exchange");
            assertArrayEquals(REQ, tapped.get().request());
            assertNotNull(tapped.get().response());

            b.out.clear();
            b.scope = true;
            e.sendReleased(SVC, REQ, "POST", "/api/orders/7", URL, 0L, false, "test");
            assertTrue(b.out.stream().noneMatch(l -> l.contains("CẢNH BÁO Logger++")), "in scope: no warning");
            assertNull(e.loggerBlindReason(URL, false));
            assertNotNull(e.loggerBlindReason(URL, true), "Gửi riêng is never seen by Logger++");
        } finally {
            e.close();
        }
    }

    @Test
    void scopeQuestionBeforeHeldSend() {
        StubBridge b = new StubBridge();
        Engine e = new Engine(b, Prefs.memory(), null);
        e.open(new MemoryStorage());
        try {
            List<String> asked = new ArrayList<>();
            AtomicReference<Engine.ScopeChoice> answer = new AtomicReference<>(Engine.ScopeChoice.CANCEL);
            e.setScopeAsk(o -> {
                asked.add(o);
                return answer.get();
            });
            ProxyInterceptQueue.PendingRequest pr = e.proxyQueue().enqueue(SVC, "POST", "/api/orders/7", URL, "b", "test",
                    null, REQ);
            assertEquals(Engine.HeldRelease.CANCELLED,
                    e.releaseHeld(pr, ProxyInterceptQueue.ResolutionKind.FORWARD, REQ));
            assertEquals(List.of("https://api.example.test/"), asked);
            assertFalse(pr.isDone(), "Thôi: still waiting");
            assertEquals(1, e.proxyQueue().pendingCount());

            // the web page never asks
            answer.set(Engine.ScopeChoice.ADD_AND_SEND);
            assertEquals(Engine.HeldRelease.RELEASED,
                    e.releaseHeld(pr, ProxyInterceptQueue.ResolutionKind.FORWARD_QUIET, REQ, false));
            assertEquals(1, asked.size(), "quiet / web: no question");

            ProxyInterceptQueue.PendingRequest pr2 = e.proxyQueue().enqueue(SVC, "POST", "/api/orders/8", URL, "b", "test",
                    null, REQ);
            assertEquals(Engine.HeldRelease.RELEASED, e.releaseHeld(pr2, ProxyInterceptQueue.ResolutionKind.FORWARD, REQ));
            assertEquals(List.of("https://api.example.test/"), b.added, "added to Burp's Scope on the user's choice");
            assertTrue(e.inBurpScope(URL));

            // now in scope: no question at all
            ProxyInterceptQueue.PendingRequest pr3 = e.proxyQueue().enqueue(SVC, "POST", "/api/orders/9", URL, "b", "test",
                    null, REQ);
            e.releaseHeld(pr3, ProxyInterceptQueue.ResolutionKind.FORWARD, REQ);
            assertEquals(2, asked.size());
        } finally {
            e.close();
        }
    }

    @Test
    void sendAnywayIsRememberedPerHost() {
        StubBridge b = new StubBridge();
        Engine e = new Engine(b, Prefs.memory(), null);
        e.open(new MemoryStorage());
        try {
            AtomicInteger asked = new AtomicInteger();
            e.setScopeAsk(o -> {
                asked.incrementAndGet();
                return Engine.ScopeChoice.SEND;
            });
            assertTrue(e.scopeCheckBeforeSend(URL));
            assertTrue(e.scopeCheckBeforeSend(URL));
            assertEquals(1, asked.get(), "Gửi luôn: not asked again for this host");
            assertTrue(b.added.isEmpty());

            AtomicInteger nulls = new AtomicInteger();
            e.setScopeAsk(o -> {
                nulls.incrementAndGet();
                return null;
            });
            assertTrue(e.scopeCheckBeforeSend("https://third.example.test/x"), "nobody to ask: sent");
            assertTrue(e.scopeCheckBeforeSend("https://third.example.test/y"));
            assertEquals(2, nulls.get(), "and asked again next time (nothing remembered)");

            Config c = e.config().copy();
            c.quietSend = true;
            e.applyConfig(c);
            assertTrue(e.scopeCheckBeforeSend("https://other.example.test/x"));
            assertEquals(1, asked.get(), "Gửi riêng: Logger++ never sees it, nothing to ask");
        } finally {
            e.close();
        }
    }

    @Test
    void directPushOptionRoundTrips() {
        Config c = new Config();
        assertFalse(c.heldPushDirect, "off by default (no double upload)");
        c.heldPushDirect = true;
        assertTrue(Config.fromMap(c.toMap()).heldPushDirect);
        assertTrue(c.copy().heldPushDirect);
    }
}
