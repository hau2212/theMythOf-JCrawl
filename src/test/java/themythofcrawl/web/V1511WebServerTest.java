package themythofcrawl.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V_15.11 the WCrawl web server against a fake model: every guard, on a real socket. */
class V1511WebServerTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private final List<String> acts = new ArrayList<>();
    private WebServer server;
    private int port;

    @BeforeEach
    void start() throws Exception {
        WebModel fake = new WebModel() {
            @Override
            public Object read(String what, Map<String, String> q) {
                return switch (what) {
                    case "summary" -> Map.of("version", "test", "capture", true);
                    case "api" -> Map.of("id", q.getOrDefault("id", ""));
                    default -> null;
                };
            }

            @Override
            public Map<String, Object> act(String what, Map<String, Object> body) {
                if (!"capture".equals(what)) {
                    return null;
                }
                acts.add(what + "=" + body.get("on"));
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("ok", true);
                m.put("note", "Đã tắt Ghi API");
                return m;
            }
        };
        server = new WebServer(fake, SECRET);
        server.start();
        port = server.port();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    record Reply(int code, String head, String body) {
    }

    private Reply raw(String method, String path, Map<String, String> headers, String body) throws Exception {
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), port)) {
            s.setSoTimeout(5000);
            byte[] b = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            StringBuilder sb = new StringBuilder(method + " " + path + " HTTP/1.1\r\n");
            Map<String, String> h = new LinkedHashMap<>();
            h.put("Host", "127.0.0.1:" + port);
            h.putAll(headers);
            if (b.length > 0 || "POST".equals(method)) {
                h.put("Content-Length", String.valueOf(b.length));
            }
            h.forEach((k, v) -> sb.append(k).append(": ").append(v).append("\r\n"));
            sb.append("\r\n");
            OutputStream o = s.getOutputStream();
            o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            o.write(b);
            o.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            in.transferTo(all);                         // V_16.21: ends because the server closes, nobody asked it to
            String text = all.toString(StandardCharsets.UTF_8);
            int split = text.indexOf("\r\n\r\n");
            String head = split < 0 ? text : text.substring(0, split);
            String rest = split < 0 ? "" : text.substring(split + 4);
            int code = Integer.parseInt(head.split(" ")[1]);
            return new Reply(code, head, rest);
        }
    }

    private Map<String, String> cookie() {
        return new LinkedHashMap<>(Map.of("Cookie", "wcrawl_" + port + "=" + SECRET));
    }

    @Test
    void listensOnLoopbackOnly() {
        assertTrue(server.url().startsWith("http://127.0.0.1:" + port + "/?k="));
    }

    @Test
    void noCookieMeans401EvenForThePage() throws Exception {
        assertEquals(401, raw("GET", "/", Map.of(), null).code());
        assertEquals(401, raw("GET", "/api/summary", Map.of(), null).code());
        assertEquals(401, raw("GET", "/app.js", Map.of(), null).code());
        assertEquals(401, raw("GET", "/?k=wrong", Map.of(), null).code());
    }

    @Test
    void keyOnceThenCookieAndRedirectWithoutKey() throws Exception {
        Reply r = raw("GET", "/?k=" + SECRET, Map.of(), null);
        assertEquals(303, r.code());
        String head = r.head().toLowerCase();
        assertTrue(head.contains("set-cookie: wcrawl_" + port + "=" + SECRET.toLowerCase()));
        assertTrue(head.contains("httponly") && head.contains("samesite=strict"));
        assertTrue(head.contains("location: /\r\n") || head.endsWith("location: /"));
        Reply page = raw("GET", "/", cookie(), null);
        assertEquals(200, page.code());
        assertTrue(page.body().contains("WCrawl"));
        assertTrue(page.head().toLowerCase().contains("content-security-policy: default-src 'self'"));
        assertTrue(page.head().toLowerCase().contains("x-frame-options: deny"));
        assertTrue(page.head().toLowerCase().contains("cache-control: no-store"));
    }

    @Test
    void foreignHostIsRefused() throws Exception {
        Map<String, String> h = cookie();
        h.put("Host", "evil.test:" + port);
        assertEquals(421, raw("GET", "/api/summary", h, null).code());
    }

    @Test
    void readsJsonFromTheModel() throws Exception {
        Reply r = raw("GET", "/api/summary", cookie(), null);
        assertEquals(200, r.code());
        assertTrue(r.head().toLowerCase().contains("application/json"));
        assertTrue(r.body().contains("\"capture\":true"));
        assertTrue(raw("GET", "/api/api?id=12", cookie(), null).body().contains("\"12\""));
        assertEquals(404, raw("GET", "/api/nothing", cookie(), null).code());
        assertEquals(404, raw("GET", "/api/../etc", cookie(), null).code());
        assertEquals(404, raw("GET", "/secret.txt", cookie(), null).code());
    }

    @Test
    void postNeedsHeaderAndOrigin() throws Exception {
        Map<String, String> h = cookie();
        h.put("Origin", "http://127.0.0.1:" + port);
        assertEquals(403, raw("POST", "/api/capture", h, "{\"on\":false}").code(), "no X-WCrawl");
        h.put("X-WCrawl", "1");
        h.put("Origin", "http://evil.test");
        assertEquals(403, raw("POST", "/api/capture", h, "{\"on\":false}").code(), "foreign origin");
        assertTrue(acts.isEmpty(), "a refused POST never reaches the model");
        h.put("Origin", "http://127.0.0.1:" + port);
        Reply ok = raw("POST", "/api/capture", h, "{\"on\":false}");
        assertEquals(200, ok.code());
        assertEquals(List.of("capture=false"), acts);
        assertEquals(404, raw("POST", "/api/unknown", h, "{}").code());
    }

    @Test
    void bodyIsLimited() throws Exception {
        Map<String, String> h = cookie();
        h.put("Origin", "http://127.0.0.1:" + port);
        h.put("X-WCrawl", "1");
        String big = "{\"on\":\"" + "x".repeat(WebGuard.MAX_BODY + 10) + "\"}";
        assertEquals(413, raw("POST", "/api/capture", h, big).code());
        assertTrue(acts.isEmpty());
    }

    @Test
    void stopEndsEveryWebThread() throws Exception {
        raw("GET", "/api/summary", cookie(), null);
        server.stop();
        Thread.sleep(200);
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            assertFalse(t.isAlive() && t.getName().startsWith("JCrawl-web"), "still running: " + t.getName());
        }
        assertFalse(server.running());
    }
}
