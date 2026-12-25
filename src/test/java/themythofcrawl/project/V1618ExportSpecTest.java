package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportSpec.Stand;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.Labels;

/** V_16.18 A1 to A6: how a file is to look, what is changed in it by hand, and that both are kept. */
class V1618ExportSpecTest {
    private static ExportRunner.Extra extra() {
        return new ExportRunner.Extra(ExportWorld.log(), null, null, java.util.Set.of());
    }

    static ProjectWorkbook.Table table(ExportRunner.Made m, SheetDef.Type t) {
        return m.tables().stream().filter(x -> x.type() == t).findFirst().orElseThrow(() -> new AssertionError("no sheet " + t));
    }

    static List<String> shown(ProjectWorkbook.Table t) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < t.header().size(); i++) {
            if (!t.hidden().contains(i)) {
                l.add(t.header().get(i));
            }
        }
        return l;
    }

    static String cell(ProjectWorkbook.Table t, String key, String col) {
        int c = t.cols().indexOf(col);
        assertTrue(c >= 0, col + " in " + t.cols());
        for (int r = 0; r < t.rows().size(); r++) {
            if (t.key(r).equals(key)) {
                return ExportRunner.text(t.rows().get(r).get(c));
            }
        }
        return null;
    }

    static List<String> keys(ProjectWorkbook.Table t) {
        List<String> l = new ArrayList<>();
        for (int r = 0; r < t.rows().size(); r++) {
            l.add(t.key(r));
        }
        return l;
    }

    // ------------------------------------------------------------------ the same as before
    @Test
    void theReportOfTheProjectIsTheOneItAlwaysWas(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        w.data.config().sheets.clear();
        w.data.config().sheets.addAll(ExportWorld.everySheet());
        ProjectWorkbook.Options old = ProjectWorkbook.Options.internal(w.data).withLog(ExportWorld.log());
        List<ProjectWorkbook.Table> was = ProjectWorkbook.tables(w.data, w.data.config().sheets, old);
        ExportRunner.Made now = ExportRunner.make(w.data, ExportSpec.team(w.data.config()), ExportEdits.NONE, extra(), true);
        assertEquals(lines(was), lines(now.tables()));
        assertEquals(ExportWorld.parts(ProjectWorkbook.xlsx(was)), ExportWorld.parts(ProjectWorkbook.xlsx(now.tables())));
        assertEquals(List.of("Tên sheet \"Tổng hợp\" bị trùng, quá dài hoặc có ký tự Excel không cho, trong file sẽ là \"Tổng hợp (2)\""), now.problems().stream().map(ExportRunner.Problem::text).toList());
        assertEquals(0, now.dropped() + now.edited() + now.added());
    }

    private static List<String> lines(List<ProjectWorkbook.Table> t) {
        return List.of(ExportWorld.text(t).split("\n"));
    }

    @Test
    void theReportOfTheProjectCanBecomeThatOfEverybody(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectConfig cfg = w.data.config();
        cfg.sheets.clear();
        cfg.sheets.addAll(ExportWorld.everySheet());
        ExportSpec s = ExportSpec.team(cfg);
        s.into(cfg);
        assertEquals(s, ExportSpec.team(cfg), "nothing changed: nothing changes");
        ExportSpec other = s.sheet("summary", x -> x.col(x.col(Columns.NOTE).named("Lời dặn", "")).col(x.col(Columns.HOST).on(true))).move("summary", Columns.PATH, Columns.STT)
                .sheet("log", x -> x.on(false)).sheet("b1", x -> x.named("Chép tay", ""));
        other.into(cfg);
        ExportSpec back = ExportSpec.team(cfg);
        for (ExportSpec.Sheet x : other.sheets()) {
            ExportSpec.Sheet y = back.sheet(x.id());
            assertEquals(x.vi(), y.vi());
            assertEquals(x.on(), y.on(), x.id());
            assertEquals(x.cols().stream().map(c -> c.id() + c.vi() + c.on()).toList(), y.cols().stream().map(c -> c.id() + c.vi() + c.on()).toList(), x.id());
        }
        ProjectWorkbook.Table t = table(ExportRunner.make(w.data, back, ExportEdits.NONE, extra(), false), SheetDef.Type.SUMMARY);
        assertEquals(List.of("Path", "STT", "Method"), shown(t).subList(0, 3));
        assertTrue(shown(t).contains("Lời dặn") && shown(t).contains("Host"));
        // the usual look of the other sheets is still the usual one
        assertEquals("", cfg.sheets.stream().filter(d -> d.id().equals("diff")).findFirst().orElseThrow().profile());
        assertNotEquals("", cfg.sheets.stream().filter(d -> d.id().equals("summary")).findFirst().orElseThrow().profile());
        // twice the same is once
        int profiles = cfg.profiles.size();
        back.into(cfg);
        assertEquals(profiles, cfg.profiles.size());
        assertEquals(back, ExportSpec.team(cfg));
    }

    // ------------------------------------------------------------------ columns
    @Test
    void theClientSeesNothingOfTheTeam(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        for (ExportSpec s : List.of(ExportSpec.ask(), ExportSpec.report())) {
            for (String lang : List.of("vi", "en")) {
                for (ProjectWorkbook.Pictures p : ProjectWorkbook.Pictures.values()) {
                    ExportSpec all = s.lang(lang).pictures(p, 320).sheets(s.sheets().stream().map(x -> x.on(true)).toList());
                    // even when every column is switched on, those of the team need their own yes
                    ExportSpec greedy = all.sheets(all.sheets().stream().map(x -> x.cols(x.cols().stream().map(c -> c.on(true)).toList())).toList());
                    for (ExportSpec x : List.of(all, greedy)) {
                        ExportRunner.Made m = ExportRunner.make(w.data, x, ExportEdits.NONE, extra(), false);
                        String text = ExportWorld.text(m.tables());
                        for (String no : List.of("Bình", "nội bộ:", "đặt tay", "trên Google Sheet", "xem lại với", "set by hand", "Trả 500 khi giỏ trống", "2026-05-04T")) {
                            assertFalse(text.contains(no), s.id() + " " + lang + " " + p + " says " + no);
                        }
                        for (ProjectWorkbook.Table t : m.tables()) {
                            t.cols().forEach(c -> assertFalse(Columns.internal(c), t.name() + ": " + c));
                        }
                    }
                }
            }
        }
        ExportSpec yes = ExportSpec.ask().sheet("qa", x -> x.col(x.col(Columns.Q_SEVERITY).on(true).sure(true)));
        assertTrue(shown(table(ExportRunner.make(w.data, yes, ExportEdits.NONE, extra(), false), SheetDef.Type.QA)).contains("Mức độ"));
    }

    @Test
    void aColumnOfALaterVersionWaitsToBeLookedAt(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec old = ExportSpec.ask().sheet("qa", x -> x.cols(x.cols().stream().filter(c -> !c.id().equals(Columns.Q_DUE) && !c.id().equals(Columns.Q_THREAD)).toList()));
        ExportSpec.Sheet q = old.sheet("qa");
        assertEquals(Stand.NEW, old.stand(q, Columns.Q_DUE));
        assertEquals(Stand.INTERNAL, old.stand(q, Columns.Q_THREAD));
        assertEquals(Stand.IN, old.stand(q, Columns.Q_ANSWER));
        assertEquals(Stand.OUT, old.stand(q, Columns.Q_API));
        assertTrue(old.all(q).contains(Columns.Q_DUE));
        assertFalse(shown(table(ExportRunner.make(w.data, old, ExportEdits.NONE, extra(), false), SheetDef.Type.QA)).contains("Hạn"));
        ExportSpec yes = old.sheet("qa", x -> x.col(ExportSpec.Col.of(Columns.Q_DUE, true)));
        assertTrue(shown(table(ExportRunner.make(w.data, yes, ExportEdits.NONE, extra(), false), SheetDef.Type.QA)).contains("Hạn"));
    }

    @Test
    void columnsHaveTheOrderNamesAndWidthsOfTheUser(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportDraft d = new ExportDraft(ExportSpec.ask(), ExportEdits.NONE);
        assertEquals(List.of("Câu", "Chức năng", "Câu hỏi", "Ảnh", "Khách hàng trả lời", "Người trả lời", "Ngày trả lời"),
                shown(table(ExportRunner.make(w.data, d.spec(), d.edits(), extra(), false), SheetDef.Type.QA)));
        d.look(s -> s.move("qa", Columns.Q_ANSWER, Columns.Q_NO).move("qa", Columns.Q_NO, null).sheet("qa", x -> x.col(x.col(Columns.Q_QUESTION).named("Nội dung", "What we ask").width(77))));
        String own = d.addColumn("qa", "Ghi chú", "Remark", "", true, Columns.Q_QUESTION), fixed = d.addColumn("qa", "Đợt", "Phase", "Đợt 2", false, null);
        ProjectWorkbook.Table t = table(ExportRunner.make(w.data, d.spec(), d.edits(), extra(), false), SheetDef.Type.QA);
        assertEquals(List.of("Khách hàng trả lời", "Chức năng", "Nội dung", "Ghi chú", "Ảnh", "Người trả lời", "Ngày trả lời", "Câu", "Đợt"), shown(t));
        assertEquals(77, t.widths()[t.cols().indexOf(Columns.Q_QUESTION)]);
        assertEquals("Đợt 2", cell(t, "qa-0000000001", fixed));
        assertEquals("", cell(t, "qa-0000000001", own));
        assertEquals(List.of("Client answer", "Function", "What we ask", "Remark", "Images", "Answered by", "Answered on", "Q no.", "Phase"),
                shown(table(ExportRunner.make(w.data, d.spec().lang("en"), d.edits(), extra(), false), SheetDef.Type.QA)));
        // no two headings are the same: a file that comes back is read by them
        d.look(s -> s.sheet("qa", x -> x.col(x.col(fixed).named("câu hỏi", "")).col(x.col(own).named("Nội dung", ""))));
        assertEquals(shown(table(ExportRunner.make(w.data, d.spec(), d.edits(), extra(), false), SheetDef.Type.QA)).size(),
                shown(table(ExportRunner.make(w.data, d.spec(), d.edits(), extra(), false), SheetDef.Type.QA)).stream().map(Labels::plain).distinct().count());
        d.removeColumn("qa", own);
        assertFalse(d.spec().sheet("qa").cols().stream().anyMatch(c -> c.id().equals(own)));
    }

    // ------------------------------------------------------------------ rows and cells
    @Test
    void whatIsChangedInTheFileDoesNotTouchTheProject(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        String before = ExportWorld.text(ProjectWorkbook.tables(w.data, ExportWorld.everySheet(), ProjectWorkbook.Options.internal(w.data)));
        ProjectData.Row users = w.data.rows().stream().filter(r -> r.path.equals("/api/users/{id}")).findFirst().orElseThrow();
        ProjectData.Row orders = w.data.rows().stream().filter(r -> r.method.equals("POST")).findFirst().orElseThrow();
        ExportSpec s = ExportSpec.team(w.data.config());
        ExportEdits e = ExportEdits.NONE.cell(users.id, Columns.NOTE, "", "Xem lại").cell(users.id, Columns.ACC_PREFIX + "B", ExportRunner.text(w.data.row(users.id).cell("B").text("B")), "Denied (B)")
                .cell("qa-0000000001", Columns.Q_QUESTION, "User thường xem được user khác?\nCó đúng thiết kế không?", "Vì sao xem được?")
                .drop(List.of(orders.id, "qa-0000000002")).caption("qa-0000000001", w.data.allQa().get(0).item().imgs().get(0).name(), "Bước đầu");
        ExportRunner.Made m = ExportRunner.make(w.data, s, e, extra(), false);
        ProjectWorkbook.Table sum = table(m, SheetDef.Type.SUMMARY);
        assertEquals("Xem lại", cell(sum, users.id, Columns.NOTE));
        assertEquals("Denied (B)", cell(sum, users.id, Columns.ACC_PREFIX + "B"));
        assertEquals("1", cell(sum, users.id, ProjectWorkbook.REACHED_N), "the overview counts it");
        assertNull(cell(sum, orders.id, Columns.PATH));
        // left out in one sheet is left out everywhere
        String all = ExportWorld.text(m.tables().stream().filter(t -> t.type() != SheetDef.Type.LOG).toList());
        assertFalse(all.contains("Lấy từ kho dữ liệu"), "the question that was dropped");
        assertFalse(all.contains("[DONE_GREEN]POST") || keys(table(m, SheetDef.Type.ACCOUNT)).contains(orders.id));
        // a changed question is changed in the table, in its block, and nowhere is the old one
        assertFalse(all.contains("User thường xem được user khác?"));
        assertEquals("Vì sao xem được?", cell(table(m, SheetDef.Type.QA), "qa-0000000001", Columns.Q_QUESTION));
        assertTrue(ExportWorld.text(List.of(table(m, SheetDef.Type.QA_DETAIL))).contains("Vì sao xem được?"));
        assertTrue(all.contains("Bước đầu"));
        // the numbers of the questions stay when one is gone
        assertEquals("1", cell(table(m, SheetDef.Type.QA), "qa-0000000001", Columns.Q_NO));
        assertEquals("3", cell(table(m, SheetDef.Type.QA), "qa-0000000004", Columns.Q_NO));
        assertEquals(2, m.dropped());
        assertEquals(3, m.edited());
        assertEquals(List.of(), m.stale());
        assertEquals(before, ExportWorld.text(ProjectWorkbook.tables(w.data, ExportWorld.everySheet(), ProjectWorkbook.Options.internal(w.data))));
    }

    /** The numbers of the overview are formulas: what is written next to each has to be what Excel comes to, whatever was changed. */
    @Test
    void theOverviewCountsWhatIsInTheFile(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.team(w.data.config());
        Random rnd = new Random(5);
        List<String> rows = w.data.visibleRows().stream().map(r -> r.id).toList();
        for (int i = 0; i < 60; i++) {
            ExportEdits e = ExportEdits.NONE;
            for (String r : rows) {
                if (rnd.nextInt(4) == 0) {
                    e = e.drop(List.of(r));
                }
                for (String l : List.of("A", "B")) {
                    if (rnd.nextInt(3) == 0) {
                        e = e.cell(r, Columns.ACC_PREFIX + l, "?", List.of("Done (" + l + ")", "done", "Denied (" + l + ")", "Error 500", "", "Missing", "chữ khác").get(rnd.nextInt(7)));
                    }
                }
            }
            ExportSpec x = rnd.nextInt(5) == 0 ? s.letters(List.of("B")) : s;
            ExportRunner.Made m = ExportRunner.make(w.data, x, e, extra(), false);
            ProjectWorkbook.Table sum = table(m, SheetDef.Type.SUMMARY), over = table(m, SheetDef.Type.OVERVIEW);
            int formulas = 0;
            for (List<Object> row : over.rows()) {
                for (Object c : row) {
                    if (c instanceof Xlsx.Formula f && f.expr().startsWith("COUNTIF")) {
                        assertEquals(counted(f.expr(), sum), ((Number) f.cached()).intValue(), f.expr() + " with " + e);
                        formulas++;
                    }
                }
            }
            assertTrue(formulas >= (x == s ? 22 : 10), "formulas: " + formulas);
        }
    }

    /** COUNTIFS the way Excel does it. */
    static int counted(String expr, ProjectWorkbook.Table sum) {
        String in = expr.substring(expr.indexOf('(') + 1, expr.length() - 1);
        String[] a = in.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
        int n = 0;
        for (List<Object> row : sum.rows()) {
            boolean all = true;
            for (int i = 0; i < a.length; i += 2) {
                String col = a[i].replaceAll(".*!\\$([A-Z]+)\\$.*", "$1");
                int c = 0;
                for (char ch : col.toCharArray()) {
                    c = c * 26 + ch - 'A' + 1;
                }
                String v = c - 1 < row.size() ? ExportRunner.text(row.get(c - 1)) : "", is = a[i + 1].replace("\"", "");
                boolean ok = is.startsWith("<>") ? !v.toLowerCase().startsWith(is.substring(2).replace("*", "").toLowerCase()) : is.startsWith(">") ? v.matches("\\d+") && Integer.parseInt(v) > Integer.parseInt(is.substring(1))
                        : is.endsWith("*") ? v.toLowerCase().startsWith(is.replace("*", "").toLowerCase()) : v.equals(is);
                all &= ok;
            }
            n += all ? 1 : 0;
        }
        return n;
    }

    @Test
    void rowsCanBeAddedAndPutInOrder(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportDraft d = new ExportDraft(ExportSpec.ask(), ExportEdits.NONE);
        String a = d.addRow("qa"), b = d.addRow("qa");
        assertNotEquals(a, b);
        d.edit(e -> e.cell(a, Columns.Q_QUESTION, "", "Có môi trường thử không?").order("qa", List.of(b, "qa-0000000004", a)));
        ProjectWorkbook.Table t = table(ExportRunner.make(w.data, d.spec(), d.edits(), extra(), false), SheetDef.Type.QA);
        assertEquals(List.of("qa-0000000001", "qa-0000000002", b, "qa-0000000004", a), keys(t), "a row the order does not name stays in front, or behind the one it followed");
        assertEquals("Có môi trường thử không?", cell(t, a, Columns.Q_QUESTION));
        // the links of the pictures still go to the right question
        ExportRunner.Made m = ExportRunner.make(w.data, d.spec(), d.edits().order("qa", List.of("qa-0000000004", "qa-0000000002", "qa-0000000001")), extra(), false);
        ProjectWorkbook.Table q = table(m, SheetDef.Type.QA), pics = m.tables().stream().filter(x -> x.name().equals("Ảnh")).findFirst().orElseThrow();
        int line = keys(q).indexOf("qa-0000000001");
        Xlsx.Link to = (Xlsx.Link) q.rows().get(line).get(q.cols().indexOf(Columns.Q_IMAGES));
        int at = Integer.parseInt(to.location().replaceAll(".*!B", "")) - 1;
        assertEquals("qa-0000000001", pics.rows().get(at).get(0));
        assertEquals("'Hỏi đáp'!B" + (line + 2), ((Xlsx.Link) pics.rows().get(at).get(2)).location());
        // a row that was added is gone when it is dropped, with what was typed into it
        d.edit(e -> e.drop(List.of(a)));
        assertTrue(d.edits().dropped().isEmpty() && d.edits().cells().isEmpty() && d.edits().added().size() == 1);
        d.edit(e -> e.drop(List.of("qa-0000000001")));
        d.edit(e -> e.back(List.of("qa-0000000001")));
        assertTrue(d.edits().dropped().isEmpty());
    }

    @Test
    void theProjectHasChangedSinceTheCellWas(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectData.Row r = w.data.rows().stream().filter(x -> x.method.equals("DELETE")).findFirst().orElseThrow();
        ExportEdits e = ExportEdits.NONE.cell(r.id, Columns.NOTE, "ghi chú cũ", "chữ của tôi");
        ExportRunner.Made m = ExportRunner.make(w.data, ExportSpec.report(), e, extra(), false);
        assertEquals(List.of(new ExportRunner.Stale(r.id, Columns.NOTE, "ghi chú cũ", "chỉ quản lý xóa được", "chữ của tôi")), m.stale());
        assertTrue(m.stopped(), "a file for the client waits for it");
        assertFalse(ExportRunner.make(w.data, ExportSpec.team(w.data.config()), e, extra(), false).stopped());
        ExportRunner.Made mine = ExportRunner.make(w.data, ExportSpec.report(), e.cell(r.id, Columns.NOTE, "chỉ quản lý xóa được", "chữ của tôi"), extra(), false);
        assertFalse(mine.stopped());
        assertEquals("chữ của tôi", cell(table(mine, SheetDef.Type.SUMMARY), r.id, Columns.NOTE));
    }

    /** What the user looks at is what is written. */
    @Test
    void theLookIsTheFile(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        List<String> rows = new ArrayList<>(w.data.visibleRows().stream().map(r -> r.id).toList());
        w.data.allQa().forEach(q -> rows.add(q.item().id()));
        Random rnd = new Random(11);
        for (int i = 0; i < 40; i++) {
            ExportSpec s = switch (i % 4) {
                case 0 -> ExportSpec.ask();
                case 1 -> ExportSpec.report().lang("en");
                case 2 -> ExportSpec.teamAsk();
                default -> ExportSpec.team(w.data.config());
            };
            ExportEdits e = ExportEdits.NONE;
            for (int k = 0; k < 6; k++) {
                String r = rows.get(rnd.nextInt(rows.size()));
                List<String> cols = List.of(Columns.NOTE, Columns.Q_QUESTION, Columns.Q_ANSWER, Columns.PATH, Columns.BRANCH, Columns.STT);
                e = rnd.nextInt(3) == 0 ? e.drop(List.of(r)) : e.cell(r, cols.get(rnd.nextInt(cols.size())), "?", "sửa " + rnd.nextInt(9));
            }
            List<String> order = new ArrayList<>(rows);
            java.util.Collections.shuffle(order, rnd);
            e = e.order("qa", order.subList(0, 3)).order("summary", order.subList(2, 7));
            ExportRunner.Made m = ExportRunner.make(w.data, s, e, extra(), false);
            for (ExportSpec.Sheet x : s.sheets()) {
                ExportRunner.Look l = ExportRunner.look(w.data, s, e, extra(), x.id());
                if (!x.on() || l == null || l.table().cols().isEmpty() || x.type() == SheetDef.Type.ACCOUNT) {
                    continue;
                }
                List<String> seen = new ArrayList<>(), written = new ArrayList<>();
                for (int r = 0; r < l.table().rows().size(); r++) {
                    if (!e.dropped().contains(l.keys().get(r))) {
                        seen.add(said(l.table(), r));
                    }
                }
                ProjectWorkbook.Table t = table(m, x.type());
                for (int r = 0; r < t.rows().size(); r++) {
                    written.add(said(t, r));
                }
                assertEquals(written, seen, s.id() + " " + x.id() + " " + e);
                assertTrue(l.table().header().containsAll(t.header()));
            }
        }
    }

    /** Without the columns of the pictures: a question that is left out still shows its own to the one who looks. */
    private static String said(ProjectWorkbook.Table t, int r) {
        StringBuilder b = new StringBuilder();
        for (int c = 0; c < t.cols().size(); c++) {
            if (!t.cols().get(c).startsWith(Columns.Q_IMG)) {
                b.append(t.header().get(c)).append('=').append(ExportRunner.text(t.rows().get(r).get(c))).append('|');
            }
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ before it is written
    @Test
    void aSecretStopsTheFileForTheClientUntilItIsLookedAt(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportEdits e = ExportEdits.NONE.cell("qa-0000000004", Columns.Q_QUESTION, "=1+1 có phải công thức không?", "Dùng password: Abc@123 đăng nhập được");
        ExportRunner.Made m = ExportRunner.make(w.data, ExportSpec.ask(), e, extra(), false);
        assertEquals(1, m.secrets().size());
        ExportRunner.Found f = m.secrets().get(0);
        assertEquals(List.of("Hỏi đáp", "qa-0000000004", Columns.Q_QUESTION, "Câu hỏi"), List.of(f.sheet(), f.row(), f.col(), f.heading()));
        assertEquals(List.of(), ExportRunner.make(w.data, ExportSpec.ask(), e.allow(List.of(f.hit().mark()), true), extra(), false).secrets());
        assertEquals(1, ExportRunner.make(w.data, ExportSpec.ask(), e.allow(List.of(f.hit().mark()), true).allow(List.of(f.hit().mark()), false), extra(), false).secrets().size());
        assertEquals(List.of(), ExportRunner.make(w.data, ExportSpec.ask(), e.drop(List.of("qa-0000000004")), extra(), false).secrets());
        assertFalse(Json.write(e.allow(List.of(f.hit().mark()), true).toMap().get("allowed")).contains("Abc"), "the value is not kept");
        // in a heading, too
        ExportSpec named = ExportSpec.ask().sheet("qa", x -> x.col(x.col(Columns.Q_NO).named("a@example.com", "")));
        assertEquals("a@example.com", ExportRunner.make(w.data, named, ExportEdits.NONE, extra(), false).secrets().get(0).heading());
    }

    @Test
    void whatIsWrongIsSaid(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.ask();
        assertTrue(ExportRunner.make(w.data, s.sheets(s.sheets().stream().map(x -> x.on(false)).toList()), ExportEdits.NONE, extra(), false).stopped());
        ExportRunner.Made none = ExportRunner.make(w.data, s.sheet("qa", x -> x.cols(x.cols().stream().map(c -> c.on(false)).toList())), ExportEdits.NONE, extra(), false);
        assertTrue(none.stopped() && none.problems().get(0).text().contains("không có cột nào"), none.problems().toString());
        ExportRunner.Made mute = ExportRunner.make(w.data, s.sheet("qa", x -> x.col(x.col(Columns.Q_ANSWER).on(false))), ExportEdits.NONE, extra(), false);
        assertTrue(!mute.stopped() && mute.problems().get(0).text().contains("Khách hàng trả lời"));
        ExportRunner.Made odd = ExportRunner.make(w.data, s.sheet("qa", x -> x.named("Hỏi/đáp: đợt 1", "")), ExportEdits.NONE, extra(), false);
        assertTrue(!odd.stopped() && odd.problems().get(0).text().contains("Hỏi_đáp_ đợt 1"), odd.problems().toString());
        assertEquals(List.of(), ExportRunner.make(w.data, s, ExportEdits.NONE, extra(), false).problems());
        ExportRunner.Size size = ExportRunner.make(w.data, s, ExportEdits.NONE, extra(), false).size("qa");
        assertEquals(List.of(3, 7, 2), List.of(size.rows(), size.cols(), size.pictures()));
    }

    @Test
    void howLargeItWillBeIsAboutRight(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        for (ExportSpec s : List.of(ExportSpec.ask(), ExportSpec.report(), ExportSpec.team(w.data.config()), ExportSpec.teamAsk())) {
            long said = ExportRunner.make(w.data, s, ExportEdits.NONE, extra(), false).bytes();
            long is = ProjectWorkbook.xlsx(ExportRunner.make(w.data, s, ExportEdits.NONE, extra(), true).tables()).length;
            assertTrue(said < is * 2 && is < said * 2, s.id() + ": said " + said + ", is " + is);
        }
    }

    // ------------------------------------------------------------------ kept
    @Test
    void aDraftGoesBackAndForth() {
        ExportDraft d = new ExportDraft(ExportSpec.ask(), ExportEdits.NONE);
        int[] told = new int[1];
        d.onChange(() -> told[0]++);
        assertFalse(d.look(s -> s) || d.changed() || d.canUndo());
        List<ExportDraft.State> states = new ArrayList<>(List.of(d.state()));
        for (int i = 0; i < 20; i++) {
            String v = "v" + i;
            d.edit(e -> e.cell("r", "c", "", v));
            states.add(d.state());
        }
        for (int i = 19; i >= 0; i--) {
            d.undo();
            assertEquals(states.get(i), d.state());
        }
        d.undo();
        assertFalse(d.canUndo() || d.changed());
        for (int i = 1; i <= 20; i++) {
            d.redo();
            assertEquals(states.get(i), d.state());
        }
        d.undo();
        d.edit(e -> e.drop(List.of("x")));
        assertFalse(d.canRedo());
        assertTrue(d.changed());
        d.kept();
        assertFalse(d.changed());
        assertEquals(62, told[0]);
    }

    @Test
    void everythingIsReadBackAsItWasWritten(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportDraft d = new ExportDraft(ExportSpec.report().lang("en").pictures(ProjectWorkbook.Pictures.IN_ROW, 220).letters(List.of("B")), ExportEdits.NONE);
        d.addColumn("qa", "Ghi chú \"riêng\"", "", "x\ty\n=1", true, null);
        String row = d.addRow("qa");
        d.look(s -> s.sheet("qa", x -> x.col(x.col(Columns.Q_STATUS).on(true).sure(true).width(33)).named("Tên/sheet", "Sheet")).sheet("diff", x -> x.on(false)));
        d.edit(e -> e.cell(row, Columns.Q_QUESTION, "", "dòng 1\ndòng 2\t\"x\"").drop(List.of("K:GET /a b", "R3")).order("qa", List.of(row, "qa-0000000001")).picture("qa-0000000001", "a.png", false)
                .caption("qa-0000000001", "b.png", "Ảnh é").allow(List.of("TOKEN:00ff"), true));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("spec", d.spec().toMap());
        m.put("edits", d.edits().toMap());
        Map<String, Object> back = Json.parseObject(Json.pretty(m));
        assertEquals(d.spec(), ExportSpec.fromMap(Json.obj(back, "spec")));
        assertEquals(d.edits(), ExportEdits.fromMap(Json.obj(back, "edits")));
        for (ExportSpec s : List.of(ExportSpec.ask(), ExportSpec.teamAsk(), ExportSpec.team(w.data.config()))) {
            assertEquals(s, ExportSpec.fromMap(Json.parseObject(Json.write(s.toMap()))));
        }
        assertNull(ExportSpec.fromMap(Map.of()));
        assertEquals(ExportEdits.NONE, ExportEdits.fromMap(Map.of("cells", "x", "added", List.of(1), "order", List.of())));
    }

    @Test
    void designsAreKeptForTheNextFile(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectConfig cfg = w.data.config();
        ExportStore st = new ExportStore(w.store.dir());
        assertEquals(List.of(ExportSpec.ASK, ExportSpec.REPORT, ExportSpec.TEAM, ExportSpec.TEAM_ASK), st.all(cfg).stream().map(k -> k.spec().id()).limit(4).toList());
        Path f = w.store.dir().resolve(ExportStore.FILE);
        assertFalse(Files.exists(f), "looking writes nothing");
        // changed by hand: there again next time, also after Burp was closed
        ExportEdits e = ExportEdits.NONE.cell("qa-0000000001", Columns.Q_QUESTION, "a", "b");
        st.put(ExportSpec.ask(), e, true, cfg);
        ExportSpec mine = st.copy(ExportSpec.report().lang("en"), "Khách tuần");
        st.put(mine, ExportEdits.NONE, false, cfg);
        st = new ExportStore(w.store.dir());
        assertEquals(e, st.get(ExportSpec.ASK, cfg).edits());
        assertTrue(st.get(ExportSpec.ASK, cfg).used() > 0);
        assertEquals(mine, st.get(mine.id(), cfg).spec());
        assertTrue(st.get(mine.id(), cfg).own());
        // the report of the project follows the project as long as nobody changed its look
        st.put(ExportSpec.team(cfg), ExportEdits.NONE, true, cfg);
        cfg.sheets.remove(cfg.sheets.size() - 1);
        assertEquals(ExportSpec.team(cfg), st.get(ExportSpec.TEAM, cfg).spec());
        ExportSpec changed = ExportSpec.team(cfg).sheet("diff", x -> x.on(false));
        st.put(changed, ExportEdits.NONE, false, cfg);
        assertFalse(ExportStore.behind(st.get(ExportSpec.TEAM, cfg), cfg));
        cfg.sheets.remove(cfg.sheets.size() - 1);
        st = new ExportStore(w.store.dir());
        assertEquals(changed, st.get(ExportSpec.TEAM, cfg).spec());
        assertTrue(ExportStore.behind(st.get(ExportSpec.TEAM, cfg), cfg), "the project has moved on: say so");
        st.put(changed, e, true, cfg);
        assertTrue(ExportStore.behind(st.get(ExportSpec.TEAM, cfg), cfg), "making a file with it does not change that");
        st.put(ExportSpec.team(cfg), ExportEdits.NONE, false, cfg);
        assertFalse(ExportStore.behind(st.get(ExportSpec.TEAM, cfg), cfg));
        st.remove(mine.id());
        assertNull(new ExportStore(w.store.dir()).get(mine.id(), cfg));
        // a file that cannot be read is put aside, not written over
        Files.writeString(f, "{\"designs\": [ {\"spec\"");
        st = new ExportStore(w.store.dir());
        assertEquals(ExportStore.usual(cfg).size(), st.all(cfg).size());
        assertNotEquals("", st.broken());
        assertEquals("{\"designs\": [ {\"spec\"", Files.readString(w.store.dir().resolve(st.broken())));
        assertNotNull(st.put(ExportSpec.ask(), e, false, cfg));
    }
}
