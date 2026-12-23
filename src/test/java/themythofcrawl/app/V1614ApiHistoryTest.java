package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.BurpHistory.Found;
import themythofcrawl.app.BurpHistory.Kind;
import themythofcrawl.app.BurpHistory.Line;
import themythofcrawl.app.BurpHistory.State;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.MarkDraft;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.Blob;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RuleMode;
import themythofcrawl.model.Service;
import themythofcrawl.store.FileStorage;

/** V_16.14: what Burp's history knows of an API, and one of its calls in the place of the one in use. Nothing is ever sent. */
class V1614ApiHistoryTest {
    private static final String HOST = "shop.test";
    private static final Service S = new Service(HOST, 443, true);
    private static final long T = System.currentTimeMillis();

    private static final Role MANAGER = new Role("Quản lý", true, List.of(new HeaderRule("Authorization", "Bearer QL", RuleMode.REPLACE)));

    private final HistorySite site = new HistorySite();
    private Engine e;
    private BurpHistory h;

    @AfterEach
    void close() {
        if (h != null) {
            h.close();
        }
        if (e != null) {
            assertEquals(List.of(), site.sent, "không gửi gì tới site");
            e.close();
        }
    }

    private void open(Storage st) {
        e = V1614LinesTest.engine(site, st);
        h = new BurpHistory(e);
    }

    private void read() {
        h.again();
        h.await();
    }

    private static byte[] ask(String method, String path) {
        return HistorySite.ask(method, HOST, path, Map.of(), "GET".equals(method) ? null : "{\"a\":1}");
    }

    private int past(long at, String method, String path, int status, String body) {
        return site.add(at, HOST, ask(method, path), HistorySite.answer(status, body));
    }

    /** The same call in history and in JCrawl. */
    private ApiGroup browse(long at, String method, String path, int status, String body) {
        past(at, method, path, status, body);
        return e.process(new Engine.Message(S, ask(method, path), HistorySite.answer(status, body), null), "Proxy", true, e.activeBranch().id());
    }

    private static List<String> says(List<Line> l) {
        return l.stream().map(x -> x.call().method() + " " + x.call().path() + " " + x.call().status()).toList();
    }

    private static final String USER = "{\"id\":1,\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";

    @Test
    void everyCallIsInItsGroupAndTheOneInUseIsKnown() {
        open(new MemoryStorage());
        ApiGroup g = browse(T, "GET", "/api/users/101", 200, USER);
        past(T + 60_000, "GET", "/api/users/102", 200, USER.replace("An", "Bình"));
        past(T + 120_000, "GET", "/api/users/103?tab=2", 404, "{}");
        past(T + 180_000, "DELETE", "/api/users/102", 204, "");
        past(T + 240_000, "GET", "/api/staff/102", 200, USER);
        past(T + 300_000, "GET", "/api/users", 200, "[]");
        past(T + 360_000, "GET", "/kho/users/9", 200, USER);
        site.add(T + 1, "khac.test", ask("GET", "/api/users/101"), HistorySite.answer(200, USER));
        assertEquals(State.WAITING, h.state());
        assertEquals(-1, h.times(g));
        read();
        assertEquals(State.READY, h.state());
        assertEquals(8, h.total());
        assertEquals(3, h.times(g));

        Found f = h.of(g);
        assertEquals(3, f.times());
        assertEquals(List.of("GET /api/users/103?tab=2 404", "GET /api/users/102 200", "GET /api/users/101 200"), says(f.same()), "mới nhất trước");
        assertEquals(List.of(false, false, true), f.same().stream().map(Line::now).toList());
        assertEquals(Set.of(2), f.same().get(0).at(), "đoạn thay đổi");
        assertEquals(List.of("DELETE /api/users/102 204"), says(f.method()));
        assertEquals(0, f.method().get(0).gid(), "chưa có trong JCrawl");
        assertEquals(List.of("GET /kho/users/9 200", "GET /api/staff/102 200"), says(f.near()));

        assertEquals(5, h.find("GET users 200", 100).size());
        assertEquals(List.of("GET /api/users/103?tab=2 404"), says(h.find("404", 100)));
        assertEquals(1, h.find("khac.test", 100).size());
        assertEquals(2, h.find("", 2).size());
        assertEquals(0, h.find("không có đâu", 100).size());
        assertEquals(g.gid(), h.find("/api/users/102 get", 100).get(0).gid());
    }

    @Test
    void anotherExchangeTakesThePlaceAndTheWayBackIsTheSame(@TempDir Path dir) {
        open(new FileStorage(dir.resolve("ws"), "ws"));
        ApiGroup g = browse(T, "PUT", "/api/orders/7", 409, "{\"loi\":\"trung\"}");
        past(T + 1, "GET", "/api/orders/7", 200, "{\"id\":7,\"ten\":\"a\",\"gia\":1}");      // what proves that it is a number of an order
        past(T + 2, "GET", "/api/orders/8", 200, "{\"id\":8,\"ten\":\"b\",\"gia\":1}");
        g.putBug(BugMark.create(BugMark.Type.OTHER, BugMark.Severity.LOW, BugMark.Status.SUSPECT, "", "nhìn thấy 409", ""));
        g.addTag("quan-trong");
        int ok = past(T + 60_000, "PUT", "/api/orders/8", 200, "{\"xong\":true}");
        read();
        String bugs = g.bugs().toString(), branch = g.branch();
        int gid = g.gid();
        Line l = h.of(g).same().get(0);
        assertEquals(ok, l.call().id());
        Exchange before = g.exchange();
        assertTrue(h.use(g, null, l));

        assertEquals("/api/orders/8", g.path());
        assertEquals(200, g.origStatus());
        assertEquals(200, g.exchange().status());
        assertEquals("{\"xong\":true}", body(g.exchange()));
        assertEquals(T + 60_000, g.exchange().timeMs());
        assertEquals(gid, g.gid());
        assertEquals(branch, g.branch());
        assertEquals(bugs, g.bugs().toString());
        assertTrue(g.hasTag("quan-trong"));
        assertEquals(1, e.groups().size());
        List<ApiVersion> old = g.versions().stream().filter(v -> !v.call()).toList();
        assertEquals(1, old.size());
        assertEquals("Thay từ Burp history #" + ok, old.get(0).why());
        assertEquals(409, old.get(0).exchange().status());
        read();
        assertEquals(List.of(true, false), h.of(g).same().stream().map(Line::now).toList());
        assertEquals(2, h.times(g));

        assertTrue(e.useVersion(g, old.get(0).id()));
        assertEquals("/api/orders/7", g.path());
        assertEquals(409, g.origStatus());
        assertEquals(new String(Blob.bytesOf(before.request())), new String(Blob.bytesOf(g.exchange().request())));
        assertEquals(new String(Blob.bytesOf(before.response())), new String(Blob.bytesOf(g.exchange().response())));

        // after the workspace was closed and opened: the same one in use, the same old ones
        assertTrue(h.of(g).same().stream().anyMatch(Line::now), "chưa đọc lại vẫn thấy bản đang dùng");
        read();
        assertTrue(h.use(g, null, h.of(g).same().get(0)));
        assertTrue(e.flush());
        e.open(new FileStorage(dir.resolve("ws"), "ws"));
        e.sameApi().awaitRead();
        ApiGroup again = e.groups().get(0);
        assertEquals(200, again.exchange().status());
        assertEquals("/api/orders/8", again.path());
        assertEquals("{\"xong\":true}", body(again.exchange()));
        read();
        assertTrue(h.of(again).same().get(0).now());
        assertEquals(1, e.groups().size());
    }

    private static String body(Exchange x) {
        String s = new String(Blob.bytesOf(x.response()), java.nio.charset.StandardCharsets.UTF_8);
        return s.substring(s.indexOf("\r\n\r\n") + 4);
    }

    private static final String MINE = USER.replace("1,", "6,").replace("An", "Quân");

    @Test
    void forOneAccountTheOthersStay() {
        open(new MemoryStorage());
        e.roles().setAll(List.of(MANAGER));
        ApiGroup g = browse(T, "GET", "/api/reports/5", 200, USER.replace("1,", "5,"));
        byte[] mine = HistorySite.ask("GET", HOST, "/api/reports/6", Map.of("Authorization", "Bearer QL"), null);
        site.add(T + 5_000, HOST, mine, HistorySite.answer(200, MINE));
        read();
        RoleResult r = g.results().stream().filter(x -> x.roleKey().equals("Quản lý")).findFirst().orElseThrow(() -> new AssertionError(g.results().stream().map(x -> x.roleName() + "/" + x.roleKey()).toList()));
        Line l = h.of(g).same().get(0);
        assertEquals("Quản lý", l.call().who());
        String kept = new String(Blob.bytesOf(g.exchange().response()));
        assertTrue(h.use(g, r, l));
        assertEquals(200, r.status());
        assertEquals(MINE, bodyOf(r));
        assertEquals(kept, new String(Blob.bytesOf(g.exchange().response())), "bản gốc không đổi");
        assertEquals("/api/reports/5", g.path());
        assertEquals(1, e.groups().size());
    }

    private static String bodyOf(RoleResult r) {
        String s = new String(Blob.bytesOf(r.responseBlob()), java.nio.charset.StandardCharsets.UTF_8);
        return s.substring(s.indexOf("\r\n\r\n") + 4);
    }

    @Test
    void anotherApiTakesTheLineOverAndComesBack() {
        open(new MemoryStorage());
        ApiGroup g = browse(T, "GET", "/api/items/list", 500, "{}");
        ApiGroup other = browse(T + 10, "GET", "/api/items/summary", 200, "{\"tong\":3,\"so\":1,\"ten\":\"x\"}");
        past(T + 20, "GET", "/api/items/search", 200, "{\"thay\":1,\"b\":2,\"c\":3}");
        read();
        List<Line> near = h.of(g).near();
        assertEquals(Set.of("/api/items/summary", "/api/items/search"), Set.copyOf(near.stream().map(l -> l.call().path()).toList()));
        Line known = near.stream().filter(l -> l.gid() == other.gid()).findFirst().orElseThrow();
        assertEquals("/api/items/summary", known.call().path());
        Line l = near.stream().filter(x -> x.gid() == 0).findFirst().orElseThrow();
        assertTrue(h.use(g, null, l));
        assertEquals("/api/items/search", g.path());
        read();
        assertEquals(1, h.times(g));
        assertEquals(2, e.groups().size());
        assertEquals(1, g.calls().size(), "địa chỉ của API cũ không còn ở dòng này");
        // the old API called again is a line of its own, not a copy of this one
        ApiGroup list = e.process(new Engine.Message(S, ask("GET", "/api/items/list"), HistorySite.answer(200, "[]"), null), "Proxy", true, e.activeBranch().id());
        assertEquals("/api/items/list", list.path());
        assertFalse(list == g);
        assertEquals(1, list.dupTotal());
        ApiVersion old = g.versions().stream().filter(v -> !v.call()).findFirst().orElseThrow();
        assertEquals("/api/items/list", old.exchange().path());
    }

    @Test
    void aCallThatWasNeverCapturedBecomesALineWithoutBeingSent() {
        open(new MemoryStorage());
        themythofcrawl.core.Config c = e.config().copy();
        c.autoSend = true;
        c.confirmNewApis = false;
        e.applyConfig(c);
        e.roles().setAll(List.of(MANAGER));
        ApiGroup g = e.process(new Engine.Message(S, ask("GET", "/api/users/1/files/list"), HistorySite.answer(200, "[]"), null), BurpHistory.SOURCE, false, e.activeBranch().id());
        past(T, "DELETE", "/api/users/1/files/list", 200, "{\"xoa\":1}");
        site.add(T + 1, S, ask("POST", "/api/users/1/files/list"), null, false, false);
        read();
        List<Line> m = h.of(g).method();
        assertEquals(2, m.size());
        for (Line l : m) {
            ApiGroup n = h.add(l, g.branchId());
            assertNotNull(n);
            assertEquals(l.call().method(), n.method());
            assertEquals(g.branch(), n.branch());
            assertEquals(BurpHistory.SOURCE, n.source());
        }
        assertEquals(3, e.groups().size());
        read();
        assertTrue(h.of(g).method().stream().allMatch(l -> l.gid() != 0), "giờ đã có trong JCrawl");
        assertEquals(0, e.queue().queued() + e.queue().inFlight());
    }

    @Test
    void heldRelayedAndUnansweredRows() {
        open(new MemoryStorage());
        ApiGroup g = browse(T, "POST", "/api/pay", 200, "{\"ok\":1}");
        int held = site.add(T + 1_000, S, ask("POST", "/api/pay"), HistorySite.answer(200, "{\"giu\":1}"), true, false);
        String relayed = new String(HistorySite.answer(200, "{\"that\":1}")).replace("\r\n\r\n", "\r\nX-JCrawl-Sent: 1\r\n\r\n");
        int own = site.add(T + 2_000, S, ask("POST", "/api/pay"), relayed.getBytes(), false, true);
        int none = site.add(T + 3_000, S, ask("POST", "/api/pay"), null, false, false);
        read();
        Map<Integer, Line> l = new HashMap<>();
        h.of(g).same().forEach(x -> l.put(x.call().id(), x));
        assertEquals(4, l.size());
        assertTrue(l.get(held).call().held());
        assertEquals(0, l.get(held).call().status(), "trả lời của JCrawl không phải của site");
        assertFalse(h.use(g, null, l.get(held)));
        assertFalse(h.use(g, null, l.get(none)));
        assertNotNull(h.request(l.get(none)));
        assertTrue(l.get(own).call().relayed());
        assertTrue(h.use(g, null, l.get(own)));
        assertFalse(new String(Blob.bytesOf(g.exchange().response())).contains("X-JCrawl"), "dấu của JCrawl không nằm trong bản lưu");
        assertEquals("{\"that\":1}", body(g.exchange()));

        // the site answers late: the row is read again, the others are not
        site.items.put(none, new HistorySite.Item(none, T + 3_000, S, ask("POST", "/api/pay"), HistorySite.answer(201, "{\"muon\":1}"), false, false));
        site.read.set(0);
        h.close();
        BurpHistory fresh = h = new BurpHistory(e);
        fresh.poke();
        fresh.await();
        assertEquals(201, fresh.of(g).same().get(0).call().status());
    }

    @Test
    void onlyNewRowsAreReadAndDeletedOnesAreForgotten() throws Exception {
        open(new MemoryStorage());
        ApiGroup g = browse(T, "GET", "/api/users/1", 200, USER);
        for (int i = 2; i <= 300; i++) {
            past(T + i, "GET", "/api/users/" + i, 200, USER);
        }
        AtomicInteger told = new AtomicInteger();
        h.onChange(told::incrementAndGet);
        read();
        assertEquals(300, site.read.get());
        assertEquals(300, h.times(g));
        assertEquals(1, told.get());
        site.read.set(0);
        h.poke();
        h.await();
        assertEquals(0, site.read.get(), "vừa đọc xong thì không đọc lại");
        java.lang.reflect.Field next = BurpHistory.class.getDeclaredField("nextAt");
        next.setAccessible(true);
        next.set(h, 0L);
        h.poke();
        h.await();
        assertEquals(0, site.read.get());
        assertEquals(1, told.get(), "không có gì mới thì không vẽ lại");
        past(T + 999, "GET", "/api/users/999", 200, USER);
        site.items.remove(5);
        next.set(h, 0L);
        h.poke();
        h.await();
        assertEquals(1, site.read.get());
        assertEquals(300, h.times(g));
        assertEquals(2, told.get());
        site.items.clear();
        next.set(h, 0L);
        h.poke();
        h.await();
        assertEquals(State.READY, h.state());
        assertEquals(-1, h.times(g), "history trống: không biết, không phải 0 lần");
        List<Line> l = h.of(g).same();
        assertEquals(1, l.size());
        assertTrue(l.get(0).now(), "bản đang dùng vẫn hiện");
        assertEquals(-1, l.get(0).call().id());
    }

    @Test
    void noHistoryABrokenOneAndOneThatComesBack() {
        open(new MemoryStorage());
        ApiGroup g = browse(T, "GET", "/api/a/b/c", 200, USER);
        site.none = true;
        read();
        assertEquals(State.NONE, h.state());
        assertEquals(-1, h.times(g));
        site.none = false;
        site.broken = new IllegalStateException("Burp đang đóng project");
        read();
        assertEquals(State.FAILED, h.state());
        assertTrue(h.error().contains("đóng project"));
        site.broken = null;
        read();
        assertEquals(State.READY, h.state());
        assertEquals(1, h.times(g));
        Line gone = h.of(g).same().get(0);
        site.items.clear();
        assertNull(h.whole(gone));
        assertFalse(h.use(g, null, gone));
        assertNull(h.add(gone, g.branchId()));
        assertEquals(1, g.versions().size() + 1);
    }

    @Test
    void theHighlightMovesCallsAndTheCountFollows() {
        open(new MemoryStorage());
        ApiGroup a = browse(T, "GET", "/api/kho-a/ton", 200, "{\"ton\":1,\"kho\":\"a\",\"ngay\":2}");
        past(T + 1, "GET", "/api/kho-b/ton", 200, "{\"loi\":1}");
        past(T + 2, "GET", "/api/kho-c/ton", 200, "{\"loi\":1}");
        read();
        assertEquals(1, h.times(a));
        List<Line> near = h.of(a).near();
        assertEquals(2, near.size());
        Marking m = new Marking(e);
        Marking.Where w = Marking.Where.of(a);
        List<ApiMatch.Call> also = h.calls(near);
        MarkDraft d = m.draft(w, also);
        MarkDraft.Choice c = new MarkDraft.Choice(new java.util.TreeMap<>(Map.of(1, MarkDraft.Part.whole("kho"))), Set.of(), Map.of(), false, false, false);
        MarkDraft.Look look = d.look(c);
        assertEquals(Set.of("/api/kho-a/ton", "/api/kho-b/ton", "/api/kho-c/ton"),
                Set.copyOf(look.rows().stream().map(r -> r.path()).toList()), "các lần gọi chưa bắt cũng có trong bảng");
        Map<String, Boolean> t = new HashMap<>();
        look.rows().forEach(r -> t.put(r.key(), true));
        m.save(w, new MarkDraft.Choice(c.marks(), c.off(), t, false, false, false), also);
        h.poke();
        read();
        assertEquals(3, h.times(a));
        assertEquals(0, h.of(a).near().size());
        assertEquals(Set.of(1), h.of(a).same().get(0).at());
    }

    /**
     * Every generated site, a quarter of its addresses never captured: a line has the calls of its own addresses, and those that would be
     * in it had everything been captured, as long as they fit no other line. Told by a second workspace that did capture everything.
     */
    @Test
    void whoeverWasNotCapturedIsWhereItWouldBe() {
        int joined = 0, open = 0, wrong = 0, rows = 0;
        for (int seed = 1; seed <= 12; seed++) {
            HistorySite s = new HistorySite();
            Engine en = V1614LinesTest.engine(s, new MemoryStorage()), full = V1614LinesTest.engine(new HistorySite(), new MemoryStorage());
            BurpHistory hi = new BurpHistory(en);
            try {
                List<SiteTraffic.Sent> all = SiteTraffic.of(seed);
                Random r = new Random(seed);
                Set<String> captured = new java.util.HashSet<>(), skipped = new java.util.HashSet<>();
                for (int i = 0; i < all.size(); i++) {
                    SiteTraffic.Sent c = all.get(i);
                    s.add(T + i, c);
                    V1614LinesTest.capture(full, c);
                    if (!captured.contains(c.exact()) && (skipped.contains(c.exact()) || r.nextInt(4) == 0)) {
                        skipped.add(c.exact());
                    } else {
                        captured.add(c.exact());
                        V1614LinesTest.capture(en, c);
                    }
                }
                en.sameApi().settleNow();
                full.sameApi().settleNow();
                hi.again();
                hi.await();
                assertEquals(all.size(), hi.total());
                rows += all.size();
                Map<String, Set<String>> lines = new HashMap<>();
                Map<String, String> truth = new HashMap<>();
                all.stream().filter(c -> captured.contains(c.exact())).forEach(c -> {
                    lines.computeIfAbsent(key(full, c), k -> new java.util.HashSet<>()).add(key(en, c));
                    truth.putIfAbsent(key(en, c), c.truth());
                });
                Map<String, Integer> want = new HashMap<>();
                for (SiteTraffic.Sent c : all) {
                    Set<String> in = captured.contains(c.exact()) ? Set.of(key(en, c)) : lines.getOrDefault(key(full, c), Set.of());
                    if (in.size() == 1) {
                        String k = in.iterator().next();
                        want.merge(k, 1, Integer::sum);
                        if (!captured.contains(c.exact())) {
                            joined++;
                            wrong += c.truth().equals(truth.get(k)) ? 0 : 1;
                        }
                    } else {
                        open++;
                    }
                }
                for (ApiGroup g : en.groups()) {
                    int at = seed;
                    assertEquals(want.getOrDefault(g.bookKey(), 0), hi.times(g), () -> at + ": " + g.method() + " " + g.path());
                    Found f = hi.of(g);
                    assertEquals(hi.times(g), f.times(), () -> g.method() + " " + g.path());
                    assertTrue(hi.times(g) >= g.calls().stream().mapToInt(c -> c.times()).sum(), "mọi lần đã bắt đều có trong history");
                    Set<Integer> ids = new java.util.HashSet<>();
                    for (List<Line> part : List.of(f.same(), f.method(), f.near())) {
                        part.stream().filter(l -> l.call().id() >= 0).forEach(l -> assertTrue(ids.add(l.call().id()), "một dòng không ở hai nhóm"));
                    }
                }
                assertEquals(List.of(), s.sent);
            } finally {
                hi.close();
                en.close();
                full.close();
            }
        }
        System.out.println(rows + " lần gọi, " + joined + " lần chưa bắt vào đúng một dòng, " + open + " lần không có dòng nào chắc, " + wrong + " lần sai API");
        assertEquals(0, wrong);
        assertTrue(joined > 200);
    }

    private static String key(Engine e, SiteTraffic.Sent c) {
        return e.sameApi().key(c.method(), new Service(c.host(), 443, true), c.path(), c.op());
    }

    /** What the user picks from history was never captured: the line takes its address and the proof along, also after a restart. */
    @Test
    void aPickedCallBringsItsProofAlong(@TempDir Path dir) {
        open(new FileStorage(dir.resolve("ws"), "ws"));
        ApiGroup g = browse(T, "GET", "/api/users/101", 200, USER.replace("1,", "101,"));
        for (int i = 102; i < 120; i++) {
            past(T + i, "GET", "/api/users/" + i, 200, USER.replace("1,", i + ","));
        }
        read();
        assertEquals(19, h.times(g));
        assertEquals(1, g.calls().size());
        Line l = h.of(g).same().stream().filter(x -> x.call().path().endsWith("/110")).findFirst().orElseThrow();
        assertEquals(Set.of(2), l.at());
        assertTrue(h.use(g, null, l));
        assertEquals("/api/users/110", g.path());
        assertEquals("/api/users/{id}", themythofcrawl.core.ApiIndex.common(e.sameApi().template(g)));
        assertTrue(g.callOf(SameApi.exact(g)) != null);
        assertEquals("/api/users/{id}", themythofcrawl.core.ApiIndex.common(g.shownPath()));
        assertTrue(g.calledAs("users/101"));
        assertTrue(e.flush());
        e.open(new FileStorage(dir.resolve("ws"), "ws"));
        e.sameApi().awaitRead();
        e.sameApi().settleNow();
        assertEquals(1, e.groups().size());
        ApiGroup again = e.groups().get(0);
        assertEquals("/api/users/{id}", themythofcrawl.core.ApiIndex.common(e.sameApi().template(again)));
        // the first address called once more stays in this line
        e.process(new Engine.Message(S, ask("GET", "/api/users/101"), HistorySite.answer(200, USER), null), "Proxy", true, e.activeBranch().id());
        assertEquals(List.of(again.bookKey()), e.groups().stream().map(ApiGroup::bookKey).distinct().toList(), "vẫn một API");
    }

    /** While new calls come in, lines are put together and exchanges are replaced: no error, and the numbers are right at the end. */
    @Test
    void readingWhileCapturing() throws Exception {
        open(new MemoryStorage());
        List<Throwable> bad = java.util.Collections.synchronizedList(new ArrayList<>());
        ApiGroup first = browse(T, "GET", "/api/users/0", 200, USER);
        Thread cap = new Thread(() -> {
            try {
                for (int i = 1; i < 400; i++) {
                    browse(T + i, i % 3 == 0 ? "DELETE" : "GET", "/api/users/" + i, 200, USER);
                }
            } catch (Throwable x) {
                bad.add(x);
            }
        });
        cap.start();
        int used = 0;
        while (cap.isAlive()) {
            read();
            List<Line> l = h.of(first).same();
            Line pick = l.get(l.size() / 2);
            if (!pick.now() && h.use(first, null, pick)) {
                used++;
            }
        }
        cap.join();
        assertEquals(List.of(), bad);
        assertTrue(used > 0);
        read();
        assertEquals(400, h.total());
        assertEquals(400 - 133, h.times(first));
        assertEquals(1, h.of(first).same().stream().filter(Line::now).count());
    }

    /** 60.000 rows: the first look takes seconds at most, the next ones next to nothing, one API is answered at once. */
    @Test
    void aBigHistory() throws Exception {
        open(new MemoryStorage());
        Random r = new Random(7);
        String[] what = {"users", "orders", "files", "items", "reports", "teams", "roles", "logs"};
        byte[] answer = HistorySite.answer(200, USER);
        ApiGroup g = browse(T, "GET", "/api/v1/users/5/files/6", 200, USER);
        for (int i = 0; i < 60_000; i++) {
            String p = "/api/v" + (1 + r.nextInt(3)) + "/" + what[r.nextInt(8)] + "/" + r.nextInt(5000) + (r.nextBoolean() ? "/" + what[r.nextInt(8)] + "/" + r.nextInt(5000) : "");
            site.add(T + i, HOST, ask(r.nextInt(5) == 0 ? "DELETE" : "GET", p), answer);
        }
        long c0 = cpu();
        read();
        long first = cpu() - c0;
        assertEquals(60_001, h.total());
        java.lang.reflect.Field next = BurpHistory.class.getDeclaredField("nextAt");
        next.setAccessible(true);
        next.set(h, 0L);
        c0 = cpu();
        h.poke();
        h.await();
        long again = cpu() - c0;
        c0 = cpu();
        Found f = h.of(g);
        long one = cpu() - c0;
        c0 = cpu();
        assertEquals(500, h.find("delete reports 200", 500).size());
        assertEquals(0, h.find("không có đâu", 500).size());
        long find = cpu() - c0;
        assertEquals(h.times(g), f.times());
        assertTrue(f.times() > 50);
        System.out.println("60.000 dòng: đọc lần đầu " + first + " ms, lần sau " + again + " ms, một API " + one + " ms, tìm hai lần " + find + " ms");
        assertTrue(first < 60_000, "lần đầu " + first);
        assertTrue(again < 1_500, "lần sau " + again);
        assertTrue(one < 2_000, "một API " + one);
        assertTrue(find < 3_000, "tìm " + find);
    }

    /** CPU time of the whole program: other programs on a busy machine do not count. */
    private static long cpu() {
        return ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime() / 1_000_000;
    }

    /** The history belongs to Burp's project, the APIs to the workspace: after opening another one the counts are those of that one. */
    @Test
    void anotherWorkspaceIsCountedAfresh(@TempDir Path one, @TempDir Path two) {
        open(new FileStorage(one, "Một"));
        browse(T, "GET", "/api/users/101", 200, USER);
        past(T + 1, "GET", "/api/users/102", 200, USER);
        past(T + 2, "GET", "/api/users/103", 200, USER);
        past(T + 3, "GET", "/api/orders/7", 200, "{\"id\":7,\"tong\":5,\"ngay\":\"x\"}");
        read();
        assertEquals(3, h.times(e.groups().get(0)));

        e.open(new FileStorage(two, "Hai"));
        assertEquals(List.of(), e.groups());
        h.soon();
        h.await();
        assertEquals(4, h.total());
        ApiGroup o = e.process(new Engine.Message(S, ask("GET", "/api/orders/7"), HistorySite.answer(200, "{\"id\":7,\"tong\":5,\"ngay\":\"x\"}"), null),
                "Proxy", true, e.activeBranch().id());
        h.soon();
        h.await();
        assertEquals(1, h.times(o));
        assertEquals(List.of("GET /api/orders/7 200"), says(h.of(o).same()));
        assertTrue(h.of(o).near().stream().allMatch(l -> l.gid() == 0), "không trỏ tới API của workspace cũ");

        e.open(new FileStorage(one, "Một"));
        h.soon();
        h.await();
        ApiGroup u = e.groups().get(0);
        assertEquals("/api/users/101", u.path());
        assertEquals(3, h.times(u));
        assertEquals(3, h.of(u).same().size());
    }

    @Test
    void closingInTheMiddleStopsTheReading() throws Exception {
        open(new MemoryStorage());
        for (int i = 0; i < 5_000; i++) {
            past(T + i, "GET", "/api/users/" + i, 200, USER);
        }
        site.whileReading = () -> {
            try {
                Thread.sleep(1);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        };
        h.poke();
        Thread.sleep(150);
        h.close();
        int n = site.read.get();
        assertTrue(n < 5_000);
        Thread.sleep(80);
        assertEquals(n, site.read.get());
        assertTrue(Thread.getAllStackTraces().keySet().stream().noneMatch(t -> t.isAlive() && t.getName().startsWith("JCrawl-history")));
        h.poke();
        h.again();
    }
}
