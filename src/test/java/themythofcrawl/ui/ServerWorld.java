package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import themythofcrawl.app.Engine;

/** A made-up shop: what the extension has, and round 3 of a server in memory that differs from it in every way the page tells of. */
final class ServerWorld implements AutoCloseable {
    static final String HOST = "shop.example.test", ADMIN = "admin.example.test";
    final FakeTracking t = new FakeTracking();
    private int lines;

    /** One API of the extension; {@code name} null = the round does not have it. */
    void api(String branch, String method, String path, int status, String name, String owner, int there) {
        ListWorld.cap(t.engine, branch, method, path, status);
        if (name != null) {
            line(method, "https://" + HOST + path, name, owner, there);
        }
    }

    Map<String, Object> line(String method, String url, String name, String owner, int code) {
        Map<String, Object> m = V117ServerTest.line("s" + ++lines, "3", method, url, code, lines % 3 == 0 ? "binh" : "an", name, 1);
        m.put("time", "2026-12-24 0" + (1 + lines / 20) + ":" + (10 + lines % 40) + ":05");
        m.put("note", "");
        m.put("owner", owner);
        t.put("3", m);
        return m;
    }

    ServerWorld open(Path dir) throws Exception {
        t.open(dir, "3");
        Engine e = t.engine;
        ListWorld.ready(e);
        String cart = ListWorld.CART, order = ListWorld.ORDER, prod = ListWorld.PROD, user = ListWorld.USER;
        api(cart, "POST", "/api/v1/coupons/apply", 200, null, "", 0);
        api(user, "GET", "/api/v1/notifications", 200, null, "", 0);
        api(order, "POST", "/api/v1/orders/88/cancel", 200, "", "Bình", 200);
        api(order, "GET", "/api/v1/orders/88", 200, "Đơn đã mua: chi tiết", "An", 200);
        api(user, "GET", "/api/v1/users/12", 200, "Người dùng: xem hồ sơ", "Bình", 403);
        api(user, "PATCH", "/api/v1/users/12/role", 200, "", "", 200);
        api(user, "GET", "/api/v1/admin/stats", 200, "", "An", 200);
        api(user, "GET", "/api/v1/admin/audit-log", 200, "", "An", 200);
        api(prod, "POST", "/api/v1/export/report", 200, "", "Bình", 200);
        api(cart, "GET", "/api/v1/payments/cards", 200, "", "Bình", 200);
        api(cart, "POST", "/api/v1/payments/cards", 200, "", "Bình", 200);
        api(cart, "GET", "/api/v1/cart", 200, cart, "An", 200);
        api(cart, "POST", "/api/v1/cart/items", 200, cart, "An", 200);
        api(prod, "GET", "/api/v1/products", 200, prod, "", 200);
        api(prod, "GET", "/api/v1/products/41", 200, "Sản phẩm: chi tiết", "Bình", 200);
        line("GET", "https://" + ADMIN + "/internal/health", "Kiểm tra máy chủ", "", 200);
        line("POST", "https://" + HOST + "/api/v1/payments/refund", "", "Bình", 200).put("vulnerable", true);
        e.awaitCaptures();
        e.flush();
        FakeTracking.edt(() -> t.ui.compare.shownBy(() -> true));
        fetch();
        FakeTracking.edt(() -> t.ui.selectTab(page().panel));
        idle();
        return this;
    }

    /** {@code n} more lines on the server, all of them in the extension. */
    ServerWorld large(int n) throws Exception {
        List<Engine.Message> ms = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String p = "/api/v2/" + ListWorld.word(i % 40) + "/" + ListWorld.word(i) + (i % 5 == 0 ? "/" + (i + 7) : "");
            ms.add(ListWorld.msg(i % 3 == 0 ? "POST" : "GET", p, 200));
            line(i % 3 == 0 ? "POST" : "GET", "https://" + HOST + p, i % 4 == 0 ? "" : "Khu " + i % 60, i % 2 == 0 ? "An" : "Bình", 200);
        }
        t.engine.submitManual(ms, false, t.engine.findOrCreateBranch("Khu lớn", false).id());
        t.engine.awaitCaptures();
        t.engine.flush();
        fetch();
        return this;
    }

    void fetch() throws Exception {
        t.fetch();
        compare();
        FakeTracking.edt(() -> page().reload());
        idle();
    }

    /** The three places compared, as they are when the window is on the screen. */
    void compare() throws Exception {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        FakeTracking.edt(() -> t.ui.compare.look(v -> done.countDown()));
        if (!done.await(20, java.util.concurrent.TimeUnit.SECONDS)) {
            throw new IllegalStateException("never compared");
        }
    }

    ServerPage page() {
        return t.ui.server;
    }

    void act(Runnable r) throws Exception {
        FakeTracking.edt(r);
        idle();
    }

    /** The page and what it asks others for have nothing left to do. */
    void idle() throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        for (int quiet = 0; quiet < 3;) {
            t.settle();
            boolean[] busy = new boolean[1];
            FakeTracking.edt(() -> {
                boolean writes = t.ui.tracking.writes.running() != null || t.ui.tracking.reading() != null;
                if (page().idle() && page().isStale() && !page().panel.isShowing() && !writes) {
                    page().reload();                                     // what a page on the screen does by itself
                }
                busy[0] = !page().idle() || writes;
            });
            busy[0] |= Thread.getAllStackTraces().keySet().stream().anyMatch(x -> x.isAlive() && List.of("JCrawl-server", "JCrawl-compare", "JCrawl-dialog", "JCrawl-export").stream().anyMatch(x.getName()::startsWith)
                    && x.getState() != Thread.State.WAITING && x.getState() != Thread.State.TIMED_WAITING);
            quiet = busy[0] ? 0 : quiet + 1;
            if (System.currentTimeMillis() > end) {
                throw new IllegalStateException("the page is never done");
            }
            Thread.sleep(12);
        }
    }

    /** Selects one line by its path. */
    void pick(String path) throws Exception {
        act(() -> page().table.pick(id(path)));
    }

    String id(String path) {
        return page().facts().rows.stream().filter(r -> r.path().equals(path)).findFirst().orElseThrow().id();
    }

    @Override
    public void close() throws Exception {
        t.close();
    }
}
