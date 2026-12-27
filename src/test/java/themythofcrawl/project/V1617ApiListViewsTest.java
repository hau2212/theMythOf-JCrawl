package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ApiList.Ask;
import themythofcrawl.project.ApiList.By;
import themythofcrawl.project.ApiList.Chip;
import themythofcrawl.project.ApiList.Shown;
import themythofcrawl.project.ApiList.View;
import themythofcrawl.project.ProjectData.ApiFact;
import themythofcrawl.project.ProjectData.LocalAccount;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17 (E2): one table, three views, and the number on a chip is what is shown. */
public class V1617ApiListViewsTest {
    static final String CART = "Cửa hàng > icon \"Giỏ hàng\"", ORDERS = "Cửa hàng > icon \"Đơn đã mua\"", USERS = "Cửa hàng > Quản trị > Người dùng";

    private static ApiFact api(int gid, String key, String branch, Integer http, Integer row, QaItem... qa) {
        String[] k = key.split(" ", 2);
        return new ApiFact(gid, k[0], k[1], "shop.test", branch, http, row, key, List.of(qa), 1_000L + gid);
    }

    /** 8 rows in the file, one of them with a wrong method and one with a number twice, 2 besides it. */
    public static ProjectData shop(Map<String, SyncRecord> said) {
        TargetList list = TargetList.fromRows(List.of(List.of("STT", "Method", "Path", "Vị trí"), List.of(7, "GET", "/api/v1/cart", ""),
                List.of(8, "POST", "/api/v1/cart/items", ""), List.of(12, "GET", "/api/v1/orders", ""), List.of(17, "GET", "/api/v1/users", ""),
                List.of(20, "GET", "/api/v1/admin/stats", ""), List.of(3, "PUT", "/api/v1/profile", ""), List.of(26, "GETT", "/api/v1/typo", ""),
                List.of(7, "GET", "/api/v1/banners", "")), "danh_sach_api.xlsx", "S");
        QaItem q = QaItem.create(QaItem.Kind.QA, "Nhân viên có được xem không?", List.of(), "An", "PIC");
        LocalAccount a = new LocalAccount("A", "Quản lý", java.nio.file.Path.of("/khong/a"), null, List.of(api(1, "GET /api/v1/cart", CART, 200, 2),
                api(2, "POST /api/v1/cart/items", CART, 200, 3), api(3, "GET /api/v1/orders", ORDERS, 200, 4), api(4, "GET /api/v1/users", USERS, 403, 5, q),
                api(5, "GET /api/v1/admin/stats", USERS, 200, 6), api(6, "GET /api/v1/orders/{id}/invoice", ORDERS, 200, null)), list);
        LocalAccount b = new LocalAccount("B", "Nhân viên", java.nio.file.Path.of("/khong/b"), null, List.of(api(1, "GET /api/v1/cart", CART, 200, 2),
                api(2, "GET /api/v1/users", USERS, 200, 5), api(3, "GET /api/v1/admin/stats", USERS, 403, 6), api(4, "GET /api/v1/shift", "Ca làm", 200, null)), null);
        return ProjectData.build(new ProjectConfig(), List.of(a, b), said, "An");
    }

    private static ApiList list(ProjectData d) {
        return new ApiList(d, List.of("Cửa hàng", CART, ORDERS, USERS, "Ca làm"), r -> 0);
    }

    private static Map<String, Integer> chips(Shown s) {
        Map<String, Integer> m = new LinkedHashMap<>();
        s.chips().forEach(c -> m.put(c.label(), c.count()));
        return m;
    }

    private static List<String> paths(Shown s) {
        return s.all().stream().map(r -> r.path.replace("/api/v1/", "")).toList();
    }

    @Test
    void theThreeViewsHaveTheirOwnChips() {
        ApiList l = list(shop(Map.of()));
        assertEquals("{Tất cả=10, Chưa gọi=3, Cần xem=1, Có câu hỏi=1, Ngoài file=2}", chips(l.show(Ask.START)).toString());
        assertEquals("{Tất cả=10, Dòng sai=2, Chưa gặp=3, Ngoài file=2}", chips(l.show(Ask.START.view(View.FILE))).toString());
        assertEquals("{Tất cả=10, Cần xem=1, Khác nhau=6, Bị chặn=2}", chips(l.show(Ask.START.view(View.ACCESS))).toString());
        // the filter goes with the view when that has it, and is off otherwise
        assertEquals(ApiList.NEVER, Ask.START.chip(ApiList.NEVER).view(View.FILE).chip());
        assertEquals(ApiList.ALL, Ask.START.chip(ApiList.NEVER).view(View.ACCESS).chip());
        assertEquals(ApiList.ALL, Ask.START.chip(ApiList.NEVER).chip(ApiList.NEVER).chip(), "once more = off");
    }

    @Test
    void groupsGoAsTheTreeAndTheOnesNobodyMetLast() {
        Shown s = list(shop(Map.of())).show(Ask.START);
        assertEquals(List.of("Cửa hàng > icon \"Giỏ hàng\"", "Cửa hàng > icon \"Đơn đã mua\"", "Cửa hàng > Quản trị > Người dùng", "Ca làm", "Chưa gặp trên web"),
                s.groups().stream().map(ApiList.Group::title).toList(), "not all of them are in one top branch");
        assertEquals(List.of("cart", "cart/items", "orders", "orders/{id}/invoice", "users", "admin/stats", "shift", "profile", "typo", "banners"), paths(s));
        assertEquals(1, s.groups().get(2).look());
        assertEquals("", s.groups().get(4).branch());
        assertEquals(List.of("+2", "+1"), s.all().stream().filter(r -> !r.source.inList()).map(r -> r.stt).toList());
        // all in one top branch: it says nothing, so it is left out
        ProjectData d = shop(Map.of());
        d.rows().stream().filter(r -> r.path.endsWith("shift")).forEach(r -> r.branch = "Cửa hàng > Ca làm");
        assertEquals(List.of("icon \"Giỏ hàng\"", "icon \"Đơn đã mua\"", "Quản trị > Người dùng", "Ca làm", "Chưa gặp trên web"),
                list(d).show(Ask.START).groups().stream().map(ApiList.Group::title).toList());
    }

    @Test
    void againstTheFileWhatIsWrongIsOnTop() {
        ApiList l = list(shop(Map.of()));
        Shown s = l.show(Ask.START.view(View.FILE).by(By.FILE));
        assertEquals(1, s.groups().size());
        assertEquals(List.of("typo", "banners", "cart", "cart/items", "orders", "users", "admin/stats", "profile", "shift", "orders/{id}/invoice"), paths(s));
        assertEquals("Method lạ: GETT", l.wrong(s.all().get(0)).get(0).text());
        assertEquals("STT 7 bị trùng", l.wrong(s.all().get(1)).get(0).text());
        assertTrue(l.wrong(s.all().get(9)).isEmpty());
    }

    @Test
    void searchingWithoutAccentsAndInAnyOrder() {
        SyncRecord n = SyncRecord.of("note:R4", "An", "", Map.of("row", "R4", "note", "Đã sửa, kiểm lại 22/12"), "An");
        ApiList l = list(shop(Map.of(n.id(), n)));
        assertEquals(List.of("orders"), paths(l.show(Ask.START.text("da sua"))));
        assertEquals(List.of("cart", "cart/items"), paths(l.show(Ask.START.text("gio hang"))));
        assertEquals(List.of("cart/items"), paths(l.show(Ask.START.text("  CART post "))));
        assertEquals(List.of("admin/stats"), paths(l.show(Ask.START.text("20"))));
        Shown none = l.show(Ask.START.text("khong co dau"));
        assertEquals(0, none.rows());
        assertEquals("{Tất cả=0}", chips(none).toString());
        // the chosen chip stays to be seen, also when it is empty now
        assertEquals("{Tất cả=2, Cần xem=0}", chips(l.show(Ask.START.text("gio hang").chip(ApiList.LOOK))).toString());
        assertTrue(Ask.START.text("x").filtered() && Ask.START.more("bug").filtered() && Ask.START.chip(ApiList.LOOK).filtered());
        assertFalse(Ask.START.by(By.WHO).view(View.FILE).filtered());
        assertFalse(Ask.START.text("x").more("bug").chip(ApiList.LOOK).open().filtered());
    }

    @Test
    void byPerson() {
        SyncRecord w = SyncRecord.of("who:R7", "An", "", Map.of("row", "R7", "who", "Bình"), "An");
        Shown s = list(shop(Map.of(w.id(), w))).show(Ask.START.by(By.WHO));
        assertEquals(List.of("An", "Bình", "Chưa có người làm"), s.groups().stream().map(ApiList.Group::title).toList());
        assertEquals(List.of("profile"), s.groups().get(1).rows().stream().map(r -> r.path.replace("/api/v1/", "")).toList());
        assertEquals(10, s.rows());
        assertEquals(1, list(shop(Map.of(w.id(), w))).show(Ask.START.more("who:Bình")).rows());
    }

    @Test
    void sortingUpDownAndBack() {
        ApiList l = list(shop(Map.of()));
        Ask a = Ask.START.by(By.NONE).sorted(Columns.STT);
        assertEquals(List.of("3", "7", "7", "8", "12", "17", "20", "26", "+1", "+2"), l.show(a).all().stream().map(r -> r.stt).toList());
        a = a.sorted(Columns.STT);
        assertEquals("+2", l.show(a).all().get(0).stt);
        a = a.sorted(Columns.STT);
        assertEquals("", a.sort());
        for (String col : List.of(Columns.PATH, Columns.METHOD, Columns.FOUND, Columns.QA, Columns.NOTE, Columns.BRANCH, Columns.BUGS, Columns.TESTED_AT, Columns.SOURCE, "ACC:B", ApiList.MET,
                Columns.FN, Columns.WHO, Columns.TAGS, Columns.ROLES, Columns.INFO, Columns.BAC, Columns.HOST, Columns.TESTER, Columns.REACHED)) {
            assertEquals(10, l.show(Ask.START.sorted(col)).rows(), col);
            assertEquals(10, l.show(Ask.START.sorted(col).sorted(col)).rows(), col);
        }
        assertEquals("users", paths(l.show(Ask.START.by(By.NONE).sorted(Columns.QA))).get(0));
        // empty ones are last both ways
        List<Row> up = l.show(Ask.START.by(By.NONE).sorted(Columns.BRANCH)).all(), down = l.show(Ask.START.by(By.NONE).sorted(Columns.BRANCH).sorted(Columns.BRANCH)).all();
        assertTrue(up.get(9).branch.isEmpty() && down.get(9).branch.isEmpty() && !up.get(0).branch.equals(down.get(0).branch));
        assertTrue(ApiList.numbers("2", "10") < 0 && ApiList.numbers("2a", "2") > 0 && ApiList.numbers("a", "1") > 0 && ApiList.numbers("99999999999999999999", "1") != 0);
    }

    @Test
    void theOldFiltersAreStillThere() {
        ProjectData d = shop(Map.of());
        ApiList l = list(d);
        assertEquals(8, l.show(Ask.START.more("list")).rows());
        assertEquals(4, l.show(Ask.START.more("missing:A")).rows());
        assertEquals(1, l.show(Ask.START.more("denied:B")).rows());
        assertEquals(0, l.show(Ask.START.more("excluded")).rows());
        d.config().excluded.add("K:GET /api/v1/shift");
        d = ProjectData.build(d.config(), d.locals(), Map.of(), "An");
        l = list(d);
        assertEquals(1, l.show(Ask.START.more(ApiList.EXCLUDED)).rows());
        assertEquals(9, l.show(Ask.START).rows());
        assertEquals(1, l.stats().outside());
    }

    @Test
    void nothingYet() {
        ApiList l = list(ProjectData.build(new ProjectConfig(), List.of(), Map.of(), "An"));
        assertEquals("{Tất cả=0}", chips(l.show(Ask.START)).toString());
        assertTrue(l.show(Ask.START).groups().isEmpty());
        assertEquals(0, l.stats().percent());
        assertEquals("0/0", l.stats().account("A").text());
    }

    /** Whatever is asked: each chip says exactly what comes when it is pressed, every row is in one group, and the numbers fit together. */
    @Test
    void theNumberOnAChipIsAlwaysWhatIsShown() {
        Random rnd = new Random(1617);
        String[] m = {"GET", "POST", "PUT", "DELETE", "GTE"}, b = {CART, ORDERS, USERS, "Ca làm", ""};
        String[] more = {"", "", "", "list", "missing:A", "diff", "only", "qa", "bug", "bac", "conflict", "person:An", "excluded", "done:B"};
        for (int round = 0; round < 150; round++) {
            List<List<Object>> file = new ArrayList<>(List.of(List.of("STT", "Method", "Path")));
            for (int i = 0; i < rnd.nextInt(12); i++) {
                file.add(List.of(rnd.nextInt(9), m[rnd.nextInt(5)], "/p" + rnd.nextInt(9)));
            }
            TargetList t = file.size() == 1 ? null : TargetList.fromRows(file, "f.xlsx", "S");
            List<LocalAccount> acc = new ArrayList<>();
            for (String letter : List.of("A", "B", "C").subList(0, 1 + rnd.nextInt(3))) {
                Map<String, ApiFact> f = new LinkedHashMap<>();
                for (int i = 0; i < rnd.nextInt(14); i++) {
                    String key = m[rnd.nextInt(4)] + " /p" + rnd.nextInt(14);
                    var e = t == null ? null : t.match(key.split(" ")[0], key.split(" ")[1], true, "shop.test", true, TargetList.QueryMode.IGNORE);
                    f.putIfAbsent(key, api(i + 1, key, b[rnd.nextInt(5)], List.of(200, 200, 403, 500).get(rnd.nextInt(4)), e == null ? null : e.rowNo()));
                }
                acc.add(new LocalAccount(letter, letter, java.nio.file.Path.of("/khong/" + letter), null, List.copyOf(f.values()), letter.equals("A") ? t : null));
            }
            ProjectConfig cfg = new ProjectConfig();
            if (rnd.nextInt(4) == 0) {
                cfg.excluded.add("K:GET /p" + rnd.nextInt(14));
            }
            ProjectData d = ProjectData.build(cfg, acc, Map.of(), "An");
            ApiList l = list(d);
            CoverageStats st = l.stats();
            for (int i = 0; i < 12; i++) {
                View v = View.values()[rnd.nextInt(3)];
                Ask a = new Ask(v, ApiList.chips(v).get(rnd.nextInt(4)), more[rnd.nextInt(more.length)], rnd.nextInt(3) == 0 ? "p" + rnd.nextInt(3) : "", By.values()[rnd.nextInt(4)], "", false);
                Shown s = l.show(a);
                assertEquals(s.rows(), s.all().size(), a.toString());
                assertEquals(s.rows(), new HashSet<>(s.all()).size(), "a row twice: " + a);
                for (Chip c : s.chips()) {
                    assertEquals(c.count(), l.show(new Ask(v, c.id(), a.more(), a.text(), By.NONE, "", false)).rows(), c + " of " + a);
                }
                assertEquals(s.rows(), s.chips().stream().filter(c -> c.id().equals(a.chip())).findFirst().orElseThrow().count());
            }
            Map<String, Integer> p = chips(l.show(Ask.START)), f = chips(l.show(Ask.START.view(View.FILE)));
            assertEquals(st.rows(), p.get("Tất cả"));
            assertEquals(st.rows(), st.listed() + st.outside());
            assertEquals(st.outside(), p.getOrDefault(d.hasList() ? "Ngoài file" : "Ngoài danh sách", 0));
            assertEquals(st.never(), p.getOrDefault("Chưa gọi", 0));
            assertEquals(st.never(), f.getOrDefault("Chưa gặp", 0));
            assertEquals(st.look(), p.getOrDefault("Cần xem", 0));
            assertEquals(st.listed(), st.met() + st.never(), "an API besides the list was met by somebody, or it would not be known");
            for (String letter : d.letters()) {
                assertEquals(d.stats(letter).done(), st.account(letter).called());
                assertEquals(d.stats(letter).list(), st.account(letter).of());
            }
        }
    }

    /** 3.000 rows, 5 accounts: a click must not be felt (the goal is 200 ms). */
    @Test
    @Speed
    void threeThousandRowsAndFiveAccounts() {
        List<List<Object>> file = new ArrayList<>(List.of(List.of("STT", "Method", "Path", "Vị trí")));
        for (int i = 0; i < 3000; i++) {
            file.add(List.of(i + 1, i % 3 == 0 ? "POST" : "GET", "/api/v" + i % 4 + "/nhom" + i % 97 + "/muc" + i + "/{id}", "Khu " + i % 60));
        }
        long t0 = System.nanoTime();
        TargetList t = TargetList.fromRows(file, "f.xlsx", "S");
        long read = System.nanoTime() - t0;
        List<LocalAccount> acc = new ArrayList<>();
        Map<String, SyncRecord> said = new LinkedHashMap<>();
        for (int k = 0; k < 5; k++) {
            List<ApiFact> f = new ArrayList<>();
            for (int i = k * 100; i < 2500; i++) {
                f.add(api(i + 1, (i % 3 == 0 ? "POST" : "GET") + " /api/v" + i % 4 + "/nhom" + i % 97 + "/muc" + i + "/{id}", "Cửa hàng > Khu " + i % 60, i % (7 + k) == 0 ? 403 : 200, i + 2));
            }
            acc.add(new LocalAccount("" + (char) ('A' + k), "tk" + k, java.nio.file.Path.of("/khong/" + k), null, f, k == 0 ? t : null));
        }
        for (int i = 0; i < 1000; i++) {
            SyncRecord r = SyncRecord.of("note:R" + (i + 2), "An", "", Map.of("row", "R" + (i + 2), "note", "Ghi chú số " + i), "An");
            said.put(r.id(), r);
        }
        t0 = System.nanoTime();
        ProjectData d = ProjectData.build(new ProjectConfig(), acc, said, "An");
        long build = System.nanoTime() - t0;
        t0 = System.nanoTime();
        ApiList l = list(d);
        long index = System.nanoTime() - t0;
        long worst = 0;
        for (View v : View.values()) {
            for (By by : By.values()) {
                for (String text : List.of("", "muc12", "ghi chu so 5")) {
                    for (String sort : List.of("", Columns.PATH, Columns.NOTE)) {
                        long s = System.nanoTime();
                        assertTrue(l.show(new Ask(v, ApiList.ALL, "", text, by, sort, false)).rows() > 0);
                        worst = Math.max(worst, System.nanoTime() - s);
                    }
                }
            }
        }
        System.out.printf("3000 dòng x 5: đọc %d ms, dựng %d ms, chuẩn bị %d ms, lọc chậm nhất %d ms%n", read / 1_000_000, build / 1_000_000, index / 1_000_000, worst / 1_000_000);
        assertTrue(worst < 1_000_000_000L, "a filter took " + worst / 1_000_000 + " ms");
    }
}
