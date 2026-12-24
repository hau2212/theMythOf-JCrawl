package themythofcrawl.excel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import themythofcrawl.excel.ListCheck.Kind;
import themythofcrawl.excel.ListCheck.Problem;

/** V_16.17: wrong rows of the standard list with ready answers, and loading the file again. */
class V1617ListCheckTest {
    /** The one of a new workspace: another test in the same JVM may have left a stricter one. */
    @org.junit.jupiter.api.BeforeEach
    void catalog() {
        PathMatch.setActiveCatalog(new PlaceholderCatalog());
    }

    static TargetList list(String... rows) {
        List<List<Object>> l = new ArrayList<>();
        l.add(List.of("STT", "Method", "Path", "Vị trí"));
        for (String r : rows) {
            String[] c = r.split("\\|", -1);
            List<Object> x = new ArrayList<>();
            x.add(c[0].matches("\\d+") ? (Object) Double.valueOf(c[0]) : c[0]);
            x.add(c[1]);
            x.add(c[2]);
            x.add(c.length > 3 ? c[3] : "");
            l.add(x);
        }
        return TargetList.fromRows(l, "c.xlsx", "S");
    }

    private static TargetList fix(TargetList t, int row, Kind k, String label) {
        Problem p = ListCheck.of(t).getOrDefault(row, List.of()).stream().filter(x -> x.kind() == k).findFirst()
                .orElseThrow(() -> new AssertionError(row + " " + k + " not in " + ListCheck.of(t)));
        return ListCheck.fix(t, p, p.fixes().stream().filter(f -> f.label().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError(label + " not in " + p.fixes())));
    }

    @Test
    void aGoodListHasNothing() {
        assertTrue(ListCheck.of(list("1|GET|/a", "2|get, post|/b", "3||/c", "4|*|/d", "5|Tất cả|/e", "|GET|/f", "|GET|/g", "6|GET/POST|/h")).isEmpty());
        assertTrue(ListCheck.of(null).isEmpty());
    }

    @Test
    void aWrongMethodIsSaidAndPutRight() {
        TargetList t = list("1|GETT|/a", "2|POTS|/b", "3|xyz|/c", "4|DEL|/d", "5|PUST|/e");
        Map<Integer, List<Problem>> m = ListCheck.of(t);
        assertEquals("Method lạ: GETT", m.get(2).get(0).text());
        assertEquals(List.of("Sửa thành GET", "Bỏ dòng này", "Giữ nguyên"), m.get(2).get(0).fixes().stream().map(ListCheck.Fix::label).toList());
        assertEquals("Sửa thành POST", m.get(3).get(0).fixes().get(0).label());
        assertEquals(List.of("Bỏ dòng này", "Giữ nguyên"), m.get(4).get(0).fixes().stream().map(ListCheck.Fix::label).toList());
        assertTrue(m.get(6).get(0).fixes().stream().map(ListCheck.Fix::label).toList().containsAll(List.of("Sửa thành POST", "Sửa thành PUT")), "two are as close: " + m.get(6));
        assertEquals("GETT", t.entries().get(0).methodLabel());
        TargetList u = fix(t, 2, Kind.METHOD, "Sửa thành GET");
        assertEquals(List.of("GET"), u.row(2).methods());
        assertEquals("GET", u.row(2).methodLabel());
        assertEquals(4, ListCheck.of(u).size());
        assertEquals(t.signature(), u.signature(), "the counters of the file go on");
        // an unknown method still finds the call until somebody says
        assertNotEquals(null, t.match("GET", "/a", true, "x.test", true, TargetList.QueryMode.IGNORE));
        u = fix(u, 4, Kind.METHOD, "Bỏ dòng này");
        assertNull(u.row(4));
        assertEquals(4, u.entries().size());
        assertEquals(t.signature(), u.signature());
    }

    @Test
    void theSameNumberTwice() {
        TargetList t = list("1|GET|/a", "5|GET|/b", "5|GET|/c", "5.0|GET|/d", "24|GET|/e");
        Map<Integer, List<Problem>> m = ListCheck.of(t);
        assertEquals(Set.of(4, 5), m.keySet());
        assertEquals("STT 5 bị trùng", m.get(4).get(0).text());
        assertEquals("Đổi thành 25", m.get(4).get(0).fixes().get(0).label());
        assertEquals("Đổi thành 26", m.get(5).get(0).fixes().get(0).label(), "not the same new number twice");
        TargetList u = fix(t, 4, Kind.STT, "Đổi thành 25");
        assertEquals("25", u.row(4).sttText());
        u = fix(u, 5, Kind.STT, "Giữ nguyên");
        assertTrue(ListCheck.of(u).isEmpty());
        assertTrue(ListCheck.of(TargetList.fromJson(u.toJson())).isEmpty(), "kept with the workspace");
    }

    @Test
    void theSameApiTwiceAndPathsTypedWrong() {
        TargetList t = list("1|GET|/a/{id}", "2|GET|/a/{ma}", "3|PUT|POST /b/c", "4|GET|/c /d", "5||POST /e", "6|post|POST /f");
        Map<Integer, List<Problem>> m = ListCheck.of(t);
        assertEquals("Trùng với dòng 2 (STT 1)", m.get(3).get(0).text());
        assertEquals("Method nằm chung ô với path", m.get(4).get(0).text(), "two methods: which one is not guessed");
        assertEquals("POST /e", t.row(6).methodLabel() + " " + t.row(6).path());
        assertEquals("POST /f", t.row(7).methodLabel() + " " + t.row(7).path());
        TargetList u = fix(t, 4, Kind.METHOD_IN_PATH, "Tách thành POST /b/c");
        assertEquals("POST", u.row(4).methodLabel());
        assertEquals("/b/c", u.row(4).path());
        u = fix(u, 5, Kind.SPACE, "Bỏ khoảng trắng");
        assertEquals("/c/d", u.row(5).path());
        u = fix(u, 3, Kind.SAME, "Bỏ dòng này");
        assertTrue(ListCheck.of(u).isEmpty());
    }

    @Test
    void savedAndReadBack() {
        TargetList t = fix(fix(list("1|GETT|/a", "2|GET|/b", "2|GET|/c", "3|GET|/b"), 2, Kind.METHOD, "Sửa thành GET"), 5, Kind.SAME, "Bỏ dòng này");
        TargetList r = TargetList.fromJson(t.toJson());
        assertEquals(t.toJson(), r.toJson());
        assertEquals(t.signature(), r.signature());
        assertEquals(t.edits(), r.edits());
        assertEquals(t.nextRow(), r.nextRow());
        assertEquals(6, r.nextRow());
    }

    // ------------------------------------------------------------------ the file is loaded again
    @Test
    void theSameFileChangesNothingAndKeepsWhatWasPutRight() {
        String[] rows = {"1|GETT|/a", "2|GET|/b", "2|GET|/c", "3|GET|/b"};
        TargetList t = fix(fix(fix(list(rows), 2, Kind.METHOD, "Sửa thành GET"), 5, Kind.SAME, "Bỏ dòng này"), 4, Kind.STT, "Giữ nguyên");
        ListReload.Result r = ListReload.of(t, list(rows));
        assertTrue(r.same(), r.toString());
        assertEquals(2, r.again());
        assertTrue(ListCheck.of(r.list()).isEmpty());
        assertEquals(t.signature(), r.list().signature());
        // once more: nothing grows
        ListReload.Result s = ListReload.of(r.list(), list(rows));
        assertTrue(s.same());
        assertEquals(r.list().toJson(), s.list().toJson());
    }

    @Test
    void rowsKeepWhoTheyAreWhenOthersArePutInBeforeThem() {
        TargetList t = list("1|GET|/a", "2|GET|/b", "3|GET|/c");
        ListReload.Result r = ListReload.of(t, list("1|GET|/moi", "2|GET|/a", "3|GET|/b", "4|GET|/c", "5|POST|/c"));
        TargetList n = r.list();
        assertEquals(2, n.entries().stream().filter(e -> e.path().equals("/a")).findFirst().orElseThrow().rowNo(), "known by what it was known by");
        assertEquals(3, n.entries().stream().filter(e -> e.path().equals("/a")).findFirst().orElseThrow().line(), "and its line in the file now");
        assertEquals(List.of("/moi", "/c"), r.added().stream().map(TargetEntry::path).toList());
        assertEquals(3, r.changed().size());
        assertTrue(r.changed().stream().allMatch(c -> c.what().equals("STT")));
        assertTrue(r.removed().isEmpty());
        assertEquals(5, new HashSet<>(n.entries().stream().map(TargetEntry::rowNo).toList()).size());
        assertEquals(TargetList.fromJson(n.toJson()).toJson(), n.toJson());
    }

    @Test
    void aRemovedRowDoesNotGiveItsPlaceToANewOne() {
        TargetList t = list("1|GET|/a", "2|GET|/b", "3|GET|/c");
        TargetList one = ListReload.of(t, list("1|GET|/a", "2|GET|/b")).list();
        ListReload.Result r = ListReload.of(one, list("1|GET|/a", "2|GET|/b", "9|DELETE|/z/z/z"));
        assertEquals(5, r.added().get(0).rowNo(), "row 4 was /c: its notes are not for /z");
        // saved in between: the same
        r = ListReload.of(TargetList.fromJson(one.toJson()), list("1|GET|/a", "2|GET|/b", "9|DELETE|/z/z/z"));
        assertEquals(5, r.added().get(0).rowNo());
    }

    @Test
    void aRowPutRightInTheFileItselfIsTheSameRow() {
        TargetList t = list("1|GET|/a/b", "2|GET|/c/d", "3|GET|/e/f");
        ListReload.Result r = ListReload.of(t, list("1|GET|/a/bb", "2|POST|/c/d", "3|GET|/e/f|Trang chủ"));
        assertEquals(List.of("path", "method", "vị trí"), r.changed().stream().map(ListReload.Changed::what).toList());
        assertTrue(r.added().isEmpty() && r.removed().isEmpty());
        // an answer for something the file no longer says is dropped
        TargetList u = fix(list("1|GETT|/a"), 2, Kind.METHOD, "Sửa thành GET");
        r = ListReload.of(u, list("1|POST|/a"));
        assertEquals(0, r.again());
        assertEquals("POST", r.list().entries().get(0).methodLabel());
        assertTrue(r.list().edits().isEmpty());
    }

    @Test
    void aPathOpenedUpWithAPlaceholderIsKept() {
        TargetList t = list("1|GET|/shop/red/items", "2|GET|/b").withReplacedPath(2, "/shop/{mau}/items");
        ListReload.Result r = ListReload.of(t, list("1|GET|/shop/red/items", "2|GET|/b", "3|GET|/c"));
        assertEquals("/shop/{mau}/items", r.list().row(2).path());
        assertEquals(1, r.added().size());
        assertTrue(r.changed().isEmpty() && r.removed().isEmpty());
    }

    /** Rows shuffled, added, removed, changed many times over: nobody takes the number of somebody else. */
    @Test
    void whateverIsDoneToTheFileARowNeverBecomesAnotherOne() {
        Random rnd = new Random(1617);
        for (int round = 0; round < 60; round++) {
            List<String> paths = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                paths.add("/n" + i + "/x");
            }
            TargetList t = list(rows(paths));
            Map<String, Integer> no = new HashMap<>();
            t.entries().forEach(e -> no.put(e.path(), e.rowNo()));
            int made = 12;
            for (int step = 0; step < 8; step++) {
                java.util.Collections.shuffle(paths, rnd);
                for (int i = rnd.nextInt(4); i > 0 && !paths.isEmpty(); i--) {
                    paths.remove(rnd.nextInt(paths.size()));
                }
                for (int i = rnd.nextInt(4); i > 0; i--) {
                    paths.add(rnd.nextInt(paths.size() + 1), "/n" + made++ + "/x");
                }
                TargetList was = t;
                t = ListReload.of(t, list(rows(paths))).list();
                for (TargetEntry e : t.entries()) {
                    Integer had = was.entries().stream().filter(x -> x.path().equals(e.path())).map(TargetEntry::rowNo).findFirst().orElse(null);
                    if (had != null) {
                        assertEquals(had, e.rowNo(), "round " + round);
                    }
                }
                assertEquals(t.entries().size(), t.entries().stream().map(TargetEntry::rowNo).distinct().count());
                assertEquals(paths, t.entries().stream().map(TargetEntry::path).toList());
            }
        }
    }

    private static String[] rows(List<String> paths) {
        String[] r = new String[paths.size()];
        for (int i = 0; i < r.length; i++) {
            r[i] = "|GET|" + paths.get(i);
        }
        return r;
    }

    @Test
    void rowsWithoutANumberGetOneThatNobodyHas() {
        TargetList t = list("|GET|/a", "1|GET|/b", "|GET|/c", "4|GET|/d", "|GET|/e", "x|GET|/f");
        assertEquals(List.of("5", "1", "3", "4", "6", "x"), t.entries().stream().map(TargetEntry::sttText).toList());
        assertTrue(ListCheck.of(t).isEmpty());
        assertEquals(List.of("1", "2", "3"), list("|GET|/a", "|GET|/b", "|GET|/c").entries().stream().map(TargetEntry::sttText).toList());
        // a file without numbers: a row put in on top is one new row, not a change of all of them
        ListReload.Result r = ListReload.of(list("|GET|/a", "|GET|/b"), list("|GET|/moi", "|GET|/a", "|GET|/b"));
        assertEquals(1, r.added().size());
        assertTrue(r.changed().isEmpty());
        assertEquals(List.of("1", "2", "3"), r.list().entries().stream().map(TargetEntry::sttText).toList());
    }

    @Test
    void anotherSheetIsAnotherList() {
        assertNotEquals(list("1|GET|/a").signature(), TargetList.fromRows(List.of(List.of("STT", "Path"), List.of(1, "/a")), "khac.xlsx", "S").signature());
    }
}
