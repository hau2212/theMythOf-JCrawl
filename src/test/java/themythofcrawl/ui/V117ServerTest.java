package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Json;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.RoundGuard;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TokenStore;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;

/** V_11.7: the tracking server round is the source of truth (synthetic data with the real round's shape). */
class V117ServerTest {
    static Map<String, Object> line(String id, String round, String method, String url, int code, String user, String name, int es) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("es_requests", new ArrayList<>(java.util.Collections.nCopies(es, "x")));
        m.put("es_requests_len", es);
        m.put("time", "2026-11-25 14:46:0" + id.length() % 10);
        m.put("name", name);
        m.put("url", url);
        m.put("method", method);
        m.put("status_code", String.valueOf(code));
        m.put("round", round);
        m.put("round_order", (double) Integer.parseInt(id.replaceAll("\\D", "")));
        m.put("user", user);
        m.put("status", "Todo");
        m.put("vulnerable", null);
        m.put("history", null);
        return m;
    }

    static List<Map<String, Object>> round() {
        List<Map<String, Object>> l = new ArrayList<>();
        l.add(line("i1", "4902", "GET", "https://shop.test/api/users/1", 200, "haunt60", "Home -> Users", 1));
        l.add(line("i2", "4902", "GET", "https://shop.test/api/search?q=a", 200, "haunt60", "", 2));
        l.add(line("i3", "4902", "POST", "https://shop.test/api/orders", 403, "khangvtm2", "Section \"Orders\" > button \"Lưu\"", 1));
        l.add(line("i4", "4902", "GET", "https://other.test/api/x", 200, "khangvtm2", "Home -> Khác", 1));
        l.add(line("i5", "4826", "GET", "https://shop.test/api/leak", 200, "x", "", 1));   // another round: must be dropped
        return l;
    }

    static TrackingConfig cfg() {
        return TrackingConfig.defaults().withRound("4902");
    }

    @Test
    void clientReadsListAndPagesSafely() {
        List<String> seenHeaders = new ArrayList<>();
        TrackingClient c = new TrackingClient((url, hn, hv) -> {
            seenHeaders.add(hn + ": " + hv);
            return new TrackingClient.Page(200, Json.write(round()), "");
        });
        TrackingClient.Result r = c.fetch(cfg(), "SECRET123456");
        assertTrue(r.ok(), r.error());
        assertEquals(4, r.items().size());
        assertEquals(1, r.rejectedOtherRound(), "a line of another round is never mixed in");
        assertEquals("Authorization: Token SECRET123456", seenHeaders.get(0));
        assertEquals("i1", r.items().get(0).id(), "server order");

        // paginated {results, next}
        List<String> urls = new ArrayList<>();
        TrackingClient p = new TrackingClient((url, hn, hv) -> {
            urls.add(url);
            List<Map<String, Object>> all = round();
            if (!url.contains("page=2")) {
                return new TrackingClient.Page(200, Json.write(Map.of("results", all.subList(0, 2),
                        "next", "https://tracking.night-wolf.io/api/tracking/round/4902/path/?page=2")), "");
            }
            return new TrackingClient.Page(200, Json.write(Map.of("results", all.subList(2, 4))), "");
        });
        assertEquals(4, p.fetch(cfg(), "t").items().size());
        assertEquals(2, urls.size());

        // the next page on another host: the token never goes there
        TrackingClient evil = new TrackingClient((url, hn, hv) -> {
            if (url.contains("evil")) {
                fail("token sent to another host");
            }
            return new TrackingClient.Page(200, Json.write(Map.of("results", List.of(), "next", "https://evil.test/steal")), "");
        });
        assertFalse(evil.fetch(cfg(), "t").ok());
        // redirect: not followed
        TrackingClient redirect = new TrackingClient((url, hn, hv) -> new TrackingClient.Page(302, "", "https://login.test"));
        assertTrue(redirect.fetch(cfg(), "t").error().contains("chuyển hướng"));
        TrackingClient bad = new TrackingClient((url, hn, hv) -> new TrackingClient.Page(401, "{}", ""));
        assertTrue(bad.fetch(cfg(), "t").error().contains("Token sai"));
        assertFalse(new TrackingClient((u, a, b) -> null).fetch(TrackingConfig.defaults(), "t").ok(), "no round configured");
        TrackingConfig http = new TrackingConfig("http://tracking.test", "", "", "", "1", "", 0, 60, true, true, true, "");
        assertTrue(new TrackingClient((u, a, b) -> null).fetch(http, "t").error().contains("HTTPS"));
        assertTrue(TrackingClient.summary("4902", r.items(), "haunt60").contains("API của bạn (haunt60): 2"));
    }

    @Test
    void configTokenAndSnapshots(@TempDir Path dir) {
        Prefs g = Prefs.memory();
        Prefs prj = Prefs.memory();
        TrackingConfig c = new TrackingConfig("https://tracking.night-wolf.io/", "", "", "", "49 02", "haunt60", 2, 30, true, true, false, "");
        assertEquals("4902", c.round(), "round: digits only");
        assertEquals("https://tracking.night-wolf.io/api/tracking/round/4902/path/", c.roundUrl());
        c.save(g, prj);
        assertEquals("4902", prj.get(TrackingConfig.PREF_ROUND), "round stored with the Burp project (like Logger++ Index)");
        TrackingConfig back = TrackingConfig.load(g, prj);
        assertEquals(c, back);
        TokenStore ts = new TokenStore(g);
        ts.set("abcdef1234567890", false);
        c.save(g, prj);
        assertFalse(g.get(TrackingConfig.PREF).contains("abcdef1234567890"), "the token is never part of the settings");
        assertFalse(prj.get(TrackingConfig.PREF_ROUND).contains("abcdef"), "nor of the Burp project");
        assertEquals("abcd...7890".replace("...", "…"), TokenStore.mask(ts.get()));
        ts.set("zzzzzzzzzzzz", true);
        assertNull(g.get("tmoc.tracking.token"), "session-only token is not persisted");

        List<ServerItem> items = new ArrayList<>();
        for (Map<String, Object> m : round()) {
            items.add(ServerItem.from(m));
        }
        String json = RoundStore.toJson(items);
        assertFalse(json.contains("zzzz") || json.contains("abcdef"), "no token in a snapshot");
        try {
            RoundStore.save(dir, "4902", json);
            Path latest = RoundStore.list(dir, "4902").get(0);
            List<ServerItem> again = RoundStore.read(latest);
            assertEquals(items.size(), again.size());
            assertEquals(items.get(1).esCount(), again.get(1).esCount());
            List<ServerItem> later = new ArrayList<>(again);
            Map<String, Object> m = line("i9", "4902", "GET", "https://shop.test/api/new", 200, "khangvtm2", "", 1);
            later.add(ServerItem.from(m));
            List<RoundStore.Change> ch = RoundStore.diff(again, later);
            assertEquals(RoundStore.ChangeKind.NEW, ch.get(0).kind());
        } catch (java.io.IOException e) {
            fail(e);
        }
        ServerItem orders = items.get(2);
        assertEquals(List.of("Section \"Orders\"", "button \"Lưu\""), orders.branch());
        assertEquals(List.of("Home", "Users"), items.get(0).branch());
    }

    @Test
    void guardRules() {
        RoundGuard g = new RoundGuard();
        g.config(cfg());
        Service s = new Service("shop.test", 443, true);
        assertFalse(g.skip("GET", s, "/api/search?q=b", false), "nothing known yet: never skip");
        List<ServerItem> items = new ArrayList<>();
        for (Map<String, Object> m : round().subList(0, 4)) {
            items.add(ServerItem.from(m));
        }
        g.server(items);
        assertTrue(g.skip("GET", s, "/api/search?q=b", false), "same path, other value: would add a duplicate line");
        assertFalse(g.skip("GET", s, "/api/search?q=a", false), "exactly the same line: counts");
        assertFalse(g.skip("GET", s, "/api/new?x=1", false), "new path: counts");
        g.seen("GET", s, "/api/new?x=1");
        assertTrue(g.skip("GET", s, "/api/new?x=2", false), "just sent through the browser: the next value is a duplicate");
        assertTrue(g.skip("POST", s, "/api/orders", true), "test sends never count");
        assertFalse(g.skip("POST", s, "/api/orders?a=1", false), "only GET is de-duplicated");
        g.config(new TrackingConfig("https://tracking.night-wolf.io", "", "", "", "4902", "", 0, 60, false, true, true, ""));
        assertFalse(g.skip("POST", s, "/api/orders", true), "guard off");

        // confirmation: a counted send shows up when its count grows
        g.config(cfg());
        g.sent("GET", s, "/api/users/1", true, 1000);
        assertTrue(g.hasPending());
        List<ServerItem> after = new ArrayList<>(items);
        Map<String, Object> m = round().get(0);
        m.put("es_requests_len", 2);
        after.set(0, ServerItem.from(m));
        g.server(after);
        RoundGuard.Check c = g.check(2000, 60_000);
        assertEquals(1, c.arrived().size());
        g.sent("GET", s, "/api/missing", true, 1000);
        assertEquals(1, g.check(1000 + 75_000, 60_000).missing().size(), "not there after the wait: reported");
    }

    @Test
    void engineGuardAndReconcile(@TempDir Path dir) throws Exception {
        V70MultiRoleTeamTest.Server srv = new V70MultiRoleTeamTest.Server();
        Engine e = V70MultiRoleTeamTest.engine(srv, "A");
        try {
            ApiGroup users = e.process(V70MultiRoleTeamTest.msg("GET", "/api/users/1", "AAA"), "Proxy", true, e.activeBranch().id());
            ApiGroup search = e.process(V70MultiRoleTeamTest.msg("GET", "/api/search?q=a", "AAA"), "Proxy", true, e.activeBranch().id());
            ApiGroup local = e.process(V70MultiRoleTeamTest.msg("GET", "/api/only-here", "AAA"), "Proxy", true, e.activeBranch().id());
            assertNotNull(users);
            assertNotNull(search);
            assertNotNull(local);
            List<ServerItem> items = new ArrayList<>();
            for (Map<String, Object> m : round().subList(0, 4)) {
                items.add(ServerItem.from(m));
            }
            Reconcile.Result r = Reconcile.run("4902", items, new Reconcile.Side() {
                public List<ApiGroup> groups() {
                    return e.groups();
                }

                public String key(String method, Service s, String path) {
                    return e.placeKey(method, s, path);
                }
            });
            assertEquals(Reconcile.State.SYNCED, r.of(users.gid()).state());
            assertEquals(Reconcile.How.URL, r.of(users.gid()).links().get(0).how());
            assertEquals(Reconcile.State.MISSING, r.of(local.gid()).state(), "JCrawl has it, the server does not: not counted");
            assertEquals(2, r.serverOnly().size(), "POST /api/orders and other.test are only on the server");

            // guard in the engine: role re-sends carry the skip header, the crawl account's own send does not
            RoundGuard g = new RoundGuard();
            g.config(cfg());
            g.server(items);
            e.setTrackingGuard(new Engine.TrackingGuard() {
                public boolean skipUpload(String m, Service s, String p, boolean test) {
                    return g.skip(m, s, p, test);
                }
            });
            srv.sent.clear();
            e.replay(users, users.results());
            V70MultiRoleTeamTest.waitSends(e);
            assertFalse(srv.sent.isEmpty());
            for (String req : srv.sent) {
                // V_13.9 rule: JCrawl never adds anything to a request (the V_11.7 skip header is gone)
                assertFalse(req.contains(Engine.SKIP_HEADER), "nothing is added to a request:\n" + req);
            }
            srv.sent.clear();
            e.replay(users, List.of(users.origResult()));
            V70MultiRoleTeamTest.waitSends(e);
            assertFalse(srv.sent.get(0).contains(Engine.SKIP_HEADER), "the crawl account's own request counts");
            // capture never keeps the marker
            byte[] marked = HttpBytes.withHeader("GET /api/z HTTP/1.1\r\nHost: shop.test\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1),
                    Engine.SKIP_HEADER, "1");
            assertEquals("GET /api/z HTTP/1.1\r\nX-JCrawl-Skip: 1\r\nHost: shop.test\r\n\r\n", new String(marked, StandardCharsets.ISO_8859_1));
            assertEquals("GET /api/z HTTP/1.1\r\nHost: shop.test\r\n\r\n",
                    new String(HttpBytes.withoutHeader(marked, Engine.SKIP_HEADER), StandardCharsets.ISO_8859_1));

            // the round workbook
            byte[] x = RoundWorkbook.build(cfg(), items, r, List.of(), e);
            Path f = dir.resolve("r.xlsx");
            Files.write(f, x);
            List<String> sheets = Xlsx.sheetNames(f);
            assertEquals("Tổng quan", sheets.get(0));
            assertTrue(sheets.containsAll(List.of(RoundWorkbook.LIST, "Theo người", "Theo nhánh", "Chưa lên server", "Chỉ có trên server",
                    "Lệch", "Vulnerable", "Cần đặt tên", "Lịch sử", "Thay đổi từ lần trước")), sheets.toString());
            assertEquals(5, Xlsx.read(f, sheets.indexOf(RoundWorkbook.LIST)).rows().size(), "header + 4 server lines");
        } finally {
            e.close();
        }
    }
}
