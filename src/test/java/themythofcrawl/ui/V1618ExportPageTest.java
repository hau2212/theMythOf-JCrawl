package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectWorkbook;

/** V_16.18: the page "Xuất file" for the files of the project: what is picked, what it will look like, and the files themselves. */
class V1618ExportPageTest {
    @TempDir
    Path dir;

    private static void open(ExportDeskWorld x, String kind) throws Exception {
        x.w.act(() -> x.ui.exportPage.open(kind));
        x.w.act(x.ui.exportPage::show);
        for (int i = 0; i < 500 && !ListWorld.get(x.ui.clientPage::ready); i++) {
            Thread.sleep(10);
        }
        x.w.act(() -> {
            x.ui.exportPage.show();                                 // on the screen the page shows itself again once the rounds that went out are read
            if (!x.ui.exportPage.picked().design().isEmpty()) {
                x.ui.exportPage.form.read(false);                   // and reads the rows
            }
        });
        x.settle(x.ui.exportPage.form.desk);
    }

    private static void act(ExportDeskWorld x, Runnable r) throws Exception {
        x.w.act(r);
        x.settle(x.ui.exportPage.form.desk);
    }

    private static List<String> names(Path f) throws Exception {
        try (var s = Files.list(f)) {
            return s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".xlsx")).sorted().toList();
        }
    }

    @Test
    void whatIsPickedOnThePageStaysWithThatFile() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            ExportForm f = p.form;
            open(x, "project");
            assertEquals(List.of("A", "B"), ListWorld.get(() -> f.accounts.items().stream().map(TickLine.Item::id).toList()));
            assertTrue(ListWorld.get(() -> f.size.text()).contains("22 dòng"), f.size.text());
            assertTrue(ListWorld.get(() -> f.safe.text()).startsWith("Không thấy token"));
            act(x, () -> f.accounts.box("B").doClick(0));
            assertEquals(List.of("A"), f.desk.spec().letters());
            assertFalse(ListWorld.get(() -> f.table.headings()).stream().anyMatch(h -> h.startsWith("B")), "the preview follows");
            act(x, () -> f.accounts.box("A").doClick(0));
            assertEquals(List.of("A"), f.desk.spec().letters(), "a file of nobody's results is no file");
            assertTrue(ListWorld.get(() -> f.accounts.box("A").isSelected()));
            act(x, () -> f.lang.setSelectedIndex(1, true));
            assertEquals("en", f.desk.spec().lang());
            act(x, () -> f.desk.draft.look(s -> s.pictures(ProjectWorkbook.Pictures.NONE, s.px())));
            open(x, "qa-client");
            assertEquals("vi", f.desk.spec().lang(), "each file has its own choice");
            open(x, "project");
            assertEquals(List.of("en", "A", "NONE"), List.of(f.desk.spec().lang(), f.desk.spec().letters().get(0), f.desk.spec().pictures().name()));
            ExportSpec disk = new ExportStore(x.ui.project.store().dir()).get(ExportSpec.TEAM, x.ui.project.config()).spec();
            assertEquals(f.desk.spec(), disk, "and it is on disk");
            act(x, () -> f.accounts.box("B").doClick(0));
            assertTrue(f.desk.spec().letters().isEmpty(), "all = whoever comes later, too");
        }
    }

    @Test
    void theClientGetsTheQuestionsThatHaveNotGoneYetAndNeverWithoutALook() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            open(x, "qa-client");
            assertEquals(4, ListWorld.get(() -> p.form.table.shownRows()));
            assertTrue(p.go.isEnabled());
            for (String kind : List.of("qa-client", "client")) {
                open(x, kind);
                assertFalse(ListWorld.get(() -> tool(p.quick)), "no quick way for " + kind);
            }
            open(x, "project");
            assertTrue(ListWorld.get(() -> tool(p.quick)));
            open(x, "text");
            assertFalse(ListWorld.get(() -> tool(p.go)), "a file that is not of the project has its own button");
            open(x, "qa-client");
            var s = ListWorld.get(() -> p.form.desk.draft.state());
            ExportFiles.Done d = ExportFiles.write(x.ui.project, x.ui.project.store(), s, x.ui.project.buildNow(), ExportFiles.extra(x.ui.project.store(), x.ui.project.sync(), p.form.only(), themythofcrawl.export.Given.Source.NONE), ExportFiles.Target.USUAL);
            x.w.act(() -> p.designs.made(s, d));
            x.w.read();
            open(x, "qa-client");
            assertEquals(0, ListWorld.get(() -> p.form.table.shownRows()));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.form.panel)).contains("Không còn câu nào chưa gửi"), ListWorld.get(() -> ListWorld.texts(p.form.panel)).toString());
            assertFalse(p.go.isEnabled());
            assertTrue(p.go.getToolTipText().contains("Không còn câu nào"), p.go.getToolTipText());
            assertTrue(ListWorld.get(() -> p.form.name.getText()).endsWith("vong2.xlsx"), "the next one: " + p.form.name.getText());
        }
    }

    /** It stands in the bar for this file, whatever the width. */
    private static boolean tool(java.awt.Component c) {
        return ((themythofcrawl.ui.kit.OneRow) c.getParent()).wanted(c);
    }

    @Test
    void theSameFileAgainIsANewFileWithTheNumbersOfNow() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            open(x, "project");
            assertFalse(p.quick.isEnabled(), "there was no last time");
            String row = x.ui.project.buildNow().rows().get(0).id;
            act(x, () -> {
                p.form.desk.draft.edit(e -> e.drop(List.of(row)));
                p.designs.keep(p.form.desk.draft.state(), true);
            });
            assertTrue(p.quick.isEnabled());
            assertTrue(p.quick.getToolTipText().contains("Lần trước"), p.quick.getToolTipText());
            Path in = x.ui.project.store().reportsDir("noi-bo");
            for (int i = 0; i < 3; i++) {
                act(x, p::quick);
            }
            List<String> l = names(in);
            assertEquals(3, l.size(), l.toString());
            assertTrue(l.stream().anyMatch(n -> n.endsWith("_2.xlsx")) && l.stream().anyMatch(n -> n.endsWith("_3.xlsx")), l.toString());
            var sheet = Xlsx.readAll(in.resolve(l.get(0))).stream().filter(k -> k.name().equals("Tổng hợp")).findFirst().orElseThrow();
            assertTrue(sheet.rows().stream().noneMatch(r -> r.stream().anyMatch(c -> "/api/v1/login".equals(String.valueOf(c)))), "what was left out stays out");
            assertEquals(3, ListWorld.get(() -> p.recent().size()));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.panel)).stream().filter("Xuất lại"::equals).count() == 3, ListWorld.get(() -> ListWorld.texts(p.panel)).toString());
        }
    }

    @Test
    void aNameAFolderAndOneFileForEachAccount() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            ExportForm f = p.form;
            open(x, "project");
            Path to = Files.createDirectories(dir.resolve("noi khac"));
            x.ui.uiPrefs.set("tmoc.export.kind", "project");
            act(x, () -> f.name.setText("Báo cáo: tuần/1"));
            act(x, () -> f.each.setOn(true, true));
            assertTrue(f.target().each());
            String key = "tmoc.export.to." + Integer.toHexString(x.ui.project.store().dir().toAbsolutePath().normalize().toString().hashCode()) + ".noi-bo";
            x.ui.uiPrefs.set(key, "Báo cáo: tuần/1\t" + to + "\t1");
            open(x, "qa");
            assertFalse(f.target().each(), "the place is one of this file only");
            open(x, "project");
            assertEquals(to, f.target().dir());
            act(x, () -> p.designs.keep(f.desk.draft.state(), true));
            act(x, p::quick);
            List<String> l = names(to);
            assertEquals(2, l.size(), l.toString());
            assertTrue(l.stream().allMatch(n -> n.startsWith("Báo cáo")) && l.stream().noneMatch(n -> n.contains(":") || n.contains("/")), l.toString());
            act(x, p::quick);
            assertEquals(4, names(to).size(), "nothing is written over");
            x.ui.uiPrefs.set(key, "\0\t\0\t1");
            assertEquals(ExportFiles.Target.USUAL, ListWorld.get(() -> f.kept(ExportSpec.TEAM)).dir() == null ? ExportFiles.Target.USUAL : null, "a folder this system cannot read");
        }
    }

    @Test
    void anotherWorkspaceTakesNothingOfTheOneBefore() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            open(x, "project");
            act(x, () -> p.form.desk.draft.edit(e -> e.drop(List.of("gì đó"))));
            Path first = x.ui.project.store().dir();
            assertTrue(ListWorld.get(() -> p.form.table.shownRows()) > 0);
            x.w.act(() -> {
                x.w.t.engine.open(new themythofcrawl.app.MemoryStorage());
                x.ui.project.workspaceChanged();
                p.follow();
            });
            assertFalse(ListWorld.get(p.designs::here));
            assertEquals(0, ListWorld.get(() -> p.form.table.shownRows()), "no row of the other one");
            assertTrue(ListWorld.get(() -> p.recent()).isEmpty());
            x.w.act(() -> List.of("project", "qa", "qa-client", "client", "bugs").forEach(p::open));      // nothing on disk: each page of it can still be looked at
            assertFalse(ListWorld.get(() -> tool(p.go) && p.go.isEnabled()));
            assertEquals(1, new ExportStore(first).get(ExportSpec.TEAM, new themythofcrawl.project.ProjectConfig()).edits().dropped().size(), "it is still where it belongs");
        }
    }

    @Test
    void somethingBrokenOnDiskIsPutAsideAndSaid() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            Path f = x.ui.project.store().dir().resolve(ExportStore.FILE);
            Files.writeString(f, "{ hỏng");
            x.w.act(() -> {
                x.w.t.engine.open(new themythofcrawl.app.MemoryStorage());
                x.ui.project.workspaceChanged();
                x.ui.exportPage.follow();
            });
            ExportStore s = new ExportStore(f.getParent());
            assertEquals(ExportStore.usual(new themythofcrawl.project.ProjectConfig()), s.all(new themythofcrawl.project.ProjectConfig()).stream().map(ExportStore.Kept::spec).toList(), "those that come with JCrawl are there");
            assertTrue(s.broken().startsWith("mau-xuat.hong-"), s.broken());
            assertEquals("{ hỏng", Files.readString(f.resolveSibling(s.broken())), "nothing of the user's is lost");
        }
    }

    @Test
    void aBigProjectNeverHoldsTheScreen() throws Exception {
        try (ListWorld w = new ListWorld().large(dir, 6000, 3)) {
            MainPanel ui = w.t.ui;
            ExportPage p = ui.exportPage;
            AtomicLong worst = new AtomicLong();
            boolean[] stop = {false};
            Thread watch = new Thread(() -> {
                while (!stop[0]) {
                    long at = System.nanoTime();
                    try {
                        javax.swing.SwingUtilities.invokeAndWait(() -> { });
                        worst.accumulateAndGet((System.nanoTime() - at) / 1_000_000, Math::max);
                        Thread.sleep(3);
                    } catch (InterruptedException | java.lang.reflect.InvocationTargetException e) {
                        return;
                    }
                }
            }, "watch");
            w.act(p::reload);
            w.act(() -> {
                p.open("project");                                  // everything is loaded once
                p.form.read(false);
            });
            until(w, p.form.desk);
            watch.start();
            for (int i = 0; i < 6; i++) {
                int k = i;
                FakeTracking.edt(() -> {
                    switch (k) {
                        case 0 -> p.form.desk.draft.look(s -> s.lang("en"));
                        case 1 -> p.form.desk.draft.edit(e -> e.cell(p.form.desk.seen().look().keys().get(10), Columns.NOTE, "", "ghi chú"));
                        case 2 -> p.form.desk.show("diff");
                        case 3 -> p.form.desk.draft.look(s -> s.letters(List.of("A")));
                        case 4 -> p.form.table.search("orders 77");
                        default -> p.form.desk.draft.undo();
                    }
                });
                until(w, p.form.desk);
            }
            stop[0] = true;
            watch.join();
            assertTrue(worst.get() < 400, "the screen stood still for " + worst.get() + " ms");
            assertTrue(ExportEdits.NONE.none());
        }
    }

    private static void until(ListWorld w, ExportDesk d) throws Exception {
        long end = System.currentTimeMillis() + 40_000;
        while (!ListWorld.get(d::current)) {
            Thread.sleep(10);
            assertTrue(System.currentTimeMillis() < end, "still working: " + ListWorld.get(d::wrong));
        }
    }
}
