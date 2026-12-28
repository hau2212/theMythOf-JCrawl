package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientRound;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.Questions;
import themythofcrawl.project.RoundAnswers;
import themythofcrawl.project.RoundAnswers.Say;
import themythofcrawl.project.RoundAnswers.Step;
import themythofcrawl.project.SheetDef;

/** V_16.17: a round with the client from the first question to the last answer, and files that come back in every state a person can leave them in. */
class V1617ClientStepsTest {
    @TempDir
    Path dir;

    private static final String[] ASKED = {"Nhân viên xem được danh sách người dùng. Có đúng thiết kế không?", "Giỏ hàng giữ bao lâu?", "Hủy đơn đã giao có được không?",
        "Ai sửa được giá sản phẩm?", "Thống kê gồm những ngày nào?"};

    private static ListWorld five(Path dir) throws Exception {
        ListWorld w = V1617QaPageTest.open(dir);
        String[] at = {"/api/v1/cart", "/api/v1/orders", "/api/v1/products", "/api/v1/admin/stats"};
        for (int i = 0; i < at.length; i++) {
            QaItem q = QaItem.create(QaItem.Kind.QA, ASKED[i + 1], List.of(), "A", "An");
            w.t.engine.putQa(V1617QaPageTest.api(w, at[i]), q);
            Thread.sleep(2);                          // the numbers follow the time they were asked
        }
        w.act(() -> {
            w.t.ui.qaPage.latest();
            page(w).read();
        });
        return w;
    }

    private static RoundsPage page(ListWorld w) {
        return w.t.ui.clientPage.rounds;
    }

    private static <T> T get(ListWorld w, Function<RoundsPage, T> f) throws Exception {
        return ListWorld.get(() -> f.apply(page(w)));
    }

    private static QaItem item(ListWorld w, String question) {
        return w.t.engine.qaRows().stream().map(r -> r.item()).filter(q -> q.question().equals(question)).findFirst().orElseThrow();
    }

    /** The file with all five questions, as the dialog makes it. */
    private static Path send(ListWorld w) throws Exception {
        ProjectStore st = w.t.ui.project.store();
        ProjectData d = w.t.ui.project.buildNow();
        List<String> ids = ListWorld.get(() -> page(w).candidates().stream().map(a -> a.item().id()).toList());
        var o = new ProjectWorkbook.Options(List.of("A", "B"), "Nộp khách hàng", false, 320, true, List.of(), null, "x").only(ids);
        List<SheetDef> defs = st.config().sheets.stream().filter(SheetDef::enabled).filter(s -> s.type() != SheetDef.Type.LOG && s.type() != SheetDef.Type.INFO).toList();
        ClientRound.Sent s = ClientRound.send(st, ProjectWorkbook.xlsx(d, defs, o), "HoiDap.xlsx", "An", Map.of("qa", ids));
        w.act(() -> page(w).read());
        return s.dir();
    }

    /** What a person does to the file in Excel. */
    static void excel(Path from, Path to, BiConsumer<String, List<List<Object>>> hand) throws Exception {
        Map<String, List<List<Object>>> all = new LinkedHashMap<>();
        for (Xlsx.Sheet s : Xlsx.readAll(from)) {
            List<List<Object>> rows = new ArrayList<>();
            s.rows().forEach(r -> rows.add(new ArrayList<>(r)));
            hand.accept(s.name(), rows);
            if (!rows.isEmpty()) {
                all.put(s.name(), rows);
            }
        }
        write(to, all, Xlsx.readTag(from));
    }

    private static void write(Path to, Map<String, List<List<Object>>> sheets, String tag) throws Exception {
        List<Xlsx.OutSheet> out = new ArrayList<>();
        sheets.forEach((n, rows) -> {
            List<String> head = rows.get(0).stream().map(v -> v == null ? "" : String.valueOf(v)).toList();
            out.add(new Xlsx.OutSheet(n, head, rows.subList(1, rows.size()), head.stream().mapToInt(x -> 18).toArray()));
        });
        byte[] b = Xlsx.write(out);
        Files.write(to, tag.isEmpty() ? b : Xlsx.withTag(b, tag));
    }

    private static void put(List<Object> r, int c, Object v) {
        while (r.size() <= c) {
            r.add(null);
        }
        r.set(c, v);
    }

    /** Answers in the table, by question. */
    private static BiConsumer<String, List<List<Object>>> answers(Map<String, String> a) {
        return (n, rows) -> {
            if (n.equals("Q&A")) {
                int q = rows.get(0).indexOf("Câu hỏi"), to = rows.get(0).indexOf(ProjectWorkbook.ANSWER_HEADER);
                assertTrue(q > 0 && to > 0, rows.get(0).toString());
                rows.stream().skip(1).filter(r -> r.size() > q && a.containsKey(String.valueOf(r.get(q)))).forEach(r -> put(r, to, a.get(String.valueOf(r.get(q)))));
            }
        };
    }

    private static RoundAnswers back(ListWorld w, Path round, BiConsumer<String, List<List<Object>>> hand) throws Exception {
        Path f = Files.createDirectories(w.dir.resolve("mail")).resolve("gui_lai_" + System.nanoTime() + ".xlsx");
        excel(ClientRound.sharedFile(round), f, hand);
        return RoundAnswers.read(round, w.t.ui.project.config(), f);
    }

    private static Map<String, String> said(RoundAnswers r) {
        Map<String, String> m = new LinkedHashMap<>();
        r.lines.stream().filter(l -> !l.answer().isEmpty()).forEach(l -> m.put(l.question(), l.answer()));
        return m;
    }

    // ------------------------------------------------------------------ files as they come back
    @Test
    void anAnswerIsFoundHoweverTheFileWasLeft() throws Exception {
        try (ListWorld w = five(dir)) {
            Path round = send(w);
            Map<String, String> a = Map.of(ASKED[0], "Đúng thiết kế", ASKED[2], "Không được");
            RoundAnswers plain = back(w, round, answers(a));
            assertEquals(5, plain.lines.size());
            assertEquals(a, said(plain));
            assertEquals(List.of(), plain.lost);
            assertEquals("", plain.wrong);
            assertEquals(Say.NONE, plain.lines.stream().filter(l -> l.question().equals(ASKED[1])).findFirst().orElseThrow().say());

            Map<String, BiConsumer<String, List<List<Object>>>> hands = new LinkedHashMap<>();
            hands.put("rows in another order", (n, rows) -> {
                if (n.equals("Q&A")) {
                    Collections.reverse(rows.subList(1, rows.size()));
                }
            });
            hands.put("the hidden column gone", (n, rows) -> {
                if (n.equals("Q&A")) {
                    rows.forEach(r -> r.remove(0));
                }
            });
            hands.put("only question and answer left", (n, rows) -> {
                if (n.equals("Q&A")) {
                    int q = rows.get(0).indexOf("Câu hỏi"), to = rows.get(0).indexOf(ProjectWorkbook.ANSWER_HEADER);
                    rows.replaceAll(r -> new ArrayList<>(java.util.Arrays.asList(q < r.size() ? r.get(q) : null, to < r.size() ? r.get(to) : null)));
                } else if (!n.equals("x")) {
                    rows.clear();
                }
            });
            hands.put("a title and an empty line on top", (n, rows) -> {
                if (n.equals("Q&A")) {
                    rows.add(0, new ArrayList<>(List.of("")));
                    rows.add(0, new ArrayList<>(List.of("Công ty chúng tôi trả lời")));
                }
            });
            hands.put("sorted without the hidden column", (n, rows) -> {
                if (n.equals("Q&A")) {
                    List<Object> ids = new ArrayList<>(rows.stream().skip(1).map(r -> r.get(0)).toList());
                    Collections.rotate(ids, 1);
                    for (int i = 1; i < rows.size(); i++) {
                        rows.get(i).set(0, ids.get(i - 1));
                    }
                }
            });
            hands.put("empty rows between", (n, rows) -> {
                if (n.equals("Q&A")) {
                    rows.add(2, new ArrayList<>());
                    rows.add(4, new ArrayList<>());
                }
            });
            for (var h : hands.entrySet()) {
                RoundAnswers r = back(w, round, (n, rows) -> {
                    answers(a).accept(n, rows);
                    h.getValue().accept(n, rows);
                });
                assertEquals(a, said(r), h.getKey());
                assertEquals(List.of(), r.lost, h.getKey());
            }
        }
    }

    @Test
    void anotherNameOfTheSheetOrOfTheColumnIsFine() throws Exception {
        try (ListWorld w = five(dir)) {
            Path round = send(w);
            Path f = dir.resolve("doi_ten.xlsx");
            Map<String, List<List<Object>>> all = new LinkedHashMap<>();
            for (Xlsx.Sheet s : Xlsx.readAll(ClientRound.sharedFile(round))) {
                if (s.name().equals("Q&A")) {
                    List<List<Object>> rows = new ArrayList<>();
                    s.rows().forEach(r -> rows.add(new ArrayList<>(r)));
                    answers(Map.of(ASKED[1], "30 ngày")).accept("Q&A", rows);
                    int to = rows.get(0).indexOf(ProjectWorkbook.ANSWER_HEADER);
                    rows.get(0).set(to, "Phản hồi của chúng tôi");
                    all.put("Trả lời", rows);
                }
            }
            write(f, all, "");
            RoundAnswers r = RoundAnswers.read(round, w.t.ui.project.config(), f);
            assertEquals(Map.of(ASKED[1], "30 ngày"), said(r));
        }
    }

    @Test
    void theTwoSheetsOfAnswersGoTogether() throws Exception {
        try (ListWorld w = five(dir)) {
            Path round = send(w);
            RoundAnswers r = back(w, round, (n, rows) -> {
                answers(Map.of(ASKED[0], "Đúng", ASKED[1], "30 ngày")).accept(n, rows);
                if (n.equals("Chi tiết Q&A")) {
                    String now = "";
                    for (List<Object> x : rows) {
                        String label = x.size() > 1 && x.get(1) != null ? String.valueOf(x.get(1)) : "";
                        now = label.equals("Câu hỏi") ? String.valueOf(x.get(2)) : now;
                        if (label.equals(ProjectWorkbook.ANSWER_HEADER)) {
                            put(x, 2, now.equals(ASKED[0]) ? "Đúng" : now.equals(ASKED[1]) ? "nhưng khách VIP 90 ngày" : now.equals(ASKED[3]) ? "Quản lý" : null);
                        }
                    }
                }
            });
            assertEquals(Map.of(ASKED[0], "Đúng", ASKED[1], "30 ngày\nnhưng khách VIP 90 ngày", ASKED[3], "Quản lý"), said(r), "nothing that was written is lost");
        }
    }

    @Test
    void anAnswerWithoutItsQuestionIsShownNotDropped() throws Exception {
        try (ListWorld w = five(dir)) {
            Path round = send(w);
            RoundAnswers r = back(w, round, (n, rows) -> {
                if (n.equals("Q&A")) {
                    List<String> h = rows.get(0).stream().map(String::valueOf).toList();
                    int q = h.indexOf("Câu hỏi"), to = h.indexOf(ProjectWorkbook.ANSWER_HEADER);
                    List<Object> own = new ArrayList<>();
                    put(own, q, "Giỏ hàng giữ mấy ngày, bao lâu?");
                    put(own, to, "30 ngày");
                    rows.add(own);
                    List<Object> none = new ArrayList<>();
                    put(none, to, "Nhớ gửi lại biên bản");
                    rows.add(none);
                }
            });
            assertEquals(Map.of(), said(r));
            assertEquals(2, r.lost.size(), r.lost.toString());
            assertEquals(r.lines.stream().filter(l -> l.question().equals(ASKED[1])).findFirst().orElseThrow().id(), r.lost.get(0).near(), "the one it looks like is proposed, not taken");
            assertEquals("", r.lost.get(1).near());
            assertEquals(2, r.waiting());
            assertEquals(Step.ANSWERS, r.step());
        }
    }

    @Test
    void whatCannotBeReadSaysWhy() throws Exception {
        try (ListWorld w = five(dir)) {
            Path round = send(w);
            Path bad = Files.writeString(dir.resolve("hong.xlsx"), "không phải excel");
            RoundAnswers r = RoundAnswers.read(round, w.t.ui.project.config(), bad);
            assertTrue(r.wrong.contains("Không đọc được hong.xlsx"), r.wrong);
            assertEquals(5, r.lines.size(), "the questions are still there");
            Path other = dir.resolve("khac.xlsx");
            write(other, Map.of("Danh bạ", List.of(List.of("Tên", "Số"), List.of("Lan", "1"))), "");
            r = RoundAnswers.read(round, w.t.ui.project.config(), other);
            assertTrue(r.wrong.contains(ProjectWorkbook.ANSWER_HEADER), r.wrong);
            Files.delete(ClientRound.originalFile(round));
            assertTrue(RoundAnswers.read(round, w.t.ui.project.config(), null).wrong.contains("file gốc"));
        }
    }

    // ------------------------------------------------------------------ the page
    @Test
    void theMainButtonIsAlwaysTheNextStepAndTheAnswersArriveInTheQuestions() throws Exception {
        try (ListWorld w = five(dir)) {
            assertEquals(5, (int) get(w, p -> p.table.rows().size()));
            assertEquals("Duyệt và tạo file 5 câu...", get(w, p -> p.main.getText()));
            assertEquals(0, (int) get(w, p -> p.steps.now()));
            Path round = send(w);
            w.act(() -> page(w).open(round.getFileName().toString()));
            assertEquals("Đánh dấu đã gửi", get(w, p -> p.main.getText()));
            assertEquals(QaItem.Status.OPEN, item(w, ASKED[0]).status(), "the file is made, nobody has sent it yet");
            assertEquals(0, (int) get(w, p -> p.candidates().size()), "they are in a round that is open");

            w.act(() -> page(w).main.doClick(0));
            assertEquals(2, (int) get(w, p -> p.steps.now()));
            for (String q : ASKED) {
                assertEquals(QaItem.Status.SENT, item(w, q).status());
            }
            assertEquals("Đọc lại file khách", get(w, p -> p.main.getText()));

            Path mail = Files.createDirectories(dir.resolve("mail")).resolve("traloi_final (2).xlsx");
            excel(ClientRound.sharedFile(round), mail, answers(Map.of(ASKED[0], "Đúng thiết kế", ASKED[1], "30 ngày", ASKED[2], "Đơn nào? Có mã không?")));
            w.act(() -> page(w).take(mail));
            assertEquals(3, (int) get(w, p -> p.steps.now()));
            assertEquals("Nhận 2 câu đã chọn", get(w, p -> p.main.getText()), "the one that asks back waits for a person");
            w.act(() -> page(w).main.doClick(0));
            assertEquals("Đúng thiết kế", item(w, ASKED[0]).answer(), "in the question itself, without any team");
            assertEquals(QaItem.Status.ANSWERED, item(w, ASKED[0]).status());
            assertEquals("Khách hàng", item(w, ASKED[0]).thread().get(0).by());
            assertEquals("", item(w, ASKED[2]).answer());
            assertEquals(QaItem.Status.SENT, item(w, ASKED[3]).status());
            assertEquals("Đúng thiết kế", w.t.ui.project.buildNow().allQa().stream().filter(q -> q.item().question().equals(ASKED[0])).findFirst().orElseThrow().item().answer());

            w.act(() -> page(w).undo());
            assertEquals("", item(w, ASKED[0]).answer());
            assertEquals(QaItem.Status.SENT, item(w, ASKED[0]).status());
            assertEquals("", w.t.ui.project.buildNow().allQa().stream().filter(q -> q.item().question().equals(ASKED[0])).findFirst().orElseThrow().item().answer(),
                    "the record is taken back as well");
            assertTrue(w.t.ui.project.store().records().values().stream().filter(r -> r.type().equals(themythofcrawl.project.SyncRecord.QANS)).allMatch(themythofcrawl.project.SyncRecord::deleted),
                    "for the others of the team too");
            assertEquals("Nhận 2 câu đã chọn", get(w, p -> p.main.getText()), "as before, to take again");
            w.act(() -> page(w).main.doClick(0));
            assertEquals("30 ngày", item(w, ASKED[1]).answer());
        }
    }

    @Test
    void whoAsksBackGoesOutAgainWithTheNextRound() throws Exception {
        try (ListWorld w = five(dir)) {
            Path round = send(w);
            w.act(() -> page(w).open(round.getFileName().toString()));
            w.act(() -> page(w).main.doClick(0));
            excel(ClientRound.sharedFile(round), ClientRound.sharedFile(round), answers(Map.of(ASKED[2], "Đơn nào?")));       // written into the shared file
            w.act(() -> page(w).watch());
            assertEquals(Step.ANSWERS, get(w, p -> p.shown().round().step()));
            assertFalse((boolean) get(w, p -> p.main.isEnabled()));
            RoundAnswers r = get(w, p -> p.shown().round());
            RoundAnswers.Line l = r.lines.stream().filter(x -> x.say() == Say.ASKS_BACK).findFirst().orElseThrow();
            // what the dialog does with the reply
            var local = new themythofcrawl.project.RoundTake.Local() {
                @Override
                public QaItem get(String id) {
                    return w.t.engine.qaRows().stream().map(x -> x.item()).filter(x -> x.id().equals(id)).findFirst().orElse(null);
                }

                @Override
                public void put(QaItem q) {
                    ApiGroup g = w.t.engine.qaRows().stream().filter(x -> x.item().id().equals(q.id())).findFirst().orElseThrow().group();
                    w.t.engine.keepQa(g, q);
                }

                @Override
                public boolean picture(String id, byte[] image) {
                    return false;
                }
            };
            themythofcrawl.project.RoundTake.askAgain(r, l, "Đơn ở trạng thái đã giao", "An", local);
            QaItem q = item(w, ASKED[2]);
            assertEquals("", q.answer(), "a question back is no answer");
            assertEquals(QaItem.Status.OPEN, q.status());
            assertEquals(List.of("Đơn nào?", "Đơn ở trạng thái đã giao"), q.thread().stream().map(QaItem.Msg::text).toList());
            assertTrue(q.thread().stream().allMatch(m -> m.fromCustomer() || m.shown()), "the client reads both in the next file");
            w.act(() -> page(w).read());
            assertEquals(List.of(ASKED[2]), get(w, p -> p.candidates().stream().map(a -> a.item().question()).toList()));
        }
    }

    @Test
    void aRoundThatIsClosedGivesItsOpenQuestionsBack() throws Exception {
        try (ListWorld w = five(dir)) {
            Path round = send(w);
            w.act(() -> page(w).open(round.getFileName().toString()));
            w.act(() -> page(w).main.doClick(0));
            Path mail = dir.resolve("x.xlsx");
            excel(ClientRound.sharedFile(round), mail, answers(Map.of(ASKED[0], "Đúng")));
            w.act(() -> page(w).take(mail));
            w.act(() -> page(w).main.doClick(0));
            click(w, "Kết thúc vòng này");
            assertEquals(4, (int) get(w, p -> p.candidates().size()));
            assertEquals(QaItem.Status.OPEN, item(w, ASKED[1]).status());
            assertEquals(QaItem.Status.ANSWERED, item(w, ASKED[0]).status());
            w.act(() -> page(w).undo());
            assertEquals(QaItem.Status.SENT, item(w, ASKED[1]).status());
            assertEquals(0, (int) get(w, p -> p.candidates().size()));
        }
    }

    private static void click(ListWorld w, String text) throws Exception {
        w.act(() -> page(w).open(page(w).shown().key()));
        javax.swing.JPopupMenu m = get(w, RoundsPage::menu);
        javax.swing.JMenuItem i = java.util.Arrays.stream(m.getComponents()).filter(javax.swing.JMenuItem.class::isInstance).map(javax.swing.JMenuItem.class::cast)
                .filter(x -> String.valueOf(x.getText()).startsWith(text)).findFirst().orElseThrow(() -> new AssertionError(text));
        w.act(() -> i.doClick(0));
    }

    @Test
    void whatIsNotTickedStaysAwayAndTheChoiceIsRemembered() throws Exception {
        try (ListWorld w = five(dir)) {
            Object first = get(w, p -> p.table.rows().get(0).key());
            w.act(() -> {
                java.util.Set<Object> on = page(w).table.ticked();
                on.remove(first);
                page(w).table.tick(on);
            });
            assertEquals("Duyệt và tạo file 4 câu...", get(w, p -> p.main.getText()));
            w.act(() -> page(w).reload());
            w.act(() -> page(w).read());
            assertEquals("Duyệt và tạo file 4 câu...", get(w, p -> p.main.getText()), "after opening the project again");
            // a new question is ticked by itself, the one left out stays out
            w.t.engine.putQa(V1617QaPageTest.api(w, "/api/v1/cart/items"), QaItem.create(QaItem.Kind.QA, "Thêm tối đa mấy món?", List.of(), "A", "An"));
            w.act(() -> page(w).fill());
            assertEquals("Duyệt và tạo file 5 câu...", get(w, p -> p.main.getText()));
            assertFalse(((Questions.Ask) first).item().question().isEmpty());
        }
    }

    @Test
    void aFileOfAnotherRoundGoesToItsRoundAndAStrangeOneIsAskedAbout() throws Exception {
        try (ListWorld w = five(dir)) {
            Path one = send(w);
            w.act(() -> page(w).open(one.getFileName().toString()));
            w.act(() -> page(w).main.doClick(0));
            w.t.engine.putQa(V1617QaPageTest.api(w, "/api/v1/cart/items"), QaItem.create(QaItem.Kind.QA, "Thêm tối đa mấy món?", List.of(), "A", "An"));
            w.act(() -> page(w).fill());
            Path two = send(w);
            w.act(() -> page(w).open(two.getFileName().toString()));
            assertEquals(1, (int) get(w, p -> p.shown().round().lines.size()));
            Path mail = dir.resolve("cu.xlsx");
            excel(ClientRound.sharedFile(one), mail, answers(Map.of(ASKED[0], "Đúng")));
            w.act(() -> page(w).take(mail));
            assertEquals(one.getFileName().toString(), get(w, p -> p.shown().key()), "the tag in the file says so");

            Path strange = dir.resolve("khong_the.xlsx");
            excel(ClientRound.sharedFile(two), strange, answers(Map.of("Thêm tối đa mấy món?", "99")));
            Files.write(strange, Xlsx.withTag(Files.readAllBytes(strange), ""));
            List<String> asked = new ArrayList<>();
            w.act(() -> {
                w.t.ui.setConfirmHook(s -> {
                    asked.add(s);
                    return true;
                });
                page(w).open(two.getFileName().toString());
            });
            w.act(() -> page(w).take(strange));
            assertEquals(1, asked.size(), asked.toString());
            assertEquals(1, (int) get(w, p -> p.shown().round().waiting()));
            assertNotNull(get(w, p -> p.shown().round().file));
        }
    }
}
