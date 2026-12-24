package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.Service;
import themythofcrawl.project.ProjectData.ApiFact;
import themythofcrawl.project.ProjectData.LocalAccount;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17: one account called the same path on two hosts: two lines, none of them hidden behind the other. */
public class V1617TwoHostsTest {
    private static final String KEY = "GET /api/cart";

    public static ApiFact fact(int gid, String key, String host, Integer http, Integer row, QaItem... qa) {
        String[] k = key.split(" ", 2);
        return new ApiFact(gid, k[0], k[1], host, "Giỏ hàng", http, row, key, List.of(qa), 1_000L + gid);
    }

    public static LocalAccount account(String letter, TargetList list, ApiFact... apis) {
        return new LocalAccount(letter, "tai khoan " + letter, Path.of("/khong/co/" + letter), null, List.of(apis), list);
    }

    private static ProjectData build(ProjectConfig cfg, List<SyncRecord> said, LocalAccount... l) {
        Map<String, SyncRecord> m = new LinkedHashMap<>();
        said.forEach(r -> m.put(r.id(), r));
        return ProjectData.build(cfg, List.of(l), m, "An");
    }

    private static SyncRecord mark(String row, String letter, AccStatus st, String note) {
        return SyncRecord.of("mark:" + row + ":" + letter, "An", letter, Map.of("row", row, "status", st.name(), "note", note, "via", "JCrawl"), "An");
    }

    private static SyncRecord gone(SyncRecord r) {
        return new SyncRecord(r.id(), r.type(), r.owner(), r.account(), Map.of("row", r.str("row")), r.at() + 1, r.by(), true, 0);
    }

    private static SyncRecord cell(String row, String letter, String member, String host, int http) {
        return SyncRecord.of("cell:" + row + ":" + letter + ":" + member, member, letter,
                Map.of("row", row, "method", "GET", "path", "/api/cart", "host", host, "http", (long) http, "gid", 9L), member);
    }

    private static List<String> ids(ProjectData d) {
        return d.rows().stream().map(r -> r.id).sorted().toList();
    }

    private static LocalAccount two() {
        return account("A", null, fact(1, KEY, "shop.test", 200, null), fact(2, KEY, "admin.shop.test", 403, null));
    }

    @Test
    void oneAccountOnTwoHostsHasTwoLinesEachWithItsOwnResult() {
        ProjectData d = build(new ProjectConfig(), List.of(), two());
        assertEquals(List.of("K:GET /api/cart @admin.shop.test", "K:GET /api/cart @shop.test"), ids(d));
        Row shop = d.row("K:GET /api/cart @shop.test"), admin = d.row("K:GET /api/cart @admin.shop.test");
        assertEquals(AccStatus.DONE, shop.cell("A").status);
        assertEquals(AccStatus.DENIED, admin.cell("A").status);
        assertFalse(shop.cell("A").conflict);
        assertEquals("shop.test", shop.host);
        assertEquals("admin.shop.test", admin.host);
        assertEquals(List.of(admin), d.otherHosts(shop));
        assertEquals(shop.stt, admin.stt, "one path, one number");
        assertEquals(shop.id, d.rowId(KEY, "SHOP.test"));
        assertEquals("K:" + KEY, d.rowId(KEY, "khac.test"), "a host nobody called has no line");
        // each host pushes its own cell
        assertEquals(List.of(admin.id, shop.id), d.localCells().stream().map(ProjectData.LocalCell::rowId).sorted().toList());
        assertEquals(List.of("admin.shop.test", "shop.test"), d.localCells().stream().map(ProjectData.LocalCell::host).sorted().toList());
    }

    @Test
    void twoAccountsWithOneHostEachStayOneLineToCompare() {
        ProjectData d = build(new ProjectConfig(), List.of(), account("A", null, fact(1, KEY, "shop.test", 403, null)),
                account("B", null, fact(1, KEY, "m.shop.test", 200, null)));
        assertEquals(List.of("K:" + KEY), ids(d));
        Row r = d.rows().get(0);
        assertEquals(new TreeSet<>(List.of("shop.test", "m.shop.test")), r.hosts);
        assertFalse(r.bac.isEmpty(), "B reaches what A is blocked from: seen only when they are one line");
        // now A calls the other host too: both accounts are split, nothing is lost
        d = build(new ProjectConfig(), List.of(), account("A", null, fact(1, KEY, "shop.test", 403, null), fact(2, KEY, "m.shop.test", 404, null)),
                account("B", null, fact(1, KEY, "m.shop.test", 200, null)));
        assertEquals(2, d.rows().size());
        assertEquals(AccStatus.DONE, d.row("K:" + KEY + " @m.shop.test").cell("B").status);
        assertEquals(AccStatus.ERROR, d.row("K:" + KEY + " @m.shop.test").cell("A").status);
        assertEquals(AccStatus.MISSING, d.row("K:" + KEY + " @shop.test").cell("B").status);
    }

    @Test
    void theSamePortWrittenOrNotIsOneHostAndAnotherPortIsAnother() {
        Service a = new Service("shop.test", 443, true), b = new Service("shop.test", 8443, true);
        assertEquals("shop.test", a.hostLabel());
        assertEquals("shop.test:8443", b.hostLabel());
        ProjectData d = build(new ProjectConfig(), List.of(), account("A", null, fact(1, KEY, "shop.test", 200, null), fact(2, KEY, "Shop.Test", 500, null),
                fact(3, KEY, "shop.test:8443", 404, null)));
        assertEquals(List.of("K:" + KEY + " @shop.test", "K:" + KEY + " @shop.test:8443"), ids(d));
        assertEquals(2, d.row("K:" + KEY + " @shop.test").cell("A").apis);
    }

    @Test
    void aCallWithoutAHostGoesToTheOneFoundFirst() {
        ProjectData d = build(new ProjectConfig(), List.of(), account("A", null, fact(1, KEY, "", 200, null), fact(2, KEY, "b.test", 200, null),
                fact(3, KEY, "a.test", 200, null)));
        assertEquals(2, d.rows().size());
        assertEquals(2, d.row("K:" + KEY + " @b.test").cell("A").apis);
        d = build(new ProjectConfig(), List.of(), account("A", null, fact(1, KEY, "", 200, null), fact(2, KEY, "b.test", 200, null)));
        assertEquals(List.of("K:" + KEY), ids(d));
    }

    @Test
    void aRowOfTheExcelListIsNotSplit() {
        TargetList list = TargetList.fromRows(List.of(List.of("STT", "Method", "Path"), List.of(7, "GET", "/api/cart")), "c.xlsx", "S");
        ProjectData d = build(new ProjectConfig(), List.of(), account("A", list, fact(1, KEY, "shop.test", 200, 2), fact(2, KEY, "admin.test", 200, 2)));
        assertEquals(List.of("R2"), ids(d));
        assertEquals(2, d.rows().get(0).cell("A").apis);
        assertEquals(2, d.rows().get(0).hosts.size());
    }

    @Test
    void whatWasSaidBeforeTheSplitIsForAllItsLinesUntilOneIsSaidOtherwise() {
        String all = "K:" + KEY, shop = all + " @shop.test", admin = all + " @admin.shop.test";
        SyncRecord m = mark(all, "A", AccStatus.OOS, "bỏ qua"), n = SyncRecord.of("note:" + all, "An", "", Map.of("row", all, "note", "chung"), "An");
        ProjectData d = build(new ProjectConfig(), List.of(m, n), two());
        for (String id : List.of(shop, admin)) {
            assertEquals(AccStatus.OOS, d.row(id).cell("A").status);
            assertTrue(d.row(id).cell("A").manual);
            assertEquals("bỏ qua", d.row(id).cell("A").note);
            assertEquals("chung", d.row(id).note);
        }
        assertEquals(AccStatus.DONE, d.row(shop).cell("A").found.status());
        assertEquals(AccStatus.DENIED, d.row(admin).cell("A").found.status());
        // one of them is set otherwise; the order of the records does not matter
        SyncRecord one = mark(admin, "A", AccStatus.DOING, "riêng"), own = SyncRecord.of("note:" + admin, "An", "", Map.of("row", admin, "note", "của admin"), "An");
        for (List<SyncRecord> said : List.of(List.of(m, n, one, own), List.of(own, one, n, m))) {
            d = build(new ProjectConfig(), said, two());
            assertEquals(AccStatus.OOS, d.row(shop).cell("A").status);
            assertEquals("chung", d.row(shop).note);
            assertEquals(AccStatus.DOING, d.row(admin).cell("A").status);
            assertEquals("riêng", d.row(admin).cell("A").note);
            assertEquals("của admin", d.row(admin).note);
            assertEquals(AccStatus.DENIED, d.row(admin).cell("A").found.status());
        }
        // "back to what the calls say" for one line takes the general one away there, and only there
        d = build(new ProjectConfig(), List.of(gone(one), gone(own), m, n), two());
        assertEquals(AccStatus.OOS, d.row(shop).cell("A").status);
        assertEquals(AccStatus.DENIED, d.row(admin).cell("A").status);
        assertFalse(d.row(admin).cell("A").manual);
        assertEquals("", d.row(admin).cell("A").note);
        assertEquals("", d.row(admin).note);
        // the general one was taken away: nothing left
        d = build(new ProjectConfig(), List.of(gone(m), gone(n)), two());
        assertEquals(AccStatus.DONE, d.row(shop).cell("A").status);
        assertEquals("", d.row(shop).note);
    }

    @Test
    void whenItIsOneLineAgainOnlyWhatWasSaidAboutItsHostCounts() {
        String all = "K:" + KEY;
        List<SyncRecord> said = List.of(mark(all + " @shop.test", "A", AccStatus.OOS, "x"), mark(all + " @admin.shop.test", "A", AccStatus.DOING, "y"));
        ProjectData d = build(new ProjectConfig(), said, account("A", null, fact(1, KEY, "shop.test", 200, null)));
        assertEquals(List.of(all), ids(d));
        assertEquals(AccStatus.OOS, d.row(all).cell("A").status);
        assertEquals("x", d.row(all).cell("A").note);
        d = build(new ProjectConfig(), said, account("A", null, fact(1, KEY, "moi.test", 200, null)));
        assertEquals(AccStatus.DONE, d.row(all).cell("A").status);
    }

    @Test
    void leavingOutAndTakingInAreForTheLineOrForAll() {
        String all = "K:" + KEY, shop = all + " @shop.test", admin = all + " @admin.shop.test";
        ProjectConfig c = new ProjectConfig();
        c.excluded.add(all);
        ProjectData d = build(c, List.of(), two());
        assertTrue(d.row(shop).excluded && d.row(admin).excluded);
        c = new ProjectConfig();
        c.excluded.add(admin);
        d = build(c, List.of(), two());
        assertFalse(d.row(shop).excluded);
        assertTrue(d.row(admin).excluded);
        // one taken in with a list
        c = new ProjectConfig();
        c.baseline = ProjectConfig.BaselineMode.STANDARD;
        c.added.add(new ProjectConfig.Added(admin, "GET", "/api/cart", "Giỏ", "admin.shop.test"));
        d = build(c, List.of(), two());
        assertEquals(ProjectData.Source.ADDED, d.row(admin).source);
        assertNotEquals(ProjectData.Source.ADDED, d.row(shop).source);
        assertEquals(2, d.rows().size());
        c.added.clear();
        c.added.add(new ProjectConfig.Added(all, "GET", "/api/cart", "Giỏ", ""));
        d = build(c, List.of(), two());
        assertEquals(2, d.rows().stream().filter(r -> r.source == ProjectData.Source.ADDED).count());
    }

    @Test
    void aQuestionStaysWithTheApiItWasAskedAbout() {
        QaItem q = QaItem.create(QaItem.Kind.QA, "Trang quản trị có cần chặn không?", List.of(), "An", "PIC");
        ProjectData d = build(new ProjectConfig(), List.of(), account("A", null, fact(1, KEY, "shop.test", 200, null), fact(2, KEY, "admin.shop.test", 403, null, q)));
        assertEquals(0, d.row("K:" + KEY + " @shop.test").qa.size());
        assertEquals(1, d.row("K:" + KEY + " @admin.shop.test").qa.size());
        assertEquals(1, d.allQa().size());
        assertTrue(d.row("K:" + KEY + " @admin.shop.test").cell("A").qaOpen);
        assertFalse(d.row("K:" + KEY + " @shop.test").cell("A").qaOpen);
        // of somebody else, whose version still knows one line only: shown once
        SyncRecord far = SyncRecord.of("qa:" + q.id(), "Bình", "B", Map.of("row", "K:" + KEY, "gid", 5L, "item", q.toMap()), "Bình");
        d = build(new ProjectConfig(), List.of(far), two());
        assertEquals(1, d.allQa().size());
    }

    @Test
    void whatOthersSentIsPutUnderTheRightHostOldAndNewVersions() {
        String all = "K:" + KEY;
        // Bình has the new version and two hosts, An has one
        ProjectData d = build(new ProjectConfig(), List.of(cell(all + " @shop.test", "B", "Bình", "shop.test", 403), cell(all + " @admin.shop.test", "B", "Bình", "admin.shop.test", 200)),
                account("A", null, fact(1, KEY, "shop.test", 200, null)));
        assertEquals(2, d.rows().size());
        assertEquals(AccStatus.DENIED, d.row(all + " @shop.test").cell("B").status);
        assertEquals(AccStatus.DONE, d.row(all + " @shop.test").cell("A").status);
        assertEquals(AccStatus.DONE, d.row(all + " @admin.shop.test").cell("B").status);
        assertEquals(AccStatus.MISSING, d.row(all + " @admin.shop.test").cell("A").status);
        // Bình has the old version: one cell, its host is known
        d = build(new ProjectConfig(), List.of(cell(all, "B", "Bình", "admin.shop.test", 500)), two());
        assertEquals(AccStatus.ERROR, d.row(all + " @admin.shop.test").cell("B").status);
        assertEquals(AccStatus.MISSING, d.row(all + " @shop.test").cell("B").status);
        // the id says the host when the record does not
        d = build(new ProjectConfig(), List.of(SyncRecord.of("cell:x:B:Bình", "Bình", "B", Map.of("row", all + " @admin.shop.test", "method", "GET", "path", "/api/cart", "http", 200L), "Bình")), two());
        assertEquals(AccStatus.DONE, d.row(all + " @admin.shop.test").cell("B").status);
    }

    @Test
    void aPathWithAnAtSignIsNotTakenForAHost() {
        String key = "GET /u/a @b/c";
        ProjectData d = build(new ProjectConfig(), List.of(mark("K:" + key, "A", AccStatus.OOS, "")), account("A", null, fact(1, key, "shop.test", 200, null)));
        assertEquals(1, d.rows().size());
        assertEquals(AccStatus.OOS, d.rows().get(0).cell("A").status);
    }

    @Test
    void capturedForRealAndSentToTheTeam(@TempDir Path dir) throws Exception {
        themythofcrawl.store.Workspaces ws = new themythofcrawl.store.Workspaces(themythofcrawl.app.Prefs.memory(), themythofcrawl.app.Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = V110ProjectTest.engine();
        themythofcrawl.store.FileStorage st = ws.start("p", "Shop");
        e.open(st);
        V110ProjectTest.cap(e, "GET", "/api/cart", 200);
        for (int port : new int[] {443, 8443}) {
            String req = "GET /api/cart HTTP/1.1\r\nHost: b.test\r\n\r\n";
            e.process(new Engine.Message(new Service("b.test", port, true), req.getBytes(), "HTTP/1.1 403 X\r\n\r\n{}".getBytes(), "https://b.test/api/cart"),
                    "Proxy", true, e.activeBranch().id());
        }
        assertEquals(3, e.groups().size());
        e.flush();
        ProjectStore store = ProjectStore.open(ProjectStore.projectDirOf(st.dir()));
        ProjectData d = ProjectData.build(store.config(), ProjectData.loadLocal(st.dir()), store.records(), "An");
        assertEquals(List.of("K:GET /api/cart @b.test", "K:GET /api/cart @b.test:8443", "K:GET /api/cart @shop.test"), ids(d));
        for (var g : e.groups()) {
            Row r = d.row(d.rowId(Engine.endpointKey(g.method(), g.path()), g.service().hostLabel()));
            assertTrue(r != null && r.cell("A").gids.equals(List.of(g.gid())), "the line of " + g.service().hostLabel());
        }
        e.close();
    }

    /** Whatever comes together: every API is on exactly one line, and no line holds two hosts of one account. */
    @Test
    void nothingIsHiddenWhateverTheMix() {
        Random rnd = new Random(1617);
        String[] hosts = {"a.test", "b.test", "c.test:81", ""}, keys = {"GET /x", "POST /x", "GET /y/{id}", "GET /z @a.test"};
        for (int round = 0; round < 400; round++) {
            List<LocalAccount> l = new ArrayList<>();
            int gid = 0, apis = 0;
            for (String letter : List.of("A", "B", "C").subList(0, 1 + rnd.nextInt(3))) {
                List<ApiFact> f = new ArrayList<>();
                for (int i = rnd.nextInt(8); i >= 0; i--, apis++) {
                    f.add(fact(++gid, keys[rnd.nextInt(keys.length)], hosts[rnd.nextInt(hosts.length)], List.of(200, 403, 500).get(rnd.nextInt(3)), null));
                }
                l.add(account(letter, null, f.toArray(new ApiFact[0])));
            }
            ProjectData d = ProjectData.build(new ProjectConfig(), l, Map.of(), "An");
            Map<Integer, String> at = new TreeMap<>();
            for (Row r : d.rows()) {
                r.cells.values().forEach(c -> c.gids.forEach(g -> assertEquals(null, at.put(g, r.id), "on two lines")));
            }
            assertEquals(apis, at.size(), "round " + round);
            for (LocalAccount a : l) {
                Map<String, TreeSet<String>> on = new TreeMap<>();
                for (ApiFact x : a.apis()) {
                    if (!x.host().isEmpty()) {
                        on.computeIfAbsent(at.get(x.gid()), k -> new TreeSet<>()).add(x.host());
                    }
                }
                on.forEach((row, h) -> assertEquals(1, h.size(), row + " holds " + h));
            }
        }
    }
}
