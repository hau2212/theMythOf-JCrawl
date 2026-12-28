package themythofcrawl.ui;

import java.awt.Component;
import java.util.List;
import java.util.Locale;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchColors;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ProjectData;
import themythofcrawl.ui.theme.Theme;

/**
 * Right-click menu of a branch tree (the API tab's, the Cây tab's and the pop-out window's). V_16.15: what the menu is about
 * stands once at the top, so no line is longer than its own words; 18 lines about a branch became 10.
 */
final class TreeMenus {
    private TreeMenus() {
    }

    static void show(MainPanel ui, BranchTree tree, Component c, int x, int y) {
        show(ui, tree, c, x, y, null);
    }

    /** V_16.24: {@code pins} = on one of them, so what can be done with the pin is there too. */
    static void show(MainPanel ui, BranchTree tree, Component c, int x, int y, BranchShort pins) {
        ClusterMenu m = menu(ui, tree, c, x, y, pins);
        if (m != null) {
            m.menu().show(c, x, y);
        }
    }

    /** The menu for what is picked in the tree now, or null when there is nothing to do with it. */
    static ClusterMenu menu(MainPanel ui, BranchTree tree, Component c, int x, int y) {
        return menu(ui, tree, c, x, y, null);
    }

    static ClusterMenu menu(MainPanel ui, BranchTree tree, Component c, int x, int y, BranchShort pins) {
        Node n = tree.selectedNode();
        if (n == null) {
            return null;
        }
        List<ApiGroup> many = tree.selectedGroups();
        ClusterMenu m = ClusterMenu.popup();
        switch (n.kind) {
            case ROOT, FOLDER -> branch(m, ui, tree, n, many, c, pins);
            case HELD_PENDING -> {
                PendingRequest pr = BranchTree.heldOf(n);
                if (pr == null) {
                    return null;
                }
                held(m, ui, pr, tree.selectedHeld());
            }
            case APIS -> {
                if (many.isEmpty()) {
                    return null;
                }
                ApiMenus.head(m, ui.engine, many);
                ApiMenus.fill(m, ui, many, new ApiMenus.At(c, x, y, List.of(), () -> ui.tick(true)));
            }
            case STATICS -> {
                ApiMenus.head(m, ui.engine, many);
                ApiMenus.fill(m, ui, many, new ApiMenus.At(c, x, y, List.of(), () -> ui.tick(true)));
            }
            case CLUSTER -> cluster(m, ui, (GroupCluster) n.payload, many);
            case GROUP, ORIG, ROLE -> {
                ApiGroup g = BranchTree.groupOf(n);
                RoleResult row = n.kind == Node.Kind.ROLE && n.payload instanceof RoleResult rr ? rr : null;
                List<ApiGroup> gs = many.isEmpty() ? List.of(g) : many;
                ApiMenus.head(m, ui.engine, gs);
                ApiMenus.fill(m, ui, gs, new ApiMenus.At(c, x, y, row == null ? List.of() : List.of(row), () -> ui.tick(true)));
            }
            case PLACE -> place(m, ui, (Object[]) n.payload, c, x, y);
            case GHOSTS -> {
                m.head("API đã xóa", "Chỗ của chúng vẫn được giữ, bắt lại thì về đúng chỗ");
                m.cluster(Theme.Cluster.VIEW).item("Xem trong Cần xử lý, Giữ chỗ", Icons::compass, () -> {
                    ui.showPlaces(PlacesPage.Part.KEPT, PlacesPage.Kept.GONE);
                });
            }
            case GHOST -> ghost(m, ui, (PlacementBook.Record) n.payload);
            case MISSINGS, MISSING -> missing(m, ui, n);
            default -> {
                return null;
            }
        }
        return m;
    }

    // =================================================================== nhánh
    private static void branch(ClusterMenu m, MainPanel ui, BranchTree tree, Node n, List<ApiGroup> many, Component c, BranchShort pins) {
        Engine engine = ui.engine;
        boolean folder = n.kind == Node.Kind.FOLDER;
        String path = folder ? n.branch() : null;
        long waiting = many.stream().filter(ApiGroup::pending).count();
        String count = many.size() + " API" + (waiting > 0 ? ", " + waiting + " chờ xác nhận" : "");
        if (folder && Hierarchy.depth(path) > 1) {
            m.head(Hierarchy.leaf(path), ClusterMenu.shortPath(Hierarchy.parent(path), 60), count).full(path);
        } else {
            m.head(folder ? Hierarchy.leaf(path) : "Tất cả nhánh", count);
        }

        m.cluster(Theme.Cluster.VIEW);
        boolean table = tree == ui.api.tree;                          // a click on a branch of the list is the filter already
        List<String> of = table ? ui.api.branches() : ui.treeTab.side.chosen();
        if (folder && tree == ui.treeTab.tree && !(of.size() == 1 && Hierarchy.same(of.get(0), path))) {
            m.item("Chỉ xem nhánh này", Icons::focus, () -> ui.treeTab.setFocusBranch(path, true));
        }
        if (!of.isEmpty()) {
            m.item("Xem lại mọi nhánh", Icons::focus, table ? ui.api::showAll : ui.treeTab::clearFocusBranch);
        }
        if (folder) {
            boolean now = Hierarchy.same(engine.activeBranch().name(), path);
            m.item("Đặt làm nhánh đích", Icons::aim, now ? "đang là đích" : null, !now, () -> ui.setDestination(path));
            pin(m, ui, path);
            if (pins != null) {
                m.item("Đưa lên trên", Icons::arrowUp, "Alt+Lên", pins.canShift(path, -1), () -> pins.shift(path, -1));
                m.item("Đưa xuống dưới", Icons::arrowDown, "Alt+Xuống", pins.canShift(path, 1), () -> pins.shift(path, 1));
            }
        }

        List<PendingRequest> held = tree.selectedHeld();
        m.cluster(Theme.Cluster.SEND);
        boolean part = folder && tree == ui.treeTab.tree && ui.engine.groupsUnder(path).size() > many.size();
        m.item(part ? "Gửi các API ngay trong nhánh" : folder ? "Gửi cả nhánh" : "Gửi tất cả API", Icons::send, many.size() + " API" + (held.isEmpty() ? "" : ", " + held.size() + " chờ duyệt"),
                !many.isEmpty() || !held.isEmpty(), () -> sendBranch(ui, many, held));
        ClusterMenu other = m.sub("Gửi cách khác", Icons::sliders);
        SendMenus.fill(other, ui, many, null);

        m.cluster(Theme.Cluster.ARRANGE);
        if (waiting > 0) {
            List<ApiGroup> pending = many.stream().filter(ApiGroup::pending).toList();
            m.item("Xác nhận vị trí", Icons::check, waiting + " API", () -> engine.confirm(pending, ""));
        }
        m.item("Thêm mục con...", Icons::plus, () -> ui.addSubfolder(path));
        if (folder) {
            ClusterMenu edit = m.sub("Sửa nhánh", Icons::edit);
            edit.item("Đổi tên, chuyển chỗ...", Icons::edit, () -> ui.renameBranchDialog(path));
            edit.item("Đổi loại và icon...", Icons::sliders, () -> ui.editNodeTypeDialog(path));
            edit.item("Đổi màu...", Icons::palette, colourName(engine, path), () -> colours(ui, path).menu().show(c, 24, 24));
            edit.cluster(Theme.Cluster.ARRANGE);
            edit.item("Chuyển API sang nhánh khác...", Icons::move, many.size() + " API", !many.isEmpty(), () -> ui.moveDialog(many));
            edit.item("Đưa API về vị trí trước", Icons::undo, null, many.stream().anyMatch(g -> !g.placeHistory().isEmpty()), () -> ui.revert(many));

            m.cluster(Theme.Cluster.ROLE);
            ClusterMenu rules = m.sub("Vai trò và luật", Icons::strategyShield);
            rules.item("Bật, tắt vai trò...", Icons::role, () -> ui.roleScopeDialog(false, RoleScopes.Scope.BRANCH, List.of(path), null, null));
            boolean waits = engine.gate().branch(path) == ActionPolicy.ProxyEffect.INTERCEPT_WAIT;
            rules.check("Chờ duyệt: request vào nhánh này phải đợi bấm Gửi", waits, on -> waitFor(ui, path, on));
            rules.item("Luật cho nhánh này...", Icons::sliders, engine.gate().ofBranch(path) == null ? "chưa có" : null, () -> GateRuleForm.branch(ui, path, () -> ui.tick(true)));

            m.also(Theme.Cluster.MINOR);
            ClusterMenu copy = m.sub("Chép", Icons::document);
            copy.item("Đường dẫn nhánh", Icons::branch, () -> {
                Ui.copyToClipboard(path);
                ui.flash("Đã chép đường dẫn nhánh");
            });
            copy.item("STT và đường dẫn của các API", Icons::api, many.size() + " API", !many.isEmpty(), () -> ui.copy(many));

            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa nhánh...", Icons::trash, () -> ui.deleteBranchDialog(path));
        }
    }

    static void pin(ClusterMenu m, MainPanel ui, String path) {
        boolean is = ui.engine.pins().has(path);
        m.item(is ? "Bỏ ghim" : "Ghim lên đầu", Icons::pin, () -> ui.pin(path, !is));
    }

    static void waitFor(MainPanel ui, String branch, boolean on) {
        ActionMenus.did(ui, on ? "Đã bật chờ duyệt cho nhánh " + Hierarchy.leaf(branch) + ". Request khớp hiện ngay trên cây, nhãn Chờ duyệt"
                : "Đã tắt chờ duyệt cho nhánh " + Hierarchy.leaf(branch), ui.engine.gate().branch(branch, on ? ActionPolicy.ProxyEffect.INTERCEPT_WAIT : null), null);
    }

    static void sendBranch(MainPanel ui, List<ApiGroup> many, List<PendingRequest> held) {
        if (!held.isEmpty() && HeldSend.go(ui, held, ResolutionKind.FORWARD).stopped()) {
            return;
        }
        if (!many.isEmpty()) {
            ui.send(many);
        }
    }

    // =================================================================== màu nhánh
    private static String colourName(Engine engine, String path) {
        String cur = engine.explicitBranchColor(path);
        if (cur == null) {
            return "tự động";
        }
        int i = BranchColors.PALETTE.indexOf(cur);
        return i < 0 ? "không tô" : BranchColors.PALETTE_NAMES.get(i).toLowerCase(Locale.ROOT);
    }

    /** V_12.8: one colour for a branch and everything inside it. */
    static ClusterMenu colours(MainPanel ui, String path) {
        Engine engine = ui.engine;
        String cur = engine.explicitBranchColor(path);
        ClusterMenu m = ClusterMenu.popup().head("Màu của " + Hierarchy.leaf(path), "Áp dụng cho cả các mục bên trong").full(path);
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Tự động", Icons::palette, (cur == null ? "đang dùng, " : "") + BranchColors.Source.of(engine.config().treeColorSource).label.toLowerCase(Locale.ROOT),
                () -> colour(ui, path, null, "tự động"));
        m.cluster(Theme.Cluster.ARRANGE);
        for (int i = 0; i < BranchColors.PALETTE.size(); i++) {
            String key = BranchColors.PALETTE.get(i);
            String name = BranchColors.PALETTE_NAMES.get(i);
            m.item(name, (col, size) -> Icons.palette(BranchColorPainter.token(Theme.current(), key, 1).base(), size), key.equals(cur) ? "đang dùng" : null,
                    () -> colour(ui, path, key, name));
        }
        m.cluster(Theme.Cluster.MINOR);
        m.item("Không tô nhánh này", Icons::hide, BranchColors.NONE.equals(cur) ? "đang dùng" : null, () -> colour(ui, path, BranchColors.NONE, "không tô"));
        return m;
    }

    private static void colour(MainPanel ui, String path, String key, String name) {
        ui.engine.setBranchColor(path, key);
        ui.tick(true);
        ui.flash("Màu của " + Hierarchy.leaf(path) + ": " + name.toLowerCase(Locale.ROOT));
    }

    // =================================================================== request đang chờ duyệt
    private static void held(ClusterMenu m, MainPanel ui, PendingRequest pr, List<PendingRequest> picked) {
        Engine engine = ui.engine;
        m.head(pr.method() + " " + Text.shortPath(pr.path(), 44), engine.classifyHeld(pr)).full(pr.method() + " " + pr.path());
        m.cluster(Theme.Cluster.SEND);
        m.item("Gửi tới site ngay", Icons::send, () -> HeldSend.go(ui, List.of(pr), ResolutionKind.FORWARD));
        m.item("Gửi riêng, không qua Burp", Icons::send, "Logger++ không thấy", () -> HeldSend.go(ui, List.of(pr), ResolutionKind.FORWARD_QUIET));
        m.item("Gửi và từ nay cho đi thẳng", Icons::check,
                () -> HeldSend.always(ui, List.of(pr), ActionPolicy.ProxyEffect.ALLOW_EXPLICIT, () -> HeldSend.go(ui, List.of(pr), ResolutionKind.FORWARD)));
        int all = engine.proxyQueue().pendingCount();
        if (picked.size() > 1 || all > 1) {
            m.cluster(Theme.Cluster.SEND);
        }
        if (picked.size() > 1) {
            m.item("Gửi các request đang chọn", Icons::sendAll, picked.size() + " request", () -> HeldSend.go(ui, picked, ResolutionKind.FORWARD));
            m.item("Gửi riêng các request đang chọn", Icons::sendAll, picked.size() + " request", () -> HeldSend.go(ui, picked, ResolutionKind.FORWARD_QUIET));
        }
        if (all > 1) {
            m.item("Gửi tất cả request đang chờ", Icons::sendAll, all + " request", () -> HeldSend.go(ui, engine.proxyQueue().pending(), ResolutionKind.FORWARD));
            m.item("Gửi riêng tất cả request đang chờ", Icons::sendAll, all + " request", () -> HeldSend.go(ui, engine.proxyQueue().pending(), ResolutionKind.FORWARD_QUIET));
        }
        m.cluster(Theme.Cluster.ROLE);
        m.item("Giữ trên cây", Icons::strategyShield, "không gửi đi", () -> HeldSend.go(ui, List.of(pr), ResolutionKind.HOLD_AND_SPOOF));
        m.item("Hàng chờ...", Icons::hourglass, all + " request", () -> ui.queue.show());
        m.cluster(Theme.Cluster.DANGER);
        m.item("Hủy request này", Icons::stop, "không gửi đi", () -> HeldSend.go(ui, List.of(pr), ResolutionKind.DROP));
    }

    // =================================================================== nhóm, chỗ, API đã xóa, API còn thiếu
    private static void cluster(ClusterMenu m, MainPanel ui, GroupCluster cl, List<ApiGroup> many) {
        Engine engine = ui.engine;
        m.head(cl.name(), "Nhóm, " + many.size() + " API");
        m.cluster(Theme.Cluster.VIEW);
        m.item(cl.collapsed() ? "Mở rộng" : "Thu gọn", cl.collapsed() ? Icons::chevronsDown : Icons::chevronsUp, () -> {
            engine.toggleClusterCollapsed(cl.id());
            ui.tick(true);
        });
        m.item("Mở trong Repeater", Icons::repeater, many.size() + " API", !many.isEmpty(), () -> ui.push(many));
        m.cluster(Theme.Cluster.SEND);
        m.item("Gửi cả nhóm", Icons::send, many.size() + " API", !many.isEmpty(), () -> ui.send(many));
        SendMenus.fill(m.sub("Gửi cách khác", Icons::sliders), ui, many, null);
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Đổi tên...", Icons::edit, () -> ui.editClusterDialog(cl));
        m.item("Gỡ nhóm", Icons::undo, "API giữ nguyên chỗ", () -> {
            engine.dissolveCluster(cl.id());
            ui.tick(true);
            ui.flash("Đã gỡ nhóm " + cl.name() + ", các API giữ nguyên vị trí");
        });
        m.cluster(Theme.Cluster.ROLE);
        ApiMenus.tags(m.sub("Nhãn", Icons::tag), ui, many);
        m.cluster(Theme.Cluster.MINOR);
        m.item("Chép STT và đường dẫn", Icons::document, many.size() + " API", !many.isEmpty(), () -> ui.copy(many));
    }

    private static void place(ClusterMenu m, MainPanel ui, Object[] p, Component c, int x, int y) {
        ApiGroup g = (ApiGroup) p[0];
        String place = (String) p[1];
        boolean old = "old".equals(p[2]);
        m.head(Text.apiLabel(g.gid()), (old ? "Vị trí cũ: " : "Vừa gặp ở: ") + ClusterMenu.shortPath(place, 46)).full(place);
        m.cluster(Theme.Cluster.ARRANGE);
        if (old) {
            m.item("Giữ ở vị trí cũ", Icons::check, () -> ui.engine.confirm(List.of(g), "giữ ở vị trí cũ"));
        } else {
            m.item("Chuyển sang nơi vừa gặp", Icons::move, () -> ui.engine.moveToPath(List.of(g), place, "chọn nơi vừa gặp"));
        }
        m.item("Chuyển sang nhánh khác...", Icons::folder, () -> ui.moveDialog(List.of(g)));
        m.cluster(Theme.Cluster.VIEW);
        m.item("Các lần bắt...", Icons::dup, () -> CopiesForm.open(ui, g));
        m.item("Lịch sử vị trí", Icons::compass, () -> ui.showPlaceOf(g.bookKey()));
    }

    private static void ghost(ClusterMenu m, MainPanel ui, PlacementBook.Record r) {
        m.head("API đã xóa", "Giữ chỗ ở: " + (r.place == null ? "chưa có" : ClusterMenu.shortPath(r.place, 46))).full(r.place);
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Sửa vị trí giữ chỗ...", Icons::edit, () -> ui.places.editPlace(r));
        m.item("Cho phép bắt lại ngay", Icons::refresh, () -> ui.flash("Đã xóa " + ui.engine.allowRecapture(r.key) + " khóa chống trùng"));
        m.cluster(Theme.Cluster.VIEW);
        m.item("Lịch sử vị trí", Icons::compass, () -> ui.showPlaceOf(r.key));
        m.cluster(Theme.Cluster.DANGER);
        m.item("Quên giữ chỗ", Icons::trash, "lần sau vào nhánh đích", () -> ui.engine.forgetPlace(r.key));
    }

    private static void missing(ClusterMenu m, MainPanel ui, Node n) {
        ProjectData.Row r = n.kind == Node.Kind.MISSING && n.payload instanceof ProjectData.Row row ? row : null;
        m.head(r == null ? "API chưa gọi" : Text.shortPath(r.path, 48), "Có trong danh sách chuẩn, tài khoản đang mở chưa gọi").full(r == null ? null : r.path);
        m.cluster(Theme.Cluster.VIEW);
        m.item("Xem trong Danh sách API", Icons::excel, () -> {
            if (r == null) {
                ui.selectTab(ui.listPage.panel);
            } else {
                ui.listPage.reveal(r.id);
            }
        });
        if (r != null && r.fromServer()) {
            m.item("Mở trang Server", Icons::globe, () -> ui.selectTab(ui.server.panel));
        }
        if (r != null && !r.fromServer()) {
            String me = ui.project.myLetter();
            m.cluster(Theme.Cluster.ROLE).note("Đặt tay cho tài khoản " + me);
            m.item("Không test, ngoài phạm vi", Icons::hide, () -> ui.project.mark(r.id, me, AccStatus.OOS, ""));
            m.item("Bị chặn, đã thử tay", Icons::stop, () -> ui.project.mark(r.id, me, AccStatus.DENIED, ""));
        }
        m.cluster(Theme.Cluster.MINOR);
        if (r != null) {
            m.item("Chép đường dẫn", Icons::document, () -> Ui.copyToClipboard(r.path));
        }
        m.item("Ẩn các dòng này trong cây", Icons::hide, () -> {
            ui.project.setShowMissing(false);
            ui.treeTab.refreshIfVisible();
        });
    }
}
