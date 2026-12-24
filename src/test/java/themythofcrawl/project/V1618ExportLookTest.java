package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.SecretScan;
import themythofcrawl.model.QaItem;

/** V_16.18: what the screen of the review asks of the file: one sheet of several alike, secrets covered at once, a new name, a new round. */
class V1618ExportLookTest {
    private static ExportRunner.Extra extra() {
        return new ExportRunner.Extra(ExportWorld.log(), null, null, Set.of());
    }

    /** A sheet for each account is one sheet in the design and two in the file. */
    @Test
    void eachOfTheSheetsOfTheAccountsCanBeLookedAt(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        w.data.config().sheets.clear();
        w.data.config().sheets.addAll(ExportWorld.everySheet());
        ExportSpec s = ExportSpec.team(w.data.config());
        ExportSpec.Sheet of = s.sheets().stream().filter(x -> x.account().equals("*")).findFirst().orElseThrow();
        ExportRunner.Made m = ExportRunner.make(w.data, s, ExportEdits.NONE, extra(), false);
        List<String> names = m.sizes().stream().filter(z -> z.sheet().equals(of.id())).map(ExportRunner.Size::name).toList();
        assertEquals(2, names.size(), names.toString());
        for (int i = 0; i < 2; i++) {
            ExportRunner.Look l = ExportRunner.look(w.data, s, ExportEdits.NONE, extra(), of.id(), i);
            String name = names.get(i);
            ProjectWorkbook.Table t = m.tables().stream().filter(x -> x.name().equals(name)).findFirst().orElseThrow();
            assertEquals(name, l.table().name());
            assertEquals(ExportWorld.text(List.of(t)), ExportWorld.text(List.of(l.table())));
        }
        assertEquals(names.get(1), ExportRunner.look(w.data, s, ExportEdits.NONE, extra(), of.id(), 7).table().name(), "one account less than a moment ago");
        assertEquals(names.get(0), ExportRunner.look(w.data, s, ExportEdits.NONE, extra(), of.id()).table().name());
        assertNull(ExportRunner.look(w.data, s, ExportEdits.NONE, extra(), "không có"));
    }

    @Test
    void aSecretIsCoveredWhereverItStandsAndNothingElseIs(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        String token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U";
        ExportEdits e = ExportEdits.NONE.cell("qa-0000000004", Columns.Q_QUESTION, "=1+1 có phải công thức không?", "Token " + token + " còn dùng được?")
                .cell("qa-0000000002", Columns.Q_ANSWER, "Lấy từ kho dữ liệu", "Xem bằng " + token + " hoặc a@example.com");
        ExportDraft d = new ExportDraft(ExportSpec.ask(), e);
        String row = d.addRow("qa");
        d.edit(x -> x.cell(row, Columns.Q_QUESTION, "", "Thử với " + token));
        ExportSpec s = d.spec().sheets(d.spec().sheets().stream().map(x -> x.on(true)).toList());
        ExportRunner.Made m = ExportRunner.make(w.data, s, d.edits(), extra(), false);
        Set<String> marks = SecretScan.of(token).stream().map(SecretScan.Hit::mark).collect(Collectors.toSet());
        assertEquals(1, marks.size());
        assertEquals(2, m.secrets().size(), "one for the token, one for the mail address: " + m.secrets());
        ExportEdits now = ExportRunner.cover(w.data, s, d.edits(), extra(), marks);
        ExportRunner.Made after = ExportRunner.make(w.data, s, now, extra(), false);
        String all = ExportWorld.text(after.tables());
        assertFalse(all.contains(token), all);
        assertTrue(all.contains("Thử với ") && all.contains("còn dùng được?") && all.contains("Xem bằng "), "the words around it are still there");
        assertTrue(all.contains("a@example.com"), "what was not picked stays");
        assertEquals(1, after.secrets().size());
        assertEquals("=1+1 có phải công thức không?", now.cells().get(ExportEdits.at("qa-0000000004", Columns.Q_QUESTION)).was(), "what the project says is still known");
        assertEquals(List.of(), after.stale());
        assertEquals(now, ExportRunner.cover(w.data, s, now, extra(), marks), "twice is once");
        assertEquals(d.edits(), ExportRunner.cover(w.data, s, d.edits(), extra(), Set.of()));
        assertTrue(w.data.allQa().stream().noneMatch(q -> q.item().question().contains("che")), "the project is as it was");
    }

    @Test
    void aFileIsNeverWrittenOver(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.team(w.data.config());
        Path to = Files.createDirectories(dir.resolve("ra ngoai"));
        assertEquals("a.xlsx", ExportOut.unused(w.store, w.data, s, "a.xlsx", to, false));
        Files.writeString(to.resolve("a.xlsx"), "của tôi");
        assertEquals("a_2.xlsx", ExportOut.unused(w.store, w.data, s, "a.xlsx", to, false));
        Files.writeString(to.resolve("a_2.xlsx"), "của tôi");
        assertEquals("a_3.xlsx", ExportOut.unused(w.store, w.data, s, "a.xlsx", to, false));
        assertEquals("a.xlsx", ExportOut.unused(w.store, w.data, s, "a.xlsx", to, true), "one for each account has other names");
        List<Path> each = ExportOut.write(w.store, w.data, s, ExportEdits.NONE, extra(), "a.xlsx", to, true, "An").files();
        assertEquals(2, each.size());
        Files.delete(each.get(0));                                       // one of the two is enough
        String next = ExportOut.unused(w.store, w.data, s, "a.xlsx", to, true);
        assertEquals("a_2.xlsx", next);
        List<Path> again = ExportOut.write(w.store, w.data, s, ExportEdits.NONE, extra(), next, to, true, "An").files();
        assertTrue(again.stream().allMatch(f -> f.getFileName().toString().startsWith("a_2_")), again.toString());
        assertEquals("của tôi", Files.readString(to.resolve("a.xlsx")));
        assertEquals("HoiDap.xlsx", ExportOut.unused(w.store, w.data, ExportSpec.ask(), "HoiDap.xlsx", null, false), "each round has a folder of its own");
    }

    @Test
    void theNextRoundAsksAnew(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportDraft d = new ExportDraft(ExportSpec.ask(), ExportEdits.NONE);
        String own = d.addRow("qa");
        assertEquals(1, w.store.nextRound());
        d.edit(e -> e.cell(own, Columns.Q_QUESTION, "", "Hỏi thêm").cell("qa-0000000002", Columns.Q_QUESTION, "cũ", "gọn hơn").drop(List.of("qa-0000000001")).order("qa", List.of(own, "qa-0000000002"))
                .allow(List.of("x"), true));
        ExportEdits n = d.edits().nextRound();
        assertEquals(Set.of(ExportEdits.at("qa-0000000002", Columns.Q_QUESTION)), n.cells().keySet());
        assertTrue(n.dropped().isEmpty() && n.added().isEmpty() && n.order().isEmpty());
        assertEquals(d.edits().allowed(), n.allowed());
        assertNotEquals(own, d.addRow("qa"));
        assertEquals(own, n.nextRow(), "and counts from the start");
        ExportOut.write(w.store, w.data, ExportSpec.ask(), ExportEdits.NONE, extra(), "a.xlsx", null, false, "An");
        assertEquals(2, w.store.nextRound());
    }

    @Test
    void anAnswerInOtherWordsWasGivenWhenItWas(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        QaItem q = w.data.allQa().stream().map(ProjectData.QaRef::item).filter(i -> i.id().equals("qa-0000000002")).findFirst().orElseThrow();
        QaItem now = q.edit().answerText("Từ kho").done();
        assertEquals(List.of("Từ kho", q.answeredBy(), q.answeredAtMs()), List.of(now.answer(), now.answeredBy(), now.answeredAtMs()));
        ExportSpec s = ExportSpec.teamAsk();
        s = s.sheet("qa", x -> x.col(x.col(Columns.Q_ANSWERED_AT).on(true)).col(x.col(Columns.Q_ANSWERED_BY).on(true)));
        ExportEdits e = ExportEdits.NONE.cell("qa-0000000001", Columns.Q_ANSWER, "", "Đúng thiết kế").cell("qa-0000000002", Columns.Q_ANSWER, "Lấy từ kho dữ liệu", "Từ kho");
        ProjectWorkbook.Table was = V1618ExportSpecTest.table(ExportRunner.make(w.data, s, ExportEdits.NONE, extra(), false), SheetDef.Type.QA);
        ProjectWorkbook.Table t = V1618ExportSpecTest.table(ExportRunner.make(w.data, s, e, extra(), false), SheetDef.Type.QA);
        assertEquals("", V1618ExportSpecTest.cell(t, "qa-0000000001", Columns.Q_ANSWERED_AT), "nobody knows when");
        assertEquals(V1618ExportSpecTest.cell(was, "qa-0000000002", Columns.Q_ANSWERED_AT), V1618ExportSpecTest.cell(t, "qa-0000000002", Columns.Q_ANSWERED_AT));
        assertEquals("Từ kho", V1618ExportSpecTest.cell(t, "qa-0000000002", Columns.Q_ANSWER));
    }

    @Test
    void questionsWithoutEnglishAreCounted(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportRunner.Made m = ExportRunner.make(w.data, ExportSpec.ask().lang("en"), ExportEdits.NONE, extra(), false);
        assertEquals(List.of("2 câu hỏi chưa có bản tiếng Anh, trong file giữ chữ tiếng Việt và tô màu nhắc"), m.problems().stream().map(ExportRunner.Problem::text).toList());
        assertFalse(m.stopped());
        ExportEdits e = ExportEdits.NONE;
        for (ProjectData.QaRef q : w.data.allQa()) {
            e = q.item().english().isEmpty() ? e.cell(q.item().id(), ExportRunner.in(themythofcrawl.export.Labels.EN, Columns.Q_QUESTION), q.item().question(), "In English?") : e;
        }
        assertEquals(List.of(), ExportRunner.make(w.data, ExportSpec.ask().lang("en"), e, extra(), false).problems());
        assertEquals(List.of(), ExportRunner.make(w.data, ExportSpec.ask(), ExportEdits.NONE, extra(), false).problems());
    }

    @Test
    void anotherSheetLooksLikeTheOnesThatAreThere(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        for (ExportSpec s : List.of(ExportSpec.ask(), ExportSpec.report(), ExportSpec.teamAsk(), ExportSpec.team(w.data.config()))) {
            for (SheetDef.Type t : SheetDef.Type.values()) {
                ExportSpec.Sheet x = s.fresh(t, t == SheetDef.Type.ACCOUNT ? "A" : "", "", "Sheet mới", "New sheet");
                assertTrue(x.on() && s.sheet(x.id()) == null, "a code of its own");
                assertTrue(Columns.of(t).containsAll(x.cols().stream().map(ExportSpec.Col::id).toList()), s.id() + " " + t + " " + x.cols());
                List<ExportSpec.Sheet> l = new java.util.ArrayList<>(s.sheets());
                l.add(x);
                ExportRunner.Made m = ExportRunner.make(w.data, s.sheets(l), ExportEdits.NONE, extra(), false);
                assertTrue(m.tables().size() >= s.sheets().stream().filter(ExportSpec.Sheet::on).count(), s.id() + " " + t);
                if (s.client() && !x.cols().isEmpty()) {
                    assertTrue(x.cols().stream().filter(ExportSpec.Col::on).noneMatch(c -> Set.of(Columns.Q_BY, Columns.Q_THREAD, Columns.TESTER).contains(c.id())), "nothing of the team: " + x.cols());
                }
            }
        }
    }

    /** Somebody deletes the workspace while the page still has something to keep. */
    @Test
    void aDeletedProjectDoesNotComeBack(@TempDir Path dir) throws Exception {
        Path gone = Files.createDirectories(dir.resolve("p"));
        ExportStore st = new ExportStore(gone);
        ProjectConfig cfg = new ProjectConfig();
        st.put(ExportSpec.ask(), ExportEdits.NONE.drop(List.of("a")), false, cfg);
        assertTrue(Files.exists(gone.resolve(ExportStore.FILE)));
        try (var l = Files.list(gone)) {
            for (Path f : l.toList()) {
                Files.delete(f);
            }
        }
        Files.delete(gone);
        st.put(ExportSpec.ask(), ExportEdits.NONE.drop(List.of("b")), false, cfg);
        assertFalse(Files.exists(gone));
    }
}
