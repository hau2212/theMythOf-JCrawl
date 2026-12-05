package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.Json;
import themythofcrawl.export.LoggerPlusPlusJson;
import themythofcrawl.model.Service;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;

/** V_13.9 server core: PATCH name/note/owner only, status counts, name styles, Logger++ import file. Synthetic data. */
class V139ServerCoreTest {

    private static TrackingConfig cfg() {
        return new TrackingConfig("https://tracking.example.test", "", "", "", "4903", "me", 0, 60, false, false, false, "");
    }

    @Test
    void patchSendsOnlyTheAllowedFieldsToTheItemUrl() {
        List<String[]> calls = new ArrayList<>();
        TrackingClient c = new TrackingClient((u, hn, hv) -> {
            throw new AssertionError("no GET here");
        }, (url, hn, hv, body) -> {
            calls.add(new String[] {url, hn, hv, body});
            return new TrackingClient.Page(200, "{\"id\":\"6b13\",\"round\":\"4903\",\"name\":\"A > B\",\"note\":\"d\",\"method\":\"POST\","
                    + "\"url\":\"https://shop.test/api/x\"}", "");
        });
        TrackingClient.Update u = c.update(cfg(), "TOK", "6b13", Map.of("name", "A > B"));
        assertTrue(u.ok(), u.error());
        assertEquals("https://tracking.example.test/api/tracking/round/4903/path/6b13/", calls.get(0)[0]);
        assertEquals("Authorization", calls.get(0)[1]);
        assertEquals("Token TOK", calls.get(0)[2]);
        assertEquals(Map.of("name", "A > B"), Json.parse(calls.get(0)[3]));
        assertEquals("A > B", u.item().name());
        assertEquals("d", u.item().note());

        Map<String, String> both = new LinkedHashMap<>();
        both.put("note", "xem lại");
        both.put("owner", "sieutq2");
        assertTrue(c.update(cfg(), "TOK", "6b13", both).ok());
        assertEquals(both, Json.parse(calls.get(1)[3]));

        // never anything else, never a strange id
        assertFalse(c.update(cfg(), "TOK", "6b13", Map.of("status", "Done")).ok());
        assertFalse(c.update(cfg(), "TOK", "6b13", Map.of("vulnerable", "true")).ok());
        assertFalse(c.update(cfg(), "TOK", "../../x", Map.of("name", "n")).ok());
        assertFalse(c.update(cfg(), "TOK", "6b13?x=1", Map.of("name", "n")).ok());
        assertFalse(c.update(cfg(), "TOK", "6b13", Map.of()).ok());
        assertEquals(2, calls.size(), "refused updates never reach the server");
        assertEquals(java.util.Set.of("name", "note", "owner"), TrackingClient.WRITABLE);
    }

    @Test
    void patchErrorsAreExplainedAndRedirectsNotFollowed() {
        int[] status = {403};
        TrackingClient c = new TrackingClient((u, hn, hv) -> null,
                (url, hn, hv, body) -> new TrackingClient.Page(status[0], "", "https://evil.test/"));
        assertTrue(c.update(cfg(), "T", "a1", Map.of("name", "x")).error().contains("403"));
        status[0] = 302;
        assertTrue(c.update(cfg(), "T", "a1", Map.of("name", "x")).error().contains("chuyển hướng"));
        TrackingConfig http = new TrackingConfig("http://tracking.example.test", "", "", "", "4903", "", 0, 60, false, false, false, "");
        assertFalse(c.update(http, "T", "a1", Map.of("name", "x")).ok(), "HTTPS only");
        assertFalse(new TrackingClient((u, hn, hv) -> null).update(cfg(), "T", "a1", Map.of("name", "x")).ok(), "read-only client");
    }

    @Test
    void statusCountsAreReadOnly() {
        String[] asked = new String[1];
        TrackingClient c = new TrackingClient((url, hn, hv) -> {
            asked[0] = url;
            return new TrackingClient.Page(200, "{\"NotFound\":0,\"Todo\":718,\"Doing\":98,\"Reviewed\":274}", "");
        });
        TrackingClient.Status s = c.status(cfg(), "T");
        assertTrue(s.ok(), s.error());
        assertEquals("https://tracking.example.test/api/tracking/round/4903/status/", asked[0]);
        assertEquals(718, s.counts().get("Todo"));
        assertEquals(1090, s.total());
    }

    @Test
    void nameStyles() {
        String branch = "Toppage > Knowledge Base > button \"Copy to bid\"";
        List<NameStyle> all = NameStyle.builtIns();
        assertEquals(branch, NameStyle.byId(all, NameStyle.JCRAWL).apply(branch, Map.of()));
        assertEquals("Home Page > Knowledge Base > button \"Copy to bid\"", NameStyle.byId(all, "server-like").apply(branch, Map.of()));
        assertEquals("Knowledge Base > button \"Copy to bid\"", NameStyle.byId(all, "no-root").apply(branch, Map.of()));
        assertEquals("button \"Copy to bid\"", NameStyle.byId(all, "leaf").apply(branch, Map.of()));
        assertEquals("17. Toppage > Knowledge Base > button \"Copy to bid\"", NameStyle.byId(all, "stt").apply(branch, Map.of("stt", "17")));

        NameStyle mine = new NameStyle("mine", "Của tôi", ">", "Toppage", "Home Page", 0,
                List.<String[]>of(new String[] {"button ", "Click button "}), "[{method}] ", " ({account})", 0);
        assertEquals("[POST] Home Page>Knowledge Base>Click button \"Copy to bid\" (staff)",
                mine.apply(branch, Map.of("method", "POST", "account", "staff")));
        NameStyle shortOne = new NameStyle("s", "s", " > ", "", "", 0, List.of(), "", "", 20);
        assertTrue(shortOne.apply(branch, Map.of()).length() <= 20);

        assertTrue(NameStyle.sameName("Home Page > Knowledge Base >Fsoft Overview", "home page>knowledge base > Fsoft  Overview"));
        assertTrue(NameStyle.sameName("A -> B", "A > B"));
        assertFalse(NameStyle.sameName("A > B", "A > C"));

        List<NameStyle> withMine = new ArrayList<>(all);
        withMine.add(mine);
        List<NameStyle> back = NameStyle.load(NameStyle.saveCustom(withMine));
        assertEquals(all.size() + 1, back.size());
        assertEquals(mine.apply(branch, Map.of("method", "GET")), NameStyle.byId(back, "mine").apply(branch, Map.of("method", "GET")));
        assertEquals(all.size(), NameStyle.load("not json").size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void loggerPlusPlusImportFileHasTheOriginalPairMarkedNotExported() throws Exception {
        byte[] req = "POST /api/v1/client/auth/azure/refresh HTTP/1.1\r\nHost: api.shop.test\r\nContent-Length: 2\r\n\r\n{}"
                .getBytes(StandardCharsets.ISO_8859_1);
        byte[] resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 11\r\n\r\n{\"ok\":true}"
                .getBytes(StandardCharsets.ISO_8859_1);
        long t = 1_764_900_000_000L;
        String json = LoggerPlusPlusJson.write(List.of(new LoggerPlusPlusJson.Pair(new Service("api.shop.test", 443, true),
                req, resp, t, t + 1500, "proxy")));
        // V_14.11: Logger++ reads only the first line of the file: one line, ASCII only
        assertFalse(json.contains("\n") || json.contains("\r"), "the whole file must be one line");
        assertTrue(json.chars().allMatch(ch -> ch < 0x7F), "ASCII only");
        List<Object> arr = (List<Object>) Json.parse(json.lines().findFirst().orElse(""));
        assertEquals(1, arr.size());
        Map<String, Object> e = (Map<String, Object>) arr.get(0);
        Map<String, Object> entry = (Map<String, Object>) e.get("Entry");
        Map<String, Object> rq = (Map<String, Object>) e.get("Request");
        Map<String, Object> rs = (Map<String, Object>) e.get("Response");
        assertEquals(Boolean.FALSE, entry.get("Exported"), "Re Push uploads entries not exported yet");
        assertEquals("PROXY", entry.get("Tool"));
        assertArrayEquals(req, Base64.getDecoder().decode((String) rq.get("AsBase64")));
        assertArrayEquals(resp, Base64.getDecoder().decode((String) rs.get("AsBase64")));
        assertEquals("https://api.shop.test/api/v1/client/auth/azure/refresh", rq.get("URL"));
        assertEquals(200.0, ((Number) rs.get("Status")).doubleValue());
        // the same parser Logger++ uses reads the original times back
        SimpleDateFormat fmt = new SimpleDateFormat(LoggerPlusPlusJson.DATE_FORMAT, Locale.getDefault());
        assertEquals(t / 1000, fmt.parse((String) rq.get("Time")).getTime() / 1000);
        assertEquals((t + 1500) / 1000, fmt.parse((String) rs.get("Time")).getTime() / 1000);
        assertEquals(200, LoggerPlusPlusJson.status(resp));
    }

    @Test
    void nothingIsAddedToARequestAnyMore() {
        themythofcrawl.app.Engine e = new themythofcrawl.app.Engine(new themythofcrawl.app.Bridge() {
            @Override public boolean inScope(String url) { return true; }
            @Override public Sent send(Service s, byte[] req) { return new Sent(null, 0, "x"); }
            @Override public void toRepeater(Service s, byte[] req, String tab) { }
            @Override public void out(String line) { }
            @Override public void err(String line) { }
        }, themythofcrawl.app.Prefs.memory(), null);
        try {
            e.setTrackingGuard((m, s, p, test) -> true);
            byte[] r = "GET /x HTTP/1.1\r\nHost: a\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1);
            assertSame(r, e.guardUpload(r, "GET", new Service("a", 443, true), "/x", true));
        } finally {
            e.close();
        }
    }
}
