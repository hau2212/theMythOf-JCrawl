package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectWorkbook;

/** V_16.18: looking a file through before it is written: what stands on the screen is what stands in the file. */
class V1618ReviewPaneTest {
    @TempDir
    Path dir;

    private static void pick(ReviewTable t, int row, int col) {
        t.table.clearSelection();
        t.table.changeSelection(row, col, false, false);
    }

    private static int col(ReviewTable t, String heading) {
        for (int c = 0; c < t.table.getColumnCount(); c++) {
            if (heading.equals(String.valueOf(t.table.getColumnModel().getColumn(c).getHeaderValue())) || t.headings().size() == t.table.getColumnCount() - 1 && c > 0 && t.headings().get(c - 1).equals(heading)) {
                return c;
            }
        }
        throw new AssertionError(heading + " is not in " + t.headings());
    }

    private static JMenuItem item(JPopupMenu m, String text) {
        for (java.awt.Component c : m.getComponents()) {
            if (c instanceof JMenuItem i && i.getText() != null && i.getText().contains(text)) {
                return i;
            }
        }
        throw new AssertionError(text + " is not in the menu: " + ListWorld.texts(m));
    }

    private static void type(ReviewTable t, int row, int col, String text) {
        pick(t, row, col);
        assertTrue(t.table.editCellAt(row, col), "row " + row + ", column " + col + " can be typed in");
        ((javax.swing.JTextArea) t.table.getEditorComponent()).setText(text);
        t.stopEdit();
    }

    @Test
    void whatIsTypedDroppedAndAddedIsCountedAndCanBeTakenBack() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewTable t = x.pane.table;
            List<String> heads = ListWorld.get(t::headings);
            assertEquals(List.of("Câu", "Chức năng", "Câu hỏi", "Ảnh", "Khách hàng trả lời", "Người trả lời", "Ngày trả lời"), heads);
            assertEquals(4, ListWorld.get(t::shownRows));
            assertEquals("", x.host.why, "nothing stops the file");
            int q = ListWorld.get(() -> col(t, "Câu hỏi"));
            x.act(() -> type(t, 1, q, "Giỏ hàng giữ mấy ngày?"));
            assertEquals("Đã sửa 1 ô", x.pane.changes.text().replace("Sửa", "Đã sửa"));
            x.act(() -> {
                pick(t, 2, q);
                t.flipPicked();
            });
            assertEquals("Đã bỏ 1 dòng, sửa 1 ô", x.pane.changes.text());
            assertTrue(x.pane.out.text().contains("3 dòng, 7 cột, 1 ảnh"), x.pane.out.text());
            x.act(t::add);
            assertEquals("Đã bỏ 1 dòng, sửa 1 ô, thêm 1 dòng", x.pane.changes.text());
            assertEquals(5, ListWorld.get(t::shownRows));
            assertTrue(ListWorld.get(() -> t.current().row().startsWith(ExportEdits.ADDED)), "the new row is where the user is");
            ExportEdits all = x.desk.draft.edits();
            for (int i = 0; i < 3; i++) {
                x.act(x.pane::undo);
            }
            assertTrue(x.desk.draft.edits().none() && !x.pane.undo.isEnabled() && x.pane.changes.text().isEmpty(), x.pane.changes.text());
            for (int i = 0; i < 3; i++) {
                x.act(x.pane::redo);
            }
            assertEquals(all, x.desk.draft.edits());
            assertFalse(x.pane.redo.isEnabled());
            x.act(() -> {
                pick(t, 1, q);
                item(x.pane.cellMenu(), "Về chữ gốc").doClick(0);
            });
            assertEquals("Đã bỏ 1 dòng, thêm 1 dòng", x.pane.changes.text());
            x.act(x.pane::reset);
            assertTrue(x.desk.draft.edits().none());
            x.act(x.pane::undo);
            assertFalse(x.desk.draft.edits().none(), "going back to the start is one more step");
        }
    }

    @Test
    void everyHeadingIsReadableUntilTheUserChoosesAWidth() throws Exception {
        for (String design : List.of(ExportSpec.REPORT, ExportSpec.TEAM, ExportSpec.ASK, ExportSpec.TEAM_ASK)) {
            try (ExportDeskWorld x = new ExportDeskWorld(java.nio.file.Files.createDirectories(dir.resolve(design.replaceAll("\\W", "")))).review(design)) {
                ReviewTable t = x.pane.table;
                for (boolean english : new boolean[] {false, true}) {
                    x.act(() -> x.desk.draft.look(s -> s.lang(english ? "en" : "vi")));
                    x.settle();
                    List<String> heads = ListWorld.get(t::headings);
                    int from = t.table.getColumnCount() - heads.size();
                    for (int c = 0; c < heads.size(); c++) {
                        int col = c + from;
                        String head = heads.get(c);
                        int need = ListWorld.get(() -> t.table.getFontMetrics(themythofcrawl.ui.theme.Theme.current().boldFont).stringWidth(head));
                        int has = ListWorld.get(() -> t.table.getColumnModel().getColumn(col).getPreferredWidth());
                        assertTrue(has > need, design + ": " + head + " needs " + need + ", has " + has);
                    }
                }
            }
        }
    }

    @Test
    void whatWasPickedStaysPickedByNameWhenRowsComeAndGo() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.TEAM_ASK)) {
            ReviewTable t = x.pane.table;
            x.act(() -> pick(t, 3, 4));
            x.act(t::add);
            assertEquals(5, ListWorld.get(t::shownRows));
            x.act(x.pane::undo);                                   // the picked row is the one that goes
            assertEquals(4, ListWorld.get(t::shownRows));
            assertTrue(x.desk.current() && ListWorld.get(t::pickedRows).isEmpty());
            String second = x.desk.seen().look().keys().get(1);
            x.act(() -> {
                pick(t, 1, 4);
                t.moveRows(1);
            });
            assertEquals(List.of(second), ListWorld.get(t::pickedRows), "the row that was moved");
            assertEquals(2, ListWorld.get(() -> t.table.getSelectedRow()));
            String heading = ListWorld.get(() -> t.current().col());
            x.act(() -> x.pane.columns.move(heading, -1));
            assertEquals(heading, ListWorld.get(() -> t.current().col()), "and the column");
        }
    }

    @Test
    void pastingFromExcelFillsCellsAddsRowsAndLeavesTheRest() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewTable t = x.pane.table;
            int fn = ListWorld.get(() -> col(t, "Chức năng")), q = ListWorld.get(() -> col(t, "Câu hỏi")), pics = ListWorld.get(() -> col(t, "Ảnh"));
            x.act(() -> {
                pick(t, 3, fn);
                t.paste("Giỏ\t\"Câu dài\nhai dòng\"\t(ảnh)\r\nMới\tCâu mới\r\n");
            });
            assertEquals(5, ListWorld.get(t::shownRows));
            assertEquals("Câu dài\nhai dòng", ListWorld.get(() -> t.text(new ReviewTable.Spot(x.desk.seen().look().keys().get(3), Columns.Q_QUESTION))));
            assertEquals("Câu mới", ListWorld.get(() -> t.text(new ReviewTable.Spot(x.desk.seen().look().keys().get(4), Columns.Q_QUESTION))));
            x.act(x.pane::undo);
            assertTrue(x.desk.draft.edits().none(), "one paste is one step");
            x.act(() -> {
                t.table.setRowSelectionInterval(0, 3);
                t.table.setColumnSelectionInterval(q, pics);
                t.paste("như nhau");
            });
            for (int r = 0; r < 4; r++) {
                int row = r;
                assertEquals("như nhau", ListWorld.get(() -> t.text(new ReviewTable.Spot(x.desk.seen().look().keys().get(row), Columns.Q_QUESTION))));
            }
            assertEquals(4, x.desk.draft.edits().cells().size(), "a picture is not text");
            ExportEdits before = x.desk.draft.edits();
            x.act(() -> t.paste("a\tb\n".repeat(60_000)));
            assertEquals(before, x.desk.draft.edits(), "too much at once is said, not done");
            x.act(() -> {
                t.table.clearSelection();
                t.paste("x");
            });
            assertEquals(before, x.desk.draft.edits());
        }
    }

    @Test
    void aColumnOfOursGoesToTheClientOnlyAfterAYes() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewColumns c = x.pane.columns;
            ReviewTable t = x.pane.table;
            x.host.answers.add(1);
            x.act(() -> c.set(Columns.Q_THREAD, true));
            assertEquals(1, x.host.asked.size());
            assertFalse(ListWorld.get(t::headings).contains("Trao đổi"), "no is no");
            x.host.answers.add(0);
            x.act(() -> c.set(Columns.Q_THREAD, true));
            assertEquals(8, ListWorld.get(t::headings).size());
            x.act(() -> c.set(Columns.Q_THREAD, false));
            assertEquals(7, ListWorld.get(t::headings).size());
            assertEquals(2, x.host.asked.size(), "taking it out is not asked about");
            x.act(() -> c.move(Columns.Q_QUESTION, -1));
            assertEquals(List.of("Câu", "Câu hỏi", "Chức năng"), ListWorld.get(t::headings).subList(0, 3));
            x.act(() -> x.desk.draft.addColumn(x.desk.tab().sheet(), "Hạn", "Due", "30/12", true, Columns.Q_QUESTION));
            assertEquals(List.of("Câu", "Câu hỏi", "Hạn", "Chức năng"), ListWorld.get(t::headings).subList(0, 4));
            String mine = x.spec().sheet(x.desk.tab().sheet()).cols().stream().filter(ExportSpec.Col::added).findFirst().orElseThrow().id();
            x.act(() -> item(x.pane.menuOf(mine), "Xóa cột").doClick(0));
            assertEquals(7, ListWorld.get(t::headings).size());
            x.act(() -> x.pane.lang.setSelectedIndex(1, true));
            assertTrue(ListWorld.get(t::headings).contains("Question"), ListWorld.get(t::headings).toString());
            assertTrue(ListWorld.get(() -> t.text(new ReviewTable.Spot(x.desk.seen().look().keys().get(1), Columns.Q_QUESTION))).startsWith("How long is the cart kept"));
            assertTrue(x.desk.made().problems().stream().anyMatch(p -> !p.stops()), "questions without English are named");
        }
    }

    @Test
    void whatWasTypedInOneLanguageIsNotInTheOther() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewTable t = x.pane.table;
            String cart = x.desk.seen().look().keys().get(1);
            ReviewTable.Spot q = new ReviewTable.Spot(cart, Columns.Q_QUESTION);
            x.act(() -> type(t, 1, col(t, "Câu hỏi"), "Chữ tiếng Việt"));
            x.act(() -> x.pane.lang.setSelectedIndex(1, true));
            assertTrue(ListWorld.get(() -> t.text(q)).startsWith("How long"), ListWorld.get(() -> t.text(q)));
            x.act(() -> type(t, 1, col(t, "Question"), "English words"));
            x.act(() -> x.pane.lang.setSelectedIndex(0, true));
            assertEquals("Chữ tiếng Việt", ListWorld.get(() -> t.text(q)));
            x.act(() -> x.pane.lang.setSelectedIndex(1, true));
            assertEquals("English words", ListWorld.get(() -> t.text(q)));
        }
    }

    @Test
    void aFileWithASecretInItStaysUntilItIsCoveredOrLookedAt() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewTable t = x.pane.table;
            x.act(() -> type(t, 0, col(t, "Câu hỏi"), "Token eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U có hết hạn không?"));
            assertTrue(x.host.why.contains("chỗ giống bí mật"), x.host.why);
            assertTrue(x.pane.safe.text().startsWith("Có 1 chỗ"), x.pane.safe.text());
            Set<String> marks = Set.copyOf(x.desk.made().secrets().stream().map(s -> s.hit().mark()).toList());
            x.act(() -> x.desk.draft.edit(e -> e.allow(marks, true)));
            assertEquals("", x.host.why, "looked at by the user");
            x.act(x.pane::undo);
            assertFalse(x.host.why.isEmpty());
            x.act(() -> x.desk.draft.edit(e -> ExportRunner.cover(x.desk.data(), x.desk.spec(), e, x.desk.extra(), marks)));
            assertEquals("", x.host.why);
            String now = ListWorld.get(() -> t.text(new ReviewTable.Spot(x.desk.seen().look().keys().get(0), Columns.Q_QUESTION)));
            assertTrue(now.contains("[đã che]") && now.endsWith("có hết hạn không?"), now);
        }
    }

    @Test
    void aCellThatChangedInTheProjectMeanwhileIsDecidedByTheUser() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewTable t = x.pane.table;
            String id = x.desk.seen().look().keys().get(1);
            ReviewTable.Spot q = new ReviewTable.Spot(id, Columns.Q_QUESTION);
            x.act(() -> type(t, 1, col(t, "Câu hỏi"), "chữ của tôi"));
            for (int turn = 0; turn < 2; turn++) {
                String fresh = "Câu đã sửa ở dự án, lần " + turn;
                x.w.act(() -> {
                    var r = x.ui.engine.qaRows().stream().filter(k -> k.item().id().equals(id)).findFirst().orElseThrow();
                    x.ui.engine.putQa(r.group(), r.item().edit().question(fresh).done());
                });
                x.act(() -> x.host.reread(() -> { }));
                assertEquals(1, x.desk.made().stale().size());
                assertFalse(x.host.why.isEmpty(), "somebody has to decide");
                x.act(() -> t.show(ReviewTable.Show.ASKED));
                assertEquals(1, ListWorld.get(t::shownRows));
                x.act(() -> t.show(ReviewTable.Show.ALL));
                String say = turn == 0 ? "Giữ chữ của bạn" : "Lấy chữ mới của dự án";
                x.act(() -> {
                    pick(t, 1, col(t, "Câu hỏi"));
                    item(x.pane.cellMenu(), say).doClick(0);
                });
                assertEquals("", x.host.why);
                assertEquals(turn == 0 ? "chữ của tôi" : fresh, ListWorld.get(() -> t.text(q)));
            }
        }
    }

    @Test
    void aBetterWordingCanGoIntoTheProjectRightAway() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewTable t = x.pane.table;
            String id = x.desk.seen().look().keys().get(3);
            x.act(() -> type(t, 3, col(t, "Câu hỏi"), "Có nhận số lượng âm không?"));
            x.act(() -> {
                pick(t, 3, col(t, "Câu hỏi"));
                item(x.pane.cellMenu(), "Lưu luôn vào dự án").doClick(0);
            });
            x.settle();
            QaItem now = x.ui.engine.qaRows().stream().filter(r -> r.item().id().equals(id)).findFirst().orElseThrow().item();
            assertEquals("Có nhận số lượng âm không?", now.question());
            assertTrue(x.desk.draft.edits().none(), "the file says it anyway: " + x.desk.draft.edits());
            assertEquals("Có nhận số lượng âm không?", ListWorld.get(() -> t.text(new ReviewTable.Spot(id, Columns.Q_QUESTION))));
        }
    }

    @Test
    void leavingAsksOnceAndKeepsWhatTheUserWants() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ReviewTable t = x.pane.table;
            assertTrue(ListWorld.get(x.pane::leave), "nothing was changed");
            assertTrue(x.host.asked.isEmpty());
            x.act(() -> type(t, 0, col(t, "Câu hỏi"), "sửa"));
            x.host.answers.add(2);
            assertFalse(ListWorld.get(x.pane::leave), "stays");
            x.host.answers.add(-1);
            assertFalse(ListWorld.get(x.pane::leave), "the question was closed: stays");
            x.host.answers.add(1);
            assertTrue(ListWorld.get(x.pane::leave));
            assertTrue(ListWorld.get(() -> x.ui.exportPage.designs.state(ExportSpec.ASK)).edits().none(), "thrown away");
            x.host.answers.add(0);
            assertTrue(ListWorld.get(x.pane::leave));
            x.w.idle();
            assertEquals(x.desk.draft.state(), ListWorld.get(() -> x.ui.exportPage.designs.state(ExportSpec.ASK)));
            ExportEdits onDisk = new themythofcrawl.export.ExportStore(x.ui.project.store().dir()).get(ExportSpec.ASK, x.ui.project.config()).edits();
            assertEquals(x.desk.draft.edits(), onDisk);
        }
    }

    @Test
    void designsOfTheUsersOwnAreSavedRenamedUsedAndDeleted() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ExportFiles files = x.ui.exportPage.designs;
            x.act(() -> x.pane.columns.set(Columns.Q_CODE, true));
            x.host.answers.add("Có mã");
            x.act(x.pane::saveAs);
            assertEquals("Có mã", x.spec().name());
            assertTrue(x.spec().id().startsWith("mau-"));
            assertFalse(ListWorld.get(() -> files.state(ExportSpec.ASK)).spec().stand(files.state(ExportSpec.ASK).spec().sheet(x.desk.tab().sheet()), Columns.Q_CODE) == ExportSpec.Stand.IN, "the one it came from is as it was");
            x.host.answers.add("có MÃ");
            x.act(x.pane::saveAs);
            assertEquals("có MÃ 2", x.spec().name(), "two of the same name could not be told apart");
            String second = x.spec().id();
            x.host.answers.add("Bản ngắn");
            x.act(() -> files.rename(x.desk.draft, x.host));
            assertEquals("Bản ngắn", ListWorld.get(() -> files.get(second)).spec().name());
            x.act(() -> x.pane.use(ExportSpec.ASK));
            assertEquals(ExportSpec.ASK, x.spec().id());
            x.act(() -> x.pane.use(second));
            x.host.answers.add(1);
            x.act(() -> files.remove(x.desk.draft, x.host));
            assertNotNull(ListWorld.get(() -> files.get(second)), "no is no");
            x.host.answers.add(0);
            x.act(() -> files.remove(x.desk.draft, x.host));
            assertNull(ListWorld.get(() -> files.get(second)));
            assertEquals(ExportSpec.ASK, x.spec().id());
            x.w.act(x.ui.exportPage::show);
            assertTrue(ListWorld.get(() -> x.ui.exportPage.all().stream().anyMatch(k -> k.name().equals("Có mã"))), "one's own design stands on the page like any other file");
        }
    }

    @Test
    void searchingAndNothingFoundSaysHowToGoOn() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.TEAM)) {
            ReviewTable t = x.pane.table;
            x.act(() -> {
                t.search("orders GET");
                x.pane.refresh();
            });
            assertTrue(ListWorld.get(t::shownRows) >= 2 && ListWorld.get(t::shownRows) < 8);
            x.act(() -> {
                t.search("không có gì như thế");
                x.pane.refresh();
            });
            List<String> says = ListWorld.get(() -> ListWorld.texts(x.pane.panel));
            assertTrue(says.contains("Không có dòng nào khớp") && says.stream().anyMatch(s -> s.startsWith("Bỏ lọc")), says.toString());
        }
    }

    // ------------------------------------------------------------------ the screen and the file
    /** Rows of the sheet that is shown, without those that were taken out. */
    private static List<List<String>> screen(ReviewTable t, ExportDesk d) {
        List<List<String>> l = new ArrayList<>();
        l.add(List.copyOf(t.headings()));
        int first = t.table.getColumnCount() - t.headings().size();
        for (int r = 0; r < t.shownRows(); r++) {
            String key = d.seen().look() == null ? "" : d.seen().look().keys().get(r);
            if (d.draft.edits().dropped().contains(key)) {
                continue;
            }
            List<String> x = new ArrayList<>();
            for (int c = first; c < t.table.getColumnCount(); c++) {
                x.add(String.valueOf(t.table.getValueAt(r, c)).strip());
            }
            l.add(x);
        }
        return l;
    }

    private static List<List<String>> written(Path f, String sheet, List<String> heads) throws Exception {
        Xlsx.Sheet s = Xlsx.readAll(f).stream().filter(k -> k.name().equals(sheet)).findFirst()
                .orElseThrow(() -> new AssertionError(sheet + " is not in " + themythofcrawl.export.ExportOut.class.getSimpleName() + f));
        int at = 0;
        while (!s.rows().get(at).stream().map(String::valueOf).map(String::strip).toList().containsAll(heads)) {
            at++;
            assertTrue(at < s.rows().size(), "no line with " + heads + " in " + s.rows());
        }
        List<String> top = s.rows().get(at).stream().map(o -> o == null ? "" : String.valueOf(o).strip()).toList();
        List<List<String>> l = new ArrayList<>();
        for (int r = at; r < s.rows().size(); r++) {
            List<String> x = new ArrayList<>();
            for (String h : heads) {
                int c = top.indexOf(h);
                List<Object> row = s.rows().get(r);
                x.add(c < row.size() && row.get(c) != null ? ExportRunner.text(row.get(c)).strip() : "");
            }
            l.add(x);
        }
        while (l.size() > 1 && l.get(l.size() - 1).stream().allMatch(String::isEmpty)) {
            l.remove(l.size() - 1);
        }
        return l;
    }

    private void same(ExportDeskWorld x, String what) throws Exception {
        List<List<String>> on = new ArrayList<>(ListWorld.get(() -> screen(x.pane.table, x.desk)));
        while (on.size() > 1 && on.get(on.size() - 1).stream().allMatch(String::isEmpty)) {
            on.remove(on.size() - 1);
        }
        for (int c = on.get(0).size() - 1; c >= 0; c--) {           // a picture that only a row has that was taken out: the row is still there to be taken back
            int at = c;
            if (on.get(0).get(c).matches("(Ảnh|Picture|Image) \\d+") && on.stream().skip(1).allMatch(r -> r.get(at).isEmpty())) {
                for (int r = 0; r < on.size(); r++) {
                    List<String> l = new ArrayList<>(on.get(r));
                    l.remove(c);
                    on.set(r, l);
                }
            }
        }
        Path to = Files.createDirectories(dir.resolve("ra"));
        ExportFiles.Done d = ExportFiles.write(x.ui.project, x.ui.project.store(), x.desk.draft.state(), x.desk.data(), x.desk.extra(), new ExportFiles.Target("so", to, false));
        List<List<String>> in = written(d.out().file(), x.desk.tab().name(), on.get(0));
        assertEquals(String.join("\n", on.stream().map(String::valueOf).toList()), String.join("\n", in.stream().map(String::valueOf).toList()), what);
        Files.delete(d.out().file());
    }

    @Test
    void whatIsOnTheScreenIsWhatIsInTheFileWhateverWasDone() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.TEAM_ASK)) {
            for (String design : List.of(ExportSpec.TEAM, ExportSpec.TEAM_ASK)) {
                x.review(design);
                same(x, design);
                for (int seed = Integer.getInteger("from", 1), to = seed + Integer.getInteger("seeds", 4); seed < to; seed++) {
                    Random r = new Random(seed * 31L + design.hashCode());
                    StringBuilder done = new StringBuilder(design + ", seed " + seed + ":");
                    for (int step = 0; step < 14; step++) {
                        try {
                            x.act(() -> any(x, r, done));
                        } catch (AssertionError e) {
                            throw new AssertionError(done + "\n" + e.getMessage(), e);
                        }
                    }
                    try {
                        same(x, done.toString());
                    } catch (AssertionError e) {
                        throw new AssertionError(done + "\n" + e.getMessage(), e);
                    }
                }
            }
        }
    }

    /** One thing a user could do now. */
    private static void any(ExportDeskWorld x, Random r, StringBuilder done) {
        ReviewTable t = x.pane.table;
        int rows = t.shownRows(), cols = t.table.getColumnCount();
        String sheet = x.desk.tab().sheet();
        int what = r.nextInt(13);
        done.append(' ').append(what);
        if (rows > 0) {
            pick(t, r.nextInt(rows), 1 + r.nextInt(cols - 1));
        }
        switch (what) {
            case 0, 1 -> {
                int a = t.table.getSelectedRow(), c = t.table.getSelectedColumn();
                if (a >= 0 && t.table.isCellEditable(a, c)) {
                    type(t, a, c, "chữ " + r.nextInt(99) + (r.nextBoolean() ? "\ndòng hai" : ""));
                }
            }
            case 2 -> t.flipPicked();
            case 3 -> t.add();
            case 4 -> t.moveRows(r.nextBoolean() ? -1 : 1);
            case 5 -> t.paste("a" + r.nextInt(9) + "\tb\nc\td");
            case 6 -> {
                List<ExportSpec.Col> l = x.desk.spec().sheet(sheet).cols();
                ExportSpec.Col c = l.get(r.nextInt(l.size()));
                x.pane.columns.set(c.id(), x.desk.spec().stand(x.desk.spec().sheet(sheet), c.id()) != ExportSpec.Stand.IN || cols < 5);
            }
            case 7 -> {
                List<ExportSpec.Col> l = x.desk.spec().sheet(sheet).cols();
                x.pane.columns.move(l.get(r.nextInt(l.size())).id(), r.nextBoolean() ? 1 : -1);
            }
            case 8 -> x.pane.lang.setSelectedIndex(r.nextInt(2), true);
            case 9 -> x.desk.draft.addColumn(sheet, "Cột " + r.nextInt(1000), "Column " + r.nextInt(1000), r.nextBoolean() ? "sẵn" : "", false, null);
            case 10 -> x.pane.undo();
            case 11 -> {
                List<ExportDesk.Tab> l = x.desk.tabs().stream().filter(k -> x.desk.spec().sheet(k.sheet()) != null && !Columns.of(x.desk.spec().sheet(k.sheet()).type()).isEmpty()).toList();
                x.desk.show(l.get(r.nextInt(l.size())));
            }
            default -> x.desk.draft.look(s -> s.pictures(ProjectWorkbook.Pictures.values()[r.nextInt(4)], 220));
        }
    }

    /** A review that is open while another workspace is opened belongs to the one it was opened in. */
    @Test
    void whatWasBeingLookedThroughStaysWithItsOwnProject() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir).review(ExportSpec.ASK)) {
            ExportFiles files = x.ui.exportPage.designs;
            Path own = x.ui.project.store().dir();
            ExportEdits mine = ExportEdits.NONE.drop(List.of(x.desk.seen().look().keys().get(0)));
            var state = new themythofcrawl.export.ExportDraft.State(x.spec(), mine);
            x.w.act(() -> {
                x.w.t.engine.open(new themythofcrawl.app.MemoryStorage());
                files.keep(state, false);                          // what the window does when it has to go
            });
            assertEquals(mine, new themythofcrawl.export.ExportStore(own).get(ExportSpec.ASK, new themythofcrawl.project.ProjectConfig()).edits());
        }
    }
}
