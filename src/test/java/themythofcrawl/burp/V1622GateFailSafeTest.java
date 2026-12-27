package themythofcrawl.burp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import burp.api.montoya.core.ToolSource;
import burp.api.montoya.core.ToolType;
import burp.api.montoya.http.handler.HttpRequestToBeSent;
import burp.api.montoya.http.handler.RequestToBeSentAction;
import burp.api.montoya.proxy.http.InterceptedRequest;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.burp.V128GateTest.FakeActions;
import themythofcrawl.burp.V128GateTest.StubBridge;
import themythofcrawl.core.Config;
import themythofcrawl.core.ForwardDeliveryGuard;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Role;
import themythofcrawl.model.Service;

/** V_16.22: what was not approved never reaches the site, also when the time runs out, an error comes in between, or "Tự gửi" is on. */
class V1622GateFailSafeTest {
    private static final Service SITE = new Service("api.shop.vn", 443, true);

    private static Engine engine(StubBridge b, ProxyGate.Effect gate, boolean autoSend) {
        Engine e = new Engine(b, Prefs.memory(), null);
        e.open(new MemoryStorage());
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.apiRegexEnabled = false;
        c.inScopeOnly = false;
        c.autoSend = autoSend;
        c.autoSendOriginal = autoSend;
        c.sendProfile = Config.SendProfile.FAST;
        e.applyConfig(c);
        e.roles().setAll(List.of(role("nhan-vien"), role("khach")));
        if (gate != null) {
            e.setProxyGate(new ProxyGate.Settings(true, ProxyGate.Scope.ALL_HOSTS, "", "", "", Set.of("POST", "DELETE"), gate));
        }
        return e;
    }

    private static Role role(String name) {
        return new Role(name, true, List.of());
    }

    private static boolean soon(BooleanSupplier x) throws InterruptedException {
        for (long end = System.currentTimeMillis() + 5000; !x.getAsBoolean(); Thread.sleep(10)) {
            if (System.currentTimeMillis() > end) {
                return false;
            }
        }
        return true;
    }

    private static InterceptedRequest request(byte[] raw) {
        return V128GateTest.request(new String(raw, StandardCharsets.ISO_8859_1), 5, null);
    }

    private static ApiGroup only(Engine e, String path) {
        e.awaitCaptures();
        List<ApiGroup> l = e.groups().stream().filter(g -> path.equals(g.path())).toList();
        assertEquals(1, l.size(), path);
        return l.get(0);
    }

    /** The same request, but asking it for {@code broken} fails. */
    private static InterceptedRequest failing(InterceptedRequest is, String broken) {
        return (InterceptedRequest) Proxy.newProxyInstance(V1622GateFailSafeTest.class.getClassLoader(), new Class<?>[] {InterceptedRequest.class}, (p, m, a) -> {
            if (m.getName().equals(broken)) {
                throw new IllegalStateException("lỗi thử");
            }
            try {
                return m.invoke(is, a);
            } catch (InvocationTargetException x) {
                throw x.getCause();
            }
        });
    }

    @Test
    void whenTheTimeIsUpNothingIsSentByItselfAndALateSendShowsItsAnswer() throws Exception {
        StubBridge b = new StubBridge();
        Engine e = engine(b, ProxyGate.Effect.ASK, true);
        FakeActions act = new FakeActions();
        List<PendingRequest> seen = new CopyOnWriteArrayList<>();
        e.proxyQueue().addListener(() -> seen.addAll(e.proxyQueue().pending()));
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err, new ForwardDeliveryGuard(), 5_000L, 200L)) {
            assertEquals("drop", String.valueOf(gate.handleRequestReceived(request(V128GateTest.raw("DELETE", "/api/orders/9", "")))));
            ApiGroup g = only(e, "/api/orders/9");
            assertTrue(g.heldAtProxy(), "it never reached the site");
            Thread.sleep(500);
            assertEquals(0, b.sends.get() + b.quiet.get(), () -> "sent without being approved: " + b.sentReq);

            assertEquals(Engine.HeldRelease.SENT_LATE, e.releaseHeld(seen.get(0), ResolutionKind.FORWARD, null));
            assertTrue(soon(() -> Integer.valueOf(201).equals(g.origStatus())), "what the site answered stands at the API");
            assertFalse(g.heldAtProxy());
            Thread.sleep(200);
            assertEquals(1, b.sends.get());
            assertEquals(1, e.groups().size());
        } finally {
            e.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"url", "toByteArray", "httpService"})
    void anErrorWhileDecidingStopsWhatCouldChangeData(String broken) {
        StubBridge b = new StubBridge();
        Engine e = engine(b, ProxyGate.Effect.ASK, true);
        FakeActions act = new FakeActions();
        try (ProxyGateHandler gate = new ProxyGateHandler(e, act, b::err)) {
            assertEquals("drop", String.valueOf(gate.handleRequestReceived(failing(request(V128GateTest.raw("POST", "/api/orders", "{}")), broken))));
            assertTrue(b.logged("Lỗi cổng chặn"), b.log.toString());
            e.awaitCaptures();
            assertEquals(broken.equals("url") ? 1 : 0, e.groups().size(), "kept when there is something to keep");
            assertTrue(e.groups().stream().allMatch(ApiGroup::heldAtProxy));
            assertEquals("continue", String.valueOf(gate.handleRequestReceived(failing(request(V128GateTest.raw("GET", "/api/orders", "")), broken))),
                    "a page can still be read");
            e.gate().turn(false);
            assertEquals("continue", String.valueOf(gate.handleRequestReceived(failing(request(V128GateTest.raw("POST", "/api/orders", "{}")), broken))),
                    "nothing is stopped while Chặn is off");
            assertEquals(0, b.sends.get());
        } finally {
            e.close();
        }
    }

    @Test
    void aKeptRequestThatWentThroughLaterShowsTheRealAnswer() {
        StubBridge b = new StubBridge();
        Engine e = engine(b, ProxyGate.Effect.FAKE_200, false);
        try (ProxyGateHandler gate = new ProxyGateHandler(e, new FakeActions(), b::err)) {
            byte[] del = V128GateTest.raw("DELETE", "/api/orders/9", "");
            assertEquals("doNotIntercept", String.valueOf(gate.handleRequestReceived(request(del))));
            ApiGroup g = only(e, "/api/orders/9");
            assertTrue(g.heldAtProxy());

            // the same API for another order went through: the kept request is still one that was not sent
            e.onProxyMessage(new Engine.Message(SITE, V128GateTest.raw("DELETE", "/api/orders/12", ""), answer("200 OK", "{}"), "https://api.shop.vn/api/orders/12"));
            assertTrue(only(e, "/api/orders/9").heldAtProxy());
            assertEquals(null, g.origStatus());

            e.onProxyMessage(new Engine.Message(SITE, del, answer("409 Conflict", "{\"error\":1}"), "https://api.shop.vn/api/orders/9"));
            assertFalse(only(e, "/api/orders/9").heldAtProxy());
            assertEquals(409, g.origStatus());
        } finally {
            e.close();
        }
    }

    /** Burp sends what comes out of the Proxy; {@code broken} = asking the request for that fails. */
    private static String atTheSite(SpoofHttpHandler http, String tool, byte[] raw, String broken) {
        HttpRequestToBeSent is = (HttpRequestToBeSent) Proxy.newProxyInstance(V1622GateFailSafeTest.class.getClassLoader(), new Class<?>[] {HttpRequestToBeSent.class}, (p, m, a) -> {
            if (m.getName().equals(broken)) {
                throw new IllegalStateException("lỗi thử");
            }
            InterceptedRequest r = request(raw);
            return switch (m.getName()) {
                case "toolSource" -> Proxy.newProxyInstance(V1622GateFailSafeTest.class.getClassLoader(), new Class<?>[] {ToolSource.class},
                        (q, n, b) -> n.getName().equals("isFromTool") && ((ToolType[]) b[0])[0].name().equals(tool));
                case "httpService" -> r.httpService();
                case "toByteArray" -> r.toByteArray();
                case "method" -> r.method();
                default -> null;
            };
        });
        return String.valueOf(http.handleHttpRequestToBeSent(is));
    }

    private static SpoofHttpHandler http(ProxyGateHandler gate, StubBridge b, boolean broken) {
        return new SpoofHttpHandler(gate, b::err, new SpoofHttpHandler.Actions() {
            @Override
            public RequestToBeSentAction answer(byte[] response) {
                if (broken) {
                    throw new IllegalStateException("lỗi thử");
                }
                return action("answer");
            }

            @Override
            public RequestToBeSentAction drop() {
                return action("drop");
            }

            @Override
            public RequestToBeSentAction send(HttpRequestToBeSent req) {
                return action("SITE");
            }
        });
    }

    private static RequestToBeSentAction action(String name) {
        return (RequestToBeSentAction) Proxy.newProxyInstance(V1622GateFailSafeTest.class.getClassLoader(), new Class<?>[] {RequestToBeSentAction.class},
                (p, m, a) -> m.getName().equals("toString") ? name : null);
    }

    /** Delete pressed twice: both are kept, both are answered in place of the site, and only what was kept is. */
    @Test
    void twoEqualKeptRequestsBothStayAwayFromTheSite() {
        StubBridge b = new StubBridge();
        Engine e = engine(b, ProxyGate.Effect.FAKE_200, false);
        try (ProxyGateHandler gate = new ProxyGateHandler(e, new FakeActions(), b::err)) {
            SpoofHttpHandler http = http(gate, b, false);
            byte[] del = V128GateTest.raw("DELETE", "/api/orders/9", "");
            for (int i = 0; i < 2; i++) {
                assertEquals("doNotIntercept", String.valueOf(gate.handleRequestReceived(request(del))));
            }
            assertEquals("SITE", atTheSite(http, "REPEATER", del, null), "what you send by hand is yours");
            assertEquals("SITE", atTheSite(http, "PROXY", V128GateTest.raw("GET", "/api/orders/9", ""), null));
            assertEquals("answer", atTheSite(http, "PROXY", del, null));
            assertEquals("answer", atTheSite(http, "PROXY", del, null));
            assertEquals("SITE", atTheSite(http, "PROXY", del, null), "a third one was not kept");
        } finally {
            e.close();
        }
    }

    /** Two requests to one address with other bodies, one of them written anew by Burp on its way: no order lets one of them through. */
    @Test
    void theOrderInWhichBurpSendsKeptRequestsLetsNoneThrough() {
        StubBridge b = new StubBridge();
        Engine e = engine(b, ProxyGate.Effect.FAKE_200, false);
        byte[] one = V128GateTest.raw("POST", "/graphql", "{\"q\":1}"), two = V128GateTest.raw("POST", "/graphql", "{\"q\":2}");
        byte[] anew = new String(two, StandardCharsets.ISO_8859_1).replace("Host:", "host:").getBytes(StandardCharsets.ISO_8859_1);
        assertFalse(java.util.Arrays.equals(two, anew));
        for (List<byte[]> order : List.of(List.of(one, anew), List.of(anew, one))) {
            try (ProxyGateHandler gate = new ProxyGateHandler(e, new FakeActions(), b::err)) {
                gate.handleRequestReceived(request(one));
                gate.handleRequestReceived(request(two));
                for (byte[] x : order) {
                    assertEquals("answer", atTheSite(http(gate, b, false), "PROXY", x, null));
                }
            }
        }
        e.close();
    }

    /** What the site answered reaches the browser byte for byte: letters with accents, a picture. */
    @Test
    void theRealAnswerIsHandedOnByteForByte() throws Exception {
        byte[] body = new byte[256 + 12];
        for (int i = 0; i < 256; i++) {
            body[i] = (byte) i;
        }
        System.arraycopy("đã xóa".getBytes(StandardCharsets.UTF_8), 0, body, 256, "đã xóa".getBytes(StandardCharsets.UTF_8).length);
        byte[] head = ("HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1);
        StubBridge b = new StubBridge() {
            @Override
            public Sent send(Service s, byte[] r) {
                return new Sent(join(head, body), 5, null);
            }
        };
        Engine e = engine(b, ProxyGate.Effect.ASK, false);
        byte[] del = V128GateTest.raw("DELETE", "/api/orders/9", "");
        e.proxyQueue().addListener(() -> e.proxyQueue().pending().forEach(p -> e.releaseHeld(p, ResolutionKind.FORWARD, null)));
        try (ProxyGateHandler gate = new ProxyGateHandler(e, new FakeActions(), b::err)) {
            assertEquals("doNotIntercept", String.valueOf(gate.handleRequestReceived(request(del))));
            byte[] got = gate.takeSpoof(SITE, del);
            assertArrayEquals(body, java.util.Arrays.copyOfRange(got, got.length - body.length, got.length));
        } finally {
            e.close();
        }
    }

    private static byte[] join(byte[] a, byte[] b) {
        byte[] all = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return all;
    }

    @Test
    void anErrorWhileAnsweringDropsTheKeptRequest() {
        StubBridge b = new StubBridge();
        Engine e = engine(b, ProxyGate.Effect.FAKE_200, false);
        try (ProxyGateHandler gate = new ProxyGateHandler(e, new FakeActions(), b::err)) {
            byte[] del = V128GateTest.raw("DELETE", "/api/orders/9", ""), get = V128GateTest.raw("GET", "/api/orders/9", "");
            assertEquals("SITE", atTheSite(http(gate, b, false), "PROXY", del, "toByteArray"), "nothing is kept, nothing is stopped");
            gate.handleRequestReceived(request(del));
            assertEquals("drop", atTheSite(http(gate, b, false), "PROXY", del, "toByteArray"));
            assertEquals("SITE", atTheSite(http(gate, b, false), "PROXY", get, "toByteArray"));
            assertEquals("drop", atTheSite(http(gate, b, true), "PROXY", del, null));
        } finally {
            e.close();
        }
    }

    private static byte[] answer(String status, String body) {
        return ("HTTP/1.1 " + status + "\r\nContent-Type: application/json\r\nContent-Length: " + body.length() + "\r\n\r\n" + body).getBytes(StandardCharsets.ISO_8859_1);
    }
}
