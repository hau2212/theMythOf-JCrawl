package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.app.HistorySite;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.model.Service;
import themythofcrawl.store.Workspaces;

/** Pictures of the V_16.14 history of an API (synthetic data): {@code HistoryPreview <outDir>}, under Xvfb. */
final class HistoryPreview {
    private static final Service S = new Service("api.example.test", 443, true);

    private HistoryPreview() {
    }

    private static byte[] ask(String method, String path, String who, String body) {
        return HistorySite.ask(method, S.host(), path, Map.of("Authorization", "Bearer " + who, "Cookie", "sid=bi-mat-" + who), body);
    }

    private static void call(Engine e, HistorySite site, long at, boolean capture, String who, String method, String path, int status, String answer) {
        byte[] q = ask(method, path, who, "GET".equals(method) || "DELETE".equals(method) ? null : "{\"trangThai\":\"da-giao\",\"ghiChu\":\"giao " + path.length() + "\"}");
        byte[] a = HistorySite.answer(status, answer);
        site.add(at, S, q, a, false, false);
        if (capture) {
            e.process(new Engine.Message(S, q, a, null), "Proxy", true, e.activeBranch().id());
        }
    }

    /** Orders of a shop: one was changed twice, the second time refused, and that is what JCrawl kept. */
    static void shop(Engine e, HistorySite site) {
        e.roles().setAll(List.of(new Role("Quản lý", true, List.of(new HeaderRule("Authorization", "Bearer QUAN-LY", RuleMode.REPLACE))),
                new Role("Nhân viên", true, List.of(new HeaderRule("Authorization", "Bearer NHAN-VIEN", RuleMode.REPLACE)))));
        e.setDestination("Bán hàng > Đơn hàng");
        long t = System.currentTimeMillis() - 3_600_000;
        String order = "{\"id\":%d,\"khach\":\"%s\",\"tong\":%d,\"trangThai\":\"moi\"}";
        String[] who = {"An", "Bình", "Chi", "Dung", "Giang"};
        for (int i = 0; i < 5; i++) {
            call(e, site, t + i * 60_000, i < 3, "CRAWL", "GET", "/api/orders/" + (1041 + i), 200, String.format(order, 1041 + i, who[i], 100 + i));
        }
        call(e, site, t + 400_000, true, "CRAWL", "GET", "/api/orders/search?q=an&trang=1", 200, "{\"ketQua\":[{\"id\":1041}],\"trang\":1,\"tong\":1}");
        call(e, site, t + 410_000, true, "CRAWL", "GET", "/api/orders/export", 200, "{\"file\":\"don.xlsx\",\"kichThuoc\":10,\"kieu\":\"xlsx\"}");
        call(e, site, t + 420_000, false, "CRAWL", "GET", "/api/orders/9999", 404, "{\"loi\":\"không có đơn này\"}");
        call(e, site, t + 430_000, false, "CRAWL", "DELETE", "/api/orders/1044", 200, "{\"daXoa\":true}");
        call(e, site, t + 500_000, false, "CRAWL", "PUT", "/api/orders/1042", 200, "{\"id\":1042,\"trangThai\":\"da-giao\",\"capNhat\":\"09:14\"}");
        call(e, site, t + 560_000, false, "QUAN-LY", "PUT", "/api/orders/1043", 200, "{\"id\":1043,\"trangThai\":\"da-giao\",\"capNhat\":\"09:15\"}");
        call(e, site, System.currentTimeMillis(), true, "CRAWL", "PUT", "/api/orders/1041", 409, "{\"loi\":\"Đơn đã giao, không sửa được nữa\"}");
        e.sameApi().settleNow();
    }

    public static void main(String[] a) throws Exception {
        Path out = Path.of(a[0]), root = Files.createTempDirectory("hist");
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            themythofcrawl.ui.theme.Theme.onThemeChanged();
        }
        HistorySite site = new HistorySite();
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(root);
        Engine e = V1614LinesTest.engine(site, ws.create("Cong DVC", "admin"));
        shop(e, site);
        MainPanel[] ui = new MainPanel[1];
        JFrame[] f = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            ui[0] = new MainPanel(e, ws, new UiPreview.PlainHost(), "demo");
            f[0] = new JFrame("preview");
            f[0].getContentPane().add(ui[0].root(), BorderLayout.CENTER);
            f[0].setSize(new Dimension(Integer.getInteger("w", 1600), Integer.getInteger("h", 950)));
            f[0].setVisible(true);
            ui[0].jumpToGroup(e.groups().stream().filter(g -> g.method().equals("PUT")).findFirst().orElseThrow());
        });
        ApiPane t = ui[0].api.pane;
        shot(f[0], out, "1_request_response");
        SwingUtilities.invokeAndWait(() -> t.open(ApiPane.View.HISTORY));
        Thread.sleep(1500);
        shot(f[0], out, "2_dung_api_nay");
        SwingUtilities.invokeAndWait(() -> {
            t.history.group.setSelectedIndex(1, true);
        });
        shot(f[0], out, "3_khac_method");
        SwingUtilities.invokeAndWait(() -> ui[0].jumpToGroup(e.groups().stream().filter(g -> g.path().contains("export")).findFirst().orElseThrow()));
        SwingUtilities.invokeAndWait(() -> t.history.group.setSelectedIndex(2, true));
        shot(f[0], out, "4_gan_giong");
        SwingUtilities.invokeAndWait(() -> t.history.search.setText("orders 200"));
        shot(f[0], out, "5_tim");
        SwingUtilities.invokeAndWait(() -> {
            t.history.search.setText("");
            t.history.group.setSelectedIndex(0, true);
            ui[0].jumpToGroup(e.groups().stream().filter(g -> g.method().equals("PUT")).findFirst().orElseThrow());
        });
        Thread.sleep(1500);
        SwingUtilities.invokeAndWait(() -> t.history.table.setRowSelectionInterval(2, 2));
        Thread.sleep(500);
        SwingUtilities.invokeAndWait(() -> t.history.use.doClick());
        shot(f[0], out, "6_da_thay");
        SwingUtilities.invokeAndWait(() -> t.open(ApiPane.View.OLD));
        shot(f[0], out, "7_ban_cu");
        SwingUtilities.invokeAndWait(() -> {
            ui[0].jumpToTreeBranchOrApi(e.groups().stream().filter(g -> g.method().equals("PUT")).findFirst().orElseThrow(), null, false);
            ui[0].treeTab.callTabs.open(CallTabs.HISTORY);
        });
        shot(f[0], out, "8_duoi_cay");
        System.exit(0);
    }

    private static void shot(JFrame f, Path out, String name) throws Exception {
        Thread.sleep(1300);
        SwingUtilities.invokeAndWait(() -> {
            themythofcrawl.ui.kit.ToastPane t = UiPreview.find(f.getRootPane(), themythofcrawl.ui.kit.ToastPane.class);
            if (t != null && Boolean.getBoolean("quiet")) {          // V_16.23: -Dquiet=true, no message in the corner
                t.hideToast();
            }
        });
        UiPreview.shot(f, out.resolve(name + ".png").toFile());
    }
}
