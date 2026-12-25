package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.export.DayBook;
import themythofcrawl.export.ExportNews;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.Labels;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.SheetDef;

/** V_16.20 Q3 on the page "Xuất file". */
class V1620DayPageTest {
    private static final LocalDate NOW = LocalDate.now();
    private static final String TODAY = DateTimeFormatter.ofPattern("dd/MM").format(NOW);
    @TempDir
    Path dir;

    static long ago(int days, int hour) {
        return NOW.minusDays(days).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static List<String> menu(JPopupMenu m) {
        List<String> l = new ArrayList<>();
        for (java.awt.Component c : m.getComponents()) {
            if (c instanceof JMenuItem i) {
                l.add((i.isSelected() ? "* " : "") + i.getText());
            }
        }
        return l;
    }

    private static void press(ExportDeskWorld x, java.util.function.Supplier<JPopupMenu> m, String text) throws Exception {
        x.w.act(() -> {
            for (java.awt.Component c : m.get().getComponents()) {
                if (c instanceof JMenuItem i && i.getText().equals(text)) {
                    i.doClick(0);
                    return;
                }
            }
            throw new AssertionError("no " + text);
        });
    }

    private static List<String> said(ExportRunner.Made m, SheetDef.Type of) {
        return m.tables().stream().filter(t -> t.type() == of).flatMap(t -> t.rows().stream()).map(r -> String.join(" | ", r.stream().map(ExportRunner::text).toList())).toList();
    }

    private static ExportForm open(ExportDeskWorld x) throws Exception {
        ExportPage p = x.ui.exportPage;
        x.w.act(() -> p.open("day"));
        x.w.act(p::show);
        x.w.act(() -> p.form.read(false));
        x.settle(p.form.desk);
        return p.form;
    }

    @Test
    void theReportOfTodayAndOfADayBefore() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ProjectData d = x.ui.project.buildNow();
            DayBook b = DayBook.of(x.ui.project.store().dir());
            b.note(d, ago(3, 18), true);
            b.note(d, ago(1, 18), true);
            ExportForm f = open(x);
            assertEquals(ExportSpec.DAY, ListWorld.get(() -> f.desk.spec().id()));
            assertTrue(ListWorld.get(f.dayLine::isVisible));
            assertFalse(ListWorld.get(f.newsLine::isVisible), "a report of a day is not compared with the one before");
            assertEquals("Hôm nay, " + TODAY, ListWorld.get(f.day::getText));
            assertEquals("Tính từ 0 giờ tới lúc này", ListWorld.get(f.daySays::getText));
            assertTrue(ListWorld.get(f.name::getText).endsWith(NOW.toString().replace("-", "") + ".xlsx"), "" + ListWorld.get(f.name::getText));
            assertEquals("Trong ngày", ListWorld.get(() -> f.desk.tab().name()));

            // a result set by hand now is in it; so is what is still to be done, as the page "Hộp việc" counts it
            var row = d.visibleRows().stream().filter(r -> r.cell("A").status == AccStatus.MISSING).findFirst().orElseThrow();
            x.ui.project.store().mark(row.id, "A", AccStatus.OOS, "", "An", "JCrawl");
            x.w.read();
            x.w.act(() -> f.read(true));
            x.settle(f.desk);
            ExportRunner.Made m = ListWorld.get(f.desk::made);
            assertEquals(1, said(m, SheetDef.Type.DAY_RESULTS).size(), said(m, SheetDef.Type.DAY_RESULTS).toString());
            assertTrue(said(m, SheetDef.Type.DAY_RESULTS).get(0).contains(row.path));
            int[] n = ListWorld.get(x.ui.inbox::counts);
            for (int i = 0; i < n.length; i++) {
                String line = x.ui.inbox.kinds().get(i).title() + " | " + n[i];
                assertEquals(n[i] > 0, said(m, SheetDef.Type.DAY_TODO).contains(line), line + " in " + said(m, SheetDef.Type.DAY_TODO));
            }

            List<String> days = menu(ListWorld.get(f::dayMenu));
            assertEquals("* Hôm nay", days.get(0));
            assertEquals("Hôm qua", days.get(1));
            assertEquals(3, days.stream().filter(s -> !s.isBlank()).count(), days.toString());
            press(x, f::dayMenu, "Hôm qua");
            x.settle(f.desk);
            assertEquals("Hôm qua, " + DateTimeFormatter.ofPattern("dd/MM").format(NOW.minusDays(1)), ListWorld.get(f.day::getText));
            assertEquals("Việc còn chờ là của lúc này", ListWorld.get(f.daySays::getText));
            assertTrue(ListWorld.get(f.name::getText).endsWith(NOW.minusDays(1).toString().replace("-", "") + ".xlsx"), "" + ListWorld.get(f.name::getText));
            assertEquals(List.of(), said(ListWorld.get(f.desk::made), SheetDef.Type.DAY_RESULTS));
            assertEquals("* Hôm qua", menu(ListWorld.get(f::dayMenu)).get(1));

            // the file itself, of the day that is picked
            V1620NewsPageTest.export(x, ExportSpec.DAY);
            try (var l = java.nio.file.Files.walk(x.ui.project.store().dir().resolve("bao-cao").resolve("cuoi-ngay"))) {
                assertEquals(1, l.filter(z -> z.toString().endsWith("_" + NOW.minusDays(1).toString().replace("-", "") + ".xlsx")).count());
            }
            press(x, f::dayMenu, "Hôm nay");
            x.settle(f.desk);
            assertEquals("Hôm nay, " + TODAY, ListWorld.get(f.day::getText));

            // another kind of file has no day
            x.w.act(() -> x.ui.exportPage.pick("project"));
            x.settle(f.desk);
            assertFalse(ListWorld.get(f.dayLine::isVisible));
            assertTrue(ListWorld.get(f.newsLine::isVisible));
        }
    }

    @Test
    void theFirstDayHasNoOtherToPick() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportForm f = open(x);
            assertEquals(List.of("* Hôm nay"), menu(ListWorld.get(f::dayMenu)).stream().filter(s -> !s.isBlank() && !s.startsWith("Từ mai")).toList());
        }
    }

    @Test
    void itIsOneClickFromTheOverviewAndFromCtrlK() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            var all = ListWorld.get(() -> Commands.all(x.ui));
            assertEquals(1, all.stream().filter(c -> c.title().equals("Báo cáo cuối ngày...")).count());
            assertEquals("Báo cáo cuối ngày...", menu(ListWorld.get(() -> x.ui.overviewPage.menu())).get(0));
        }
    }

    /** Whatever the page "Hộp việc" can name has words in both languages. */
    @Test
    void everyKindOfWorkHasEnglishWords() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            Labels en = Labels.of("en");
            for (var k : x.ui.inbox.kinds()) {
                assertFalse(en.say(k.title()).equals(k.title()), k.title());
            }
        }
    }

    /** What the web shows is the same table. */
    @Test
    void theWebShowsIt() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            DayBook.of(x.ui.project.store().dir()).note(x.ui.project.buildNow(), ago(1, 18), true);
            WebPage p = new WebPage(x.ui, ExportSpec.DAY).settle();
            assertTrue(p.order.stream().anyMatch(k -> k.startsWith("day:")), p.order.toString());
        }
    }

    @Test
    void manyRowsDoNotMakeItSlow() throws Exception {
        try (ListWorld w = new ListWorld().large(dir, 3000, 6)) {
            ProjectData d = w.t.ui.project.buildNow();
            DayBook b = DayBook.of(w.t.ui.project.store().dir());
            long t = System.nanoTime();
            b.note(d, ago(1, 18), true);
            long noted = (System.nanoTime() - t) / 1_000_000;
            for (int i = 0; i < 2000; i++) {
                var c = d.visibleRows().get(i).cell("A");
                c.status = c.status == AccStatus.DONE ? AccStatus.MISSING : AccStatus.DONE;
                c.at = ago(0, 0) + i;
                d.visibleRows().get(i).foundAt = 1L << 20;                              // long ago
            }
            var here = ListWorld.get(() -> new HereSheets(w.t.ui));
            ExportSpec s = ListWorld.get(() -> w.t.ui.exportPage.designs.state(ExportSpec.DAY).spec());
            ExportRunner.make(d, s, themythofcrawl.export.ExportEdits.NONE, ExportRunner.Extra.NONE.here(here), false);
            t = System.nanoTime();
            ExportRunner.Made m = ExportRunner.make(d, s, themythofcrawl.export.ExportEdits.NONE, ExportRunner.Extra.NONE.here(here), false);
            long made = (System.nanoTime() - t) / 1_000_000;
            assertEquals(2000, said(m, SheetDef.Type.DAY_RESULTS).size());
            assertTrue(noted < 4000 && made < 3000, "noted " + noted + " ms, made " + made + " ms");
        }
    }
}
