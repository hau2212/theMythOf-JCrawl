package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.excel.ListFile;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.XlsxFill;
import themythofcrawl.export.ClientFill;
import themythofcrawl.export.ClientFill.Design;
import themythofcrawl.export.ClientFill.Line;
import themythofcrawl.export.ClientFill.Plan;
import themythofcrawl.export.ClientFill.Put;
import themythofcrawl.export.ClientFill.State;
import themythofcrawl.export.Labels;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.18 (Q1): the results of the project in the columns of the client's own file. */
class V1618ClientFillTest {
    @TempDir
    Path dir;

    private static List<Object> row(Object... v) {
        return new ArrayList<>(Arrays.asList(v));
    }

    private Path file(String name, List<List<Object>> rows) throws Exception {
        List<String> head = new ArrayList<>();
        rows.get(0).forEach(o -> head.add(o == null ? "" : String.valueOf(o)));
        Path f = dir.resolve(name);
        Files.write(f, Xlsx.write(List.of(new Xlsx.OutSheet("Bìa", List.of("Dự án", "Cửa hàng"), List.of(), new int[] {20, 20}),
                new Xlsx.OutSheet("API", head, rows.subList(1, rows.size()), new int[head.size()]))));
        return f;
    }

    private static Plan plan(ProjectData d, Path f, Design x) throws Exception {
        ListFile l = ListFile.open(f, d.list());
        XlsxFill.Look k = XlsxFill.look(f, l.sheet);
        return ClientFill.plan(d, l, k, x == null ? ClientFill.first(d, l, k) : x);
    }

    private static List<String> now(Plan p, int put) {
        return p.lines().stream().map(l -> l.cells().get(put) == null ? null : l.cells().get(put).now()).toList();
    }

    private static List<List<Object>> clientRows() {
        return List.of(row("STT", "Method", "API", "Kết quả", "Ghi chú", "Người phụ trách"),
                row(1, "GET", "/api/users/{userId}", null, null, "Hoa"), row(2, "GET", "/api/admin/stats", "đã xem", null, "Hoa"),
                row(3, "GET", "/api/orders", null, null, "Lan"), row(4, "POST", "/api/orders", null, null, "Lan"),
                row(5, "DELETE", "/api/orders/{id}", null, "hỏi lại", null), row(6, "GET", "/api/chua/he/goi", null, null, null));
    }

    @Test
    void theHeadingsOfTheFileSayWhatGoesWhere() throws Exception {
        ExportWorld w = ExportWorld.open(dir.resolve("p"));
        Path f = file("khach.xlsx", clientRows());
        Plan p = plan(w.data, f, null);
        assertEquals(List.of(new Put(3, "Kết quả", ClientFill.EVERY), new Put(4, "Ghi chú", Columns.NOTE)), p.puts());
        assertEquals(6, p.lines().size());
        assertEquals("Đã gọi được", now(p, 0).get(0), "both accounts alike: said once");
        String who = "Quản lý", who2 = "Nhân viên";
        assertEquals(who + ": Đã gọi được; " + who2 + ": Bị chặn", now(p, 0).get(1));
        assertEquals(who + ": Chưa test; " + who2 + ": Đã gọi được", now(p, 0).get(2));
        assertEquals(who + ": Lỗi; " + who2 + ": Chưa test", now(p, 0).get(3));
        assertEquals(who + ": Chưa test; " + who2 + ": Không test", now(p, 0).get(4), "what was set by hand counts");
        assertFalse(p.lines().get(5).known());
        assertNull(p.lines().get(5).cells().get(0), "an API the project does not know is left alone");
        assertEquals(State.KEPT, p.lines().get(1).cells().get(0).state());
        assertEquals("chỉ quản lý xóa được", now(p, 1).get(4));
        assertEquals(State.KEPT, p.lines().get(4).cells().get(1).state(), "the client wrote there");
        assertNull(p.lines().get(0).cells().get(1), "no note, nothing to write");
        assertEquals(4, p.written());
        assertEquals(1, p.unknown());

        Path to = ClientFill.target(w.store, f, Labels.VI);
        assertEquals("khach_ket-qua.xlsx", to.getFileName().toString());
        byte[] was = Files.readAllBytes(f);
        ClientFill.write(p, to);
        assertTrue(Arrays.equals(was, Files.readAllBytes(f)), "the file of the client is only read");
        List<List<Object>> rows = Xlsx.read(to, 1).rows();
        assertEquals("Đã gọi được", rows.get(1).get(3));
        assertEquals("đã xem", rows.get(2).get(3));
        assertEquals("hỏi lại", rows.get(5).get(4));
        assertEquals(List.of("Dự án", "Cửa hàng"), Xlsx.read(to, 0).rows().get(0));
        assertEquals("khach_ket-qua_2.xlsx", ClientFill.target(w.store, f, Labels.VI).getFileName().toString(), "one that is there is not written over");
        assertEquals("a b_results.xlsm", ClientFill.target(w.store, dir.resolve("a b.XLSM"), Labels.EN).getFileName().toString(), "macros need their own kind of file");

        Plan over = plan(w.data, f, p.design().with(true, true));
        assertEquals(6, over.written());
        assertEquals(2, over.cells(State.OVER));
        ClientFill.write(over, to);
        Plan again = plan(w.data, to, over.design());
        assertEquals(0, again.written(), "filling it again changes nothing");
        assertEquals(6, again.cells(State.SAME));
    }

    @Test
    void whenThereIsNoPlaceForResultsTheyGoToTheRightOfTheList() throws Exception {
        ExportWorld w = ExportWorld.open(dir.resolve("p"));
        Path f = file("k.xlsx", List.of(row("No", "HTTP method", "URL", "Trạng thái dự án"), row("a", "GET", "https://shop.test/api/users/{x}", "Mới"), row("b", "POST", "/api/orders", "Cũ")));
        Plan p = plan(w.data, f, null);
        assertEquals(List.of(new Put(ClientFill.NEW, "Kết quả các tài khoản", ClientFill.EVERY)), p.puts());
        assertEquals(List.of(4), p.at());
        Design x = p.design().puts(List.of(new Put(-1, "Result A", "ACC:A"), new Put(3, "Trạng thái dự án", "ACC:B"), new Put(-1, "Question", Columns.Q_QUESTION), new Put(-1, "Answer", Columns.Q_ANSWER)))
                .lang("en", ClientFill.words(Labels.EN));
        p = plan(w.data, f, x);
        assertEquals(List.of(4, 3, 5, 6), p.at());
        Path to = dir.resolve("out").resolve("k.xlsx");
        ClientFill.write(p, to);
        List<List<Object>> rows = Xlsx.read(to, 1).rows();
        assertEquals(List.of("No", "HTTP method", "URL", "Trạng thái dự án", "Result A", "Question", "Answer"), rows.get(0));
        assertEquals("Mới", rows.get(1).get(3));
        assertEquals("Error", rows.get(2).get(4));
        String asked = Arrays.asList(rows.get(1).toArray()).toString();
        assertTrue(asked.contains("Can a normal user read another user?"), asked);
        assertFalse(asked.contains("nội bộ"), "what the team said to each other stays here");
    }

    /** A row that only has the number of an API we know is not that API. */
    @Test
    void theSameNumberIsNotTheSameApi() throws Exception {
        ExportWorld w = ExportWorld.open(dir.resolve("p"));
        Path f = file("k.xlsx", List.of(row("STT", "Method", "Path", "Kết quả"), row(1, "GET", "/api/khac/{id}", null), row(2, "GET", "/api/users/{ma}", null), row(3, "POST", "/api/orders", null),
                row(4, "GET", "/api/orders", null), row(5, "GET", "/api/orders/{id}", null)));
        Plan p = plan(w.data, f, null);
        String who = "Quản lý", who2 = "Nhân viên";
        assertEquals(Arrays.asList(null, "Đã gọi được", who + ": Lỗi; " + who2 + ": Chưa test", who + ": Chưa test; " + who2 + ": Đã gọi được", null), now(p, 0));
    }

    @Test
    void aColumnThatTakesCertainWordsGetsThose() throws Exception {
        ExportWorld w = ExportWorld.open(dir.resolve("p"));
        Path f = dir.resolve("k.xlsx");
        Files.write(f, Xlsx.write(List.of(new Xlsx.OutSheet("API", List.of("STT", "Method", "Path", "Kết quả Quản lý"),
                List.of(row(1, "GET", "/api/users/{id}", null), row(2, "GET", "/api/orders", null), row(3, "POST", "/api/orders", null)), new int[] {6, 8, 40, 20},
                new Xlsx.Layout(true, java.util.Set.of(), Map.of(), null, false, List.of(new Xlsx.Choice(3, List.of("Pass", "Fail", "N/A", "Not tested"))))))));
        Plan p = plan(w.data, f, null);
        assertEquals("ACC:A", p.puts().get(0).what(), "the heading names the account");
        assertEquals(List.of("Pass", "Not tested", "Fail"), now(p, 0));
        assertEquals("", p.refused(0));
        assertEquals("", p.design().words().get(AccStatus.DENIED), "nobody can tell what a blocked call is here");
        p = plan(w.data, f, p.design().words(ClientFill.words(Labels.VI)));
        assertEquals("Pass, Fail, N/A, Not tested", p.refused(0));
        Map<AccStatus, String> vi = ClientFill.words(List.of("Đạt", "Không đạt", "Chưa kiểm tra", "Đang kiểm tra", "Bỏ qua", "Khác"));
        assertEquals(List.of("Đạt", "", "Không đạt", "Chưa kiểm tra", "Đang kiểm tra", "Bỏ qua"), Arrays.stream(AccStatus.values()).map(vi::get).toList());
    }

    @Test
    void whatWorksItselfOutAndWhatIsJoinedIsLeftAlone() throws Exception {
        ExportWorld w = ExportWorld.open(dir.resolve("p"));
        Path f = file("k.xlsx", List.of(row("STT", "Method", "Path", "Kết quả"), row(1, "GET", "/api/users/{id}", Xlsx.Formula.of("1+1", 2)), row(2, "GET", "/api/admin/stats", null),
                row(3, "GET", "/api/orders", null), row(4, "POST", "/api/orders", null)));
        ListFile l = ListFile.open(f, w.data.list());
        XlsxFill.Look k = XlsxFill.look(f, l.sheet), joined = new XlsxFill.Look(k.formulas(), k.spread(), List.of(new XlsxFill.Area(3, 3, 4, 3), new XlsxFill.Area(5, 3, 5, 6)), k.allowed(), 7);
        Plan p = ClientFill.plan(w.data, l, joined, ClientFill.first(w.data, l, joined).with(true, true));
        assertEquals(List.of(State.FORMULA, State.JOINED, State.JOINED, State.NEW), p.lines().stream().map(x -> x.cells().get(0).state()).toList());
        Path to = dir.resolve("o.xlsx");
        ClientFill.write(p, to);
        assertEquals(2L, Xlsx.read(to, 1).rows().get(1).get(3));
        assertTrue(XlsxFill.look(to, 1).formula(2, 3));
    }

    @Test
    void whatLooksLikeASecretIsCovered() throws Exception {
        ExportWorld w = ExportWorld.open(dir.resolve("p"));
        ProjectData.Row r = w.data.rows().stream().filter(x -> x.path.equals("/api/admin/stats")).findFirst().orElseThrow();
        String token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJraGFjaC1oYW5nIn0.c2lnbmF0dXJlLWdpYS1sYXA";
        w.store.rowNote(r.id, "gọi bằng Authorization: Bearer " + token, "An");
        ProjectData d = ProjectData.build(w.data.config(), w.data.locals(), w.store.records(), "An");
        Path f = file("k.xlsx", clientRows());
        Plan p = plan(d, f, null);
        assertEquals(1, p.covered());
        assertFalse(now(p, 1).get(1).contains(token), now(p, 1).get(1));
        assertTrue(now(p, 1).get(1).contains("[đã che]"));
        assertTrue(now(plan(d, f, p.design().with(false, false)), 1).get(1).contains(token), "the user can want it as it is");
    }

    @Test
    void theChoiceIsKeptForTheNextVersionOfTheFile() throws Exception {
        ExportWorld w = ExportWorld.open(dir.resolve("p"));
        Path f = file("khach.xlsx", clientRows());
        assertNull(ClientFill.kept(w.store.dir(), f, "API"));
        Plan p = plan(w.data, f, null);
        Map<AccStatus, String> words = new java.util.EnumMap<>(p.design().words());
        words.put(AccStatus.DONE, "Pass");
        words.put(AccStatus.MISSING, "");
        Design x = p.design().words(words).with(true, false).puts(List.of(new Put(3, "Kết quả", "ACC:A"), new Put(4, "Ghi chú", Columns.NOTE), new Put(-1, "Thêm", Columns.BUGS), new Put(5, "Người phụ trách", "ACC:Z")));
        ClientFill.keep(w.store.dir(), f, "API", x);
        assertEquals(x, ClientFill.kept(w.store.dir(), f, "API"));
        assertNull(ClientFill.kept(w.store.dir(), f, "Bìa"));
        // the client put a column in and moved the notes to the front
        List<List<Object>> rows = new ArrayList<>();
        clientRows().forEach(r -> rows.add(row(r.get(4), r.get(0), r.get(1), r.get(2), "mới", r.get(3))));
        rows.get(0).set(4, "Phiên bản");
        ListFile l = ListFile.open(file("khach.xlsx", rows), w.data.list());
        assertEquals(List.of(new Put(5, "Kết quả", "ACC:A"), new Put(0, "Ghi chú", Columns.NOTE), new Put(-1, "Thêm", Columns.BUGS)), ClientFill.again(x, w.data, l).puts(), "an account that is gone is not asked for");
        for (int i = 0; i < 50; i++) {
            ClientFill.keep(w.store.dir(), dir.resolve("f" + i + ".xlsx"), "S", x);
        }
        assertNull(ClientFill.kept(w.store.dir(), f, "API"), "not kept for ever");
        Files.writeString(w.store.dir().resolve(ClientFill.FILE), "{hỏng");
        assertNull(ClientFill.kept(w.store.dir(), f, "API"));
        ClientFill.keep(w.store.dir(), f, "API", x);
        assertEquals(x, ClientFill.kept(w.store.dir(), f, "API"));
    }

    /** Real paths of public APIs: with the list loaded, with another version of the file, and with no list at all, each API gets its own result. */
    @Test
    void everyApiGetsItsOwnResult() throws Exception {
        Map<String, String[]> calls = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(getClass().getResourceAsStream("/nhan_dien_that.tsv.gz")), StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null;) {
                String[] c = s.split("\t", -1);
                calls.putIfAbsent(c[1], c);
            }
        }
        List<String> all = new ArrayList<>(calls.keySet());
        Random rnd = new Random(7);
        Collections.shuffle(all, rnd);
        all = all.subList(0, Math.min(1500, all.size()));
        List<List<Object>> rows = new ArrayList<>(List.of(row("STT", "Method", "Path", "Kết quả", "Ghi chú")));
        for (int i = 0; i < all.size(); i++) {
            String[] mp = all.get(i).split(" ", 2);
            rows.add(row(i + 1, mp[0], mp[1], null, null));
        }
        Workspaces ws = new Workspaces(themythofcrawl.app.Prefs.memory(), themythofcrawl.app.Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir.resolve("w"));
        FileStorage st = ws.start("p", "Real");
        Engine e = V110ProjectTest.engine();
        try {
            e.open(st);
            e.setTargets(TargetList.fromRows(rows, "chuan.xlsx", "S"));
            for (int i = 0; i < all.size(); i += 2) {
                String[] c = calls.get(all.get(i));
                V110ProjectTest.cap(e, c[2], c[4], i % 4 == 0 ? 200 : 403);
            }
            e.flush();
        } finally {
            e.close();
        }
        ProjectStore ps = ProjectStore.open(ProjectStore.projectDirOf(st.dir()));
        ProjectData d = ProjectData.build(ps.config(), ProjectData.loadLocal(st.dir()), ps.records(), "An");
        Map<String, String> want = new LinkedHashMap<>();
        for (ProjectData.Row r : d.listRows()) {
            want.put(r.method + " " + r.path, ClientFill.words(Labels.VI).get(r.cell(d.letters().get(0)).status));
        }
        assertEquals(all.size(), want.size());
        Map<String, String> once = new LinkedHashMap<>();        // "/a/{x}" and "/a/{y}" are one API: the calls stand at the first, the client reads both
        want.forEach((k, v) -> once.merge(k.replaceAll("\\{[^/{}]*\\}", "{}"), v, (a, b) -> a.equals("Chưa test") ? b : a));
        want.replaceAll((k, v) -> once.get(k.replaceAll("\\{[^/{}]*\\}", "{}")));
        assertTrue(want.values().stream().filter("Đã gọi được"::equals).count() > all.size() / 8 && want.values().stream().filter("Bị chặn"::equals).count() > all.size() / 8);

        Design x = new Design(List.of(new Put(3, "Kết quả", "ACC:" + d.letters().get(0))), false, true, "vi", ClientFill.words(Labels.VI));
        same(want, said(plan(d, file("a.xlsx", rows), x)));
        // the next version: other order, a new column before the path, rows gone, rows new
        List<List<Object>> next = new ArrayList<>(rows.subList(1, rows.size()));
        Collections.shuffle(next, rnd);
        next = new ArrayList<>(next.subList(0, next.size() - 200));
        List<List<Object>> v2 = new ArrayList<>(List.of(row("Method", "Mô tả", "Path", "Kết quả", "STT")));
        for (int i = 0; i < next.size(); i++) {
            v2.add(row(next.get(i).get(1), "mô tả " + i, next.get(i).get(2), null, i + 1));
        }
        v2.add(row("GET", "", "/hoan/toan/moi/{x}", null, 9999));
        Map<String, String> got = said(plan(d, file("b.xlsx", v2), x));
        assertNull(got.remove("GET /hoan/toan/moi/{x}"));
        assertEquals(next.size(), got.size());
        got.forEach((k, v) -> assertEquals(want.get(k), v, k));
        // no list in the project: by what each row of the file calls
        e = V110ProjectTest.engine();
        try {
            e.open(st);
            e.setTargets(null);
            e.flush();
        } finally {
            e.close();
        }
        ProjectData bare = ProjectData.build(ps.config(), ProjectData.loadLocal(st.dir()), ps.records(), "An");
        assertFalse(bare.hasList());
        Plan p = plan(bare, dir.resolve("a.xlsx"), x);
        int met = 0;
        for (Line l : p.lines()) {
            String k = l.api().methodLabel() + " " + l.api().path(), w = want.get(k), n = l.cells().get(0) == null ? null : l.cells().get(0).now();
            if (!"Chưa test".equals(w)) {
                assertTrue(l.known(), k);
                assertTrue(n.equals(w) || n.contains(w), k + ": " + w + " / " + n);
                met += n.equals(w) ? 1 : 0;
            } else {
                assertNotEquals("x", n);
            }
        }
        System.out.println(all.size() + " real APIs, " + want.values().stream().filter(v -> !v.equals("Chưa test")).count() + " called, " + met + " the same without a list");
    }

    private static void same(Map<String, String> want, Map<String, String> got) {
        List<String> no = want.keySet().stream().filter(k -> !want.get(k).equals(got.get(k))).map(k -> k + ": " + want.get(k) + " / " + got.get(k)).toList();
        assertEquals(List.of(), no.subList(0, Math.min(8, no.size())), no.size() + " are not the same");
        assertEquals(want.size(), got.size());
    }

    private static Map<String, String> said(Plan p) {
        Map<String, String> m = new LinkedHashMap<>();
        p.lines().forEach(l -> m.put(l.api().methodLabel() + " " + l.api().path(), l.cells().get(0) == null ? null : l.cells().get(0).now()));
        return m;
    }
}
