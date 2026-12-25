package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SheetDef;

/** V_16.20: every report in one file: its contents, the names of its sheets, both languages. */
class V1620MasterWorkbookTest {
    @TempDir
    Path dir;

    private static ExportRunner.Made made(MainPanel ui, ExportSpec s) throws Exception {
        HereSheets here = ListWorld.get(() -> new HereSheets(ui));
        ProjectData d = ui.project.ready() ? ui.project.buildNow() : ProjectData.build(new themythofcrawl.project.ProjectConfig(), List.of(), Map.of(), "");
        return ExportRunner.make(d, s, ExportEdits.NONE, ExportRunner.Extra.NONE.here(here), true);
    }

    private static void queue(ServerWorld w) throws Exception {
        byte[] rs = "HTTP/1.1 200 OK\r\n\r\n{}".getBytes();
        List<LoggerExportDialog.Row> l = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            byte[] rq = ("GET /api/v1/late/" + i + " HTTP/1.1\r\nHost: shop.example.test\r\n\r\n").getBytes();
            l.add(new LoggerExportDialog.Row(new themythofcrawl.model.Service(ServerWorld.HOST, 443, true), rq, rs, 1_766_000_000_000L + i, 1_766_000_000_000L + i, "PROXY", "Burp proxy"));
        }
        FakeTracking.edt(() -> w.t.ui.addToPushList(l));
        w.idle();
        assertFalse(ListWorld.get(() -> w.t.ui.pushList.items()).isEmpty());
    }

    /** Every sheet there is, switched on. */
    private static ExportSpec every(MainPanel ui) throws Exception {
        ExportSpec s = ListWorld.get(() -> ui.exportPage.designs.state(ExportSpec.ALL).spec());
        s = s.sheets(s.sheets().stream().map(x -> x.on(true)).toList());
        for (SheetDef.Type t : SheetDef.Type.values()) {
            if (s.sheets().stream().noneMatch(x -> x.type() == t) && t != SheetDef.Type.NEWS && t.group != SheetDef.Type.Group.DAY) {
                List<ExportSpec.Sheet> l = new ArrayList<>(s.sheets());
                l.add(s.fresh(t, "", "", "", ""));
                s = s.sheets(l);
            }
        }
        return s;
    }

    @Test
    void theContentsNameEverySheetAndLeadToIt() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            queue(w);
            for (String lang : List.of("vi", "en")) {
                ExportSpec s = every(w.t.ui).lang(lang);
                ExportRunner.Made m = made(w.t.ui, s);
                assertEquals(SheetDef.Type.CONTENTS, m.tables().get(0).type());
                Path f = Files.write(dir.resolve("tat-ca-" + lang + ".xlsx"), ProjectWorkbook.xlsx(m.tables()));
                List<String> names = Xlsx.sheetNames(f);
                assertEquals(m.tables().stream().map(ProjectWorkbook.Table::name).toList(), names, "nothing had to be renamed when it was written");
                assertTrue(names.size() > 25, names.toString());
                assertEquals(lang.equals("vi") ? "Mục lục" : "Contents", names.get(0));
                List<List<Object>> rows = m.tables().get(0).rows();
                assertTrue(rows.toString().contains(lang.equals("vi") ? "Tất cả báo cáo" : "All reports") && rows.toString().contains(s.labels().name), rows.toString());
                List<Xlsx.Link> links = rows.stream().filter(r -> !r.isEmpty() && r.get(0) instanceof Xlsx.Link).map(r -> (Xlsx.Link) r.get(0)).toList();
                assertEquals(names.subList(1, names.size()), links.stream().map(Xlsx.Link::text).toList(), "each sheet once, in the order of the file");
                String xml = part(f, "xl/worksheets/sheet1.xml");
                for (int i = 1; i < names.size(); i++) {
                    String n = names.get(i);
                    assertEquals("'" + n.replace("'", "''") + "'!A1", links.get(i - 1).location());
                    assertTrue(xml.contains("location=\"" + links.get(i - 1).location().replace("&", "&amp;") + "\""), n);
                    ProjectWorkbook.Table t = m.tables().get(i);
                    Object count = rows.stream().filter(r -> !r.isEmpty() && r.get(0) instanceof Xlsx.Link l && l.text().equals(n)).findFirst().orElseThrow().get(1);
                    assertEquals(t.cols().isEmpty() ? null : (Object) t.rows().size(), count, n);
                }
            }
        }
    }

    /** What JCrawl itself says in an English file is English; what people wrote stays as they wrote it. */
    @Test
    void anEnglishFileHasNoVietnameseOfOurs() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            queue(w);
            Set<String> vi = cells(made(w.t.ui, every(w.t.ui).lang("vi")));
            Set<String> theirs = new HashSet<>();
            for (var g : w.t.engine.groups()) {
                theirs.add(g.branch());
            }
            List<String> left = new ArrayList<>();
            for (String s : cells(made(w.t.ui, every(w.t.ui).lang("en")))) {
                String at = s.substring(0, s.indexOf('\t')), says = s.substring(s.indexOf('\t') + 1);
                if (says.chars().anyMatch(c -> c > 127 && Character.isLetter(c)) && !written(says, w, theirs)) {
                    left.add(at + ": " + says);
                }
            }
            assertTrue(left.isEmpty(), left.size() + " cells\n" + String.join("\n", left.subList(0, Math.min(60, left.size()))));
            assertTrue(vi.size() > 300, "" + vi.size());
        }
    }

    private static boolean written(String s, ServerWorld w, Set<String> branches) {
        String x = s;
        List<String> own = new ArrayList<>(branches);
        own.addAll(List.of(ListWorld.CART, ListWorld.ORDER, ListWorld.PROD, ListWorld.USER, "Bình", "Giỏ hàng", "Đơn đã mua: chi tiết", "Người dùng: xem hồ sơ", "Kiểm tra máy chủ", "Sản phẩm: chi tiết", "Nhân viên", "VỊ TRÍ"));
        own.sort(java.util.Comparator.comparingInt(String::length).reversed());
        for (String o : own) {
            x = x.replace(o, "");
            for (String part : o.split(" > |: ")) {
                x = x.replace(part, "");
            }
        }
        x = x.replaceAll("ghi chú \\d+", "");
        return x.chars().noneMatch(c -> c > 127 && Character.isLetter(c));
    }

    private static Set<String> cells(ExportRunner.Made m) {
        Set<String> l = new java.util.LinkedHashSet<>();
        for (ProjectWorkbook.Table t : m.tables()) {
            l.add("tên sheet\t" + t.name());
            for (int c = 0; c < t.header().size(); c++) {
                l.add(t.type() + " tiêu đề\t" + t.header().get(c));
            }
            for (List<Object> r : t.rows()) {
                for (int c = 0; c < r.size(); c++) {
                    l.add(t.type() + " " + (c < t.cols().size() ? t.cols().get(c) : "" + c) + "\t" + ExportRunner.text(r.get(c)).replace('\t', ' '));
                }
            }
        }
        return l;
    }

    @Test
    void theNamesOfTheSheetsAreThoseExcelTakes() throws Exception {
        try (ServerWorld w = new ServerWorld().open(dir)) {
            List<String> hard = List.of("Lỗi: vòng 1/2", "Lỗi: vòng 1/2", "LỖI_ VÒNG 1_2", "History", "history", "'trong nháy'", "   ", "Tên này dài hơn ba mươi mốt ký tự nên bị cắt", "Tên này dài hơn ba mươi mốt ký tự nên bị cắt khác",
                    "Ba mươi ký tự rồi tới emoji 12\uD83D\uDE00\uD83D\uDE00", "a[b]c*d?e\\f", "dòng một\ndòng hai", "Mục lục", "Danh sách đẩy", "O'Brien & <con> \"x\"", "x".repeat(200), "ba mươi mốt ký tự kết thúc là ' ");
            ExportSpec s = ListWorld.get(() -> w.t.ui.exportPage.designs.state(ExportSpec.ALL).spec());
            List<ExportSpec.Sheet> l = new ArrayList<>(List.of(s.sheets().get(0)));
            for (String n : hard) {
                l.add(s.fresh(SheetDef.Type.APIS, "", "", "", "").named(n, n));
                s = s.sheets(l);
            }
            ExportRunner.Made m = made(w.t.ui, s);
            assertEquals(hard.size() + 1, m.tables().size());
            Set<String> seen = new HashSet<>();
            for (ProjectWorkbook.Table t : m.tables()) {
                String n = t.name();
                assertTrue(seen.add(n.toLowerCase(Locale.ROOT)), n + " is there twice");
                assertTrue(!n.isBlank() && n.length() <= 31 && !n.matches("(?s).*[\\\\/?*\\[\\]:\\p{Cntrl}].*") && !n.startsWith("'") && !n.endsWith("'") && !n.equalsIgnoreCase("history"), "[" + n + "]");
                assertFalse(Character.isHighSurrogate(n.charAt(n.length() - 1)), n);
            }
            Path f = Files.write(dir.resolve("ten.xlsx"), ProjectWorkbook.xlsx(m.tables()));
            assertEquals(m.tables().stream().map(ProjectWorkbook.Table::name).toList(), Xlsx.sheetNames(f));
            assertTrue(m.problems().stream().filter(p -> p.text().startsWith("Tên sheet")).count() >= 12, m.problems().toString());
            assertFalse(m.stopped(), m.problems().toString());
        }
    }

    /** A design is made once and used for years: what is missing today is said, and does not stop the others. */
    @Test
    void aReportWithoutNumbersIsLeftOutAndSaid() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ExportSpec all = ListWorld.get(() -> w.t.ui.exportPage.designs.state(ExportSpec.ALL).spec());
            ExportRunner.Made m = made(w.t.ui, all);
            assertFalse(m.stopped());
            assertTrue(m.tables().stream().noneMatch(t -> t.type() == SheetDef.Type.R_LIST));
            assertTrue(m.problems().stream().anyMatch(p -> p.text().contains("chưa có số liệu nên không có trong file")), m.problems().toString());
            ExportDraft.State only = ListWorld.get(() -> w.t.ui.exportPage.designs.state(ExportSpec.ROUND));
            ExportRunner.Made none = made(w.t.ui, only.spec());
            assertTrue(none.tables().isEmpty() && none.stopped(), none.problems().toString());
            // nothing of the team is in a file for the client, whatever a design says
            ExportSpec client = ListWorld.get(() -> w.t.ui.exportPage.designs.state("khach-hoi-dap").spec());
            List<ExportSpec.Sheet> l = new ArrayList<>(client.sheets());
            for (SheetDef.Type t : SheetDef.Type.values()) {
                l.add(new ExportSpec.Sheet("x" + t, t, "", "", "", "", true, Columns.of(t).stream().map(c -> ExportSpec.Col.of(c, true)).toList()));
            }
            for (ProjectWorkbook.Table t : made(w.t.ui, client.sheets(l)).tables()) {
                assertFalse(t.type().teamOnly(), t.name());
            }
        }
    }

    private static String part(Path f, String name) throws Exception {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f.toFile())) {
            return new String(z.getInputStream(z.getEntry(name)).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }
}
