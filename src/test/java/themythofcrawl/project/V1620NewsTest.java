package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.Xlsx.CellTone;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.LastExports;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ProjectWorkbook.Table;

/** V_16.20 Q2: what is not as it was in the last file, coloured where it stands and told in a sheet of its own. */
class V1620NewsTest {
    @TempDir
    Path dir;

    private static ExportRunner.Extra x(ExportWorld w) {
        return new ExportRunner.Extra(ExportWorld.log(), null, null, java.util.Set.of()).last(LastExports.of(w.store.dir()));
    }

    private static ExportRunner.Made made(ExportWorld w, ExportSpec s, ExportEdits e) {
        return ExportRunner.make(w.again(), s, e, x(w), false);
    }

    private static Path write(ExportWorld w, ExportSpec s, ExportEdits e) {
        return ExportOut.write(w.store, w.again(), s, e, x(w), "ra-" + System.nanoTime() + ".xlsx", null, false, "An").files().get(0);
    }

    private static void sleep(ExportWorld w, int days) throws Exception {
        ExportWorld.sleep(w.store, days);
    }

    private static List<String> news(ExportRunner.Made m) {
        Table t = V1618ExportSpecTest.table(m, SheetDef.Type.NEWS);
        return t.rows().stream().map(r -> String.join(" | ", r.stream().map(ExportRunner::text).toList())).toList();
    }

    private static List<String> marks(ExportRunner.Made m) {
        List<String> l = new ArrayList<>();
        for (Table t : m.tables()) {
            for (int r = 0; r < t.rows().size(); r++) {
                for (int c = 0; c < t.rows().get(r).size(); c++) {
                    CellTone k = Xlsx.mark(t.rows().get(r).get(c));
                    if (k != null && t.type() != SheetDef.Type.NEWS) {
                        l.add(t.name() + "/" + t.key(r) + "/" + t.cols().get(c) + "/" + k);
                    }
                }
            }
        }
        return l;
    }

    private static String id(ExportWorld w, String key) {
        return w.again().rows().stream().filter(r -> r.key.equals(key)).findFirst().orElseThrow(() -> new AssertionError(w.again().rows().stream().map(r -> r.key).toList())).id;
    }

    /** The report of the project without the sheets that would say everything twice. */
    private static ExportSpec small(ExportWorld w) {
        ExportSpec s = ExportSpec.team(w.data.config()).news(true);
        return s.sheets(s.sheets().stream().map(k -> k.on(k.type() == SheetDef.Type.NEWS || k.type() == SheetDef.Type.SUMMARY)).toList());
    }

    // ------------------------------------------------------------------ easy
    @Test
    void theFirstFileHasNothingToBeComparedWith() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportRunner.Made m = made(w, small(w), ExportEdits.NONE);
        assertEquals(List.of(SheetDef.Type.SUMMARY), m.tables().stream().map(Table::type).toList());
        assertEquals(List.of("Chưa có lần xuất trước để so, file này là mốc cho lần sau"), m.problems().stream().map(ExportRunner.Problem::text).toList());
        assertFalse(m.problems().get(0).stops());
        assertEquals(0, m.news().since());
        assertEquals(List.of(), marks(m));
        assertFalse(Files.exists(w.store.dir().resolve(LastExports.DIR)), "looking at it keeps nothing");
    }

    @Test
    void nothingChangedIsSaid() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        write(w, small(w), ExportEdits.NONE);
        ExportRunner.Made m = made(w, small(w), ExportEdits.NONE);
        assertEquals(List.of(" | Không có gì đổi |  |  |  | "), news(m));
        assertTrue(m.news().nothing() && m.news().since() > 0);
        assertEquals(List.of(), marks(m));
    }

    @Test
    void aCellThatChangedIsColouredAndTold() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        write(w, s, ExportEdits.NONE);
        String del = id(w, "DELETE /api/orders/{id}");
        w.store.rowNote(del, "đã hỏi quản lý", "An");
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        assertEquals(List.of("Tổng hợp/" + del + "/" + Columns.NOTE + "/CHANGED"), marks(m));
        Table t = V1618ExportSpecTest.table(m, SheetDef.Type.SUMMARY);
        assertEquals(List.of("Tổng hợp | Ô đổi | DELETE /api/orders/{id} | " + t.header().get(t.cols().indexOf(Columns.NOTE)) + " | chỉ quản lý xóa được | đã hỏi quản lý"), news(m));
        assertEquals(List.of(1, 0, 0), List.of(m.news().changed(), m.news().fresh(), m.news().gone()));
        ExportRunner.Look l = ExportRunner.look(w.again(), s, ExportEdits.NONE, x(w), "summary");
        assertEquals(Map.of(ExportEdits.at(del, Columns.NOTE), "chỉ quản lý xóa được"), l.last());
        // the link leads to that very cell
        Xlsx.Link at = (Xlsx.Link) unwrap(V1618ExportSpecTest.table(m, SheetDef.Type.NEWS).rows().get(0).get(0));
        assertEquals("'Tổng hợp'!" + ProjectWorkbook.col(t.cols().indexOf(Columns.NOTE)) + (V1618ExportSpecTest.keys(t).indexOf(del) + 2), at.location());
    }

    private static Object unwrap(Object o) {
        return o instanceof Xlsx.StyledCell s ? unwrap(s.value()) : o;
    }

    // ------------------------------------------------------------------ harder
    @Test
    void aNewApiAnApiThatIsGoneAndAStatus() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        write(w, s, ExportEdits.NONE);
        ExportWorld.more(w.child, b -> {
            V110ProjectTest.cap(b, "GET", "/api/carts/7", 200);
            V110ProjectTest.cap(b, "DELETE", "/api/orders/5", 200);
        });
        String profile = id(w, "GET /api/profile");
        ExportRunner.Made m = made(w, s, ExportEdits.NONE.drop(List.of(profile)));
        List<String> n = news(m);
        assertTrue(n.stream().anyMatch(k -> k.startsWith("Tổng hợp | Dòng mới | GET /api/carts/7")), n.toString());
        assertTrue(n.contains("Tổng hợp | Không còn | GET /api/profile |  |  | "), n.toString());
        assertEquals(1, m.news().fresh());
        assertEquals(1, m.news().gone());
        String cart = id(w, "GET /api/carts/{id}");
        Table t = V1618ExportSpecTest.table(m, SheetDef.Type.SUMMARY);
        long shown = t.cols().size() - t.hidden().size();
        assertEquals(shown, marks(m).stream().filter(k -> k.startsWith("Tổng hợp/" + cart + "/") && k.endsWith("/FRESH")).count(), "the whole row, only what can be seen");
        assertTrue(marks(m).stream().noneMatch(k -> k.contains("/" + Columns.TESTED_AT + "/CHANGED") || k.contains("/" + Columns.STT + "/CHANGED") && !k.contains(cart)), marks(m).toString());
        // the link of what is gone leads nowhere: it is a word
        assertTrue(V1618ExportSpecTest.table(m, SheetDef.Type.NEWS).rows().stream().filter(r -> ExportRunner.text(r.get(1)).equals("Không còn")).allMatch(r -> unwrap(r.get(0)) instanceof String));
    }

    /** What the file of before said, as an older one would have. */
    private static void rewrite(ExportWorld w, String from, String to) throws Exception {
        try (Stream<Path> l = Files.walk(w.store.dir().resolve(LastExports.DIR))) {
            for (Path f : l.filter(Files::isRegularFile).toList()) {
                String s;
                try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(Files.newInputStream(f))) {
                    s = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
                assertTrue(s.contains(from), s);
                try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(Files.newOutputStream(f))) {
                    out.write(s.replace(from, to).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
        }
    }

    /** "/carts/7" is "/carts/{id}" as soon as there is another one of them: the same API, not a new one. */
    @Test
    void anApiWhosePathIsKnownBetterIsTheSameOne() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        ExportWorld.more(w.child, b -> V110ProjectTest.cap(b, "GET", "/api/carts/7", 200));
        assertTrue(id(w, "GET /api/carts/{id}").startsWith("K:"));
        write(w, s, ExportEdits.NONE);
        rewrite(w, "K:GET /api/carts/{id}", "K:GET /api/carts/seven");
        rewrite(w, "/api/carts/7", "/api/carts/seven");
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        assertTrue(news(m).stream().anyMatch(k -> k.contains("Ô đổi") && k.endsWith("/api/carts/seven | /api/carts/7")), news(m).toString());
        assertEquals(List.of(0, 0), List.of(m.news().fresh(), m.news().gone()), news(m).toString());
    }

    @Test
    void oneThingInSeveralSheetsIsToldOnce() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.team(w.data.config()).news(true);
        s = s.sheets(s.sheets().stream().map(k -> k.on(k.type() != SheetDef.Type.LOG)).toList());
        write(w, s, ExportEdits.NONE);
        String del = id(w, "DELETE /api/orders/{id}");
        w.store.rowNote(del, "đã hỏi quản lý", "An");
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        assertEquals(1, news(m).stream().filter(k -> k.endsWith("đã hỏi quản lý")).count(), news(m).toString());
        assertTrue(marks(m).stream().filter(k -> k.contains(del) && k.contains(Columns.NOTE)).count() > 1, "coloured wherever it stands: " + marks(m));
    }

    @Test
    void aFileInEnglishIsComparedWithTheEnglishOne() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec vi = small(w), en = vi.lang("en");
        write(w, vi, ExportEdits.NONE);
        assertEquals(0, made(w, en, ExportEdits.NONE).news().since(), "its reader has none yet");
        write(w, en, ExportEdits.NONE);
        String del = id(w, "DELETE /api/orders/{id}");
        w.store.rowNote(del, "đã hỏi", "An");
        ExportRunner.Made m = made(w, en, ExportEdits.NONE);
        List<String> n = news(m);
        assertEquals(1, n.size(), n.toString());
        assertTrue(n.get(0).startsWith("Summary | Changed cell | DELETE /api/orders/{id} | "), n.toString());
        Table t = V1618ExportSpecTest.table(m, SheetDef.Type.NEWS);
        assertEquals("What is new", t.name());
        assertTrue(t.header().get(4).matches("Before \\(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d\\)"), t.header().toString());
    }

    @Test
    void theOneBeforeTodayIsTakenUnlessTheUserPicksAnother() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        String del = id(w, "DELETE /api/orders/{id}");
        write(w, s, ExportEdits.NONE);
        sleep(w, 3);
        w.store.rowNote(del, "hôm nay", "An");
        write(w, s, ExportEdits.NONE);
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        assertEquals(1, m.news().changed(), "a second file of today still says what the reader has not seen");
        List<Long> all = m.news().all();
        assertEquals(2, all.size());
        assertTrue(all.get(0) > all.get(1) && m.news().since() == all.get(1));
        LastExports last = LastExports.of(w.store.dir());
        last.pick(s.id(), all.get(0));
        assertTrue(made(w, s, ExportEdits.NONE).news().nothing());
        last.pick(s.id(), 0);
        assertEquals(1, made(w, s, ExportEdits.NONE).news().changed());
    }

    @Test
    void anAccountOrAColumnThatIsThereNowIsNoChange() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        write(w, s.letters(List.of("A", "C")).sheet("summary", k -> k.col(k.col(Columns.NOTE).on(false))), ExportEdits.NONE);
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        assertTrue(marks(m).stream().noneMatch(k -> k.contains("ACC:B") || k.contains(Columns.NOTE)), marks(m).toString());
        assertTrue(m.news().fresh() == 0, news(m).toString());
    }

    /** The list of the client was loaded in between: the same API has another code now. */
    @Test
    void anApiThatBecameARowOfTheListIsTheSameOne() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        write(w, s, ExportEdits.NONE);
        String was = id(w, "GET /api/profile");
        assertTrue(was.startsWith("K:"), was);
        ExportWorld.more(w.admin, b -> b.setTargets(TargetList.fromRows(List.of(List.of("STT", "PROTOCOL", "PATH", "VỊ TRÍ"), List.of("1", "GET", "/api/users/{id}", "Người dùng"), List.of("2", "GET", "/api/admin/stats", "Quản trị"),
                List.of("3", "GET", "/api/orders", "Đơn hàng"), List.of("4", "POST", "/api/orders", "Đơn hàng"), List.of("5", "DELETE", "/api/orders/{id}", "Đơn hàng"), List.of("6", "GET", "/api/profile", "Hồ sơ")),
                "chuan2.xlsx", "S").loadedAt(ExportWorld.AT + 5)));
        String now = id(w, "GET /api/profile");
        if (now.equals(was)) {
            return;                          // the project keeps the list it was made with
        }
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        assertTrue(news(m).stream().noneMatch(k -> k.contains("/api/profile") && !k.contains("Ô đổi")), news(m).toString());
    }

    // ------------------------------------------------------------------ the client
    @Test
    void theClientIsNotToldWhatHeCannotSee() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.report().news(true);
        write(w, s, ExportEdits.NONE);
        ExportWorld.more(w.child, b -> V110ProjectTest.cap(b, "GET", "/api/hidden/secret-path", 200));
        String del = id(w, "DELETE /api/orders/{id}");
        w.store.rowNote(del, "ghi chú nội bộ mới", "An");
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        Table t = m.tables().stream().filter(k -> k.type() == SheetDef.Type.SUMMARY || k.type() == SheetDef.Type.ACCOUNT).findFirst().orElseThrow();
        boolean seen = V1618ExportSpecTest.shown(t).stream().anyMatch(h -> h.equals(t.header().get(t.cols().indexOf(Columns.NOTE))));
        assertEquals(seen, String.valueOf(news(m)).contains("nội bộ mới"), news(m).toString());
        for (List<Object> r : V1618ExportSpecTest.table(m, SheetDef.Type.NEWS).rows()) {
            assertEquals(6, r.size());
        }
        assertTrue(m.problems().stream().noneMatch(p -> p.text().contains("nội bộ nên không")), m.problems().toString());
    }

    /** A file about two questions says nothing of the others. */
    @Test
    void questionsThatWereNotPickedAreNotGone() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.ask().news(true);
        write(w, s, ExportEdits.NONE);
        ExportRunner.Made m = ExportRunner.make(w.again(), s, ExportEdits.NONE, x(w).only(List.of("qa-0000000001")), false);
        assertTrue(m.news().nothing(), news(m).toString());
        ExportRunner.Made all = ExportRunner.make(w.again(), s, ExportEdits.NONE.drop(List.of("qa-0000000002")), x(w), false);
        assertEquals(1, all.news().gone(), news(all).toString());
    }

    @Test
    void anAnswerIsNews() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.teamAsk().news(true);
        write(w, s, ExportEdits.NONE);
        ExportRunner.Made m = made(w, s, ExportEdits.NONE.cell("qa-0000000001", Columns.Q_ANSWER, "", "Đúng thiết kế"));
        assertTrue(news(m).stream().anyMatch(k -> k.contains("Ô đổi") && k.endsWith("|  | Đúng thiết kế")), news(m).toString());
    }

    // ------------------------------------------------------------------ the file itself
    @Test
    void theColoursAreInTheFileAndTheLettersStay() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        Path one = write(w, s, ExportEdits.NONE);
        assertFalse(styles(one).contains("FFFDE68A"), "no colour of ours without something new");
        String del = id(w, "DELETE /api/orders/{id}");
        w.store.mark(del, "B", AccStatus.DONE, "", "An", "JCrawl");
        ExportWorld.more(w.child, b -> V110ProjectTest.cap(b, "GET", "/api/carts/7", 200));
        Path two = write(w, s, ExportEdits.NONE);
        assertTrue(styles(two).contains("FFFDE68A") && styles(two).contains("FFFEF6D8"));
        Object done = Xlsx.StyledCell.of("Đã gọi", CellTone.DONE_GREEN), now = Xlsx.marked(done, CellTone.CHANGED);
        assertEquals(CellTone.CHANGED, Xlsx.mark(now));
        assertEquals(done, Xlsx.unmarked(now));
        assertEquals(Xlsx.shown(done).bold(), Xlsx.shown(now).bold());
        assertEquals("x", Xlsx.unmarked("x"));
        assertNull(Xlsx.mark(done));
        for (Object o : List.of(0.5, "chữ", new Xlsx.Link("a", "'b'!A1"), Xlsx.Formula.of("1+1", 2), Xlsx.StyledCell.of(0.25, CellTone.PERCENT), Xlsx.StyledCell.of("x", CellTone.ANSWER),
                Xlsx.StyledCell.of("x", CellTone.DONE_GREEN).with(new Xlsx.Look(CellTone.MISSING_RED, true, true)))) {
            Xlsx.Look a = Xlsx.shown(o), b = Xlsx.shown(Xlsx.unmarked(Xlsx.marked(o, CellTone.FRESH)));
            assertEquals(List.of(a.bold(), a.wrap()), List.of(b.bold(), b.wrap()), o.toString());
            assertEquals(ExportRunner.text(o), ExportRunner.text(Xlsx.marked(o, CellTone.FRESH)));
        }
    }

    private static String styles(Path xlsx) throws Exception {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(xlsx.toFile())) {
            return new String(z.getInputStream(z.getEntry("xl/styles.xml")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    @Test
    void withoutTheSheetTheFileIsTheOneItWas() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = ExportSpec.team(w.data.config());
        assertEquals(s, s.news(true).news(false), "on and off again is the design as it was");
        ExportRunner.Made before = ExportRunner.make(w.again(), s, ExportEdits.NONE, new ExportRunner.Extra(ExportWorld.log(), null, null, java.util.Set.of()), false);
        write(w, s, ExportEdits.NONE);
        w.store.rowNote(id(w, "DELETE /api/orders/{id}"), "khác", "An");
        assertFalse(made(w, s, ExportEdits.NONE).news().on());
        assertEquals(List.of(), marks(made(w, s, ExportEdits.NONE)));
        w.store.rowNote(id(w, "DELETE /api/orders/{id}"), "chỉ quản lý xóa được", "An");
        String[] was = ExportWorld.text(before.tables()).split("\n"), now = ExportWorld.text(made(w, s, ExportEdits.NONE).tables()).split("\n");
        assertEquals(was.length, now.length);
        for (int i = 0; i < was.length; i++) {
            assertEquals(was[i], now[i]);
        }
    }

    @Test
    void aDamagedFileOfBeforeIsNoFileOfBefore() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        write(w, s, ExportEdits.NONE);
        long at = LastExports.of(w.store.dir()).list(s).get(0);
        try (Stream<Path> l = Files.walk(w.store.dir().resolve(LastExports.DIR))) {
            for (Path f : l.filter(Files::isRegularFile).toList()) {
                Files.write(f, new byte[] {1, 2, 3});
            }
        }
        assertEquals(List.of(at), LastExports.of(w.store.dir()).list(s));
        ExportRunner.Made m = made(w, s, ExportEdits.NONE);
        assertEquals(0, m.news().since());
        assertTrue(m.problems().stream().noneMatch(ExportRunner.Problem::stops));
    }

    @Test
    void onlySomeAreKept() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportSpec s = small(w);
        for (int i = 0; i < 20; i++) {
            write(w, s, ExportEdits.NONE);
            sleep(w, 1);
        }
        assertEquals(15, LastExports.of(w.store.dir()).list(s).size());
    }
}
