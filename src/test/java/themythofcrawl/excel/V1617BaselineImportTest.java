package themythofcrawl.excel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;

/** V_16.17: a customer's Excel file is looked at before it is taken: the sheet, the columns, what is wrong with it. */
class V1617BaselineImportTest {
    @TempDir
    Path dir;

    private Path file(String name, List<Xlsx.OutSheet> sheets) throws IOException {
        Path f = dir.resolve(name);
        Files.write(f, Xlsx.write(sheets));
        return f;
    }

    private static Xlsx.OutSheet sheet(String name, List<String> head, Object[]... rows) {
        List<List<Object>> l = new ArrayList<>();
        for (Object[] r : rows) {
            l.add(Arrays.asList(r));
        }
        return new Xlsx.OutSheet(name, head, l, head.stream().mapToInt(x -> 12).toArray());
    }

    private static Object[] r(Object... v) {
        return v;
    }

    private static List<String> says(TargetList t) {
        return t.entries().stream().map(e -> e.sttText() + " " + e.methodLabel() + " " + e.path() + (e.position().isEmpty() ? "" : " @" + e.position())).toList();
    }

    private static TargetList list(ListFile f) {
        return f.plan(f.guess, null).list();
    }

    @Test
    void theSheetWithTheApisIsFoundAmongTheOthers() throws Exception {
        Path f = file("nhieu.xlsx", List.of(sheet("Bìa", List.of("Dự án", "Ngày"), r("Cửa hàng", "01/12/2026")), sheet("API", List.of("STT", "Method", "Path"), r(1, "GET", "/api/a"), r(2, "POST", "/api/b")),
                sheet("Ghi chú", List.of("Path"), r("/api/a"))));
        ListFile x = ListFile.open(f, null);
        assertEquals("API", x.sheets.get(x.sheet));
        assertEquals(List.of("1 GET /api/a", "2 POST /api/b"), says(list(x)));
        assertEquals(List.of("A: STT", "B: Method", "C: Path"), x.columns());
        assertEquals("/api/a", x.example(x.guess, "path"));
        assertEquals("1", x.example(x.guess, "stt"));
        assertEquals("", x.example(x.guess, "position"));
    }

    /** A list that was read from a sheet goes on being read from that sheet, although another one has more rows now. */
    @Test
    void theSheetUsedBeforeComesFirst() throws Exception {
        Path f = file("a.xlsx", List.of(sheet("Cũ", List.of("STT", "Method", "Path"), r(1, "GET", "/api/a")), sheet("Mới", List.of("STT", "Method", "Path"), r(1, "GET", "/api/a"), r(2, "GET", "/api/b"))));
        TargetList was = list(ListFile.sheet(f, List.of("Cũ", "Mới"), 0, null));
        assertEquals(0, ListFile.open(f, was).sheet);
        assertEquals(1, ListFile.open(f, null).sheet);
        assertEquals("Cũ", was.sheet());
    }

    @Test
    void aTitleAboveTheHeaderAndOddHeadersAreRead() throws Exception {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(Arrays.asList("", "", "DANH SÁCH API HỆ THỐNG BÁN HÀNG"));
        rows.add(Arrays.asList("", "", ""));
        rows.add(Arrays.asList("TT", "Phương thức gọi", "Tên", "Địa chỉ"));
        for (int i = 1; i <= 12; i++) {
            rows.add(Arrays.asList(i, i % 2 == 0 ? "GET" : "post", "Chức năng " + i, "/api/v1/m" + i));
        }
        TargetList.Columns c = ListFile.guess(rows, null);
        assertEquals(3, c.cols().get("path"));
        assertEquals(1, c.cols().get("method"));
        assertEquals(0, c.cols().get("stt"));
        TargetList t = TargetList.fromRows(rows, "x", "s", c);
        assertEquals(12, t.size());
        assertEquals("1 POST /api/v1/m1", says(t).get(0));
    }

    /** "API" often heads the names; the paths stand in a column called something else. */
    @Test
    void aColumnNamedApiThatHoldsNamesIsNotTakenForThePaths() {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("No", "API", "Verb", "Endpoint chi tiết"));
        for (int i = 1; i < 8; i++) {
            rows.add(List.of(i, "Lấy đơn hàng " + i, "GET", "https://shop.example.test/api/o" + i));
        }
        TargetList.Columns c = ListFile.guess(rows, null);
        assertEquals(3, c.cols().get("path"));
        assertEquals(2, c.cols().get("method"));
    }

    @Test
    void aFileWithNoHeaderAtAllLosesNoLine() {
        List<List<Object>> rows = List.of(List.of("GET", "/api/a"), List.of("DELETE", "/api/b/{id}"), List.of("PUT", "/api/c"));
        TargetList.Columns c = ListFile.guess(rows, null);
        assertEquals(-1, c.headerRow());
        assertEquals(3, TargetList.fromRows(rows, "x", "s", c).size());
    }

    @Test
    void methodAndPathInOneCellAreRead() {
        List<List<Object>> rows = List.of(List.of("Mục", "Lời gọi"), List.of("a", "GET /api/a"), List.of("b", "POST /api/b"), List.of("c", "[put]: /api/c/{id} HTTP/1.1"), List.of("d", "delete - https://shop.example.test/api/d"),
                List.of("e", "Get/api/e"));
        TargetList t = TargetList.fromRows(rows, "x", "s", ListFile.guess(rows, null));
        assertEquals(List.of("GET /api/a", "POST /api/b", "PUT /api/c/{id}", "DELETE https://shop.example.test/api/d", "ANY Get/api/e"), t.entries().stream().map(e -> e.methodLabel() + " " + e.path()).toList());
    }

    /** Reading it again uses the columns chosen last time, also when their headers mean nothing to JCrawl. */
    @Test
    void theColumnsChosenBeforeAreFoundAgainByTheirHeaders() throws Exception {
        Path f = file("a.xlsx", List.of(sheet("S", List.of("Path cũ", "Đường mới", "Kiểu", "Mã"), r("/v1/a", "/v2/a", "GET", 7), r("/v1/b", "/v2/b", "POST", 9))));
        ListFile x = ListFile.open(f, null);
        TargetList.Columns c = x.with(x.with(x.with(x.guess, "path", 1), "method", 2), "stt", 3);
        TargetList was = x.plan(c, null).list();
        assertEquals(List.of("7 GET /v2/a", "9 POST /v2/b"), says(was));
        Path moved = file("b.xlsx", List.of(sheet("S", List.of("Mã", "Path cũ", "Ghi chú", "Kiểu", "Đường mới"), r(7, "/v1/a", "", "GET", "/v2/a"), r(9, "/v1/b", "", "POST", "/v2/b"))));
        ListFile y = ListFile.open(moved, was);
        assertEquals(List.of("7 GET /v2/a", "9 POST /v2/b"), says(y.plan(y.guess, was).list()));
        assertTrue(y.plan(y.guess, was).again().same());
    }

    @Test
    void oneColumnStandsForOneThing() throws Exception {
        ListFile x = ListFile.open(file("a.xlsx", List.of(sheet("S", List.of("STT", "Method", "Path", "Vị trí"), r(1, "GET", "/api/a", "Nhánh")))), null);
        TargetList.Columns c = x.with(x.guess, "stt", x.guess.cols().get("method"));
        assertFalse(c.cols().containsKey("method"));
        assertEquals(1, c.cols().get("stt"));
        c = x.with(c, "stt", -1);
        assertFalse(c.cols().containsKey("stt"));
        assertEquals(1, x.plan(c, null).list().size());
        c = x.with(c, "path", -1);
        assertEquals(0, x.plan(c, null).list().size(), "no path column: nothing to load");
        assertEquals(0, x.rowsWith(c));
    }

    @Test
    void everyAnswerLeavesOneProblemLessAndTheRestAsItWas() throws Exception {
        ListFile x = ListFile.open(file("a.xlsx", List.of(sheet("S", List.of("STT", "Method", "Path"), r(1, "GET", "/api/a"), r(2, "GETT", "/api/b"), r(2, "POST", "/api/c"), r(3, "GET", "/api/a")))), null);
        ListFile.Plan p = x.plan(x.guess, null);
        assertEquals(4, p.list().size());
        int n = p.problems().values().stream().mapToInt(List::size).sum(), turns = 0;
        assertTrue(n >= 3, p.problems().toString());
        while (!p.problems().isEmpty() && turns++ < 20) {
            ListCheck.Problem q = p.problems().values().iterator().next().get(0);
            p = p.fixed(q, q.fixes().get(0));
            int now = p.problems().values().stream().mapToInt(List::size).sum();
            assertTrue(now < n, q + " -> " + p.problems());
            n = now;
        }
        assertEquals(0, n);
        assertEquals(List.of("/api/a", "/api/b", "/api/c"), p.list().entries().stream().map(TargetEntry::path).distinct().toList());
        // the same file again: nothing is asked a second time
        ListFile.Plan again = x.plan(x.guess, p.list());
        assertEquals(0, again.wrong(), again.problems().toString());
        assertEquals(says(p.list()), says(again.list()));
    }

    @Test
    void anotherFileIsANewListAndNotAReload() throws Exception {
        TargetList was = list(ListFile.open(file("a.xlsx", List.of(sheet("S", List.of("STT", "Method", "Path"), r(1, "GET", "/api/a"), r(2, "GET", "/api/b")))), null));
        ListFile y = ListFile.open(file("b.xlsx", List.of(sheet("S", List.of("STT", "Method", "Path"), r("K1", "GET", "/kho/x/y/z"), r("K2", "PUT", "/kho/q/w/e")))), was);
        ListFile.Plan p = y.plan(y.guess, was);
        assertTrue(p.other());
        assertEquals(2, p.list().size());
    }

    @Test
    void filesThatCannotBeReadSayWhy() throws Exception {
        Path xls = Files.write(dir.resolve("cu.xls"), new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, 1, 2, 3});
        assertTrue(assertThrows(IOException.class, () -> ListFile.open(xls, null)).getMessage().contains(".xlsx"));
        Path csv = Files.write(dir.resolve("a.csv"), "STT,Path\n1,/api/a".getBytes(StandardCharsets.UTF_8));
        assertTrue(assertThrows(IOException.class, () -> ListFile.open(csv, null)).getMessage().contains(".xlsx"));
        Path broken = Files.write(dir.resolve("hong.xlsx"), new byte[] {'P', 'K', 3, 4, 0, 0, 0});
        assertTrue(assertThrows(IOException.class, () -> ListFile.open(broken, null)).getMessage().contains("Không đọc được"));
        Path empty = Files.write(dir.resolve("rong.xlsx"), new byte[0]);
        assertTrue(assertThrows(IOException.class, () -> ListFile.open(empty, null)).getMessage().contains("Không đọc được"));
        assertThrows(java.nio.file.NoSuchFileException.class, () -> ListFile.open(dir.resolve("mat.xlsx"), null));
    }

    @Test
    void anEmptySheetIsNoErrorJustNothingToLoad() throws Exception {
        ListFile x = ListFile.open(file("trong.xlsx", List.of(sheet("S", List.of("Tên", "Tuổi"), r("An", 3)))), null);
        assertEquals(0, x.plan(x.guess, null).list().size());
        assertEquals(List.of("A", "B"), x.columns().stream().map(c -> c.substring(0, 1)).toList());
    }

    @Test
    void columnNamesGoOnAfterZ() {
        assertEquals(List.of("A", "Z", "AA", "AZ", "BA"), List.of(ListFile.name(0), ListFile.name(25), ListFile.name(26), ListFile.name(51), ListFile.name(52)));
    }

    /** 3,000 rows: reading, guessing and checking stay well under three seconds. */
    @Test
    @Speed
    void aBigFileIsReadyInTime() throws Exception {
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            rows.add(List.of(i + 1, i % 3 == 0 ? "POST" : "GET", "/api/v1/khu" + i % 40 + "/muc" + i + (i % 5 == 0 ? "/{id}" : ""), "Khu " + i % 40 + " > Mục " + i % 7));
        }
        Path f = dir.resolve("lon.xlsx");
        Files.write(f, Xlsx.write(List.of(new Xlsx.OutSheet("API", List.of("STT", "Method", "Path", "Vị trí"), rows, new int[] {6, 8, 50, 30}))));
        long t0 = System.nanoTime();
        ListFile x = ListFile.open(f, null);
        TargetList t = list(x);
        ListFile y = ListFile.open(f, t);
        ListFile.Plan p = y.plan(y.guess, t);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertEquals(3000, p.list().size());
        assertTrue(p.again().same());
        assertTrue(ms < 3000 * Integer.getInteger("tmoc.slow", 2), "took " + ms + " ms");
    }

    /** The quick look at the beginning of a path never says no where the pattern says yes. */
    @Test
    void theQuickLookAgreesWithThePattern() {
        java.util.Random r = new java.util.Random(5);
        String[] parts = {"api", "API", "v1", "{id}", ":ma", "*", "đơn-hàng", "ĐƠN-HÀNG", "a.b", "x{k}y", "xzy", "17", "ab", "", "İi", "ß", "%7Bid%7D", "[n]"};
        int yes = 0;
        for (int i = 0; i < 40_000; i++) {
            StringBuilder t = new StringBuilder(), p = new StringBuilder();
            int n = r.nextInt(4);
            for (int k = 0; k < n; k++) {
                String seg = parts[r.nextInt(parts.length)];
                t.append('/').append(seg);
                p.append('/').append(r.nextInt(6) == 0 ? parts[r.nextInt(parts.length)] : seg.startsWith("{") || seg.startsWith(":") ? "9" : r.nextBoolean() ? seg.toUpperCase(java.util.Locale.ROOT) : seg);
            }
            for (boolean ids : new boolean[] {true, false}) {
                PathMatch.Template x = PathMatch.template(t.toString(), ids);
                String norm = PathMatch.normalize(p.toString());
                boolean is = x.exact().matcher(norm).matches();
                assertEquals(is, x.is(norm), t + " " + p + " head " + x.head());
                yes += is ? 1 : 0;
            }
        }
        assertTrue(yes > 5000, "" + yes);
    }
}
