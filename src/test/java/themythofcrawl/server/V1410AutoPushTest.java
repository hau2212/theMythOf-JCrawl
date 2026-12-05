package themythofcrawl.server;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.Json;
import themythofcrawl.model.Service;

/** V_14.10 "Tự đẩy lên server": the rules (on/off, scope, host/path, Excel, status, duplicates) and the Elastic writer. */
class V1410AutoPushTest {

    private static final Service SHOP = new Service("shop.example.test", 443, true);
    private static final byte[] REQ = ("POST /api/orders/12?x=1 HTTP/1.1\r\nHost: shop.example.test\r\nContent-Type: application/json\r\n\r\n"
            + "{\"a\":1}").getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] RESP = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{\"ok\":true}"
            .getBytes(StandardCharsets.ISO_8859_1);

    private static AutoPush.Settings on() {
        AutoPush.Settings d = AutoPush.Settings.defaults();
        return new AutoPush.Settings(true, d.burpScopeOnly(), d.hosts(), d.excludes(), d.paths(), d.excelOnly(), d.notInExcel(),
                d.status(), d.methods(), d.skipStatic(), d.duplicate(), d.onlyWhenCapturing());
    }

    private static AutoPush.Facts facts(String method, String path, int status, boolean scope, boolean excel, List<String> dup) {
        return new AutoPush.Facts(method, "shop.example.test", 443, path, status, scope, false, excel, dup, false, true, false, false);
    }

    private static AutoPush.Kind kind(AutoPush.Settings s, AutoPush.Facts f) {
        return AutoPush.decide(s, f).kind();
    }

    @Test
    void offByDefaultAndOffMeansNothing() {
        AutoPush.Settings d = AutoPush.Settings.defaults();
        assertFalse(d.enabled());
        assertTrue(d.burpScopeOnly());
        assertTrue(d.excelOnly());
        assertEquals(AutoPush.Choice.SKIP, d.notInExcel());
        assertEquals(AutoPush.Choice.ASK, d.duplicate());
        assertEquals(AutoPush.Kind.SKIP, kind(d, facts("POST", "/api/x", 200, true, true, List.of())));
    }

    @Test
    void inScopeInExcelOkIsPushed() {
        assertEquals(AutoPush.Kind.PUSH, kind(on(), facts("POST", "/api/x", 200, true, true, List.of())));
        assertEquals(AutoPush.Kind.SKIP, kind(on(), facts("POST", "/api/x", 200, false, true, List.of())), "out of Burp scope");
        assertEquals(AutoPush.Kind.SKIP, kind(on(), facts("POST", "/api/x", 400, true, true, List.of())), "only 2xx");
        assertEquals(AutoPush.Kind.SKIP, kind(on(), facts("POST", "/api/x", 0, true, true, List.of())), "no response");
        assertEquals(AutoPush.Kind.SKIP, kind(on(), facts("OPTIONS", "/api/x", 200, true, true, List.of())));
    }

    @Test
    void notInExcelFollowsTheChoice() {
        AutoPush.Facts f = facts("POST", "/api/x", 200, true, false, List.of());
        assertEquals(AutoPush.Kind.SKIP, kind(on(), f));
        AutoPush.Settings s = on();
        AutoPush.Settings ask = new AutoPush.Settings(true, true, List.of(), List.of(), List.of(), true, AutoPush.Choice.ASK,
                s.status(), List.of(), true, AutoPush.Choice.ASK, false);
        assertEquals(AutoPush.Kind.ASK, kind(ask, f));
        AutoPush.Settings push = new AutoPush.Settings(true, true, List.of(), List.of(), List.of(), true, AutoPush.Choice.PUSH,
                s.status(), List.of(), true, AutoPush.Choice.ASK, false);
        assertEquals(AutoPush.Kind.PUSH, kind(push, f));
        AutoPush.Settings any = new AutoPush.Settings(true, true, List.of(), List.of(), List.of(), false, AutoPush.Choice.SKIP,
                s.status(), List.of(), true, AutoPush.Choice.ASK, false);
        assertEquals(AutoPush.Kind.PUSH, kind(any, f), "Excel filter off: every matching request");
    }

    @Test
    void duplicatesAskPushOrSkipAndAnExactCopyNeverGoesTwice() {
        AutoPush.Facts dup = facts("POST", "/api/x", 200, true, true, List.of("server đã có"));
        AutoPush.Decision d = AutoPush.decide(on(), dup);
        assertEquals(AutoPush.Kind.ASK, d.kind());
        assertTrue(d.reason().contains("server đã có"), d.reason());
        AutoPush.Settings s = on();
        for (AutoPush.Choice c : AutoPush.Choice.values()) {
            AutoPush.Settings x = new AutoPush.Settings(true, true, List.of(), List.of(), List.of(), true, AutoPush.Choice.SKIP,
                    s.status(), List.of(), true, c, false);
            assertEquals(AutoPush.Kind.valueOf(c == AutoPush.Choice.ASK ? "ASK" : c == AutoPush.Choice.PUSH ? "PUSH" : "SKIP"),
                    kind(x, dup));
        }
        AutoPush.Facts exact = new AutoPush.Facts("POST", "shop.example.test", 443, "/api/x", 200, true, false, true, List.of(), true,
                true, true, false);
        assertEquals(AutoPush.Kind.SKIP, kind(on(), exact), "same request + response already pushed, even with 'always'");
    }

    @Test
    void alwaysAndNeverPerApi() {
        AutoPush.Facts always = new AutoPush.Facts("POST", "shop.example.test", 443, "/api/x", 200, true, false, false,
                List.of("JCrawl đã đẩy"), false, true, true, false);
        assertEquals(AutoPush.Kind.PUSH, kind(on(), always));
        AutoPush.Facts never = new AutoPush.Facts("POST", "shop.example.test", 443, "/api/x", 200, true, false, true, List.of(), false,
                true, false, true);
        assertEquals(AutoPush.Kind.SKIP, kind(on(), never));
    }

    @Test
    void hostPathMethodAndExcludeFilters() {
        AutoPush.Settings s = new AutoPush.Settings(true, false, List.of("*.example.test"), List.of("/api/logout"), List.of("/api/**"),
                false, AutoPush.Choice.SKIP, AutoPush.StatusRule.OK_2XX_3XX, List.of("post", "PUT"), true, AutoPush.Choice.ASK, false);
        assertEquals(List.of("POST", "PUT"), s.methods());
        assertEquals(AutoPush.Kind.PUSH, kind(s, facts("POST", "/api/a/b?c=1", 302, false, false, List.of())));
        assertEquals(AutoPush.Kind.SKIP, kind(s, facts("GET", "/api/a", 200, false, false, List.of())), "method");
        assertEquals(AutoPush.Kind.SKIP, kind(s, facts("POST", "/web/a", 200, false, false, List.of())), "path");
        assertEquals(AutoPush.Kind.SKIP, kind(s, facts("POST", "/api/logout", 200, false, false, List.of())), "exclude");
        AutoPush.Facts other = new AutoPush.Facts("POST", "evil.test", 443, "/api/a", 200, false, false, false, List.of(), false, true,
                false, false);
        assertEquals(AutoPush.Kind.SKIP, kind(s, other), "host");

        assertTrue(AutoPush.hostMatches("*.shop.vn", "shop.vn", 443));
        assertTrue(AutoPush.hostMatches("*.shop.vn", "api.shop.vn", 443));
        assertFalse(AutoPush.hostMatches("*.shop.vn", "evilshop.vn", 443));
        assertTrue(AutoPush.hostMatches("api.x.com:8443", "API.x.com", 8443));
        assertFalse(AutoPush.hostMatches("api.x.com:8443", "api.x.com", 443));
        assertTrue(AutoPush.pathMatches("/api/*", "/api/orders"));
        assertFalse(AutoPush.pathMatches("/api/*", "/api/orders/1"));
        assertTrue(AutoPush.pathMatches("/admin/**", "/admin/a/b/c"));
        assertTrue(AutoPush.pathMatches("/orders", "/orders/7"));
        assertFalse(AutoPush.pathMatches("/orders", "/ordersx"));
    }

    @Test
    void onlyWhenCapturing() {
        AutoPush.Settings s = new AutoPush.Settings(true, true, List.of(), List.of(), List.of(), true, AutoPush.Choice.SKIP,
                AutoPush.StatusRule.OK_2XX, List.of(), true, AutoPush.Choice.ASK, true);
        AutoPush.Facts notCapturing = new AutoPush.Facts("POST", "shop.example.test", 443, "/api/x", 200, true, false, true, List.of(),
                false, false, false, false);
        assertEquals(AutoPush.Kind.SKIP, kind(s, notCapturing));
    }

    @Test
    void settingsRoundTripAndTolerateJunk() {
        AutoPush.Settings s = new AutoPush.Settings(true, false, List.of("a.test"), List.of("/x"), List.of("/api/**"), false,
                AutoPush.Choice.ASK, AutoPush.StatusRule.ANY, List.of("POST"), false, AutoPush.Choice.PUSH, true);
        assertEquals(s, AutoPush.Settings.fromJson(s.toJson()));
        assertEquals(AutoPush.Settings.defaults(), AutoPush.Settings.fromJson("{not json"));
        assertEquals(AutoPush.Settings.defaults(), AutoPush.Settings.fromJson(null));
    }

    // ------------------------------------------------------------------ Elastic
    private static ElasticPush.Config elastic() {
        return new ElasticPush.Config("https", "https://elastic.example.test/", 443, "basic", "tester", "", "");
    }

    @Test
    void documentUsesLoggerPlusPlusFieldNamesAndTheOriginalBytes() {
        Map<String, Object> d = ElasticPush.document(SHOP, REQ, RESP, 1_700_000_000_000L, 1_700_000_000_250L, "PROXY", null);
        assertEquals("POST", d.get("Request.Method"));
        assertEquals("https://shop.example.test/api/orders/12?x=1", d.get("Request.URL"));
        assertEquals("/api/orders/12", d.get("Request.Path"));
        assertEquals("x=1", d.get("Request.Query"));
        assertEquals(200, d.get("Response.Status"));
        assertEquals("Proxy", d.get("Entry.Tool"));
        assertEquals(1_700_000_000_000L, d.get("Request.Time"));
        assertEquals(250, d.get("Response.RTT"));
        assertArrayEquals(REQ, Base64.getDecoder().decode((String) d.get("Request.AsBase64")), "the request exactly as it happened");
        assertArrayEquals(RESP, Base64.getDecoder().decode((String) d.get("Response.AsBase64")));
        assertEquals("{\"a\":1}", d.get("Request.Body"));
    }

    @Test
    void learnedFormatKeepsTheIndexFieldsAndTimeStyle() {
        List<String[]> calls = new ArrayList<>();
        ElasticPush ep = new ElasticPush((m, url, h, body) -> {
            calls.add(new String[] {m, url, h.get("Authorization"), body});
            return new TrackingClient.Page(200, "{\"hits\":{\"hits\":[{\"_source\":{\"Request.Method\":\"GET\",\"Request.URL\":\"u\","
                    + "\"Request\":{\"Time\":\"2026/01/02 03:04:05\"},\"Response.Status\":200,\"Entry.Tool\":\"Repeater\"}}]}}", "");
        });
        ElasticPush.Format f = ep.learn(elastic(), "s3cret", "4903");
        assertNotNull(f);
        assertFalse(f.timeAsNumber());
        assertTrue(f.fields().containsAll(Set.of("Request.Method", "Request.URL", "Request.Time", "Response.Status", "Entry.Tool")));
        assertEquals("GET", calls.get(0)[0]);
        assertEquals("https://elastic.example.test/4903/_search?size=1", calls.get(0)[1]);
        assertEquals("Basic " + Base64.getEncoder().encodeToString("tester:s3cret".getBytes(StandardCharsets.UTF_8)), calls.get(0)[2]);
        Map<String, Object> d = ElasticPush.document(SHOP, REQ, RESP, 1_700_000_000_000L, 0, "PROXY", f);
        assertEquals(Set.of("Request.Method", "Request.URL", "Request.Time", "Response.Status", "Entry.Tool"), d.keySet());
        assertTrue(d.get("Request.Time") instanceof String, "time written as text like the index");
    }

    @Test
    void addOnlyPostsOneDocumentToTheRoundIndex() {
        List<String[]> calls = new ArrayList<>();
        ElasticPush ep = new ElasticPush((m, url, h, body) -> {
            calls.add(new String[] {m, url, body});
            return new TrackingClient.Page(201, "{\"result\":\"created\"}", "");
        });
        Map<String, Object> doc = ElasticPush.document(SHOP, REQ, RESP, 1L, 2L, "PROXY", null);
        ElasticPush.Result r = ep.add(elastic(), "s3cret", "4903", doc);
        assertTrue(r.ok());
        assertEquals(1, calls.size());
        assertEquals("POST", calls.get(0)[0]);
        assertEquals("https://elastic.example.test/4903/_doc", calls.get(0)[1]);
        assertFalse(calls.get(0)[2].contains("s3cret"), "the password never goes into the document");
        assertEquals("POST", ((Map<?, ?>) Json.parse(calls.get(0)[2])).get("Request.Method"));

        assertFalse(ep.add(elastic(), "s3cret", "../_all", doc).ok(), "index must be a plain round name");
        assertFalse(ep.add(elastic(), "s3cret", "4903/_delete_by_query", doc).ok());
        assertEquals(1, calls.size());
        ElasticPush denied = new ElasticPush((m, url, h, body) -> new TrackingClient.Page(401, "", ""));
        ElasticPush.Result no = denied.add(elastic(), "bad", "4903", doc);
        assertFalse(no.ok());
        assertEquals(401, no.httpStatus());
    }

    @Test
    void fingerprintAndConfig() {
        assertEquals(ElasticPush.fingerprint(SHOP, REQ, RESP), ElasticPush.fingerprint(SHOP, REQ.clone(), RESP.clone()));
        assertNotEquals(ElasticPush.fingerprint(SHOP, REQ, RESP), ElasticPush.fingerprint(SHOP, REQ, "HTTP/1.1 400 x\r\n\r\n".getBytes()));
        ElasticPush.Config c = elastic();
        assertEquals("elastic.example.test", c.host());
        assertEquals("BASIC", c.auth());
        assertEquals(c, ElasticPush.Config.fromJson(c.toJson()));
        assertFalse(c.toJson().contains("s3cret"));
        assertNull(ElasticPush.proxyAddress(""));
        assertNull(ElasticPush.proxyAddress("host:notaport"));
        assertEquals(3128, ElasticPush.proxyAddress("http://127.0.0.1:3128/").getPort());
        assertEquals(8080, ElasticPush.proxyAddress("127.0.0.1").getPort());
    }
}
