package themythofcrawl.ui;

import java.awt.Desktop;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JMenuItem;
import javax.swing.JOptionPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: what opens from the parts of the {@link TopBar}: the target branch, the counts, the work that waits, the project. */
final class TopMenus {
    private final MainPanel ui;
    private final Engine engine;

    TopMenus(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
    }

    // =================================================================== Nhánh đích
    ClusterMenu destination() {
        String now = engine.activeBranch().name();
        ClusterMenu m = ClusterMenu.popup().head(Hierarchy.leaf(now), ClusterMenu.shortPath(Hierarchy.parent(now), 54), "Request mới bắt được sẽ vào nhánh này");
        m.cluster(Theme.Cluster.VIEW);
        m.item("Chọn nhánh khác...", Icons::folder, ui::pickDestination);
        m.item("Lấy nhánh đang chọn trong cây", Icons::branch, ui::destinationFromTree);
        m.item("Lên một cấp", Icons::arrowUp, () -> ui.setDestination(Hierarchy.parent(now)));
        List<String> recent = new ArrayList<>(engine.recentDestinations());
        recent.remove(now);
        if (!recent.isEmpty()) {
            m.cluster(Theme.Cluster.VIEW).note("Vừa dùng");
            for (String p : recent.subList(0, Math.min(6, recent.size()))) {
                m.item(Hierarchy.leaf(p), Icons::clock, Hierarchy.leaf(Hierarchy.parent(p)), () -> ui.setDestination(p)).setToolTipText(p);
            }
        }
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Thêm mục con...", Icons::plus, () -> ui.addSubfolder(now));
        m.item("Thêm mục cùng cấp...", Icons::plus, ui::nextSibling);
        m.item("Đổi tên, sửa đường dẫn...", Icons::edit, () -> {
            Branch b = engine.activeBranch();
            String n = ui.ask("Sửa đường dẫn của nhánh đích (API trong nhánh này đổi theo):", b.name());
            if (n != null && !n.isBlank()) {
                engine.renameBranch(b.id(), n);
            }
        });
        m.item("Đổi loại và icon...", Icons::sliders, () -> ui.editNodeTypeDialog(now));
        m.item("Thêm, xóa, đổi thứ tự các cấp...", Icons::gear, () -> LevelsDialog.show(ui.root(), engine));
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa nhánh đích...", Icons::trash, () -> ui.deleteBranchDialog(now));
        return m;
    }

    // =================================================================== n API
    ClusterMenu status() {
        Engine.Stats st = engine.stats();
        ClusterMenu m = ClusterMenu.popup().head(st.apis() + " API đã bắt");
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở Bảng API", Icons::api, st.apis() + " API", () -> ui.selectTab(ui.api.panel));
        m.item("Xem theo thời gian", Icons::branch, st.branches() + " nhánh", () -> ui.selectTab(ui.history.panel));
        String met = ui.project.metText();
        if (!met.isEmpty()) {
            m.item("So với file chuẩn", Icons::excel, "đã gặp " + met, () -> ui.openList(ApiList.View.FILE));
        }
        m.cluster(Theme.Cluster.ROLE);
        m.item("Vai trò đang bật", Icons::role, engine.roles().enabledCount() + " / " + engine.roles().count(), () -> ui.selectTab(ui.roles.panel));
        if (st.info() > 0) {
            m.item("API lệch hoặc lỗi quyền", Icons::warn, st.info() + " API", () -> {
                ui.selectTab(ui.api.panel);
                ui.api.filterLevel(AuditLevel.INFO);
            });
        }
        m.cluster(Theme.Cluster.MINOR);
        if (st.hidden() > 0) {
            m.item("API trùng đang ẩn", Icons::hide, st.hidden() + " API", () -> ui.showAudit(2));
        }
        int skipped = engine.skippedCount();
        if (skipped > 0) {
            m.item("Request đã bỏ qua", Icons::filter, String.valueOf(skipped), () -> ui.selectTab(ui.log.panel))
                    .setToolTipText("Lần gần nhất: " + engine.lastSkipReason());
        }
        m.item("Bảng chú giải màu và nhãn...", Icons::info, () -> Ui.popover(ui.top.menu, "Màu và nhãn", Help.COLORS));
        return m;
    }

    // =================================================================== n cần xử lý
    /** The same number as on the rail (B8): the kinds of the inbox with their counts, then the quick answers. */
    ClusterMenu todo() {
        int total = ui.inbox.total();
        ClusterMenu m = ClusterMenu.popup().head(total > 0 ? total + " việc cần xử lý" : "Không còn việc nào cần xử lý",
                total > 0 ? "Bấm một dòng để tới đúng chỗ xử lý" : "");
        m.cluster(Theme.Cluster.ROLE);
        int[] counts = ui.inbox.counts();
        List<Inbox.Kind> kinds = ui.inbox.kinds();
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0) {
                Inbox.Kind k = kinds.get(i);
                m.item(k.title(), Icons::hourglass, counts[i] + (k.counted() ? "" : ", không tính"), k.open()).setToolTipText(k.hint());
            }
        }
        m.item("Mở Hộp việc", Icons::compass, "Ctrl+3", () -> ui.selectTab(ui.inbox.panel));
        List<ApiGroup> pending = engine.pendingGroups();
        int n = pending.size();
        if (n > 0) {
            int dups = (int) pending.stream().filter(ApiGroup::dupPending).count();
            m.cluster(Theme.Cluster.ARRANGE).note("Cả " + n + " API đang chờ xếp chỗ");
            m.item("Giữ chỗ hiện tại", Icons::check, () -> engine.confirm(engine.pendingGroups(), "xác nhận tất cả"));
            m.item("Chuyển sang nhánh khác...", Icons::move, () -> ui.moveDialog(engine.pendingGroups()));
            m.item("Lọc trong Bảng API", Icons::filter, () -> {
                ui.selectTab(ui.api.panel);
                ui.api.filterPending();
            });
            if (dups > 0) {
                m.also(Theme.Cluster.REPLACE).item("Ẩn các API trùng, vẫn lưu", Icons::hide, dups + " API",
                        () -> engine.hide(engine.pendingGroups().stream().filter(ApiGroup::dupPending).toList(), "không giữ"));
            }
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa " + n + " API đang chờ...", Icons::trash, () -> {
                if (ui.confirmDialog("Xóa " + engine.pendingGroups().size() + " API đang chờ xác nhận?")) {
                    engine.remove(engine.pendingGroups(), "bỏ API chờ xác nhận");
                }
            });
        }
        return m;
    }

    // =================================================================== dự án, workspace, hai máy
    ClusterMenu project() {
        return project(true);
    }

    /** {@code disk}: also the projects and workspaces that are found by reading folders. */
    ClusterMenu project(boolean disk) {
        Path ws = Path.of(engine.workspaceLocation());
        Path dir = ProjectStore.projectDirOf(ws);
        String name = ui.project.ready() ? ui.project.config().name : dir.getFileName().toString();
        ClusterMenu m = ClusterMenu.popup().head(name, "Đang mở workspace " + engine.workspaceName());
        m.cluster(Theme.Cluster.VIEW);
        m.item("Dự án mới...", Icons::plus, "tách hẳn", ui::newProject);
        m.item("Mở dự án...", Icons::folder, ui::openProjectDialog);
        ClusterMenu recent = m.sub("Dự án gần đây", Icons::clock);
        int shown = 0;
        for (Path p : disk ? ui.workspaces.recentProjects() : List.<Path>of()) {
            if (!same(p, dir)) {
                recent.item(String.valueOf(p.getFileName()), Icons::folder, () -> ui.openProject(p)).setToolTipText(p.toString());
                shown++;
            }
        }
        if (shown == 0) {
            recent.off("Chưa có dự án nào khác", Icons::info, "");
        }
        ClusterMenu mine = m.sub("Workspace của dự án này", Icons::folder);
        mine.note("Mỗi tài khoản web một workspace");
        for (Workspaces.Info i : disk ? Workspaces.inProject(dir) : List.<Workspaces.Info>of()) {
            boolean cur = same(i.dir(), ws);
            JMenuItem it = mine.item(i.name(), cur ? Icons::check : Icons::folder, (cur ? "đang mở, " : "") + i.apis() + " API",
                    () -> ui.openWorkspace(ui.workspaces.open(i.dir())));
            it.setEnabled(!cur);
        }
        mine.cluster(Theme.Cluster.ARRANGE);
        mine.item("Tài khoản web tiếp theo...", Icons::plus, "giữ cây nhánh, Excel", () -> ui.excel.familyTab.createChild());
        mine.item("Workspace trống...", Icons::plus, () -> {
            String n = ui.ask("Tên workspace mới (tài khoản web, ví dụ staff) trong dự án " + name + ":", "staff");
            if (n != null && !n.isBlank()) {
                ui.openWorkspace(ui.workspaces.createIn(dir, name, n.trim()));
            }
        });

        m.cluster(Theme.Cluster.PUSH);
        ClusterMenu two = m.sub("Làm trên hai máy", Icons::strategySwap);
        carryItems(two);
        m.item("Làm chung với nhóm...", Icons::users, () -> TeamWizard.open(ui));
        int unseen = ui.excel.overview != null ? ui.excel.overview.lastUnseen() : 0;
        m.item("Tổng quan dự án", Icons::excel, unseen > 0 ? unseen + " mới" : null, () -> {
            ui.selectTab(ui.excel.panel);
            ui.excel.showOverview();
        });

        m.cluster(Theme.Cluster.MINOR);
        m.item("Mở thư mục dự án", Icons::folder, () -> openFolder(dir.toFile()));
        m.item("Chuyển dự án sang thư mục khác...", Icons::move, () -> ProjectDialogs.moveProject(ui));
        ClusterMenu more = m.sub("Tìm, mở, xóa workspace", Icons::gear);
        more.item("Thêm workspace từ file...", Icons::download, () -> CarryDialogs.add(ui));
        more.item("Tìm workspace cũ trên máy...", Icons::search, ui::findOldWorkspaces);
        more.item("Mở workspace bất kỳ trong thư mục gốc...", Icons::folder, this::openAny);
        more.item("Mở thư mục của workspace đang mở", Icons::folder, () -> openFolder(new File(engine.workspaceLocation())));
        more.item("Đổi thư mục gốc...", Icons::pin, ui::changeRootFolder);
        more.cluster(Theme.Cluster.DANGER);
        more.item("Xóa một workspace khác...", Icons::trash, this::deleteOther);
        return m;
    }

    private static boolean same(Path a, Path b) {
        return a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
    }

    private void openFolder(File f) {
        try {
            Desktop.getDesktop().open(f);
        } catch (Exception e) {
            Ui.copyToClipboard(f.toString());
            ui.flash("Không mở được thư mục, đã chép đường dẫn: " + f);
        }
    }

    private void openAny() {
        List<Workspaces.Info> list = ui.workspaces.list();
        if (list.isEmpty()) {
            ui.info("Chưa có workspace nào trong " + ui.workspaces.base());
            return;
        }
        List<String> names = list.stream().map(i -> i.project() + " / " + i.name() + " (" + i.apis() + " API)").toList();
        Object pick = Ask.showInputDialog(Ui.ownerWindow(ui.root()), "Mở workspace:", Text.EXT_NAME, JOptionPane.QUESTION_MESSAGE, null,
                names.toArray(), null);
        if (pick != null) {
            ui.openWorkspace(ui.workspaces.open(list.get(names.indexOf(pick)).dir()));
        }
    }

    private void deleteOther() {
        List<Workspaces.Info> list = ui.workspaces.list().stream()
                .filter(i -> !i.dir().toAbsolutePath().toString().equals(engine.workspaceLocation())).toList();
        if (list.isEmpty()) {
            ui.info("Không có workspace nào khác.");
            return;
        }
        List<String> names = list.stream().map(i -> i.project() + " / " + i.name()).toList();
        Object pick = Ask.showInputDialog(Ui.ownerWindow(ui.root()), "Xóa workspace (không xóa được workspace đang mở):", Text.EXT_NAME,
                JOptionPane.WARNING_MESSAGE, null, names.toArray(), null);
        if (pick == null) {
            return;
        }
        Workspaces.Info i = list.get(names.indexOf(pick));
        if (ui.confirmDialog("Xóa vĩnh viễn workspace \"" + pick + "\" (" + i.apis() + " API)?")) {
            ui.workspaces.delete(i.dir());
            ui.flash("Đã xóa workspace " + pick);
        }
    }

    /** The chip of a child copy. */
    ClusterMenu carry() {
        Carry.State s = ui.carry.state;
        ClusterMenu m = ClusterMenu.popup().head("Bản con của " + s.parent().name(), "Bản cha ở máy " + s.parent().machine());
        m.cluster(Theme.Cluster.PUSH);
        carryItems(m);
        return m;
    }

    private void carryItems(ClusterMenu m) {
        Carry.State s = ui.carry.state;
        if (s.child()) {
            m.item("Trả về bản cha...", Icons::upload, s.parent().machine(), () -> CarryDialogs.giveBack(ui));
        } else {
            m.item("Tạo bản con mang đi...", Icons::upload, () -> CarryDialogs.makeChild(ui));
            m.item("Bản con đang ở ngoài...", Icons::folder, String.valueOf(s.out().size()), () -> CarryDialogs.children(ui));
        }
        m.item("Gộp một workspace khác vào đây...", Icons::strategySwap, () -> CarryDialogs.mergeOther(ui));
        if (s.last() != null) {
            m.item("Hoàn tác lần gộp gần nhất...", Icons::undo, "từ " + Json.str(s.last().info(), "from", "?"), () -> CarryDialogs.undo(ui));
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("So cài đặt với dự án...", Icons::gear, () -> CarryDialogs.settingsAgain(ui));
        m.item("Xuất workspace ra file...", Icons::export, () -> CarryDialogs.export(ui));
        m.item("Tên máy này...", Icons::edit, ui.carry.me().named() ? ui.carry.me().name() : "chưa đặt", () -> CarryDialogs.renameMachine(ui));
        if (s.child()) {
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa bản con khỏi máy này...", Icons::trash, () -> CarryDialogs.deleteChild(ui));
        }
    }
}
