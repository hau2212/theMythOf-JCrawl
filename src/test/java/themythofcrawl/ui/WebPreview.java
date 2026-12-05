package themythofcrawl.ui;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Config;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Service;
import themythofcrawl.store.Workspaces;

import javax.swing.SwingUtilities;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * V_15.11 runs the WCrawl web UI on synthetic data (no Burp, no real client data) so it can be opened in a browser
 * and screenshotted: {@code java -Dsecs=300 -cp ... themythofcrawl.ui.WebPreview <urlFile>} under Xvfb.
 */
public final class WebPreview {
    private WebPreview() {
    }

    public static void main(String[] args) throws Exception {
        Path urlFile = Path.of(args.length > 0 ? args[0] : "build/web-preview-url.txt");
        Path root = Files.createTempDirectory("tmoc-web");
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), root.resolve("x.jar").toString());
        ws.setRoot(root);
        Engine e = new Engine(new UiPreview.DemoBridge(), prefs, null);
        e.open(ws.start("demo", "Demo project"));
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.sendProfile = Config.SendProfile.CUSTOM;
        c.sendDelayMs = 0;
        c.sendJitterPct = 0;
        e.applyConfig(c);

        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("STT", "PROTOCOL", "PATH", "POSITION"));
        String[] paths = {"/api/v1/login", "/api/v1/users/{id}", "/api/v1/contact/send", "/api/v1/orders", "/api/v1/orders/{id}",
            "/api/v1/cart", "/api/v1/profile", "/api/v1/search", "/api/v1/missing", "/api/v1/admin/stats", "/api/v1/reports/export"};
        for (int i = 0; i < paths.length; i++) {
            rows.add(List.of(String.valueOf(1 + i), i % 3 == 0 ? "POST" : "GET", paths[i], i == 2 ? "Liên hệ > nút Gửi" : "Menu chính"));
        }
        e.setTargets(TargetList.fromRows(rows, "danh_sach_api.xlsx", "Sheet1"));
        String[][] flow = {
            {"Đăng nhập", "POST /api/v1/login", "GET /api/v1/profile"},
            {"Người dùng > Danh sách", "GET /api/v1/users/15", "GET /api/v1/users/16", "GET /api/v1/search?q=a"},
            {"Liên hệ > Gửi", "POST /api/v1/contact/send"},
            {"Đơn hàng", "GET /api/v1/orders", "GET /api/v1/orders/77", "POST /api/v1/cart", "GET /api/v1/admin/stats"},
            {"Đơn hàng > Chi tiết", "GET /api/v1/orders/78/items", "GET /api/v1/orders/78/invoice"},
        };
        for (String[] f : flow) {
            e.setDestination(f[0]);
            for (int i = 1; i < f.length; i++) {
                String[] mp = f[i].split(" ");
                e.process(UiSmokeTest.msg(mp[0], mp[1]), "Proxy", true, e.activeBranch().id());
            }
        }
        List<ApiGroup> all = e.groups();
        e.confirm(all.subList(0, Math.min(8, all.size())), "");
        for (int i = 0; i < all.size() - 2; i++) {
            e.replay(all.get(i), e.defaultTargets(all.get(i), true));
        }
        for (int wait = 0; wait < 80 && e.queue().queued() + e.queue().inFlight() > 0; wait++) {
            Thread.sleep(100);
        }
        Thread.sleep(300);
        if (all.size() > 3) {
            e.putBug(all.get(3), BugMark.create(BugMark.Type.PRIVILEGE, BugMark.Severity.HIGH, BugMark.Status.SUSPECT,
                    "05_User", "Người dùng thường xem được danh sách đơn của người khác", "tester"));
            e.putBug(all.get(1), BugMark.create(BugMark.Type.IDOR, BugMark.Severity.CRITICAL, BugMark.Status.CONFIRMED,
                    "05_User", "Đổi id là xem được hồ sơ người khác", "tester"));
        }
        Service svc = new Service("api.example.test", 443, true);
        String req = "DELETE /api/v1/orders/78 HTTP/1.1\r\nHost: api.example.test\r\nAuthorization: Bearer demo.synthetic.value\r\n"
                + "Cookie: sid=synthetic\r\n\r\n";
        e.proxyQueue().enqueue(svc, "DELETE", "/api/v1/orders/78", "https://api.example.test/api/v1/orders/78", "Đơn hàng > Chi tiết",
                "Mọi DELETE: Hỏi trước", null, req.getBytes(StandardCharsets.ISO_8859_1));
        e.proxyQueue().enqueue(svc, "POST", "/api/v1/users/16/reset-password", "https://api.example.test/api/v1/users/16/reset-password",
                "Người dùng > Danh sách", "Mọi POST trong nhánh Người dùng", null,
                "POST /api/v1/users/16/reset-password HTTP/1.1\r\nHost: api.example.test\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
        MainPanel[] ui = new MainPanel[1];
        SwingUtilities.invokeAndWait(() -> ui[0] = new MainPanel(e, ws, new UiPreview.PlainHost(), "demo"));
        String url = ui[0].web.ensureStarted();
        Files.writeString(urlFile, url);
        System.out.println("WCrawl web: " + url);
        long secs = Long.getLong("secs", 300);
        Thread.sleep(secs * 1000);
        SwingUtilities.invokeAndWait(() -> ui[0].dispose());
        System.exit(0);
    }
}
