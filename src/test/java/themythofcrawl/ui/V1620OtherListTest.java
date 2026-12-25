package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.ListCheck;
import themythofcrawl.excel.ListReload;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ListsBefore;
import themythofcrawl.project.ProjectData;

/** V_16.20: another standard list: what was said about a row of the one before never goes to another API. */
class V1620OtherListTest {
    @TempDir
    Path dir;

    private static TargetList list(String source, String... rows) {
        List<List<Object>> l = new ArrayList<>(List.of(List.of("STT", "PROTOCOL", "PATH", "POSITION")));
        int n = 0;
        for (String r : rows) {
            l.add(List.of(String.valueOf(++n), r.split(" ")[0], r.split(" ")[1], ""));
        }
        return TargetList.fromRows(l, source, "S").loadedAt(System.currentTimeMillis());
    }

    private static List<String> rows(TargetList t) {
        return t.entries().stream().map(e -> e.rowNo() + " " + e.methodLabel() + " " + e.path()).toList();
    }

    @Test
    void theFirstListKeepsTheNumbersOfItsFile() {
        TargetList t = list("a.xlsx", "GET /a", "GET /b");
        assertSame(t, ListReload.numbered(t, List.of(), 1));
    }

    @Test
    void nothingOfTheOldListIsUsedAgain() {
        TargetList a = list("a.xlsx", "GET /a", "GET /b", "POST /c"), b = list("b.xlsx", "GET /x", "GET /y", "GET /b");
        int free = a.nextRow();
        TargetList n = ListReload.numbered(b, List.of(a), free);
        assertEquals(List.of(free + " GET /x", free + 1 + " GET /y", a.entries().get(1).rowNo() + " GET /b"), rows(n));
        assertEquals(free + 2, n.nextRow());
        assertEquals(a.signature(), n.signature(), "its counters go on for the row that is the same");
        TargetList c = ListReload.numbered(list("c.xlsx", "GET /q"), List.of(n, a), n.nextRow());
        assertEquals(List.of(n.nextRow() + " GET /q"), rows(c));
        // the first file once more: every row is what it was
        assertEquals(rows(a), rows(ListReload.numbered(list("a.xlsx", "GET /a", "GET /b", "POST /c"), List.of(c, n, a), c.nextRow())));
    }

    @Test
    void whatWasPutRightGoesWithItsRow() {
        TargetList b = list("b.xlsx", "GET /x", "GETT /y");
        ListCheck.Problem p = ListCheck.of(b).values().stream().flatMap(List::stream).findFirst().orElseThrow();
        TargetList fixed = ListCheck.fix(b, p, p.fixes().get(0));
        assertEquals(1, fixed.edits().size());
        TargetList n = ListReload.numbered(fixed, List.of(list("a.xlsx", "GET /a")), 50);
        assertEquals(51, n.edits().get(0).row());
        assertEquals("GET", n.row(51).methodLabel());
        assertEquals(rows(n), rows(TargetList.fromJson(n.toJson())));
        assertEquals(n.nextRow(), TargetList.fromJson(n.toJson()).nextRow());
    }

    /** Many lists one after another, some rows the same, some moved, some twice: a number stands for one API for ever. */
    @Test
    void aNumberIsOneApiForEver() {
        Random r = new Random(1620);
        for (int round = 0; round < 60; round++) {
            List<TargetList> before = new ArrayList<>();
            java.util.Map<Integer, String> is = new java.util.HashMap<>();
            int free = 1;
            for (int k = 0; k < 8; k++) {
                List<String> l = new ArrayList<>();
                for (int i = r.nextInt(30) + 1; i > 0; i--) {
                    l.add((r.nextBoolean() ? "GET" : "POST") + " /p" + r.nextInt(25) + (r.nextInt(3) == 0 ? "/{id}" : ""));
                }
                TargetList n = ListReload.numbered(list("f" + k + ".xlsx", l.toArray(new String[0])), before, free);
                assertEquals(l, n.entries().stream().map(e -> e.methodLabel() + " " + e.path()).toList(), "the order and the rows are those of the file");
                Set<Integer> once = new HashSet<>();
                for (TargetEntry e : n.entries()) {
                    assertTrue(once.add(e.rowNo()), "no two rows with one number");
                    String api = e.methodLabel() + " " + e.path();
                    assertEquals(api, is.computeIfAbsent(e.rowNo(), x -> api), "round " + round + ", list " + k);
                }
                before.add(0, n);
                free = Math.max(free, n.nextRow());
            }
        }
    }

    private static String mark(ListWorld w, String key) throws Exception {
        ProjectData d = w.t.ui.project.buildNow();
        return d.visibleRows().stream().filter(r -> r.key.equals(key)).map(r -> r.id.charAt(0) + " " + r.cell("A").status.name() + " " + r.note).findFirst().orElse("-");
    }

    @Test
    void theMarksOfOneListAreNotThoseOfTheNext() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ProjectData d = w.t.ui.project.buildNow();
            String never = d.visibleRows().stream().filter(r -> r.key.equals("GET /api/v1/categories")).findFirst().orElseThrow().id;
            String cart = d.visibleRows().stream().filter(r -> r.key.equals("GET /api/v1/cart")).findFirst().orElseThrow().id;
            for (String id : List.of(never, cart)) {
                w.t.ui.project.store().mark(id, "A", AccStatus.OOS, "", "An", "JCrawl");
                w.t.ui.project.store().rowNote(id, "không test", "An");
            }
            w.read();
            assertEquals("R OOS không test", mark(w, "GET /api/v1/categories"));
            TargetList first = w.t.engine.targets();
            // another file; its rows stand where the marked ones stood
            String[] other = new String[40];
            for (int i = 0; i < other.length; i++) {
                other[i] = "GET /internal/khu" + (char) ('a' + i % 26) + (char) ('a' + i / 26);
            }
            w.act(() -> w.t.ui.listPage.useOther(list("khac.xlsx", other), "Đã nạp", null));
            w.idle();
            w.read();
            ProjectData now = w.t.ui.project.buildNow();
            for (int i = 0; i < other.length; i++) {
                assertEquals("R MISSING ", mark(w, other[i]), other[i]);
            }
            assertEquals("K OOS không test", mark(w, "GET /api/v1/cart"), "found, so it goes on without the list");
            assertEquals("-", mark(w, "GET /api/v1/categories"), "nobody called it and no list has it");
            assertTrue(now.visibleRows().stream().noneMatch(r -> r.note.isEmpty() == false && r.id.startsWith("R")));
            // no list, then the first one once more: everything is where it was
            w.act(() -> w.t.ui.listPage.use(null, "Đã bỏ", null));
            w.idle();
            String[] again = first.entries().stream().map(e -> e.methodLabel() + " " + e.path()).toArray(String[]::new);
            w.act(() -> w.t.ui.listPage.useOther(list("danh_sach_api.xlsx", again), "Đã nạp", null));
            w.idle();
            w.read();
            assertEquals("R OOS không test", mark(w, "GET /api/v1/categories"));
            assertEquals("R OOS không test", mark(w, "GET /api/v1/cart"));
            assertEquals(2, w.t.ui.project.buildNow().visibleRows().stream().filter(r -> r.note.equals("không test")).count());
        }
    }

    @Test
    void undoGivesBackTheListOfBefore() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            TargetList first = w.t.engine.targets();
            w.act(() -> w.t.ui.listPage.useOther(list("khac.xlsx", "GET /internal/a", "GET /internal/b"), "Đã nạp", null));
            w.idle();
            assertFalse(w.t.engine.targets() == first);
            w.act(() -> w.t.ui.listPage.undo());
            w.idle();
            assertSame(first, w.t.engine.targets());
        }
    }

    @Test
    void aDamagedFileOfOldListsStillGivesNoNumberTwice() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            var store = w.t.ui.project.store();
            store.mark("R17", "A", AccStatus.OOS, "", "An", "JCrawl");
            Files.write(store.dir().resolve("file-chuan-da-dung.json.gz"), new byte[] {9, 9, 9});
            TargetList n = ListsBefore.numbered(store, null, list("khac.xlsx", "GET /internal/a"));
            assertTrue(n.entries().get(0).rowNo() > 17, rows(n).toString());
        }
    }
}
