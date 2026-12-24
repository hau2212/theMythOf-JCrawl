package themythofcrawl.ui;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.app.Engine;
import themythofcrawl.app.HistorySite;
import themythofcrawl.core.Config;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.Decisions.Since;
import themythofcrawl.core.Json;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.model.Service;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.TrackingClient;

/**
 * The made-up project of docs/mockups/giao_dien/doi_chieu as Burp's history (100 hosts), a workspace and round 3 of a server in
 * memory, with the real window on it. Nothing leaves this process.
 */
final class CompareWorld implements AutoCloseable {
    static final String A = "api.example.test", W = "shop.example.test", D = "admin.example.test";
    static final String CART = "Cửa hàng > Giỏ hàng", PAY = "Cửa hàng > Thanh toán", ORDER = "Tài khoản > Đơn đã mua", USER = "Tài khoản > Hồ sơ", PROD = "Cửa hàng > Sản phẩm",
            ADMIN = "Quản trị > Người dùng", REP = "Quản trị > Báo cáo", NOTI = "Tài khoản > Thông báo";
    static final List<String> SPECIAL = List.of(W, A, D, "m.example.test", "pay.example.test", "files.example.test", "search.example.test", "chat.example.test", "stg-api.example.test",
            "report.example.test", "sso.example.test", "maps.partner-demo.test", "track.ads-demo.test");

    final HistorySite site = new HistorySite();
    final FakeTracking t = new FakeTracking();
    /** Every document written to the server, as method and path. */
    final List<String> posts = Collections.synchronizedList(new ArrayList<>());
    /** False = the server takes it and does not show it in the round. */
    volatile boolean shows = true;
    volatile Runnable beforePost = () -> { };
    private int lines;

    static long at(String hhmm) {
        return LocalDate.now().atTime(LocalTime.parse(hhmm)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    static Service on(String host) {
        return new Service(host, 443, true);
    }

    static byte[] ask(String method, String host, String path, String who, String body) {
        Map<String, String> h = who.equals("An") ? Map.of("Authorization", "Bearer an-synthetic") : who.equals("Bình") ? Map.of("Authorization", "Bearer binh-synthetic") : Map.of();
        return HistorySite.ask(method, host, path, h, body != null ? body : "GET".equals(method) || "OPTIONS".equals(method) || "HEAD".equals(method) ? null : "{\"a\":1}");
    }

    int past(String time, String method, String host, String path, int status, String who) {
        return past(time, method, host, path, status, who, null);
    }

    int past(String time, String method, String host, String path, int status, String who, String body) {
        return site.add(at(time), host, ask(method, host, path, who, body), reply(path, status));
    }

    /** What a site would say: the ID or the name of the address is in it. */
    static byte[] reply(String path, int status) {
        if (status == 0) {
            return null;
        }
        if (status >= 400) {
            return HistorySite.answer(status, "{\"error\":\"" + (status == 403 ? "forbidden" : "invalid") + "\",\"code\":" + status + "}");
        }
        String[] s = path.replaceAll("\\?.*", "").split("/");
        String id = java.util.Arrays.stream(s).filter(x -> x.matches("\\d+")).reduce((a, b) -> b).orElse(null), last = s[s.length - 1];
        return HistorySite.answer(status, id != null ? "{\"id\":" + id + ",\"state\":\"ok\",\"total\":12,\"updatedAt\":\"2026-12-20\"}"
                : path.contains("/products/") ? "{\"slug\":\"" + last + "\",\"name\":\"" + last.toUpperCase() + "\",\"price\":" + 1000 * last.length() + ",\"stock\":3}"
                : "{\"items\":[],\"kind\":\"" + last + "\"}");
    }

    private final Map<String, List<Engine.Message>> here = new LinkedHashMap<>();

    /** In the workspace, status 0 = no reply yet. */
    void here(String branch, String method, String host, String path, int status, String body) {
        here.computeIfAbsent(branch, k -> new ArrayList<>()).add(new Engine.Message(on(host), ask(method, host, path, "An", body), reply(path, status),
                "https://" + host + path));
    }

    Map<String, Object> line(String method, String host, String path, String name, String user, int status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "s" + ++lines);
        m.put("method", method);
        m.put("url", "https://" + host + path);
        m.put("status_code", String.valueOf(status));
        m.put("round", "3");
        m.put("user", user);
        m.put("status", "Todo");
        m.put("name", name);
        m.put("es_requests_len", 1);
        return m;
    }

    void server(String method, String host, String path, String name, String user) {
        t.put("3", line(method, host, path, name, user, 200));
    }

    /** One API in the places that are asked for; {@code vars} real values where the path has {id}. */
    private void api(String m, String host, String p, int past, String branch, String name, String who) {
        for (int i = 0; i < past; i++) {
            past("13:" + (10 + i), m, host, p.replace("{id}", String.valueOf(4100 + i)), 200, i % 2 == 0 ? "An" : "Bình");
        }
        if (branch != null) {
            here(branch, m, host, p.replace("{id}", "4100"), 200, null);
        }
        if (name != null) {
            server(m, host, p.replace("{id}", "4100"), name, who);
        }
    }

    CompareWorld open(Path dir) throws Exception {
        build();
        site.scope = u -> SPECIAL.subList(0, 6).stream().anyMatch(h -> u.startsWith("https://" + h + "/"));
        t.site = site;
        t.open(dir, "3");
        Config c = t.engine.config().copy();
        c.autoSend = false;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.ignoreOptionsHead = false;
        c.apiRegexEnabled = false;
        t.engine.applyConfig(c);
        t.engine.roles().add(role("An", "Bearer an-synthetic"));
        t.engine.roles().add(role("Bình", "Bearer binh-synthetic"));
        here.forEach((branch, ms) -> t.engine.submitManual(ms, false, t.engine.findOrCreateBranch(branch, false).id()));
        t.engine.awaitCaptures();
        t.engine.sameApi().settleNow();
        // the ten hosts of the project, as chosen in an earlier session
        List<String> all = site.items.values().stream().map(i -> i.service().host()).distinct().toList();
        t.engine.decisions().choose(SPECIAL.subList(0, 10), all, new Look(false, false, false, true, Since.ALL, false));
        FakeTracking.edt(() -> {
            AutoPushService a = t.ui.autoPush;
            a.elasticFactory = x -> new ElasticPush((m, url, h, b) -> {
                if (!"POST".equals(m)) {
                    return new TrackingClient.Page(404, "", "");
                }
                beforePost.run();
                Map<?, ?> d = (Map<?, ?>) Json.parse(b);
                String req = new String(java.util.Base64.getDecoder().decode((String) d.get("Request.AsBase64")), StandardCharsets.ISO_8859_1);
                String[] rl = req.split(" ");
                String host = req.replaceAll("(?s).*?\r\nHost: ([^\r]+).*", "$1");
                posts.add(rl[0] + " " + rl[1]);
                if (shows) {
                    server(rl[0], host, rl[1], "", "an");
                }
                return new TrackingClient.Page(201, "{}", "");
            });
            a.setElastic(new ElasticPush.Config("https", "elastic.example.test", 443, "BASIC", "tester", "", ""));
            a.secret.set("synthetic-pw", true);
            a.retryMs = 1;
            a.arriveMs = 1;
            t.ui.compare.shownBy(() -> true);            // also without a window
        });
        t.fetch();
        act(() -> t.ui.selectTab(page().panel));
        return this;
    }

    static Role role(String name, String token) {
        return new Role(name, true, List.of(new HeaderRule("Authorization", token, RuleMode.REPLACE)), Role.Tier.USER);
    }

    private void build() {
        // only in the history
        past("13:22", "POST", A, "/api/v1/cart/merge", 409, "An");
        past("14:01", "POST", A, "/api/v1/cart/merge", 200, "An");
        for (int i = 0; i < 9; i++) {
            past("13:4" + i, "GET", A, "/api/v1/cart/shipping-fee?ward=" + i, 200, "An");
        }
        past("13:52", "GET", A, "/api/v1/cart/shipping-fee?ward=0", 422, "An");
        past("13:58", "GET", A, "/api/v1/cart/shipping-fee?ward=1", 200, "Bình");
        past("14:01", "GET", A, "/api/v1/cart/shipping-fee?ward=2", 200, "An");
        past("13:57", "POST", A, "/api/v1/coupons/check", 400, "An");
        past("13:58", "POST", A, "/api/v1/coupons/check", 200, "An");
        past("13:43", "GET", A, "/api/v1/orders/4100/invoice", 403, "An");
        past("13:44", "GET", A, "/api/v1/orders/4101/invoice", 200, "Bình");
        past("13:41", "PUT", A, "/api/v1/orders/4100", 200, "Bình");
        past("13:20", "DELETE", A, "/api/v1/users/me/avatar", 204, "An");
        past("13:19", "GET", A, "/api/v2/orders", 200, "An");
        past("11:35", "POST", D, "/admin/api/users/5201/lock", 403, "Bình");
        past("11:36", "POST", D, "/admin/api/users/5202/lock", 200, "An");
        past("11:34", "POST", D, "/admin/api/users/5203/lock", 200, "An");
        past("11:30", "GET", D, "/admin/api/export/users", 200, "An");
        for (int i = 0; i < 5; i++) {
            past("14:0" + i, "GET", W, "/internal/health", 200, "");
        }
        // not on the server
        api("POST", A, "/api/v1/coupons/apply", 2, PAY, null, null);
        api("GET", A, "/api/v1/notifications", 6, NOTI, null, null);
        past("13:30", "POST", A, "/api/v1/orders/4100/refund", 403, "An");
        here(ORDER, "POST", A, "/api/v1/orders/4100/refund", 403, null);
        here(CART, "DELETE", A, "/api/v1/cart/items/4100", 200, null);
        here(ADMIN, "PATCH", D, "/admin/api/users/5201/role", 0, null);
        // only the server, three of them in the history too
        api("GET", A, "/api/v1/wishlist", 3, null, "Yêu thích: xem danh sách", "Bình");
        api("POST", A, "/api/v1/wishlist/{id}", 2, null, "Yêu thích: thêm món", "Bình");
        api("GET", D, "/admin/api/audit-log", 3, null, "", "");
        api("POST", A, "/api/v1/payments/refund", 0, null, "Thanh toán: hoàn tiền", "Bình");
        api("GET", D, "/admin/api/settings/email", 0, null, "", "Bình");
        // one API or five
        String[] slug = {"ao-thun-den", "quan-jean-xanh", "giay-da-nau", "mu-len-xam", "tui-vai"};
        for (int i = 0; i < slug.length; i++) {
            past("13:5" + i, "GET", A, "/api/v1/products/" + slug[i], 200, "An");
        }
        here(PROD, "GET", A, "/api/v1/products/ao-thun-den", 200, null);
        server("GET", A, "/api/v1/products/quan-jean-xanh", "", "An");
        server("GET", A, "/api/v1/products/mu-len-xam", "Sản phẩm: chi tiết", "An");
        // everywhere
        api("GET", A, "/api/v1/cart", 4, CART, "Giỏ hàng: xem", "An");
        api("GET", A, "/api/v1/orders/{id}", 3, ORDER, "Đơn hàng: chi tiết", "An");
        api("DELETE", A, "/api/v1/orders/{id}", 1, ORDER, "Đơn hàng: hủy", "An");
        api("GET", A, "/api/v1/orders", 2, ORDER, "Đơn hàng: danh sách", "An");
        api("PUT", A, "/api/v1/users/me", 1, USER, "Hồ sơ: sửa", "An");
        api("GET", D, "/admin/api/users", 2, ADMIN, "", "An");
        api("GET", D, "/admin/api/reports", 1, REP, "Báo cáo", "An");
        String[] names = {"reviews", "addresses", "payments", "banners", "categories", "stores", "vouchers", "points", "messages", "returns", "invoices", "brands"};
        String[] branch = {PROD, USER, PAY, PROD, PROD, PROD, PAY, USER, NOTI, ORDER, ORDER, PROD};
        Map<String, String> hosts = Map.of("reviews", "m.example.test", "payments", "pay.example.test", "invoices", "files.example.test", "categories", "search.example.test", "messages",
                "chat.example.test", "banners", "stg-api.example.test", "points", "report.example.test");
        String[][] ways = {{"GET", ""}, {"POST", ""}, {"PUT", "/{id}"}, {"DELETE", "/{id}"}};
        for (int i = 0; i < names.length; i++) {
            for (int k = 0; k < ways.length; k++) {
                api(ways[k][0], hosts.getOrDefault(names[i], A), "/api/v1/" + names[i] + ways[k][1], (i + k) % 5 == 0 ? 0 : 1 + (i + k) % 3, branch[i], (i + k) % 3 == 0 ? "" : names[i], "An");
            }
        }
        // hosts that were not chosen
        past("10:15", "POST", "track.ads-demo.test", "/v2/event", 200, "");
        past("10:15", "GET", "maps.partner-demo.test", "/tiles/12", 200, "");
        past("10:15", "POST", "sso.example.test", "/oauth/token", 200, "");
        past("10:16", "GET", "sso.example.test", "/oauth/userinfo", 200, "An");
        past("10:17", "POST", "sso.example.test", "/oauth/revoke", 200, "An");
        String[] kinds = {"cdn", "img", "fonts", "stat", "ads"}, homes = {"ads-demo", "cdn-demo", "social-demo"};
        for (int i = 1; i <= 100 - SPECIAL.size(); i++) {
            String h = kinds[i % 5] + i + "." + homes[i % 3] + ".test";
            for (int k = 0; k <= i % 4; k++) {
                past("09:" + (10 + i % 40), "GET", h, "/a/" + k + ".js", 200, "");
            }
        }
    }

    // ------------------------------------------------------------------ driving it
    ComparePage page() {
        return t.ui.comparePage;
    }

    View view() throws Exception {
        return get(() -> t.ui.compare.view());
    }

    /** On the EDT. */
    View view0() {
        return t.ui.compare.view();
    }

    static <T> T get(Supplier<T> s) throws Exception {
        AtomicReference<T> r = new AtomicReference<>();
        FakeTracking.edt(() -> r.set(s.get()));
        return r.get();
    }

    /** Runs {@code r} on the EDT, then waits until the page has nothing more to do. */
    View act(Runnable r) throws Exception {
        FakeTracking.edt(r);
        return idle();
    }

    View idle() throws Exception {
        long end = System.currentTimeMillis() + 30_000;
        for (int quiet = 0; quiet < 3;) {
            if (System.currentTimeMillis() > end) {
                throw new IllegalStateException("the page is still busy");
            }
            Thread.sleep(25);
            quiet = get(() -> !t.ui.compare.looking() && !page().running() && t.ui.autoPush.idle()) ? quiet + 1 : 0;
        }
        return view();
    }

    View until(java.util.function.Predicate<View> p) throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        while (!p.test(view())) {
            if (System.currentTimeMillis() > end) {
                throw new IllegalStateException("never: " + counts() + " " + said());
            }
            Thread.sleep(25);
        }
        return idle();
    }

    /** What the user was told last. */
    String said() throws Exception {
        return get(() -> t.ui.toastPane.lastMessage());
    }

    /** Every API is in one group, and the numbers say what the lists hold. */
    void sound() throws Exception {
        View v = view();
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (List<Entry> l : v.groups().values()) {
            for (Entry x : l) {
                for (Entry m : x.ask() == null ? List.of(x) : x.members()) {
                    if (!keys.add(m.key())) {
                        throw new AssertionError("hai nhóm: " + m);
                    }
                }
            }
        }
        if (keys.size() != v.apis()) {
            throw new AssertionError(keys.size() + " API trong các nhóm, " + v.apis() + " tất cả");
        }
    }

    Entry must(String method, String template) throws Exception {
        Entry x = find(method, template);
        if (x == null) {
            throw new AssertionError("không có " + method + " " + template + ": " + view().groups());
        }
        return x;
    }

    String counts() throws Exception {
        View v = view();
        return v.count(Group.HISTORY) + "/" + v.count(Group.PUSH) + "/" + v.count(Group.SERVER) + "/" + v.count(Group.UNSURE) + "/" + v.count(Group.SAME) + " " + v.count(Group.LATER) + " "
                + v.count(Group.IGNORED);
    }

    Entry find(String method, String template) throws Exception {
        return view().groups().values().stream().flatMap(List::stream).filter(x -> x.method().equals(method) && x.template().equals(template)).findFirst().orElse(null);
    }

    @Override
    public void close() throws Exception {
        t.close();
        if (!site.sent.isEmpty() || !site.repeater.isEmpty()) {
            throw new AssertionError("đã gửi tới site: " + site.sent + site.repeater);
        }
    }
}
