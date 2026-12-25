package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.Labels;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.RoundAnswers.Say;

/** V_16.18 B: the file the client answers in, sent out and read back: in either language, with any names for the columns, however it was left. */
class V1618ClientQaTest {
    private static final String ONE = "qa-0000000001", TWO = "qa-0000000002", FOUR = "qa-0000000004";

    /** The questions of the workspace that is open. */
    static final class Open implements RoundTake.Local {
        final Map<String, QaItem> items = new LinkedHashMap<>();

        Open(ExportWorld w) {
            w.data.allQa().forEach(q -> items.put(q.item().id(), q.item()));
        }

        @Override
        public QaItem get(String id) {
            return items.get(id);
        }

        @Override
        public void put(QaItem q) {
            items.put(q.id(), q);
        }

        @Override
        public boolean picture(String id, byte[] image) {
            return items.containsKey(id);
        }
    }

    static ClientRound.Sent send(ExportWorld w, ExportSpec s, ExportEdits e) {
        return ExportOut.write(w.store, w.data, s, e, ExportRunner.Extra.NONE, "HoiDap.xlsx", null, false, "An").round();
    }

    /** The file as another program writes it: only what is in the cells. */
    static Path back(Path dir, ClientRound.Sent s, BiConsumer<String, List<List<Object>>> hand) throws Exception {
        List<Xlsx.OutSheet> out = new ArrayList<>();
        for (Xlsx.Sheet x : Xlsx.readAll(s.shared())) {
            List<List<Object>> rows = new ArrayList<>();
            x.rows().forEach(r -> rows.add(new ArrayList<>(r)));
            hand.accept(x.name(), rows);
            if (!rows.isEmpty()) {
                List<String> head = rows.get(0).stream().map(v -> v == null ? "" : String.valueOf(v)).toList();
                out.add(new Xlsx.OutSheet(x.name(), head, rows.subList(1, rows.size()), head.stream().mapToInt(k -> 18).toArray()));
            }
        }
        Path f = Files.createDirectories(dir.resolve("mail")).resolve("tra_loi_" + System.nanoTime() + ".xlsx");
        Files.write(f, Xlsx.withTag(Xlsx.write(out), Xlsx.readTag(s.shared())));
        return f;
    }

    static void put(List<Object> row, int c, Object v) {
        while (row.size() <= c) {
            row.add(null);
        }
        row.set(c, v);
    }

    /** @param say question to heading to what is typed there */
    static BiConsumer<String, List<List<Object>>> typed(String sheet, Map<String, Map<String, String>> say) {
        return (n, rows) -> {
            if (n.equals(sheet)) {
                rows.stream().skip(1).forEach(r -> say.getOrDefault(String.valueOf(r.get(0)), Map.of()).forEach((h, v) -> {
                    int c = rows.get(0).indexOf(h);
                    assertTrue(c > 0, h + " in " + rows.get(0));
                    put(r, c, v);
                }));
            }
        };
    }

    private static RoundAnswers.Line line(RoundAnswers a, String id) {
        RoundAnswers.Line l = a.line(id);
        assertTrue(l != null, id + " in " + a.lines);
        return l;
    }

    // ------------------------------------------------------------------ out and back
    @Test
    void answersComeBackInEitherLanguageAndUnderAnyName(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec renamed = ExportSpec.ask().sheet("qa", x -> x.named("Danh sách câu", "").col(x.col(Columns.Q_ANSWER).named("Ý kiến của quý công ty", "Your view"))
                .col(x.col(Columns.Q_QUESTION).named("Nội dung", "Topic")).col(x.col(Columns.Q_ANSWERED_BY).named("Người ghi", "")));
        record Case(ExportSpec spec, String sheet, String answer, String who) {
        }
        for (Case c : List.of(new Case(ExportSpec.ask(), "Hỏi đáp", "Khách hàng trả lời", "Người trả lời"), new Case(ExportSpec.ask().lang("en"), "Questions", "Client answer", "Answered by"),
                new Case(renamed, "Danh sách câu", "Ý kiến của quý công ty", "Người ghi"), new Case(renamed.lang("en"), "Q&A", "Your view", "Answered by"),
                new Case(ExportSpec.report(), "Hỏi đáp", "Khách hàng trả lời", "Người trả lời"))) {
            ClientRound.Sent s = send(w, c.spec, ExportEdits.NONE);
            RoundAnswers none = RoundAnswers.read(s.dir(), w.store.config(), null);
            assertEquals(3, none.lines.size(), c.toString());
            assertEquals(List.of(), none.extras);
            assertEquals("", none.wrong);
            assertEquals(List.of(1, 2, 3), none.lines.stream().map(RoundAnswers.Line::no).toList());
            Path f = back(dir, s, typed(c.sheet, Map.of(ONE, Map.of(c.answer, "Đúng thiết kế", c.who, "Chị Lan"), FOUR, Map.of(c.answer, "Không phải"))));
            assertEquals(s.dir(), ClientRound.findRound(w.store, f));
            RoundAnswers a = RoundAnswers.read(s.dir(), w.store.config(), f);
            assertEquals("", a.wrong, c.toString());
            assertEquals(List.of("Đúng thiết kế", Say.ANSWER, "Chị Lan"), List.of(line(a, ONE).answer(), line(a, ONE).say(), line(a, ONE).who()), c.toString());
            assertEquals(List.of("Không phải", ""), List.of(line(a, FOUR).answer(), line(a, FOUR).who()));
            assertEquals(Say.SAME, line(a, TWO).say());
            assertEquals(List.of(), a.extras, "a name next to an answer is part of it");
            assertEquals(List.of(), a.lost);
            ClientRound.Status st = ClientRound.status(s.dir(), w.store.config());
            assertEquals(3, st.questions());

            Open open = new Open(w);
            RoundTake.take(w.store, a, List.of(line(a, ONE), line(a, FOUR)), Map.of(), List.of(), "An", open);
            assertEquals(List.of("Đúng thiết kế", "Chị Lan"), List.of(open.get(ONE).answer(), open.get(ONE).answeredBy()));
            assertEquals(List.of("Không phải", "Khách hàng"), List.of(open.get(FOUR).answer(), open.get(FOUR).answeredBy()));
            RoundAnswers after = RoundAnswers.read(s.dir(), w.store.config(), f);
            assertTrue(line(after, ONE).taken() && line(after, FOUR).taken());
            assertEquals(0, after.waiting());
            assertEquals("Chị Lan", w.store.records().get(SyncRecord.QANS + ":" + ONE).str("who"));
        }
    }

    /** What clients do to a file. */
    @Test
    void anAnswerIsFoundHoweverTheFileWasLeft(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        for (String lang : List.of("vi", "en")) {
            Labels lb = Labels.of(lang);
            String sheet = lang.equals("en") ? "Questions" : "Hỏi đáp", ans = lb.t("col.Q_ANSWER");
            ClientRound.Sent s = send(w, ExportSpec.ask().lang(lang), ExportEdits.NONE);
            var fill = typed(sheet, Map.of(ONE, Map.of(ans, "Có"), FOUR, Map.of(ans, "Không")));
            Map<String, BiConsumer<String, List<List<Object>>>> hands = new LinkedHashMap<>();
            hands.put("as it was", (n, r) -> { });
            hands.put("rows turned around", (n, r) -> {
                if (n.equals(sheet)) {
                    Collections.reverse(r.subList(1, r.size()));
                }
            });
            hands.put("the hidden code gone", (n, r) -> {
                if (n.equals(sheet)) {
                    r.forEach(x -> x.remove(0));
                }
            });
            hands.put("a title above the table", (n, r) -> {
                if (n.equals(sheet)) {
                    r.add(0, new ArrayList<>(List.of("Phản hồi ngày 12/5")));
                    r.add(1, new ArrayList<>(List.of("")));
                }
            });
            hands.put("a column put in front", (n, r) -> {
                if (n.equals(sheet)) {
                    r.forEach(x -> x.add(1, "x"));
                    r.get(0).set(1, "Của tôi");
                }
            });
            hands.put("the answer first", (n, r) -> {
                if (n.equals(sheet)) {
                    int c = r.get(0).indexOf(ans);
                    r.forEach(x -> {
                        Object v = c < x.size() ? x.remove(c) : null;
                        x.add(0, v);
                    });
                }
            });
            hands.forEach((what, hand) -> {
                try {
                    Path f = back(dir, s, fill.andThen(hand));
                    RoundAnswers a = RoundAnswers.read(s.dir(), w.store.config(), f);
                    assertEquals(List.of("Có", "Không"), List.of(line(a, ONE).answer(), line(a, FOUR).answer()), lang + ": " + what);
                    assertEquals(List.of(), a.lost, lang + ": " + what);
                    assertEquals("", a.wrong, lang + ": " + what);
                } catch (Exception e) {
                    throw new AssertionError(lang + ": " + what, e);
                }
            });
        }
    }

    @Test
    void theClientSaysItHasToBeTalkedAbout(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        for (String lang : List.of("vi", "en")) {
            Labels lb = Labels.of(lang);
            String sheet = lang.equals("en") ? "Questions" : "Hỏi đáp", ans = lb.t("col.Q_ANSWER"), state = lb.t("col.Q_STATE");
            ExportSpec spec = ExportSpec.ask().lang(lang).sheet("qa", x -> x.col(x.col(Columns.Q_STATE).on(true)));
            ClientRound.Sent s = send(w, spec, ExportEdits.NONE);
            RoundAnswers a = RoundAnswers.read(s.dir(), w.store.config(), back(dir, s, typed(sheet, Map.of(ONE, Map.of(ans, "Chưa rõ ý", state, lb.t("state.ask")),
                    FOUR, Map.of(ans, "Xong", state, lb.t("state.done"))))));
            assertEquals(Say.ASKS_BACK, line(a, ONE).say(), lang);
            assertEquals(Say.ANSWER, line(a, FOUR).say(), lang);
            assertEquals(List.of(), a.extras);
            // nothing written but it has to be talked about: that must not get lost
            RoundAnswers only = RoundAnswers.read(s.dir(), w.store.config(), back(dir, s, typed(sheet, Map.of(ONE, Map.of(state, lb.t("state.ask"))))));
            assertEquals(1, only.extras.size(), lang);
        }
    }

    @Test
    void aQuestionThatIsOnlyInTheFileIsAnsweredToo(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportDraft d = new ExportDraft(ExportSpec.ask(), ExportEdits.NONE);
        String own = d.addRow("qa"), col = d.addColumn("qa", "Độ khó", "", "", true, null);
        d.edit(e -> e.cell(own, Columns.Q_QUESTION, "", "Có tài liệu API không?").drop(List.of(TWO)));
        ClientRound.Sent s = send(w, d.spec(), d.edits());
        assertEquals(List.of(ONE, FOUR), themythofcrawl.core.Json.list(ClientRound.info(s.dir()), "qa"));
        assertEquals(3, ClientRound.status(s.dir(), w.store.config()).questions());
        RoundAnswers a = RoundAnswers.read(s.dir(), w.store.config(), back(dir, s, typed("Hỏi đáp", Map.of(own, Map.of("Khách hàng trả lời", "Có, gửi sau"), ONE, Map.of("Độ khó", "cao")))));
        assertEquals(List.of("Có tài liệu API không?", "Có, gửi sau"), List.of(line(a, own).question(), line(a, own).answer()));
        assertEquals(List.of("Độ khó"), a.extras.stream().map(x -> x.change().column()).toList());
        assertEquals("cao", a.extras.get(0).change().after());
        int before = w.store.records().size();
        RoundTake.take(w.store, a, List.of(line(a, own)), Map.of(), List.of(), "An", new Open(w));
        assertEquals(before, w.store.records().size(), "no question of the project has this answer");
        assertTrue(line(RoundAnswers.read(s.dir(), w.store.config(), a.file), own).taken());
        assertTrue(w.store.logTail(20).toString().contains("Có, gửi sau"));
    }

    /** Files of V_16.17 and before are still read. */
    @Test
    void aRoundFromBeforeIsReadAsItAlwaysWas(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectWorkbook.Options o = new ProjectWorkbook.Options(List.of("A", "B"), "Nộp khách hàng", true, 320, true, List.of(), null, "Cửa hàng");
        List<SheetDef> sheets = List.of(SheetDef.of(SheetDef.Type.SUMMARY), SheetDef.of(SheetDef.Type.QA), SheetDef.of(SheetDef.Type.QA_DETAIL));
        ClientRound.Sent s = ClientRound.send(w.store, ProjectWorkbook.xlsx(w.data, sheets, o), "Cu.xlsx", "An", Map.of("letters", List.of("A", "B")));
        String account = w.store.config().accountDisplay("B");
        ProjectData.Row r = w.data.rows().stream().filter(x -> x.path.equals("/api/users/{id}")).findFirst().orElseThrow();
        Path f = back(dir, s, typed("Q&A", Map.of(ONE, Map.of("Khách hàng trả lời", "Đúng"))).andThen(typed("Tổng hợp", Map.of(r.id, Map.of(account, "Denied", "Ghi chú", "xem lại")))));
        RoundAnswers a = RoundAnswers.read(s.dir(), w.store.config(), f);
        assertEquals("Đúng", line(a, ONE).answer());
        assertEquals(Set.of(ClientRound.Kind.MARK, ClientRound.Kind.NOTE), a.extras.stream().map(x -> x.change().kind()).collect(java.util.stream.Collectors.toSet()));
        assertEquals("B", a.extras.stream().filter(x -> x.change().kind() == ClientRound.Kind.MARK).findFirst().orElseThrow().change().letter());
    }

    /** Whatever the user made of the file, each answer goes to its own question. */
    @Test
    void noAnswerEverGoesToAnotherQuestion(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        Random rnd = new Random(23);
        for (int i = 0; i < 40; i++) {
            ExportDraft d = new ExportDraft((i % 2 == 0 ? ExportSpec.ask() : ExportSpec.report()).lang(i % 3 == 0 ? "en" : "vi"), ExportEdits.NONE);
            List<String> ids = new ArrayList<>(List.of(ONE, TWO, FOUR));
            for (int k = rnd.nextInt(3); k > 0; k--) {
                String id = d.addRow("qa");
                d.edit(e -> e.cell(id, Columns.Q_QUESTION, "", "Câu thêm " + id));
                ids.add(id);
            }
            if (rnd.nextInt(3) == 0) {
                String gone = ids.remove(rnd.nextInt(3));
                d.edit(e -> e.drop(List.of(gone)));
            }
            Collections.shuffle(ids, rnd);
            d.edit(e -> e.order("qa", ids));
            String name = List.of("Trả lời", "Reply", "Câu hỏi 2", "Mã").get(rnd.nextInt(4));
            boolean own = rnd.nextBoolean();
            d.look(s -> {
                ExportSpec x = s.move("qa", Columns.Q_ANSWER, List.of(Columns.Q_NO, Columns.Q_QUESTION, Columns.Q_ANSWERED_AT).get(rnd.nextInt(3)));
                return own ? x.sheet("qa", q -> q.col(q.col(Columns.Q_ANSWER).named(name, name))) : x;
            });
            if (rnd.nextInt(3) == 0) {
                d.addColumn("qa", "Trả lời", "Reply", "", true, null);
            }
            ClientRound.Sent s = send(w, d.spec(), d.edits());
            ExportRunner.Made m = ExportRunner.make(w.data, d.spec(), d.edits(), ExportRunner.Extra.NONE, false);
            ProjectWorkbook.Table t = V1618ExportSpecTest.table(m, SheetDef.Type.QA);
            String head = t.header().get(t.cols().indexOf(Columns.Q_ANSWER));
            Map<String, Map<String, String>> say = new LinkedHashMap<>();
            for (String id : ids) {
                if (rnd.nextBoolean()) {
                    say.put(id, Map.of(head, "đáp " + id));
                }
            }
            BiConsumer<String, List<List<Object>>> mix = (n, rows) -> {
                if (n.equals(t.name())) {
                    Collections.shuffle(rows.subList(1, rows.size()), rnd);
                }
            };
            RoundAnswers a = RoundAnswers.read(s.dir(), w.store.config(), back(dir, s, typed(t.name(), say).andThen(mix)));
            assertEquals("", a.wrong, "run " + i + " " + head);
            assertEquals(ids.size(), a.lines.size(), "run " + i);
            for (RoundAnswers.Line l : a.lines) {
                assertEquals(say.containsKey(l.id()) ? "đáp " + l.id() : l.before(), l.answer(), "run " + i + " " + l + " " + head);
            }
            assertEquals(List.of(), a.lost, "run " + i);
        }
    }

    // ------------------------------------------------------------------ writing the file
    @Test
    void aFileForTheClientIsNotWrittenWithASecretInIt(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportEdits e = ExportEdits.NONE.cell(FOUR, Columns.Q_QUESTION, "=1+1 có phải công thức không?", "Gọi http://10.1.2.3/x được");
        Path rounds = w.store.reportsDir("khach-hang");
        assertTrue(assertThrows(ExportOut.Refused.class, () -> send(w, ExportSpec.ask(), e)).getMessage().contains("1 chỗ"));
        assertEquals(0, rounds.toFile().list().length, "nothing is left behind");
        String mark = ExportRunner.make(w.data, ExportSpec.ask(), e, ExportRunner.Extra.NONE, false).secrets().get(0).hit().mark();
        assertTrue(Files.isRegularFile(send(w, ExportSpec.ask(), e.allow(List.of(mark), true)).shared()));
        // the team may see it
        ExportOut.Out o = ExportOut.write(w.store, w.data, ExportSpec.teamAsk(), e, ExportRunner.Extra.NONE, "Nhom.xlsx", null, false, "An");
        assertEquals(w.store.reportsDir("qa").resolve("Nhom.xlsx"), o.file());
        assertEquals(null, o.round());
    }

    @Test
    void filesGoWhereTheUserWantsThem(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec team = ExportSpec.team(w.store.config());
        Path mine = dir.resolve("Của tôi");
        ExportOut.Out each = ExportOut.write(w.store, w.data, team, ExportEdits.NONE, ExportRunner.Extra.NONE, "BaoCao.xlsx", null, true, "An");
        assertEquals(List.of("BaoCao_" + ProjectStore.safe(w.store.config().accountDisplay("A")) + ".xlsx", "BaoCao_" + ProjectStore.safe(w.store.config().accountDisplay("B")) + ".xlsx"),
                each.files().stream().map(f -> f.getFileName().toString()).toList());
        assertEquals(w.store.reportsDir("tung-tai-khoan"), each.file().getParent());
        assertEquals(mine.resolve("x.xlsx"), ExportOut.write(w.store, w.data, team, ExportEdits.NONE, ExportRunner.Extra.NONE, "x.xlsx", mine, false, "An").file());
        // the one for the client stays in its round too: what comes back is compared with it
        ExportOut.Out c = ExportOut.write(w.store, w.data, ExportSpec.ask(), ExportEdits.NONE, ExportRunner.Extra.NONE, "Khach.xlsx", mine, false, "An");
        assertEquals(List.of(c.round().shared(), mine.resolve("Khach.xlsx")), c.files());
        assertArrayEquals(Files.readAllBytes(c.files().get(0)), Files.readAllBytes(c.files().get(1)));
        // a folder stands where the file should be: the same as a file that cannot be written over
        Files.createDirectories(mine.resolve("mo.xlsx").resolve("x"));
        assertTrue(assertThrows(ExportOut.Refused.class, () -> ExportOut.write(w.store, w.data, team, ExportEdits.NONE, ExportRunner.Extra.NONE, "mo.xlsx", mine, false, "An"))
                .getMessage().contains("mo.xlsx"));
        assertEquals(List.of("a.xlsx", "a.xlsx", "a.xlsx", "Tên.xlsx", "a_b.xlsx"), List.of(ExportOut.fileName("a", "Tên"), ExportOut.fileName(" a.XLSX ", "Tên"), ExportOut.fileName("a.xlsx.xlsx", "Tên"),
                ExportOut.fileName(" ", "Tên"), ExportOut.fileName("a/b", "Tên")));
        assertEquals("HoiDap_Cửa_hàng_ABC_vong3", ExportOut.name(ExportSpec.ask(), w.store.config(), 3, ""));
        assertEquals("Report_Cửa_hàng_ABC_round1", ExportOut.name(ExportSpec.report().lang("en"), w.store.config(), 1, ""));
        assertTrue(ExportOut.canAnswer(ExportSpec.ask()));
        assertFalse(ExportOut.canAnswer(ExportSpec.ask().sheet("qa", x -> x.col(x.col(Columns.Q_ANSWER).on(false)))));
    }
}
