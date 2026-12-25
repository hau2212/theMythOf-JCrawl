package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import themythofcrawl.core.ActivityLog.Event;
import themythofcrawl.core.ActivityLog.Kind;

/** V_16.21: the log keeps clicks and what happened to the APIs apart, in one order; every line has a kind in the user's words. */
class V1621LogTest {
    @BeforeEach
    @AfterEach
    void empty() {
        ActivityLog.clear();
    }

    private static List<String> texts(List<Event> l) {
        return l.stream().map(Event::text).filter(s -> s.startsWith("v1621 ")).toList();
    }

    @Test
    void oneOrderOutOfTwoLists() {
        Random rnd = new Random(7);
        List<String> want = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            String s = "v1621 " + i;
            want.add(s);
            Kind[] k = {Kind.UI, Kind.TAB, Kind.ENGINE, Kind.SEND, Kind.CONFIG};
            ActivityLog.add(k[rnd.nextInt(k.length)], s, "");
        }
        assertEquals(want, texts(ActivityLog.recent(ActivityLog.ALL)));
        assertEquals(want.subList(2990, 3000), texts(ActivityLog.recent(10)));
        long before = 0;
        for (Event e : ActivityLog.recent(ActivityLog.ALL)) {
            assertTrue(e.no() > before);
            before = e.no();
        }
        assertTrue(ActivityLog.recent(0).isEmpty());
        assertTrue(ActivityLog.recent(-5).isEmpty());
    }

    /** A long crawl does not push the clicks out, clicking does not push the crawl out. */
    @Test
    void neitherPushesTheOtherOut() {
        ActivityLog.add(Kind.UI, "v1621 first click", "");
        for (int i = 0; i < ActivityLog.MAX_OTHER + 50; i++) {
            ActivityLog.add(Kind.ENGINE, "v1621 e" + i, "");
        }
        List<String> l = texts(ActivityLog.recent(ActivityLog.ALL));
        assertEquals("v1621 first click", l.get(0));
        assertEquals("v1621 e50", l.get(1), "the oldest went");
        assertEquals(ActivityLog.MAX_OTHER + 1, l.size());
        for (int i = 0; i < ActivityLog.MAX + 20; i++) {
            ActivityLog.add(Kind.TAB, "v1621 c" + i, "");
        }
        l = texts(ActivityLog.recent(ActivityLog.ALL));
        assertEquals(ActivityLog.ALL, l.size());
        assertTrue(l.contains("v1621 e50"));
        assertFalse(l.contains("v1621 first click"));
        assertFalse(l.contains("v1621 c19"));
        assertTrue(l.contains("v1621 c20"));
    }

    @Test
    void aClickKeepsItsPlaceWhenItsTimeComesLater() {
        ActivityLog.add(Kind.UI, "Bấm: v1621 gửi [trang API]", "");
        ActivityLog.add(Kind.ENGINE, "v1621 giữa", "");
        ActivityLog.add(Kind.UI, "Bấm: v1621 khác", "");
        ActivityLog.timed("Bấm: v1621 gửi", 420);
        List<Event> l = ActivityLog.recent(ActivityLog.ALL).stream().filter(e -> e.text().contains("v1621")).toList();
        assertEquals("Bấm: v1621 gửi [trang API]", l.get(0).text());
        assertEquals(420, l.get(0).ms());
        assertEquals("v1621 giữa", l.get(1).text());
        assertEquals("Bấm: v1621 khác", l.get(2).text());
        assertEquals(Kind.SLOW, l.get(3).kind());
    }

    @Test
    void manyThreadsAtOnceLoseNothing() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        List<Thread> all = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            int me = t;
            Thread x = new Thread(() -> {
                try {
                    go.await();
                } catch (InterruptedException e) {
                    return;
                }
                for (int i = 0; i < 400; i++) {
                    ActivityLog.add(i % 2 == 0 ? Kind.UI : Kind.SEND, "v1621 " + me + "." + i, "", 0, me, "R" + me);
                    if (i % 40 == 0) {
                        ActivityLog.recent(ActivityLog.ALL);
                    }
                }
            }, "JCrawl-test-log-" + t);
            all.add(x);
            x.start();
        }
        go.countDown();
        for (Thread x : all) {
            x.join(20_000);
        }
        List<Event> l = ActivityLog.recent(ActivityLog.ALL).stream().filter(e -> e.text().startsWith("v1621 ")).toList();
        assertEquals(3200, l.size());
        for (int i = 1; i < l.size(); i++) {
            assertTrue(l.get(i).no() > l.get(i - 1).no());
        }
        for (int t = 0; t < 8; t++) {
            String me = "v1621 " + t + ".";
            List<String> mine = l.stream().map(Event::text).filter(s -> s.startsWith(me)).toList();
            assertEquals(400, mine.size());
            for (int i = 0; i < 400; i++) {
                assertEquals(me + i, mine.get(i));
            }
        }
        assertEquals(3, l.stream().filter(e -> e.text().equals("v1621 3.7")).findFirst().orElseThrow().api());
    }

    // ------------------------------------------------------------------ what a line is about
    @Test
    void everyLineHasTheRightKind() {
        kind(LogSort.CATCH, 5, "Bắt từ Proxy [Crawler]: GET /api/v1/cart, có 10 vai trò");
        kind(LogSort.CATCH, 5, "Bắt từ Proxy [Crawler]: GET /api/errors/loi, có 10 vai trò");
        kind(LogSort.CATCH, 5, "Vai trò B1 cũng gọi GET /api/v1/gửi");
        kind(LogSort.CATCH, null, "Bỏ qua GET https://shop.example/error.js (file tĩnh)");
        kind(LogSort.CATCH, null, "Bỏ qua POST https://shop.example/api/x (đã có API này)");
        kind(LogSort.CATCH, null, "Cho phép bắt lại 7 API đã bắt.");
        kind(LogSort.CATCH, 5, "Đã đặt API 5 (Giỏ hàng) làm bản gốc.");
        kind(LogSort.SEND, 5, "Gửi y nguyên API 5, bản 200 cũ vẫn được giữ.");
        kind(LogSort.SEND, 5, "Đổi ID: thay 12 thành 15 cho API 5 và gửi tới site.");
        kind(LogSort.SEND, null, "Bật gửi: bắt xong gửi luôn; xếp hàng 3 request chưa gửi.");
        kind(LogSort.SEND, null, "Chỉ crawl: chỉ ghi lại API, không gửi.");
        kind(LogSort.SEND, 5, "Dựng lại request của 10 vai trò đang bật.");
        kind(LogSort.SEND, 5, "Tạo trước: gọi API 4 POST /api/orders");
        kind(LogSort.SEND, 5, "Tạo trước: đã sinh giá trị mới cho các trường không được trùng (email, code, nonce...) của API 5 và gửi.");
        kind(LogSort.SEND, 5, "Đã đẩy 3 request sang Burp Repeater.");
        kind(LogSort.ERROR, null, "Gửi xong, 3 lỗi");
        kind(LogSort.SEND, null, "Gửi xong, 0 lỗi");
        kind(LogSort.ERROR, null, "Gửi xong, 10 lỗi");
        kind(LogSort.ERROR, null, "Gửi xong, 1.200 lỗi");
        kind(LogSort.SEND, null, "Gửi xong, không có lỗi");
        kind(LogSort.ERROR, null, "Lỗi gửi [POST /api/x]: timeout");
        kind(LogSort.ERROR, 5, "Đẩy Repeater lỗi (tab 3): java.lang.IllegalStateException");
        kind(LogSort.ERROR, null, "Không đọc được bản round đã lưu: x");
        kind(LogSort.ERROR, null, "Không lưu được danh sách thay đổi: x");
        kind(LogSort.ERROR, null, "Không đẩy được DELETE /api/x: chưa có token");
        kind(LogSort.ERROR, null, "Không xếp được lượt gửi muộn của request chờ duyệt H4: x");
        kind(LogSort.ERROR, null, "Danh sách đẩy: không lưu được danh-sach.json (x).");
        kind(LogSort.ERROR, null, "Chưa lưu được workspace (x). Dữ liệu vẫn ở trong bộ nhớ, JCrawl thử lại mỗi 2 giây.");
        kind(LogSort.ERROR, null, "Ngừng lưu workspace: x Những gì mới vẫn ở trong bộ nhớ, chưa mất.");
        kind(LogSort.ERROR, null, "Danh sách API: java.lang.NullPointerException");
        kind(LogSort.MOVE, null, "Nhánh đích của request mới: Lỗi thanh toán");
        kind(LogSort.MOVE, null, "Đổi tên nhánh 'Gửi' thành 'Bắt lại' (đổi theo cả nhánh con).");
        kind(LogSort.MOVE, null, "Đã xóa nhánh 'Lỗi'.");
        kind(LogSort.MOVE, null, "Đã xác nhận vị trí của 4 API.");
        kind(LogSort.SETTING, null, "Vai trò: thêm vai trò B3.");
        kind(LogSort.SETTING, null, "Đổi tên vai trò B1 thành B2, 40 API đã bắt đi theo tên mới.");
        kind(LogSort.SETTING, null, "Đã xóa quy tắc vai trò của nhánh 'Giỏ hàng'; 3 API cập nhật.");
        kind(LogSort.SETTING, 5, "Cách xử lý của API 5: Gửi y nguyên");
        kind(LogSort.SYSTEM, 5, "Đánh dấu lỗi: IDOR (vai trò B1), GET /api/orders/7");
        kind(LogSort.SYSTEM, 5, "Xóa 2 dấu lỗi");
        kind(LogSort.SYSTEM, 5, "Câu hỏi mới: Vì sao gửi bị lỗi?, GET /api/x");
        kind(LogSort.SYSTEM, 5, "Đã chép: 12. Lỗi > Gửi");
        kind(LogSort.SYSTEM, null, "Đang dùng workspace shop, 40 API, lưu ở /home/loi/gui");
        kind(LogSort.SYSTEM, null, "Lưu workspace trở lại bình thường.");
        kind(LogSort.SYSTEM, null, "Đã lên server API 4 DELETE /api/x");
        assertEquals(LogSort.SYSTEM, LogSort.of(null, null));
        assertEquals(LogSort.CATCH, LogSort.of("", 4));
    }

    private static void kind(LogSort want, Integer api, String text) {
        assertEquals(want, LogSort.of(text, api), text);
    }

    @Test
    void theKindOfAnEventComesFirst() {
        for (Kind k : Kind.values()) {
            LogSort s = LogSort.of(new Event(0, k, "Gửi xong", ""));
            assertEquals(switch (k) {
                case UI, TAB -> LogSort.CLICK;
                case SEND, ENGINE -> LogSort.SEND;
                case CAPTURE -> LogSort.CATCH;
                case CONFIG -> LogSort.SETTING;
                case ERROR, REPORT, STALL -> LogSort.ERROR;
                case SLOW -> LogSort.SYSTEM;
            }, s, k.name());
        }
        assertEquals(LogSort.ERROR, LogSort.of(new Event(0, Kind.SEND, "GET /api/x lỗi: timeout", "")));
    }

    // ------------------------------------------------------------------ numbers in it, secrets not in it
    @Test
    void numbersOfApisAndWorldsGoAlong() {
        int w = ActivityLog.world();
        ActivityLog.add(Kind.ENGINE, "v1621 a", "", 0, 7, "B1");
        ActivityLog.opened();
        ActivityLog.add(Kind.ENGINE, "v1621 b", "", 0, 7, null);
        List<Event> l = ActivityLog.recent(ActivityLog.ALL).stream().filter(e -> e.text().startsWith("v1621 ")).toList();
        assertEquals(List.of(w, w + 1), l.stream().map(Event::world).toList());
        assertEquals("B1", l.get(0).who());
        assertNull(l.get(1).who());
        assertTrue(ActivityLog.jsonl(50).contains("\"api\":7"));
    }

    @Test
    void nothingSecretGetsIn() {
        String token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.c2lnbmF0dXJl";
        for (String s : List.of("Authorization: Bearer " + token, "Cookie: SID=" + token, "token " + token, "/api/x?access_token=" + token + "&a=1", "{\"password\":\"" + token + "\"}")) {
            ActivityLog.add(Kind.ENGINE, "v1621 " + s, s);
        }
        for (Event e : ActivityLog.recent(ActivityLog.ALL)) {
            assertFalse(e.text().contains("eyJzdWIiOiJ0ZXN0In0"), e.text());
            assertFalse(e.detail().contains("eyJzdWIiOiJ0ZXN0In0"), e.detail());
        }
    }
}
