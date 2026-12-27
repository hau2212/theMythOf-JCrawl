package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import javax.swing.JComboBox;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ClientFill;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.Columns;

/** V_16.18 (Q1): the form that puts the results into the client's own file, worked as the user does. */
class V1618FillFormTest {
    @TempDir
    Path dir;

    static List<Object> row(Object... v) {
        return new ArrayList<>(Arrays.asList(v));
    }

    /** The list of the project as a client keeps it: a cover sheet, its own columns, some words already there. */
    static Path client(Path to) throws Exception {
        List<List<Object>> l = new ArrayList<>();
        for (List<Object> r : ListWorld.rows()) {
            int n = l.size();
            l.add(row(r.get(0), r.get(1), "https://shop.example.test" + r.get(2), r.get(3), n == 2 ? "Đã xem" : null, n == 4 ? "Khách tự test" : null, n % 2 == 0 ? "Hoa" : "Lan"));
        }
        l.add(row(21, "GET", "https://shop.example.test/api/v2/reports", "Báo cáo", null, null, "Hoa"));
        l.add(row(22, "POST", "https://shop.example.test/api/v2/reports/export", "Báo cáo", null, null, "Lan"));
        List<String> head = List.of("No.", "HTTP Method", "Endpoint URL", "Module", "Kết quả", "Ghi chú", "Phụ trách");
        Files.write(to, Xlsx.write(List.of(new Xlsx.OutSheet("Bìa", List.of("Dự án", "Cửa hàng"), List.of(row("Đợt", 2)), new int[] {20, 30}),
                new Xlsx.OutSheet("API", head, l, new int[] {6, 12, 52, 24, 18, 26, 12}))));
        return to;
    }

    private static void act(ListWorld w, Runnable r) throws Exception {
        w.act(r);
        w.idle();
        Thread.sleep(1);
    }

    private static <T> void pick(ListWorld w, JComboBox<FillForm.Pick<T>> c, String text) throws Exception {
        act(w, () -> {
            for (int i = 0; i < c.getItemCount(); i++) {
                if (c.getItemAt(i).text().contains(text)) {
                    c.setSelectedIndex(i);
                    return;
                }
            }
            throw new AssertionError(text + " is not in the list");
        });
    }

    private static String cell(FillForm f, String path, int put) {
        return f.plan.lines().stream().filter(l -> l.api().path().endsWith(path)).map(l -> f.table.text(l, put)).findFirst().orElseThrow();
    }

    private static List<List<Object>> written(ListWorld w, FillForm f, Path[] out) throws Exception {
        Callable<Path> c = ListWorld.get(f::writing);
        out[0] = c.call();
        return Xlsx.read(out[0], 1).rows();
    }

    @Test
    void columnsArePickedSeenAndWritten() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            int[] told = {0};
            FillForm f = ListWorld.get(() -> new FillForm(w.t.ui, () -> told[0]++));
            assertFalse(ListWorld.get(f::ready));
            Path file = client(dir.resolve("API cua khach.xlsx"));
            act(w, () -> f.start(file));
            assertEquals("", f.wrong());
            assertEquals("API", ListWorld.get(() -> f.sheet.getSelectedItem()));
            assertEquals(List.of("cột E: Kết quả", "cột F: Ghi chú"), ListWorld.get(() -> f.rows.stream().map(r -> String.valueOf(r.to.getSelectedItem())).toList()));
            assertEquals("Kết quả của mọi tài khoản", ListWorld.get(() -> String.valueOf(f.rows.get(0).what.getSelectedItem())));
            assertTrue(f.ready() && told[0] > 0);
            assertEquals("Đã xem", cell(f, "/api/v1/products/{id}", 0), "what the client wrote stays");
            assertTrue(cell(f, "/api/v1/cart", 0).contains("Đã gọi được"), cell(f, "/api/v1/cart", 0));
            assertEquals(2, f.plan.unknown());
            assertTrue(f.count().startsWith("Điền ") && f.count().contains("giữ nguyên 1 ô"), f.count());

            // only one account, over what stands there
            pick(w, f.rows.get(0).what, "Kết quả Quản lý");
            assertEquals("Đã gọi được", cell(f, "/api/v1/cart", 0));
            act(w, () -> f.over.setSelectedIndex(1, true));
            assertFalse("Đã xem".equals(cell(f, "/api/v1/products/{id}", 0)));
            assertEquals(1, f.plan.cells(ClientFill.State.OVER));
            assertTrue(f.count().contains("1 ô thay chữ cũ"), f.count());

            // which rows are shown
            act(w, () -> f.shown.setSelectedIndex(FillForm.Show.UNKNOWN.ordinal(), true));
            assertEquals(List.of("/api/v2/reports", "/api/v2/reports/export"), ListWorld.get(() -> f.table.lines().stream().map(l -> l.api().path().replace("https://shop.example.test", "")).toList()));
            act(w, () -> f.shown.setSelectedIndex(FillForm.Show.ALL.ordinal(), true));
            assertEquals(f.plan.lines().size(), ListWorld.get(() -> f.table.getRowCount()));

            // one more column, with a name of its own
            act(w, () -> f.more.doClick(0));
            assertEquals(3, f.rows.size());
            pick(w, f.rows.get(2).what, "Câu hỏi");
            assertEquals("Câu hỏi", ListWorld.get(() -> f.rows.get(2).name.getText()), "nobody typed a name, so it follows");
            act(w, () -> f.rows.get(2).name.setText(" "));
            Thread.sleep(260);
            w.idle();
            assertEquals("Đặt tên cho cột mới.", f.wrong());
            assertFalse(f.ready());
            act(w, () -> f.rows.get(2).name.setText("Hỏi lại khách"));
            Thread.sleep(260);
            w.idle();
            assertTrue(f.ready(), f.wrong());
            assertEquals("H: Hỏi lại khách, cột mới", ListWorld.get(() -> f.table.getColumnName(5)));

            // two into one column
            pick(w, f.rows.get(2).to, "E: Kết quả");
            assertEquals("Có hai dòng cùng điền vào cột E: Kết quả. Đổi một dòng sang cột khác.", f.wrong());
            pick(w, f.rows.get(2).to, "cột mới");
            assertEquals("Câu hỏi", ListWorld.get(() -> f.rows.get(2).name.getText()));
            assertTrue(f.ready());

            // other words, other language
            act(w, () -> f.words(Map.of(AccStatus.DONE, "Pass", AccStatus.DENIED, "Bị chặn", AccStatus.ERROR, "Lỗi", AccStatus.MISSING, "", AccStatus.DOING, "Đang test", AccStatus.OOS, "Không test")));
            assertEquals("Pass", cell(f, "/api/v1/cart", 0));
            act(w, () -> f.lang.setSelectedIndex(1, true));
            assertEquals("Pass", cell(f, "/api/v1/cart", 0), "what the user wrote stays");
            assertEquals("Question", ListWorld.get(() -> f.rows.get(2).name.getText()));

            byte[] was = Files.readAllBytes(file);
            Path[] out = new Path[1];
            List<List<Object>> rows = written(w, f, out);
            assertEquals("API cua khach_results.xlsx", out[0].getFileName().toString());
            assertTrue(Arrays.equals(was, Files.readAllBytes(file)));
            assertEquals("Question", rows.get(0).get(7));
            assertEquals("Pass", rows.get(5).get(4));
            assertEquals("Khách tự test", rows.get(5).get(5));
            assertEquals("Lan", rows.get(22).get(6));
            for (int i = 0; i < f.plan.lines().size(); i++) {
                ClientFill.Line l = f.plan.lines().get(i);
                for (int c = 0; c < 3; c++) {
                    List<Object> r = rows.get(l.api().line() - 1);
                    Object v = f.plan.at().get(c) < r.size() ? r.get(f.plan.at().get(c)) : null;
                    assertEquals(f.table.text(l, c), v == null ? "" : String.valueOf(v), "what was shown is what is written");
                }
            }
            assertTrue(w.t.ui.project.store().logTail(20).stream().anyMatch(m -> String.valueOf(m).contains("API cua khach_results.xlsx")));
            assertTrue(ExportPage.made(w.t.ui.project.store().dir().resolve("bao-cao"), List.of()).stream().anyMatch(m -> m.file().getFileName().equals(out[0].getFileName())));

            // the next time
            FillForm g = ListWorld.get(() -> new FillForm(w.t.ui, () -> { }));
            act(w, () -> g.start(file));
            assertEquals(f.design, g.design);
            assertEquals(f.plan.written(), g.plan.written());

            // the client's file is changed while the form is open
            List<List<Object>> other = new ArrayList<>(ListWorld.rows());
            Files.write(file, Xlsx.write(List.of(new Xlsx.OutSheet("API", List.of("STT", "Method", "Path", "Vị trí"), other, new int[] {5, 5, 5, 5}))));
            assertNull(ListWorld.get(g::writing).call(), "what was shown is not what would be written");
        }
    }

    @Test
    void whatCannotBeFilledIsSaid() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            FillForm f = ListWorld.get(() -> new FillForm(w.t.ui, () -> { }));
            act(w, () -> f.start(dir.resolve("khong-co.xlsx")));
            assertTrue(f.wrong().startsWith("Không thấy file"), f.wrong());
            assertFalse(ListWorld.get(() -> f.more.isEnabled()));
            Path file = client(dir.resolve("k.xlsx"));
            act(w, () -> f.start(file));
            assertTrue(f.ready(), f.wrong());
            act(w, () -> f.start(dir.resolve("khong-co.xlsx")));
            assertTrue(f.wrong().startsWith("Không thấy file"));
            assertFalse(f.ready());
            Path broken = Files.writeString(dir.resolve("hong.xlsx"), "không phải Excel");
            act(w, () -> f.start(broken));
            assertTrue(f.wrong().startsWith("Không đọc được file này"), f.wrong());
            act(w, () -> f.start(file));
            assertEquals("", f.wrong());

            act(w, () -> f.sheet.setSelectedItem("Bìa"));
            assertTrue(f.wrong().startsWith("Không thấy cột nào chứa đường dẫn API"), f.wrong());
            act(w, () -> f.sheet.setSelectedItem("API"));
            assertTrue(f.ready(), f.wrong());
            pick(w, f.path, "Module");
            assertFalse(f.ready());
            pick(w, f.path, "Endpoint URL");
            assertTrue(f.ready(), f.wrong());
            pick(w, f.path, "Không có");
            assertTrue(f.wrong().startsWith("Không thấy cột nào chứa đường dẫn API"), f.wrong());
            pick(w, f.path, "Endpoint URL");
            while (!f.rows.isEmpty()) {
                act(w, () -> f.rows.get(0).away.doClick(0));
            }
            assertEquals("Chưa chọn cột nào để điền. Bấm Thêm một cột.", f.wrong());
            act(w, () -> f.more.doClick(0));
            assertTrue(f.ready(), f.wrong());

            Path strange = dir.resolve("la.xlsx");
            ListWorld.write(strange, List.of("STT", "Method", "Path", "Kết quả"), List.of(row(1, "GET", "/khac/han/a", ""), row(2, "GET", "/khac/han/b", "")));
            act(w, () -> f.start(strange));
            assertTrue(f.wrong().startsWith("Không dòng nào trong file có trong dự án"), f.wrong());
        }
    }

    @Test
    void aColumnWithAListToPickFromIsTold() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            Path file = dir.resolve("k.xlsx");
            List<List<Object>> l = new ArrayList<>();
            ListWorld.rows().forEach(r -> l.add(row(r.get(0), r.get(1), r.get(2), null)));
            Files.write(file, Xlsx.write(List.of(new Xlsx.OutSheet("API", List.of("STT", "Method", "Path", "Status"), l, new int[] {6, 8, 40, 20},
                    new Xlsx.Layout(true, java.util.Set.of(), Map.of(), null, false, List.of(new Xlsx.Choice(3, List.of("Pass", "Fail", "N/A"))))))));
            FillForm f = ListWorld.get(() -> new FillForm(w.t.ui, () -> { }));
            act(w, () -> f.start(file));
            assertTrue(f.note().startsWith("Cột D chỉ nhận: Pass, Fail, N/A."), "several accounts in one cell are none of these words: " + f.note());
            pick(w, f.rows.get(0).what, "Kết quả Quản lý");
            assertEquals("", f.note());
            assertEquals("Pass", cell(f, "/api/v1/cart", 0));
        }
    }

    @Test
    void theFormIsInTheListOfFiles() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ExportPage.Kind k = w.t.ui.exportPage.kinds.stream().filter(x -> x.id().equals("fill")).findFirst().orElseThrow();
            assertEquals("", ListWorld.get(() -> k.no().get()));
            assertTrue(ListWorld.get(() -> k.now().get()).contains(w.list().source()));
            assertTrue(ClientFill.all(ListWorld.get(() -> w.t.ui.project.buildNow())).contains(Columns.NOTE));
        }
    }

    /** Six thousand rows: the form answers at once, the work is done elsewhere. */
    @Test
    @Speed
    void aLargeFileDoesNotHoldTheScreen() throws Exception {
        try (ListWorld w = new ListWorld().large(dir, 6000, 2)) {
            Path file = w.file;                              // not loaded as the list: every row is found by what it calls
            FillForm f = ListWorld.get(() -> new FillForm(w.t.ui, () -> { }));
            act(w, () -> f.start(file));
            assertTrue(f.ready(), f.wrong());
            assertTrue(f.plan.lines().size() >= 5900, "" + f.plan.lines().size());
            long[] most = {0};
            for (Runnable r : List.<Runnable>of(() -> f.over.setSelectedIndex(1, true), () -> f.lang.setSelectedIndex(1, true), () -> f.more.doClick(0), () -> f.shown.setSelectedIndex(3, true))) {
                w.act(() -> {
                    long t = System.nanoTime();
                    r.run();
                    most[0] = Math.max(most[0], System.nanoTime() - t);
                });
                long t = System.nanoTime();
                w.idle();
                System.out.println("fill, 6000 rows: " + (System.nanoTime() - t) / 1_000_000 + " ms in the background");
            }
            assertTrue(most[0] < 300_000_000L, most[0] / 1_000_000 + " ms on the EDT");
            Path[] out = new Path[1];
            assertTrue(written(w, f, out).size() > 5900);
        }
    }
}
