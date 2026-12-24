package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;

/** V_16.17: the page "Xuất file": every file JCrawl can make in one list, and the files that were made. */
class V1617ExportPageTest {
    @TempDir
    Path dir;

    private static ExportPage page(ListWorld w) {
        return w.t.ui.exportPage;
    }

    private static String card(ListWorld w) throws Exception {
        return String.join(" | ", ListWorld.get(() -> ListWorld.texts(page(w).card)));
    }

    @Test
    void everyKindOfFileSaysWhatIsInItAndWhoReadsIt() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ExportPage p = page(w);
            w.act(p::reload);
            Set<String> ids = new HashSet<>(), names = new HashSet<>();
            for (ExportPage.Kind k : p.kinds) {
                assertTrue(ids.add(k.id()) && names.add(k.name()), k.name() + " is there twice");
                assertFalse(k.what().isBlank() || k.holds().isEmpty() || k.button().isBlank(), k.name());
                w.act(() -> {
                    p.pick(k.id());
                    p.show();
                });
                assertFalse(k.brief().isBlank(), k.name());
                if (!k.design().isEmpty()) {                        // V_16.18: a file of the project shows itself instead, see V1618ExportPageTest
                    assertEquals(k.design(), ListWorld.get(() -> p.form.id()));
                    assertTrue(ListWorld.get(() -> p.form.panel.isVisible() && !p.card.getParent().getParent().getParent().isVisible()), k.name());
                    continue;
                }
                String s = card(w);
                assertTrue(s.contains(k.what()) && s.contains(k.button()), s);
                String no = ListWorld.get(() -> k.no().get());
                assertEquals(no.isEmpty(), ListWorld.get(() -> V1617OverviewTest.button(p.card, k.button()).isEnabled()), k.name() + ": " + no);
                if (!no.isEmpty()) {
                    assertTrue(s.contains(no), "a grey button says why: " + s);
                }
            }
            for (ExportPage.Kind k : p.kinds) {                    // "nothing of ours goes to the customer" is said where it matters
                if (k.group().equals("Gửi khách")) {
                    assertTrue(k.holds().stream().anyMatch(h -> h.startsWith("Không có ")), k.name());
                }
            }
        }
    }

    @Test
    void theHeadingsAreNotPickedAndTheLastKindIsRemembered() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ExportPage p = page(w);
            for (int i = 0; i < p.model.size(); i++) {
                int at = i;
                w.act(() -> p.list.setSelectedIndex(at));
                assertTrue(ListWorld.get(() -> p.list.getSelectedValue()) instanceof ExportPage.Kind, "row " + i);
            }
            w.act(() -> p.pick("bugs"));
            assertEquals("bugs", w.t.ui.uiPrefs.get("tmoc.export.kind"));
        }
    }

    @Test
    void theFilesMadeAreListedNewestFirstWithoutWhatIsNotTheUsers() throws Exception {
        Path in = Files.createDirectories(dir.resolve("bao-cao")), sent = Files.createDirectories(in.resolve("khach-hang/vong-1/" + themythofcrawl.project.ClientRound.ORIGINAL));
        Path old = Files.write(in.resolve("cu.xlsx"), new byte[10]), fresh = Files.write(in.resolve("khach-hang/vong-1/moi.xlsx"), new byte[2048]), away = Files.write(dir.resolve("noi-khac.json"), new byte[1]);
        Files.write(sent.resolve("goc.xlsx"), new byte[1]);
        Files.write(in.resolve("~$cu.xlsx"), new byte[1]);
        Files.write(in.resolve("anh.png"), new byte[1]);
        Files.setLastModifiedTime(old, FileTime.fromMillis(1_000_000));
        Files.setLastModifiedTime(away, FileTime.fromMillis(2_000_000));
        Files.setLastModifiedTime(fresh, FileTime.fromMillis(3_000_000));
        List<ExportPage.Made> l = ExportPage.made(in, List.of(away.toString(), dir.resolve("da-xoa.xlsx").toString(), old.toString()));
        assertEquals(List.of("moi.xlsx", "noi-khac.json", "cu.xlsx"), l.stream().map(m -> m.file().getFileName().toString()).toList(), "each file once");
        assertTrue(ExportPage.made(null, List.of("\0hỏng")).isEmpty(), "a remembered name this system can not read");
        assertTrue(ExportPage.made(dir.resolve("khong-co"), List.of()).isEmpty());
    }

    @Test
    void aWrittenFileIsOnTheListAndAFailureIsSaid() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            File to = dir.resolve("ra ngoai.json").toFile();
            w.act(() -> w.t.ui.put(to, () -> "{}".getBytes(StandardCharsets.UTF_8), to.getName()));
            w.act(() -> page(w).reload());
            assertEquals("{}", Files.readString(to.toPath()));
            assertEquals("ra ngoai.json", ListWorld.get(() -> page(w).recent().get(0).file().getFileName().toString()));
            assertTrue(w.t.ui.uiPrefs.get("tmoc.export.files").contains(to.getAbsolutePath()));
            for (int i = 0; i < 40; i++) {                        // what is remembered does not grow for ever
                File f = dir.resolve("f" + i + ".json").toFile();
                w.act(() -> page(w).wrote(f));
            }
            assertTrue(w.t.ui.uiPrefs.get("tmoc.export.files").split("\n").length <= 30);
        }
    }

    @Test
    void theWorkbookOfTheOpenAccountIsWholeWhenItIsWrittenAwayFromTheScreen() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            var e = w.t.engine;
            var sheets = ListWorld.get(() -> themythofcrawl.export.Reports.sheets(e.groups(), e.targets(), e.config().copyFormat, e.config().excelPositionCopyFormat, g -> e.copyLabel(g, false),
                    e.hits(), e.book(), e.numbers()::of));
            ListWorld.cap(e, ListWorld.PROD, "GET", "/api/v1/later", 200);                  // something new while it is being written
            e.awaitCaptures();
            byte[] x = Xlsx.write(sheets);
            Path f = Files.write(dir.resolve("ca.xlsx"), x);
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < sheets.size(); i++) {
                all.append(Xlsx.read(f, i));
            }
            assertTrue(all.indexOf("/api/v1/orders/88/invoice") > 0);
            assertEquals(-1, all.indexOf("/api/v1/later"), "one moment, not two");
        }
    }
}
