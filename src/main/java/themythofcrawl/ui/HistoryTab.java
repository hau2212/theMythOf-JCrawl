package themythofcrawl.ui;

import java.awt.BorderLayout;

import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSplitPane;

import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * 'Lịch sử' tab: the branch tree (right-click for every action) next to the visual audit report
 * (KPIs, branch cards with role heatmap, Role x API matrix, and copyable text report).
 */
final class HistoryTab {
    final JPanel panel = new JPanel(new BorderLayout(4, 4));
    private final MainPanel ui;
    private final Engine engine;
    final BranchTree tree;
    final HistoryReportView report;
    final PageRow bar;
    boolean stale = true;
    private long nextOk;

    HistoryTab(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        tree = new BranchTree(engine);
        tree.onMove(ui::moveViaDragDrop);
        report = new HistoryReportView(ui::jumpToGroup, ui::flash);
        tree.onChip((c, g, t, x, y) -> ui.chip(c, g, t, x, y));
        tree.tree.addTreeSelectionListener(e -> {
            if (!tree.restoring()) {
                ui.useSource(tree);
                grey();
                syncPicked();
                syncReportToSelection();
            }
        });
        tree.tree.addMouseListener(ApiTab.treePopup(tree.tree, e -> {
            ui.useSource(tree);
            TreeMenus.show(ui, tree, e.getComponent(), e.getX(), e.getY());
        }));
        Ui.key(tree.tree, "ESCAPE", () -> tree.setWork(null));
        Ui.key(tree.tree, "ctrl shift C", () -> {
            ui.useSource(tree);
            ui.copy(ui.scope().groups());
        });
        Ui.onDoubleClick(tree.tree, () -> {
            Node n = tree.selectedNode();
            ApiGroup g = BranchTree.groupOf(n);
            if (g != null && n.kind == Node.Kind.GROUP) {
                ui.jumpToGroup(g);
            }
        });
        bar = new PageRow(ui, () -> {
            ui.useSource(tree);
            ui.send(ui.scope().groups());
        }, "Gửi tới site các API đang chọn, bằng mọi vai trò đang bật", this::menu);
        BarButton open = PageRow.tool(Icons::chevronsDown, "Mở hết", "mở mọi nhánh", () -> tree.expandFolders(true));
        BarButton close = PageRow.tool(Icons::chevronsUp, "Thu hết", "thu gọn mọi nhánh", () -> tree.expandFolders(false));
        BarButton again = PageRow.tool(Icons::refresh, "Tải lại", "đọc lại các nhánh và thẻ tóm tắt", this::reload);
        BarButton export = new BarButton("Xuất").glyph(Icons::export).opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            exportItems(m);
            return m.menu();
        });
        export.setToolTipText("Xuất Excel, báo cáo hoặc ma trận");
        bar.row.left(open, close, again).right(export, bar.send, bar.more).fold("export", export).fold("open", open, close, again);
        panel.add(bar.panel, BorderLayout.NORTH);
        JPanel treePanel = new JPanel(new BorderLayout());
        treePanel.setPreferredSize(new java.awt.Dimension(330, 200));
        treePanel.add(MainPanel.scroll(tree.tree), BorderLayout.CENTER);
        JPanel sum = new JPanel(new BorderLayout());
        sum.add(report, BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treePanel, sum);
        split.setDividerLocation(330);
        split.setResizeWeight(0.28);
        panel.add(split, BorderLayout.CENTER);
    }

    /** V_16.15: the rest of the tree in grey, like on the tree page (there is no room for the "Đang làm" line here). */
    private void grey() {
        boolean on = themythofcrawl.core.WorkScope.Mode.of(engine.config().treeWorkMode) != themythofcrawl.core.WorkScope.Mode.NONE;
        tree.setWork(on ? themythofcrawl.core.WorkScope.of(tree.selectedBranches()) : null);
    }

    private void syncReportToSelection() {
        Node n = tree.selectedNode();
        if (n == null) {
            return;
        }
        if (n.kind == Node.Kind.FOLDER || n.kind == Node.Kind.APIS) {
            report.scrollToBranchPath(BranchTree.branchOf(n));
        } else {
            ApiGroup g = BranchTree.groupOf(n);
            if (g != null) {
                report.scrollToGroup(g);
            }
        }
    }

    void syncPicked() {
        bar.count(tree.selectedGroups().size());
        ui.syncPicked();
    }

    private void reload() {
        stale = true;
        nextOk = 0;
        refreshIfVisible();
    }

    /** "Thao tác": the right-click menu of what is picked, then what is about the whole tree. */
    private JPopupMenu menu() {
        ui.useSource(tree);
        ClusterMenu m = TreeMenus.menu(ui, tree, bar.more, 16, 16);
        if (m == null) {
            m = ClusterMenu.popup();
        }
        if (bar.row.folded("export")) {
            exportItems(m.cluster(Theme.Cluster.PUSH).sub("Xuất", Icons::export));
        }
        m.cluster(Theme.Cluster.VIEW);
        ClusterMenu all = m.sub("Cả cây", Icons::branch);
        all.item("Mở hết", Icons::chevronsDown, () -> tree.expandFolders(true));
        all.item("Thu hết", Icons::chevronsUp, () -> tree.expandFolders(false));
        all.item("Tải lại", Icons::refresh, this::reload);
        all.item("Thêm mục cùng cấp với nhánh đích...", Icons::plus, ui::nextSibling);
        all.cluster(Theme.Cluster.ROLE);
        ActionMenus.general(all, panel, engine, BranchTree.groupOf(tree.selectedNode()), this::reload);
        all.cluster(Theme.Cluster.MINOR);
        all.item("Hướng dẫn chọn nhiều...", Icons::info, () -> Ui.popover(bar.more, "Chọn nhiều", Help.SELECT));
        return m.menu();
    }

    private void exportItems(ClusterMenu m) {
        m.cluster(Theme.Cluster.PUSH);
        m.item("Xuất Excel (.xlsx)...", Icons::excel, ui::exportExcel);
        m.item("Xuất báo cáo (.txt, .md)...", Icons::document, ui::exportHistory);
        m.item("Xuất ma trận vai trò (.json)...", Icons::codeBraces, ui::exportMatrix);
    }

    /** Rebuilt when shown and something changed; big trees are spaced out by their own cost. */
    void refreshIfVisible() {
        if (!stale || !tree.tree.isShowing() || System.currentTimeMillis() < nextOk) {
            return;
        }
        stale = false;
        long t0 = System.nanoTime();
        tree.rebuild(engine.config().showGhosts);
        report.covered(ui.project == null ? null : ui.project.met());
        report.setData(engine.branches(), engine.groups(), engine.targets());
        long ms = (System.nanoTime() - t0) / 1_000_000;
        nextOk = System.currentTimeMillis() + Math.min(5000, ms * 8);
    }
}
