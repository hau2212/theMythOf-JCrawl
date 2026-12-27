package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportSet;
import themythofcrawl.export.ExportSpec;

/** V_16.20 "Nhiều file một lần" with files for the client: every one of them is looked through before there is one. */
class V1620SetsDialogTest {
    @TempDir
    Path dir;

    @BeforeEach
    void aScreenIsNeeded() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
    }

    @AfterEach
    void nothingStaysOpen() throws Exception {
        if (!GraphicsEnvironment.isHeadless()) {
            FakeTracking.edt(() -> {
                for (Window w : Window.getWindows()) {
                    w.dispose();
                }
            });
        }
    }

    private static ReviewDialog next(ExportDeskWorld x, ReviewDialog before) throws Exception {
        for (int i = 0; i < 800; i++) {
            ReviewDialog r = ListWorld.get(() -> x.ui.exportPage.review);
            if (r != null && r != before) {
                x.settle(r.desk);
                return r;
            }
            Thread.sleep(10);
        }
        return null;
    }

    private static List<String> names(Path in) throws Exception {
        try (var s = Files.walk(in)) {
            return s.filter(Files::isRegularFile).map(f -> f.getFileName().toString().replaceAll("_\\d{8}", "")).sorted().toList();
        }
    }

    @Test
    void theFilesForTheClientAreLookedThroughOneAfterTheOther() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            x.w.act(() -> p.open("set:" + ExportSet.WEEKLY));
            for (int i = 0; i < 500 && !ListWorld.get(x.ui.clientPage::ready); i++) {
                Thread.sleep(10);
            }
            Path to = dir.resolve("gui di");
            x.w.act(() -> {
                p.designs.keep(p.designs.set(ExportSet.WEEKLY).designs(List.of(ExportSpec.ASK, ExportSpec.REPORT, ExportSpec.TEAM_ASK)));
                p.sets.place(to);
                p.show();
            });
            assertEquals("Xuất 3 file", ListWorld.get(p.go::getText));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.sets.panel)).toString().contains("mở cửa sổ duyệt sau khi các file khác xong"));
            FakeTracking.edt(() -> p.go.doClick(0));
            ReviewDialog one = next(x, null);
            assertNotNull(one);
            assertEquals(ExportSpec.ASK, one.desk.spec().id());
            assertEquals("en", one.desk.spec().lang(), "the language of the set");
            assertEquals(List.of("HoiDap_noi_bo"), names(to).stream().map(n -> n.substring(0, 13)).toList(), "those for the team are there first");
            FakeTracking.edt(() -> one.go.doClick(0));
            ReviewDialog two = next(x, one);
            assertNotNull(two);
            assertEquals(ExportSpec.REPORT, two.desk.spec().id());
            FakeTracking.edt(() -> two.f.close());
            for (int i = 0; i < 300 && ListWorld.get(() -> p.review != null); i++) {
                Thread.sleep(10);
            }
            x.w.idle();
            assertNull(ListWorld.get(() -> p.review));
            assertTrue(ListWorld.get(() -> ListWorld.texts(p.sets.notes)).toString().contains("Chưa có file gửi khách"), "" + ListWorld.get(() -> ListWorld.texts(p.sets.notes)));
            List<String> l = names(to);
            assertEquals(2, l.size(), l.toString());
            Path file;
            try (var s = Files.list(to)) {
                file = s.filter(f -> f.getFileName().toString().startsWith("Questions_")).findFirst().orElseThrow(() -> new AssertionError(l));
            }
            assertTrue(Xlsx.sheetNames(file).contains("Questions"), "" + Xlsx.sheetNames(file));
            assertEquals("vi", ListWorld.get(() -> p.designs.state(ExportSpec.ASK).spec().lang()), "the design goes on in its own language");
            assertEquals(1, x.ui.clientPage.next() - 1, "one round, with its copy in the folder of the set");
        }
    }

    /** V_16.23: what went to the client is read again every minute; a file is not left out because the button was pressed just then. */
    @Test
    void noFileIsLeftOutWhileTheRoundsAreReadAgain() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            ExportPage p = x.ui.exportPage;
            x.w.act(() -> p.open("set:" + ExportSet.WEEKLY));
            for (int i = 0; i < 500 && !ListWorld.get(x.ui.clientPage::ready); i++) {
                Thread.sleep(10);
            }
            x.w.act(() -> {
                p.designs.keep(p.designs.set(ExportSet.WEEKLY).designs(List.of(ExportSpec.ASK, ExportSpec.REPORT)));
                p.show();
            });
            FakeTracking.edt(() -> {
                x.ui.clientPage.read();
                p.show();
                assertEquals("Duyệt và xuất 2 file...", p.go.getText());
                p.go.doClick(0);
                p.go.doClick(0);                  // pressed twice: still one after the other, once
            });
            ReviewDialog one = next(x, null);
            assertNotNull(one);
            assertEquals(ExportSpec.ASK, one.desk.spec().id());
            FakeTracking.edt(() -> one.f.close());
            x.w.idle();
            assertNull(ListWorld.get(() -> p.review));
        }
    }
}
