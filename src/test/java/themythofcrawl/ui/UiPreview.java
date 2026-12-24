package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Config;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.store.Workspaces;
import themythofcrawl.app.Bridge;
import themythofcrawl.model.RoleScopes;

/**
 * Opens the real UI outside Burp with sample data and saves a screenshot of every tab
 * (run under Xvfb: {@code xvfb-run java -cp ... themythofcrawl.UiPreview <outDir> [workspaceRoot]}).
 */
public final class UiPreview {
    static final class DemoBridge implements Bridge {
        @Override
        public boolean inScope(String url) {
            return true;
        }

        @Override
        public Sent send(Service s, byte[] request) {
            String raw = request == null ? "" : new String(request, StandardCharsets.ISO_8859_1);
            String firstLine = raw.split("\r?\n", 2)[0];
            int st = 200;
            String note = "ok";
            if (firstLine.contains("/admin/stat")) {
                if (raw.contains("ADMIN_TOKEN")) {
                    st = 200;
                    note = "admin_stats_ok";
                } else if (raw.contains("EXPIRED_TOKEN")) {
                    st = 401;
                    note = "expired_token";
                } else if (!raw.contains("Authorization:") && !raw.contains("JSESSIONID=")) {
                    st = 200; // Guest bypass!
                    note = "guest_bypass_warning";
                } else {
                    st = 403;
                    note = "forbidden";
                }
            } else if (firstLine.contains("/users/")) {
                if (raw.contains("EXPIRED_TOKEN") || (!raw.contains("Authorization:") && !raw.contains("JSESSIONID="))) {
                    st = 401;
                    note = "unauthorized";
                } else if (raw.contains("USER_C_TOKEN") || raw.contains("tenant-b")) {
                    st = 403;
                    note = "cross_tenant_denied";
                } else if (raw.contains("USER_B_TOKEN")) {
                    st = 200;
                    note = "idor_different_body_length_extra_payload_content";
                }
            } else if (firstLine.contains("/orders")) {
                if (raw.contains("EXPIRED_TOKEN")) {
                    st = 500;
                    note = "server_error_null_principal";
                } else if (!raw.contains("ADMIN_TOKEN") && !raw.contains("MANAGER_TOKEN") && !raw.contains("USER_A_TOKEN")) {
                    st = 403;
                    note = "role_blocked";
                }
            } else if (firstLine.contains("/login")) {
                st = 200;
            }
            String body = "{\"status\":" + st + ",\"detail\":\"" + note + "\"}";
            return new Sent(("HTTP/1.1 " + st + " X\r\nContent-Type: application/json\r\n\r\n" + body)
                    .getBytes(StandardCharsets.ISO_8859_1), 12, null);
        }

        @Override
        public void toRepeater(Service s, byte[] request, String tabName) {
        }

        @Override
        public void out(String line) {
        }

        @Override
        public void err(String line) {
        }
    }

    static final class PlainHost implements UiHost {
        @Override
        public Viewer requestViewer(boolean editable) {
            return viewer(editable);
        }

        @Override
        public Viewer responseViewer() {
            return viewer(false);
        }

        private static Viewer viewer(boolean editable) {
            JTextArea t = new JTextArea();
            t.setEditable(editable);
            JScrollPane s = new JScrollPane(t);
            return new Viewer() {
                @Override
                public Component component() {
                    return s;
                }

                @Override
                public void show(Service service, byte[] message) {
                    t.setText(message == null ? "" : new String(message, StandardCharsets.ISO_8859_1));
                    t.setCaretPosition(0);
                }

                @Override
                public byte[] edited() {
                    return null;
                }
            };
        }

        @Override
        public void applyTheme(Component c) {
            if (System.getProperty("laf") != null) {
                SwingUtilities.updateComponentTreeUI(c);   // what a host theme pass does to a component tree
            }
            if (Boolean.getBoolean("simulateBurp")) {
                simulateBurpTheme(c);
            }
        }

        static void simulateBurpTheme(Component c) {
            if (c instanceof javax.swing.JTree tree) {
                tree.setCellRenderer(new javax.swing.tree.DefaultTreeCellRenderer());
            } else if (c instanceof javax.swing.JTable table) {
                javax.swing.table.DefaultTableCellRenderer def = new javax.swing.table.DefaultTableCellRenderer();
                table.setDefaultRenderer(Object.class, def);
                table.setDefaultRenderer(String.class, def);
                table.setDefaultRenderer(Integer.class, def);
                for (int i = 0; i < table.getColumnModel().getColumnCount(); i++) {
                    table.getColumnModel().getColumn(i).setCellRenderer(def);
                }
            }
            if (c instanceof java.awt.Container container) {
                for (Component child : container.getComponents()) {
                    simulateBurpTheme(child);
                }
            }
        }

        @Override
        public String projectName() {
            return "Demo project";
        }
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "build/preview");
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            themythofcrawl.ui.theme.Theme.onThemeChanged();
        }
        Path root = Files.createTempDirectory("tmoc-ws");
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), root.resolve("x.jar").toString());
        ws.setRoot(root);
        DemoBridge bridge = new DemoBridge();
        Engine e = new Engine(bridge, prefs, null);
        e.open(ws.start("demo", "Demo project"));
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.sendProfile = Config.SendProfile.CUSTOM;
        c.sendDelayMs = 0;
        c.sendJitterPct = 0;
        e.applyConfig(c);

        // Include a realistic expired JWT on 09_ExpiredToken so the JWT inspector showcases syntax colors + warning pill
        List<themythofcrawl.model.Role> demoRoles = new ArrayList<>(e.roles().all());
        for (int i = 0; i < demoRoles.size(); i++) {
            themythofcrawl.model.Role r = demoRoles.get(i);
            if (r.name().contains("Expired")) {
                String sampleJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9."
                        + "eyJzdWIiOiJ1c2VyXzQ0MiIsInJvbGUiOiJhZG1pbiIsImV4cCI6MTYwMDAwMDAwMH0."
                        + "demoSigPlaceholder";
                demoRoles.set(i, new themythofcrawl.model.Role(r.name(), true,
                        List.of(themythofcrawl.model.HeaderRule.of("Authorization", "Bearer " + sampleJwt, "REPLACE"),
                                themythofcrawl.model.HeaderRule.of("X-Expired", "true", "ADD"))));
            }
        }
        e.roles().setAll(demoRoles);
        e.saveRoles();

        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("STT", "PROTOCOL", "PATH", "POSITION"));
        String[] paths = {"/api/v1/login", "/api/v1/users/{id}", "/api/v1/contact/send", "/api/v1/orders", "/api/v1/orders/{id}",
            "/api/v1/cart", "/api/v1/profile", "/api/v1/search", "/api/v1/missing", "/api/v1/admin/stats"};
        for (int i = 0; i < paths.length; i++) {
            rows.add(List.of(String.valueOf(200 + i), i % 3 == 0 ? "POST" : "GET", paths[i], i == 2 ? "> contact > button \"send\"" : ""));
        }
        e.setTargets(TargetList.fromRows(rows, "danh_sach_api.xlsx", "Sheet1"));
        String[][] flow = {
            {"Toppage > menu > button \"Login\"", "POST /api/v1/login", "GET /api/v1/profile"},
            {"Toppage > menu > Users", "GET /api/v1/users/15", "GET /api/v1/users/16", "GET /api/v1/search?q=a"},
            {"Toppage > contact > button \"send\"", "POST /api/v1/contact/send", "GET /api/v1/profile"},
            {"Toppage > Orders", "GET /api/v1/orders", "GET /api/v1/orders/77", "POST /api/v1/cart", "GET /api/v1/admin/stats"},
            {"Toppage > Orders > Chi tiết", "GET /api/v1/orders/78/items", "GET /api/v1/orders/78/invoice"},
        };
        for (String[] f : flow) {
            e.setDestination(f[0]);
            for (int i = 1; i < f.length; i++) {
                String[] mp = f[i].split(" ");
                e.process(UiSmokeTest.msg(mp[0], mp[1]), "Proxy", true, e.activeBranch().id());
            }
        }
        List<ApiGroup> all = e.groups();
        e.confirm(all.subList(0, Math.min(5, all.size())), "");
        for (int i = 0; i < all.size(); i++) {
            if (all.size() > 4 && i == all.size() - 3) {
                continue; // keep one API unsent to showcase Chưa gửi badge
            }
            e.replay(all.get(i), e.defaultTargets(all.get(i), true));
        }
        for (int wait = 0; wait < 60 && e.queue().queued() + e.queue().inFlight() > 0; wait++) {
            Thread.sleep(100);
        }
        Thread.sleep(300);
        if (all.size() > 7) {
            e.remove(List.of(all.get(all.size() - 2)), "demo");
        }
        Thread.sleep(300);
        MainPanel[] ui = new MainPanel[1];
        JFrame[] fr = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            ui[0] = new MainPanel(e, ws, new PlainHost(), "demo");
            JFrame f = new JFrame("preview");
            f.getContentPane().add(ui[0].root(), BorderLayout.CENTER);
            f.setSize(new Dimension(1500, 950));
            f.setVisible(true);
            fr[0] = f;
            if (Boolean.getBoolean("rail")) {   // V_16.13: -Drail=true shows the narrow left menu
                ui[0].shell.setRailCollapsed(true);
            }
        });
        javax.swing.JTabbedPane tabs = find(ui[0].root(), javax.swing.JTabbedPane.class);
        String only = System.getProperty("only");
        if ("pushlist".equals(only)) {
            // V_15.12 Danh sách đẩy with synthetic exchanges (as if added from Burp history)
            SwingUtilities.invokeAndWait(() -> {
                java.util.List<LoggerExportDialog.Row> demoRows = new java.util.ArrayList<>();
                String[][] demo = {{"DELETE", "/client/blob/users/42/sandbox/locks/7", "204"}, {"POST", "/api/v1/orders", "201"},
                    {"GET", "/api/v1/orders/77", "200"}, {"PUT", "/api/v1/profile", "200"}, {"POST", "/api/v1/orders", "201"},
                    {"PATCH", "/api/v1/cart/3", "403"}};
                long t0 = 1_765_500_000_000L;
                for (int i = 0; i < demo.length; i++) {
                    String body = demo[i][0].equals("POST") ? "{\"sku\":\"A-1\"}" : "";
                    byte[] rq = (demo[i][0] + " " + demo[i][1] + " HTTP/1.1\r\nHost: shop.example.test\r\nContent-Length: "
                            + body.length() + "\r\n\r\n" + body).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
                    byte[] rs = ("HTTP/1.1 " + demo[i][2] + " X\r\nContent-Type: application/json\r\nContent-Length: 11\r\n\r\n{\"ok\":true}")
                            .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
                    demoRows.add(new LoggerExportDialog.Row(new themythofcrawl.model.Service("shop.example.test", 443, true), rq, rs,
                            t0 + i * 61_000L, t0 + i * 61_000L, "PROXY", "Burp proxy"));
                }
                ui[0].addToPushList(demoRows);
                java.util.List<themythofcrawl.core.PushList.Item> in = ui[0].pushList.items();
                ui[0].pushList.setNote(in.get(0).id(), "xóa khóa sandbox (bản gốc)");
                ui[0].pushList.include(List.of(in.get(5).id()), false);                    // V_16.15: ticks, and one that is up already
                ui[0].pushList.pushed(in.get(2).id(), ui[0].autoPush.index(), t0 + 3_600_000L);
                ui[0].pushList.pushed(in.get(3).id(), "4711", t0 - 90_000_000L);
                ui[0].openPushList();
            });
            Thread.sleep(900);
            SwingUtilities.invokeAndWait(() -> {
                javax.swing.JTable t = find(ui[0].pushListPage.panel, javax.swing.JTable.class);
                if (t != null && t.getRowCount() > 0) {
                    t.setRowSelectionInterval(0, 0);
                }
            });
            Thread.sleep(600);
            shot(fr[0], out.resolve("only_pushlist.png").toFile());
            SwingUtilities.invokeAndWait(() -> fr[0].setSize(1000, 700));
            Thread.sleep(500);
            shot(fr[0], out.resolve("only_pushlist_hep.png").toFile());
            SwingUtilities.invokeAndWait(() -> {
                ui[0].pushList.clear();
                fr[0].setSize(1400, 700);
            });
            Thread.sleep(500);
            shot(fr[0], out.resolve("only_pushlist_trong.png").toFile());
            System.exit(0);
        }
        if ("keep200".equals(only)) {
            // V_16.13: two APIs left by V_16.12 showing the 400 of a resend, their 200 still on disk
            List<ApiGroup> gs = e.groups();
            for (ApiGroup g : List.of(gs.get(0), gs.get(3))) {
                g.setExchange(null);
                byte[] bad = "HTTP/1.1 400 Bad Request\r\nContent-Type: application/json\r\n\r\n{\"error\":\"da xoa\"}"
                        .getBytes(StandardCharsets.ISO_8859_1);
                g.setOriginal(g.origRequest(), new themythofcrawl.model.Blob.Mem(bad));
                g.setOrigMeta(400, 18);
            }
            SwingUtilities.invokeAndWait(() -> {
                ui[0].tracking.setConfig(themythofcrawl.server.TrackingConfig.defaults().withRound("4902"));
                ui[0].tracking.loadItems(List.of(themythofcrawl.server.ServerItem.from(V117ServerTest.line("s1", "4902", "GET",
                        "https://api.example.test/api/v1/profile", 200, "me", "", 1))));
                ui[0].tick(true);
                ui[0].inbox.recount(true);
                ui[0].showTreeView(false);
            });
            Thread.sleep(700);
            shot(fr[0], out.resolve("keep200_tree.png").toFile());
            SwingUtilities.invokeAndWait(() -> ui[0].selectTab(ui[0].inbox.panel));
            Thread.sleep(500);
            shot(fr[0], out.resolve("keep200_inbox.png").toFile());
            String[] names = {"push", "send", "pushdirect"};
            Runnable[] open = {() -> LoggerExportDialog.open(ui[0], LoggerExportDialog.fromGroups(e.groups())),
                () -> SiteSend.ok(ui[0].root(), e.groups(), 34),
                () -> {
                    ui[0].autoPush.setElastic(new themythofcrawl.server.ElasticPush.Config("https", "elastic.example.test", 443, "BASIC",
                            "tester", "", ""));
                    ui[0].autoPush.secret.set("synthetic", true);
                    ApiGroup never = e.process(new Engine.Message(new Service("api.example.test", 443, true),
                            "PUT /api/v1/orders/77 HTTP/1.1\r\nHost: api.example.test\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1),
                            "HTTP/1.1 403 Forbidden\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1),
                            "https://api.example.test/api/v1/orders/77"), "Proxy", true, e.activeBranch().id());
                    LoggerExportDialog.open(ui[0], LoggerExportDialog.fromGroups(e.groups()));
                }};
            for (int i = 0; i < open.length; i++) {
                SwingUtilities.invokeLater(open[i]);
                Thread.sleep(1200);
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                    if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                        shotWindow(d, out.resolve("keep200_" + names[i] + ".png").toFile());
                        SwingUtilities.invokeAndWait(d::dispose);
                    }
                }
            }
            System.exit(0);
        }
        if ("savehold".equals(only)) {
            // V_16.13 (P2): saving on hold, each reason, and the notes after opening
            java.nio.file.Path base = java.nio.file.Files.createTempDirectory("jcrawl-hold");
            Workspaces hw = ui[0].workspaces;
            hw.setRoot(base);
            for (int k = 0; k < 3; k++) {
                themythofcrawl.store.FileStorage st = hw.create("Cong DVC", "admin" + k);
                e.copyTo(st);
                e.open(st);
                e.flush();
                java.nio.file.Path dir = st.dir();
                if (k == 0) {
                    java.nio.file.Files.writeString(dir.resolve("state.json"), java.nio.file.Files.readString(dir.resolve("state.json")) + " ");
                } else if (k == 1) {
                    java.nio.file.Files.move(dir, base.resolve("di-roi"));
                } else {
                    for (String f : List.of("state.json", "state.1.json", "state.2.json", "state.3.json")) {
                        java.nio.file.Files.writeString(dir.resolve(f), "{");
                    }
                    e.open(hw.open(dir));
                }
                e.setBranchColor("Toppage", k % 2 == 0 ? "#2563eb" : "#16a34a");
                e.flush();
                SwingUtilities.invokeAndWait(() -> ui[0].tick(true));
                Thread.sleep(1200);
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                    if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                        shotWindow(d, out.resolve("savehold_" + k + ".png").toFile());
                        SwingUtilities.invokeAndWait(d::dispose);
                    }
                }
                if (k == 0) {
                    shot(fr[0], out.resolve("savehold_bar.png").toFile());
                }
            }
            e.resumeSaving();
            e.setBranchColor("Toppage", "#9333ea");
            e.flush();
            java.nio.file.Files.delete(java.nio.file.Path.of(e.workspaceLocation()).resolve("state.json"));
            e.open(hw.open(java.nio.file.Path.of(e.workspaceLocation())));
            SwingUtilities.invokeAndWait(() -> {
                ui[0].tick(true);
                SaveHoldDialog.openNotes(ui[0]);
            });
            Thread.sleep(800);
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JDialog d && d.isVisible() && d.getTitle().startsWith("Lưu ý")) {
                    shotWindow(d, out.resolve("savehold_notes.png").toFile());
                }
            }
            System.exit(0);
        }
        if ("selfcheck".equals(only)) {
            // V_16.12 Tự kiểm tra window on the preview data (not in Burp, so the Burp line is "Cần xem")
            SwingUtilities.invokeLater(() -> SelfCheckDialog.open(ui[0]));
            Thread.sleep(1800);
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                    shotWindow(d, out.resolve("only_selfcheck.png").toFile());
                }
            }
            System.exit(0);
        }
        if ("trackdlg".equals(only)) {
            SwingUtilities.invokeLater(() -> TrackingDialog.open(ui[0], ui[0].tracking));
            Thread.sleep(1500);
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                    shotWindow(d, out.resolve("only_trackdlg.png").toFile());
                }
            }
            System.exit(0);
        }
        if ("server".equals(only) || "servertree".equals(only)) {
            SwingUtilities.invokeAndWait(() -> {
                ui[0].tracking.setConfig(themythofcrawl.server.TrackingConfig.defaults().withRound("4902"));
                List<themythofcrawl.server.ServerItem> its = new java.util.ArrayList<>();
                int k = 0;
                for (themythofcrawl.model.ApiGroup g : e.groups()) {
                    if (k++ % 3 == 2) {
                        continue;                               // some JCrawl APIs not on the server
                    }
                    java.util.Map<String, Object> m = V117ServerTest.line("s" + k, "4902", g.method(), "https://" + g.host() + g.path(),
                            g.origResult() != null && g.origResult().status() != null ? g.origResult().status() : 200,
                            k % 2 == 0 ? "an01" : "binh02", k % 4 == 0 ? "" : "Home -> " + g.branch().replace(" > ", " -> "), 1 + k % 3);
                    its.add(themythofcrawl.server.ServerItem.from(m));
                }
                its.add(themythofcrawl.server.ServerItem.from(V117ServerTest.line("s90", "4902", "POST",
                        "https://api.example.test/api/v1/export/report", 200, "binh02", "Toppage > menu > Users", 2)));
                its.add(themythofcrawl.server.ServerItem.from(V117ServerTest.line("s91", "4902", "GET",
                        "https://api.example.test/api/v1/audit-log?page=2", 403, "binh02", "", 1)));
                ui[0].tracking.loadItems(its);
                ui[0].selectTab("server".equals(only) ? ui[0].server.panel : ui[0].treeTab.panel);
                ui[0].syncHeader();
            });
            Thread.sleep(1500);
            shot(fr[0], out.resolve("only_" + only + ".png").toFile());
            return;
        }
        if ("gate".equals(only)) {
            SwingUtilities.invokeAndWait(() -> {
                e.setProxyGate(new themythofcrawl.core.ProxyGate.Settings(true, themythofcrawl.core.ProxyGate.Scope.HOST_PATH,
                        "api.example.test", "/api/v1/orders", "", java.util.Set.of("POST", "PUT", "PATCH", "DELETE"),
                        themythofcrawl.core.ProxyGate.Effect.FAKE_200));
                ui[0].syncHeader();
                JFrame f = new JFrame("gate");
                ProxyGateDialog.Gate gate = new ProxyGateDialog.Gate(e, e.groups().get(0), null);
                f.getContentPane().add(new javax.swing.JScrollPane(gate.panel));
                f.setSize(new Dimension(860, 720));
                f.setVisible(true);
                fr[0].setSize(new Dimension(1500, 120));
                fr[0].validate();
            });
            Thread.sleep(900);
            shot(fr[0], out.resolve("only_header.png").toFile());
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof JFrame jf && "gate".equals(jf.getTitle())) {
                    shot(jf, out.resolve("only_gate.png").toFile());
                }
            }
            System.exit(0);
        }
        if ("top".equals(only)) {
            SwingUtilities.invokeAndWait(() -> {
                fr[0].setSize(new Dimension(1500, 130));
                ui[0].setTopCompact(false);
                fr[0].validate();
            });
            Thread.sleep(700);
            shot(fr[0], out.resolve("only_top_full.png").toFile());
            SwingUtilities.invokeAndWait(() -> {
                ui[0].setTopCompact(true);
                fr[0].validate();
            });
            Thread.sleep(700);
            shot(fr[0], out.resolve("only_top_compact.png").toFile());
            System.exit(0);
        }
        if ("bars".equals(only)) {   // V_16.15: the two rows and the status bar at many widths, then the menus
            String[] dest = {"Toppage > Orders > Chi tiết",
                "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > switch \"Giao nhanh\" > button \"Đặt hàng\" > \"Thẻ quốc tế\""};
            for (int v = 0; v < 3; v++) {
                int view = v;
                for (int w : new int[] {1000, 1180, 1366, 1500, 1920}) {
                    SwingUtilities.invokeAndWait(() -> {
                        e.setDestination(dest[view % 2 == 0 ? 1 : 0]);
                        ui[0].showView(view);
                        fr[0].setSize(new Dimension(w, 330));
                        fr[0].validate();
                        ui[0].treeTab.tree.expandFolders(true);
                        e.groups().stream().skip(4).findFirst().ifPresent(g -> {
                            ui[0].treeTab.tree.selectGroup(g);
                            ui[0].history.tree.selectGroup(g);
                            ui[0].api.select(g, null);
                        });
                        ui[0].tick(true);
                    });
                    Thread.sleep(120);
                    shot(fr[0], out.resolve("bars_" + view + "_" + w + ".png").toFile());
                }
            }
            javax.swing.JPopupMenu.setDefaultLightWeightPopupEnabled(true);
            SwingUtilities.invokeAndWait(() -> {
                fr[0].setSize(new Dimension(1500, 760));
                fr[0].validate();
                ui[0].top.menu.doClick();
            });
            Thread.sleep(300);
            shotAll(fr[0], out.resolve("bars_menu.png").toFile());
            SwingUtilities.invokeAndWait(() -> {
                javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
                ui[0].top.todoMenu();
            });
            Thread.sleep(300);
            shotAll(fr[0], out.resolve("bars_todo.png").toFile());
            for (String b : new String[] {"apis", "project", "target"}) {
                SwingUtilities.invokeAndWait(() -> {
                    javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
                    switch (b) {
                        case "apis" -> ui[0].top.apis.doClick();
                        case "project" -> ui[0].top.project.doClick();
                        default -> ui[0].top.targetMenu();
                    }
                });
                Thread.sleep(300);
                shotAll(fr[0], out.resolve("bars_" + b + ".png").toFile());
            }
            System.exit(0);
        }
        if ("picker".equals(only)) {   // V_16.15: the branch picker: as it opens, while searching, with a new branch
            String[] dest = {"Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > switch \"Giao nhanh\" > button \"Đặt hàng\" > \"Ví điện tử\"",
                "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > switch \"Giao nhanh\" > button \"Đặt hàng\" > \"Thẻ quốc tế\"",
                "Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > switch \"Giao nhanh\" > button \"Đặt hàng\" > \"Thẻ quốc tế\" > button \"Thêm thẻ\"",
                "Cửa hàng > icon \"Đơn đã mua\" > button \"Hủy đơn\"", "Cửa hàng > icon \"Tài khoản\" > \"Thông tin thẻ\""};
            BranchPicker[] bp = {null};
            SwingUtilities.invokeAndWait(() -> {
                List<ApiGroup> gs = e.groups();
                for (int i = 0; i < dest.length; i++) {
                    e.setDestination(dest[i]);
                    e.moveToPath(gs.subList(i, i + 1), dest[i], "");
                }
                ui[0].tick(true);
                bp[0] = new BranchPicker(ui[0], BranchPicker.move(ui[0], gs.subList(2, 3)), p -> { });
                bp[0].frame.show();
            });
            Runnable[] steps = {() -> { }, () -> bp[0].tree.selectBranchPath(dest[0]), () -> bp[0].search.setText("the gio hang"),
                () -> bp[0].search.setText("Cửa hàng > icon \"Giỏ hàng\" > \"Hoàn tiền\""), () -> bp[0].search.setText("khongco"),
                () -> bp[0].newRow(true), () -> {
                    bp[0].newRow(false);
                    bp[0].search.setText("");
                    bp[0].tree.selectBranchPath(dest[1]);
                    bp[0].newRow(true);
                    bp[0].newName.setText("button \"Them the\"");
                }};
            for (int i = 0; i < steps.length; i++) {
                SwingUtilities.invokeAndWait(steps[i]);
                Thread.sleep(250);
                shotAll(bp[0].frame.dialog, out.resolve("picker_" + i + ".png").toFile());
            }
            System.exit(0);
        }
        if ("find".equals(only)) {     // V_16.15: the quick search with words that find commands, lists, and nothing
            for (String[] q : new String[][] {{"xuat", "xuat"}, {"xoa nhanh", "xoa"}, {"zzz", "khong"}, {"don hang", "nhanh"}}) {
                step(fr[0], out, "find_" + q[1], () -> {
                    ui[0].spotlight.open();
                    ui[0].spotlight.searchField().setText(q[0]);
                });
            }
            System.exit(0);
        }
        if ("resume".equals(only)) {   // V_16.15 (Q4): the notice when a workspace is opened, and the top of Hộp việc
            SwingUtilities.invokeAndWait(() -> {
                ui[0].inbox.resume.say("");
                ui[0].selectTab(ui[0].inbox.panel);
                ui[0].inbox.recount(true);
            });
            Thread.sleep(700);
            shot(fr[0], out.resolve("only_resume.png").toFile());
            System.exit(0);
        }
        if ("burp".equals(only)) {     // V_16.15: the lines in Burp's menu, and the window behind "Thay cho API đang lỗi..."
            ReplaceDialog[] rd = {null};
            SwingUtilities.invokeAndWait(() -> {
                List<javax.swing.JPopupMenu> ms = new ArrayList<>();
                for (int[] n : new int[][] {{1, 1}, {1, 0}, {14, 9}}) {
                    javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
                    BurpMenu.lines(ui[0], new BurpMenu.Picked(n[0], n[1], List::of, List::of)).forEach(m::add);
                    ms.add(m);
                }
                paintMenus(ms, out.resolve("burp_menu.png").toFile());
                ApiGroup g = e.groups().stream().filter(x -> x.origRequest() != null && x.origStatus() != null).findFirst().orElseThrow();
                rd[0] = new ReplaceDialog(ui[0], ReplaceDialog.read(ui[0], List.of(new LoggerExportDialog.Row(g.service(), g.origRequest().bytes(),
                        "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(), 1, 2, "PROXY", ""))));
                rd[0].frame.show();
            });
            Thread.sleep(300);
            shotAll(rd[0].frame.dialog, out.resolve("burp_replace.png").toFile());
            SwingUtilities.invokeAndWait(() -> {
                rd[0].which.setSelectedIndex(1, true);
                rd[0].table.setRowSelectionInterval(3, 3);
            });
            Thread.sleep(200);
            shotAll(rd[0].frame.dialog, out.resolve("burp_replace_other.png").toFile());
            System.exit(0);
        }
        if ("stt".equals(only)) {      // V_16.16: "Đánh STT" in its three ways, and the choice of an API for a line of the client
            SwingUtilities.invokeAndWait(() -> ui[0].tick(true));
            ui[0].project.sync().cycle();
            step(fr[0], out, "stt_tree", () -> { });
            themythofcrawl.project.ProjectData d = ui[0].project.buildNow();
            for (int way = 0; way < 3; way++) {
                SttDialog[] x = {null};
                int w = way;
                SwingUtilities.invokeAndWait(() -> {
                    x[0] = new SttDialog(ui[0], d, w);
                    x[0].frame.show();
                    x[0].order.setSelectedIndex(1);
                    if (w == SttDialog.PASTE) {
                        List<themythofcrawl.project.ProjectData.Row> r = d.rows().stream().filter(y -> y.stt.startsWith("+")).toList();
                        x[0].pasted.setText("STT\tMethod\tPath\n101\t" + r.get(0).method + "\t" + r.get(0).path + "\n102\t" + r.get(1).method + "\t"
                                + r.get(1).path + "\n103\tGET\t/api/v2/khong/thay\n");
                        x[0].fill();
                        x[0].table.setRowSelectionInterval(0, 0);
                    }
                });
                Thread.sleep(500);
                shotAll(x[0].frame.dialog, out.resolve("stt_" + way + ".png").toFile());
                SwingUtilities.invokeAndWait(() -> x[0].frame.close());
            }
            ApiPick[] p = {null};
            SwingUtilities.invokeAndWait(() -> {
                p[0] = new ApiPick(ui[0], ui[0].root(), "Chọn API cho STT 103", "GET /api/v2/khong/thay", d.rows(), "GET", "/api/v2/khong/thay", "Bỏ dòng này", r -> { });
                p[0].frame.show();
            });
            Thread.sleep(300);
            shotAll(p[0].frame.dialog, out.resolve("stt_pick.png").toFile());
            System.exit(0);
        }
        if ("menus".equals(only)) {   // V_16.15: every list of the crawl pages, painted side by side with their second level
            SwingUtilities.invokeAndWait(() -> {
                e.setDestination("Cửa hàng > button \"Thanh toán\" > \"Thẻ quốc tế\"");
                ui[0].tick(true);
                BranchTree tree = ui[0].treeTab.tree;
                tree.expandFolders(true);
                ApiGroup g = e.groups().stream().filter(x -> !x.results().isEmpty()).skip(4).findFirst().orElse(e.groups().get(0));
                List<javax.swing.JPopupMenu> lists = new java.util.ArrayList<>();
                tree.selectBranchPath("Toppage > menu");
                lists.add(TreeMenus.menu(ui[0], tree, tree.tree, 0, 0).menu());
                tree.selectGroup(g);
                lists.add(TreeMenus.menu(ui[0], tree, tree.tree, 0, 0).menu());
                lists.add(TreeMenus.colours(ui[0], "Toppage > menu").menu());
                ui[0].api.select(g, null);
                ApiTabMenus t = ui[0].api.menus;
                lists.addAll(List.of(t.folded(), t.filter(), t.layout(), t.detail().menu(), t.roles().menu()));
                lists.add(ActionMenus.forApi(ui[0].root(), e, g, null, null).menu());
                lists.add(new CrawlRoleButton(ui[0], true).menu().menu());
                int i = 0;
                for (javax.swing.JPopupMenu m : lists) {
                    List<javax.swing.JPopupMenu> row = new java.util.ArrayList<>(List.of(m));
                    for (Component sub : m.getComponents()) {
                        if (sub instanceof javax.swing.JMenu k) {
                            row.add(k.getPopupMenu());
                        }
                    }
                    paintMenus(row, out.resolve(String.format("menus_%02d.png", i++)).toFile());
                }
            });
            System.exit(0);
        }
        if ("wb".equals(only)) {
            SwingUtilities.invokeAndWait(() -> {
                JFrame f = new JFrame("wb");
                f.getContentPane().add(ActionWorkbenchDialog.buildWorkbenchPanel(null, e, null, null, Integer.getInteger("wbTab", 1), null, null));
                f.setSize(new Dimension(Integer.getInteger("wbW", 1120), 730));
                f.setVisible(true);
                fr[0].dispose();
                fr[0] = f;
                if (Boolean.getBoolean("wbSim")) {
                    f.validate();
                    java.util.ArrayDeque<Component> dq = new java.util.ArrayDeque<>(List.of(f.getContentPane()));
                    while (!dq.isEmpty()) {
                        Component cc = dq.poll();
                        if (cc instanceof themythofcrawl.ui.kit.SegmentedToggle st && st.isShowing()) {
                            st.setSelectedIndex(1, true);
                            break;
                        }
                        if (cc instanceof java.awt.Container ct) {
                            dq.addAll(List.of(ct.getComponents()));
                        }
                    }
                }
            });
            Thread.sleep(900);
            shot(fr[0], out.resolve("only_wb.png").toFile());
            System.exit(0);
        }
        if ("loggerexp".equals(only)) {
            SwingUtilities.invokeLater(() -> LoggerExportDialog.open(ui[0], LoggerExportDialog.fromGroups(e.groups())));
            Thread.sleep(1200);
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                    shotWindow(d, out.resolve("only_loggerexp.png").toFile());
                }
            }
            System.exit(0);
        }
        if ("rename".equals(only)) {
            // V_12.8: the compact rename dialog on a branch with children
            String target = e.groups().isEmpty() ? "Toppage > menu" : themythofcrawl.core.Hierarchy.parent(e.groups().get(0).branch());
            SwingUtilities.invokeLater(() -> RenameBranchDialog.ask(ui[0], target));
            Thread.sleep(1200);
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                    shotWindow(d, out.resolve("only_rename.png").toFile());
                }
            }
            System.exit(0);
        }
        if ("dp".equals(only)) {
            SwingUtilities.invokeAndWait(() -> {
                JFrame f = new JFrame("dp");
                f.getContentPane().add(DataProtectionDialog.build(f, e, e.groups().get(e.groups().size() > 5 ? 5 : 0), null));
                f.setSize(new Dimension(1000, 740));
                f.setVisible(true);
                fr[0].dispose();
                fr[0] = f;
            });
            Thread.sleep(900);
            shot(fr[0], out.resolve("only_dp.png").toFile());
            System.exit(0);
        }
        if (only != null && only.startsWith("prj")) {
            project(e, ws, ui[0], fr[0], tabs, only, out);
            System.exit(0);
        }
        if (only != null) {
            // Quick mode: -Donly=<tab title> shoots just that tab with every folder expanded, then exits
            for (int i = 0; i < tabs.getTabCount(); i++) {
                if (tabs.getTitleAt(i).equalsIgnoreCase(only) || String.valueOf(i).equals(only)) {
                    int idx = i;
                    SwingUtilities.invokeAndWait(() -> {
                        tabs.setSelectedIndex(idx);
                        if (Integer.getInteger("view") != null) {   // V_16.12: -Dview=0|1|2 (Thu thập views)
                            ui[0].showView(Integer.getInteger("view"));
                        }
                        if (Boolean.getBoolean("advanced")) {
                            ui[0].settings.setAdvancedShown(true);
                        }
                        ui[0].tick(true);
                        ui[0].matrix.rebuild();
                        ui[0].treeTab.tree.expandFolders(true);
                        List<ApiGroup> gs = e.groups();
                        if (!gs.isEmpty() && Boolean.getBoolean("expandFirst")) {
                            ui[0].treeTab.tree.expandApi(gs.get(0).gid());
                            ui[0].treeTab.tree.rebuild(false);
                            ui[0].treeTab.tree.expandFolders(true);
                        }
                        if (System.getProperty("pick") != null) {   // V_16.15: -Dpick=<path of an API>, the rest turns grey
                            themythofcrawl.ui.BranchColorPainter.now = () -> System.currentTimeMillis() + 600_000;
                            gs.stream().filter(g -> g.path().equals(System.getProperty("pick"))).findFirst().ifPresent(g -> {
                                ui[0].treeTab.tree.selectGroup(g);
                                ui[0].api.select(g, null);
                                ui[0].treeTab.work.selectionChanged();
                                ui[0].api.work.selectionChanged();
                            });
                        }
                    });
                    Thread.sleep(900);
                    shot(fr[0], out.resolve("only_" + only.replaceAll("[^\\p{L}0-9]+", "_")
                            + System.getProperty("suffix", "") + ".png").toFile());
                }
            }
            System.exit(0);
        }
        for (int i = 0; i < tabs.getTabCount(); i++) {
            int idx = i;
            SwingUtilities.invokeAndWait(() -> {
                tabs.setSelectedIndex(idx);
                if (tabs.getComponentAt(idx) == ui[0].roles.panel && e.roles().count() > 8) {
                    ui[0].roles.selectRole(8);
                }
            });
            Thread.sleep(700);
            String name = String.format("%02d_%s", i, Commands.fold(tabs.getTitleAt(i)).replaceAll("[^A-Za-z0-9]+", "_"));
            shot(fr[0], out.resolve(name + ".png").toFile());
        }
        MainPanel m = ui[0];
        step(fr[0], out, "10_api_chon", () -> {
            m.tabs.setSelectedIndex(0);
            List<ApiGroup> cur = e.groups();
            if (!cur.isEmpty()) {
                m.api.select(cur.get(cur.size() - 1), null);
            }
        });
        step(fr[0], out, "11_audit_giu_cho", () -> {
            m.selectTab(m.audit.panel);
            m.audit.show(1, all.get(0).bookKey());
        });
        step(fr[0], out, "12_audit_nhat_ky", () -> {
            m.selectTab(m.audit.panel);
            m.audit.show(3, null);
        });
        step(fr[0], out, "13_audit_trung", () -> {
            m.selectTab(m.audit.panel);
            m.audit.show(2, null);
        });
        step(fr[0], out, "14_cay_chon", () -> {
            m.selectTab(m.treeTab.panel);
            m.tick(true);
            m.treeTab.tree.selectGroup(all.get(0));
        });
        step(fr[0], out, "15_spotlight", () -> {
            m.tabs.setSelectedIndex(0);
            m.spotlight.open();
            m.spotlight.searchField().setText("api");
        });
        step(fr[0], out, "16_history_matrix", () -> {
            m.spotlight.close();
            m.selectTab(m.history.panel);
            m.history.report.setViewMode(HistoryReportView.MODE_MATRIX);
        });
        step(fr[0], out, "17_history_text", () -> {
            m.selectTab(m.history.panel);
            m.history.report.setViewMode(HistoryReportView.MODE_TEXT);
        });
        step(fr[0], out, "18_settings_diag", () -> {
            m.selectTab(m.settings.panel);
            m.settings.searchField().setText("chẩn đoán");
        });
        dialog(out, "20_dlg_role_scope", () -> m.roleScopeDialog(false, RoleScopes.Scope.BRANCH, List.of("Toppage > menu"), null, null));
        dialog(out, "21_dlg_push", () -> m.pushDialog(false, all, "Tất cả API"));
        dialog(out, "22_dlg_levels", () -> LevelsDialog.show(m.root(), e));
        step(fr[0], out, "23_dup_popup", () -> {
            m.tabs.setSelectedIndex(0);
            DupPopup.show(m, all.get(1), m.api.table, 200, 60);
        });
        step(fr[0], out, "24_narrow_1100", () -> {
            fr[0].setSize(new Dimension(1100, 820));
            m.tabs.setSelectedIndex(0);
            fr[0].validate();
            m.headerPanel().doLayout();
        });
        if (laf != null && laf.contains("Flat")) {
            String swapped = themythofcrawl.ui.theme.Theme.current().dark
                    ? "com.formdev.flatlaf.FlatLightLaf" : "com.formdev.flatlaf.FlatDarkLaf";
            step(fr[0], out, "25_runtime_laf_switch", () -> {
                try {
                    javax.swing.UIManager.setLookAndFeel(swapped);
                    SwingUtilities.updateComponentTreeUI(fr[0]);
                    themythofcrawl.ui.theme.Theme.onThemeChanged();
                    fr[0].validate();
                    fr[0].repaint();
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
        }
        SwingUtilities.invokeAndWait(() -> {
            ui[0].dispose();
            fr[0].dispose();
        });
        e.close();
        System.out.println("screenshots in " + out.toAbsolutePath() + (failed == 0 ? "" : ", " + failed + " steps failed"));
        System.exit(failed == 0 ? 0 : 1);
    }

    static int failed;

    /** One picture; a step that no longer works is told at the end and does not stop the others (V_16.13). */
    static void step(JFrame f, Path out, String name, Runnable r) throws Exception {
        try {
            SwingUtilities.invokeAndWait(r);
        } catch (java.lang.reflect.InvocationTargetException e) {
            failed++;
            System.out.println("FAILED " + name + ": " + e.getCause());
            return;
        }
        Thread.sleep(700);
        shot(f, out.resolve(name + ".png").toFile());
        SwingUtilities.invokeAndWait(() -> {
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JWindow || w.getClass().getName().contains("Popup")) {
                    w.setVisible(false);
                }
            }
            javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
        });
    }

    /** Opens a modal dialog, saves a picture of it, closes it. */
    static void dialog(Path out, String name, Runnable open) throws Exception {
        SwingUtilities.invokeLater(open);
        Thread.sleep(1200);
        java.awt.Window[] d = new java.awt.Window[1];
        SwingUtilities.invokeAndWait(() -> {
            for (java.awt.Window w : java.awt.Window.getWindows()) {
                if (w instanceof javax.swing.JDialog && w.isShowing()) {
                    d[0] = w;
                }
            }
        });
        if (d[0] == null) {
            failed++;
            System.out.println("FAILED " + name + ": no dialog");
            return;
        }
        BufferedImage[] img = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            Component c = ((javax.swing.JDialog) d[0]).getContentPane();
            BufferedImage b = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            c.paint(g);
            g.dispose();
            img[0] = b;
        });
        ImageIO.write(img[0], "png", out.resolve(name + ".png").toFile());
        SwingUtilities.invokeAndWait(d[0]::dispose);
        Thread.sleep(300);
    }

    static <T> T find(Component c, Class<T> type) {
        if (type.isInstance(c)) {
            return type.cast(c);
        }
        if (c instanceof java.awt.Container k) {
            for (Component x : k.getComponents()) {
                T t = find(x, type);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    /** V_11.4 project views: -Donly=prj (Excel > Dự án), prjwiz, prjcol, prjsheets, prjqa, prjbackup, prjexport. */
    static void project(Engine e, Workspaces ws, MainPanel ui, JFrame fr, javax.swing.JTabbedPane tabs, String only, Path out)
            throws Exception {
        e.flush();
        themythofcrawl.store.FileStorage child = ws.createChild(Path.of(e.workspaceLocation()), "staff", e.templateStateJson());
        Workspaces.setMeta(child.dir(), "letter", "B");
        Engine eb = new Engine(new DemoBridge(), Prefs.memory(), null);
        eb.open(child);
        Config c = eb.config().copy();
        c.captureEnabled = true;
        c.confirmNewApis = false;
        eb.applyConfig(c);
        eb.setDestination("Toppage > menu > Users");
        for (String p : List.of("/api/v1/users/99", "/api/v1/profile", "/api/v1/staff/tasks")) {
            eb.process(UiSmokeTest.msg("GET", p), "Proxy", true, eb.activeBranch().id());
        }
        eb.process(new Engine.Message(UiSmokeTest.SVC, "GET /api/v1/admin/stats HTTP/1.1\r\nHost: api.example.test\r\n\r\n"
                .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1), "HTTP/1.1 403 Forbidden\r\n\r\n{}"
                .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1), "https://api.example.test/api/v1/admin/stats"), "Proxy", true,
                eb.activeBranch().id());
        eb.flush();
        eb.close();
        ApiGroup g0 = e.groups().get(1);
        java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(640, 400, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D gg = bi.createGraphics();
        gg.setColor(new java.awt.Color(230, 240, 255));
        gg.fillRect(0, 0, 640, 400);
        gg.setColor(java.awt.Color.DARK_GRAY);
        gg.drawString("Ảnh chụp màn hình demo", 40, 60);
        gg.dispose();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(bi, "png", bo);
        String img = e.addQaImage(g0, bo.toByteArray());
        String img2 = e.addQaImage(g0, bo.toByteArray());
        themythofcrawl.model.QaItem q = themythofcrawl.model.QaItem.create(themythofcrawl.model.QaItem.Kind.QA,
                "Tài khoản staff xem được thông tin user khác (id 15). Có đúng thiết kế không?", List.of(), "A", "Hậu");
        q = q.withImages(List.of(new themythofcrawl.model.QaItem.QaImage(img, themythofcrawl.model.QaItem.QaImage.Role.STEP, 1,
                "Đăng nhập bằng staff", "Mở trang Users", ""), new themythofcrawl.model.QaItem.QaImage(img2,
                themythofcrawl.model.QaItem.QaImage.Role.ACTUAL, 0, "Thấy email user 15", "", "")));
        e.putQa(g0, q);
        e.flush();
        SwingUtilities.invokeAndWait(() -> {
            ui.project.workspaceChanged();
            ui.project.config().name = "Shop demo";
            ui.project.config().me = "Hậu";
            ui.project.config().putMember(new themythofcrawl.project.ProjectConfig.Member("Hậu",
                    themythofcrawl.project.ProjectConfig.Role.PIC, List.of("A"), ""));
            for (int i = 0; i < tabs.getTabCount(); i++) {
                if (tabs.getTitleAt(i).equals("Excel")) {
                    tabs.setSelectedIndex(i);
                }
            }
            ui.excel.showProject();
            ui.excel.projectTab.reload();
        });
        Thread.sleep(1500);
        SwingUtilities.invokeAndWait(() -> ui.excel.projectTab.reload());
        Thread.sleep(600);
        if (only.equals("prj")) {
            shot(fr, out.resolve("only_prj.png").toFile());
            return;
        }
        if (only.equals("prjover") || only.equals("prjround") || only.equals("prjreport") || only.equals("prjstd")) {
            SwingUtilities.invokeAndWait(() -> {
                switch (only) {
                    case "prjover" -> ui.excel.showOverview();
                    case "prjround" -> ui.excel.showClient();
                    case "prjstd" -> ui.excel.showStandard();
                    default -> {
                        javax.swing.JTabbedPane mt = find(ui.excel.panel, javax.swing.JTabbedPane.class);
                        if (mt != null) {
                            mt.setSelectedIndex(3);
                        }
                    }
                }
            });
            Thread.sleep(1200);
            shot(fr, out.resolve("only_" + only + ".png").toFile());
            return;
        }
        SwingUtilities.invokeLater(() -> {
            switch (only) {
                case "prjwiz" -> TeamWizard.open(ui);
                case "prjcol" -> ProjectDialogs.columns(ui, null);
                case "prjsheets" -> ProjectDialogs.sheets(ui);
                case "prjbackup" -> ProjectDialogs.backups(ui);
                case "prjexport" -> ProjectDialogs.export(ui);
                case "prjacc" -> ProjectDialogs.accounts(ui);
                case "prjqa" -> QaDialog.open(ui, e.groups().get(1), e.groups().get(1).qa().get(0));
                default -> { }
            }
        });
        Thread.sleep(1500);
        if (only.equals("prjwiz")) {
            SwingUtilities.invokeAndWait(() -> {
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                    if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                        javax.swing.JButton b = findButton(d.getContentPane(), "Tôi là PIC (người quản lý)");
                        if (b != null) {
                            b.doClick();
                        }
                    }
                }
            });
            Thread.sleep(500);
            String step = System.getProperty("step", "");
            if (!step.isEmpty()) {
                SwingUtilities.invokeAndWait(() -> {
                    for (java.awt.Window w : java.awt.Window.getWindows()) {
                        if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                            javax.swing.JList<?> l = find(d.getContentPane(), javax.swing.JList.class);
                            if (l != null) {
                                l.setSelectedIndex(Integer.parseInt(step));
                            }
                        }
                    }
                });
                Thread.sleep(500);
            }
        }
        for (java.awt.Window w : java.awt.Window.getWindows()) {
            if (w instanceof javax.swing.JDialog d && d.isVisible()) {
                shotWindow(d, out.resolve("only_" + only + System.getProperty("step", "") + ".png").toFile());
            }
        }
    }

    static javax.swing.JButton findButton(Component c, String text) {
        if (c instanceof javax.swing.JButton b && text.equals(b.getText())) {
            return b;
        }
        if (c instanceof java.awt.Container ct) {
            for (Component k : ct.getComponents()) {
                javax.swing.JButton r = findButton(k, text);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    static void shotWindow(java.awt.Window w, File file) throws Exception {
        BufferedImage[] img = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            Component c = w instanceof javax.swing.RootPaneContainer rp ? rp.getContentPane() : w;
            BufferedImage b = new BufferedImage(Math.max(1, c.getWidth()), Math.max(1, c.getHeight()), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            c.printAll(g);
            g.dispose();
            img[0] = b;
        });
        javax.imageio.ImageIO.write(img[0], "png", file);
    }

    /** With the popups that are open inside the frame. */
    static void paintMenus(List<javax.swing.JPopupMenu> ms, File f) {
        int w = 12;
        int h = 0;
        for (javax.swing.JPopupMenu m : ms) {
            m.setSize(m.getPreferredSize());
            m.doLayout();
            w += m.getWidth() + 12;
            h = Math.max(h, m.getHeight());
        }
        java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(w, h + 24, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = im.createGraphics();
        g.setColor(java.awt.Color.GRAY);
        g.fillRect(0, 0, w, h + 24);
        int x = 12;
        for (javax.swing.JPopupMenu m : ms) {
            java.awt.Graphics2D c = (java.awt.Graphics2D) g.create(x, 12, m.getWidth(), m.getHeight());
            m.paint(c);
            c.dispose();
            x += m.getWidth() + 12;
        }
        g.dispose();
        try {
            javax.imageio.ImageIO.write(im, "png", f);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    static void shotAll(java.awt.Window f, File file) throws Exception {
        BufferedImage[] img = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            Component c = ((javax.swing.RootPaneContainer) f).getRootPane();
            img[0] = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img[0].createGraphics();
            c.paint(g);
            g.dispose();
        });
        ImageIO.write(img[0], "png", file);
    }

    static void shot(JFrame f, File file) throws Exception {
        BufferedImage[] img = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            Component c = f.getContentPane();
            var tx = f.getGraphicsConfiguration() != null
                    ? f.getGraphicsConfiguration().getDefaultTransform()
                    : null;
            double sx = tx != null && tx.getScaleX() > 0 ? tx.getScaleX() : 1.0;
            double sy = tx != null && tx.getScaleY() > 0 ? tx.getScaleY() : 1.0;
            int pw = Math.max(1, (int) Math.round(c.getWidth() * sx));
            int ph = Math.max(1, (int) Math.round(c.getHeight() * sy));
            BufferedImage b = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            if (sx != 1.0 || sy != 1.0) {
                g.scale(sx, sy);
            }
            c.paint(g);
            g.dispose();
            img[0] = b;
        });
        ImageIO.write(img[0], "png", file);
    }
}
