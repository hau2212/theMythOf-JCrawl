package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Config;
import themythofcrawl.core.IdSwap;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.Service;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Workspaces;

/** V_16.21 (S16): the window "Đổi ID rồi gửi". */
@ExtendWith(NoHiddenErrors.class)
class V1621SwapIdFormTest {
    @TempDir
    Path dir;

    static final Service SVC = new Service("shop.test", 443, true);

    static final class World implements AutoCloseable {
        final V1621RoleTokenTest.Site site = new V1621RoleTokenTest.Site();
        final Engine e = new Engine(site, Prefs.memory(), RoleRules.INSTANCE);
        final MainPanel ui;

        World(Path dir) throws Exception {
            e.open(new MemoryStorage());
            Config c = e.config().copy();
            c.captureEnabled = true;
            c.apiRegex = "";
            c.autoSend = false;
            c.confirmNewApis = false;
            c.sendProfile = Config.SendProfile.CUSTOM;
            c.sendDelayMs = 0;
            c.sendJitterPct = 0;
            e.applyConfig(c);
            e.roles().setAll(List.of(role("Admin"), role("NhanVien"), role("Khach")));
            e.saveRoles();
            site.good.addAll(List.of("Admin", "NhanVien", "CRAWL"));
            Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
            ws.setRoot(dir);
            MainPanel[] p = {null};
            act(() -> p[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "swap"));
            ui = p[0];
        }

        static Role role(String name) {
            return new Role(name, true, List.of(HeaderRule.of("Authorization", "Bearer " + name, "REPLACE")));
        }

        void act(Runnable r) throws Exception {
            FakeTracking.edt(r::run);
        }

        <T> T get(Supplier<T> s) throws Exception {
            List<T> l = new ArrayList<>();
            act(() -> l.add(s.get()));
            return l.get(0);
        }

        ApiGroup cap(String method, String path, String body, String answer) {
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            byte[] req = (method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer CRAWL\r\n" + (b.length == 0 ? "" : "Content-Type: application/json\r\nContent-Length: " + b.length + "\r\n") + "\r\n" + body)
                    .getBytes(StandardCharsets.UTF_8);
            byte[] resp = ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n" + answer).getBytes(StandardCharsets.UTF_8);
            ApiGroup g = e.process(new Engine.Message(SVC, req, resp, "https://shop.test" + path), "Proxy", true, e.activeBranch().id());
            assertNotNull(g, () -> path + ": " + e.lastSkipReason());
            return g;
        }

        void lists() {
            cap("GET", "/shops", "", "[{\"id\":3},{\"id\":4}]");
            cap("GET", "/shops/3/products", "", "[{\"id\":41},{\"id\":42},{\"id\":43}]");
        }

        SwapIdForm form(ApiGroup g) throws Exception {
            return get(() -> new SwapIdForm(ui, g, e.defaultTargets(g, true), null));
        }

        List<String> sent(int n) throws Exception {
            for (long end = System.currentTimeMillis() + 10_000; site.sent.size() < n && System.currentTimeMillis() < end; Thread.sleep(3)) {
                // on its way
            }
            V70MultiRoleTeamTest.waitSends(e);
            return site.sent.stream().map(s -> s.substring(0, s.indexOf(" HTTP")) + " " + s.replaceAll("(?s).*Authorization: Bearer (\\w+).*", "$1")).sorted().toList();
        }

        @Override
        public void close() throws Exception {
            act(ui::dispose);
            e.close();
        }
    }

    @BeforeEach
    @AfterEach
    void askAgain() {
        SiteSend.askAgain();
        SiteSend.asker = p -> SiteSend.Answer.CANCEL;
    }

    @Test
    void itBeginsWithTheRightIdAndTheNextOneOfItsKind() throws Exception {
        try (World w = new World(dir)) {
            w.lists();
            ApiGroup g = w.cap("PUT", "/shops/3/products/41?tab=1", "{\"id\":41,\"shopId\":3,\"qty\":41}", "{}");
            SwapIdForm f = w.form(g);
            assertEquals("41", f.main().value());
            assertEquals(2, f.old.getItemCount(), "the product and the shop");
            assertEquals(List.of("43", "42"), f.pool.ids());
            assertEquals("43", f.id());
            assertEquals("43", f.pool.current());
            assertEquals("PUT /shops/3/products/43?tab=1\nBody đổi ở id", f.out.getText());
            assertEquals("Gửi 4 request", f.go.getText());
            assertFalse(f.add.isVisible(), "it is in the pool already");
            assertTrue(f.about.getText().contains("vẫn giữ ID 41"), f.about.getText());
            assertEquals(List.of("id trong body"), f.also.items().stream().map(TickLine.Item::name).toList());

            w.act(() -> f.also.box(f.also.items().get(0).id()).doClick(0));
            assertEquals("PUT /shops/3/products/43?tab=1", f.out.getText());
            w.act(() -> f.old.setSelectedIndex(1));
            assertEquals("3", f.main().value());
            assertEquals(List.of("4"), f.pool.ids(), "another shop, no product");
            assertEquals("PUT /shops/4/products/41?tab=1\nBody đổi ở shopId", f.out.getText());
            assertTrue(w.site.sent.isEmpty());
        }
    }

    @Test
    void onceOnlyLeavesTheApiAlone() throws Exception {
        try (World w = new World(dir)) {
            w.lists();
            ApiGroup g = w.cap("PUT", "/shops/3/products/41", "{\"id\":41}", "{}");
            SwapIdForm f = w.form(g);
            w.act(() -> {
                f.pool.pick("42");
                f.who.flip("Khach");
                f.who.flip(SendForm.CRAWL);
            });
            assertEquals("42", f.id());
            assertEquals("Gửi 2 request", f.go.getText());
            w.act(() -> f.go.doClick(0));
            assertEquals(List.of("PUT /shops/3/products/42 Admin", "PUT /shops/3/products/42 NhanVien"), w.sent(2));
            assertEquals("Đã xếp hàng gửi 2 request với ID 42", w.ui.toastPane.lastMessage());
            assertEquals("/shops/3/products/41", g.path());
            assertTrue(w.site.sent.stream().allMatch(s -> s.endsWith("{\"id\":42}")));
        }
    }

    @Test
    void fromNowOnTheApiUsesIt() throws Exception {
        try (World w = new World(dir)) {
            w.lists();
            ApiGroup g = w.cap("GET", "/shops/3/products/41", "", "{}");
            SwapIdForm f = w.form(g);
            w.act(() -> {
                f.keep.setSelectedIndex(1, true);
                f.fresh.setText("  abc/9 ");
            });
            assertNull(f.pool.current(), "typed: no line of the pool");
            assertTrue(f.add.isVisible());
            assertTrue(f.about.getText().contains("Từ giờ API này dùng ID mới"), f.about.getText());
            assertEquals("GET /shops/3/products/abc%2F9", f.out.getText());
            w.act(() -> f.go.doClick(0));
            w.sent(4);
            assertEquals("/shops/3/products/abc%2F9", g.path());
            assertEquals(200, g.origStatus(), "the captured 200 stays");
            assertTrue(w.e.actionEngine().getAllResourceLiveIds().get("/shops/{id}/products").contains("abc/9"));
        }
    }

    @Test
    void whatCannotBeSentSaysWhy() throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.cap("DELETE", "/shops/3/products/41", "", "{}");
            SwapIdForm f = w.form(g);
            assertFalse(f.go.isEnabled());
            assertEquals("Gõ ID mới vào ô ở trên.", f.about.getText());
            assertEquals("DELETE /shops/3/products/41", f.out.getText());
            w.act(() -> f.fresh.setText("41"));
            assertFalse(f.go.isEnabled());
            assertEquals("Request đang dùng đúng ID này rồi.", f.about.getText());
            w.act(() -> f.fresh.setText("50"));
            assertTrue(f.go.isEnabled());
            assertTrue(f.about.getText().contains("người gửi sau sẽ nhận 404"), f.about.getText());
            assertTrue(f.each.getParent().isVisible());
            w.act(() -> List.of(SendForm.CRAWL, "Admin", "Khach").forEach(x -> f.who.flip(x)));
            assertFalse(f.about.getText().contains("404"), "one sender: " + f.about.getText());
            assertFalse(f.each.getParent().isVisible());
            w.act(() -> f.who.flip("NhanVien"));
            assertEquals("Chưa chọn ai để gửi.", f.about.getText());
            assertFalse(f.go.isEnabled());
            w.act(f::done);
            w.e.actionEngine().markConsumed("/shops/{id}/products", "50");
            w.act(() -> f.who.flip("NhanVien"));
            assertTrue(f.about.getText().startsWith("ID 50 đã bị xóa"), f.about.getText());
            assertTrue(w.site.sent.isEmpty());
        }
    }

    @Test
    void whatWasTypedStaysWhenAnotherIdIsToGo() throws Exception {
        try (World w = new World(dir)) {
            w.lists();
            SwapIdForm f = w.form(w.cap("GET", "/shops/3/products/41", "", "{}"));
            w.act(() -> f.fresh.setText("77"));
            w.act(() -> f.old.setSelectedIndex(1));
            assertEquals("77", f.id());
            assertEquals("GET /shops/77/products/41", f.out.getText());
            w.act(() -> f.pool.pick("4"));
            assertEquals("4", f.id());
            w.act(() -> f.old.setSelectedIndex(0));
            assertEquals("43", f.id(), "a shop is no product: the pool of products again");
            w.act(() -> f.fresh.setText("42"));
            assertEquals("42", f.pool.current(), "typed what is in the pool");
        }
    }

    @Test
    void theMenuSaysWhenThereIsNothingToChange() throws Exception {
        try (World w = new World(dir)) {
            w.lists();
            ApiGroup list = w.cap("GET", "/news", "", "[]"), one = w.cap("DELETE", "/shops/3/products/41", "", "{}"), make = w.cap("POST", "/orders", "{\"productId\":41}", "{\"id\":9}");
            w.act(() -> {
                ClusterMenu m = ClusterMenu.popup();
                ActionMenus.ids(m, w.ui, list, null, null);
                assertFalse(item(m, "Đổi ID rồi gửi...").isEnabled());
                assertFalse(item(m, "Gửi với ID kế tiếp").isEnabled());
                ClusterMenu n = ClusterMenu.popup();
                ActionMenus.ids(n, w.ui, one, null, null);
                assertTrue(item(n, "Đổi ID rồi gửi...").isEnabled());
                assertTrue(item(n, "Gửi với ID kế tiếp").isEnabled());
                ClusterMenu o = ClusterMenu.popup();
                ActionMenus.ids(o, w.ui, make, null, null);
                assertTrue(item(o, "Đổi ID rồi gửi...").isEnabled(), "another product, if one wants");
                assertFalse(item(o, "Gửi với ID kế tiếp").isEnabled());
                assertEquals("ID 41, đã dùng", ActionMenus.idWords(w.e, one));
                assertEquals("Không có ID trong request", ActionMenus.idWords(w.e, list));
                assertEquals("Không tác động lên ID nào, trong request có 41", ActionMenus.idWords(w.e, make));
                SwapIdForm.open(w.ui, list, List.of(), null);
                assertEquals("Request này không có ID nào để đổi", w.ui.toastPane.lastMessage());
            });
        }
    }

    private static javax.swing.JMenuItem item(ClusterMenu m, String text) {
        for (java.awt.Component c : m.menu().getComponents()) {
            if (c instanceof javax.swing.JMenuItem i && i.getText() != null && i.getText().contains(text)) {
                return i;
            }
        }
        throw new AssertionError(text + " not in " + V1615MenuTest.words(m.menu()));
    }

    @Test
    @Speed
    void everyIdOfABigRequestIsOfferedOnce() throws Exception {
        StringBuilder b = new StringBuilder("{\"orderId\":78,\"rows\":[");
        for (int i = 0; i < 60_000; i++) {
            b.append(i == 0 ? "" : ",").append("{\"productId\":").append(1000 + i % 50).append(",\"shopId\":").append(3).append('}');
        }
        String body = b.append("]}").toString();
        try (World w = new World(dir)) {
            ApiGroup g = w.cap("POST", "/shops/3/orders/update", body, "{}");
            long t = System.nanoTime();
            SwapIdForm f = w.form(g);
            assertTrue(System.nanoTime() - t < 4_000_000_000L, (System.nanoTime() - t) / 1_000_000 + " ms");
            assertEquals(40, f.old.getItemCount());
            assertEquals("3", f.main().value());
            assertEquals(40, f.also.items().size());
            assertTrue(f.out.getText().length() < 500);
        }
    }

    /** Whatever is pressed: the button is on only when something other than now would go out, and that is exactly what the words above it say. */
    @Test
    void whateverIsPressedTheWordsAreTrue() throws Exception {
        try (World w = new World(dir)) {
            w.lists();
            AtomicInteger went = new AtomicInteger();
            ApiGroup[] all = {w.cap("PUT", "/shops/3/products/41?x=41", "{\"id\":41,\"shopId\":3,\"ownerId\":41,\"uuid\":\"41\"}", "{}"), w.cap("DELETE", "/shops/4", "", "{}"),
                    w.cap("POST", "/carts/cancel", "{\"cartId\":\"c-77aa\",\"userId\":5}", "{}")};
            for (long seed = 0; seed < Integer.getInteger("seeds", 60); seed++) {
                Random r = new Random(seed);
                ApiGroup g = all[r.nextInt(all.length)];
                SwapIdForm f = w.form(g);
                for (int i = 0; i < 12; i++) {
                    long at = seed;
                    w.act(() -> {
                        switch (r.nextInt(6)) {
                            case 0 -> f.old.setSelectedIndex(r.nextInt(f.old.getItemCount()));
                            case 1 -> f.fresh.setText(List.of("", "3", "41", "zz 9", "ID-1", " 43").get(r.nextInt(6)));
                            case 2 -> {
                                if (!f.pool.ids().isEmpty()) {
                                    f.pool.pick(f.pool.ids().get(r.nextInt(f.pool.ids().size())));
                                }
                            }
                            case 3 -> f.who.flip(List.of(SendForm.CRAWL, "Admin", "Khach").get(r.nextInt(3)));
                            case 4 -> f.keep.setSelectedIndex(r.nextInt(2), true);
                            default -> {
                                if (!f.also.items().isEmpty()) {
                                    f.also.box(f.also.items().get(r.nextInt(f.also.items().size())).id()).doClick(0);
                                }
                            }
                        }
                        assertEquals(!f.id().isEmpty() && !f.id().equals(f.main().value()) && !f.chosen().isEmpty(), f.go.isEnabled(), "seed " + at);
                        assertEquals(f.id().isEmpty() ? null : f.id(), f.pool.current() == null ? f.id().isEmpty() ? null : f.id() : f.pool.current(), "seed " + at);
                        assertFalse(f.about.getText().isBlank());
                    });
                }
                if (f.go.isEnabled() && f.keep.selectedIndex() == 0) {
                    String line = f.out.getText().split("\n")[0], path = g.path();
                    int n = f.chosen().size();
                    Set<String> names = new java.util.TreeSet<>(f.chosen().stream().map(x -> x.original() ? "CRAWL" : x.roleKey()).toList());
                    w.site.sent.clear();
                    w.act(() -> f.go.doClick(0));
                    assertEquals(names.stream().map(x -> line + " " + x).toList(), w.sent(n), "seed " + seed);
                    assertEquals(path, g.path());
                    went.incrementAndGet();
                }
            }
            assertTrue(went.get() > 5, went + " sent");
        }
    }

    @Test
    void placesInWords() {
        IdSwap s = IdSwap.read("PUT /5/shops/3?order_id=9 HTTP/1.1\r\n\r\n{\"id\":7,\"x\":{\"id\":7}}".getBytes(StandardCharsets.UTF_8), ActionEngine::normalizePathTemplate);
        assertEquals(List.of("đoạn đầu của đường dẫn", "sau shops trên đường dẫn", "order_id trên đường dẫn, sau dấu hỏi", "id trong body", "id trong body, lần thứ 2"),
                s.places().stream().map(SwapIdForm::where).toList());
    }
}
