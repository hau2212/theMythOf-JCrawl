package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.HandBook;
import themythofcrawl.project.HandEdits;
import themythofcrawl.project.ProjectData;

/** V_16.18 (Q6): what the user typed into the file of the project, from the message to the project and back. */
class V1618HandFormTest {
    @TempDir
    Path dir;

    private static final String LIST = "Tổng hợp";

    /** The project is written, then somebody types in the file. */
    static HandBook typed(ListWorld w) throws Exception {
        w.t.ui.project.sync().writeExcel();
        Path f = w.t.ui.project.store().mirrorFile();
        assertTrue(Files.isRegularFile(f), w.t.ui.project.sync().myExcel().note());
        HandBook b = new HandBook(f);
        String one = b.names.stream().filter(n -> n.contains("Quản lý")).findFirst().orElseThrow();
        b.type(LIST, "POST", "/api/v1/cart/voucher", b.page(LIST).get(0).stream().map(String::valueOf).filter(h -> h.contains("Quản lý")).findFirst().orElseThrow(), "Denied");
        b.type(LIST, "GET", "/api/v1/orders", "Ghi chú", "lọc theo ngày chưa đúng");
        b.type(LIST, "GET", "/api/v1/cart", "Ghi chú", "ghi ở Tổng hợp");
        b.type(one, "GET", "/api/v1/cart", "Ghi chú", "ghi ở sheet của Quản lý");
        b.type(LIST, "GET", "/api/v1/products", "Nhánh / Chức năng", "Sản phẩm");
        List<List<Object>> qa = b.page("Q&A");
        HandBook.set(qa.get(1), b.col("Q&A", "Khách hàng trả lời"), "Đúng, nhân viên được xem");
        qa.add(new ArrayList<>(List.of("", "", "câu tôi tự thêm")));
        b.save();
        return b;
    }

    private static ProjectData.Row row(ListWorld w, String method, String path) {
        return w.t.ui.project.seen().rows().stream().filter(r -> r.method.equals(method) && r.path.equals(path)).findFirst().orElseThrow();
    }

    private static List<Path> kept(ListWorld w) throws Exception {
        try (Stream<Path> s = Files.list(w.t.ui.project.store().folder("excel", "ban-sua-tay"))) {
            return s.toList();
        }
    }

    @Test
    void fromTheFileIntoTheProjectAndBack() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            typed(w);
            byte[] file = Files.readAllBytes(w.t.ui.project.store().mirrorFile());
            w.t.ui.project.sync().cycle();
            w.act(() -> { });
            List<HandEdits.Change> l = ListWorld.get(() -> w.t.ui.project.hand());
            assertEquals(7, l.size(), l.toString());
            assertEquals(7, ListWorld.get(() -> {
                int i = 0;
                for (Inbox.Kind k : w.t.ui.inbox.kinds()) {
                    if (k.title().equals("Sửa tay trong file tổng")) {
                        return w.t.ui.inbox.counts()[i];
                    }
                    i++;
                }
                return -1;
            }));

            int[] told = {0};
            HandForm f = ListWorld.get(() -> new HandForm(() -> told[0]++));
            w.act(() -> f.show(l));
            assertEquals(3, f.taken().size(), "nothing speaks against these: " + f.taken());
            assertEquals("Lấy vào được 5", f.part.optionText(0));
            assertEquals("Không lấy được 2", f.part.optionText(1));
            assertEquals(5, f.table.table.getRowCount());
            List<Integer> rivals = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i).rival()) {
                    rivals.add(i);
                }
            }
            assertEquals(2, rivals.size());
            for (int r : rivals) {
                w.act(() -> f.table.flip(Integer.valueOf(r)));
                assertEquals(4, f.taken().size(), "only one of the two at a time");
                assertTrue(f.taken().contains(l.get(r)));
            }
            w.act(() -> f.table.flipAll());
            assertEquals(0, f.taken().size(), "all that can be ticked is ticked: once more takes it off");
            w.act(() -> f.table.flipAll());
            assertEquals(4, f.taken().size());
            assertTrue(f.count().startsWith("Lấy ") && f.count().contains("câu trả lời"), f.count());
            w.act(() -> f.show(l));
            assertEquals(4, f.taken().size(), "read again: what was ticked stays");
            w.act(() -> f.part.setSelectedIndex(1, true));
            assertEquals(2, f.table.table.getRowCount());
            w.act(() -> f.table.flipAll());
            assertEquals(4, f.taken().size(), "these cannot be ticked");
            assertTrue(told[0] > 4);

            List<HandEdits.Change> take = f.taken();
            Path copy = w.t.ui.project.sync().myExcel().accept(w.t.ui.project.sync().myExcel().hand());
            assertNotNull(copy);
            assertTrue(java.util.Arrays.equals(file, Files.readAllBytes(copy)));
            HandDialog.Taken t = ListWorld.get(() -> HandDialog.apply(w.t.ui, take));
            w.idle();
            w.t.ui.project.sync().cycle();
            assertEquals(AccStatus.DENIED, row(w, "POST", "/api/v1/cart/voucher").cell("A").status);
            assertEquals("lọc theo ngày chưa đúng", row(w, "GET", "/api/v1/orders").note);
            QaItem q = w.t.engine.qaRows().get(0).item();
            assertEquals("Đúng, nhân viên được xem", q.answer());
            assertEquals(QaItem.Status.ANSWERED, q.status());
            HandBook now = new HandBook(w.t.ui.project.store().mirrorFile());
            assertTrue(now.row(LIST, "GET", "/api/v1/orders").contains("lọc theo ngày chưa đúng"));
            assertFalse(now.row(LIST, "GET", "/api/v1/products").contains("Sản phẩm"), "written again as the project is");
            assertEquals(0, ListWorld.get(() -> w.t.ui.project.hand()).size());

            w.act(() -> HandDialog.undo(w.t.ui, t));
            w.idle();
            w.t.ui.project.sync().cycle();
            assertEquals("", row(w, "GET", "/api/v1/orders").note);
            assertEquals(AccStatus.MISSING, row(w, "POST", "/api/v1/cart/voucher").cell("A").status);
            assertEquals("", w.t.engine.qaRows().get(0).item().answer());
            assertEquals(1, kept(w).size());
        }
    }

    @Test
    void nothingToTakeStillShowsWhatIsThere() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            w.t.ui.project.sync().writeExcel();
            HandBook b = new HandBook(w.t.ui.project.store().mirrorFile());
            b.names.add("Của tôi");
            b.pages.add(new ArrayList<>(List.of(List.of("x"))));
            b.save();
            w.t.ui.project.sync().cycle();
            HandForm f = ListWorld.get(() -> new HandForm(() -> { }));
            w.act(() -> f.show(w.t.ui.project.hand()));
            assertEquals(1, f.all.size());
            assertEquals(1, f.part.selectedIndex(), "the part with something in it");
            assertEquals(1, f.table.table.getRowCount());
            assertEquals("Chưa chọn chỗ nào", f.count());
        }
    }

    /** Six thousand cells filled down: shown at once. */
    @Test
    @Speed
    void aWholeColumnFilledDown() throws Exception {
        try (ListWorld w = new ListWorld().large(dir, 3000, 3)) {
            w.t.ui.project.sync().writeExcel();
            HandBook b = new HandBook(w.t.ui.project.store().mirrorFile());
            int note = b.col(LIST, "Ghi chú"), n = b.page(LIST).size() - 1;
            assertTrue(n >= 1000 && b.page(LIST).get(n).size() > 3, "" + n);
            for (int i = 1; i <= n; i++) {
                HandBook.set(b.page(LIST).get(i), note, "đợt " + i);
            }
            b.save();
            long t0 = System.nanoTime();
            w.t.ui.project.sync().cycle();
            long t1 = System.nanoTime();
            HandForm f = ListWorld.get(() -> new HandForm(() -> { }));
            long[] edt = {0};
            w.act(() -> {
                long a = System.nanoTime();
                f.show(w.t.ui.project.hand());
                edt[0] = (System.nanoTime() - a) / 1_000_000;
            });
            assertEquals(n, f.taken().size());
            V1618BackgroundTest.say("cycle " + (t1 - t0) / 1_000_000 + " ms, shown " + edt[0] + " ms");
            assertTrue(edt[0] < 1500, edt[0] + " ms");
            long a = System.nanoTime();
            ListWorld.get(() -> HandDialog.apply(w.t.ui, f.taken()));
            V1618BackgroundTest.say("taken " + (System.nanoTime() - a) / 1_000_000 + " ms");
            w.idle();
            w.t.ui.project.sync().cycle();
            assertEquals(0, ListWorld.get(() -> w.t.ui.project.hand()).size(), "the project says all of it");
        }
    }
}
