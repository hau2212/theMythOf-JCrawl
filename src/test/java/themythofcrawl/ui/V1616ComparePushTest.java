package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import javax.swing.JButton;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.model.Exchange;

/** V_16.16 Dự án > Đối chiếu: pushing, and what other parts of the window and Burp have to do with it. */
class V1616ComparePushTest extends ComparePageBase {
    @Test
    void pushedAndSeenInTheRound() throws Exception {
        press(first(Group.HISTORY));                          // a step that could be taken back before the push
        group(Group.PUSH);
        Entry a = w.must("POST", "/api/v1/coupons/apply"), b = w.must("GET", "/api/v1/notifications"), c = w.must("DELETE", "/api/v1/cart/items/4100"),
                d = w.must("POST", "/api/v1/orders/{id}/refund");
        assertTrue(CompareDialogs.stored(List.of(w.must("PATCH", "/admin/api/users/{id}/role"))).isEmpty(), "chưa có response thì không có gì để đẩy");
        int up = w.view().count(Group.PUSH);
        push(a, b, c, d);
        w.until(v -> v.count(Group.SAME) == 59);
        assertEquals(up - 4, w.view().count(Group.PUSH));
        assertEquals(4, w.posts.size(), w.posts.toString());
        assertEquals("Server xác nhận đủ 4 API vừa đẩy", w.said());
        assertFalse(CompareWorld.get(() -> p.undo.isEnabled()), "Sau khi đẩy không có nút hoàn tác");
    }

    @Test
    void pushedAndNotSeenYet() throws Exception {
        w.shows = false;
        group(Group.PUSH);
        Entry a = w.must("POST", "/api/v1/coupons/apply");
        push(a);
        w.until(v -> v.find(a.key()).sent() >= 0);
        Entry x = w.must("POST", "/api/v1/coupons/apply");
        assertEquals(Group.PUSH, x.group());
        assertEquals(20, w.view().todo(), "chờ server không phải việc của người dùng");
        w.act(() -> p.table.pick(x.key()));
        assertTrue(CompareWorld.get(() -> p.side.buttons.stream().noneMatch(o -> o.getText().startsWith("Đẩy"))), "không mời đẩy lại khi còn chờ");
        // read again and again: it says so, and a second push is the choice of the user
        w.until(v -> v.find(a.key()).sent() >= themythofcrawl.core.PushMemory.LONG);
        w.act(() -> p.table.pick(a.key()));
        assertEquals("Đẩy lại lên server", CompareWorld.get(() -> p.side.buttons.get(0).getText()));
        assertEquals(1, w.posts.size());
    }

    @Test
    void aPushThatIsStopped() throws Exception {
        java.util.concurrent.CountDownLatch at = new java.util.concurrent.CountDownLatch(1), go = new java.util.concurrent.CountDownLatch(1);
        w.beforePost = () -> {
            at.countDown();
            try {
                go.await(10, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        group(Group.PUSH);
        Entry a = w.must("POST", "/api/v1/coupons/apply"), b = w.must("GET", "/api/v1/notifications"), c = w.must("DELETE", "/api/v1/cart/items/4100");
        Map<Entry, LoggerExportDialog.Row> rows = CompareDialogs.stored(List.of(a, b, c));
        FakeTracking.edt(() -> p.send(new CompareDialogs.Push(rows, List.of(), false)));
        assertTrue(at.await(10, java.util.concurrent.TimeUnit.SECONDS));
        FakeTracking.edt(() -> {
            assertTrue(p.bottom.wanted(p.stop));
            assertFalse(p.hosts.isEnabled());
            assertFalse(p.readNew.isEnabled());
            p.table.tickAll();
            assertTrue(p.table.ticked().isEmpty(), "không tích được khi đang chạy");
            assertTrue(p.side.buttons.stream().noneMatch(JButton::isEnabled));
            p.stop.doClick(0);
            assertFalse(p.stop.isEnabled());
        });
        go.countDown();
        w.until(v -> v.count(Group.SAME) == 56);
        assertEquals(1, w.posts.size(), "API đang đẩy dở thì xong, các API sau không đẩy");
        assertEquals(4, w.view().count(Group.PUSH));
        assertFalse(CompareWorld.get(() -> p.bottom.wanted(p.stop)));
    }

    @Test
    void newRequestsWaitForTheUser() throws Exception {
        w.past("14:30", "GET", CompareWorld.A, "/api/v1/gift-cards", 200, "An");
        CompareWorld.get(() -> {
            w.t.ui.burpHistory.soon();
            return null;
        });
        w.until(v -> v.later() == 1);
        assertEquals("10/5/5/1/55 0 0", w.counts(), "bảng không tự nhảy khi đang làm");
        assertEquals("Đọc phần mới (1 API)", CompareWorld.get(() -> p.readNew.getText()));
        press(p.readNew);
        assertEquals("11/5/5/1/55 0 0", w.counts());
        assertEquals("Có thêm 1 API", w.said());
        assertEquals("Đọc phần mới", CompareWorld.get(() -> p.readNew.getText()));
    }

    @Test
    void fromBurpsMenu() throws Exception {
        for (Object[] c : new Object[][] {{"GET", "/api/v1/wishlist", Group.SERVER}, {"PUT", "/api/v1/orders/4100", Group.HISTORY}, {"GET", "/api/v1/cart", Group.SAME},
                {"GET", "/api/v1/products/tui-vai", Group.UNSURE}, {"POST", "/api/v1/coupons/apply?x=1", Group.PUSH}}) {
            String m = (String) c[0], path = (String) c[1];
            w.act(() -> p.search.setText("abc"));
            w.act(() -> p.reveal(CompareWorld.on(CompareWorld.A), m, path, CompareWorld.ask(m, CompareWorld.A, path, "An", null)));
            assertEquals(c[2], CompareWorld.get(() -> p.table.group()), path);
            Entry x = CompareWorld.get(() -> p.table.current());
            assertTrue(path.startsWith(x.template().substring(0, x.template().indexOf('{') < 0 ? x.template().length() : x.template().indexOf('{'))), x.toString());
            assertEquals("", CompareWorld.get(() -> p.search.getText()));
        }
        w.act(() -> p.reveal(CompareWorld.on("sso.example.test"), "POST", "/oauth/token", CompareWorld.ask("POST", "sso.example.test", "/oauth/token", "", null)));
        assertEquals("Host sso.example.test chưa được chọn để đối chiếu", w.said());
    }

    @Test
    void anotherWorkspaceStartsClean() throws Exception {
        press(first(Group.HISTORY));
        assertTrue(CompareWorld.get(() -> p.undo.isEnabled()));
        w.act(() -> p.search.setText("cart"));
        w.act(() -> w.t.ui.openWorkspace(w.t.ui.workspaces.create("p", "hai")));
        View v = w.idle();
        assertNotNull(v);
        assertEquals(0, v.lines(), "workspace mới chưa có API nào");
        assertFalse(CompareWorld.get(() -> p.undo.isEnabled()));
        assertEquals("", CompareWorld.get(() -> p.search.getText()));
        assertFalse(v.chosen(), "host của workspace cũ không theo sang");
    }

    @Test
    void whatIsNotKnownIsNotANumber() throws Exception {
        w.t.down = true;
        w.act(() -> w.t.ui.tracking.setConfig(FakeTracking.cfg("9")));
        w.t.settle();
        View v = w.idle();
        assertFalse(v.server());
        assertEquals("Có trên server, chưa có trong extension: chưa biết", CompareWorld.get(() -> p.cards.card(Group.SERVER).getAccessibleContext().getAccessibleName()));
        assertEquals("Có trong extension, chưa lên server: chưa biết", CompareWorld.get(() -> p.cards.card(Group.PUSH).getAccessibleContext().getAccessibleName()),
                "chưa đọc được round thì không nói là API chưa lên");
        assertEquals(0, v.count(Group.PUSH));
    }

    @Test
    void theInboxSaysTheSame() throws Exception {
        w.t.fetch();
        w.idle();
        w.act(() -> w.t.ui.inbox.recount(true));
        assertEquals("Đối chiếu (21)", CompareWorld.get(() -> w.t.ui.shell.titleOf(p.panel)));
    }

    @Test
    void theExchangeThatIsPushedIsTheStoredOne() throws Exception {
        Entry x = w.must("POST", "/api/v1/orders/{id}/refund");
        Exchange e = x.line().exchangeToPush();
        assertEquals(403, e.status());
        group(Group.PUSH);
        assertEquals("403, " + CompareLine.when(e.timeMs()), CompareWorld.get(() -> {
            p.table.pick(x.key());
            return p.table.table.getValueAt(p.table.table.getSelectedRow(), CompareTable.FIRST + 2).toString();
        }));
    }
}
