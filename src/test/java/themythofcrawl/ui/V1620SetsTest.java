package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportSet;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectWorkbook;

/** V_16.20: several files with one button, and pictures that lie beside the file. */
class V1620SetsTest {
    @TempDir
    Path dir;

    private static List<Path> files(Path in) throws Exception {
        try (var s = Files.walk(in)) {
            return s.filter(Files::isRegularFile).sorted().toList();
        }
    }

    private static Map<String, String> words(Path f) throws Exception {
        Map<String, String> m = new TreeMap<>();
        for (var s : Xlsx.readAll(f)) {
            m.put(s.name(), String.valueOf(s.rows()));
        }
        return m;
    }

    private static void pick(ServerWorld w, String set) throws Exception {
        MainPanel ui = w.t.ui;
        w.act(() -> {
            ui.exportPage.open("set:" + set);
            ui.exportPage.designs.read(() -> { });
        });
        w.idle();
        w.act(ui.exportPage::show);
    }

    private static List<String> notes(ServerWorld w) throws Exception {
        return ListWorld.get(() -> ListWorld.texts(w.t.ui.exportPage.sets.notes));
    }

    private static Path last(ServerWorld w) throws Exception {
        Path in = w.t.ui.project.store().dir().resolve("bao-cao").resolve(SetForm.FOLDER);
        try (var s = Files.list(in)) {
            return s.max(java.util.Comparator.comparing(p -> p.getFileName().toString().length() + p.getFileName().toString())).orElseThrow();
        }
    }

    @Test
    void eachReportIsAFileInOneNewFolderAndTheSameAsWhenItIsMadeAlone() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            MainPanel ui = w.t.ui;
            ExportPage p = ui.exportPage;
            FakeTracking.edt(() -> w.t.engine.putQa(w.t.engine.groups().get(0), QaItem.create(QaItem.Kind.QA, "Chặn ở đâu?", List.of(), "A", "An")));
            pick(w, ExportSet.EACH);
            assertEquals(ExportSet.EACH, ListWorld.get(() -> p.sets.set().id()));
            List<String> can = ListWorld.get(() -> p.sets.can().stream().map(ExportPage.Kind::design).toList());
            List<String> all = ExportSet.usual(ExportSet.EACH).designs(), without = all.stream().filter(d -> !can.contains(d)).toList();
            assertTrue(can.containsAll(List.of(ExportSpec.TEAM, ExportSpec.TEAM_ASK, ExportSpec.FILES, ExportSpec.ACCESS, ExportSpec.BUGS, ExportSpec.ROUND)), can.toString());
            assertTrue(without.contains(ExportSpec.PUSH), "nothing is on the push list: " + can);
            assertEquals("Xuất " + can.size() + " file", ListWorld.get(p.go::getText));
            assertTrue(ListWorld.get(p.go::isEnabled));
            w.act(() -> p.go.doClick(0));
            w.idle();
            assertEquals(List.of(), notes(w));
            Path to = last(w);
            assertTrue(to.getFileName().toString().startsWith("Mỗi_báo_cáo_một_file_"), to.toString());
            List<Path> l = files(to);
            assertEquals(can.size(), l.size(), l.toString());
            for (String d : can) {
                ExportDraft.State s = ListWorld.get(() -> p.designs.state(d));
                Path one = l.stream().filter(f -> f.getFileName().toString().startsWith(begins(ui, s.spec()))).findFirst().orElseThrow(() -> new AssertionError(d + " is not in " + l));
                HereSheets here = ListWorld.get(() -> new HereSheets(ui));
                var alone = ExportFiles.write(ui.project, ui.project.store(), s, ui.project.buildNow(), ExportFiles.extra(ui.project.store(), ui.project.sync(), List.of(), here),
                        new ExportFiles.Target("alone-" + d, dir.resolve("alone"), false));
                Map<String, String> a = words(alone.out().file()), b = words(one);
                assertEquals(a.keySet(), b.keySet(), d);
                a.keySet().stream().filter(n -> !n.equals("Nhật ký thay đổi") && !n.equals("Tổng quan")).forEach(n -> assertEquals(a.get(n), b.get(n), d + " / " + n));      // those say when
                assertTrue(ListWorld.get(() -> p.designs.get(d).used()) > 0, "it can be made again from the page");
            }
            w.act(() -> p.go.doClick(0));
            w.idle();
            assertTrue(!last(w).equals(to) && files(last(w)).size() == l.size() && files(to).equals(l), "another folder, the first one as it was: " + last(w));
        }
    }

    private static String begins(MainPanel ui, ExportSpec s) {
        return ExportOut.name(s, ui.project.config(), 0, ui.tracking.config().round());
    }

    @Test
    void theLanguageOfTheSetIsForItsFilesOnlyAndTheTicksAreKept() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            MainPanel ui = w.t.ui;
            ExportPage p = ui.exportPage;
            pick(w, ExportSet.INSIDE);
            assertEquals(List.of(ExportSpec.ALL), ListWorld.get(() -> p.sets.set().designs()));
            w.act(() -> {
                p.sets.table.flip("bugs");
                p.sets.table.flip("all");
                p.sets.lang.setSelectedIndex(2, true);
            });
            w.idle();
            assertEquals(List.of(ExportSpec.BUGS), ListWorld.get(() -> p.sets.set().designs()));
            ExportSet kept = new ExportStore(ui.project.store().dir()).sets().get(1);
            assertEquals(List.of(List.of(ExportSpec.BUGS), "en", false), List.of(kept.designs(), kept.lang(), kept.own()));
            Path own = dir.resolve("noi khac");
            w.act(() -> p.sets.place(own));
            w.act(() -> p.go.doClick(0));
            w.idle();
            List<Path> l = files(own);
            assertEquals(1, l.size(), l + " " + notes(w));
            assertEquals(List.of("Findings"), Xlsx.sheetNames(l.get(0)).stream().limit(1).toList(), "" + Xlsx.sheetNames(l.get(0)));
            assertEquals("vi", ListWorld.get(() -> p.designs.state(ExportSpec.BUGS).spec().lang()), "the design is not changed by it");
            w.act(() -> p.go.doClick(0));
            w.idle();
            assertEquals(2, files(own).size(), "a file that is there stays: " + files(own));

            // the user's own: a copy, another name, gone again
            ExportSet copy = kept.copy("Cho sếp");
            w.act(() -> p.designs.keep(copy));
            w.idle();
            assertTrue(ListWorld.get(() -> p.all().stream().anyMatch(k -> k.name().equals("Cho sếp") && k.brief().equals("1 file, English"))));
            assertEquals("Cho sếp 2", ListWorld.get(() -> p.designs.freeSet("cho sếp", "")).replace("cho", "Cho"));
            assertEquals(4, new ExportStore(ui.project.store().dir()).sets().size());
            w.act(() -> p.designs.remove(copy));
            w.act(() -> p.designs.keep(ExportSet.usual(ExportSet.INSIDE)));
            w.idle();
            assertEquals(ExportSet.usual(), new ExportStore(ui.project.store().dir()).sets());
            assertFalse(Files.readString(ui.project.store().dir().resolve(ExportStore.FILE)).contains("Nội bộ\""), "what is as it comes is not written down");
        }
    }

    /** One of them cannot be made: the others are there, and it is said which one and why. Stopped halfway: what is there is whole. */
    @Test
    void oneThatCannotBeMadeDoesNotStopTheOthers() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            MainPanel ui = w.t.ui;
            ExportPage p = ui.exportPage;
            pick(w, ExportSet.EACH);
            w.act(() -> {
                ExportDraft.State s = p.designs.state(ExportSpec.ACCESS);
                p.designs.keep(new ExportDraft.State(s.spec().sheets(s.spec().sheets().stream().map(x -> x.on(false)).toList()), s.edits()), false);
            });
            w.idle();
            int n = ListWorld.get(() -> p.sets.can().size());
            w.act(() -> p.go.doClick(0));
            w.idle();
            assertEquals(n - 1, files(last(w)).size());
            assertTrue(notes(w).toString().contains("Phân quyền: Chưa chọn sheet nào"), notes(w).toString());
            assertTrue(notes(w).contains("Xem mẫu này"), notes(w).toString());

            FakeTracking.edt(() -> {
                p.go.doClick(0);
                assertTrue(p.sets.running() && !p.go.isEnabled() && p.go.getText().equals("Đang xuất"));
                p.sets.stop();
            });
            w.idle();
            assertTrue(notes(w).toString().contains("Đã dừng, còn "), notes(w).toString());
            assertFalse(ListWorld.get(p.sets::running));
            assertTrue(ListWorld.get(p.go::isEnabled));
            for (Path f : Files.exists(last(w)) ? files(last(w)) : List.<Path>of()) {
                assertTrue(f.toString().endsWith(".xlsx") && !Xlsx.sheetNames(f).isEmpty(), f.toString());
            }
        }
    }

    @Test
    void aSetFromAnotherVersionOrADesignThatIsGone() throws Exception {
        Files.writeString(dir.resolve(ExportStore.FILE), """
                {"designs": [], "sets": [{"id": "bo-1", "name": "Cũ", "lang": "fr", "designs": ["loi", "mau-gone", "loi", ""]}, {"id": "", "name": "x"}, 5, {"id": "bo-2"},
                 {"id": "bo-noi-bo", "name": "Nội bộ", "designs": ["loi"], "own": true}]}
                """, StandardCharsets.UTF_8);
        ExportStore s = new ExportStore(dir);
        List<ExportSet> l = s.sets();
        assertEquals("", s.broken());
        assertEquals(4, l.size(), l.toString());
        assertEquals(new ExportSet("bo-1", "Cũ", "", List.of("loi", "mau-gone"), true), l.get(3));
        assertFalse(l.get(1).own(), "one from the start cannot be deleted, whatever the file says");
        ProjectConfig cfg = new ProjectConfig();
        s.put(ExportSpec.team(cfg).lang("en"), themythofcrawl.export.ExportEdits.NONE, false, cfg);
        assertEquals(l, new ExportStore(dir).sets(), "designs and sets are kept beside each other");
        s.removeSet("bo-1");
        ExportStore again = new ExportStore(dir);
        assertEquals(3, again.sets().size());
        assertEquals("en", again.get(ExportSpec.TEAM, cfg).spec().lang());
    }

    /** Without a shared folder of the team the pictures lie beside the file, and every link leads to one. */
    @Test
    void picturesBesideTheFile() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            MainPanel ui = x.ui;
            for (String design : List.of(ExportSpec.TEAM_ASK, ExportSpec.TEAM, ExportSpec.ALL)) {
                ExportDraft.State usual = ListWorld.get(() -> ui.exportPage.designs.state(design));
                ExportDraft.State s = new ExportDraft.State(usual.spec().pictures(ProjectWorkbook.Pictures.LINK, 320), usual.edits());
                HereSheets here = ListWorld.get(() -> new HereSheets(ui));
                Path to = dir.resolve("ra-" + design);
                var extra = ExportFiles.extra(ui.project.store(), ui.project.sync(), List.of(), here);
                Path f = ExportFiles.write(ui.project, ui.project.store(), s, ui.project.buildNow(), extra, new ExportFiles.Target("", to, false)).out().file();
                List<Path> pics = files(to.resolve(themythofcrawl.export.ExportRunner.BESIDE));
                assertEquals(3, pics.size(), design + pics);
                String xml = ExportSheets.formulas(f);
                List<String> links = new ArrayList<>();
                var m = java.util.regex.Pattern.compile("HYPERLINK\\(\"([^\"]*)\"").matcher(xml.replace("&quot;", "\""));
                while (m.find()) {
                    links.add(m.group(1));
                }
                assertTrue(links.size() >= 3, design + links);
                for (String at : links) {
                    assertTrue(Files.isRegularFile(f.getParent().resolve(at)), at);
                }
                for (Path pic : pics) {
                    assertTrue(javax.imageio.ImageIO.read(pic.toFile()).getWidth() == 640, pic.toString());
                }
                assertTrue(ExportSheets.entries(f).stream().noneMatch(e -> e.contains("media")), "no picture in the file itself");
                ExportFiles.write(ui.project, ui.project.store(), s, ui.project.buildNow(), extra, new ExportFiles.Target("", to, false));
                assertEquals(3, files(to.resolve(themythofcrawl.export.ExportRunner.BESIDE)).size(), "the same pictures, once");
            }
        }
    }

    /** What stands inside an .xlsx. */
    private static final class ExportSheets {
        static List<String> entries(Path f) throws Exception {
            try (var z = new java.util.zip.ZipFile(f.toFile())) {
                return z.stream().map(java.util.zip.ZipEntry::getName).toList();
            }
        }

        static String formulas(Path f) throws Exception {
            StringBuilder b = new StringBuilder();
            try (var z = new java.util.zip.ZipFile(f.toFile())) {
                for (var e : z.stream().filter(k -> k.getName().startsWith("xl/worksheets/sheet")).toList()) {
                    b.append(new String(z.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8));
                }
            }
            return b.toString();
        }
    }
}
