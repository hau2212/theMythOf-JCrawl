package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Quiet;
import themythofcrawl.store.Workspaces;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.Resolution;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.Service;

/** V_16.22 "Hàng chờ": what the buttons say is what they do, to these requests and to no other, and nothing that was typed is lost. */
@ExtendWith(NoHiddenErrors.class)
@Timeout(value = 90, unit = TimeUnit.SECONDS)
class V1622QueueTest {
    static final Service SHOP = new Service("shop.example.test", 443, true), PAY = new Service("pay.example.test", 443, true);

    @TempDir
    Path dir;
    private final V1621ComposerFormTest.Site site = new V1621ComposerFormTest.Site();
    private final V1621ComposerFormTest.Editors editors = new V1621ComposerFormTest.Editors();
    private final Map<Long, Resolution> ends = new ConcurrentHashMap<>();
    private final Prefs prefs = Prefs.memory();
    private Engine e;
    private MainPanel ui;
    private QueuePane p;
    private V1621ComposerFormTest.Editors.Editor editor;

    @BeforeEach
    void open() throws Exception {
        e = new Engine(site, prefs, null);
        Workspaces ws = new Workspaces(prefs, prefs, dir.resolve("data").toString());
        e.open(ws.start("p", "Project"));
        act(() -> {
            ui = new MainPanel(e, ws, editors, "p");
            int n = editors.made.size();
            p = new QueuePane(ui, on -> { });
            editor = editors.made.get(n);
            ui.queue.pane = p;                                       // the window itself needs a screen
        });
        ProxyInterceptQueue q = e.proxyQueue();
        q.addListener(() -> SwingUtilities.invokeLater(p::refresh));             // as the window does
    }

    @AfterEach
    void close() throws Exception {
        e.proxyQueue().releaseAll(ResolutionKind.DROP);
        act(() -> {
            p.running(false);
            ui.dispose();
        });
        e.close();
    }

    static void act(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
        SwingUtilities.invokeAndWait(() -> { });
    }

    static byte[] raw(String method, Service s, String path, String body) {
        return (method + " " + path + " HTTP/1.1\r\nHost: " + s.host() + "\r\nX-Le: 1\r\n" + (body.isEmpty() ? "" : "Content-Type: application/json\r\nContent-Length: "
                + body.getBytes(StandardCharsets.UTF_8).length + "\r\n") + "\r\n" + body).getBytes(StandardCharsets.UTF_8);
    }

    /** As the Proxy does: a thread that waits for the answer. */
    PendingRequest hold(Service s, String branch, String method, String path, String body, long ms) throws Exception {
        ProxyInterceptQueue q = e.proxyQueue();
        long before = q.pending().stream().mapToLong(PendingRequest::id).max().orElse(0);
        PendingRequest[] mine = {null};
        Thread t = new Thread(() -> {
            Resolution r = q.enqueueAndAwait(s, method, path, s.protocol() + "://" + s.host() + path, branch, "Thiết lập chặn chung", "", raw(method, s, path, body), ms,
                    ResolutionKind.DROP_AND_SAVE);
            while (mine[0] == null) {
                Thread.onSpinWait();
            }
            ends.put(mine[0].id(), r);
        }, "JCrawl-test-hold");
        t.setDaemon(true);
        t.start();
        PendingRequest got = null;
        for (int i = 0; i < 2000 && got == null; i++) {
            got = q.pending().stream().filter(x -> x.id() > before && x.path().equals(path)).findFirst().orElse(null);
            if (got == null) {
                Thread.sleep(1);
            }
        }
        assertNotNull(got, path);
        for (int i = 0; i < 2000 && t.getState() != Thread.State.TIMED_WAITING; i++) {
            Thread.sleep(1);                                                          // it waits for the answer: everybody has been told
        }
        mine[0] = got;
        settle();
        return got;
    }

    PendingRequest hold(String branch, String method, String path, String body) throws Exception {
        return hold(SHOP, branch, method, path, body, 600_000);
    }

    /** The number on the top bar follows the requests that wait at the very next look, with nothing else going on. */
    @Test
    void theNumberOnTheTopBarFollowsTheQueue() throws Exception {
        act(() -> ui.tick(true));
        assertEquals("0 cần xử lý", todo());
        List<PendingRequest> all = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            all.add(hold("Đơn hàng", "DELETE", "/api/orders/" + i, ""));
            assertEquals(i + " cần xử lý", todo());
            assertEquals(String.valueOf(i), ui.top.todoShort.getText());
        }
        e.proxyQueue().resolve(all.get(0).id(), ResolutionKind.DROP, null);
        settle();
        assertEquals("2 cần xử lý", todo());
        e.proxyQueue().releaseAll(ResolutionKind.DROP);
        settle();
        assertEquals("0 cần xử lý", todo());
    }

    private String todo() throws Exception {
        String[] said = {""};
        act(() -> {
            ui.tick(false);
            said[0] = ui.top.todo.getText();
            assertEquals(ui.inbox.total() + " cần xử lý", said[0], "the same as on the rail");
        });
        return said[0];
    }

    /** What was posted to the event thread has run. */
    void settle() throws Exception {
        act(() -> { });
        act(() -> { });
    }

    Resolution end(PendingRequest r) throws Exception {
        for (int i = 0; i < 3000 && !ends.containsKey(r.id()); i++) {
            Thread.sleep(1);
        }
        return ends.get(r.id());
    }

    void rested() throws Exception {
        act(p::rested);
    }

    List<String> paths() {
        return java.util.Collections.list(p.list.model.elements()).stream().map(r -> r.pr().path()).toList();
    }

    void type(String s) {
        editor.typed = s.getBytes(StandardCharsets.UTF_8);
    }

    static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ easy
    @Test
    void theButtonsSayHowMany() throws Exception {
        assertEquals("Không có request nào đang chờ", p.title.getText());
        assertFalse(p.go.isEnabled());
        PendingRequest a = hold("Cửa hàng > Giỏ hàng", "DELETE", "/api/cart/12", "");
        assertEquals("1 request đang chờ bạn", p.title.getText());
        assertEquals("Gửi 1 request", p.go.getText(), "the first one is chosen at once");
        rested();
        hold("Cửa hàng > Đơn hàng", "POST", "/api/orders/77/cancel", "{}");
        hold("Quản trị", "PUT", "/api/users/5/role", "{}");
        assertEquals("3 request đang chờ bạn", p.title.getText());
        assertEquals("Gửi 1 request", p.go.getText(), "a new one is not chosen by itself");
        assertTrue(p.go.isEnabled(), "and does not stop the user");
        act(() -> p.list.flip(2));
        assertEquals("Gửi 2 request", p.go.getText());
        assertEquals("Hủy 2 request", p.drop.getText());
        assertEquals("Giữ 2 request trên cây", p.keep.getText());
        assertEquals("Gửi riêng 2 request", p.quiet.getText());
        assertEquals("indeterminate", p.all.getClientProperty("JButton.selectedState"));
        act(p.all::doClick);
        assertEquals("Gửi 3 request", p.go.getText());
        assertNull(p.all.getClientProperty("JButton.selectedState"));
        act(p.all::doClick);
        assertEquals("Gửi", p.go.getText(), "none is chosen");
        assertFalse(p.go.isEnabled());
        act(() -> p.does(ResolutionKind.FORWARD));
        assertFalse(a.isDone());
        assertEquals(3, e.proxyQueue().pendingCount());
    }

    /** A click on a row takes just that one, on its box puts it to the others; on one of several that are chosen it only shows it. */
    @Test
    void clicks() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "a list asks the screen which key is the menu key");
        for (int i = 1; i < 5; i++) {
            hold("Nhánh", "POST", "/api/n" + (char) ('a' + i), "");
        }
        act(() -> p.list.setSize(400, 400));
        rested();
        click(2, 200, 0);
        assertEquals(List.of(2), chosen());
        assertEquals("/api/nd", p.list.looked().pr().path());
        click(0, 15, 0);
        assertEquals(List.of(0, 2), chosen(), "the box adds it");
        assertEquals("/api/nb", p.list.looked().pr().path());
        click(2, 200, 0);
        assertEquals(List.of(0, 2), chosen(), "it is chosen already: only shown");
        assertEquals("/api/nd", p.list.looked().pr().path());
        assertTrue(text(editor.shown).startsWith("POST /api/nd "));
        click(2, 15, 0);
        assertEquals(List.of(0), chosen(), "the box takes it off");
        assertEquals("/api/nb", p.list.looked().pr().path(), "what is shown is always one of them");
        click(3, 200, MouseEvent.SHIFT_DOWN_MASK);
        assertTrue(chosen().size() > 1, "Shift as in every list: " + chosen());
        click(1, 200, 0);
        assertTrue(p.go.isEnabled());
    }

    private void click(int row, int x, int with) throws Exception {
        act(() -> {
            var r = p.list.getCellBounds(row, row);
            for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
                p.list.dispatchEvent(new MouseEvent(p.list, id, System.currentTimeMillis(), with | (id == MouseEvent.MOUSE_PRESSED ? MouseEvent.BUTTON1_DOWN_MASK : 0), x, r.y + 20, 1, false,
                        MouseEvent.BUTTON1));
            }
        });
    }

    private List<Integer> chosen() {
        return java.util.Arrays.stream(p.list.getSelectedIndices()).boxed().toList();
    }

    @Test
    void whatWasTypedGoesOutAndTheRestAsItCame() throws Exception {
        PendingRequest a = hold("N", "POST", "/api/a", "{\"x\":1}"), b = hold("N", "POST", "/api/b", "{\"tên\":\"cũ\"}"), c = hold("N", "DELETE", "/api/c", "");
        rested();
        act(() -> p.list.setSelectedIndex(1));
        type(text(raw("POST", SHOP, "/api/b", "{\"tên\":\"cũ\"}")).replace("cũ", "mới tinh"));
        act(() -> p.list.setSelectedIndex(2));                          // looks at another one before sending
        assertNotNull(b.draft());
        act(() -> p.list.all(true));
        assertTrue(p.note.text().contains("cả 3 request"), p.note.text());
        rested();
        act(p.go::doClick);
        assertArrayEquals(raw("POST", SHOP, "/api/a", "{\"x\":1}"), end(a).editedRequest(), "byte for byte");
        assertArrayEquals(raw("DELETE", SHOP, "/api/c", ""), end(c).editedRequest());
        assertArrayEquals(raw("POST", SHOP, "/api/b", "{\"tên\":\"mới tinh\"}"), end(b).editedRequest(), "with the length its body has now");
        for (PendingRequest x : List.of(a, b, c)) {
            assertEquals(ResolutionKind.FORWARD, end(x).kind());
        }
        settle();
        assertEquals("Không có request nào đang chờ", p.title.getText());
    }

    @Test
    void theOtherButtons() throws Exception {
        Map<ResolutionKind, BarAction> all = new java.util.LinkedHashMap<>();
        all.put(ResolutionKind.DROP, () -> p.drop.doClick());
        all.put(ResolutionKind.HOLD_AND_SPOOF, () -> p.keep.doClick());
        all.put(ResolutionKind.FORWARD_QUIET, () -> p.quiet.doClick());
        for (var x : all.entrySet()) {
            PendingRequest r = hold("N", "POST", "/api/" + x.getKey().name().toLowerCase(), "");
            rested();
            act(() -> x.getValue().run());
            assertEquals(x.getKey(), end(r).kind());
            settle();
        }
        act(() -> p.push.doClick());
        assertTrue(e.config().heldPushDirect);
    }

    private interface BarAction {
        void run();
    }

    // ------------------------------------------------------------------ a click that comes a moment too late
    @Test
    void aClickNeverHitsWhatCameInBetween() throws Exception {
        PendingRequest a = hold("N", "POST", "/api/a", ""), b = hold("N", "DELETE", "/api/b", "");
        rested();
        assertSame(a, p.list.looked().pr());
        e.proxyQueue().resolve(a.id(), ResolutionKind.DROP, null);     // from the web page, or its time ran out
        settle();
        assertSame(b, p.list.looked().pr(), "the next one takes its place");
        assertEquals("Gửi 1 request", p.go.getText());
        assertFalse(p.go.isEnabled(), "the user was about to press for the one before");
        act(p.go::doClick);
        act(() -> p.does(ResolutionKind.FORWARD));                      // Ctrl+Enter
        assertFalse(b.isDone());
        for (int i = 0; i < 200 && p.resting(); i++) {
            Thread.sleep(10);
        }
        settle();
        assertTrue(p.go.isEnabled(), "half a second later it is what the user sees");
        act(p.go::doClick);
        assertEquals(ResolutionKind.FORWARD, end(b).kind());
    }

    /** Working down the list: the next one is the one below, also when others go at the same time; and who wants none gets none. */
    @Test
    void theNextOneIsTheOneBelow() throws Exception {
        List<PendingRequest> all = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            all.add(hold("N", "POST", "/api/n" + (char) ('a' + i), ""));
        }
        act(() -> p.list.setSelectedIndex(2));
        rested();
        act(p.go::doClick);
        assertSame(all.get(3), p.list.looked().pr());
        rested();
        e.proxyQueue().resolve(all.get(0).id(), ResolutionKind.DROP, null);
        settle();
        assertSame(all.get(3), p.list.looked().pr(), "one above goes: still the same");
        assertTrue(p.go.isEnabled(), "so nothing to wait for");
        e.proxyQueue().resolve(all.get(5).id(), ResolutionKind.DROP, null);
        settle();
        act(() -> p.list.setSelectedIndex(2));
        rested();
        act(p.drop::doClick);
        assertSame(all.get(3), p.list.looked().pr(), "the last one goes: the one above it");
        act(() -> p.list.clearSelection());
        hold("N", "POST", "/api/z", "");
        assertEquals("Gửi", p.go.getText());
        assertNull(p.list.looked());
    }

    @Test
    void aDoubleClickOnSendSendsOne() throws Exception {
        PendingRequest a = hold("N", "POST", "/api/a", ""), b = hold("N", "POST", "/api/b", "");
        rested();
        act(() -> {
            p.go.doClick();
            p.go.doClick();
        });
        assertEquals(ResolutionKind.FORWARD, end(a).kind());
        assertFalse(b.isDone());
        assertSame(b, p.list.looked().pr());
    }

    // ------------------------------------------------------------------ the time runs out
    @Test
    void timeRunsOut() throws Exception {
        PendingRequest gone = hold(SHOP, "N", "POST", "/api/gone", "", 900), typed = hold(SHOP, "N", "POST", "/api/typed", "{}", 900), seen = hold(SHOP, "N", "POST", "/api/seen", "", 900),
                stays = hold("N", "POST", "/api/stays", "");
        act(() -> p.list.setSelectedIndex(1));
        type(text(raw("POST", SHOP, "/api/typed", "{}")).replace("{}", "{\"a\":1}"));
        act(() -> p.list.setSelectedIndex(2));
        for (PendingRequest x : List.of(gone, typed, seen)) {
            assertEquals(ResolutionKind.DROP_AND_SAVE, end(x).kind(), "kept on the tree, not sent, as ever");
            assertTrue(end(x).timedOut());
        }
        settle();
        assertEquals(List.of("/api/typed", "/api/seen", "/api/stays"), paths(), "the one looked at and the one typed in are still here");
        assertEquals("1 request đang chờ bạn", p.title.getText());
        assertTrue(p.note.text().startsWith("Hết giờ chờ"), p.note.text());
        assertEquals("hết giờ chờ", QueueList.left(seen, System.currentTimeMillis()));
        assertEquals("Bỏ 1 request khỏi danh sách", p.drop.getText());
        assertFalse(p.keep.isEnabled(), "it is on the tree already");
        rested();
        act(p.drop::doClick);
        assertEquals(List.of("/api/typed", "/api/stays"), paths());
        rested();
        act(() -> p.list.setSelectedIndex(0));
        act(p.go::doClick);
        for (int i = 0; i < 300 && site.got.isEmpty(); i++) {
            Thread.sleep(10);
        }
        assertEquals(1, site.got.size(), "sent late, once");
        assertArrayEquals(raw("POST", SHOP, "/api/typed", "{\"a\":1}"), site.got.get(0));
        settle();
        assertEquals(List.of("/api/stays"), paths());
        assertFalse(stays.isDone());
    }

    @Test
    void theTimeThatIsLeft() throws Exception {
        PendingRequest a = hold(SHOP, "N", "POST", "/api/a", "", 600_000);
        long at = a.createdAtMs();
        assertEquals("còn 10:00", QueueList.left(a, at));
        assertEquals("còn 9:59", QueueList.left(a, at + 1000));
        assertEquals("còn 0:01", QueueList.left(a, at + 599_500));
        assertEquals("còn 0:00", QueueList.left(a, at + 700_000));
        assertEquals("còn 1:00:00", QueueList.left(hold(SHOP, "N", "POST", "/api/b", "", 3_600_000), System.currentTimeMillis()).replace("0:59:59", "1:00:00").replace("59:59", "1:00:00"));
        assertEquals("đang chờ", QueueList.left(e.proxyQueue().enqueue(SHOP, "GET", "/c", null, "", "", "", new byte[0]), at), "nobody waits for this one");
    }

    // ------------------------------------------------------------------ the filter
    @Test
    void whatTheFilterHidesIsNotTouched() throws Exception {
        PendingRequest a = hold("Cửa hàng > Giỏ hàng", "POST", "/api/a", ""), b = hold(PAY, "Thanh toán", "POST", "/api/b", "", 600_000), c = hold("Cửa hàng", "DELETE", "/api/c", "");
        act(() -> p.list.all(true));
        act(() -> p.find.setText("gio hang"));
        assertEquals(List.of("/api/a"), paths(), "without the accents");
        assertEquals("Gửi 1 request", p.go.getText(), "only what is seen");
        act(() -> p.find.setText("PAY.example"));
        assertEquals(List.of("/api/b"), paths());
        assertTrue(p.list.model.get(0).where().contains("pay.example.test"), "the host is said when there are several");
        act(() -> p.find.setText("cua hang delete"));
        assertEquals(List.of("/api/c"), paths());
        act(p.all::doClick);
        act(() -> p.find.setText("không có gì"));
        assertEquals(List.of(), paths());
        assertFalse(p.go.isEnabled());
        assertEquals("3 request đang chờ bạn", p.title.getText());
        act(() -> p.find.setText("api/c"));
        rested();
        act(p.go::doClick);
        assertEquals(ResolutionKind.FORWARD, end(c).kind());
        assertFalse(a.isDone() || b.isDone());
        act(() -> p.find.setText(""));
        assertEquals(List.of("/api/a", "/api/b"), paths());
    }

    // ------------------------------------------------------------------ Burp's scope
    @Test
    void thoiAtAnyHostSendsNothingAtAll() throws Exception {
        PendingRequest a = hold("N", "POST", "/api/a", ""), b = hold(PAY, "N", "POST", "/api/b", "", 600_000);
        List<String> asked = new ArrayList<>();
        site.out = true;
        e.setScopeAsk(o -> {
            asked.add(o);
            return o.contains("pay") ? Engine.ScopeChoice.CANCEL : Engine.ScopeChoice.SEND;
        });
        act(() -> p.list.all(true));
        rested();
        act(p.go::doClick);
        assertEquals(List.of("https://shop.example.test/", "https://pay.example.test/"), asked);
        assertFalse(a.isDone() || b.isDone(), "the first one is not gone either");
        assertEquals("Gửi 2 request", p.go.getText());
        assertTrue(p.go.isEnabled());
        act(p.quiet::doClick);
        assertEquals(2, asked.size(), "Gửi riêng goes past Burp: nothing to ask");
        assertEquals(ResolutionKind.FORWARD_QUIET, end(b).kind());
        assertEquals(ResolutionKind.FORWARD_QUIET, end(a).kind());
    }

    // ------------------------------------------------------------------ the editor
    @Test
    void jsonAndBack() throws Exception {
        PendingRequest a = hold("N", "POST", "/api/a", "{\"tên\":\"Lê\",\"b\":[1,2]}"), b = hold("N", "DELETE", "/api/b", "");
        rested();
        type(text(raw("POST", SHOP, "/api/a", "{\"tên\":\"Lê\",\"b\":[1,2]}")).replace("Lê", "Trần"));
        act(p.pretty::doClick);
        editor.typed = null;                                            // Burp's editor: what it is given is not typed
        assertTrue(text(editor.shown).contains("Trần"), "what was typed is still there");
        assertTrue(text(editor.shown).contains("\n  \"b\""), text(editor.shown));
        assertTrue(p.note.text().contains("Bạn đã sửa request này"));
        act(() -> p.list.setSelectedIndex(1));
        act(() -> p.list.setSelectedIndex(0));
        assertTrue(text(editor.shown).contains("Trần"), "and when it is looked at again");
        act(p.back::doClick);
        assertArrayEquals(raw("POST", SHOP, "/api/a", "{\"tên\":\"Lê\",\"b\":[1,2]}"), editor.shown);
        assertNull(a.draft());
        act(() -> p.list.setSelectedIndex(1));
        act(p.pretty::doClick);
        assertNull(b.draft(), "no JSON: nothing is changed");
        rested();
        act(() -> p.list.setSelectedIndex(0));
        act(p.go::doClick);
        assertArrayEquals(raw("POST", SHOP, "/api/a", "{\"tên\":\"Lê\",\"b\":[1,2]}"), end(a).editedRequest());
    }

    /** What is typed on the API page or beside the tree is the same request: it goes out wherever "Gửi" is pressed. */
    @Test
    void theSameRequestInTwoPlaces() throws Exception {
        PendingRequest a = hold("N", "POST", "/api/a", "{}");
        rested();
        act(() -> ui.api.pane.held(a));
        V1621ComposerFormTest.Editors.Editor there = editors.made.stream().filter(x -> x != editor && text(x.shown).startsWith("POST /api/a ")).findFirst().orElseThrow();
        there.typed = raw("POST", SHOP, "/api/a", "{\"tu\":\"trang API\"}");
        act(p.go::doClick);
        assertArrayEquals(raw("POST", SHOP, "/api/a", "{\"tu\":\"trang API\"}"), end(a).editedRequest());

        there.typed = null;
        PendingRequest b = hold("N", "POST", "/api/b", "{}");
        rested();
        type(text(raw("POST", SHOP, "/api/b", "{}")).replace("{}", "{\"tu\":\"hàng chờ\"}"));
        act(() -> HeldSend.go(ui, List.of(b), ResolutionKind.FORWARD));   // the menu of the tree
        assertArrayEquals(raw("POST", SHOP, "/api/b", "{\"tu\":\"hàng chờ\"}"), end(b).editedRequest());
    }

    // ------------------------------------------------------------------ rules from here
    @Test
    void fromNowOn() throws Exception {
        act(() -> e.gate().turn(true));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().look("POST", SHOP.host(), "/api/orders/77/cancel", "N").effect());
        PendingRequest a = hold("N", "POST", "/api/orders/77/cancel?x=1", "{}");
        act(() -> HeldSend.always(ui, List.of(a), ProxyEffect.ALLOW_EXPLICIT, null));
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, e.gate().look("POST", SHOP.host(), "/api/orders/77/cancel", "N").effect());
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, e.gate().look("POST", SHOP.host(), "/api/orders/78/cancel?y=2", "Khác").effect());
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().look("DELETE", SHOP.host(), "/api/orders/77/cancel", "N").effect(), "only this method");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().look("POST", PAY.host(), "/api/orders/77/cancel", "N").effect(), "only this host");
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().look("POST", SHOP.host(), "/api/orders/export/cancel", "N").effect(), "a word is not one of its values");
        e.process(new Engine.Message(SHOP, raw("POST", SHOP, "/api/orders/77/cancel", "{}"), "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.UTF_8), "https://shop.example.test/api/orders/77/cancel"),
                "Proxy", true, e.activeBranch().id());
        Quiet.flush(e);
        var g = e.groups().get(0);
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, e.gate().look("POST", SHOP.host(), "/api/orders/77/cancel", "N").effect(), "still so now that it is on the tree: " + e.sameApi().known(SHOP.host(), "/api/orders/77/cancel"));
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, e.gate().look("POST", SHOP.host(), "/api/orders/78/cancel", "N").effect(), "and the next one: " + e.sameApi().known(SHOP.host(), "/api/orders/78/cancel"));
        assertNotNull(e.gate().of(g), "the menu of the API finds the rule that was made before it was on the tree");
        act(() -> e.gate().api(g, null));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().look("POST", SHOP.host(), "/api/orders/77/cancel", "N").effect());
        act(p::refresh);
        assertEquals("trùng API " + g.gid(), p.list.model.get(0).known());
        assertTrue(p.note.text().contains("đã có trên cây: API " + g.gid()), p.note.text());
        act(() -> HeldSend.always(ui, List.of(a), ProxyEffect.BLOCK_DROP, null));
        assertEquals(ProxyEffect.BLOCK_DROP, e.gate().look("POST", SHOP.host(), "/api/orders/12/cancel", "N").effect());
        assertEquals(1, e.actionPolicyLedger().all().stream().filter(x -> x.pathPattern().contains("orders")).count(), "one rule for one API");
        assertEquals("Từ nay POST /api/orders/{id}/cancel: chặn hẳn", ui.toastPane.lastMessage());
        act(ui::undoLast);
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().look("POST", SHOP.host(), "/api/orders/12/cancel", "N").effect(), "taken back");
        assertFalse(a.isDone(), "the request itself goes on waiting");
    }

    /** "Gửi và từ nay cho đi thẳng": both, with one way back for the rule; the question of the scope stops both. */
    @Test
    void sentAndFromNowOn() throws Exception {
        act(() -> e.gate().turn(true));
        PendingRequest a = hold("N", "POST", "/api/a", "{}"), b = hold("N", "DELETE", "/api/b/5", "");
        act(() -> HeldSend.always(ui, List.of(a, b), ProxyEffect.ALLOW_EXPLICIT, () -> new HeldSend.Result(0, 0, 0, true, "Chưa gửi")));
        assertEquals(List.of(), GateList.rules(e), "stopped at the question");
        assertFalse(a.isDone() || b.isDone());
        act(() -> HeldSend.always(ui, List.of(a, b), ProxyEffect.ALLOW_EXPLICIT, () -> HeldSend.go(ui, List.of(a, b), ResolutionKind.FORWARD_QUIET)));
        end(a);
        end(b);
        assertTrue(ui.toastPane.lastMessage().endsWith(". Từ nay 2 loại request này: cho đi thẳng"), ui.toastPane.lastMessage());
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, e.gate().look("DELETE", SHOP.host(), "/api/b/6", "N").effect());
        assertEquals(ProxyEffect.ALLOW_EXPLICIT, e.gate().look("POST", SHOP.host(), "/api/a", "N").effect());
        act(ui::undoLast);
        assertEquals(List.of(), GateList.rules(e));
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().look("DELETE", SHOP.host(), "/api/b/6", "N").effect());
    }

    // ------------------------------------------------------------------ what is said
    @Test
    void theSentenceAndTheEmptyPage() throws Exception {
        assertEquals("Chặn đang tắt, mọi request đi thẳng tới site.", p.says.text());
        assertEquals("Chặn đang tắt", p.nothing.title());
        act(p.turn::doClick);
        assertTrue(e.gate().on());
        assertEquals("Đang chặn POST, PUT, PATCH, DELETE tới mọi host, hỏi bạn trước khi gửi. Trình duyệt chờ tối đa 10 phút.", p.says.text());
        assertEquals("Chưa có request nào chờ", p.nothing.title());
        var s = e.proxyGate();
        act(() -> {
            e.setProxyGate(new themythofcrawl.core.ProxyGate.Settings(true, themythofcrawl.core.ProxyGate.Scope.BRANCH, "", "", "Cửa hàng", Set.of("DELETE", "POST"), themythofcrawl.core.ProxyGate.Effect.FAKE_200));
            p.refresh();
        });
        assertEquals("Đang chặn POST, DELETE khi đang crawl ở Cửa hàng, giữ lại và trả 200 giả.", p.says.text());
        act(() -> {
            e.setProxyGate(s.withOn(false));
            e.gate().branch("Cửa hàng", ProxyEffect.INTERCEPT_WAIT);
            p.refresh();
        });
        assertEquals("Đang chặn theo 1 luật riêng, thiết lập chung đang tắt. Trình duyệt chờ tối đa 10 phút.", p.says.text());
        act(p.turn::doClick);
        assertFalse(e.gate().on());
        act(p.turn::doClick);
        assertEquals(ProxyEffect.INTERCEPT_WAIT, e.gate().branch("Cửa hàng"), "off and on again loses nothing");
    }

    @Test
    void theWindowComesByItselfOnlyWhenWanted() throws Exception {
        assertFalse(e.proxyQueue().isAutoOpenWindow());
        act(() -> p.auto.setOn(true, true));
        assertTrue(e.proxyQueue().isAutoOpenWindow());
        assertEquals("on", ui.uiPrefs.get(QueuePane.AUTO));
        e.proxyQueue().setAutoOpenWindow(false);
        act(() -> new QueueWindow(ui));
        assertTrue(e.proxyQueue().isAutoOpenWindow(), "kept for the next time");
    }

    // ------------------------------------------------------------------ on the web
    /** The web page shows and sends what was typed in Burp. */
    @Test
    @SuppressWarnings("unchecked")
    void theWebPageHasTheSameRequest() throws Exception {
        PendingRequest a = hold("N", "POST", "/api/a", "{}");
        rested();
        Map<String, Object> was = ((List<Map<String, Object>>) ((Map<String, Object>) ui.web.read("inbox", Map.of())).get("held")).get(0);
        assertEquals(false, was.get("edited"));
        assertTrue(Math.abs((Long) was.get("until") - a.createdAtMs() - 600_000) < 2000);
        type(text(raw("POST", SHOP, "/api/a", "{}")).replace("{}", "{\"x\":\"đã sửa\"}"));
        Map<String, Object> now = ((List<Map<String, Object>>) ((Map<String, Object>) ui.web.read("inbox", Map.of())).get("held")).get(0);
        assertEquals(true, now.get("edited"));
        assertTrue(now.get("request").toString().contains("đã sửa"), now.toString());
        Map<String, Object> done = ui.web.act("held", Map.of("id", a.id(), "do", "pass"));
        assertEquals(true, done.get("ok"), done.toString());
        assertArrayEquals(raw("POST", SHOP, "/api/a", "{\"x\":\"đã sửa\"}"), end(a).editedRequest());
        assertEquals(false, ui.web.act("held", Map.of("id", a.id(), "do", "pass")).get("ok"), "twice sends once");
    }

    // ------------------------------------------------------------------ very hard: anything in any order
    /** Requests come, are typed in, chosen, sent, dropped, taken by others and run out of time, in any order: each one ends as it was told, with its own bytes. */
    @Test
    void anythingInAnyOrder() throws Exception {
        for (int seed = 0; seed < Integer.getInteger("seeds", 6); seed++) {
            Random r = new Random(9000 + seed);
            Map<Long, ResolutionKind> told = new HashMap<>();
            Map<Long, byte[]> bytes = new HashMap<>();
            Map<Long, PendingRequest> all = new HashMap<>();
            Set<Long> mine = new HashSet<>();
            for (int step = 0; step < 70; step++) {
                String at = "seed " + seed + ", step " + step;
                switch (r.nextInt(9)) {
                    case 0, 1, 2 -> {
                        String path = "/api/" + (char) ('a' + r.nextInt(8)) + "/s" + seed + "x" + step;
                        PendingRequest x = hold(r.nextBoolean() ? SHOP : PAY, "Nhánh " + r.nextInt(3), r.nextBoolean() ? "POST" : "DELETE", path, r.nextBoolean() ? "" : "{\"n\":" + step + "}", 600_000);
                        all.put(x.id(), x);
                        bytes.put(x.id(), x.originalRequest());
                    }
                    case 3 -> act(() -> {
                        if (!p.list.model.isEmpty()) {
                            p.list.flip(r.nextInt(p.list.model.size()));
                        }
                    });
                    case 4 -> act(() -> {
                        if (p.list.looked() != null) {
                            PendingRequest x = p.list.looked().pr();
                            byte[] now = raw(x.method(), x.service(), x.path(), "{\"sửa\":" + r.nextInt(1000) + "}");
                            editor.typed = now;
                            bytes.put(x.id(), now);
                            mine.add(x.id());
                        }
                    });
                    case 5 -> act(() -> p.find.setText(r.nextInt(3) == 0 ? "" : r.nextBoolean() ? "shop" : "/" + (char) ('a' + r.nextInt(8)) + "/"));
                    case 6 -> {
                        List<PendingRequest> now = e.proxyQueue().pending();
                        if (!now.isEmpty()) {
                            PendingRequest x = now.get(r.nextInt(now.size()));
                            e.proxyQueue().resolve(x.id(), ResolutionKind.DROP, null);
                            told.put(x.id(), ResolutionKind.DROP);
                            settle();
                        }
                    }
                    default -> {
                        ResolutionKind k = List.of(ResolutionKind.FORWARD, ResolutionKind.DROP, ResolutionKind.HOLD_AND_SPOOF, ResolutionKind.FORWARD_QUIET).get(r.nextInt(4));
                        boolean wait = r.nextInt(4) > 0;
                        act(() -> {
                            if (wait) {
                                p.rested();
                            }
                            boolean can = p.go.isEnabled();
                            List<Long> l = p.list.getSelectedValuesList().stream().map(x -> x.pr().id()).toList();
                            assertEquals(l.isEmpty() ? "Gửi" : "Gửi " + l.size() + " request", p.go.getText(), at);
                            p.does(k);
                            if (can) {
                                l.forEach(id -> told.put(id, k));
                            }
                        });
                    }
                }
                settle();
                for (PendingRequest x : all.values()) {
                    assertEquals(told.containsKey(x.id()), x.isDone(), at + ": " + x.path());
                }
                assertEquals(all.size() - told.size(), e.proxyQueue().pendingCount(), at);
            }
            for (var x : told.entrySet()) {
                Resolution end = end(all.get(x.getKey()));
                assertEquals(x.getValue(), end.kind());
                if (HeldSend.sends(x.getValue())) {
                    assertEquals(text(bytes.get(x.getKey())), text(end.editedRequest()), (mine.contains(x.getKey()) ? "typed: " : "as it came: ") + all.get(x.getKey()).path());
                }
            }
            e.proxyQueue().releaseAll(ResolutionKind.DROP);
            act(() -> p.find.setText(""));
        }
    }
}
