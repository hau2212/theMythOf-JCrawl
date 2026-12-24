package themythofcrawl.ui;

import java.util.List;

import javax.swing.JPopupMenu;

import themythofcrawl.app.Engine;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: the lists of the Bảng API view: its row of buttons, the "Lọc" button, the roles of one API and its detail bar. */
final class ApiTabMenus {
    private final ApiTab tab;
    private final MainPanel ui;
    private final Engine engine;

    ApiTabMenus(ApiTab tab, MainPanel ui) {
        this.tab = tab;
        this.ui = ui;
        this.engine = ui.engine;
    }

    // =================================================================== the row above the table
    JPopupMenu send() {
        ClusterMenu m = ClusterMenu.popup();
        send(m);
        return m.menu();
    }

    private void send(ClusterMenu m) {
        SendMenus.fill(m, ui, tab.selectedOrScope(), tab.selectedResult());
        m.cluster(Theme.Cluster.SEND);
        m.item("Cả nhánh đang chọn", Icons::sendAll, ui.scope().groups().size() + " API", tab::sendBranchSelection);
        m.item("Các request chưa gửi", Icons::hourglass, "bắt lúc chưa bật Tự gửi", () -> ui.flash("Xếp hàng " + ui.sendUnsent() + " request chưa gửi"));
        m.item("Tất cả API đã bắt", Icons::sendAll, engine.groups().size() + " API", () -> ui.send(engine.groups()));
        m.cluster(Theme.Cluster.DANGER);
        var q = engine.queue();
        int waiting = q.queued() + q.inFlight();
        m.item("Hủy hàng đợi gửi", Icons::stop, waiting > 0 ? waiting + " request" : "đang trống", waiting > 0, () -> engine.cancelPending("Đã hủy"));
    }

    JPopupMenu gate() {
        ClusterMenu m = ClusterMenu.popup();
        gate(m);
        return m.menu();
    }

    private void gate(ClusterMenu m) {
        ActionMenus.general(m, tab.panel, engine, tab.currentGroup(), tab::afterAction);
    }

    JPopupMenu repeater() {
        ClusterMenu m = ClusterMenu.popup();
        repeater(m);
        return m.menu();
    }

    private void repeater(ClusterMenu m) {
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở API đang chọn", Icons::repeater, "Ctrl+R", () -> ui.push(tab.selectedOrScope()));
        m.item("Mở vai trò đang chọn", Icons::role, tab::pushSelectedRoles);
        m.item("Mở cả nhánh đang chọn", Icons::branch, ui.scope().groups().size() + " API", () -> ui.push(ui.scope().groups()));
        m.item("Chọn vai trò rồi mở...", Icons::target, () -> ui.pushDialog(false, null, null));
        m.cluster(Theme.Cluster.MINOR).note("Tên tab trong Repeater");
        for (int i = 0; i < MainPanel.REPEATER_MODES.length; i++) {
            int idx = i;
            m.pick(MainPanel.REPEATER_MODES[i], null, ui.repeaterMode == i, () -> ui.repeaterMode = idx);
        }
    }

    JPopupMenu branch() {
        ClusterMenu m = ClusterMenu.popup();
        String b = ui.selectedBranch();
        String path = b == null || b.isBlank() ? engine.activeBranch().name() : b;
        m.head(Hierarchy.leaf(path), ClusterMenu.shortPath(path, 54)).full(path);
        branch(m, path);
        return m.menu();
    }

    private void branch(ClusterMenu m, String path) {
        m.cluster(Theme.Cluster.VIEW);
        if (tab.focusPath() != null) {
            m.item("Hiện lại mọi nhánh", Icons::focus, tab::clearFocusBranch);
        } else {
            m.item("Chỉ hiện nhánh này", Icons::focus, () -> tab.setFocusBranch(path, true));
        }
        m.item("Xem tất cả API, bỏ lọc nhánh", Icons::show, tab::showAll);
        m.item("Đặt làm nhánh đích", Icons::aim, () -> ui.setDestination(path));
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

    JPopupMenu tools() {
        ClusterMenu m = ClusterMenu.popup();
        tools(m);
        return m.menu();
    }

    private void tools(ClusterMenu m) {
        List<ApiGroup> picked = tab.selectedOrScope();
        String n = picked.size() + " API";
        m.cluster(Theme.Cluster.MINOR);
        m.item("Chép STT và đường dẫn", Icons::document, "Ctrl+Shift+C", () -> ui.copy(picked));
        m.also(Theme.Cluster.ARRANGE).item("Chuyển sang nhánh khác...", Icons::move, n, () -> ui.moveDialog(picked));
        m.also(Theme.Cluster.REPLACE).item("Tạo lại các dòng vai trò", Icons::refresh, n, () -> ui.rebuild(picked));
        m.item("Xem request của tài khoản crawl", Icons::pin, tab::showOriginal);
        m.cluster(Theme.Cluster.PUSH);
        m.item("Xuất Excel (.xlsx)...", Icons::excel, ui::exportExcel);
        m.item("Xuất báo cáo (.txt, .md)...", Icons::export, ui::exportHistory);
        m.item("Xuất ma trận vai trò (.json)...", Icons::codeBraces, ui::exportMatrix);
        m.cluster(Theme.Cluster.MINOR);
        m.item("Các mẫu đã đánh dấu...", Icons::edit, () -> MarkDialogs.list(ui));
        m.item("Quản lý nhãn và API tải lại...", Icons::tag, ui::openTagManager);
        m.item("Loại node và icon...", Icons::sliders, ui::openNodeTypeManager);
        m.item("Cho phép bắt lại API đã bắt", Icons::refresh, engine::resetDedup);
        m.item("Hướng dẫn chép và chọn nhiều...", Icons::info, () -> Ui.popover(tab.panel, "Chép và chọn nhiều", Help.COPY + "\n\n" + Help.SELECT));
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa API đang chọn...", Icons::trash, tab.selectedGroups().size() + " API", !tab.selectedGroups().isEmpty(), () -> ui.delete(tab.selectedGroups()));
        m.item("Xóa toàn bộ API và nhánh...", Icons::clean, () -> {
            if (ui.confirmDialog("Xóa mọi API đã bắt, đưa danh sách nhánh về mặc định và cho phép bắt lại từ đầu?\nVị trí giữ chỗ vẫn được nhớ.")) {
                engine.clearAll();
            }
        });
    }

    /** "Thao tác" when the buttons of the row have no room: the same lists, each one line. */
    JPopupMenu folded() {
        ClusterMenu m = ClusterMenu.popup();
        List<ApiGroup> gs = tab.selectedOrScope();
        if (!gs.isEmpty()) {
            ApiMenus.head(m, engine, gs);
        }
        m.cluster(Theme.Cluster.SEND);
        send(m.sub("Tùy chọn gửi", Icons::send));
        m.cluster(Theme.Cluster.VIEW);
        repeater(m.sub("Repeater", Icons::repeater));
        m.cluster(Theme.Cluster.ARRANGE);
        String b = ui.selectedBranch();
        branch(m.sub("Nhánh đang chọn", Icons::branch), b == null || b.isBlank() ? engine.activeBranch().name() : b);
        m.cluster(Theme.Cluster.ROLE);
        gate(m.sub("Chặn và gửi lại", Icons::strategyShield));
        m.cluster(Theme.Cluster.MINOR);
        tools(m.sub("Công cụ, xuất file", Icons::gear));
        if (tab.isLayoutFolded()) {
            layout(m.sub("Bố cục", Icons::window));
        }
        return m.menu();
    }

    JPopupMenu layout() {
        ClusterMenu m = ClusterMenu.popup();
        layout(m);
        return m.menu();
    }

    private void layout(ClusterMenu m) {
        m.cluster(Theme.Cluster.VIEW);
        keyed(m, "Cây nhánh bên trái", "Ctrl+Alt+1", tab.paneVisible(ApiTab.Pane.TREE), () -> tab.togglePane(ApiTab.Pane.TREE));
        keyed(m, "Khung chi tiết", "Ctrl+Alt+2", tab.paneVisible(ApiTab.Pane.DETAIL), () -> tab.togglePane(ApiTab.Pane.DETAIL));
        keyed(m, "Thanh công cụ của Bảng API", "Ctrl+Alt+3", tab.paneVisible(ApiTab.Pane.TOOLBAR), () -> tab.togglePane(ApiTab.Pane.TOOLBAR));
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

    // =================================================================== Lọc
    JPopupMenu filter() {
        ClusterMenu m = ClusterMenu.popup();
        m.cluster(Theme.Cluster.VIEW).note("Kết quả");
        m.pick("Tất cả", null, tab.activeFilters.isEmpty(), tab::clearAuditFilters);
        Object[][] levels = {{AuditLevel.NONE, "Chưa gửi"}, {AuditLevel.OK, "Đúng hết"}, {AuditLevel.INFO, "Cần xem"},
                {AuditLevel.WARN, "Nghi BAC"}, {AuditLevel.ERROR, "Lỗi"}, {AuditLevel.PENDING, "Chờ xác nhận"}};
        for (Object[] l : levels) {
            m.check((String) l[1], tab.activeFilters.contains((AuditLevel) l[0]), on -> tab.toggleAuditFilter((AuditLevel) l[0]));
        }
        String tag = tab.groupModel.tagFilter();
        m.cluster(Theme.Cluster.ROLE).note("Nhãn");
        m.pick("Mọi nhãn", null, tag == null, () -> tagFilter(null));
        m.pick("Đã gắn hoặc có thể là tải lại", null, GroupTableModel.TAG_FILTER_SUSPECTED.equals(tag), () -> tagFilter(GroupTableModel.TAG_FILTER_SUSPECTED));
        for (ApiTagCatalog.TagDef d : engine.tagCatalog().all()) {
            m.pick(d.label().isBlank() ? d.id() : d.label(), null, d.id().equalsIgnoreCase(tag), () -> tagFilter(d.id())).setToolTipText(d.id());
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
        m.cluster(Theme.Cluster.ARRANGE).note("Phạm vi");
        int view = tab.focusPath() != null ? -1 : tab.viewMode.getSelectedIndex();
        m.pick("Tất cả API", null, view == 0, () -> scope(0));
        m.pick("Chỉ nhánh đang chọn", null, view == 1, () -> scope(1));
        return m.menu();
    }

    private void tagFilter(String id) {
        tab.groupModel.setTagFilter(id);
        tab.updateFilterStrip();
    }

    private void scope(int i) {
        tab.clearFocusBranch();
        tab.viewMode.setSelectedIndex(i);
    }

    // =================================================================== one API
    /** Which role is on screen, and a quick way to one of the last APIs. */
    ClusterMenu roles() {
        ClusterMenu m = ClusterMenu.popup();
        ApiGroup g = tab.currentGroup();
        if (g != null) {
            ApiMenus.head(m, engine, List.of(g));
            m.cluster(Theme.Cluster.ROLE);
            roleLines(m, g);
        }
        m.cluster(Theme.Cluster.VIEW);
        List<ApiGroup> all = engine.groups();
        if (!all.isEmpty()) {
            ClusterMenu last = m.sub("API vừa bắt", Icons::api);
            for (int i = all.size() - 1; i >= Math.max(0, all.size() - 25); i--) {
                ApiGroup x = all.get(i);
                last.item(Text.apiLabel(x.gid()) + ", " + x.method() + " " + Text.shortPath(x.path(), 34), Icons::api, Hierarchy.leaf(x.branch()),
                        () -> tab.select(x, null)).setToolTipText(x.branch());
            }
        }
        look(m);
        return m;
    }

    private void roleLines(ClusterMenu m, ApiGroup g) {
        RoleResult cur = tab.selectedResult();
        for (RoleResult r : g.entries()) {
            m.pick(r.roleName(), r.status() != null ? String.valueOf(r.status()) : Text.nz(String.valueOf(r.state())), r == cur,
                    () -> MainPanel.selectRow(tab.results, tab.resultModel.rowOf(r)));
        }
    }

    private void look(ClusterMenu m) {
        m.check("Dải nút các vai trò", tab.roleTabsShown(), on -> tab.showRoleTabs(on));
        m.check("Thanh chi tiết đầy đủ", tab.isInspectorExpanded(), on -> tab.setInspectorExpanded(on));
    }

    /** The list button of the detail bar: this API, and the bar itself. */
    ClusterMenu detail() {
        ApiGroup g = tab.currentGroup();
        ClusterMenu m = ClusterMenu.popup();
        if (g != null) {
            ApiMenus.head(m, engine, List.of(g));
            m.cluster(Theme.Cluster.ROLE);
            roleLines(m.sub("Vai trò đang xem", Icons::role), g);
            ApiMenus.fill(m, ui, List.of(g), new ApiMenus.At(tab.panel, 16, 16, tab.selectedResults(), tab::afterAction));
            m.cluster(Theme.Cluster.REPLACE);
            m.item("Bỏ phần đang sửa trong khung Request", Icons::undo, tab::resetRequest);
        }
        m.cluster(Theme.Cluster.VIEW);
        look(m);
        return m;
    }
}
