package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportNews;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.LastExports;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ExportWorld;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.SheetDef;

/** V_16.20 Q2 on the page "Xuất file", in the review and on the web. */
class V1620NewsPageTest {
    @TempDir
    Path dir;

    static void export(ExportDeskWorld x, String design) throws Exception {
        ExportDraft.State s = ListWorld.get(() -> x.ui.exportPage.designs.state(design));
        ProjectData d = x.ui.project.buildNow();
        var e = ExportFiles.extra(x.ui.project.store(), x.ui.project.sync(), List.of(), ListWorld.get(() -> new HereSheets(x.ui)));
        ExportFiles.Done r = ExportFiles.write(x.ui.project, x.ui.project.store(), s, d, e, ExportFiles.Target.USUAL);
        x.w.act(() -> x.ui.exportPage.designs.made(s, r));
        x.settle(x.ui.exportPage.form.desk);
    }

    private static List<String> menu(javax.swing.JPopupMenu m) {
        List<String> l = new ArrayList<>();
        for (java.awt.Component c : m.getComponents()) {
            if (c instanceof javax.swing.JMenuItem i) {
                l.add((i.isSelected() ? "* " : "") + i.getText());
            }
        }
        return l;
    }

    private static javax.swing.JMenuItem item(javax.swing.JPopupMenu m, int n) {
        return (javax.swing.JMenuItem) java.util.Arrays.stream(m.getComponents()).filter(c -> c instanceof javax.swing.JMenuItem).skip(n).findFirst().orElseThrow();
    }

    @Test
    void theRowSaysWhatIsNewAndSinceWhen() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            ExportForm f = p.form;
            x.w.act(() -> p.open("project"));
            x.w.act(p::show);
            x.w.act(() -> f.read(false));
            x.settle(f.desk);
            assertEquals("Lần sau xuất file này, bạn sẽ tô được phần mới so với lần này.", ListWorld.get(f.newsSays::getText));
            assertFalse(ListWorld.get(() -> f.newsRow.wanted(f.news)));
            assertFalse(ListWorld.get(() -> f.newsRow.wanted(f.since)));

            export(x, ExportSpec.TEAM);
            assertTrue(ListWorld.get(() -> f.newsRow.wanted(f.news)));
            assertTrue(ListWorld.get(f.newsSays::getText).startsWith("Tô màu dòng mới và ô đổi, thêm sheet Có gì mới. Lần trước: hôm nay "), ListWorld.get(f.newsSays::getText));
            assertFalse(ListWorld.get(() -> f.newsRow.wanted(f.since)));
            ExportWorld.sleep(x.ui.project.store(), 2);
            QaItem q = x.ask(x.api("GET", "/api/v1/cart"), "Câu mới hỏi hôm nay?", "", QaItem.Severity.LOW);
            x.w.read();

            x.w.act(() -> f.news.setSelected(false));
            x.w.act(() -> f.news.setOn(true, true));
            x.w.act(() -> f.read(true));
            x.settle(f.desk);
            assertTrue(ListWorld.get(f.desk::spec).news() && ListWorld.get(() -> f.newsRow.wanted(f.since)));
            ExportNews.Sum n = ListWorld.get(() -> f.desk.made().news());
            assertTrue(n.changed() > 0 && n.since() > 0, n.toString());
            assertEquals(ReviewPane.news(n), ListWorld.get(f.newsSays::getText).toLowerCase(java.util.Locale.ROOT));
            assertEquals(1, ListWorld.get(f.desk::tabs).stream().filter(t -> t.name().equals("Có gì mới")).count());
            assertFalse(ListWorld.get(() -> f.desk.tab().name()).equals("Có gì mới"), "the rows of the project are shown, not what is said about the file");

            // another file of before can be picked, and it is remembered while Burp is open
            export(x, ExportSpec.TEAM);
            List<String> m = menu(ListWorld.get(f::sinceMenu));
            assertEquals(3, m.size(), m.toString());
            assertTrue(m.get(0).equals("* Lần cuối trước hôm nay") && m.get(1).startsWith("Hôm nay "), m.toString());
            x.w.act(() -> item(f.sinceMenu(), 1).doClick(0));
            x.settle(f.desk);
            assertEquals("Không có gì đổi", ListWorld.get(f.newsSays::getText));
            assertTrue(menu(ListWorld.get(f::sinceMenu)).get(1).startsWith("* Hôm nay "));
            x.w.act(() -> item(f.sinceMenu(), 0).doClick(0));
            x.settle(f.desk);
            assertTrue(ListWorld.get(f.newsSays::getText).contains(" ô đổi"));

            // the other language has no file yet
            x.w.act(() -> f.desk.draft.look(s -> s.lang("en")));
            x.settle(f.desk);
            assertEquals("Lần sau xuất file này, bạn sẽ tô được phần mới so với lần này.", ListWorld.get(f.newsSays::getText));
            assertTrue(ListWorld.get(() -> f.newsRow.wanted(f.news)), "it can still be switched off");
            x.w.act(() -> f.news.setOn(false, true));
            x.settle(f.desk);
            assertFalse(ListWorld.get(f.desk::spec).news());
            assertFalse(q.id().isEmpty());
        }
    }

    @Test
    void theReviewColoursItAndCanShowOnlyThat() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            export(x, ExportSpec.TEAM_ASK);
            QaItem q = x.ask(x.api("GET", "/api/v1/orders/{id}"), "Câu mới hỏi hôm nay?", "", QaItem.Severity.LOW);
            QaItem old = x.w.t.engine.qaRows().stream().map(r -> r.item()).filter(i -> i.question().startsWith("Giỏ")).findFirst().orElseThrow();
            x.w.act(() -> x.w.t.engine.putQa(x.api("GET", "/api/v1/cart"), old.edit().answerText("Giữ 30 phút").done()));
            x.w.read();
            x.w.act(() -> x.ui.exportPage.designs.keep(new ExportDraft.State(x.ui.exportPage.designs.state(ExportSpec.TEAM_ASK).spec().news(true), themythofcrawl.export.ExportEdits.NONE), false));
            x.review(ExportSpec.TEAM_ASK);
            assertEquals(5, ListWorld.get(x.pane.table::shownRows));
            x.w.act(() -> x.pane.table.show(ReviewTable.Show.NEWS));
            assertEquals(2, ListWorld.get(x.pane.table::shownRows));
            assertEquals(Map.of(old.id(), "Giữ 30 phút"), Map.of(old.id(), old.edit().answerText("Giữ 30 phút").done().answer()));
            assertTrue(ListWorld.get(() -> x.pane.changes.text()).startsWith("So với lần trước: 1 dòng mới, "), ListWorld.get(() -> x.pane.changes.text()));
            ExportRunner.Look l = ListWorld.get(() -> x.desk.seen().look());
            assertTrue(l.keys().contains(q.id()) && l.last().keySet().stream().allMatch(k -> k.contains(old.id())), l.last().toString());

            // the sheet of its own comes with them, leads back, and is not one to change rows in
            x.w.act(() -> x.desk.show(x.desk.tabs().stream().filter(t -> t.name().equals("Có gì mới")).findFirst().orElseThrow()));
            x.settle();
            assertTrue(ListWorld.get(x.pane.table::shownRows) >= 2);
            BufferedImage im = new BufferedImage(1200, 600, BufferedImage.TYPE_INT_RGB);
            FakeTracking.edt(() -> {
                x.pane.panel.setSize(1200, 600);
                x.pane.panel.doLayout();
                x.pane.table.table.setSize(1100, 400);
                x.pane.table.table.paint(im.getGraphics());
            });
        }
    }

    /** 1,500 rows and six accounts: what is worked out after every change must not take longer because of it. */
    @Test
    @Speed
    void aLargeProjectIsComparedQuickly() throws Exception {
        try (ListWorld w = new ListWorld()) {
            w.large(dir, 1500, 6);
            w.read();
            ProjectData d = w.t.ui.project.buildNow();
            var store = w.t.ui.project.store();
            ExportSpec s = ExportSpec.team(d.config());
            ExportRunner.Extra x = ExportFiles.extra(store, null, List.of(), themythofcrawl.export.Given.Source.NONE);
            long t0 = System.nanoTime();
            themythofcrawl.export.ExportOut.write(store, d, s, themythofcrawl.export.ExportEdits.NONE, x, "a.xlsx", null, false, "An");
            long wrote = ms(t0);
            assertEquals(1, LastExports.of(store.dir()).list(s).size());
            long plain = Long.MAX_VALUE, with = Long.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                t0 = System.nanoTime();
                ExportRunner.make(d, s, themythofcrawl.export.ExportEdits.NONE, x, false);
                plain = Math.min(plain, ms(t0));
                t0 = System.nanoTime();
                ExportRunner.Made m = ExportRunner.make(d, s.news(true), themythofcrawl.export.ExportEdits.NONE, x, false);
                with = Math.min(with, ms(t0));
                assertTrue(m.news().nothing());
                assertEquals(1, m.tables().stream().filter(t -> t.type() == SheetDef.Type.NEWS).count());
            }
            if (System.getProperty("say") != null) {
                java.nio.file.Files.writeString(Path.of(System.getProperty("say")), "write " + wrote + ", without " + plain + ", with " + with + ", kept " + java.nio.file.Files.walk(store.dir().resolve(LastExports.DIR)).mapToLong(f -> f.toFile().length()).sum());
            }
            assertTrue(with < 3 * plain + 800, "without " + plain + " ms, with " + with + " ms");
        }
    }

    private static long ms(long from) {
        return (System.nanoTime() - from) / 1_000_000;
    }
}
