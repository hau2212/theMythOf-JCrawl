package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.project.ApiList;

/** V_16.20: what the page "Bảng Excel" did not do right with the kinds of file that are new. */
class V1620WebDesignsTest {
    @TempDir
    Path dir;

    private static void list(ServerWorld w) throws Exception {
        for (int i = 0; i < 20 && ListWorld.get(w.t.ui.listPage::asShown) == null; i++) {
            w.act(w.t.ui.listPage::read);
            w.idle();
        }
    }

    /** The page waited for ever, "Đang đọc dự án trong Burp". */
    @Test
    void aFileWithoutAnythingSaysWhatToDoFirst() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            w.act(w.t.ui.exportPage::reload);
            WebPage p = new WebPage(w.t.ui, ExportSpec.LISTED);
            for (int i = 0; i < 500 && (!p.poll() || Json.bool(p.now, "busy", true) || Json.str(p.now, "none", "").isEmpty()); i++) {
                Thread.sleep(10);
            }
            assertEquals("Mở trang Danh sách API một lần để có bảng này.", p.now.get("none"));
            assertTrue(p.table.isEmpty(), "" + p.table);
            assertEquals("File nội bộ: Danh sách API đang xem", p.now.get("title"));
            list(w);
            p.settle();
            assertEquals("", p.now.get("none"));
            assertFalse(p.order.isEmpty());
        }
    }

    /** One word in a cell took the columns of the page out of the file, and Ctrl+Z took those back instead of the word. */
    @Test
    void theColumnsOfTheListPageAreNoStepOfTheUser() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            list(w);
            WebPage p = new WebPage(w.t.ui, ExportSpec.LISTED).settle();
            List<String> heads = p.heads();
            String row = p.order.get(0), was = p.text(row, "STT");
            p.ok("cells", "cells", List.of(List.of(row, "STT", "Thử", was)));
            assertEquals("Thử", p.text(row, "STT"));
            assertEquals(heads, p.heads());
            p.ok("undo");
            assertEquals(was, p.text(row, "STT"));
            assertEquals(heads, p.heads());
            assertEquals(false, p.now.get("undo"), "it was one step");

            // the page in Burp shows other columns: a file nobody chose columns for goes along, what was typed stays, and it can still be taken back
            p.ok("cells", "cells", List.of(List.of(row, "STT", "Thử", was)));
            w.act(() -> w.t.ui.listPage.ask(ApiList.Ask.START.view(ApiList.View.ACCESS)));
            p.settle();
            assertEquals(true, p.now.get("newer"), "what is typed in must not change under the hands");
            assertEquals(heads, p.heads());
            p.ok("reread");
            assertNotEquals(heads, p.heads());
            assertEquals("Thử", p.text(row, "STT"));
            p.ok("undo");
            assertEquals(false, p.now.get("undo"), "" + p.heads());
            assertNotEquals(heads, p.heads());

            // columns the user chose are the user's
            String last = p.ids().get(p.ids().size() - 1);
            p.ok("col", "ids", List.of(last), "on", false);
            List<String> own = p.ids();
            w.act(() -> w.t.ui.listPage.ask(ApiList.Ask.START.view(ApiList.View.FILE)));
            p.settle();
            p.ok("reread");
            assertEquals(own, p.ids());
        }
    }

    /** The first row of "Tổng quan round" is in the file, neither the review nor the page showed it. */
    @Test
    void theHeadingsOfAnOverviewAreThere() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            w.act(w.t.ui.exportPage::reload);
            WebPage p = new WebPage(w.t.ui, ExportSpec.ROUND).settle();
            p.ok("tab", "sheet", Json.list(p.now, "tabs").stream().map(WebPage::wire).filter(t -> p.now.get("sheets").toString().contains(Json.str(t, "sheet", "")) && Json.str(t, "sheet", "").startsWith("r_over"))
                    .map(t -> Json.str(t, "sheet", "")).findFirst().orElseThrow(() -> new AssertionError("" + p.now.get("tabs"))));
            assertEquals(List.of("Mục", "Giá trị"), p.heads());
            p.same();
        }
    }
}
