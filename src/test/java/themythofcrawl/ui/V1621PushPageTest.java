package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.core.PushList;
import themythofcrawl.model.Service;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;

/** V_16.21 Dự án > Đẩy lên server: first the way, then one button; what the round has already is said in every line and asked before a push. */
class V1621PushPageTest {
    private static final Service SHOP = new Service("shop.example.test", 443, true), API = new Service("api.example.test", 443, true);

    private static PushList.Item item(Service s, String method, String path, String body, int status, long at) {
        byte[] q = (method + " " + path + " HTTP/1.1\r\nHost: " + s.host() + "\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8);
        byte[] a = ("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\n\r\n{\"n\":" + at + "}").getBytes(StandardCharsets.UTF_8);
        return new PushList.Item(0, s, q, a, 1_700_000_000_000L + at, "PROXY", "Burp proxy", "", 1L);
    }

    private static PushList.Item get(String path, int status, long at) {
        return item(SHOP, "GET", path, "", status, at);
    }

    /** What the made-up server does with a write; it keeps what came. */
    private static final class Server {
        volatile java.util.function.IntUnaryOperator says = n -> 201;
        volatile Runnable before = () -> { };
        final List<String> posts = Collections.synchronizedList(new ArrayList<>());
        final java.util.concurrent.atomic.AtomicInteger tries = new java.util.concurrent.atomic.AtomicInteger();

        ElasticPush make() {
            return new ElasticPush((m, url, h, b) -> {
                if (!"POST".equals(m)) {
                    return new TrackingClient.Page(404, "", "");
                }
                before.run();
                int code = says.applyAsInt(tries.incrementAndGet());
                if (code < 300) {
                    posts.add(b);
                }
                return new TrackingClient.Page(code, "{}", code < 300 ? "" : "lỗi thử " + code);
            });
        }
    }

    private static void connect(MainPanel ui, Server server, String round) {
        ui.tracking.setConfig(new TrackingConfig("https://tracking.example.test", "", "", "", round, "me", 0, 0, ""));
        ui.autoPush.elasticFactory = c -> server.make();
        ui.autoPush.setElastic(new ElasticPush.Config("https", "elastic.example.test", 443, "BASIC", "tester", "", ""));
        ui.autoPush.setSecret("synthetic-pw", true);
    }

    /** Lets everything on its way finish, until {@code ok}. */
    private static void until(String what, java.util.function.BooleanSupplier ok) {
        for (int i = 0; i < 400 && !ok.getAsBoolean(); i++) {
            java.awt.SecondaryLoop loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            javax.swing.Timer t = new javax.swing.Timer(15, x -> loop.exit());
            t.setRepeats(false);
            t.start();
            loop.enter();
        }
        assertTrue(ok.getAsBoolean(), "waited too long: " + what);
    }

    private static void add(MainPanel ui, PushList.Item... items) {
        int want = ui.pushList.size() + items.length;
        ui.pushList.add(List.of(items));
        until("the rows", () -> ui.pushListPage.table.rows().size() == want);
    }

    private static String state(MainPanel ui, int row) {
        return ui.pushListPage.table.rows().get(row).cells().get(7).text();
    }

    private static List<Integer> ticked(MainPanel ui) {
        List<PushList.Item> l = ui.pushList.items();
        return IntStream.range(0, l.size()).filter(i -> l.get(i).included()).boxed().toList();
    }

    private static PushForm form(MainPanel ui, List<LoggerExportDialog.Row> rows, PushForm.Want want) {
        PushLook look = new PushLook(ui);
        return new PushForm(ui, rows, rows.stream().map(r -> want.pushed().test(r) ? PushLook.Kind.HERE : look.of(r)).toList(), want);
    }

    // ------------------------------------------------------------------ the list
    @Test
    void ofTheSameCallOneIsTickedAndTheGoodOneWins() {
        PushList l = new PushList();
        assertEquals(0, l.add(List.of(get("/a", 500, 1))).twins());
        assertEquals(1, l.add(List.of(get("/a", 200, 2))).twins());
        assertEquals(List.of(false, true), l.items().stream().map(PushList.Item::included).toList(), "the 2xx one takes the tick");
        assertEquals(1, l.add(List.of(get("/a", 200, 3))).twins());
        assertEquals(1, l.add(List.of(get("/a", 404, 4))).twins());
        assertEquals(List.of(false, true, false, false), l.items().stream().map(PushList.Item::included).toList());
        assertEquals(0, l.add(List.of(get("/a?action=xem", 200, 5), item(API, "GET", "/a", "", 200, 6), item(SHOP, "POST", "/a", "x", 200, 7), item(SHOP, "POST", "/a", "y", 200, 8))).twins(),
                "another query, host, method or body is another call");
        long keep = l.items().get(1).id();
        assertEquals(Set.of(keep), Set.copyOf(l.twins().values()));
        assertEquals(3, l.twins().size());
        assertEquals(3, l.dedupe());
        assertTrue(l.twins().isEmpty());
        assertEquals(5, l.size());
        l.include(List.of(keep), false);
        l.add(List.of(get("/a", 200, 9)));
        assertTrue(l.items().get(5).included(), "the other one was unticked by hand: this one is wanted");
    }

    /** Whatever is added in whatever order: of the same call never more than one is ticked by the program, and what "Bỏ trùng" removes is what was said. */
    @Test
    void addingAnythingNeverTicksTheSameCallTwice() {
        for (int seed = 0; seed < 300; seed++) {
            Random r = new Random(seed);
            PushList l = new PushList();
            int twins = 0;
            for (int k = 0; k < 25; k++) {
                List<PushList.Item> in = new ArrayList<>();
                for (int n = r.nextInt(4); n >= 0; n--) {
                    in.add(get("/p/" + r.nextInt(5), r.nextInt(3) == 0 ? 500 : 200, r.nextInt(1000)));
                }
                twins += l.add(in).twins();
            }
            List<String> on = l.included().stream().map(PushList.Item::pathQuery).toList();
            assertEquals(on.size(), Set.copyOf(on).size(), "seed " + seed);
            assertEquals(l.size() - on.size(), twins, "seed " + seed);
            for (PushList.Item i : l.items()) {
                if (i.ok()) {
                    assertTrue(l.included().stream().anyMatch(x -> x.ok() && x.pathQuery().equals(i.pathQuery())), "a good answer is there, so a good one is ticked, seed " + seed);
                }
            }
            int n = l.twins().size(), size = l.size();
            assertEquals(n, l.dedupe());
            assertEquals(size - n, l.size());
            assertEquals(on, l.included().stream().map(PushList.Item::pathQuery).toList(), "seed " + seed);
        }
    }

    // ------------------------------------------------------------------ the page
    @Test
    void firstTheWayThenOneButton(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            PushListPage p = ui.pushListPage;
            assertEquals(1, p.way.selectedIndex(), "not connected: the way that works is through a file");
            add(ui, get("/a", 200, 1), get("/b", 200, 2), get("/c", 500, 3));
            assertEquals("Tạo file 3 request", p.push.getText());
            assertTrue(p.says.getText().contains("Import Json"));
            connect(ui, new Server(), "100");
            assertEquals(0, p.way.selectedIndex(), "connected now, and nobody chose a way yet");
            assertEquals("Đẩy 3 request...", p.push.getText());
            assertEquals("Round 100, đăng nhập tester", p.says.getText());
            ui.autoPush.setSecret("", true);
            assertEquals(1, p.way.selectedIndex());
            p.way.setSelectedIndex(0, true);
            assertEquals("Nối với server...", p.push.getText());
            assertTrue(p.push.isEnabled());
            assertTrue(p.says.getText().startsWith("Chưa nối với server, còn thiếu mật khẩu"), p.says.getText());
            p.way.setSelectedIndex(1, true);
            connect(ui, new Server(), "100");
            assertEquals(1, p.way.selectedIndex(), "what was chosen stays chosen");
            assertFalse(PushLook.direct(ui));
            p.table.flipAll();
            until("the ticks", () -> p.count() == 0);
            assertFalse(p.push.isEnabled());
            assertEquals("Tạo file cho Logger++", p.push.getText());
            assertEquals("3 request, chọn 0", p.count.getText());
        });
    }

    @Test
    void everyLineSaysWhatTheRoundHas(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Server server = new Server();
            connect(ui, server, "100");
            add(ui, get("/a", 200, 1), get("/a", 200, 2), get("/b", 200, 3));
            assertEquals("Trùng dòng 1", state(ui, 1));
            assertEquals(List.of(0, 2), ticked(ui));
            assertEquals("3 request, chọn 2, 1 dòng trùng", ui.pushListPage.count.getText());
            ui.autoPush.pushNow(PushListPage.toRows(List.of(ui.pushList.items().get(2))), false, (r, round) -> { });
            until("written", () -> server.posts.size() == 1);
            until("known", () -> state(ui, 2).equals("Bản này đã đẩy"));
            add(ui, get("/b", 200, 4));
            until("known", () -> state(ui, 3).equals("Trùng dòng 3"));
            ui.pushList.remove(List.of(ui.pushList.items().get(2).id()));
            until("known", () -> state(ui, 2).equals("Đã đẩy một bản khác"));
            connect(ui, server, "101");
            until("another round has none", () -> state(ui, 2).equals("Chưa đọc round"));
        });
    }

    @Test
    void undoBringsBackWhatWasTakenOut(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            add(ui, get("/a", 200, 1), get("/a", 200, 2), get("/b", 200, 3), item(API, "GET", "/c", "", 200, 4));
            PushListPage p = ui.pushListPage;
            assertEquals("shop.example.test/a", p.table.rows().get(0).cells().get(3).text(), "two hosts: each line says which");
            p.table.table.setRowSelectionInterval(3, 3);
            p.take.doClick(0);
            assertEquals(3, ui.pushList.size());
            until("the rows", () -> p.table.rows().size() == 3);
            assertEquals("/a", p.table.rows().get(0).cells().get(3).text(), "one host: it is not said in each line");
            ui.toastPane.triggerAction();
            assertEquals(4, ui.pushList.size());
            p.clearAll();
            assertEquals(0, ui.pushList.size());
            until("empty", () -> p.table.rows().isEmpty() && !p.foot.isVisible());
            ui.toastPane.triggerAction();
            assertEquals(4, ui.pushList.size());
            assertEquals(List.of(0, 2, 3), ticked(ui));
        });
    }

    // ------------------------------------------------------------------ the question
    @Test
    void theQuestionTicksWhatIsNotThereYet(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Server server = new Server();
            connect(ui, server, "100");
            List<LoggerExportDialog.Row> rows = PushListPage.toRows(List.of(get("/a", 200, 1), get("/b", 200, 2), get("/c", 500, 3)));
            ui.autoPush.pushNow(rows.subList(0, 1), false, (r, round) -> { });
            until("written", () -> server.posts.size() == 1);
            PushForm f = form(ui, rows, PushForm.Want.of(true, r -> r.ok()));
            assertEquals(Set.of(1), f.table.ticked(), "one is there already, one is an error");
            assertEquals("Đẩy 1 request", f.go.getText());
            assertTrue(f.go.isVisible() && !f.file.isVisible() && !f.connect.isVisible());
            assertEquals("Server chỉ thêm, JCrawl không xóa lại được", f.count.getText());
            f.table.flipAll();
            assertEquals("Đẩy 3 request", f.go.getText());
            assertEquals("1 bản đã có trong round, đẩy nữa là có 2 bản", f.count.getText());
            f.table.flipAll();
            assertFalse(f.go.isEnabled());
            f.table.flip(1);
            f.go.doClick(0);
            until("written", () -> server.posts.size() == 2);
            until("said", () -> !f.stop.isVisible());
            assertEquals("Đã đẩy", f.table.rows().get(1).cells().get(5).text());
            assertFalse(f.table.rows().get(1).can(), "it is there: not a second time by mistake");
            assertEquals(Set.of(), f.table.ticked());
        });
    }

    @Test
    void whatDidNotArriveSaysWhyAndIsNotTriedAgainByItself(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Server server = new Server();
            connect(ui, server, "100");
            server.says = n -> n == 2 ? 400 : 201;
            List<LoggerExportDialog.Row> rows = PushListPage.toRows(List.of(get("/a", 200, 1), get("/b", 200, 2), get("/c", 200, 3)));
            List<String> there = new ArrayList<>();
            PushForm f = form(ui, rows, new PushForm.Want(true, r -> true, r -> false, (r, round) -> there.add(r.pathQuery() + " " + round)));
            f.go.doClick(0);
            until("done", () -> !f.stop.isVisible());
            assertEquals(List.of("/a 100", "/c 100"), there);
            assertEquals(Set.of(1), f.table.ticked(), "what is missing stays ticked");
            assertTrue(f.table.rows().get(1).cells().get(5).text().contains("400"), f.table.rows().get(1).cells().get(5).text());
            assertEquals(3, server.tries.get(), "one try each");
            f.go.doClick(0);
            until("done", () -> server.posts.size() == 3 && !f.stop.isVisible());
            assertEquals(Set.of(), f.table.ticked());
        });
    }

    @Test
    void stopLeavesTheRestTicked(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Server server = new Server();
            connect(ui, server, "100");
            java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
            server.before = () -> {
                try {
                    go.await(10, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                }
            };
            List<LoggerExportDialog.Row> rows = PushListPage.toRows(IntStream.range(0, 40).mapToObj(i -> get("/n/" + (char) ('a' + i % 26) + i, 200, i)).toList());
            PushForm f = form(ui, rows, PushForm.Want.of(true, r -> true));
            f.go.doClick(0);
            until("running", () -> f.count.getText().startsWith("Đang đẩy 1 trên 40"));
            assertTrue(f.stop.isVisible() && !f.go.isVisible());
            assertFalse(f.table.rows().get(5).can(), "no other choice while it is written");
            f.stop.doClick(0);
            go.countDown();
            until("stopped", () -> !f.stop.isVisible());
            assertEquals(40, server.posts.size() + f.table.ticked().size());
            assertTrue(server.posts.size() < 40);
        });
    }

    @Test
    void withoutAConnectionTheFileIsAlwaysThere(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<LoggerExportDialog.Row> rows = PushListPage.toRows(List.of(get("/a", 200, 1), get("/b", 200, 2)));
            PushForm f = form(ui, rows, PushForm.Want.of(null, r -> true));
            assertTrue(f.file.isVisible() && !f.go.isVisible() && !f.connect.isVisible());
            assertEquals("Tạo file 2 request", f.file.getText());
            f.way.setSelectedIndex(0, true);
            assertTrue(f.connect.isVisible() && !f.go.isVisible() && !f.file.isVisible(), "nothing can be written, so there is no button that writes");
            Path to = dir.resolve("ra/cho-logger.json");
            assertNull(LoggerExportDialog.write(rows, to));
            String json = Files.readString(to);
            assertTrue(json.startsWith("["), json.substring(0, 20));
            Files.writeString(dir.resolve("la-file"), "x");
            assertTrue(LoggerExportDialog.write(rows, dir.resolve("la-file/khong-duoc.json")) != null, "it says why");
        });
    }

    /** The button of a written copy must never be the one a stray Enter presses. */
    @Test
    void theButtonThatWritesIsKnownAsOne(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            connect(ui, new Server(), "100");
            PushForm f = form(ui, PushListPage.toRows(List.of(get("/a", 200, 1))), PushForm.Want.of(null, r -> true));
            assertTrue(WindowHabits.sends(f.go.getText()));
            assertFalse(WindowHabits.sends(f.file.getText()));
            assertFalse(WindowHabits.sends(f.connect.getText()));
        });
    }

    // ------------------------------------------------------------------ Tự đẩy đang hỏi
    @Test
    void anApiIsInOneOfTheTwoListsOnly(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ui.autoPush.setAlways(true, List.of("GET a", "GET b"));
            ui.autoPush.setAlways(false, List.of("GET c"));
            assertEquals(Set.of("GET a", "GET b"), ui.autoPush.always(true));
            assertEquals(Set.of("GET c"), ui.autoPush.always(false));
            assertFalse(ui.pushPage.queueShown(), "off and nothing waits: not on the page");
            ui.selectTab(ui.autoPushQueue.panel);
            assertTrue(ui.pushPage.queueShown());
            assertEquals("Đang tắt. Bật ở Khác > Thiết lập tự đẩy", V1621PushPageTest.says(ui));
        });
    }

    private static String says(MainPanel ui) {
        return ((javax.swing.JLabel) java.util.Arrays.stream(all(ui.autoPushQueue.bar)).filter(c -> c instanceof javax.swing.JLabel l && l.getText().startsWith("Đang tắt")).findFirst().orElseThrow()).getText();
    }

    private static java.awt.Component[] all(java.awt.Container c) {
        List<java.awt.Component> l = new ArrayList<>();
        for (java.awt.Component x : c.getComponents()) {
            l.add(x);
            if (x instanceof java.awt.Container k) {
                l.addAll(List.of(all(k)));
            }
        }
        return l.toArray(new java.awt.Component[0]);
    }

    @Test
    void theOldNamesStillLeadHere(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<Commands.Command> all = Commands.all(ui);
            for (String old : List.of("Xuất cho Logger++", "Danh sách đẩy", "Bỏ trùng", "Xóa dòng đang bôi", "Chờ đẩy lên server", "Tự đẩy đang hỏi")) {
                assertTrue(all.stream().filter(c -> Commands.score(c, old) > 0).anyMatch(c -> c.title().contains("Đẩy lên server") || c.title().contains("Tự đẩy") || c.title().contains("Danh sách đẩy")), old);
            }
        });
    }

    // ------------------------------------------------------------------ size
    @Test
    @Speed
    void aFullListIsNeitherSlowNorAsksTwice(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            connect(ui, new Server(), "100");
            String body = "x".repeat(40_000);
            List<PushList.Item> l = new ArrayList<>();
            for (int i = 0; i < PushList.MAX; i++) {
                l.add(item(i % 2 == 0 ? SHOP : API, "POST", "/n/" + V1615MenuTest.class.getSimpleName() + i, body + i, 200, i));
            }
            ui.pushList.add(l);
            until("the rows", () -> ui.pushListPage.table.rows().size() == PushList.MAX);
            long best = Long.MAX_VALUE;
            for (int k = 0; k < 10; k++) {
                long t = System.nanoTime();
                ui.pushListPage.serverChanged();
                best = Math.min(best, System.nanoTime() - t);
            }
            assertTrue(best < 60_000_000L, "filling 500 rows took " + best / 1_000_000 + " ms");
            assertTrue(ui.pushListPage.count.getText().endsWith("tối đa 500"), ui.pushListPage.count.getText());
        });
    }
}
