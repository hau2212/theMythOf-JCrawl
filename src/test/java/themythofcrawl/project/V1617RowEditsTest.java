package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.TargetList;
import themythofcrawl.project.ProjectData.LocalAccount;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17: setting many rows by hand, the way back, and what happens to it when the Excel list comes or goes. */
class V1617RowEditsTest {
    @TempDir
    Path dir;
    private ProjectStore store;
    private LocalAccount a;

    @BeforeEach
    void open() {
        store = ProjectStore.open(dir);
        a = V1617TwoHostsTest.account("A", null, V1617TwoHostsTest.fact(1, "GET /a", "x.test", 200, null), V1617TwoHostsTest.fact(2, "GET /b", "x.test", 403, null),
                V1617TwoHostsTest.fact(3, "GET /c", "x.test", 500, null));
    }

    private ProjectData data() {
        return ProjectData.build(store.config(), List.of(a), store.records(), "An");
    }

    @Test
    void manyAtOnceAndBack() {
        ProjectData d = data();
        store.mark("K:GET /b", "A", AccStatus.DOING, "đang xem", "An", "JCrawl");
        d = data();
        RowEdits.Step s = RowEdits.put(store, d.rows().stream().map(r -> RowEdits.status(r, "A", AccStatus.OOS, "An")).toList(), "An", "Đặt 3 API: Không test");
        d = data();
        assertTrue(d.rows().stream().allMatch(r -> r.cell("A").status == AccStatus.OOS && r.cell("A").manual));
        assertEquals("đang xem", d.row("K:GET /b").cell("A").note, "the note of the cell is not lost");
        assertEquals(0, RowEdits.undo(store, s, "An"));
        d = data();
        assertEquals(AccStatus.DONE, d.row("K:GET /a").cell("A").status);
        assertFalse(d.row("K:GET /a").cell("A").manual);
        assertEquals(AccStatus.DOING, d.row("K:GET /b").cell("A").status);
        assertEquals("đang xem", d.row("K:GET /b").cell("A").note);
        // also after everything was read again from disk
        store.saveRecords();
        store = ProjectStore.open(dir);
        assertEquals(AccStatus.DOING, data().row("K:GET /b").cell("A").status);
        assertEquals(AccStatus.ERROR, data().row("K:GET /c").cell("A").status);
    }

    @Test
    void backToWhatTheCallsSay() {
        RowEdits.put(store, List.of(RowEdits.status(data().row("K:GET /b"), "A", AccStatus.DONE, "An")), "An", "x");
        assertEquals(AccStatus.DENIED, data().row("K:GET /b").cell("A").found.status());
        RowEdits.Step s = RowEdits.put(store, List.of(RowEdits.status(data().row("K:GET /b"), "A", null, "An")), "An", "Về tự động");
        assertEquals(AccStatus.DENIED, data().row("K:GET /b").cell("A").status);
        RowEdits.undo(store, s, "An");
        assertEquals(AccStatus.DONE, data().row("K:GET /b").cell("A").status);
    }

    @Test
    void theNoteTheNameAndThePerson() {
        Row r = data().row("K:GET /a");
        RowEdits.Step s = RowEdits.put(store, List.of(RowEdits.note(r, "  nhớ thử ID khác  ", "An"), RowEdits.name(r, "Xem giỏ", "An"), RowEdits.who(r, "Bình", "An")), "An", "x");
        r = data().row("K:GET /a");
        assertEquals("nhớ thử ID khác", r.note);
        assertEquals("Xem giỏ", r.name);
        assertEquals("Bình", r.who);
        RowEdits.put(store, List.of(RowEdits.who(r, "", "An")), "An", "x");
        assertEquals("", data().row("K:GET /a").who);
        RowEdits.undo(store, s, "An");
        r = data().row("K:GET /a");
        assertEquals("", r.note + r.name + r.who);
    }

    @Test
    void whatSomebodyElseWroteInTheMeantimeStays() {
        Row a = data().row("K:GET /a"), b = data().row("K:GET /b");
        RowEdits.Step s = RowEdits.put(store, List.of(RowEdits.note(a, "của tôi", "An"), RowEdits.note(b, "của tôi", "An")), "An", "x");
        store.pushed(store.pending());
        SyncRecord n = RowEdits.note(b, "của Bình", "Bình");
        store.merge(List.of(n.stamped(System.currentTimeMillis() + 1000)));
        assertEquals("của Bình", data().row("K:GET /b").note);
        assertEquals(1, RowEdits.undo(store, s, "An"));
        assertEquals("", data().row("K:GET /a").note);
        assertEquals("của Bình", data().row("K:GET /b").note);
    }

    @Test
    void oneHostSetAndTakenBackLeavesTheGeneralMark() {
        a = V1617TwoHostsTest.account("A", null, V1617TwoHostsTest.fact(1, "GET /a", "x.test", 200, null));
        store.mark("K:GET /a", "A", AccStatus.OOS, "", "An", "JCrawl");
        a = V1617TwoHostsTest.account("A", null, V1617TwoHostsTest.fact(1, "GET /a", "x.test", 200, null), V1617TwoHostsTest.fact(2, "GET /a", "y.test", 200, null));
        Row y = data().row("K:GET /a @y.test");
        assertEquals(AccStatus.OOS, y.cell("A").status);
        RowEdits.Step s = RowEdits.put(store, List.of(RowEdits.status(y, "A", AccStatus.DOING, "An")), "An", "x");
        assertEquals(AccStatus.DOING, data().row(y.id).cell("A").status);
        RowEdits.undo(store, s, "An");
        assertEquals(AccStatus.OOS, data().row(y.id).cell("A").status, "taking it back is not saying \"as the calls say\"");
        RowEdits.put(store, List.of(RowEdits.status(data().row(y.id), "A", null, "An")), "An", "x");
        assertEquals(AccStatus.DONE, data().row(y.id).cell("A").status);
        assertEquals(AccStatus.OOS, data().row("K:GET /a @x.test").cell("A").status);
    }

    @Test
    void theListComesAndGoesAndNothingSaidIsLost() {
        Row a0 = data().row("K:GET /a");
        RowEdits.put(store, List.of(RowEdits.note(a0, "trước khi có file", "An"), RowEdits.status(a0, "A", AccStatus.OOS, "An")), "An", "x");
        TargetList list = TargetList.fromRows(List.of(List.of("STT", "Method", "Path"), List.of(7, "GET", "/a"), List.of(8, "GET", "/d")), "c.xlsx", "S");
        LocalAccount without = a;
        a = V1617TwoHostsTest.account("A", list, V1617TwoHostsTest.fact(1, "GET /a", "x.test", 200, 2), V1617TwoHostsTest.fact(2, "GET /b", "x.test", 403, null));
        Row r = data().row("R2");
        assertEquals("trước khi có file", r.note);
        assertEquals(AccStatus.OOS, r.cell("A").status);
        // said about the row now: this counts, the older one does not
        RowEdits.put(store, List.of(RowEdits.note(r, "sau khi có file", "An"), RowEdits.who(r, "Bình", "An"), RowEdits.note(data().row("R3"), "chưa gọi", "An")), "An", "x");
        assertEquals("sau khi có file", data().row("R2").note);
        // the list is taken away
        ProjectData d = data();
        List<SyncRecord> on = RowEdits.withoutList(d, d.withoutList(), store.records().values(), "An");
        store.putAll(on, "An", "x");
        a = without;
        r = data().row("K:GET /a");
        assertEquals("sau khi có file", r.note);
        assertEquals("Bình", r.who);
        assertEquals(AccStatus.OOS, r.cell("A").status);
        assertTrue(on.stream().allMatch(x -> x.str("row").equals("K:GET /a")), "a row nobody called has no API to go to");
    }

    @Test
    void theWordsOnScreenAndInFilesAreBothRead() {
        for (AccStatus s : AccStatus.values()) {
            assertEquals(s, AccStatus.parse(s.word));
            assertEquals(s, AccStatus.parse(s.say));
            assertEquals(s, AccStatus.parse(s.say + " (an) 403"));
        }
    }

    @Test
    void theNewColumnsAreInTheWorkbook() {
        RowEdits.put(store, List.of(RowEdits.name(data().row("K:GET /a"), "Xem giỏ", "An"), RowEdits.who(data().row("K:GET /a"), "Bình", "An")), "An", "x");
        ProjectData d = data();
        assertEquals("Xem giỏ", ProjectWorkbook.value(d, d.row("K:GET /a"), Columns.FN, List.of("A")));
        assertEquals("Bình", ProjectWorkbook.value(d, d.row("K:GET /a"), Columns.WHO, List.of("A")));
        assertEquals(Map.of(), new ProjectConfig().renames);
    }
}
