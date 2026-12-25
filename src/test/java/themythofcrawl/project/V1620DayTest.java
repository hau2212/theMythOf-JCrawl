package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.export.DayBook;
import themythofcrawl.export.DaySheets;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.Given;
import themythofcrawl.export.Labels;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ProjectData.ApiFact;
import themythofcrawl.project.ProjectData.LocalAccount;
import themythofcrawl.project.ProjectWorkbook.Table;

/** V_16.20 Q3: the report of a day. */
class V1620DayTest {
    private static final LocalDate NOW = LocalDate.now();
    @TempDir
    Path dir;

    /** That time, so many days ago. */
    private static long ago(int days, int hour) {
        return NOW.minusDays(days).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** The accounts, each API found when {@code at} says. */
    private static List<LocalAccount> found(ExportWorld w, ToLongFunction<ApiFact> at) {
        return ProjectData.loadLocal(w.child).stream().map(l -> new LocalAccount(l.letter(), l.name(), l.dir(), l.storage(), l.apis().stream().map(a -> new ApiFact(a.gid(), a.method(), a.path(), a.host(),
                a.branch(), a.http(), a.targetRow(), a.key(), a.qa(), at.applyAsLong(a), a.tags(), a.bugs(), a.roles(), a.hidden())).toList(), l.targets())).toList();
    }

    private static ProjectData data(ExportWorld w, ToLongFunction<ApiFact> at) {
        return ProjectData.build(w.store.config(), found(w, at), w.store.records(), "An");
    }

    private static Given.Source here(ExportWorld w, LocalDate day, Map<String, Integer> todo) {
        return new Given.Source() {
            @Override
            public Given of(SheetDef.Type t, Labels words) {
                return null;
            }

            @Override
            public DaySheets.About day() {
                return new DaySheets.About(day, DayBook.of(w.store.dir()), todo, 2, 0, -1);
            }
        };
    }

    private static ExportSpec spec() {
        return ExportSpec.ofThisComputer().stream().filter(s -> s.id().equals(ExportSpec.DAY)).findFirst().orElseThrow();
    }

    private static ExportRunner.Made made(ExportWorld w, ProjectData d, ExportSpec s, LocalDate day) {
        return ExportRunner.make(d, s, ExportEdits.NONE, ExportRunner.Extra.NONE.here(here(w, day, Map.of("API mới chờ xếp chỗ", 3, "Danh sách đẩy", 0))), false);
    }

    private static List<String> said(ExportRunner.Made m, SheetDef.Type of) {
        return m.tables().stream().filter(t -> t.type() == of).flatMap(t -> t.rows().stream()).map(r -> String.join(" | ", r.stream().map(ExportRunner::text).toList())).toList();
    }

    private static String over(ExportRunner.Made m, String what) {
        return said(m, SheetDef.Type.DAY).stream().filter(s -> s.startsWith(what + " | ")).findFirst().orElse("?").replaceFirst(".* \\| ", "");
    }

    private static DayBook book(ExportWorld w) {
        return DayBook.of(w.store.dir());
    }

    @Test
    void whatWasFoundChangedAndAskedToday() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        long before = ago(3, 9), nine = ago(0, 0) + 60_000;
        book(w).note(data(w, a -> before), ago(1, 18), true);
        // another result, a new API, one that was only called again, a question with an answer
        ExportWorld.more(w.child, e -> {
            V110ProjectTest.cap(e, "GET", "/api/reports/daily", 200);
            V110ProjectTest.cap(e, "POST", "/api/orders", 200);
            var g = e.groups().stream().filter(x -> x.path().equals("/api/users/99")).findFirst().orElseThrow();
            QaItem q = QaItem.create(QaItem.Kind.QA, "Mới hỏi hôm nay?", List.of(), "B", "Bình");
            e.putQa(g, q);
        });
        ToLongFunction<ApiFact> at = a -> a.path().equals("/api/reports/daily") || a.path().equals("/api/orders") && a.method().equals("POST") && a.http() == 200 ? nine : before;
        ProjectData d = data(w, at);
        ExportRunner.Made m = made(w, d, spec(), NOW);
        assertEquals(List.of("00:01 | B · Nhân viên | +3 | GET | /api/reports/daily | Người dùng | 200 | An"), said(m, SheetDef.Type.DAY_NEW));
        assertEquals(List.of("00:01 | B · Nhân viên | 4 | POST | /api/orders | Missing | Done | An"), said(m, SheetDef.Type.DAY_RESULTS));
        List<String> asks = said(m, SheetDef.Type.DAY_ASKS);
        assertEquals(1, asks.size());
        assertTrue(asks.get(0).contains(" | B · Nhân viên | Mới hỏi | 1 | GET | /api/users/{id} | Mới hỏi hôm nay? |  | Bình"), asks.get(0));
        assertEquals(List.of("Câu hỏi chưa có trả lời | 3", "API mới chờ xếp chỗ | 3"), said(m, SheetDef.Type.DAY_TODO));
        assertEquals(List.of("1", "1", "1", "0", "2", "6"), List.of("API mới", "Kết quả đổi", "Câu hỏi mới", "Câu vừa có trả lời", "Lỗi mới đánh dấu", "Việc còn chờ").stream().map(k -> over(m, k)).toList());
        assertTrue(over(m, "So với lúc").endsWith(" 18:00"), over(m, "So với lúc"));
        assertEquals("3/8", over(m, "Đã gọi được, A · Quản lý"));
        assertEquals("5/8 (+2)", over(m, "Đã gọi được, B · Nhân viên"));
        assertEquals("?", over(m, "Dòng mới trên server"), "no round is open");
        assertEquals(List.of(), m.problems());
    }

    @Test
    void aDayWithoutAnythingHasOnlyItsFirstSheet() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectData d = data(w, a -> ago(3, 9));
        book(w).note(d, ago(1, 18), true);
        ExportRunner.Made m = made(w, d, spec(), NOW);
        assertEquals(List.of(SheetDef.Type.DAY, SheetDef.Type.DAY_TODO), m.tables().stream().map(Table::type).toList());
        assertEquals(List.of(), m.problems());
        assertEquals("0", over(m, "Kết quả đổi"));
        // a file with nothing in it is not made
        ExportSpec only = spec().sheets(spec().sheets().stream().filter(s -> s.type() == SheetDef.Type.DAY_NEW).toList());
        assertTrue(made(w, d, only, NOW).stopped());
    }

    @Test
    void theFirstDayIsComparedWithTheFirstLook() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectData d = data(w, a -> ago(3, 9));
        assertEquals("chưa có số liệu để so", over(made(w, d, spec(), NOW), "Kết quả đổi"));
        assertFalse(Files.exists(w.store.dir().resolve(DayBook.DIR)), "looking at it writes nothing");
        book(w).note(d, ago(0, 0) + 1, true);
        String row = d.visibleRows().stream().filter(r -> r.key.equals("GET /api/orders")).findFirst().orElseThrow().id;
        w.store.mark(row, "A", AccStatus.DENIED, "", "Bình", "JCrawl");
        ExportRunner.Made m = made(w, data(w, a -> ago(3, 9)), spec(), NOW);
        assertEquals(1, said(m, SheetDef.Type.DAY_RESULTS).size());
        assertTrue(said(m, SheetDef.Type.DAY_RESULTS).get(0).endsWith("A · Quản lý | 3 | GET | /api/orders | Missing | Denied | Bình"), said(m, SheetDef.Type.DAY_RESULTS).get(0));
        assertNull(book(w).days().stream().filter(x -> x.isBefore(NOW)).findFirst().orElse(null));
    }

    @Test
    void yesterdayAsItWasAtItsEnd() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        long old = ago(5, 9);
        book(w).note(data(w, a -> old), ago(4, 18), true);
        ExportWorld.more(w.child, e -> V110ProjectTest.cap(e, "GET", "/api/late", 200));
        String row = w.again().visibleRows().stream().filter(r -> r.key.equals("DELETE /api/orders/{id}")).findFirst().orElseThrow().id;
        ToLongFunction<ApiFact> at = a -> a.path().equals("/api/late") ? ago(1, 14) : old;
        // yesterday B called one more; today a result is lost again and one more is found
        ProjectData y = data(w, at);
        y.visibleRows().stream().filter(r -> r.id.equals(row)).forEach(r -> {
            r.cell("A").status = AccStatus.DONE;
            r.cell("A").at = ago(1, 15);
            r.cell("A").by = "Bình";
        });
        book(w).note(y, ago(1, 23), true);
        ExportWorld.more(w.child, e -> V110ProjectTest.cap(e, "GET", "/api/today", 200));
        ProjectData d = data(w, a -> a.path().equals("/api/today") ? ago(0, 0) + 1 : at.applyAsLong(a));
        book(w).note(d, ago(0, 0) + 2, true);
        assertEquals(List.of(NOW, NOW.minusDays(1), NOW.minusDays(4)), book(w).days());
        ExportRunner.Made m = made(w, d, spec(), NOW.minusDays(1));
        assertEquals(List.of("14:00 | B · Nhân viên | +3 | GET | /api/late | Người dùng | 200 | An"), said(m, SheetDef.Type.DAY_NEW));
        assertEquals(List.of("15:00 | A · Quản lý | 5 | DELETE | /api/orders/{id} | Missing | Done | Bình"), said(m, SheetDef.Type.DAY_RESULTS));
        assertEquals("4/8 (+1)", over(m, "Đã gọi được, A · Quản lý"));
        assertEquals("4/8 (+1)", over(m, "Đã gọi được, B · Nhân viên"));
        // today: what is lost has no time and comes with who is known
        ExportRunner.Made t = made(w, d, spec(), NOW);
        assertEquals(1, said(t, SheetDef.Type.DAY_RESULTS).size());
        assertTrue(said(t, SheetDef.Type.DAY_RESULTS).get(0).startsWith(" | A · Quản lý | 5 | DELETE | /api/orders/{id} | Done | Missing"), said(t, SheetDef.Type.DAY_RESULTS).get(0));
        // a day nobody was here
        ExportRunner.Made none = made(w, d, spec(), NOW.minusDays(2));
        assertEquals("chưa có số liệu để so", over(none, "Kết quả đổi"));
        assertEquals("CuoiNgay_Cửa_hàng_ABC_" + NOW.minusDays(1).toString().replace("-", ""), ExportOut.name(spec(), w.store.config(), 0, "", NOW.minusDays(1)));
        assertTrue(ExportOut.name(ExportSpec.team(w.store.config()), w.store.config(), 0, "", NOW.minusDays(1)).endsWith(NOW.toString().replace("-", "")), "only the report of a day has the day in its name");
    }

    /** Somebody else worked while JCrawl was closed here: that was not today. */
    @Test
    void whatHappenedWhileItWasClosedIsNotToday() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        book(w).note(data(w, a -> ago(9, 9)), ago(6, 18), true);
        ProjectData d = data(w, a -> ago(9, 9));
        d.visibleRows().stream().filter(r -> r.key.equals("DELETE /api/orders/{id}")).forEach(r -> {
            r.cell("A").status = AccStatus.DONE;
            r.cell("A").at = ago(2, 11);
        });
        d.visibleRows().stream().filter(r -> r.key.equals("GET /api/orders")).forEach(r -> {
            r.cell("A").status = AccStatus.DONE;
            r.cell("A").at = ago(0, 0) + 5;
        });
        assertEquals(List.of("00:00 | A · Quản lý | 3 | GET | /api/orders | Missing | Done | "), said(made(w, d, spec(), NOW), SheetDef.Type.DAY_RESULTS));
    }

    @Test
    void theSameApiUnderABetterPathOrInTheListIsNoChange() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ExportWorld.more(w.child, e -> V110ProjectTest.cap(e, "GET", "/api/carts/7", 200));
        book(w).note(data(w, a -> ago(3, 9)), ago(1, 18), true);
        ExportWorld.more(w.child, e -> {
            V110ProjectTest.cap(e, "GET", "/api/carts/8", 200);
            e.setTargets(ListsBefore.numbered(w.store, e.targets(), themythofcrawl.excel.TargetList.fromRows(List.of(List.of("STT", "PROTOCOL", "PATH", "VỊ TRÍ"), List.of("1", "GET", "/api/users/{id}", "Người dùng"),
                    List.of("2", "GET", "/api/profile", "Người dùng"), List.of("3", "GET", "/api/admin/stats", "Quản trị")), "moi.xlsx", "S").loadedAt(System.currentTimeMillis())));
        });
        ExportRunner.Made m = made(w, data(w, a -> ago(3, 9)), spec(), NOW);
        assertEquals(List.of(), said(m, SheetDef.Type.DAY_RESULTS));
        assertEquals("0", over(m, "Kết quả đổi"));
    }

    @Test
    void oneAccountInItsOwnFileAndEnglish() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        book(w).note(data(w, a -> ago(3, 9)), ago(1, 18), true);
        for (String l : List.of("A", "B")) {
            w.store.mark(w.again().visibleRows().stream().filter(r -> r.key.equals(l.equals("A") ? "GET /api/orders" : "POST /api/orders")).findFirst().orElseThrow().id, l, AccStatus.DONE, "", "An", "JCrawl");
        }
        ProjectData d = data(w, a -> ago(3, 9));
        ExportSpec s = spec().letters(List.of("B")).lang("en");
        assertTrue(s.ofAccounts() && s.ofDay() && !s.canHaveNews() && !s.ofMemory());
        ExportRunner.Made m = made(w, d, s, NOW);
        assertEquals(1, said(m, SheetDef.Type.DAY_RESULTS).size());
        assertTrue(said(m, SheetDef.Type.DAY_RESULTS).get(0).contains("B · Nhân viên | 4 | POST"));
        assertEquals("1", over(m, "Changed results"));
        assertEquals(1, said(m, SheetDef.Type.DAY).stream().filter(x -> x.startsWith("Reached, ")).count());
        for (SheetDef.Type t : List.of(SheetDef.Type.DAY, SheetDef.Type.DAY_TODO)) {
            for (String line : said(m, t)) {
                assertFalse(line.replace("B · Nhân viên", "").matches(".*[ăâđêôơưĂÂĐÊÔƠƯáàảãạéèẻẽẹíìỉĩịóòỏõọúùủũụýỳỷỹỵấầẩẫậắằẳẵặếềểễệốồổỗộớờởỡợứừửữự].*"), line);
            }
        }
        List<Path> files = ExportOut.write(w.store, d, spec(), ExportEdits.NONE, ExportRunner.Extra.NONE.here(here(w, NOW, Map.of())), "ngay.xlsx", null, true, "An").files();
        assertEquals(2, files.size());
        assertTrue(files.get(0).toString().replace('\\', '/').contains("/bao-cao/cuoi-ngay/"), files.toString());
    }

    @Test
    void aRowLeftOutAndACellChangedByHand() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectData old = data(w, a -> ago(3, 9));
        book(w).note(old, ago(1, 18), true);
        String x = old.visibleRows().stream().filter(r -> r.key.equals("GET /api/orders")).findFirst().orElseThrow().id;
        w.store.mark(x, "A", AccStatus.DONE, "", "An", "JCrawl");
        w.store.mark(x, "B", AccStatus.OOS, "", "An", "JCrawl");
        ProjectData d = data(w, a -> ago(3, 9));
        ExportRunner.Extra e = ExportRunner.Extra.NONE.here(here(w, NOW, Map.of()));
        String sheet = spec().sheets().stream().filter(s -> s.type() == SheetDef.Type.DAY_RESULTS).findFirst().orElseThrow().id();
        ExportRunner.Look l = ExportRunner.look(d, spec(), ExportEdits.NONE, e, sheet);
        assertEquals(List.of("day:" + x + "/A", "day:" + x + "/B"), new ArrayList<>(new java.util.TreeSet<>(l.keys())));
        ExportEdits by = ExportEdits.NONE.drop(List.of("day:" + x + "/A")).cell("day:" + x + "/B", "AFTER", "OOS", "Không test");
        ExportRunner.Made m = ExportRunner.make(d, spec(), by, e, false);
        assertEquals(1, said(m, SheetDef.Type.DAY_RESULTS).size());
        assertTrue(said(m, SheetDef.Type.DAY_RESULTS).get(0).contains("| Done | Không test"), said(m, SheetDef.Type.DAY_RESULTS).get(0));
    }

    // ------------------------------------------------------------------ what is kept
    @Test
    void onlySoManyDaysAreKeptAndDamagedOnesDoNoHarm() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectData d = data(w, a -> ago(90, 9));
        for (int i = 60; i > 0; i--) {
            book(w).note(d, ago(i, 18), false);
        }
        Path at = w.store.dir().resolve(DayBook.DIR);
        assertEquals(40, book(w).days().size());
        try (var l = Files.list(at)) {
            assertEquals(41, l.count(), "forty days, and the first look");
        }
        Files.write(at.resolve(NOW.minusDays(1).toString().replace("-", "") + ".json.gz"), new byte[] {1, 2, 3});
        book(w).note(d, ago(0, 0) + 1, true);
        ExportRunner.Made m = made(w, d, spec(), NOW);
        assertTrue(over(m, "So với lúc").endsWith(" 18:00"), "the day before the damaged one");
        assertEquals("0", over(m, "Kết quả đổi"));
    }

    @Test
    void itIsWrittenOnlyWhenSomethingChangedAndNotAllTheTime() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectData d = data(w, a -> ago(3, 9));
        long t = ago(0, 1);
        book(w).note(d, t, false);
        Path f = w.store.dir().resolve(DayBook.DIR).resolve(NOW.toString().replace("-", "") + ".json.gz");
        Files.delete(f);
        book(w).note(d, t + 3_600_000, false);
        assertFalse(Files.exists(f), "nothing changed");
        w.store.mark(d.visibleRows().get(0).id, "A", AccStatus.OOS, "", "An", "JCrawl");
        ProjectData e = data(w, a -> ago(3, 9));
        book(w).note(e, t + 1000, false);
        assertFalse(Files.exists(f), "a second after the last time");
        book(w).note(e, t + 1000, true);
        assertTrue(Files.exists(f), "it is closed now");
        Files.delete(f);
        book(w).note(e, t + 24 * 3_600_000, false);
        assertEquals(NOW.plusDays(1), book(w).days().get(0), "a new day is always written");
    }

    @Test
    void theProjectWritesItWhileItIsRead() throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        ProjectSync s = new ProjectSync(w.store, new ProjectSync.Host() {
            @Override
            public Path workspaceDir() {
                return w.child;
            }

            @Override
            public void flush() {
            }

            @Override
            public boolean applyAnswer(String qaId, QaItem.Msg msg) {
                return false;
            }
        });
        s.cycle();
        assertEquals(List.of(NOW), book(w).days());
        s.close();
        assertTrue(Files.exists(w.store.dir().resolve(DayBook.DIR).resolve("bat-dau.json.gz")));
    }
}
