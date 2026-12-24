package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.store.Workspaces;

/** V_16.13 (G1, G5, G6): "Đẩy" writes the stored exchange to the server and never talks to the tested site. */
class V1613PushStoredTest {
    static byte[] resp(int status, String body) {
        return ("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)
                .getBytes(StandardCharsets.ISO_8859_1);
    }

    static ServerItem onServer(String method, String path) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "x" + path.hashCode());
        m.put("es_requests_len", 1);
        m.put("time", "2026-11-25 14:46:00");
        m.put("name", "");
        m.put("url", "https://api.example.test" + path);
        m.put("method", method);
        m.put("status_code", "200");
        m.put("round", "4903");
        m.put("user", "someone");
        m.put("status", "Todo");
        return ServerItem.from(m);
    }

    @AfterEach
    void reset() {
        SiteSend.askAgain();
        SiteSend.asker = (p, t) -> SiteSend.Answer.CANCEL;
    }

    @Test
    void pushTakesTheCurrent2xxElseTheKept200ElseIsNotTicked() throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        Engine e = V1613KeepOkTest.engine(site, null);
        try {
            ApiGroup ok = V1613KeepOkTest.capture(e, "GET", "/api/a/1", resp(200, "{\"a\":1}"));
            ApiGroup resent = V1613KeepOkTest.capture(e, "DELETE", "/api/b/2", resp(200, "{\"b\":2}"));
            ApiGroup never = V1613KeepOkTest.capture(e, "POST", "/api/c", resp(403, "{\"c\":3}"));
            site.answer = r -> resp(400, "{\"loi\":1}");
            e.forceRawReplay(resent, List.of(resent.origResult()));
            V1613KeepOkTest.waitSends(e);
            int sent = site.sent.size();
            List<LoggerExportDialog.Row> rows = LoggerExportDialog.fromGroups(List.of(ok, resent, never));
            assertEquals(sent, site.sent.size(), "reading what to push sends nothing");
            assertEquals(List.of(200, 200, 403), rows.stream().map(LoggerExportDialog.Row::status).toList());
            assertEquals(List.of(true, true, false), rows.stream().map(LoggerExportDialog.Row::ok).toList(), "ticked at the start");
            assertArrayEquals(resp(200, "{\"b\":2}"), rows.get(1).response());
            assertTrue(new String(rows.get(1).request(), StandardCharsets.ISO_8859_1).startsWith("DELETE /api/b/2 "));
            assertTrue(rows.get(0).source().contains("đang dùng"), rows.get(0).source());
        } finally {
            e.close();
        }
    }

    @Test
    void anOldWorkspaceShowingThe400StillPushesTheKept200() {
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        try {
            ApiGroup g = V1613KeepOkTest.capture(e, "DELETE", "/api/b/2", resp(200, "{\"b\":2}"));
            // what V_16.12 left behind: the 400 of the resend shown as the API's own answer, the 200 only as a snapshot
            g.setExchange(null);
            g.setOriginal(g.origRequest(), new themythofcrawl.model.Blob.Mem(resp(400, "{\"loi\":1}")));
            g.setOrigMeta(400, 9);
            assertEquals(400, g.origStatus());
            List<LoggerExportDialog.Row> rows = LoggerExportDialog.fromGroups(List.of(g));
            assertEquals(1, rows.size());
            assertEquals(200, rows.get(0).status());
            assertTrue(rows.get(0).source().contains("còn giữ"), rows.get(0).source());
        } finally {
            e.close();
        }
    }

    @Test
    void serverKeysCompareMethodHostPortAndPathOnly() {
        java.util.Set<String> keys = LoggerExportDialog.serverKeys(List.of(onServer("GET", "/api/a/1"), onServer("POST", "/api/c")));
        Service s = new Service("API.example.test", 443, true);
        assertTrue(LoggerExportDialog.onServer(keys, row(s, "GET", "/api/a/1?x=1")), "a query does not make another API");
        assertFalse(LoggerExportDialog.onServer(keys, row(s, "DELETE", "/api/a/1")), "another method is another API");
        assertFalse(LoggerExportDialog.onServer(keys, row(new Service("api.example.test", 8443, true), "GET", "/api/a/1")));
        assertFalse(LoggerExportDialog.onServer(keys, row(s, "GET", "/api/a/2")));
        assertFalse(LoggerExportDialog.onServer(keys, row(null, "GET", "/api/a/1")));
        assertTrue(LoggerExportDialog.serverKeys(null).isEmpty());
    }

    private static LoggerExportDialog.Row row(Service s, String method, String path) {
        return new LoggerExportDialog.Row(s, (method + " " + path + " HTTP/1.1\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1),
                resp(200, "{}"), 1, 2, "PROXY", "");
    }

    /** The whole way: server page counts what is missing, the push writes the stored bytes, the site hears nothing. */
    @Test
    void pushingWhatTheServerLacksNeverCallsTheSite(@TempDir Path dir) throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = V1613KeepOkTest.engine(site, null);
        e.open(ws.start("p", "Project"));
        byte[] body = resp(200, "{\"deleted\":1001}");
        ApiGroup lost = V1613KeepOkTest.capture(e, "DELETE", "/api/orders/1001", body);
        ApiGroup there = V1613KeepOkTest.capture(e, "GET", "/api/users", resp(200, "[]"));
        byte[] request = themythofcrawl.model.Blob.bytesOf(lost.origRequest());
        site.answer = r -> resp(400, "{\"loi\":1}");
        e.forceRawReplay(lost, List.of(lost.origResult()));
        V1613KeepOkTest.waitSends(e);
        int sentBefore = site.sent.size();
        List<String> posts = Collections.synchronizedList(new ArrayList<>());
        MainPanel[] ref = new MainPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
            ref[0] = ui;
            ui.tracking.setConfig(new TrackingConfig("https://tracking.example.test", "", "", "", "4903", "me", 0, 0, ""));
            ui.autoPush.elasticFactory = c -> new ElasticPush((m, url, h, b) -> {
                if ("POST".equals(m)) {
                    posts.add(b);
                    return new TrackingClient.Page(201, "{}", "");
                }
                return new TrackingClient.Page(404, "", "");
            });
            ui.autoPush.setElastic(new ElasticPush.Config("https", "elastic.example.test", 443, "BASIC", "tester", "", ""));
            ui.autoPush.secret.set("synthetic-pw", true);
            ui.tracking.loadItems(List.of(onServer("GET", "/api/users")));
        });
        MainPanel ui = ref[0];
        try {
            List<List<ApiGroup>> missing = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> missing.add(ui.tracking.result().groups().values().stream()
                    .filter(g -> g.state() == themythofcrawl.server.Reconcile.State.MISSING).map(g -> e.group(g.gid())).toList()));
            assertEquals(List.of(lost.gid()), missing.get(0).stream().map(ApiGroup::gid).toList(), "only what the round lacks");
            assertFalse(missing.get(0).contains(there));
            List<LoggerExportDialog.Row> rows = LoggerExportDialog.fromGroups(missing.get(0));
            SwingUtilities.invokeAndWait(() -> ui.autoPush.pushNow(rows));
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(1, posts.size());
            Map<?, ?> doc = (Map<?, ?>) Json.parse(posts.get(0));
            assertArrayEquals(request, Base64.getDecoder().decode((String) doc.get("Request.AsBase64")));
            assertArrayEquals(body, Base64.getDecoder().decode((String) doc.get("Response.AsBase64")), "the 200, not the later 400");
            assertEquals(sentBefore, site.sent.size(), "pushing sends nothing to the tested site");
            SwingUtilities.invokeAndWait(() -> ui.autoPush.pushNow(rows));
            assertTrue(ui.autoPush.awaitIdle(5000));
            assertEquals(1, posts.size(), "the same copy is written once");
            assertEquals(200, lost.origStatus());
        } finally {
            SwingUtilities.invokeAndWait(ui::dispose);
            e.close();
        }
    }

    @Test
    void sendingToTheSiteAsksOnlyForMethodsThatChangeData() {
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        try {
            ApiGroup get = V1613KeepOkTest.capture(e, "GET", "/api/a/1", resp(200, "{}"));
            ApiGroup del = V1613KeepOkTest.capture(e, "DELETE", "/api/b/2", resp(200, "{}"));
            ApiGroup patch = V1613KeepOkTest.capture(e, "PATCH", "/api/b/3", resp(200, "{}"));
            List<String> asked = new ArrayList<>();
            SiteSend.Answer[] answer = {SiteSend.Answer.CANCEL};
            SiteSend.asker = (p, t) -> {
                asked.add(t);
                return answer[0];
            };
            SiteSend.askAgain();
            assertTrue(SiteSend.ok(null, List.of(get), 3), "GET is not asked about");
            assertEquals(0, asked.size());
            assertFalse(SiteSend.ok(null, List.of(get, del, patch), 5));
            assertEquals(1, asked.size());
            assertTrue(asked.get(0).contains("5 request") && asked.get(0).contains("DELETE /api/b/2")
                    && asked.get(0).contains("PATCH /api/b/3") && !asked.get(0).contains("GET /api/a/1"), asked.get(0));
            assertFalse(SiteSend.ok(null, List.of(del), 1), "a refusal is never remembered");
            answer[0] = SiteSend.Answer.SEND;
            assertTrue(SiteSend.ok(null, List.of(del), 1));
            assertEquals(3, asked.size());
            answer[0] = SiteSend.Answer.SEND_AND_REMEMBER;
            assertTrue(SiteSend.ok(null, List.of(del), 1));
            assertTrue(SiteSend.ok(null, List.of(del), 1));
            assertEquals(4, asked.size(), "not asked again after Không hỏi lại");
            SiteSend.askAgain();
            assertTrue(SiteSend.ok(null, List.of(del), 1));
            assertEquals(5, asked.size());
        } finally {
            e.close();
        }
    }

    @Test
    void aLongListIsCut() {
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        try {
            List<ApiGroup> gs = new ArrayList<>();
            for (int i = 0; i < SiteSend.SHOWN + 30; i++) {
                gs.add(V1613KeepOkTest.capture(e, "PUT", "/api/kho" + (char) ('a' + i % 26) + i + "/x", resp(200, "{}")));
            }
            String t = SiteSend.text(gs.size(), gs, gs.size());
            assertTrue(t.contains("và 30 API nữa"), t);
            assertTrue(t.split("\n").length < 24, t);
        } finally {
            e.close();
        }
    }
}
