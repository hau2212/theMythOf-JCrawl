package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.core.AccessLook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.21 (S18): the pages in the browser say what the pages in Burp say, in the same words and with the same numbers, and do what their buttons say. */
@SuppressWarnings("unchecked")
class V1621WebPagesTest {
    @TempDir
    Path dir;

    private static Map<String, Object> read(MainPanel ui, String what, String... q) throws Exception {
        return (Map<String, Object>) ui.web.read(what, q.length == 0 ? Map.of() : Map.of(q[0], q[1]));
    }

    private static List<Map<String, Object>> rows(Map<String, Object> m, String key) {
        return (List<Map<String, Object>>) m.get(key);
    }

    private static int n(Map<String, Object> m, String... path) {
        for (int i = 0; i < path.length - 1; i++) {
            m = (Map<String, Object>) m.get(path[i]);
        }
        return ((Number) m.get(path[path.length - 1])).intValue();
    }

    // ------------------------------------------------------------------------------------------ in a browser
    /** Every page, light and dark, wide and narrow; then finding, sorting, keys, what waits, taking back, and Burp that goes away. */
    @Test
    @themythofcrawl.NoHiddenErrors.Expected                                // the page is told that Burp has gone in the end
    void everyPageOpensAndItsButtonsDoWhatTheySay() throws Exception {
        Assumptions.assumeTrue(V1619WebBrowserTest.browser(), "no browser to try the page in");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        try (WebSheetRun x = new WebSheetRun(dir, -1, 0)) {
            assertEquals(0, x.script(Path.of("src/test/js/trang_web.js"), "", new PrintStream(said, true, StandardCharsets.UTF_8)), () -> said.toString(StandardCharsets.UTF_8));
        }
    }

    @Test
    void theTwoRolesStandNextToEachOther() throws Exception {
        Assumptions.assumeTrue(V1619WebBrowserTest.browser(), "no browser to try the page in");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        try (WebSheetRun x = new WebSheetRun(dir, -1, 0)) {
            assertEquals(0, x.script(Path.of("src/test/js/so_vai_tro.js"), "", new PrintStream(said, true, StandardCharsets.UTF_8)), () -> said.toString(StandardCharsets.UTF_8));
        }
    }

    @Test
    void manyNamesAreGivenAtOnce() throws Exception {
        Assumptions.assumeTrue(V1619WebBrowserTest.browser(), "no browser to try the page in");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        try (WebSheetRun x = new WebSheetRun(dir, -1, 0)) {
            assertEquals(0, x.script(Path.of("src/test/js/dat_ten.js"), "", new PrintStream(said, true, StandardCharsets.UTF_8)), () -> said.toString(StandardCharsets.UTF_8));
        }
    }

    // ------------------------------------------------------------------------------------------ words and numbers
    @Test
    void theNumbersAreThoseOfThePagesInBurp() throws Exception {
        try (ServerWorld w = V1620ExportSameTest.world(dir)) {
            MainPanel ui = w.t.ui;
            Engine e = w.t.engine;
            w.act(() -> ui.inbox.recount(true));
            List<ApiGroup> gs = e.groups();
            AccessMatrix m = AccessMatrix.look(e, gs);
            Map<String, Object> s = read(ui, "summary");
            assertEquals(gs.size(), n(s, "counts", "apis"));
            assertEquals(m.findings().size(), n(s, "counts", "look") + n(s, "counts", "bad"));
            assertEquals(ListWorld.get(ui.inbox::total), n(s, "counts", "inbox"));
            assertEquals(AccessLook.total(m), s.get("total"));
            assertTrue((Boolean) ((Map<String, Object>) s.get("server")).get("ready"));

            // Bảng API: each chip counts what the lines below it say, each cell is the word of the matrix
            Map<String, Object> a = read(ui, "apis");
            List<Map<String, Object>> looks = rows(a, "looks"), words = rows(a, "words"), list = rows(a, "rows");
            List<String> whys = (List<String>) a.get("whys"), roles = (List<String>) a.get("roles");
            assertEquals(gs.size(), list.size());
            Map<ApiLook, Integer> count = ApiLook.count(gs);
            for (ApiLook l : ApiLook.values()) {
                Map<String, Object> chip = looks.get(l.ordinal());
                assertEquals(l.label, chip.get("label"));
                assertEquals(count.get(l), ((Number) chip.get("n")).intValue());
                assertEquals((long) count.get(l), list.stream().filter(r -> ((List<Integer>) r.get("k")).contains(l.ordinal())).count(), l.label);
            }
            int cells = 0;
            for (AccessMatrix.Row r : m.rows()) {
                Map<String, Object> line = list.stream().filter(x -> x.get("id").equals(r.group().gid())).findFirst().orElseThrow();
                List<List<Integer>> c = (List<List<Integer>>) line.get("c");
                boolean ruled = e.expectedAccess().match(r.group().branch()) != null;
                for (int i = 0; i < roles.size(); i++) {
                    AccessMatrix.Cell cell = r.cells().get(roles.get(i));
                    assertEquals(AccessLook.word(cell), words.get(c.get(i).get(0)).get("label"));
                    assertEquals(cell == null || cell.status() == null ? 0 : cell.status(), c.get(i).get(1));
                    assertEquals(AccessLook.why(cell, ruled), whys.get(c.get(i).get(2)));
                    cells++;
                }
                // the page of the one API
                List<Map<String, Object>> tests = rows(read(ui, "api", "id", "" + r.group().gid()), "tests");
                assertEquals(true, tests.get(0).get("crawl"), "the account of the crawl comes first");
                for (Map<String, Object> t : tests.subList(1, tests.size())) {
                    assertEquals(AccessLook.word(r.cells().get(t.get("role"))), t.get("label"));
                }
            }
            assertTrue(cells > 100, "" + cells);
            assertNull(ui.web.read("api", Map.of("id", "99999")));

            // Server
            ServerFacts f = ServerFacts.of(ListWorld.get(() -> ServerFacts.from(ui)));
            Map<String, Object> sv = read(ui, "server");
            assertEquals(f.rows.size(), rows(sv, "rows").size());
            for (ServerFacts.Kind k : ServerFacts.Kind.values()) {
                assertEquals(k.label, rows(sv, "kinds").get(k.ordinal()).get("label"));
                assertEquals(f.count(k), ((Number) rows(sv, "kinds").get(k.ordinal()).get("n")).intValue(), k.label);
            }
            assertEquals(f.todo, n(sv, "todo"));
            // Lỗi, Vai trò
            assertEquals(e.bugRows().size(), bugs(ui).size());
            assertEquals(e.roles().all().stream().map(r -> r.name()).toList(), rows(read(ui, "roles"), "list").stream().map(r -> r.get("name")).toList());
        }
    }

    private static List<Map<String, Object>> bugs(MainPanel ui) throws Exception {
        Object b = ui.web.read("bugs", Map.of());
        return b instanceof List<?> l ? (List<Map<String, Object>>) l : rows((Map<String, Object>) b, "list");
    }

    /** The tree of the page has the levels that are no branch themselves, and a line counts what is below it. */
    @Test
    void theBranchesStandAsInTheTree() throws Exception {
        try (ListWorld w = new ListWorld()) {
            w.bare(dir);
            Engine e = w.t.engine;
            ListWorld.ready(e);
            ListWorld.cap(e, "Kho > Nhập > Phiếu", "GET", "/api/a", 200);
            ListWorld.cap(e, "Bán", "GET", "/api/b", 200);
            ListWorld.cap(e, "Kho > Xuất", "GET", "/api/c", 200);
            ListWorld.cap(e, "Kho > Nhập", "GET", "/api/d", 200);
            e.awaitCaptures();
            Map<String, Object> b = read(w.t.ui, "branches");
            List<String> got = rows(b, "list").stream().filter(r -> ((String) r.get("name")).matches("(Kho|Bán).*")).map(r -> r.get("name") + " = " + r.get("apis")).toList();
            assertEquals(List.of("Kho = 3", "Kho > Nhập = 2", "Kho > Nhập > Phiếu = 1", "Kho > Xuất = 1", "Bán = 1"), got);
            assertEquals(e.branches().size(), n(b, "branches"));
            Set<Object> ids = new HashSet<>();
            assertTrue(rows(b, "list").stream().allMatch(r -> ids.add(r.get("id"))), "every line has its own name");
            assertEquals(1, rows(b, "list").stream().filter(r -> (Boolean) r.get("active")).count());
        }
    }

    /** Nothing set up yet: every page answers, and says that there is nothing instead of zeros that look like results. */
    @Test
    void anEmptyWorkspaceHasAnAnswerForEveryPage() throws Exception {
        try (ListWorld w = new ListWorld()) {
            w.bare(dir);
            for (String what : List.of("summary", "apis", "matrix", "server", "branches", "bugs", "roles", "inbox", "excel", "log", "settings")) {
                Object o = w.t.ui.web.read(what, Map.of());
                assertTrue(o != null && Json.write(o).length() > 1, what);
            }
            assertNull(w.t.ui.web.read("khong-co", Map.of()));
        }
    }

    /** The page Cài đặt shows what stands in Cài đặt in Burp: the same lines, the same words. */
    @Test
    void theSettingsAreThoseOfThePageInBurp() throws Exception {
        try (ListWorld w = new ListWorld()) {
            w.bare(dir);
            MainPanel ui = w.t.ui;
            Set<String> names = new HashSet<>(ListWorld.get(() -> ui.settings.settings().stream().map(s -> s.name).toList()));
            int seen = 0;
            for (Map<String, Object> g : rows(read(ui, "settings"), "groups")) {
                for (Map<String, Object> i : rows(g, "items")) {
                    assertTrue(names.contains(i.get("label")), "" + i.get("label"));
                    seen++;
                }
            }
            assertTrue(seen > 15, "" + seen);
        }
    }

    // ------------------------------------------------------------------------------------------ cost
    /** 3,000 APIs and 8 roles read again and again: the window of Burp goes on, and what did not change is not sent again. */
    @Test
    void readingNeverHoldsTheWindowOfBurp() throws Exception {
        try (ListWorld w = new ListWorld().large(dir, 9000, 8)) {
            MainPanel ui = w.t.ui;
            int all = w.t.engine.groups().size();
            assertTrue(all >= 3000, "" + all);
            for (String what : List.of("summary", "apis", "matrix", "server")) {
                ui.web.read(what, Map.of());                               // warm
            }
            AtomicBoolean on = new AtomicBoolean(true);
            AtomicLong worst = new AtomicLong();
            Thread t = new Thread(() -> {
                while (on.get()) {
                    long at = System.nanoTime();
                    try {
                        SwingUtilities.invokeAndWait(() -> { });
                        worst.accumulateAndGet((System.nanoTime() - at) / 1_000_000, Math::max);
                        Thread.sleep(2);
                    } catch (Exception e) {
                        return;
                    }
                }
            }, "JCrawl-test-ping");
            t.start();
            for (int i = 0; i < 4; i++) {
                for (String what : List.of("summary", "apis", "matrix", "server", "branches", "inbox", "bugs")) {
                    ui.web.read(what, Map.of());
                }
            }
            on.set(false);
            t.join(5000);
            assertTrue(worst.get() < 400, "the window waited " + worst.get() + " ms");

            HttpClient c = HttpClient.newBuilder().cookieHandler(new CookieManager()).followRedirects(HttpClient.Redirect.ALWAYS).build();
            URI page = URI.create(ui.web.ensureStarted()), api = page.resolve("/api/apis");
            c.send(HttpRequest.newBuilder(page).build(), HttpResponse.BodyHandlers.discarding());
            HttpResponse<String> first = c.send(HttpRequest.newBuilder(api).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, first.statusCode());
            assertEquals(all, ((List<?>) Json.parseObject(first.body()).get("rows")).size());
            String tag = first.headers().firstValue("ETag").orElseThrow();
            HttpResponse<String> same = c.send(HttpRequest.newBuilder(api).header("If-None-Match", tag).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(304, same.statusCode());
            assertEquals("", same.body());
            ListWorld.cap(w.t.engine, "Kho > Mới", "GET", "/api/moi-toanh", 200);
            w.t.engine.awaitCaptures();
            HttpResponse<String> next = c.send(HttpRequest.newBuilder(api).header("If-None-Match", tag).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, next.statusCode());
            assertTrue(next.body().contains("/api/moi-toanh"), "a new API is there at the next reading");
        }
    }

    // ------------------------------------------------------------------------------------------ doing
    @Test
    void whatTheButtonsDo() throws Exception {
        try (ListWorld w = new ListWorld()) {
            w.bare(dir);
            MainPanel ui = w.t.ui;
            Engine e = w.t.engine;
            assertTrue(ok(ui.web.act("capture", Map.of("on", false))));
            assertFalse(e.config().captureEnabled);
            assertTrue(ok(ui.web.act("capture", Map.of("on", true))));
            assertTrue(e.config().captureEnabled);
            // "Tự đẩy" asks: left out, remembered, and all of it taken back
            Service at = new Service("shop.example.test", 443, true);
            byte[] rq = "GET /api/hoi HTTP/1.1\r\nHost: shop.example.test\r\n\r\n".getBytes(StandardCharsets.UTF_8), rs = "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.UTF_8);
            w.act(() -> ui.autoPush.askAgain(List.of(new AutoPushService.Pending(7, System.currentTimeMillis(), at, rq, rs, "GET", "/api/hoi", 200, "không có trong file chuẩn", "GET shop.example.test:443/api/hoi")), false));
            Map<String, Object> no = ui.web.act("push", new java.util.HashMap<>(Map.of("ids", List.of(7L), "yes", false, "remember", true)));
            assertTrue(ok(no), "" + no);
            assertEquals(0, (int) ListWorld.get(() -> ui.autoPush.pending().size()));
            assertEquals(1, (int) ListWorld.get(() -> ui.autoPush.always(false).size()));
            assertTrue(ok(ui.web.act("undo", Map.of("no", no.get("undo")))));
            assertEquals(1, (int) ListWorld.get(() -> ui.autoPush.pending().size()));
            assertEquals(0, (int) ListWorld.get(() -> ui.autoPush.always(false).size()));
            assertFalse(ok(ui.web.act("undo", Map.of("no", no.get("undo")))), "taken back once only");
            assertFalse(ok(ui.web.act("push", new java.util.HashMap<>(Map.of("ids", List.of(99L), "yes", true)))), "it is not there any more");
            // Mở trong Burp
            List<Object> notes = new ArrayList<>();
            for (String what : List.of("settings", "roles", "server", "list")) {
                Map<String, Object> r = ui.web.act("open", Map.of("what", what));
                assertTrue(ok(r), what + " " + r);
                notes.add(r.get("note"));
            }
            assertEquals(Set.of("Đã mở trong Burp"), new HashSet<>(notes));
            w.idle();
            assertFalse(ok(ui.web.act("open", Map.of("what", "api", "of", 99999L))), "no such API");
            assertFalse(ok(ui.web.act("open", Map.of("what", "work", "of", "Không có việc này"))));
        }
    }

    private static boolean ok(Map<String, Object> r) {
        return Boolean.TRUE.equals(r.get("ok"));
    }
}
