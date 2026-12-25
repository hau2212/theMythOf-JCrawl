package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportSpec;

/** V_16.19: a file of the project as a table in the browser, on the same draft as the review in Burp. */
class V1619WebSheetTest {
    @TempDir
    Path dir;

    private static String id(WebPage p, String col, String text) {
        return p.order.stream().filter(r -> p.text(r, col).contains(text)).findFirst().orElseThrow(() -> new AssertionError(text + " is not there"));
    }

    @Test
    void whatIsDoneOnThePageIsTheDraftOfBurpAndCanBeTakenBack() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.ASK).settle();
            assertEquals(4, p.order.size());
            assertTrue(p.heads().contains("Câu hỏi"), "" + p.heads());
            assertEquals("", p.now.get("why"));
            String row = id(p, "Q_QUESTION", "Giỏ hàng giữ bao lâu");
            String was = p.text(row, "Q_QUESTION");
            Map<String, Object> a = p.ok("cells", "cells", List.of(List.of(row, "Q_QUESTION", "Giỏ hàng giữ mấy ngày?", was)));
            assertEquals(1L, a.get("done"));
            assertEquals("Giỏ hàng giữ mấy ngày?", p.text(row, "Q_QUESTION"));
            assertEquals(was, p.mark(row, p.col("Q_QUESTION"), "e"), "the page can say what it was");
            assertEquals("Sửa 1 ô", p.now.get("changes"));
            // kept at once, for whoever opens the review in Burp
            assertEquals(1, ListWorld.get(() -> x.ui.exportPage.designs.state(ExportSpec.ASK).edits().cells().size()));
            p.ok("undo");
            assertEquals(was, p.text(row, "Q_QUESTION"));
            assertEquals(false, p.now.get("undo"));
            p.ok("redo");
            assertEquals("Giỏ hàng giữ mấy ngày?", p.text(row, "Q_QUESTION"));
            p.ok("drop", "rows", List.of(row));
            assertEquals(1, p.flags(row));
            assertEquals(3, p.live().size());
            p.ok("drop", "rows", List.of(row), "out", false);
            assertEquals(4, p.live().size());
            p.same();
        }
    }

    @Test
    void onlyWhatIsNewGoesOverTheWire() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.TEAM).settle();
            int all = p.order.size();
            assertTrue(all > 15, "" + all);
            p.sent = 0;
            String row = p.order.get(3);
            p.ok("cells", "cells", List.of(List.of(row, "NOTE", "Xem lại")));
            assertEquals("Xem lại", p.text(row, "NOTE"));
            assertEquals(1, p.sent, "one row");
            p.sent = 0;
            p.ok("move", "rows", List.of(p.order.get(all - 1)), "before", p.order.get(0));
            assertEquals(0, p.sent, "the rows are the same, only their order is not");
            p.same();
        }
    }

    @Test
    void aCellThatWasChangedInBurpMeanwhileIsNotWrittenOver() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            x.act(() -> x.ui.exportPage.open(ExportSpec.ASK));
            WebPage p = new WebPage(x.ui, ExportSpec.ASK).settle();
            String row = id(p, "Q_QUESTION", "Giỏ hàng giữ"), was = p.text(row, "Q_QUESTION");


            x.act(() -> x.ui.exportPage.form.desk.draft.edit(e -> e.cell(row, "Q_QUESTION", was, "Chữ gõ trong Burp")));
            Map<String, Object> a = p.run("cells", "cells", List.of(List.of(row, "Q_QUESTION", "Chữ gõ trên web", was)));
            assertEquals(0L, a.get("done"), "" + a);
            assertEquals(1, Json.list(a, "kept").size());
            p.settle();
            assertEquals("Chữ gõ trong Burp", p.text(row, "Q_QUESTION"));
            p.ok("cells", "cells", List.of(List.of(row, "Q_QUESTION", "Chữ gõ trên web")));
            assertEquals("Chữ gõ trên web", p.text(row, "Q_QUESTION"));
            x.settle(x.ui.exportPage.form.desk);
            assertEquals("Chữ gõ trên web", ListWorld.get(() -> x.ui.exportPage.form.desk.draft.edits().cell(row, "Q_QUESTION").now()));
        }
    }

    @Test
    void theFileIsWhatThePageShows() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.TEAM).settle();
            String a = p.order.get(0), b = p.order.get(1);
            p.ok("cells", "cells", List.of(List.of(a, "NOTE", "=1+1"), List.of(b, "NOTE", "+84 900\n@dòng hai")));
            p.ok("look", "rows", List.of(a, b), "cols", List.of("NOTE", "PATH"), "tone", "warn", "bold", true);
            p.ok("look", "rows", List.of(b), "cols", List.of("NOTE"), "wrap", true);
            p.ok("add", "n", 2, "after", a);
            String fresh = p.order.get(1);
            assertTrue(fresh.startsWith(ExportEdits.ADDED), fresh);
            p.ok("cells", "cells", List.of(List.of(fresh, "PATH", "/api/v1/tu-them")));
            p.ok("drop", "rows", List.of(p.order.get(5)));
            p.ok("freeze", "c", "PATH");
            p.ok("col-add", "name", "Người phụ trách", "text", "Chưa có", "c", "PATH");
            p.same();
            V1619WebSheetGoldenTest.all(p);
        }
    }

    @Test
    void afterTheFileForTheClientIsMadeNothingIsAskedTwice() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.ASK).settle();
            assertEquals(4, p.live().size());
            p.ok("drop", "rows", List.of(id(p, "Q_QUESTION", "Thêm số lượng âm")));
            p.ok("export");
            assertEquals("done", Json.obj(p.now, "job").get("state"), "" + p.now.get("job"));
            assertEquals(true, p.now.get("sealed"));
            assertEquals(false, p.run("export").get("ok"), "the same file a second time");
            assertEquals(false, p.run("undo").get("ok"));
            assertNotNull(p.file(0));
            x.settle(x.ui.exportPage.form.desk);
            Map<String, Object> a = p.run("again");
            for (int i = 0; i < 100 && !Boolean.TRUE.equals(a.get("ok")); i++) {
                Thread.sleep(50);
                a = p.run("again");
            }
            assertEquals(true, a.get("ok"), "" + a);
            p.settle();
            assertEquals(1, p.live().size(), "the one that was left out is still to be asked");
            assertTrue(p.text(p.live().get(0), "Q_QUESTION").contains("Thêm số lượng âm"));
            assertFalse(Json.bool(p.now, "sealed", true));
        }
    }

    /** One page works, others only look: each of them gets there on its own way, told only what is new to it. */
    @Test
    void severalPagesAtOnceEachSeeTheSame() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.TEAM).settle();
            java.util.concurrent.atomic.AtomicBoolean over = new java.util.concurrent.atomic.AtomicBoolean();
            List<Throwable> wrong = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            List<Thread> l = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                int slow = i * 7;
                l.add(new Thread(() -> {
                    try {
                        WebPage o = new WebPage(x.ui, ExportSpec.TEAM);
                        while (!over.get()) {
                            o.poll();
                            Thread.sleep(slow);
                        }
                        o.settle();
                        assertEquals(p.all(), o.all());
                    } catch (Throwable e) {
                        wrong.add(e);
                    }
                }, "JCrawl-test-look"));
            }
            l.forEach(Thread::start);
            java.util.Random r = new java.util.Random(5);
            List<Object> tabs = Json.list(p.now, "tabs");
            for (int i = 0; i < 40 && wrong.isEmpty(); i++) {
                List<String> o = p.order;
                switch (r.nextInt(6)) {
                    case 0 -> {
                        Map<String, Object> t = WebPage.wire(tabs.get(r.nextInt(tabs.size())));
                        p.ok("tab", "sheet", t.get("sheet"), "nth", t.get("nth"), "name", t.get("name"));
                    }
                    case 1 -> p.run("undo");
                    case 2 -> p.run("add", "n", 1 + r.nextInt(3), "before", o.isEmpty() ? "" : o.get(r.nextInt(o.size())));
                    case 3 -> p.run("move", "rows", o.isEmpty() ? List.of() : List.of(o.get(r.nextInt(o.size()))), "before", o.isEmpty() ? "" : o.get(0));
                    case 4 -> p.run("drop", "rows", o.isEmpty() ? List.of() : List.of(o.get(r.nextInt(o.size()))));
                    default -> p.run("cells", "cells", o.isEmpty() ? List.of() : List.of(List.of(o.get(r.nextInt(o.size())), "NOTE", "lần " + i)));
                }
                p.settle();
            }
            over.set(true);
            for (Thread t : l) {
                t.join(20_000);
            }
            assertEquals(List.of(), wrong.stream().map(e -> e + " " + java.util.Arrays.toString(e.getStackTrace()).replace(",", "\n").lines().filter(z -> z.contains("WebPage")).toList()).toList());
        }
    }

    @Test
    void severalColumnsAreOneStepAndThePageMustStillShowTheSheetItSpeaksOf() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.TEAM).settle();
            List<String> was = p.ids();
            p.ok("col", "cs", List.of("METHOD", "PATH"), "on", false);
            assertEquals(was.size() - 2, p.ids().size());
            p.ok("undo");
            assertEquals(was, p.ids(), "one step back is enough");
            p.ok("col-width", "cs", List.of("METHOD", "NOTE"), "w", 33);
            assertEquals(List.of(33L, 33L), p.cols().stream().filter(c -> List.of("METHOD", "NOTE").contains(c.get("id"))).map(c -> Math.round(((Number) c.get("w")).doubleValue())).toList());
            p.ok("col-move", "cs", List.of("NOTE", "BRANCH"), "before", "METHOD");
            assertEquals(Set.of("NOTE", "BRANCH"), Set.copyOf(p.ids().subList(1, 3)), "" + p.ids());
            p.ok("undo");
            p.ok("undo");
            assertEquals(was, p.ids());
            Map<String, Object> a = p.run("col", "cs", List.copyOf(new java.util.LinkedHashSet<>(p.cols().stream().map(c -> Json.str(c, "in", "")).toList())), "on", false);
            assertEquals(false, a.get("ok"), "a sheet keeps a column: " + a);
            // the page still shows one sheet while Burp has gone to another
            List<Object> here = Json.list(p.table, "tab");
            Map<String, Object> other = WebPage.wire(Json.list(p.now, "tabs").stream().map(WebPage::wire).filter(t -> !t.get("sheet").equals(here.get(0)) && !"".equals(t.get("sheet"))).findFirst().orElseThrow());
            assertEquals(true, p.run("tab", "sheet", other.get("sheet"), "nth", other.get("nth"), "name", other.get("name")).get("ok"));
            a = p.run("col", "cs", List.of("PATH"), "on", false, "in", here);
            assertEquals(false, a.get("ok"));
            assertTrue(String.valueOf(a.get("note")).contains("vừa sang sheet khác"), "" + a);
        }
    }

    @Test
    void anAccountCanBeLeftOutAndTheUsualOrderComesBack() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.TEAM).settle();
            List<String> was = p.ids(), rows = p.order;
            assertTrue(was.contains("ACC:B"), "" + was);
            assertEquals(List.of(true, true), Json.list(p.now, "accounts").stream().map(o -> WebPage.wire(o).get("on")).toList());
            p.ok("account", "letter", "B", "on", false);
            assertFalse(p.ids().contains("ACC:B"));
            assertEquals(false, p.run("account", "letter", "A", "on", false).get("ok"), "one stays");
            p.ok("account", "letter", "B", "on", true);
            assertEquals(was, p.ids());
            List<String> back = new java.util.ArrayList<>(rows);
            java.util.Collections.reverse(back);
            p.ok("order", "rows", back);
            assertEquals(back, p.order);
            assertEquals(true, p.now.get("ordered"));
            p.ok("usual-order");
            assertEquals(rows, p.order);
            p.ok("col-add", "name", "Mức độ", "text", "Vừa", "open", true, "before", "PATH");
            int at = p.heads().indexOf("Mức độ");
            assertEquals("PATH", p.ids().get(at + 1), "" + p.ids());
            assertEquals("Vừa", p.text(rows.get(0), at));
            p.same();
        }
    }

    /** The project is read again every few seconds; that is no news as long as it says the same. */
    @Test
    void onlyWhatReallyChangedInTheProjectIsNews() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            WebPage p = new WebPage(x.ui, ExportSpec.TEAM).settle();
            themythofcrawl.project.ProjectData had = ListWorld.get(() -> x.ui.project.seen());
            for (int i = 0; i < 3; i++) {
                x.ui.project.sync().cycle();
            }
            Thread.sleep(200);
            p.settle();
            assertEquals(false, p.now.get("newer"), "seen again: " + (had != ListWorld.get(() -> x.ui.project.seen())));
            String row = p.order.get(4);
            FakeTracking.edt(() -> x.ui.project.note(row, "Khách báo lại"));
            for (int i = 0; i < 100 && !Boolean.TRUE.equals(p.now.get("newer")); i++) {
                Thread.sleep(50);
                p.settle();
            }
            assertEquals(true, p.now.get("newer"));
            p.ok("reread");
            for (int i = 0; i < 100 && !p.text(row, "NOTE").equals("Khách báo lại"); i++) {
                Thread.sleep(50);
                p.settle();
            }
            assertEquals("Khách báo lại", p.text(row, "NOTE"));
            assertEquals(false, p.now.get("newer"));
        }
    }
}
