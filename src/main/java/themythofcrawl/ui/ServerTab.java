package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTree;
import javax.swing.table.DefaultTableModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;

import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.ui.kit.SearchField;

/**
 * V_11.7 main tab "Server": the round on the tracking server is the result that counts. Tổng quan · Danh sách server ·
 * Theo nhánh · Đối chiếu · Cần xử lý · Thay đổi, a toolbar (fetch, settings, Excel of the round, Logger++ filter check).
 */
final class ServerTab {
    final JPanel panel = new JPanel(new BorderLayout(0, 4));
    private final MainPanel ui;
    private final TrackingService svc;
    private final JLabel statusLbl = new JLabel(" ");
    private final JTabbedPane sub = new JTabbedPane();
    private final JTextArea overview = new JTextArea();
    private final Table list = new Table("#", "Method", "Host", "Path", "Status", "Người đẩy", "Vị trí (name)", "Trạng thái",
            "Vuln", "Lần gửi", "JCrawl", "Thời gian", "Ghi chú", "Phụ trách", "Tên khớp nhánh?");
    /** V_13.9: Todo / Doing / Reviewed... from the server's status counts. */
    private final JLabel statusCountsLbl = new JLabel(" ");
    private final DefaultMutableTreeNode treeRoot = new DefaultMutableTreeNode("Round");
    private final JTree branchTree = new themythofcrawl.ui.kit.ThemedTree(new DefaultTreeModel(treeRoot), new PlainRenderer());

    /** Plain text nodes, but owned by the extension (survives Burp's theme switch). */
    static final class PlainRenderer extends javax.swing.tree.DefaultTreeCellRenderer
            implements themythofcrawl.ui.kit.ThemedTree.ExtensionRenderer {
    }
    private final Table recon = new Table("Nhóm", "Method", "Host", "Path", "Server", "JCrawl", "Ghép bằng", "Ghi chú");
    private final JComboBox<String> reconFilter = new JComboBox<>(new String[] {"Tất cả", "Chỉ có trên server", "Chưa lên server",
        "Lệch", "Khớp"});
    private final Table todo = new Table("Việc", "Method", "Path", "Chi tiết", "Gợi ý / thao tác");
    private final Table changes = new Table("Thay đổi", "Method", "Path", "Người đẩy", "Trước", "Sau");
    private final SearchField search = new SearchField("Tìm path, người, vị trí...", 18);
    /** V_14.10 "Tự đẩy lên server": its status and the exchanges waiting for Đẩy / Bỏ. */
    private final JLabel autoLbl = new JLabel(" ");
    private final Table waiting = new Table("Lúc", "Method", "Host", "Path", "Status", "Lý do hỏi");
    private int waitingTab = -1;

    ServerTab(MainPanel ui, TrackingService svc) {
        this.ui = ui;
        this.svc = svc;
        JPanel bar = Ui.flow(FlowLayout.LEFT,
                Ui.accent("Lấy round ngay", t -> Icons.refresh(t.accent.onSolid(), 13), t -> t.accent, () -> svc.refresh(true)),
                Ui.secondaryBtn("Cài đặt server...", Icons::sliders, () -> TrackingDialog.open(ui, svc)),
                Ui.secondaryBtn("Xuất Excel round", t -> Icons.excel(t.fg, 13), this::exportExcel),
                Ui.secondaryBtn("Tự đẩy lên server...", Icons::send, () -> AutoPushDialog.open(ui)),
                statusLbl, statusCountsLbl);
        JPanel north = new JPanel(new BorderLayout());
        north.add(bar, BorderLayout.NORTH);
        autoLbl.setBorder(BorderFactory.createEmptyBorder(0, 8, 2, 8));
        north.add(autoLbl, BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);
        overview.setEditable(false);
        overview.setLineWrap(true);
        overview.setWrapStyleWord(true);
        overview.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        sub.addTab("Tổng quan", MainPanel.scroll(overview));
        JPanel lp = new JPanel(new BorderLayout(0, 4));
        javax.swing.JPanel top = new javax.swing.JPanel(new BorderLayout(0, 2));
        top.add(Ui.flow(FlowLayout.LEFT, search, Ui.muted("Nhấp đúp: mở API trên Cây (nếu JCrawl có) / xem chi tiết dòng server")),
                BorderLayout.NORTH);
        // V_13.9: change NAME / NOTE / OWNER on the server (asks first), name many items from their JCrawl branch
        top.add(Ui.flow(FlowLayout.LEFT,
                Ui.button("Sửa tên...", Icons::edit, () -> ServerEditor.editField(ui, (ServerItem) list.selected(), "name")),
                Ui.button("Ghi chú...", Icons::edit, () -> ServerEditor.editField(ui, (ServerItem) list.selected(), "note")),
                Ui.button("Người phụ trách...", Icons::edit, () -> ServerEditor.editField(ui, (ServerItem) list.selected(), "owner")),
                Ui.accent("Đặt tên theo nhánh JCrawl...", t -> Icons.edit(t.accent.onSolid()), t -> t.accent,
                        () -> ServerEditor.nameMany(ui, selectedItems().isEmpty() ? svc.items() : selectedItems())),
                Ui.button("Kiểu tên...", Icons::sliders, () -> ServerEditor.manageStyles(ui)),
                Ui.button("Hoàn tác lần sửa cuối", Icons::refresh, () -> ServerEditor.undoLast(ui))), BorderLayout.SOUTH);
        lp.add(top, BorderLayout.NORTH);
        list.table.setComponentPopupMenu(listMenu());
        lp.add(MainPanel.scroll(list.table), BorderLayout.CENTER);
        sub.addTab("Danh sách server", lp);
        sub.addTab("Theo nhánh", MainPanel.scroll(branchTree));
        JPanel rp = new JPanel(new BorderLayout(0, 4));
        rp.add(Ui.flow(FlowLayout.LEFT, Ui.muted("Xem:"), reconFilter,
                Ui.secondaryBtn("Gửi lại lên server các API chưa lên", Icons::send, this::resendMissing),
                Ui.muted("Nhấp đúp: mở API / chép URL")), BorderLayout.NORTH);
        rp.add(MainPanel.scroll(recon.table), BorderLayout.CENTER);
        sub.addTab("Đối chiếu", rp);
        sub.addTab("Cần xử lý", MainPanel.scroll(todo.table));
        sub.addTab("Thay đổi", MainPanel.scroll(changes.table));
        sub.addTab("Chờ đẩy (0)", waitingPanel());
        waitingTab = sub.getTabCount() - 1;
        panel.add(sub, BorderLayout.CENTER);
        search.onChange(q -> reloadList());
        reconFilter.addActionListener(Ui.safe(e -> reloadRecon()));
        Ui.widths(list.table, 46, 60, 150, 380, 54, 90, 260, 70, 46, 60, 120, 130, 160, 100, 110);
        Ui.widths(recon.table, 140, 60, 150, 380, 120, 120, 150, 260);
        Ui.widths(todo.table, 170, 60, 380, 260, 360);
        Ui.widths(changes.table, 160, 60, 380, 100, 220, 220);
        Ui.onDoubleClick(list.table, () -> open(list.selected()));
        Ui.onDoubleClick(recon.table, () -> open(recon.selected()));
        Ui.onDoubleClick(todo.table, () -> open(todo.selected()));
        Ui.onDoubleClick(changes.table, () -> open(changes.selected()));
        svc.addListener(this::reload);
        ui.autoPush.addListener(this::reloadWaiting);
        reload();
        reloadWaiting();
    }

    // ------------------------------------------------------------------ V_14.10 Chờ đẩy
    private JPanel waitingPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.add(Ui.flow(FlowLayout.LEFT,
                Ui.accent("Đẩy", t -> Icons.send(t.accent.onSolid()), t -> t.accent, () -> decideWaiting(true, false)),
                Ui.button("Bỏ", Icons::trash, () -> decideWaiting(false, false)),
                Ui.button("Luôn đẩy API này", Icons::check, () -> decideWaiting(true, true)),
                Ui.button("Không bao giờ đẩy API này", Icons::trash, () -> decideWaiting(false, true)),
                Ui.muted("Request đã tới web bình thường; đây chỉ là có ghi lên server hay không. Chọn nhiều dòng được.")),
                BorderLayout.NORTH);
        p.add(MainPanel.scroll(waiting.table), BorderLayout.CENTER);
        Ui.widths(waiting.table, 70, 60, 160, 380, 54, 420);
        return p;
    }

    private List<AutoPushService.Pending> selectedWaiting() {
        List<AutoPushService.Pending> out = new ArrayList<>();
        for (Object o : waiting.selectedAll()) {
            if (o instanceof AutoPushService.Pending pd) {
                out.add(pd);
            }
        }
        return out;
    }

    private void decideWaiting(boolean push, boolean remember) {
        List<AutoPushService.Pending> sel = selectedWaiting();
        if (sel.isEmpty()) {
            ui.flash("Chọn ít nhất 1 dòng trong Chờ đẩy");
            return;
        }
        if (push && !ui.autoPush.ready()) {
            ui.flash("Chưa cấu hình Elastic (Tự đẩy lên server...): chưa đẩy được");
            return;
        }
        if (push) {
            ui.autoPush.approve(sel, remember);
        } else {
            ui.autoPush.reject(sel, remember);
        }
    }

    void reloadWaiting() {
        autoLbl.setText(ui.autoPush.statusLine());
        autoLbl.setForeground(themythofcrawl.ui.theme.Theme.current().muted);
        List<AutoPushService.Pending> all = ui.autoPush.pending();
        waiting.clear();
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        for (AutoPushService.Pending pd : all) {
            waiting.add(pd, java.time.Instant.ofEpochMilli(pd.atMs()).atZone(java.time.ZoneId.systemDefault()).format(f),
                    pd.method(), pd.service().host(), pd.path(), pd.status(), pd.reason());
        }
        if (waitingTab >= 0) {
            sub.setTitleAt(waitingTab, "Chờ đẩy (" + all.size() + ")");
        }
    }

    // ------------------------------------------------------------------ tables
    /** A read-only table that remembers the object behind each row. */
    static final class Table {
        final DefaultTableModel model;
        final JTable table;
        final List<Object> payload = new ArrayList<>();

        Table(String... cols) {
            model = new DefaultTableModel(cols, 0) {
                @Override
                public boolean isCellEditable(int r, int c) {
                    return false;
                }
            };
            table = new JTable(model);
            table.setAutoCreateRowSorter(true);
        }

        void clear() {
            model.setRowCount(0);
            payload.clear();
        }

        void add(Object p, Object... cells) {
            model.addRow(cells);
            payload.add(p);
        }

        List<Object> selectedAll() {
            List<Object> out = new ArrayList<>();
            for (int v : table.getSelectedRows()) {
                int m = table.convertRowIndexToModel(v);
                if (m < payload.size()) {
                    out.add(payload.get(m));
                }
            }
            return out;
        }

        Object selected() {
            int v = table.getSelectedRow();
            if (v < 0) {
                return null;
            }
            int m = table.convertRowIndexToModel(v);
            return m < payload.size() ? payload.get(m) : null;
        }
    }

    /** V_13.9: does the server NAME say the same path as the JCrawl branch (whatever the spacing)? */
    private String branchMatch(ServerItem i) {
        themythofcrawl.model.ApiGroup g = ServerEditor.linked(ui, i);
        if (g == null) {
            return "";
        }
        if (i.nameEmpty()) {
            return "chưa đặt tên";
        }
        for (themythofcrawl.server.NameStyle st : svc.nameStyles()) {
            if (themythofcrawl.server.NameStyle.sameName(i.name(), ServerEditor.suggest(ui, i, st))) {
                return "khớp";
            }
        }
        return "khác nhánh";
    }

    @SuppressWarnings("unchecked")
    private List<ServerItem> selectedItems() {
        List<ServerItem> out = new ArrayList<>();
        for (Object o : list.selectedAll()) {
            if (o instanceof ServerItem i) {
                out.add(i);
            }
        }
        return out;
    }

    private String jcrawlOf(ServerItem i, Reconcile.Result r) {
        Reconcile.Link l = r == null ? null : r.linkOf(i);
        return l == null ? "chưa có" : Text.apiLabel(l.gid());
    }

    private javax.swing.JPopupMenu listMenu() {
        javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
        m.add(Ui.item("Sửa tên trên server...", Icons::edit, () -> ServerEditor.editField(ui, (ServerItem) list.selected(), "name")));
        m.add(Ui.item("Sửa ghi chú trên server...", Icons::edit, () -> ServerEditor.editField(ui, (ServerItem) list.selected(), "note")));
        m.add(Ui.item("Sửa người phụ trách trên server...", Icons::edit,
                () -> ServerEditor.editField(ui, (ServerItem) list.selected(), "owner")));
        m.add(Ui.item("Đặt tên các dòng đang chọn theo nhánh JCrawl...", Icons::edit, () -> ServerEditor.nameMany(ui, selectedItems())));
        m.addSeparator();
        m.add(Ui.item("Copy tên trên server", t -> Icons.copy(t.muted), () -> {
            ServerItem i = (ServerItem) list.selected();
            if (i != null) {
                Ui.copyToClipboard(i.name());
            }
        }));
        return m;
    }

    void reload() {
        TrackingConfig c = svc.config();
        String sc = svc.statusLine();
        statusCountsLbl.setText(sc.isEmpty() ? " " : "   ·   " + sc);
        statusLbl.setText(svc.status());
        statusLbl.setForeground(svc.error() ? themythofcrawl.ui.theme.Theme.current().danger.text()
                : themythofcrawl.ui.theme.Theme.current().muted);
        overview.setText(overviewText(c));
        reloadList();
        reloadTree();
        reloadRecon();
        reloadTodo();
        changes.clear();
        for (RoundStore.Change ch : svc.changes()) {
            changes.add(ch.item(), ch.kind().label, ch.item().method(), ch.item().pathWithQuery(), ch.item().user(), ch.before(), ch.after());
        }
    }

    String overviewText(TrackingConfig c) {
        if (!c.ready()) {
            return """
                    Chưa cấu hình server tracking.

                    Bấm "Cài đặt server..." rồi nhập: địa chỉ server, token, round (đúng số bạn nhập ở ô Index của Logger++ > Export > Elastic).

                    Server là nguồn sự thật: trên server có bao nhiêu API thì tính bấy nhiêu. JCrawl đọc round về, so với những gì JCrawl
                    có, chỉ ra cái nào chưa lên server, cái nào chỉ server có, cái nào lệch.
                    """;
        }
        List<ServerItem> it = svc.items();
        Reconcile.Result r = svc.result();
        StringBuilder sb = new StringBuilder();
        sb.append("ROUND ").append(c.round()).append("   ·   ").append(svc.status()).append("\n\n");
        sb.append("TỔNG API TRÊN SERVER: ").append(it.size()).append("   (con số được tính)\n");
        Map<String, int[]> users = new TreeMap<>();
        Map<String, Integer> hosts = new TreeMap<>();
        Map<String, Integer> codes = new TreeMap<>();
        Map<String, Integer> states = new TreeMap<>();
        Map<String, Integer> days = new TreeMap<>();
        int vuln = 0;
        int noName = 0;
        for (ServerItem i : it) {
            int[] u = users.computeIfAbsent(i.user().isEmpty() ? "(không rõ)" : i.user(), k -> new int[4]);
            u[0]++;
            u[1] += i.statusCode() >= 200 && i.statusCode() < 300 ? 1 : 0;
            u[2] += i.statusCode() >= 400 ? 1 : 0;
            u[3] += i.nameEmpty() ? 1 : 0;
            hosts.merge(i.host(), 1, Integer::sum);
            codes.merge(i.statusCode() / 100 + "xx", 1, Integer::sum);
            states.merge(i.status().isEmpty() ? "(trống)" : i.status(), 1, Integer::sum);
            days.merge(i.time().length() >= 10 ? i.time().substring(0, 10) : "(không rõ)", 1, Integer::sum);
            vuln += i.vulnerable() ? 1 : 0;
            noName += i.nameEmpty() ? 1 : 0;
        }
        sb.append("Vulnerable: ").append(vuln).append("   ·   Chưa đặt tên (name trống): ").append(noName).append("\n\n");
        sb.append("THEO NGƯỜI ĐẨY (API · 2xx · 4xx/5xx · chưa đặt tên)\n");
        users.forEach((k, v) -> sb.append("  ").append(k).append(k.equalsIgnoreCase(c.myServerUser()) ? " (bạn)" : "").append(": ")
                .append(v[0]).append(" · ").append(v[1]).append(" · ").append(v[2]).append(" · ").append(v[3]).append("\n"));
        sb.append("\nTHEO HOST\n");
        hosts.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append("\n"));
        sb.append("\nSTATUS CODE: ");
        codes.forEach((k, v) -> sb.append(k).append(" ").append(v).append("   "));
        sb.append("\nTRẠNG THÁI: ");
        states.forEach((k, v) -> sb.append(k).append(" ").append(v).append("   "));
        sb.append("\n\nTHEO NGÀY\n");
        days.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append("\n"));
        if (r != null) {
            sb.append("\nĐỐI CHIẾU VỚI JCRAWL (workspace đang mở)\n");
            sb.append("  API JCrawl đã lên server: ").append(r.count(Reconcile.State.SYNCED) + r.count(Reconcile.State.MISMATCH))
                    .append(" / ").append(r.groups().size()).append("\n");
            sb.append("  Chưa lên server (CHƯA ĐƯỢC TÍNH): ").append(r.count(Reconcile.State.MISSING)).append("\n");
            sb.append("  Lệch (status khác): ").append(r.count(Reconcile.State.MISMATCH)).append("\n");
            sb.append("  Chỉ có trên server (JCrawl chưa có): ").append(r.serverOnly().size()).append("\n");
            themythofcrawl.excel.TargetList tl = ui.engine.targets();
            if (tl != null) {
                int covered = 0;
                for (themythofcrawl.excel.TargetEntry e : tl.entries()) {
                    covered += onServer(e) ? 1 : 0;
                }
                sb.append("\nEXCEL CHUẨN: ").append(covered).append(" / ").append(tl.size()).append(" dòng đã có trên server\n");
            }
        }
        sb.append("\nBảo vệ round: ").append(c.protectRound() ? "BẬT (gửi kiểm thử / GET trùng path khác tham số không tạo dòng mới)" : "tắt");
        sb.append("\nBộ lọc Logger++ > Export > Elastic > Filter cần là:  ").append(TrackingConfig.LOGGER_FILTER);
        return sb.toString();
    }

    private boolean onServer(themythofcrawl.excel.TargetEntry e) {
        for (ServerItem i : svc.items()) {
            themythofcrawl.excel.TargetEntry m = ui.engine.targetMatch(i.method(), i.pathWithQuery(), i.host());
            if (m != null && m.rowNo() == e.rowNo()) {
                return true;
            }
        }
        return false;
    }

    private void reloadList() {
        list.clear();
        Reconcile.Result r = svc.result();
        String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(java.util.Locale.ROOT);
        int n = 0;
        for (ServerItem i : svc.items()) {
            n++;
            String hay = (i.method() + " " + i.url() + " " + i.user() + " " + i.name() + " " + i.status()).toLowerCase(java.util.Locale.ROOT);
            if (!q.isEmpty() && !hay.contains(q)) {
                continue;
            }
            list.add(i, n, i.method(), i.host(), i.pathWithQuery(), i.statusCode(), i.user(), i.name(), i.status(),
                    i.vulnerable() ? "có" : "", i.esCount(), jcrawlOf(i, r), i.time(), i.note(), i.owner(), branchMatch(i));
        }
    }

    private void reloadTree() {
        treeRoot.removeAllChildren();
        treeRoot.setUserObject("Round " + svc.config().round() + " (" + svc.items().size() + " API)");
        Map<String, DefaultMutableTreeNode> nodes = new LinkedHashMap<>();
        for (ServerItem i : svc.items()) {
            DefaultMutableTreeNode parent = treeRoot;
            StringBuilder key = new StringBuilder();
            List<String> segs = i.branch().isEmpty() ? List.of("(chưa đặt tên)") : i.branch();
            for (String seg : segs) {
                key.append(" > ").append(seg);
                DefaultMutableTreeNode p = parent;
                parent = nodes.computeIfAbsent(key.toString(), k -> {
                    DefaultMutableTreeNode nn = new DefaultMutableTreeNode(seg);
                    p.add(nn);
                    return nn;
                });
            }
            parent.add(new DefaultMutableTreeNode(i.method() + " " + Text.shortPath(i.pathWithQuery(), 90) + "  ·  " + i.statusCode()
                    + "  ·  " + i.user()));
        }
        ((DefaultTreeModel) branchTree.getModel()).reload();
        for (int row = 0; row < branchTree.getRowCount() && row < 40; row++) {
            branchTree.expandRow(row);
        }
    }

    private void reloadRecon() {
        recon.clear();
        Reconcile.Result r = svc.result();
        if (r == null) {
            return;
        }
        String f = String.valueOf(reconFilter.getSelectedItem());
        if (f.equals("Tất cả") || f.equals("Chỉ có trên server")) {
            for (ServerItem i : r.serverOnly()) {
                recon.add(i, "Chỉ có trên server", i.method(), i.host(), i.pathWithQuery(), i.statusCode() + " · " + i.user(), "chưa có", "",
                        i.name());
            }
        }
        for (Reconcile.GroupState gs : r.groups().values()) {
            ApiGroup g = ui.engine.group(gs.gid());
            if (g == null) {
                continue;
            }
            String cat = switch (gs.state()) {
                case MISSING -> "Chưa lên server";
                case MISMATCH -> "Lệch";
                default -> "Khớp";
            };
            if (!f.equals("Tất cả") && !f.equals(cat)) {
                continue;
            }
            Integer st = g.origResult() == null ? null : g.origResult().status();
            String server = gs.links().isEmpty() ? "không có" : gs.links().size() + " dòng · " + gs.links().get(0).item().statusCode()
                    + (gs.vulnerable() ? " · VULN" : "");
            String how = gs.links().isEmpty() ? "" : gs.links().get(0).how().label;
            recon.add(g, cat, g.method(), g.host(), g.path(), server, Text.apiLabel(g.gid()) + " · " + (st == null ? "-" : st), how,
                    gs.note().isEmpty() ? Text.nz(g.branch()) : gs.note());
        }
    }

    private void reloadTodo() {
        todo.clear();
        Reconcile.Result r = svc.result();
        if (r == null) {
            return;
        }
        for (Reconcile.GroupState gs : r.groups().values()) {
            ApiGroup g = ui.engine.group(gs.gid());
            if (g == null) {
                continue;
            }
            if (gs.state() == Reconcile.State.MISSING) {
                todo.add(g, "Chưa lên server (chưa được tính)", g.method(), g.path(), Text.apiLabel(g.gid()) + " · " + g.branch(),
                        "Đối chiếu > Gửi lại lên server; kiểm tra Logger++ (tool Extensions, Index = round, bộ lọc)");
            }
            if (gs.state() == Reconcile.State.MISMATCH) {
                todo.add(g, "Status lệch", g.method(), g.path(), gs.note(), "Xem lại response trên server / JCrawl");
            }
            for (Reconcile.Link l : gs.links()) {
                if (l.item().nameEmpty()) {
                    todo.add(l.item(), "Chưa đặt tên (name trống)", l.item().method(), l.item().pathWithQuery(), "người đẩy: " + l.item().user(),
                            "Gợi ý name: " + Text.nz(g.branch()) + "   (nhấp đúp để chép)");
                }
            }
            if (gs.vulnerable() && g.openBugCount() == 0) {
                todo.add(g, "Server đánh dấu vulnerable", g.method(), g.path(), "JCrawl chưa đánh dấu lỗi",
                        "Chuột phải API trên Cây > Đánh dấu lỗi");
            }
        }
        for (ServerItem i : r.serverOnly()) {
            if (i.vulnerable()) {
                todo.add(i, "Vulnerable (chỉ server có)", i.method(), i.pathWithQuery(), "người đẩy: " + i.user(), "Crawl lại theo name: " + i.name());
            }
        }
        themythofcrawl.excel.TargetList tl = ui.engine.targets();
        if (tl != null) {
            for (themythofcrawl.excel.TargetEntry e : tl.entries()) {
                if (!onServer(e)) {
                    todo.add(e, "Dòng Excel chuẩn chưa có trên server", String.join(",", e.methods()), e.path(), "STT " + e.sttText(),
                            Text.nz(e.position()));
                }
            }
        }
    }

    // ------------------------------------------------------------------ actions
    private void open(Object o) {
        if (o instanceof ApiGroup g) {
            ui.jumpToGroup(g);
            return;
        }
        if (o instanceof ServerItem i) {
            Reconcile.Result r = svc.result();
            Reconcile.Link l = r == null ? null : r.linkOf(i);
            ApiGroup g = l == null ? null : ui.engine.group(l.gid());
            if (g != null) {
                Ui.copyToClipboard(Text.nz(g.branch()));
                ui.jumpToGroup(g);
                ui.flash("Đã chép tên nhánh JCrawl (để dán vào name trên server): " + g.branch());
                return;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(i.method()).append(" ").append(i.url()).append("\nStatus: ").append(i.statusCode()).append("   Người đẩy: ")
                    .append(i.user()).append("   Lần gửi: ").append(i.esCount()).append("\nVị trí (name): ").append(i.name())
                    .append("\nTrạng thái: ").append(i.status()).append(i.vulnerable() ? "   VULNERABLE" : "").append("\nThời gian: ")
                    .append(i.time()).append("   Sửa cuối: ").append(i.updatedAt()).append(" (").append(i.updatedBy()).append(")\n\nLịch sử:\n");
            for (Map<String, Object> h : i.history()) {
                sb.append("  ").append(h).append("\n");
            }
            Ui.copyToClipboard(i.url());
            JTextArea ta = new JTextArea(sb.toString(), 18, 90);
            ta.setEditable(false);
            ta.setLineWrap(true);
            javax.swing.JOptionPane.showMessageDialog(ui.root(), new javax.swing.JScrollPane(ta), "Dòng server (đã chép URL)",
                    javax.swing.JOptionPane.PLAIN_MESSAGE);
            return;
        }
        if (o instanceof themythofcrawl.excel.TargetEntry e) {
            ExcelJump.open(ui, e);
        }
    }

    private void resendMissing() {
        Reconcile.Result r = svc.result();
        if (r == null) {
            return;
        }
        List<ApiGroup> gs = new ArrayList<>();
        for (Reconcile.GroupState s : r.groups().values()) {
            ApiGroup g = s.state() == Reconcile.State.MISSING ? ui.engine.group(s.gid()) : null;
            if (g != null && g.origResult() != null) {
                gs.add(g);
            }
        }
        if (gs.isEmpty()) {
            ui.flash("Không có API nào chưa lên server");
            return;
        }
        if (!ui.confirmDialog("Gửi lại " + gs.size() + " API (request của tài khoản crawl) qua Burp để Logger++ đẩy lên round " + svc.config().round() + "?\n"
                + "(Chỉ request của tài khoản crawl, không gửi theo vai trò. Sẽ tạo " + gs.size() + " dòng mới trên server nếu chưa có.)")) {
            return;
        }
        for (ApiGroup g : gs) {
            ui.engine.replay(g, List.of(g.origResult()));
        }
        ui.flash("Đang gửi lại " + gs.size() + " API; JCrawl tự kiểm tra lại server sau " + (svc.config().loggerDelaySec() + 15) + " giây");
    }

    /** Sends an API already on the server WITH the skip header; its count must not grow if Logger++'s filter is set. */
    private void checkLoggerFilter() {
        Reconcile.Result r = svc.result();
        if (r == null) {
            ui.info("Lấy round trước đã.");
            return;
        }
        Reconcile.Link pick = null;
        for (Reconcile.Link l : r.links()) {
            if (l.how() == Reconcile.How.URL && "GET".equals(l.item().method())) {
                pick = l;
                break;
            }
        }
        if (pick == null) {
            ui.info("Cần một API GET đã có trên server và trong JCrawl (khớp URL) để thử.");
            return;
        }
        ApiGroup g = ui.engine.group(pick.gid());
        byte[] req = g == null ? null : themythofcrawl.model.Blob.bytesOf(g.origRequest());
        if (req == null) {
            return;
        }
        ServerItem target = pick.item();
        int before = target.esCount();
        if (!ui.confirmDialog("Thử bộ lọc Logger++: gửi lại " + g.method() + " " + Text.shortPath(g.path(), 70) + " có header "
                + TrackingConfig.SKIP_HEADER + ".\nNếu bộ lọc đúng, server KHÔNG nhận thêm lần gửi nào.\n"
                + "Kết quả có sau khoảng " + (svc.config().loggerDelaySec() + 15) + " giây.")) {
            return;
        }
        byte[] marked = themythofcrawl.core.HttpBytes.withHeader(req, TrackingConfig.SKIP_HEADER, "1");
        Thread t = new Thread(() -> {
            ui.engine.sendRaw(g.service(), marked);
            try {
                Thread.sleep((svc.config().loggerDelaySec() + 15) * 1000L);
            } catch (InterruptedException e) {
                return;
            }
            svc.refresh(false);
            try {
                Thread.sleep(8000);
            } catch (InterruptedException e) {
                return;
            }
            int after = svc.items().stream().filter(i -> i.id().equals(target.id())).mapToInt(ServerItem::esCount).findFirst().orElse(before);
            javax.swing.SwingUtilities.invokeLater(() -> ui.info(after > before
                    ? "Bộ lọc CHƯA đúng: request có " + TrackingConfig.SKIP_HEADER + " vẫn lên server (" + before + " -> " + after + " lần).\n"
                    + "Logger++ > Export > Elastic > Filter, đặt:\n" + TrackingConfig.LOGGER_FILTER
                    : "Bộ lọc đúng: request có " + TrackingConfig.SKIP_HEADER + " không lên server (vẫn " + after + " lần)."));
        }, "JCrawl-logger-filter-check");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ Excel of the round
    void exportExcel() {
        if (svc.items().isEmpty()) {
            ui.info("Chưa có dữ liệu round. Bấm Lấy round ngay trước.");
            return;
        }
        // V_12.8: the workbook is built and written off the EDT
        var cfg = svc.config();
        var items = svc.items();
        var result = svc.result();
        var changes = svc.changes();
        boolean inProject = ui.project.ready();
        ProjectDialogs.background(ui, "Đang xuất Excel round " + cfg.round() + "...", () -> {
            byte[] x = RoundWorkbook.build(cfg, items, result, changes, ui.engine);
            String day = java.time.LocalDate.now().toString();
            Path dir = inProject ? ui.project.store().folder("bao-cao", "server") : Path.of(ui.engine.workspaceLocation());
            Files.createDirectories(dir);
            Path f = dir.resolve("Round_" + cfg.round() + "_" + day + ".xlsx");
            Files.write(f, x);
            try {
                java.awt.Desktop.getDesktop().open(f.toFile());
            } catch (Exception ignored) {
                // headless / no Excel
            }
            return "Đã xuất " + f;
        });
    }
}
