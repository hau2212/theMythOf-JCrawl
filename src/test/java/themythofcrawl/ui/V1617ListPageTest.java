package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17: the page "Danh sách API" on a whole panel: what it shows, what is done on it and taken back, and that nothing slow is on the EDT. */
class V1617ListPageTest {
    @TempDir
    Path dir;

    private static Row row(ListWorld w, String api) throws Exception {
        return ListWorld.get(() -> w.page().facts().data.rows().stream().filter(r -> (r.method + " " + r.path).equals(api)).findFirst().orElseThrow());
    }

    private static List<String> shown(ListWorld w) throws Exception {
        return ListWorld.get(() -> w.page().table.shown().all().stream().map(r -> r.method + " " + r.path).toList());
    }

    private static int count(ListWorld w, String chip) throws Exception {
        return ListWorld.get(() -> w.page().table.shown().chips().stream().filter(c -> c.id().equals(chip)).mapToInt(ApiList.Chip::count).findFirst().orElse(-1));
    }

    private static void pick(ListWorld w, String api) throws Exception {
        Row r = row(w, api);
        w.act(() -> assertTrue(w.page().show(r.id)));
    }

    private void both(ListWorld w) throws Exception {
        w.t.ui.project.sync().cycle();
        w.idle();
        w.act(() -> w.page().read());
    }

    @Test
    void theNumbersOnTheChipsAreTheRowsBehindThem() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            for (ApiList.View v : ApiList.View.values()) {
                w.act(() -> {
                    w.page().open();
                    w.page().view(v);
                });
                List<ApiList.Chip> chips = ListWorld.get(() -> w.page().table.shown().chips());
                assertEquals(22, chips.get(0).count(), v.label);
                for (ApiList.Chip c : chips) {
                    w.act(() -> w.page().chips.get(c.id()).doClick());
                    assertEquals(c.count(), shown(w).size(), v.label + " " + c.label());
                    if (!c.id().equals(ApiList.ALL)) {
                        w.act(() -> w.page().chips.get(c.id()).doClick());       // once more: off
                        assertEquals(22, shown(w).size(), v.label + " " + c.label());
                    }
                }
            }
        }
    }

    @Test
    void searchingAndNothingFoundSaysWhatIsFiltered() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            w.act(() -> {
                w.page().search.setText("cart");
                w.page().fill();
            });
            assertTrue(shown(w).stream().allMatch(x -> x.contains("cart")) && shown(w).size() == 5, shown(w).toString());
            w.act(() -> {
                w.page().search.setText("không có chữ này");
                w.page().fill();
            });
            assertEquals(0, shown(w).size());
            List<String> says = ListWorld.get(() -> ListWorld.texts(w.page().empty));
            assertTrue(says.toString().contains("không có chữ này") && says.toString().contains("Không có API nào khớp"), says.toString());
            w.act(() -> w.page().emptyMain.doClick());
            assertEquals(22, shown(w).size());
        }
    }

    @Test
    void anotherViewKeepsTheRowThatIsLookedAt() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            pick(w, "GET /api/v1/orders");
            for (ApiList.View v : List.of(ApiList.View.FILE, ApiList.View.ACCESS, ApiList.View.PROGRESS)) {
                w.act(() -> w.page().view(v));
                assertEquals(List.of("GET /api/v1/orders"), ListWorld.get(() -> w.page().table.picked().stream().map(r -> r.method + " " + r.path).toList()), v.label);
            }
        }
    }

    @Test
    void aStatusSetByHandShowsAtOnceAndComesBack() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            Row r = row(w, "POST /api/v1/login");
            assertEquals(AccStatus.MISSING, r.cell("A").status);
            w.act(() -> w.page().status(List.of(r), "A", AccStatus.OOS));
            both(w);
            Row now = row(w, "POST /api/v1/login");
            assertEquals(AccStatus.OOS, now.cell("A").status);
            assertTrue(now.cell("A").manual);
            assertEquals(AccStatus.MISSING, now.cell("B").status);
            w.act(() -> w.page().undo());
            both(w);
            assertEquals(AccStatus.MISSING, row(w, "POST /api/v1/login").cell("A").status);
            assertFalse(ListWorld.get(() -> w.page().undo.isEnabled()));
        }
    }

    @Test
    void severalRowsAreSetTogetherAndTakenBackTogether() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            List<Row> of = ListWorld.get(() -> w.page().facts().data.rows().stream().filter(r -> r.path.contains("/orders")).toList());
            assertTrue(of.size() >= 5);
            w.act(() -> w.page().give(of, "Bình"));
            w.act(() -> w.page().note(of, "xem lại"));
            both(w);
            for (Row r : of) {
                Row n = ListWorld.get(() -> w.page().facts().data.row(r.id));
                assertEquals("Bình xem lại", n.who + " " + n.note);
            }
            w.act(() -> w.page().undo());
            both(w);
            assertTrue(ListWorld.get(() -> of.stream().map(r -> w.page().facts().data.row(r.id)).allMatch(r -> r.note.isEmpty() && r.who.equals("Bình"))));
            w.act(() -> w.page().undo());
            both(w);
            assertTrue(ListWorld.get(() -> of.stream().map(r -> w.page().facts().data.row(r.id)).allMatch(r -> r.who.isEmpty())));
        }
    }

    @Test
    void whatIsOutsideTheFileCanBeTakenInAndLeftOut() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            assertEquals(2, count(w, ApiList.OUTSIDE));
            Row r = row(w, "GET /api/v1/orders/88/invoice");
            w.act(() -> w.page().add(List.of(r)));
            both(w);
            assertEquals(1, count(w, ApiList.OUTSIDE));
            assertTrue(row(w, "GET /api/v1/orders/88/invoice").source.inList());
            w.act(() -> w.page().leaveOut(List.of(r)));
            both(w);
            assertEquals(21, count(w, ApiList.ALL));
            w.act(() -> w.page().undo());
            w.act(() -> w.page().undo());
            both(w);
            assertEquals("22 2", count(w, ApiList.ALL) + " " + count(w, ApiList.OUTSIDE));
        }
    }

    /** The file goes for the whole project, the other account included; what was said about its rows stays with the same APIs. */
    @Test
    void droppingTheFileHoldsForEveryAccountAndComesBackWhole() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            Row orders = row(w, "GET /api/v1/orders");
            w.act(() -> w.page().note(List.of(orders), "nhớ xem"));
            both(w);
            TargetList was = w.list();
            w.act(() -> w.page().use(null, "Đã bỏ file chuẩn", null));
            both(w);
            assertNull(w.list());
            assertFalse(ListWorld.get(() -> w.page().facts().data.hasList()));
            assertEquals(12, ListWorld.get(() -> w.page().facts().data.rows().size()));
            assertEquals("nhớ xem", row(w, "GET /api/v1/orders").note);
            assertTrue(row(w, "GET /api/v1/orders").id.startsWith("K:"));
            w.act(() -> w.page().undo());
            both(w);
            assertEquals(was.toJson(), w.list().toJson());
            assertEquals(22, shown(w).size());
            assertEquals("nhớ xem", row(w, "GET /api/v1/orders").note);
        }
    }

    /** Another account of the project was open when the file was loaded: this one says so and takes it with one click. */
    @Test
    void anAccountWithoutTheFileOfTheProjectSaysSo() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            assertFalse(ListWorld.get(() -> w.page().strip.wanted(w.page().takeList)));
            TargetList t = w.list();
            Path child;
            try (var s = Files.list(Path.of(w.t.engine.workspaceLocation()).getParent())) {
                child = s.filter(p -> p.getFileName().toString().equals("staff")).findFirst().orElse(null);
            }
            Path to = child != null ? child : find(Path.of(w.t.engine.workspaceLocation()));
            w.act(() -> w.t.ui.openWorkspaceAt(to));
            w.read();
            assertNull(w.list());
            assertTrue(ListWorld.get(() -> w.page().facts().data.hasList()), "the project has it");
            assertEquals(22, shown(w).size());
            assertTrue(ListWorld.get(() -> w.page().strip.wanted(w.page().takeList)));
            w.act(() -> w.page().takeList.doClick());
            w.read();
            assertEquals(t.toJson(), w.list().toJson());
            assertFalse(ListWorld.get(() -> w.page().strip.wanted(w.page().takeList)));
        }
    }

    private static Path find(Path from) throws Exception {
        try (var s = Files.walk(from.getParent().getParent())) {
            return s.filter(p -> p.getFileName().toString().equals("staff") && Files.isDirectory(p)).findFirst().orElseThrow();
        }
    }

    @Test
    void withoutAFileThePageWorksAndTheListCanBecomeOne() throws Exception {
        try (ListWorld w = new ListWorld().bare(dir)) {
            assertEquals(12, shown(w).size());
            assertTrue(ListWorld.get(() -> w.page().strip.wanted(w.page().loadFirst) && w.page().strip.wanted(w.page().asList)));
            w.act(() -> w.page().view(ApiList.View.FILE));
            assertTrue(ListWorld.get(() -> ListWorld.texts(w.page().empty)).toString().contains("chưa có file chuẩn"));
            ProjectData d = ListWorld.get(() -> w.page().facts().data);
            Path f = dir.resolve("own.xlsx");
            Files.write(f, themythofcrawl.project.ListMembers.asFile(d));
            var x = themythofcrawl.excel.ListFile.open(f, null);
            TargetList t = x.plan(x.guess, null).raw().loadedAt(System.currentTimeMillis());
            w.act(() -> w.page().use(t, "Đã lấy", null));
            both(w);
            assertEquals(12, ListWorld.get(() -> w.page().facts().data.rows().size()), "the same APIs, now rows of the file");
            assertTrue(ListWorld.get(() -> w.page().facts().data.rows().stream().allMatch(r -> r.source == ProjectData.Source.STANDARD)));
        }
    }

    @Test
    void theExportedSheetHasTheRowsAndColumnsAsTheyStand() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            w.act(() -> {
                w.page().search.setText("users");
                w.page().fill();
            });
            w.act(() -> w.page().choose(ApiList.View.PROGRESS, List.of("acc:A", Columns.NOTE)));
            Path f = dir.resolve("ra.xlsx");
            Files.write(f, ExportFiles.ofMemory(ListWorld.get(() -> w.t.ui.exportPage.designs.state(themythofcrawl.export.ExportSpec.LISTED)), ListWorld.get(() -> new HereSheets(w.t.ui))));
            var rows = Xlsx.read(f, 0).rows();
            assertEquals(shown(w).size() + 1, rows.size());
            assertEquals(List.of("STT", "Method", "Path"), rows.get(0).subList(0, 3));
            assertEquals("Ghi chú", rows.get(0).get(4));
            assertEquals(5, rows.get(0).size(), rows.get(0).toString());
            assertEquals("/api/v1/users", String.valueOf(rows.get(1).get(2)));
        }
    }

    @Test
    void chosenColumnsStayPerView() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            w.act(() -> w.page().choose(ApiList.View.PROGRESS, List.of(Columns.NOTE, Columns.HOST)));
            assertEquals(List.of(Columns.NOTE, Columns.HOST), ListWorld.get(() -> w.page().table.columns()));
            w.act(() -> w.page().view(ApiList.View.FILE));
            assertTrue(ListWorld.get(() -> w.page().table.columns().contains(ListCells.STATE)));
            w.act(() -> w.page().view(ApiList.View.PROGRESS));
            assertEquals(List.of(Columns.NOTE, Columns.HOST), ListWorld.get(() -> w.page().table.columns()));
            w.act(() -> w.page().choose(ApiList.View.PROGRESS, null));
            assertTrue(ListWorld.get(() -> w.page().table.columns().contains("acc:A") || w.page().table.columns().size() > 2));
        }
    }

    @Test
    void theDialogTakesTheFileAndPutsTheAnswersIn() throws Exception {
        try (ListWorld w = new ListWorld().bare(dir)) {
            AtomicReference<BaselineDialog> d = new AtomicReference<>();
            java.util.concurrent.atomic.AtomicBoolean head = new java.util.concurrent.atomic.AtomicBoolean(java.awt.GraphicsEnvironment.isHeadless());
            org.junit.jupiter.api.Assumptions.assumeFalse(head.get(), "a dialog needs a screen");
            w.act(() -> d.set(new BaselineDialog(w.t.ui, null)));
            w.act(() -> d.get().start(w.file));
            w.idle();
            assertEquals("Nạp 20 dòng", ListWorld.get(() -> d.get().take.getText()));
            w.act(() -> d.get().take());
            w.read();
            assertEquals(20, w.list().size());
            assertEquals(22, shown(w).size());
        }
    }
}
