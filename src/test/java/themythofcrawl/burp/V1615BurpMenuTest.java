package themythofcrawl.burp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.core.ToolType;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.handler.TimingData;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import burp.api.montoya.ui.contextmenu.ContextMenuEvent;
import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.BurpMenuAccess;
import themythofcrawl.ui.V1615MenuTest;

/** V_16.15 (J): the lines in Burp's own menu: Vietnamese, no path, no name said twice, and nothing read before a click. */
class V1615BurpMenuTest {
    private static final ZonedDateTime AT = ZonedDateTime.parse("2026-12-24T09:15:00+07:00");
    /** Threads on which a message was read. */
    private final List<String> reads = java.util.Collections.synchronizedList(new ArrayList<>());

    private HttpRequestResponse call(String method, String path, int status) {
        String req = method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer ADMIN_TOKEN\r\n\r\n";
        String resp = "HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\n\r\n{\"from\":\"burp\"}";
        HttpService svc = V139OriginalsTest.fake(HttpService.class, n -> switch (n) {
            case "host" -> "shop.test";
            case "port" -> 443;
            case "secure" -> true;
            default -> null;
        });
        HttpRequest rq = V139OriginalsTest.fake(HttpRequest.class, n -> switch (n) {
            case "toByteArray" -> bytes(req);
            case "url" -> "https://shop.test" + path;
            case "path" -> path;
            case "method" -> method;
            default -> null;
        });
        HttpResponse rs = status == 0 ? null : V139OriginalsTest.fake(HttpResponse.class, n -> n.equals("toByteArray") ? bytes(resp) : null);
        TimingData td = V139OriginalsTest.fake(TimingData.class, n -> n.equals("timeRequestSent") ? AT : Duration.ofMillis(20));
        return V139OriginalsTest.fake(HttpRequestResponse.class, n -> switch (n) {
            case "request" -> rq;
            case "response" -> rs;
            case "hasResponse" -> rs != null;
            case "httpService" -> svc;
            case "timingData" -> Optional.of(td);
            default -> null;
        });
    }

    private ByteArray bytes(String s) {
        reads.add(Thread.currentThread().getName());
        return V139OriginalsTest.bytes(s);
    }

    private static ContextMenuEvent on(List<HttpRequestResponse> sel) {
        return V139OriginalsTest.fake(ContextMenuEvent.class, n -> switch (n) {
            case "selectedRequestResponses" -> sel;
            case "messageEditorRequestResponse" -> Optional.empty();
            case "toolType" -> ToolType.PROXY;
            default -> null;
        });
    }

    private static JMenuItem line(List<Component> menu, String text) {
        return menu.stream().map(JMenuItem.class::cast).filter(i -> text.equals(i.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("no \"" + text + "\" in " + menu.stream().map(c -> ((JMenuItem) c).getText()).toList()));
    }

    /** Lets the events of other threads through until {@code done}; the body of these tests is one long event. */
    static void until(String what, BooleanSupplier done) {
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        long end = System.currentTimeMillis() + 20_000;
        Timer t = new Timer(20, e -> {
            if (done.getAsBoolean() || System.currentTimeMillis() > end) {
                loop.exit();
            }
        });
        t.start();
        loop.enter();
        t.stop();
        assertTrue(done.getAsBoolean(), what);
    }

    @Test
    void theLinesAreShortVietnameseAndSayNothingTwice(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            CloneMenuProvider p = new CloneMenuProvider(() -> ui);
            assertTrue(p.provideMenuItems(on(List.of())).isEmpty());
            e.setDestination("Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > switch \"Giao hàng nhanh trong ngày\" > \"Thẻ quốc tế\"");
            for (List<HttpRequestResponse> sel : List.of(List.of(call("GET", "/api/x/1", 200)), List.of(call("GET", "/api/x/1", 0)),
                    List.of(call("GET", "/api/x/1", 200), call("POST", "/api/x/2", 0), call("PUT", "/api/x/3", 500)))) {
                reads.clear();
                List<Component> menu = p.provideMenuItems(on(sel));
                assertEquals(List.of(), reads, "the menu opens without reading a message");
                int w = 0;
                for (Component c : menu) {
                    JMenuItem i = assertInstanceOf(JMenuItem.class, c, "Burp may take menu items only");
                    String s = i.getText();
                    assertFalse(s.contains("theMyth") || s.contains(">") || s.contains("Giỏ hàng"), s);
                    assertFalse(s.toLowerCase(Locale.ROOT).matches(".*\\b(clone|message|messages|group|path|apply|dedup|new)\\b.*"), s);
                    assertTrue(s.length() <= 40, s);
                    Dimension d = i.getPreferredSize();
                    w = Math.max(w, d.width);
                    i.setSize(400, d.height);
                    i.paint(new BufferedImage(400, Math.max(1, d.height), BufferedImage.TYPE_INT_RGB).createGraphics());
                }
                assertTrue(w <= 460, "as wide as a menu, not as a branch: " + w);
                for (String s : List.of("Thêm vào nhánh đích", "Thêm vào nhánh đích, lọc như khi bắt", "Thêm vào nhánh khác...")) {
                    assertTrue(line(menu, s).isEnabled());
                }
                boolean any = sel.stream().anyMatch(HttpRequestResponse::hasResponse);
                for (String s : List.of("Thêm vào Danh sách đẩy", "Đưa sang Logger++...", "Đẩy lên server ngay...")) {
                    assertEquals(any, line(menu, s).isEnabled(), s);
                }
                assertEquals(any && sel.size() == 1, line(menu, "Thay cho API đang lỗi...").isEnabled());
                assertEquals(sel.size() == 1, line(menu, "Đánh dấu {id} trong đường dẫn...").isEnabled());
                assertTrue(menu.stream().anyMatch(c -> String.valueOf(c.getAccessibleContext().getAccessibleName()).equals(sel.size() + " request đang chọn")));
            }
        });
    }

    @Test
    void addingReadsTheMessagesAwayFromTheScreenAndSendsNothing(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            CloneMenuProvider p = new CloneMenuProvider(() -> ui);
            int before = e.groups().size();
            e.setDestination("Kho > Kệ 1");
            reads.clear();
            line(p.provideMenuItems(on(List.of(call("GET", "/api/stock/1", 200), call("POST", "/api/stock", 0)))), "Thêm vào nhánh đích").doClick();
            until("added", () -> e.groups().size() == before + 2 && BurpMenuAccess.message(ui).contains("Đã đưa 2 request vào Kệ 1"));
            assertFalse(reads.isEmpty());
            assertTrue(reads.stream().allMatch(t -> t.startsWith("JCrawl-")), reads.toString());
            assertTrue(e.groups().stream().skip(before).allMatch(g -> g.branch().equals("Kho > Kệ 1")));

            line(p.provideMenuItems(on(List.of(call("GET", "/api/stock/1", 200)))), "Thêm vào nhánh đích, lọc như khi bắt").doClick();
            until("filtered", () -> BurpMenuAccess.message(ui).contains("Đã xét 1 request"));
            assertTrue(BurpMenuAccess.message(ui).contains("thêm 0 API mới"), BurpMenuAccess.message(ui));
            assertEquals(before + 2, e.groups().size(), "it is there already");
            e.process(CloneMenuProvider.requests(List.of(call("GET", "/api/stock/1", 200))).get(0), "Proxy", true, e.activeBranch().id());
            assertEquals(before + 2, e.groups().size(), "the browser asks for it again: no second line");

            line(p.provideMenuItems(on(List.of(call("GET", "/api/stock/1", 200), call("GET", "/api/none", 0)))), "Thêm vào Danh sách đẩy").doClick();
            until("on the list", () -> ui.pushListSize() == 1);
            assertTrue(SwingUtilities.isEventDispatchThread());
        });
    }

    /** The 200 of Burp takes the place of the 400 of the API, the 400 stays in "Bản cũ", and it can be taken back. */
    @Test
    void aGoodAnswerOfBurpReplacesAnError(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Engine.Message bad = new Engine.Message(new themythofcrawl.model.Service("shop.test", 443, true),
                    "GET /api/bill/7 HTTP/1.1\r\nHost: shop.test\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1),
                    "HTTP/1.1 400 Bad\r\n\r\n{}".getBytes(StandardCharsets.ISO_8859_1), "https://shop.test/api/bill/7");
            ApiGroup g = e.process(bad, "Proxy", true, e.activeBranch().id());
            assertEquals(400, g.origStatus());
            HttpRequestResponse ok = call("GET", "/api/bill/7", 200);
            String hint = BurpMenuAccess.hint(line(new CloneMenuProvider(() -> ui).provideMenuItems(on(List.of(ok))), "Thay cho API đang lỗi..."));
            assertEquals("1 API đang lỗi", hint);
            boolean[] done = {false};
            BurpMenuAccess.replace(ui, g, CloneMenuProvider.originals(List.of(ok), "PROXY"), v -> done[0] = v);
            until("replaced", () -> done[0]);
            assertEquals(200, g.origStatus());
            assertTrue(new String(g.origResponse().bytes(), StandardCharsets.ISO_8859_1).contains("from"));
            assertEquals(1, g.versions().stream().filter(v -> !v.call()).count());
            assertEquals(400, g.versions().stream().filter(v -> !v.call()).findFirst().orElseThrow().exchange().status());
            assertEquals(AT.toInstant().toEpochMilli(), g.exchange().timeMs());
        });
    }
}
