package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;

/** V_16.18 (Q7): files are made and read away from the window: it answers all the time, however big the project is. */
class V1618BackgroundTest {
    @TempDir
    Path dir;

    /** How long the window did not answer while something ran, at worst, in ms. */
    private static long blocked(ListWorld w, Runnable click) throws Exception {
        AtomicBoolean stop = new AtomicBoolean();
        AtomicLong worst = new AtomicLong();
        Thread t = new Thread(() -> {
            while (!stop.get()) {
                long a = System.nanoTime();
                try {
                    SwingUtilities.invokeAndWait(() -> { });
                    worst.accumulateAndGet((System.nanoTime() - a) / 1_000_000, Math::max);
                    Thread.sleep(2);
                } catch (Exception e) {
                    return;
                }
            }
        }, "test-pulse");
        t.start();
        Thread.sleep(20);
        SwingUtilities.invokeLater(click);
        Thread.sleep(20);
        w.idle();
        stop.set(true);
        t.join();
        return worst.get();
    }

    /** With -Dso=file the numbers are kept there. */
    static void say(String s) throws Exception {
        if (System.getProperty("so") != null) {
            Files.writeString(Path.of(System.getProperty("so")), s + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        }
    }

    private static BugMark bug(int i) {
        return BugMark.create(BugMark.Type.values()[i % BugMark.Type.values().length], BugMark.Severity.values()[i % BugMark.Severity.values().length], BugMark.Status.values()[0], "Nhân viên", "lỗi thử " + i, "An");
    }

    @Test
    void theWindowAnswersWhileFilesAreMade() throws Exception {
        try (ListWorld w = new ListWorld().large(dir, 9000, 3)) {
            MainPanel ui = w.t.ui;
            List<ApiGroup> gs = w.t.engine.groups();
            assertTrue(gs.size() >= 2900, "" + gs.size());
            for (int i = 0; i < gs.size(); i += 5) {
                w.t.engine.putBug(gs.get(i), bug(i));
            }
            File out = Files.createDirectories(dir.resolve("ra")).toFile();
            w.act(() -> ui.matrix.rebuild());
            Map<String, Runnable> all = new LinkedHashMap<>();
            all.put("api.xlsx", () -> ui.exportPage.export("api-va-file-chuan", new File(out, "api.xlsx")));
            all.put("vai.json", () -> ui.exportMatrix(new File(out, "vai.json")));
            all.put("chu.md", () -> ui.exportHistory(new File(out, "chu.md")));
            all.put("quyen.xlsx", () -> ui.exportPage.export("phan-quyen", new File(out, "quyen.xlsx")));
            all.put("loi.xlsx", () -> ui.exportPage.export("loi", new File(out, "loi.xlsx")));
            var old = w.t.engine.inventoryCatalog();
            all.put("cu.xlsx", () -> ui.put(new File(out, "cu.xlsx"), () -> old.exportFinalColoredXlsx(w.t.engine), "cu.xlsx"));
            all.put("nhom.xlsx", () -> ui.put(new File(out, "nhom.xlsx"), () -> themythofcrawl.collab.TeamWorkbook.export(w.t.engine), "nhom.xlsx"));
            all.put("danh-sach.xlsx", () -> ui.put(new File(out, "danh-sach.xlsx"), () -> themythofcrawl.project.ListMembers.asFile(ui.project.data()), "danh-sach.xlsx"));
            Map<String, Long> took = new LinkedHashMap<>();
            for (Map.Entry<String, Runnable> x : all.entrySet()) {
                long a = System.nanoTime();
                took.put(x.getKey(), blocked(w, x.getValue()));
                say(x.getKey() + " blocked " + took.get(x.getKey()) + " ms of " + (System.nanoTime() - a) / 1_000_000);
                assertTrue(new File(out, x.getKey()).length() > 1000, x.getKey());
            }
            assertEquals(gs.size() / 5 + (gs.size() % 5 == 0 ? 0 : 1) + 1, Xlsx.read(new File(out, "loi.xlsx").toPath(), 0).rows().size());
            took.forEach((k, ms) -> assertTrue(ms < 250, k + " held the window for " + ms + " ms"));
        }
    }

    /** Here the message box cannot open. */
    @Test
    @themythofcrawl.NoHiddenErrors.Expected
    void aFileIsWholeOrAsItWasBefore() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            Path f = Files.writeString(dir.resolve("co san.xlsx"), "bản trước");
            w.act(() -> w.t.ui.put(f.toFile(), () -> {
                throw new java.io.IOException("hết chỗ");
            }, "x"));
            assertEquals("bản trước", Files.readString(f));
            w.act(() -> w.t.ui.put(f.toFile(), () -> {
                throw new OutOfMemoryError("thử");
            }, "x"));
            assertEquals("bản trước", Files.readString(f));
            Path folder = Files.createDirectories(dir.resolve("la thu muc.xlsx").resolve("x")).getParent();      // cannot be replaced, as a file that is open in Excel
            w.act(() -> w.t.ui.put(folder.toFile(), () -> new byte[] {1}, "x"));
            assertTrue(Files.isDirectory(folder));
            byte[] b = {1, 2, 3};
            w.act(() -> w.t.ui.put(f.toFile(), () -> b, "x"));
            assertArrayEquals(b, Files.readAllBytes(f));
            try (Stream<Path> s = Files.list(dir)) {
                assertFalse(s.anyMatch(p -> p.toString().endsWith(".tmp")), "nothing half written stays behind");
            }
            List<String> known = List.of(w.t.ui.uiPrefs.get("tmoc.export.files").split("\n"));
            assertEquals(List.of(f.toAbsolutePath().toString()), known, "only what was written is on the list");
        }
    }

    /** The file of a round gets a number: the one from this morning may have notes in it. */
    @Test
    void aRoundNeverReplacesTheFileOfThisMorning() throws Exception {
        Path a = themythofcrawl.export.ExportOut.free(dir, "Round_3_2026-12-24", ".xlsx");
        assertEquals("Round_3_2026-12-24.xlsx", a.getFileName().toString());
        Files.writeString(a, "x");
        assertEquals("Round_3_2026-12-24_2.xlsx", themythofcrawl.export.ExportOut.free(dir, "Round_3_2026-12-24", ".xlsx").getFileName().toString());
        try (ServerWorld w = new ServerWorld().open(dir)) {
            ProjectService ps = w.t.ui.project;
            for (int i = 0; i < 2; i++) {
                var s = ListWorld.get(() -> w.t.ui.exportPage.designs.state(themythofcrawl.export.ExportSpec.ROUND));
                HereSheets here = ListWorld.get(() -> new HereSheets(w.t.ui));
                ExportFiles.write(ps, ps.store(), s, ps.buildNow(), ExportFiles.extra(ps.store(), ps.sync(), List.of(), here), ExportFiles.Target.USUAL);
            }
            try (Stream<Path> s = Files.list(ps.store().folder("bao-cao", "server"))) {
                assertEquals(2, s.filter(p -> p.getFileName().toString().matches("Round_3_.*\\.xlsx")).count());
            }
        }
    }
}
