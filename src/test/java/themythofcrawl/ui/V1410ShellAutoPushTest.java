package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Json;
import themythofcrawl.excel.TargetList;
import themythofcrawl.server.AutoPush;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.store.Workspaces;

/**
 * V_14.10: the new shell (rail with 5 areas over the old tabs, Ctrl+1..5, Hộp việc, Ctrl+K commands) and "Tự đẩy lên
 * server" end to end with a fake Elastic: Excel API pushed once, same copy never twice, a duplicate waits for the
 * user, off means nothing. Synthetic data only.
 */
class V1410ShellAutoPushTest {

    private static Engine.Message ex(String method, String path, String body) {
        byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: api.example.test\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1);
        byte[] resp = ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n" + body).getBytes(StandardCharsets.ISO_8859_1);
        return new Engine.Message(UiSmokeTest.SVC, req, resp, "https://api.example.test" + path);
    }

    private static Engine engine(java.nio.file.Path dir, Workspaces[] wsOut) {
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = new Engine(UiSmokeTest.BRIDGE, prefs, null);
        e.open(ws.start("p", "Project"));
        e.setTargets(TargetList.fromRows(List.of(List.of("STT", "PROTOCOL", "PATH"), List.of("1", "GET", "/api/v1/users/{id}")),
                "t.xlsx", "S"));
        e.setDestination("Toppage > users");
        e.process(UiSmokeTest.msg("GET", "/api/v1/users/1"), "Proxy", true, e.activeBranch().id());
        wsOut[0] = ws;
        return e;
    }

    @Test
    void railAreasShortcutsInboxAndCommands(@TempDir java.nio.file.Path dir) throws Exception {
        Workspaces[] ws = new Workspaces[1];
        Engine e = engine(dir, ws);
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws[0], new UiSmokeTest.HeadlessHost(), "p");
            try {
                ui.root().setSize(1280, 820);
                ui.root().doLayout();
                // every old tab lives in exactly one area
                int placed = 0;
                for (Shell.Area a : Shell.Area.values()) {
                    placed += ui.shell.pagesOf(a).size();
                }
                assertEquals(ui.tabs.getTabCount(), placed, "every page has an area");
                assertEquals(Shell.Area.COLLECT, ui.shell.areaOf(ui.api.panel));
                assertEquals(Shell.Area.ACCESS, ui.shell.areaOf(ui.roles.panel));
                assertEquals(Shell.Area.INBOX, ui.shell.areaOf(ui.audit.panel));
                assertEquals(Shell.Area.PROJECT, ui.shell.areaOf(ui.server.panel));
                assertEquals(Shell.Area.SETTINGS, ui.shell.areaOf(ui.settingsTabs));

                assertTrue(ui.dispatchShortcut("ctrl 2"));
                assertEquals(Shell.Area.ACCESS, ui.shell.current());
                assertSame(ui.matrix.panel, ui.tabs.getSelectedComponent());
                ui.selectTab(ui.roles.panel);
                assertTrue(ui.dispatchShortcut("ctrl 4"));
                assertSame(ui.excel.panel, ui.tabs.getSelectedComponent());
                assertTrue(ui.dispatchShortcut("ctrl 2"));
                assertSame(ui.roles.panel, ui.tabs.getSelectedComponent(), "an area reopens on the page used last");
                assertTrue(ui.dispatchShortcut("ctrl 3"));
                assertSame(ui.inbox.panel, ui.tabs.getSelectedComponent());
                // V_16.12: Alt+n follows the rail order (Server is now Alt+8)
                assertTrue(ui.dispatchShortcut("alt 8"));
                assertSame(ui.server.panel, ui.tabs.getSelectedComponent());
                assertEquals(Shell.Area.PROJECT, ui.shell.current());

                // Hộp việc counts what waits (here: the new API waiting for its place)
                ui.inbox.recount(true);
                assertTrue(ui.inbox.total() >= 1);
                assertEquals(ui.inbox.kinds().size(), ui.inbox.counts().length);

                // Ctrl+K finds commands without accents and runs them
                ui.spotlight.open();
                ui.spotlight.searchField().setText("cho day len server");
                assertTrue(ui.spotlight.itemCount() >= 1);
                assertTrue(ui.spotlight.executeSelected());
                // V_16.12: Chờ đẩy lên server lives on Dự án > Đẩy lên server
                assertSame(ui.pushPage.panel, ui.tabs.getSelectedComponent());
                assertEquals(Shell.Area.PROJECT, ui.shell.current());
                assertTrue(Commands.score(Commands.all(ui).stream().filter(c -> c.title().startsWith("Tự đẩy")).findFirst()
                        .orElseThrow(), "tu day") >= 0);
                for (Commands.Command c : Commands.all(ui)) {
                    assertNotNull(c.run(), c.title());
                }
                ui.syncStatusBar();
            } finally {
                ui.dispose();
            }
        });
        e.close();
    }

    @Test
    void autoPushExcelOnceDuplicateAsksOffMeansNothing(@TempDir java.nio.file.Path dir) throws Exception {
        Workspaces[] ws = new Workspaces[1];
        Engine e = engine(dir, ws);
        MainPanel[] ref = new MainPanel[1];
        List<String[]> posts = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws[0], new UiSmokeTest.HeadlessHost(), "p");
            ref[0] = ui;
            ui.tracking.setConfig(new TrackingConfig("https://tracking.example.test", "", "", "", "4903", "me", 0, 0, false, false,
                    false, ""));
            ui.autoPush.elasticFactory = c -> new ElasticPush((m, url, h, body) -> {
                if ("POST".equals(m)) {
                    synchronized (posts) {
                        posts.add(new String[] {url, body});
                    }
                    return new TrackingClient.Page(201, "{}", "");
                }
                return new TrackingClient.Page(404, "", "");
            });
            ui.autoPush.setElastic(new ElasticPush.Config("https", "elastic.example.test", 443, "BASIC", "tester", "", ""));
            ui.autoPush.secret.set("synthetic-pw", true);
            AutoPush.Settings d = AutoPush.Settings.defaults();
            ui.autoPush.setSettings(new AutoPush.Settings(true, d.burpScopeOnly(), d.hosts(), d.excludes(), d.paths(), d.excelOnly(),
                    d.notInExcel(), d.status(), d.methods(), d.skipStatic(), d.duplicate(), d.onlyWhenCapturing()));
            assertTrue(ui.autoPush.ready());
            assertEquals("4903", ui.autoPush.index());
        });
        MainPanel ui = ref[0];
        try {
            Engine.Message first = ex("GET", "/api/v1/users/7", "{\"id\":7}");
            e.tapProxy(first);
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(1, posts.size(), "in Excel, in scope, 2xx: pushed");
            assertEquals("https://elastic.example.test/4903/_doc", posts.get(0)[0]);
            Map<?, ?> doc = (Map<?, ?>) Json.parse(posts.get(0)[1]);
            assertArrayEquals(first.request(), Base64.getDecoder().decode((String) doc.get("Request.AsBase64")),
                    "the request exactly as it happened, nothing added");
            assertEquals("Proxy", doc.get("Entry.Tool"));
            assertFalse(posts.get(0)[1].contains("synthetic-pw"));

            e.tapProxy(first);
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(1, posts.size(), "the same request + response is never pushed twice");

            e.tapProxy(ex("GET", "/api/v1/users/8", "{\"id\":8}"));
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(1, posts.size(), "same Excel row = duplicate: asks");
            assertEquals(1, ui.autoPush.pending().size());
            assertTrue(ui.autoPush.pending().get(0).reason().contains("Excel"), ui.autoPush.pending().get(0).reason());

            e.tapProxy(ex("GET", "/api/v1/not-in-excel", "{}"));
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(1, posts.size(), "not in Excel: skipped by default");
            assertEquals(1, ui.autoPush.pending().size());

            SwingUtilities.invokeAndWait(() -> {
                ui.inbox.recount(true);
                assertTrue(ui.inbox.total() >= 1);
                ui.autoPush.approve(ui.autoPush.pending(), false);
            });
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(2, posts.size(), "Đẩy: written");
            assertEquals(0, ui.autoPush.pending().size());
            assertEquals(2, ui.autoPush.pushed.get());

            SwingUtilities.invokeAndWait(() -> ui.autoPush.setSettings(AutoPush.Settings.defaults()));
            e.tapProxy(ex("GET", "/api/v1/users/9", "{\"id\":9}"));
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(2, posts.size(), "off: nothing is pushed");
            assertTrue(ui.autoPush.statusLine().contains("tắt"));
        } finally {
            SwingUtilities.invokeAndWait(ui::dispose);
            e.close();
        }
    }
}
