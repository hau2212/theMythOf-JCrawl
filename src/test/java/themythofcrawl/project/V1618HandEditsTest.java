package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.XlsxText;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.HandEdits.Change;
import themythofcrawl.project.HandEdits.Field;

/** V_16.18 (Q6): what is typed into "Excel của tôi" is found, offered, and never written over unseen. */
class V1618HandEditsTest {
    @TempDir
    Path dir;

    private final List<String> said = new ArrayList<>();

    private MyExcel excel(ExportWorld w) {
        return new MyExcel(w.store, (q, n) -> null, said::add);
    }

    private static ProjectData now(ExportWorld w) {
        return ProjectData.build(w.store.config(), w.data.locals(), w.store.records(), "An");
    }

    private ExportWorld world() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        w.store.config().sheets.clear();
        w.store.config().sheets.addAll(ExportWorld.everySheet());
        return w;
    }

    private static List<Change> changes(MyExcel x, ExportWorld w) {
        return x.hand() == null ? List.of() : HandEdits.changes(x.hand().cells(), now(w));
    }

    private static List<Path> kept(ExportWorld w) throws Exception {
        try (Stream<Path> s = Files.list(w.store.folder("excel", "ban-sua-tay"))) {
            return s.sorted().toList();
        }
    }

    private static String text(List<Change> l) {
        StringBuilder sb = new StringBuilder();
        l.forEach(c -> sb.append(c.field()).append(' ').append(c.sheets()).append(' ').append(c.cell().head()).append(": ").append(c.cell().was()).append(" -> ").append(c.cell().typed())
                .append(" | ").append(c.now()).append(c.can() ? "" : " | " + c.no()).append(c.clear() ? "" : " | ?").append('\n'));
        return sb.toString();
    }

    private static final String LIST = "Tổng hợp";

    /** The sheet and the heading of the status of an account. */
    private static String head(ExportWorld w, String letter) {
        return w.data.config().accountDisplay(letter);
    }

    // ------------------------------------------------------------------ nothing typed
    @Test
    void savedWithoutTypingIsNoEdit() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        Path f = w.store.mirrorFile();
        assertTrue(Files.isRegularFile(f), x.note());
        x.turn(w.data, "1");
        assertNull(x.hand());
        new HandBook(f).save();
        x.turn(w.data, "1");
        assertEquals("", text(changes(x, w)));
        assertEquals(List.of(), kept(w), "nothing was typed: no copy lies around");
    }

    // ------------------------------------------------------------------ typed
    @Test
    void whatIsTypedComesIntoTheProject() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        HandBook b = new HandBook(w.store.mirrorFile());
        String a = head(w, "A"), staff = head(w, "B");
        b.type(LIST, "GET", "/api/orders", a, "Done");
        b.type(LIST, "GET", "/api/users/{id}", "Ghi chú", "gọi được với id lạ");
        b.type(LIST, "DELETE", "/api/orders/{id}", staff, "");
        b.type(LIST, "POST", "/api/orders", staff, "không rõ");
        b.type(LIST, "GET", "/api/profile", "Path", "/api/me");
        List<List<Object>> qa = b.page("Q&A");
        int answer = b.col("Q&A", ProjectWorkbook.ANSWER_HEADER), question = b.col("Q&A", "Câu hỏi"), code = 0;
        assertTrue(answer > 0 && question > 0, qa.get(0).toString());
        for (List<Object> r : qa) {
            if ("qa-0000000001".equals(r.get(code))) {
                HandBook.set(r, answer, "Đúng thiết kế,\nadmin xem được hết");
            }
        }
        b.save();
        x.turn(w.data, "1");
        List<Change> l = changes(x, w);
        Map<String, Change> of = new HashMap<>();
        l.forEach(c -> of.put(c.field() + " " + c.what().split("\n")[0], c));
        assertEquals("Đã gọi", of.get("STATUS GET /api/orders").says(), text(l));
        assertTrue(of.get("STATUS GET /api/orders").clear());
        assertEquals("gọi được với id lạ", of.get("NOTE GET /api/users/{id}").says());
        assertTrue(of.get("STATUS DELETE /api/orders/{id}").can(), "emptied: as the calls say again");
        assertFalse(of.get("STATUS POST /api/orders").can());
        assertFalse(of.get("NONE GET /api/profile").can());
        assertTrue(l.stream().anyMatch(c -> c.field() == Field.ANSWER && c.clear()), text(l));
        assertEquals(6, l.size(), text(l));

        List<SyncRecord> r = HandEdits.records(l, now(w), "An", Set.of("qa-0000000001"));
        assertEquals(3, r.size(), r.toString());
        RowEdits.put(w.store, r, "An", "Lấy từ Excel");
        ProjectData d = now(w);
        ProjectData.Row orders = d.rows().stream().filter(y -> y.method.equals("GET") && y.path.equals("/api/orders")).findFirst().orElseThrow();
        assertEquals(AccStatus.DONE, orders.cell("A").status);
        assertTrue(orders.cell("A").manual);
        assertEquals("gọi được với id lạ", d.rows().stream().filter(y -> y.path.equals("/api/users/{id}")).findFirst().orElseThrow().note);
        assertFalse(d.rows().stream().filter(y -> y.method.equals("DELETE")).findFirst().orElseThrow().cell("B").manual);
        QaItem q = d.allQa().stream().map(ProjectData.QaRef::item).filter(i -> i.id().equals("qa-0000000001")).findFirst().orElseThrow();
        QaItem now = HandEdits.question(l.stream().filter(c -> c.field() == Field.ANSWER).findFirst().orElseThrow(), "An").apply(q.edit()).done();
        assertEquals("Đúng thiết kế,\nadmin xem được hết", now.answer());
        assertEquals(QaItem.Status.ANSWERED, now.status());
        assertEquals("An", now.answeredBy());
        List<Change> left = HandEdits.changes(x.hand().cells(), d);
        assertTrue(left.stream().noneMatch(c -> c.can() && c.field() != Field.ANSWER), "what the project says by now is not offered again: " + text(left));
    }

    @Test
    void whatIsTypedIsNotWrittenOverBeforeTheUserHasDecided() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        Path f = w.store.mirrorFile();
        HandBook b = new HandBook(f);
        b.type(LIST, "GET", "/api/orders", "Ghi chú", "của tôi");
        b.save();
        byte[] typed = Files.readAllBytes(f);
        x.turn(w.data, "2");
        x.turn(w.data, "3");
        assertEquals(1, changes(x, w).size());
        org.junit.jupiter.api.Assertions.assertArrayEquals(typed, Files.readAllBytes(f));

        MyExcel after = excel(w);                                   // Burp was started again
        after.turn(w.data, "4");
        assertEquals(1, changes(after, w).size(), "a restart does not forget it");
        org.junit.jupiter.api.Assertions.assertArrayEquals(typed, Files.readAllBytes(f));

        MyExcel.Hand seen = after.hand();
        b.type(LIST, "GET", "/api/profile", "Ghi chú", "thêm nữa");
        b.save();
        assertNull(after.accept(seen), "saved once more while the user was looking");
        after.turn(w.data, "4");
        assertEquals(2, changes(after, w).size());
        byte[] last = Files.readAllBytes(f);
        Path copy = after.accept(after.hand());
        assertNotNull(copy);
        MyExcel third = excel(w);                                   // closed before it was written again
        third.turn(w.data, "4");
        assertNull(third.hand());
        org.junit.jupiter.api.Assertions.assertArrayEquals(last, Files.readAllBytes(copy));
        assertEquals("", text(HandEdits.changes(HandEdits.compare(HandEdits.Base.of("x", ProjectWorkbook.tables(w.data, w.store.config().sheets, ProjectWorkbook.Options.internal(w.data)
                .withLog(w.store.logTail(300)))), f).cells(), w.data)), "written again: as the project is");
        assertEquals(1, kept(w).size());
    }

    // ------------------------------------------------------------------ the table was rearranged
    @Test
    void rowsAndColumnsMayBeMovedAround() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        Path f = w.store.mirrorFile();
        byte[] first = Files.readAllBytes(f);
        for (int way = 0; way < 4; way++) {
            Files.write(f, first);
            HandBook b = new HandBook(f);
            List<List<Object>> p = b.page(LIST);
            b.type(LIST, "GET", "/api/orders", "Ghi chú", "của đơn hàng");
            List<Object> head = p.remove(0);
            switch (way) {
                case 0 -> Collections.reverse(p);                  // sorted with the hidden column
                case 1 -> {                                         // only what is seen was sorted: the codes stay where they were
                    List<Object> codes = new ArrayList<>(p.stream().map(r -> r.get(0)).toList());
                    Collections.reverse(p);
                    for (int i = 0; i < p.size(); i++) {
                        p.get(i).set(0, codes.get(i));
                    }
                }
                case 2 -> {                                         // a column in front, the last one first
                    for (List<Object> r : p) {
                        r.add(0, null);
                    }
                    head.add(0, null);
                }
                default -> {                                        // the hidden column was taken out
                    p.forEach(r -> r.remove(0));
                    head.remove(0);
                }
            }
            p.add(0, head);
            b.save();
            MyExcel y = excel(w);
            y.turn(w.data, "1");
            List<Change> l = changes(y, w);
            if (way == 3) {
                assertTrue(l.stream().allMatch(c -> !c.can() || c.what().equals("GET /api/orders")), text(l));
            } else {
                assertEquals(1, l.size(), "way " + way + "\n" + text(l));
                assertEquals("GET /api/orders", l.get(0).what());
                assertTrue(l.get(0).clear());
            }
        }
    }

    @Test
    void addedCopiedAndDeletedRowsAreShownAndNotTaken() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        HandBook b = new HandBook(w.store.mirrorFile());
        List<List<Object>> p = b.page(LIST);
        List<Object> copy = new ArrayList<>(b.row(LIST, "GET", "/api/orders"));
        HandBook.set(copy, b.col(LIST, "Path"), "/api/orders/moi");
        HandBook.set(copy, b.col(LIST, "Ghi chú"), "API tôi tự thêm");
        p.add(4, copy);
        p.add(new ArrayList<>(java.util.Arrays.asList(null, null, null, 99L, "GET", "/api/khac")));
        p.remove(b.row(LIST, "GET", "/api/profile"));
        for (List<Object> r : p) {
            HandBook.set(r, 30, null);
        }
        HandBook.set(p.get(2), 31, "ghi bên cạnh bảng");
        b.names.add("Của tôi");
        b.pages.add(new ArrayList<>(List.of(List.of("việc cần làm"), List.of("hỏi lại khách"))));
        b.save();
        x.turn(w.data, "1");
        List<Change> l = changes(x, w);
        assertTrue(l.stream().noneMatch(Change::can), text(l));
        String t = text(l);
        assertTrue(t.contains("Dòng bạn thêm:  -> 3, GET, /api/orders/moi, Đơn hàng") && t.contains("99, GET, /api/khac") && t.contains("1 dòng") && t.contains("ghi bên cạnh bảng")
                && t.contains("Sheet bạn thêm:  -> 2 dòng"), t);
        assertEquals(5, l.size(), t);
    }

    @Test
    void theSameCellInTwoSheets() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        Path f = w.store.mirrorFile();
        byte[] first = Files.readAllBytes(f);
        HandBook b = new HandBook(f);
        String one = b.names.stream().filter(n -> n.contains("Quản lý")).findFirst().orElseThrow();
        b.type(LIST, "GET", "/api/orders", "Ghi chú", "giống nhau");
        b.type(one, "GET", "/api/orders", "Ghi chú", "giống nhau");
        b.save();
        x.turn(w.data, "1");
        List<Change> l = changes(x, w);
        assertEquals(1, l.size(), text(l));
        assertEquals(List.of(LIST, one), l.get(0).sheets());
        assertTrue(l.get(0).clear());

        Files.write(f, first);
        b.type(one, "GET", "/api/orders", "Ghi chú", "khác nhau");
        b.save();
        x.turn(w.data, "1");
        l = changes(x, w);
        assertEquals(2, l.size(), text(l));
        assertTrue(l.stream().allMatch(c -> c.can() && c.rival() && !c.clear()));
    }

    @Test
    void theProjectHasChangedAsWell() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        HandBook b = new HandBook(w.store.mirrorFile());
        String id = w.data.rows().stream().filter(r -> r.path.equals("/api/profile")).findFirst().orElseThrow().id;
        b.type(LIST, "GET", "/api/profile", "Ghi chú", "trong Excel");
        b.type(LIST, "GET", "/api/profile", head(w, "B"), "OOS");
        b.save();
        w.store.rowNote(id, "trong JCrawl", "An");
        x.turn(now(w), "2");
        List<Change> l = changes(x, w);
        Change note = l.stream().filter(c -> c.field() == Field.NOTE).findFirst().orElseThrow();
        assertTrue(note.moved() && note.can() && !note.clear());
        assertEquals("trong JCrawl", note.now());
        assertTrue(l.stream().filter(c -> c.field() == Field.STATUS).allMatch(Change::clear), text(l));
        w.store.rowNote(id, "trong Excel", "An");
        w.store.mark(id, "B", AccStatus.OOS, "", "An", "JCrawl");
        x.turn(now(w), "3");
        assertNull(x.hand(), "the project says all of it by now");
    }

    // ------------------------------------------------------------------ open while JCrawl writes
    @Test
    void savedFromAnOlderVersionOnlyWhatWasTypedCounts() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        Path f = w.store.mirrorFile();
        HandBook open = new HandBook(f);                                    // the user has it open from here on
        String id = w.data.rows().stream().filter(r -> r.path.equals("/api/profile")).findFirst().orElseThrow().id;
        w.store.rowNote(id, "mới trong JCrawl", "An");
        MyExcel later = excel(w);
        later.turn(now(w), "2");
        assertTrue(new HandBook(f).row(LIST, "GET", "/api/profile").contains("mới trong JCrawl"));
        open.type(LIST, "GET", "/api/orders", "Ghi chú", "của tôi");
        open.save();
        later.turn(now(w), "2");
        List<Change> l = changes(later, w);
        assertEquals(1, l.size(), "the old note of the other API is not typed by hand: " + text(l));
        assertEquals("GET /api/orders", l.get(0).what());
    }

    @Test
    void aFileThatIsOpenIsLeftAlone() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        Path f = w.store.mirrorFile(), lock = f.resolveSibling("~$" + f.getFileName());
        byte[] was = Files.readAllBytes(f);
        Files.write(lock, new byte[10]);
        w.store.rowNote(w.data.rows().get(0).id, "mới", "An");
        MyExcel y = excel(w);
        y.turn(now(w), "2");
        org.junit.jupiter.api.Assertions.assertArrayEquals(was, Files.readAllBytes(f));
        assertTrue(y.note().contains("đang mở"), y.note());
        Files.delete(lock);
        y.turn(now(w), "2");
        assertFalse(java.util.Arrays.equals(was, Files.readAllBytes(f)));
        Files.delete(f);
        y.turn(now(w), "2");
        assertFalse(Files.exists(f), "not more often than every 15 seconds");
        excel(w).turn(now(w), "2");
        assertTrue(Files.exists(f), "deleted: it is made again");
    }

    @Test
    void damagedOrFromBeforeIsKept() throws Exception {
        ExportWorld w = world();
        Path f = w.store.mirrorFile();
        Files.write(f, Xlsx.write(List.of(new Xlsx.OutSheet("Tổng hợp", List.of("Mã", "Path"), List.of(List.of("R1", "/x")), new int[] {5, 20}))));
        byte[] old = Files.readAllBytes(f);
        excel(w).turn(w.data, "1");
        assertEquals(1, kept(w).size(), "a file of an older version may have something typed in it");
        org.junit.jupiter.api.Assertions.assertArrayEquals(old, Files.readAllBytes(kept(w).get(0)));
        assertTrue(new HandBook(f).names.contains("Q&A"));

        MyExcel x = excel(w);
        Files.write(f, "không phải file Excel".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        x.turn(w.data, "1");
        x.turn(w.data, "1");
        assertEquals(1, kept(w).size(), "perhaps it is just being saved");
        x.turn(w.data, "1");
        assertEquals(2, kept(w).size());
        assertEquals(1, said.size(), said.toString());
        assertTrue(new HandBook(f).names.contains("Q&A"));
    }

    // ------------------------------------------------------------------ the sheet for one's own notes
    @Test
    void theEmptySheetKeepsWhatIsWrittenThere() throws Exception {
        ExportWorld w = world();
        MyExcel x = excel(w);
        x.turn(w.data, "1");
        Path f = w.store.mirrorFile();
        HandBook b = new HandBook(f);
        List<List<Object>> own = b.page("Ghi tay");
        own.clear();
        own.add(new ArrayList<>(List.of("Việc", "Số")));
        own.add(new ArrayList<>(java.util.Arrays.asList("hỏi khách", 5L, null, 2.5)));
        own.add(new ArrayList<>());
        own.add(new ArrayList<>(java.util.Arrays.asList("cộng", new XlsxText.Calc("SUM(B2:B3)", 5L), true, "có \"nháy\" & <dấu>")));
        b.save();
        x.turn(w.data, "1");
        assertNull(x.hand(), "nothing to decide");
        for (int i = 2; i < 5; i++) {
            w.store.rowNote(w.data.rows().get(0).id, "lần " + i, "An");
            excel(w).turn(now(w), String.valueOf(i));
            List<List<Object>> is = new HandBook(f).page("Ghi tay");
            assertEquals("Việc", is.get(0).get(0));
            assertEquals(List.of("hỏi khách", 5L), is.get(1).subList(0, 2));
            assertEquals(2.5, is.get(1).get(3));
            assertEquals(new XlsxText.Calc("SUM(B2:B3)", 5L), is.get(3).get(1));
            assertEquals("có \"nháy\" & <dấu>", is.get(3).get(3));
        }
        assertEquals(1, kept(w).size(), "the colours do not come along: one copy is kept");
    }

    // ------------------------------------------------------------------ at random
    /** Rows shuffled, taken out, columns added; what was typed and only that is found, about the right API. */
    @Test
    void whateverIsDoneToTheTable() throws Exception {
        Random any = new Random(16_18);
        for (int round = 0; round < 150; round++) {
            int rows = 1 + any.nextInt(60), extra = any.nextInt(3);
            List<String> cols = new ArrayList<>(List.of(Columns.KEY, Columns.STT, Columns.METHOD, Columns.PATH, Columns.NOTE, "ACC:A", "ACC:B")), head = new ArrayList<>(List.of("Mã", "STT",
                    "Method", "Path", "Ghi chú", "A · quản lý", "B · nhân viên"));
            List<List<Object>> table = new ArrayList<>();
            for (int i = 0; i < rows; i++) {
                table.add(new ArrayList<>(java.util.Arrays.asList("R" + (i + 2), any.nextInt(5) == 0 ? "" : i + 1, any.nextBoolean() ? "GET" : "POST", "/api/" + any.nextInt(rows), any.nextInt(3) == 0
                        ? "ghi " + i : "", "Done (A)", any.nextBoolean() ? "Missing" : "Denied (B) 403")));
            }
            ProjectWorkbook.Table t = new ProjectWorkbook.Table("Bảng", SheetDef.Type.SUMMARY, head, table, new int[] {5}, Set.of(0), List.of(), null, true, Map.of(), Map.of(), cols);
            HandEdits.Base base = HandEdits.Base.read(HandEdits.Base.of("1", List.of(t)).bytes());
            List<List<Object>> is = new ArrayList<>();
            table.forEach(r -> is.add(new ArrayList<>(r)));
            Map<String, String> typed = new LinkedHashMap<>();
            for (int i = 0; i < any.nextInt(12); i++) {
                int r = any.nextInt(rows), c = 4 + any.nextInt(3);
                String v = "gõ " + round + "." + i;
                is.get(r).set(c, v);
                typed.put(is.get(r).get(0) + "|" + cols.get(c), v);
            }
            Set<Integer> gone = new HashSet<>();
            boolean noCodes = any.nextInt(3) == 0;
            for (int i = 0; i < any.nextInt(4) && !noCodes; i++) {
                int r = any.nextInt(is.size());
                String id = String.valueOf(is.get(r).get(0));
                is.remove(r);
                typed.keySet().removeIf(k -> k.startsWith(id + "|"));
                gone.add(gone.size());
                if (is.isEmpty()) {
                    break;
                }
            }
            List<Object> codes = is.stream().map(r -> r.get(0)).toList();
            Collections.shuffle(is, any);
            boolean clash = false;
            if (noCodes) {                                         // sorted without the hidden column
                Set<String> look = new HashSet<>();
                clash = is.stream().anyMatch(r -> !look.add(r.get(1) + "|" + r.get(2) + "|" + r.get(3)));
                for (int i = 0; i < is.size(); i++) {
                    is.get(i).set(0, codes.get(i));
                }
            }
            List<String> top = new ArrayList<>(head);
            for (int i = 0; i < extra; i++) {
                int c = 1 + any.nextInt(top.size());
                top.add(c, "Cột " + i);
                int n = i;
                is.forEach(r -> r.add(c, "x" + n));
            }
            Path f = dir.resolve("r" + round + ".xlsx");
            Files.write(f, Xlsx.write(List.of(new Xlsx.OutSheet("Bảng", top, is, new int[] {5}))));
            List<HandEdits.Cell> found = HandEdits.compare(base, f).cells();
            Map<String, String> got = new LinkedHashMap<>();
            found.stream().filter(c -> !c.row().isEmpty() && c.sure()).forEach(c -> got.put(c.row() + "|" + c.col(), c.typed()));
            if (is.isEmpty()) {
                continue;
            }
            if (!clash) {
                assertEquals(new java.util.TreeMap<>(typed), new java.util.TreeMap<>(got), "round " + round + " " + found);
            } else {
                got.values().removeAll(typed.values());
                assertTrue(got.isEmpty() || found.stream().filter(HandEdits.Cell::sure).noneMatch(c -> c.typed().startsWith("gõ") && !typed.containsKey(c.row() + "|" + c.col())
                        && uniqueLook(table, c.row())), "round " + round + " " + got);
            }
            assertEquals(extra, found.stream().filter(c -> c.head().equals("Cột bạn thêm")).count());
        }
    }

    private static boolean uniqueLook(List<List<Object>> table, String id) {
        List<Object> of = table.stream().filter(r -> r.get(0).equals(id)).findFirst().orElseThrow();
        return table.stream().filter(r -> r.subList(1, 4).equals(of.subList(1, 4))).count() == 1;
    }

    /** LibreOffice writes "JCRAWL-VONG x/y" for the keywords "JCRAWL-VONG:x/y". */
    @Test
    void aFileSavedByLibreOfficeIsStillKnown() throws Exception {
        for (String tag : List.of("jcrawl-excel-cua-toi:0000000000001", ClientRound.tagOf("p-1", "vong-3_20261224"))) {
            Path f = dir.resolve("lo.xlsx");
            Files.write(f, Xlsx.withTag(Xlsx.write(List.of(new Xlsx.OutSheet("S", List.of("a"), List.of(), new int[] {5}))), tag.replaceFirst(":", " ")));
            assertEquals(tag, Xlsx.readTag(f));
        }
    }

    // ------------------------------------------------------------------ what a cell says
    @Test
    void daysAndNumbersAsTheyAreSeen() {
        assertEquals("2026-12-31", HandEdits.day("31/12/2026"));
        assertEquals("2026-12-31", HandEdits.day("2026-12-31"));
        assertEquals("2026-02-01", HandEdits.day("1.2.2026"));
        assertEquals("", HandEdits.day("31/02/2026x"));
        assertEquals("5", XlsxText.say(5L));
        assertEquals("0.1", XlsxText.say(0.1));
        assertEquals("100000000000000000000", XlsxText.say(1e20));
        assertEquals("a\nb", XlsxText.say("a\r\nb"));
        assertEquals(QaItem.Status.ANSWERED, HandEdits.parse(QaItem.Status.class, themythofcrawl.export.Labels.VI.of(QaItem.Status.ANSWERED)));
    }
}
