package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.core.Json;
import themythofcrawl.core.PushList;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.15 (F): the ticks of Danh sách đẩy decide what is pushed and exported; nothing goes up twice by accident. */
class V1615PushListIncludedTest {
    private static final Service S = new Service("api.example.test", 443, true);

    private static PushList.Item item(String method, String path, String body, int status, long at) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: api.example.test\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)
                .getBytes(StandardCharsets.ISO_8859_1);
        byte[] resp = ("HTTP/1.1 " + status + " X\r\nContent-Length: 2\r\n\r\n{}").getBytes(StandardCharsets.ISO_8859_1);
        return new PushList.Item(0, S, req, resp, at, "PROXY", "Burp proxy", "", 1L);
    }

    private static List<PushList.Item> gets(int n) {
        List<PushList.Item> out = new ArrayList<>();
        for (int k = 1; k <= n; k++) {
            out.add(item("GET", "/api/n/" + k, "", 200, 1_700_000_000_000L + k));
        }
        return out;
    }

    private static List<String> paths(List<PushList.Item> l) {
        return l.stream().map(PushList.Item::pathQuery).toList();
    }

    private static long id(PushList l, String path) {
        return l.items().stream().filter(i -> i.pathQuery().equals(path)).findFirst().orElseThrow().id();
    }

    // ------------------------------------------------------------------ the list
    @Test
    void filesOfOlderVersionsHaveEverythingTicked() {
        String old = "{\"version\":1,\"items\":[{\"host\":\"api.example.test\",\"port\":443,\"secure\":true,\"request\":\""
                + Base64.getEncoder().encodeToString("GET /cu HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.UTF_8))
                + "\",\"response\":\"\",\"time\":5,\"tool\":\"PROXY\",\"source\":\"s\",\"note\":\"n\",\"added\":7}]}";
        PushList l = new PushList();
        l.loadJson(old);
        assertEquals(List.of("/cu"), paths(l.included()));
        assertEquals(0, l.items().get(0).pushedMs());
        assertFalse(l.items().get(0).pushedInto(""), "never pushed, whatever the round");
        assertFalse(l.items().get(0).pushedInto(null));
    }

    @Test
    void ticksAndWhenItWasPushedSurviveTheFile() {
        PushList l = new PushList();
        l.add(gets(4));
        assertEquals(4, l.included().size(), "new ones come ticked");
        assertEquals(1, l.include(List.of(id(l, "/api/n/2")), false));
        assertTrue(l.pushed(id(l, "/api/n/3"), "4903", 1234L));
        l.setNote(id(l, "/api/n/2"), "để sau");
        PushList back = new PushList();
        back.loadJson(l.toJson());
        assertEquals(List.of("/api/n/1", "/api/n/4"), paths(back.included()));
        PushList.Item three = back.items().get(2);
        assertEquals(1234L, three.pushedMs());
        assertTrue(three.pushedInto("4903"));
        assertFalse(three.pushedInto("5000"), "another round does not have it");
        assertEquals("để sau", back.items().get(1).note(), "a note keeps the tick as it is");
        assertFalse(back.items().get(1).included());
        assertEquals(l.toJson(), back.toJson());
    }

    @Test
    void listenersOnlyHearOfRealChanges() {
        PushList l = new PushList();
        l.add(gets(3));
        AtomicInteger fired = new AtomicInteger();
        l.addListener(fired::incrementAndGet);
        assertEquals(0, l.includeAll(true));
        assertEquals(0, l.include(List.of(99L), false));
        assertEquals(0, l.include(List.of(), false));
        assertFalse(l.pushed(99L, "r", 1));
        assertEquals(0, fired.get());
        assertEquals(3, l.includeAll(false));
        assertEquals(1, fired.get(), "one change, told once");
        assertTrue(l.included().isEmpty());
        assertEquals(3, l.size(), "unticking removes nothing");
    }

    @Test
    void takingOutDoublesNeverLosesOneThatWasTicked() {
        PushList l = new PushList();
        l.add(List.of(item("POST", "/a", "{\"x\":1}", 200, 1), item("POST", "/a", "{\"x\":1}", 500, 2), item("POST", "/a", "{\"x\":2}", 200, 3),
                item("POST", "/b", "", 200, 4), item("POST", "/b", "", 200, 5)));
        List<PushList.Item> i = l.items();
        l.include(List.of(i.get(0).id(), i.get(3).id(), i.get(4).id()), false);
        assertEquals(2, l.dedupe());
        assertEquals(List.of(2L, 3L, 4L), l.items().stream().map(PushList.Item::timeMs).toList(),
                "of /a x=1 the ticked one stays though it is the second; of /b none is ticked, so the first");
        assertEquals(List.of(2L, 3L), l.included().stream().map(PushList.Item::timeMs).toList());
    }

    @Test
    void undoPutsBackWhatWentAndKeepsWhatCameSince() {
        PushList l = new PushList();
        l.add(gets(4));
        List<PushList.Item> before = l.items();
        l.remove(List.of(id(l, "/api/n/2"), id(l, "/api/n/3")));
        l.add(List.of(item("GET", "/moi", "", 200, 9)));
        l.include(List.of(id(l, "/api/n/4")), false);
        l.restore(before);
        assertEquals(List.of("/api/n/1", "/api/n/2", "/api/n/3", "/api/n/4", "/moi"), paths(l.items()));
        assertFalse(l.items().get(3).included(), "a tick changed since stays changed");
        assertEquals(5, l.items().stream().map(PushList.Item::id).distinct().count());
        l.clear();
        l.add(gets(PushList.MAX));
        l.restore(before);
        assertEquals(PushList.MAX, l.size(), "never more than the limit");
        assertEquals("/api/n/1", l.items().get(0).pathQuery());
    }

    /** Any mix of actions: the numbers always add up, the order of what stays never changes by itself, the file gives the same list back. */
    @Test
    void anyMixOfActionsKeepsTheListWhole() {
        for (int seed = 0; seed < 150; seed++) {
            Random r = new Random(seed);
            PushList l = new PushList();
            for (int step = 0; step < 60; step++) {
                List<PushList.Item> was = l.items();
                List<Long> some = was.stream().map(PushList.Item::id).filter(x -> r.nextInt(3) == 0).toList();
                switch (r.nextInt(9)) {
                    case 0, 1 -> l.add(List.of(item(r.nextBoolean() ? "GET" : "POST", "/p/" + r.nextInt(6), "b" + r.nextInt(2), 200 + r.nextInt(3), r.nextInt(50))));
                    case 2 -> l.include(some, r.nextBoolean());
                    case 3 -> l.remove(some.stream().limit(2).toList());
                    case 4 -> l.move(some, r.nextBoolean() ? 1 : -1);
                    case 5 -> l.dedupe();
                    case 6 -> some.forEach(x -> l.pushed(x, "r" + r.nextInt(2), 1 + r.nextInt(9)));
                    case 7 -> l.restore(was);
                    default -> some.stream().limit(1).forEach(x -> l.setNote(x, "ghi " + r.nextInt(3)));
                }
                List<PushList.Item> now = l.items();
                assertEquals(now.size(), now.stream().map(PushList.Item::id).distinct().count(), "seed " + seed);
                assertEquals(now.stream().filter(PushList.Item::included).map(PushList.Item::id).toList(), l.included().stream().map(PushList.Item::id).toList());
            }
            PushList back = new PushList();
            back.loadJson(l.toJson());
            assertEquals(l.toJson(), back.toJson(), "seed " + seed);
        }
    }

    // ------------------------------------------------------------------ the question
    @Test
    void theQuestionSaysHowManyAreThereAlready() {
        List<LoggerExportDialog.Row> rows = PushListPage.toRows(gets(17));
        String q = AutoPushDialog.question(rows, "4903", 0);
        assertTrue(q.contains("round 4903") && q.contains("Không gửi lại tới site") && !q.contains("đẩy lại") && q.contains("và 2 request nữa"), q);
        assertTrue(AutoPushDialog.question(rows, "4903", 3).contains("3 request đã đẩy vào round này rồi"));
        assertEquals(List.of("Đẩy 17 request", "Hủy"), AutoPushDialog.answers(17, 17));
        assertEquals(List.of("Đẩy 14 request chưa đẩy", "Đẩy lại cả 17", "Hủy"), AutoPushDialog.answers(17, 14));
        assertEquals(List.of("Đẩy lại 17 request", "Hủy"), AutoPushDialog.answers(17, 0));
    }

    // ------------------------------------------------------------------ the page
    /** What the made-up server does with a write: a status, or 0 = no network. */
    private static final class Server {
        volatile java.util.function.IntUnaryOperator says = n -> 201;
        final List<String> posts = Collections.synchronizedList(new ArrayList<>());
        final List<String> urls = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger tries = new AtomicInteger();

        ElasticPush make() {
            return new ElasticPush((m, url, h, b) -> {
                if (!"POST".equals(m)) {
                    return new TrackingClient.Page(404, "", "");
                }
                int code = says.applyAsInt(tries.incrementAndGet());
                if (code < 300) {
                    posts.add(b);
                    urls.add(url);
                }
                return new TrackingClient.Page(code, "{}", code < 300 ? "" : "lỗi thử " + code);
            });
        }

        List<String> paths() {
            return posts.stream().map(b -> {
                byte[] raw = Base64.getDecoder().decode((String) ((Map<?, ?>) Json.parse(b)).get("Request.AsBase64"));
                return Text.requestLine(raw)[1];
            }).toList();
        }
    }

    private static void connect(MainPanel ui, Server server, String round) {
        ui.tracking.setConfig(new TrackingConfig("https://tracking.example.test", "", "", "", round, "me", 0, 0, ""));
        ui.autoPush.elasticFactory = c -> server.make();
        ui.autoPush.setElastic(new ElasticPush.Config("https", "elastic.example.test", 443, "BASIC", "tester", "", ""));
        ui.autoPush.secret.set("synthetic-pw", true);
    }

    /** Runs {@code r} on the EDT, then lets the push thread and what it said to the EDT finish. */
    private static void settle(MainPanel ui, Runnable r) throws Exception {
        r.run();
        done(ui);
    }

    private static void done(MainPanel ui) {
        java.awt.SecondaryLoop loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        Thread t = new Thread(() -> {
            try {
                ui.autoPush.awaitIdle(8000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            SwingUtilities.invokeLater(() -> SwingUtilities.invokeLater(loop::exit));
        }, "test-wait");
        t.start();
        loop.enter();
    }

    /** As the page does after the question was answered with the first button. */
    private static void push(MainPanel ui, boolean again) {
        List<PushList.Item> chosen = ui.pushList.included();
        List<LoggerExportDialog.Row> rows = PushListPage.toRows(chosen);
        ui.autoPush.pushNow(rows, again, (r, round) -> ui.pushList.pushed(chosen.get(rows.indexOf(r)).id(), round, System.currentTimeMillis()));
    }

    @Test
    void onlyTickedOnesGoUpAndAreUntickedAfter(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Server server = new Server();
            connect(ui, server, "4903");
            settle(ui, () -> ui.pushList.add(gets(5)));
            PushListPage page = ui.pushListPage;
            assertEquals("Danh sách đẩy (5)", page.title());
            page.table.setRowSelectionInterval(4, 4);
            settle(ui, () -> ui.pushList.include(List.of(id(ui.pushList, "/api/n/2"), id(ui.pushList, "/api/n/4")), false));
            assertEquals("Danh sách đẩy (5, chọn 3)", page.title());
            assertEquals("Đẩy 3 mục lên server", page.push.getText());
            assertEquals("Xuất 3 mục cho Logger++", page.export.getText());
            assertEquals(3, ui.pushPage.count());
            settle(ui, () -> push(ui, false));
            assertEquals(List.of("/api/n/1", "/api/n/3", "/api/n/5"), server.paths(), "the row that is picked does not decide");
            assertEquals(0, page.count());
            assertEquals("Đẩy lên server", page.push.getText());
            assertFalse(page.push.isEnabled());
            assertFalse(page.export.isEnabled());
            int col = page.table.getColumnModel().getColumnIndex("Trên server");
            assertTrue(page.table.getValueAt(0, col).toString().startsWith("Đã đẩy "), page.table.getValueAt(0, col).toString());
            assertFalse(page.table.getValueAt(0, col).toString().contains("round"), "it is the round that is open");
            assertEquals("", page.table.getValueAt(1, col));
            assertEquals(4, page.table.getSelectedRow(), "what was picked stays picked");

            // ticked again: the same copy goes up only when the user wants a second one
            settle(ui, () -> ui.pushList.includeAll(true));
            settle(ui, () -> push(ui, false));
            assertEquals(5, server.posts.size(), "only the two that were not there yet");
            settle(ui, () -> ui.pushList.includeAll(true));
            settle(ui, () -> push(ui, true));
            assertEquals(10, server.posts.size());

            // another round has none of them
            connect(ui, server, "5000");
            page.table.repaint();
            assertTrue(page.table.getValueAt(0, col).toString().endsWith(", round 4903"), page.table.getValueAt(0, col).toString());
            settle(ui, () -> ui.pushList.includeAll(true));
            settle(ui, () -> push(ui, false));
            assertEquals(15, server.posts.size(), "a new round starts empty");
            assertTrue(server.urls.get(14).contains("5000"), server.urls.get(14));
        });
    }

    @Test
    void whatDidNotGoUpStaysTicked(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Server server = new Server();
            connect(ui, server, "4903");
            settle(ui, () -> ui.pushList.add(gets(6)));
            server.says = n -> n == 2 ? 400 : 201;                 // one broken, the rest fine
            settle(ui, () -> push(ui, false));
            assertEquals(List.of("/api/n/2"), paths(ui.pushList.included()));
            server.says = n -> 401;                                // the password is wrong: one try is enough
            settle(ui, () -> ui.pushList.includeAll(true));
            settle(ui, () -> connect(ui, server, "5000"));
            int before = server.tries.get();
            settle(ui, () -> push(ui, false));
            assertEquals(1, server.tries.get() - before, "not 6 times the same refusal");
            assertEquals(6, ui.pushList.included().size());
        });
    }

    @Test
    void spaceTicksWhatIsPickedAndTheBoxTicksOne(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            settle(ui, () -> ui.pushList.add(gets(5)));
            PushListPage page = ui.pushListPage;
            page.table.setRowSelectionInterval(1, 3);
            settle(ui, page::toggle);
            assertEquals(List.of("/api/n/1", "/api/n/5"), paths(ui.pushList.included()));
            assertArrayEquals(new int[] {1, 2, 3}, page.table.getSelectedRows(), "still picked, so space works again");
            settle(ui, () -> page.table.setValueAt(Boolean.TRUE, 2, 0));
            assertTrue(ui.pushList.items().get(2).included());
            settle(ui, page::toggle);
            assertEquals(5, ui.pushList.included().size(), "some were ticked, some not: all of them are now");
            settle(ui, page::toggle);
            assertEquals(2, ui.pushList.included().size());
            assertTrue(page.all.isEnabled() && page.none.isEnabled());
            settle(ui, () -> page.all.doClick());
            assertFalse(page.all.isEnabled());
            settle(ui, () -> page.none.doClick());
            assertEquals(0, page.count());
            assertFalse(page.none.isEnabled());
            assertTrue(page.table.getActionMap().get("SPACE") != null, "the key is there");
            page.table.clearSelection();
            page.toggle();                                         // nothing picked: only a hint
            assertEquals(0, page.count());
        });
    }

    @Test
    void aNoteBeingTypedGoesToItsOwnRow(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            settle(ui, () -> ui.pushList.add(gets(4)));
            PushListPage page = ui.pushListPage;
            int note = page.table.getColumnModel().getColumnIndex("Ghi chú");
            assertTrue(page.table.editCellAt(2, note));
            ((javax.swing.JTextField) page.table.getEditorComponent()).setText("của số 3");
            settle(ui, () -> ui.pushList.remove(List.of(id(ui.pushList, "/api/n/1"))));   // the rows move up while typing
            done(ui);
            assertFalse(page.table.isEditing());
            assertEquals(List.of("", "của số 3", ""), ui.pushList.items().stream().map(PushList.Item::note).toList());
            assertTrue(page.table.editCellAt(0, note));
            settle(ui, () -> ui.pushList.include(List.of(id(ui.pushList, "/api/n/4")), false));
            assertTrue(page.table.isEditing(), "a tick elsewhere does not stop the typing");
        });
    }

    /** A panel on a workspace on disk, and a second workspace beside it. */
    private static void onDisk(Path dir, Disk body) throws Exception {
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        FileStorage one = ws.start("p", "Project");
        e.open(one);
        FileStorage two = ws.createIn(one.dir().getParent(), "Project", "Máy hai");
        Throwable[] t = {null};
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
            try {
                body.run(ui, e, one.dir(), two.dir());
            } catch (Throwable x) {
                t[0] = x;
            } finally {
                ui.dispose();
            }
        });
        e.close();
        if (t[0] != null) {
            throw new AssertionError(t[0].getMessage(), t[0]);
        }
    }

    private interface Disk {
        void run(MainPanel ui, Engine e, Path one, Path two) throws Exception;
    }

    private static List<String> stored(Path ws, boolean onlyTicked) throws Exception {
        Path f = ws.resolve(PushListPage.FILE);
        if (!Files.exists(f)) {
            return null;
        }
        PushList l = new PushList();
        l.loadJson(Files.readString(f));
        return paths(onlyTicked ? l.included() : l.items());
    }

    /** Lets workers read or write a file and tell the EDT, until {@code ok} or about 4 s. */
    private static void until(MainPanel ui, java.util.concurrent.Callable<Boolean> ok) throws Exception {
        for (int i = 0; i < 200 && !ok.call(); i++) {
            java.awt.SecondaryLoop loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            javax.swing.Timer t = new javax.swing.Timer(20, x -> loop.exit());
            t.setRepeats(false);
            t.start();
            loop.enter();
        }
        assertTrue(ok.call(), "waited too long");
    }

    @Test
    void theListIsWrittenToTheWorkspaceWithItsTicks(@TempDir Path dir) throws Exception {
        onDisk(dir, (ui, e, one, two) -> {
            settle(ui, () -> ui.pushList.add(gets(3)));
            settle(ui, () -> ui.pushList.include(List.of(id(ui.pushList, "/api/n/2")), false));
            until(ui, () -> List.of("/api/n/1", "/api/n/3").equals(stored(one, true)));
            assertEquals(3, stored(one, false).size());
            settle(ui, () -> ui.pushList.includeAll(false));
            ui.pushListPage.close();
            assertEquals(List.of(), stored(one, true), "nothing is lost when Burp closes right after");
        });
    }

    /** Before: the list of the old workspace stayed and was written over the one of the workspace that was opened. */
    @Test
    void everyWorkspaceKeepsItsOwnList(@TempDir Path dir) throws Exception {
        onDisk(dir, (ui, e, one, two) -> {
            PushList other = new PushList();
            other.add(List.of(item("GET", "/cua/may/hai", "", 200, 7)));
            Files.writeString(two.resolve(PushListPage.FILE), other.toJson());
            settle(ui, () -> ui.pushList.add(gets(3)));
            ui.openWorkspace(ui.workspaces.open(two));                      // at once: the save of the first is still to come
            assertEquals(0, ui.pushList.size());
            until(ui, () -> List.of("/cua/may/hai").equals(paths(ui.pushList.items())));
            until(ui, () -> stored(one, false) != null);
            assertEquals(3, stored(one, false).size());
            settle(ui, () -> ui.pushList.add(List.of(item("GET", "/them", "", 200, 8))));
            until(ui, () -> List.of("/cua/may/hai", "/them").equals(stored(two, false)));
            assertEquals(3, stored(one, false).size());
            ui.openWorkspace(ui.workspaces.open(one));
            ui.addToPushList(PushListPage.toRows(List.of(item("GET", "/som", "", 200, 9))));   // before the file has been read
            until(ui, () -> ui.pushList.size() == 4);
            assertEquals(List.of("/api/n/1", "/api/n/2", "/api/n/3", "/som"), paths(ui.pushList.items()));
            until(ui, () -> stored(one, false).size() == 4);
            assertEquals(2, stored(two, false).size());
        });
    }

    /** A request added while the new workspace is open already, but the pages have not heard of it yet. */
    @Test
    void addingRightAfterASwitchGoesToTheNewWorkspace(@TempDir Path dir) throws Exception {
        onDisk(dir, (ui, e, one, two) -> {
            settle(ui, () -> ui.pushList.add(gets(2)));
            FileStorage st = ui.workspaces.open(two);
            e.open(st);
            ui.addToPushList(PushListPage.toRows(List.of(item("GET", "/moi", "", 200, 9))));
            ui.workspaceOpened(st);
            until(ui, () -> List.of("/moi").equals(stored(two, false)));
            assertEquals(List.of("/moi"), paths(ui.pushList.items()));
            assertEquals(2, stored(one, false).size());
        });
    }

    /** Back and forth without a pause, each time with something new: nothing is lost and nothing is mixed. */
    @Test
    void switchingFastLosesNothing(@TempDir Path dir) throws Exception {
        onDisk(dir, (ui, e, one, two) -> {
            List<String> in1 = new ArrayList<>();
            List<String> in2 = new ArrayList<>();
            for (int k = 0; k < 12; k++) {
                boolean first = k % 2 == 0;
                if (k > 0) {
                    ui.openWorkspace(ui.workspaces.open(first ? one : two));
                }
                (first ? in1 : in2).add("/lan/" + k);
                ui.addToPushList(PushListPage.toRows(List.of(item("GET", "/lan/" + k, "", 200, k + 1))));
                if (k % 5 == 4) {
                    until(ui, () -> true);
                }
            }
            until(ui, () -> in2.equals(paths(ui.pushList.items())));
            ui.pushListPage.close();
            assertEquals(in1, stored(one, false));
            assertEquals(in2, stored(two, false));
        });
    }

    @Test
    void aBrokenFileIsKeptAside(@TempDir Path dir) throws Exception {
        onDisk(dir, (ui, e, one, two) -> {
            Files.writeString(two.resolve(PushListPage.FILE), "{\"items\": [ hong");
            ui.openWorkspace(ui.workspaces.open(two));
            settle(ui, () -> ui.pushList.add(gets(1)));
            until(ui, () -> {
                try {
                    return stored(two, false).size() == 1;
                } catch (RuntimeException notYet) {
                    return false;
                }
            });
            try (var files = Files.list(two)) {
                List<Path> aside = files.filter(f -> f.getFileName().toString().startsWith("push-list.hong-")).toList();
                assertEquals(1, aside.size());
                assertEquals("{\"items\": [ hong", Files.readString(aside.get(0)));
            }
        });
    }

    /** Only in memory: nothing is written, above all no folder named after "(không lưu ra đĩa)". */
    @Test
    void aWorkspaceInMemoryWritesNoFile(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            assertFalse(e.savedOnDisk());
            settle(ui, () -> ui.pushList.add(gets(2)));
            ui.pushListPage.close();
            assertFalse(Files.exists(Path.of(e.workspaceLocation())));
            assertTrue(ui.outDir().isAbsolute());
        });
    }
}
