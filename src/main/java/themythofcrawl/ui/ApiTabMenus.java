package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;

import javax.swing.JPopupMenu;

import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.ui.theme.Theme;

/**
 * The lists of Bảng API. V_16.21: "Thao tác" is about what is picked and then about the page; when nothing is picked it is about the page
 * alone. "Lọc", "Bố cục" and "Cột" each have one list.
 */
final class ApiTabMenus {
    private final ApiTab tab;
    private final MainPanel ui;
    private final Engine engine;

    ApiTabMenus(ApiTab tab, MainPanel ui) {
        this.tab = tab;
        this.ui = ui;
        this.engine = ui.engine;
    }

    // =================================================================== Thao tác
    JPopupMenu page() {
        List<ApiGroup> gs = tab.selectedGroups();
        if (gs.isEmpty()) {
            return whole();
        }
        ui.useSource(tab.table);
        ClusterMenu m = ApiMenus.forApis(ui, gs, new ApiMenus.At(tab.barRow.more, 16, 16, List.of(), tab::afterAction));
        m.cluster(Theme.Cluster.MINOR);
        ClusterMenu all = m.sub("Cả trang", Icons::api);
        sending(all);
        kinds(all);
        minor(all);
        folded(m);
        return m.menu();
    }

    /** What is about every API and not about one of them. */
    JPopupMenu whole() {
        ClusterMenu m = ClusterMenu.popup();
        sending(m);
        m.cluster(Theme.Cluster.VIEW);
        ClusterMenu rep = m.sub("Repeater", Icons::repeater);
        rep.item("Chọn vai trò rồi mở...", Icons::target, () -> ui.pushDialog(false, null, null));
        rep.cluster(Theme.Cluster.MINOR).note("Tên tab trong Repeater");
        for (int i = 0; i < MainPanel.REPEATER_MODES.length; i++) {
            int idx = i;
            rep.pick(MainPanel.REPEATER_MODES[i], null, ui.repeaterMode == i, () -> ui.repeaterMode = idx);
        }
        m.cluster(Theme.Cluster.ARRANGE);
        List<String> of = tab.branches();
        String path = of.size() == 1 ? of.get(0) : engine.activeBranch().name();
        branch(m.sub(of.size() == 1 ? "Nhánh đang xem" : "Nhánh đích", Icons::branch), path, of.size() == 1);
        m.cluster(Theme.Cluster.ROLE);
        ActionMenus.general(m.sub("Chặn và gửi lại", Icons::strategyShield), tab.panel, engine, null, tab::afterAction);
        kinds(m.sub("Nhãn, mẫu {id}, loại node", Icons::tag));
        folded(m);
        minor(m);
        return m.menu();
    }

    private void sending(ClusterMenu m) {
        List<ApiGroup> shown = tab.groupModel.rows(), all = engine.groups();
        m.cluster(Theme.Cluster.SEND);
        if (shown.size() < all.size()) {
            m.item("Gửi các API đang hiện", Icons::send, shown.size() + " API", !shown.isEmpty(), () -> ui.send(shown));
        }
        m.item("Gửi các request chưa gửi", Icons::hourglass, "bắt lúc chưa bật Tự gửi", () -> ui.flash("Đã xếp hàng " + ui.sendUnsent() + " request chưa gửi"));
        m.item("Gửi mọi API đã bắt", Icons::sendAll, all.size() + " API", !all.isEmpty(), () -> ui.send(all));
        var q = engine.queue();
        int waiting = q.queued() + q.inFlight();
        m.item("Hủy hàng đợi gửi", Icons::stop, waiting > 0 ? waiting + " request" : "đang trống", waiting > 0, () -> engine.cancelPending("Đã hủy"));
    }

    private void branch(ClusterMenu m, String path, boolean looked) {
        m.full(path);
        m.cluster(Theme.Cluster.VIEW);
        if (looked) {
            m.item("Xem lại mọi nhánh", Icons::show, tab::showAll);
            m.item("Đặt làm nhánh đích", Icons::aim, () -> ui.setDestination(path));
        } else {
            m.item("Chỉ xem nhánh này", Icons::focus, () -> tab.setFocusBranch(path, true));
        }
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Thêm mục con...", Icons::plus, () -> ui.addSubfolder(path));
        m.item("Thêm mục cùng cấp với nhánh đích...", Icons::plus, ui::nextSibling);
        m.item("Đổi tên...", Icons::edit, () -> ui.renameBranchDialog(path));
        m.item("Đổi loại và icon...", Icons::sliders, () -> ui.editNodeTypeDialog(path));
        m.item("Các cấp của nhánh đích...", Icons::gear, () -> LevelsDialog.show(ui.root(), engine));
        m.cluster(Theme.Cluster.ROLE);
        boolean waits = engine.actionEngine().isBranchInterceptWait(path) && engine.actionEngine().isInterceptWaitEnabled();
        m.check("Chờ duyệt: request vào nhánh này phải đợi bấm Gửi", waits, on -> TreeMenus.waitFor(ui, path, on));
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa nhánh...", Icons::trash, () -> ui.deleteBranchDialog(path));
    }

    private void kinds(ClusterMenu m) {
        m.cluster(Theme.Cluster.REPLACE);
        m.item("Các mẫu đã đánh dấu...", Icons::edit, () -> MarkDialogs.list(ui));
        m.item("Quản lý nhãn và API tải lại...", Icons::tag, ui::openTagManager);
        m.item("Loại node và icon...", Icons::sliders, ui::openNodeTypeManager);
        m.item("Cho phép bắt lại API đã bắt", Icons::refresh, engine::resetDedup);
    }

    private void minor(ClusterMenu m) {
        m.cluster(Theme.Cluster.MINOR);
        m.item("Hướng dẫn chép và chọn nhiều...", Icons::info, () -> Ui.popover(tab.barRow.more, "Chép và chọn nhiều", Help.COPY + "\n\n" + Help.SELECT));
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa toàn bộ API và nhánh...", Icons::clean, () -> {
            if (ui.confirmDialog("Xóa mọi API đã bắt, đưa danh sách nhánh về mặc định và cho phép bắt lại từ đầu?\nVị trí giữ chỗ vẫn được nhớ.")) {
                engine.clearAll();
            }
        });
    }

    /** What has no room on the bars now. */
    private void folded(ClusterMenu m) {
        if (tab.barRow.row.folded("export")) {
            export(m.cluster(Theme.Cluster.PUSH).sub("Xuất", Icons::export));
        }
        if (tab.isLayoutFolded()) {
            layout(m.cluster(Theme.Cluster.VIEW).sub("Bố cục", Icons::window));
        }
    }

    // =================================================================== Xuất
    JPopupMenu export() {
        ClusterMenu m = ClusterMenu.popup();
        export(m);
        return m.menu();
    }

    private void export(ClusterMenu m) {
        m.cluster(Theme.Cluster.PUSH);
        m.item("Xuất Excel (.xlsx)...", Icons::excel, ui::exportExcel);
        m.item("Xuất báo cáo (.txt, .md)...", Icons::document, ui::exportHistory);
        m.item("Xuất ma trận vai trò (.json)...", Icons::codeBraces, ui::exportMatrix);
    }

    // =================================================================== Bố cục
    JPopupMenu layout() {
        ClusterMenu m = ClusterMenu.popup();
        layout(m);
        return m.menu();
    }

    private void layout(ClusterMenu m) {
        m.cluster(Theme.Cluster.VIEW);
        keyed(m, "Cây nhánh bên trái", "Ctrl+Alt+1", tab.paneVisible(ApiTab.Pane.TREE), () -> tab.togglePane(ApiTab.Pane.TREE));
        keyed(m, "Khung chi tiết", "Ctrl+Alt+2", tab.paneVisible(ApiTab.Pane.DETAIL), () -> tab.togglePane(ApiTab.Pane.DETAIL));
        keyed(m, "Thanh tìm và lọc", "Ctrl+Alt+3", tab.paneVisible(ApiTab.Pane.TOOLBAR), () -> tab.togglePane(ApiTab.Pane.TOOLBAR));
        keyed(m, "Menu trái có tên", "Ctrl+Alt+M", !ui.shell.railCollapsed(), () -> ui.shell.setRailCollapsed(!ui.shell.railCollapsed()));
        keyed(m, "Thanh trên cùng", "Ctrl+Alt+H", ui.headerVisible(), () -> {
            ui.setHeaderVisible(!ui.headerVisible());
            tab.saveLayout();
        });
        keyed(m, "Hiện từng API trong cây", "", tab.tree.showApis(), () -> tab.setTreeShowsApis(!tab.tree.showApis()));
        m.cluster(Theme.Cluster.VIEW).note("Bố cục có sẵn");
        m.item("Crawl: cây và bảng", Icons::folder, () -> tab.applyPreset("crawl"));
        m.item("Phân tích: bảng và chi tiết", Icons::sliders, () -> tab.applyPreset("analyze"));
        m.item("Tối đa: chỉ Bảng API", Icons::window, "Ctrl+Alt+0", () -> tab.applyPreset("max"));
        m.item("Hiện tất cả", Icons::undo, () -> tab.applyPreset("all"));
    }

    private static void keyed(ClusterMenu m, String text, String keys, boolean on, Runnable run) {
        m.check(text, keys, on, v -> run.run());
    }

    // =================================================================== Cột
    /** The shown ones first; the others in a list of their own, so that nobody has to read twenty lines. */
    JPopupMenu columns() {
        ColumnMemory memory = tab.memory();
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.VIEW).note("Đang hiện, kéo tên cột để đổi chỗ");
        List<Integer> off = new ArrayList<>();
        int shown = tab.table.getColumnCount();
        for (int c : memory.columns()) {
            if (!memory.isColumnVisible(c)) {
                off.add(c);
            } else if (shown > 1) {
                m.check(GroupTableModel.COLS[c], true, on -> memory.setColumnVisible(c, on));
            }
        }
        if (!off.isEmpty()) {
            m.cluster(Theme.Cluster.ARRANGE);
            ClusterMenu more = m.sub("Thêm cột", Icons::plus);
            for (int c : off) {
                more.check(GroupTableModel.COLS[c], false, on -> memory.setColumnVisible(c, on));
            }
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("Đặt lại cột mặc định", Icons::refresh, memory::resetDefaults);
        return m.menu();
    }

    // =================================================================== Lọc
    JPopupMenu filter() {
        ClusterMenu m = ClusterMenu.popup();
        String tag = tab.groupModel.tagFilter();
        m.cluster(Theme.Cluster.ROLE).note("Nhãn");
        m.pick("Mọi nhãn", null, tag == null, () -> tab.filterTag(null));
        m.pick("Đã gắn hoặc có thể là tải lại", null, GroupTableModel.TAG_FILTER_SUSPECTED.equals(tag), () -> tab.filterTag(GroupTableModel.TAG_FILTER_SUSPECTED));
        for (ApiTagCatalog.TagDef d : engine.tagCatalog().all()) {
            m.pick(d.label().isBlank() ? d.id() : d.label(), null, d.id().equalsIgnoreCase(tag), () -> tab.filterTag(d.id())).setToolTipText(d.id());
        }
        m.item("Quản lý nhãn và API tải lại...", Icons::tag, ui::openTagManager);
        List<String> machines = tab.groupModel.machines();
        String machine = tab.groupModel.machineFilter();
        if (machines.size() > 1 || machine != null) {       // V_16.13 (R4): worked on over two computers
            m.cluster(Theme.Cluster.PUSH).note("Làm ở máy");
            m.pick("Mọi máy", null, machine == null, () -> tab.filterMachine(null));
            for (String id : machines) {
                m.pick(engine.machineName(id) + (id.equals(engine.machine()) ? " (máy này)" : ""), null, id.equals(machine), () -> tab.filterMachine(id));
            }
        }
        return m.menu();
    }

    // =================================================================== the lower part
    /** The API that is shown, with the roles that are picked there. */
    ClusterMenu detail() {
        return tab.pane.menu(16, 16);
    }
}
