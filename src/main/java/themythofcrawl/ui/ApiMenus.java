package themythofcrawl.ui;

import java.awt.Component;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import themythofcrawl.app.Engine;
import themythofcrawl.app.TagDesk;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: what can be done with one or more APIs, the same list wherever they are picked (tree, table, role rows). The head
 * says which APIs; the lines below never repeat it. Lists open one level, never two.
 */
final class ApiMenus {
    private ApiMenus() {
    }

    /** Which role rows are picked, and where the menu was opened. */
    record At(Component c, int x, int y, Collection<RoleResult> rows, Runnable after) {
        static At of(Component c) {
            return new At(c, 16, 16, List.of(), () -> { });
        }

        RoleResult row() {
            return rows.isEmpty() ? null : rows.iterator().next();
        }
    }

    static ClusterMenu forApis(MainPanel ui, List<ApiGroup> gs, At at) {
        ClusterMenu m = ClusterMenu.popup();
        head(m, ui.engine, gs);
        fill(m, ui, gs, at);
        return m;
    }

    static void head(ClusterMenu m, Engine engine, List<ApiGroup> gs) {
        long waiting = gs.stream().filter(ApiGroup::pending).count();
        String wait = waiting > 0 ? ", " + (gs.size() == 1 ? "" : waiting + " ") + "chờ xác nhận" : "";
        if (gs.size() == 1) {
            ApiGroup g = gs.get(0);
            m.head(Text.apiLabel(g.gid()), g.method() + " " + Text.shortPath(g.path(), 48),
                    Hierarchy.leaf(g.branch()) + ", " + g.results().size() + " vai trò" + wait).full(g.branch() + "\n" + g.method() + " " + g.path());
        } else {
            long places = gs.stream().map(ApiGroup::branch).distinct().count();
            m.head(gs.size() + " API đang chọn", places == 1 ? "Cùng ở " + Hierarchy.leaf(gs.get(0).branch()) + wait : "Từ " + places + " nhánh" + wait);
        }
    }

    static void fill(ClusterMenu m, MainPanel ui, List<ApiGroup> gs, At at) {
        Engine engine = ui.engine;
        if (gs.isEmpty()) {
            m.off("Chưa chọn API", Icons::info, "");
            return;
        }
        boolean one = gs.size() == 1;
        ApiGroup g = gs.get(0);
        List<ApiGroup> list = List.copyOf(gs);
        int requests = list.stream().mapToInt(x -> engine.defaultTargets(x, true).size()).sum();

        m.cluster(Theme.Cluster.SEND);
        m.item("Gửi bằng mọi vai trò", Icons::send, requests + " request", () -> ui.send(list));
        if (!at.rows().isEmpty() && one) {
            m.item(at.rows().size() == 1 ? "Gửi lại vai trò đang chọn" : "Gửi lại " + at.rows().size() + " vai trò đang chọn", Icons::role, () -> {
                SiteSend.send(ui, SiteSend.Plan.of(g, at.rows()));
            });
        }
        ClusterMenu other = m.sub("Gửi cách khác", Icons::sliders);
        other.item("Soạn request...", Icons::edit, () -> ComposerForm.open(at.c(), engine, g, at.row(), at.after()));
        SendMenus.fill(other, ui, list, at.row());

        m.cluster(Theme.Cluster.VIEW);
        if (!at.rows().isEmpty() && one) {
            m.item(at.rows().size() == 1 ? "Mở vai trò đang chọn trong Repeater" : "Mở " + at.rows().size() + " vai trò đang chọn trong Repeater", Icons::repeater,
                    () -> engine.toRepeater(g, List.copyOf(at.rows()), false));
        } else {
            m.item("Mở trong Repeater", Icons::repeater, "Ctrl+R", () -> ui.push(list));
        }

        m.cluster(Theme.Cluster.ARRANGE);
        List<ApiGroup> pending = list.stream().filter(ApiGroup::pending).toList();
        if (!pending.isEmpty()) {
            m.item("Xác nhận vị trí", Icons::check, pending.size() + " API", () -> engine.confirm(pending, ""));
        }
        m.item("Chuyển sang nhánh khác...", Icons::move, one ? null : list.size() + " API", () -> ui.moveDialog(list));
        ClusterMenu sorts = m.sub("Nhóm và nhãn", Icons::cluster);
        if (list.stream().anyMatch(x -> !x.placeHistory().isEmpty())) {
            sorts.item("Đưa về vị trí trước", Icons::undo, () -> ui.revert(list));
        }
        clusters(sorts, ui, list);
        tags(sorts, ui, list);

        ClusterMenu path = m.cluster(Theme.Cluster.REPLACE).sub("Đường dẫn và bản cũ", Icons::clock);
        path.item("Đánh dấu {id} trong đường dẫn...", Icons::edit, one ? null : list.size() + " API", () -> MarkDialog.open(ui, list));
        long kept = list.stream().filter(ApiGroup::recoverableOk).count();
        if (kept > 0) {
            path.item("Lấy lại bản 200", Icons::undo, "không gửi gì" + (kept > 1 ? ", " + kept + " API" : ""), () -> ui.restoreOk(list));
        }
        versions(path, ui, list, at);

        m.cluster(Theme.Cluster.PUSH);
        m.item("Đẩy lên server bản đã lưu...", Icons::upload, one ? null : list.size() + " API", () -> LoggerExportDialog.openGroups(ui, list))
                .setToolTipText("Đẩy request, response đang lưu lên server theo dõi. Không gửi lại tới site");
        m.also(Theme.Cluster.DANGER).item("Đánh dấu lỗi...", Icons::alertMark, g.openBugCount() > 0 ? "đang có " + g.openBugCount() : null,
                () -> BugForm.mark(ui, g, null, at.row() != null && !at.row().original() ? at.row().roleKey() : "", ""));

        m.cluster(Theme.Cluster.ROLE);
        if (one) {
            ClusterMenu block = m.sub("Vai trò, chặn, đổi ID", Icons::strategyShield);
            block.item("Bật, tắt vai trò...", Icons::role, () -> ui.roleScopeDialog(false, RoleScopes.Scope.API, null, list, null));
            ActionMenus.gate(block, at.c(), engine, g, at.rows(), at.after());
            if (ActionEngine.isActionMethod(g.method()) || g.hasFirstOkSnapshot() || !engine.actionEngine().detectIds(g.path(), new byte[0]).isEmpty()) {
                ActionMenus.ids(block, at.c(), engine, g, at.rows(), at.after());
            }
        } else {
            m.item("Bật, tắt vai trò...", Icons::role, () -> ui.roleScopeDialog(false, RoleScopes.Scope.API, null, list, null));
        }
        m.cluster(Theme.Cluster.MINOR);
        more(m.sub("Xem thêm", Icons::info), ui, list, at);
        m.item("Chép STT và đường dẫn", Icons::document, "Ctrl+Shift+C", () -> ui.copy(list));
        m.cluster(Theme.Cluster.DANGER);
        boolean dup = one && !engine.isOrigin(g);
        m.item(dup ? "Xóa lần bắt trùng này" : "Xóa...", Icons::trash, one ? null : list.size() + " API", () -> ui.delete(list));
    }

    /** What is known about the API elsewhere. */
    private static void more(ClusterMenu m, MainPanel ui, List<ApiGroup> list, At at) {
        Engine engine = ui.engine;
        ApiGroup g = list.get(0);
        boolean one = list.size() == 1;
        m.cluster(Theme.Cluster.VIEW);
        m.item("Xem trong Bảng API", Icons::api, () -> ui.jumpToGroup(g));
        m.item("Hỏi đáp...", Icons::chat, g.qa().isEmpty() ? null : "đang có " + g.qa().size(), () -> ui.qaPage.of(g));
        m.item("Các lần bắt...", Icons::dup, () -> CopiesForm.open(ui, g));
        m.item("Vì sao là API mới hoặc trùng", Icons::info, () -> MarkDialogs.why(ui, g));
        m.item("Lịch sử vị trí", Icons::compass, () -> ui.showPlaceOf(g.bookKey()));
        if (one && !engine.numbers().ofList(g)) {
            String stt = engine.numbers().of(g);
            m.item("Sửa STT...", Icons::edit, stt.isEmpty() ? "chưa có" : "đang là " + stt, () -> SttDialog.ask(ui, g));
        }
        if (one && g.target() != null) {
            TargetEntry tg = g.target();
            m.cluster(Theme.Cluster.VIEW).note("Excel dòng " + tg.line() + ", STT " + tg.sttText());
            m.item("Mở file Excel tại dòng này", Icons::excel, () -> ExcelJump.open(ui, tg));
            m.item("Xem dòng này trong Danh sách API", Icons::excel, () -> ui.jumpToTarget(tg));
            m.item("Chép vị trí", Icons::document, ExcelJump.where(engine.targets(), tg), () -> Ui.copyToClipboard(ExcelJump.where(engine.targets(), tg)));
        }
    }

    // =================================================================== parts that other menus use too
    static void place(ClusterMenu m, MainPanel ui, List<ApiGroup> gs) {
        List<ApiGroup> pending = gs.stream().filter(ApiGroup::pending).toList();
        if (!pending.isEmpty()) {
            m.item("Xác nhận vị trí", Icons::check, pending.size() + " API", () -> ui.engine.confirm(pending, ""));
        }
        m.item("Chuyển sang nhánh khác...", Icons::move, gs.size() + " API", !gs.isEmpty(), () -> ui.moveDialog(gs));
        if (gs.stream().anyMatch(g -> !g.placeHistory().isEmpty())) {
            m.item("Đưa về vị trí trước", Icons::undo, () -> ui.revert(gs));
        }
    }

    static void clusters(ClusterMenu m, MainPanel ui, List<ApiGroup> gs) {
        Engine engine = ui.engine;
        m.cluster(Theme.Cluster.ARRANGE);
        if (gs.isEmpty()) {
            m.off("Chưa chọn API", Icons::info, "");
            return;
        }
        m.item("Gom vào nhóm mới...", Icons::plus, gs.size() + " API", () -> ui.createClusterDialog(gs));
        List<GroupCluster> there = engine.clustersInBranch(gs.get(0).branch());
        if (!there.isEmpty()) {
            m.cluster(Theme.Cluster.ARRANGE).note("Thêm vào nhóm có sẵn");
            for (GroupCluster cl : there) {
                m.item(cl.name(), Icons::cluster, cl.size() + " API", () -> {
                    if (engine.addToCluster(cl.id(), gs)) {
                        ui.tick(true);
                        ui.flash("Đã thêm vào nhóm " + cl.name());
                    }
                });
            }
        }
        if (gs.stream().anyMatch(g -> engine.clusterOf(g.gid()) != null)) {
            m.cluster(Theme.Cluster.ARRANGE);
            m.item("Tách khỏi nhóm", Icons::undo, () -> {
                int n = engine.removeFromCluster(gs);
                if (n > 0) {
                    ui.tick(true);
                    ui.flash("Đã tách " + n + " API khỏi nhóm");
                }
            });
        }
    }

    static void tags(ClusterMenu m, MainPanel ui, List<ApiGroup> gs) {
        Engine engine = ui.engine;
        m.cluster(Theme.Cluster.ROLE);
        for (ApiTagCatalog.TagDef def : engine.tagCatalog().all()) {
            m.check(def.label(), !gs.isEmpty() && gs.stream().allMatch(g -> g.hasTag(def.id())), on -> tag(ui, gs, def.id(), on))
                    .setToolTipText(def.description().isBlank() ? null : def.description());
        }
        m.cluster(Theme.Cluster.ROLE);
        m.item("Nhãn mới...", Icons::plus, () -> {
            String s = ui.ask("Tên nhãn mới, ví dụ Thanh toán, Cần hỏi lại", "");
            if (!Text.blank(s)) {
                tag(ui, gs, TagForm.create(engine, s), true);
            }
        });
        m.item("Nhãn và API tải lại...", Icons::gear, ui::openTagManager);
    }

    /** Puts a tag on these APIs or takes it off, with the way back. */
    static void tag(MainPanel ui, List<ApiGroup> gs, String id, boolean on) {
        TagDesk desk = ui.engine.tagDesk();
        TagDesk.Done d = desk.put(gs.stream().map(TagDesk::keyOf).distinct().toList(), id, on);
        ApiTagCatalog.TagDef t = ui.engine.tagCatalog().byId(id);
        String name = t == null ? id : t.label();
        if (d == null) {
            ui.flash(on ? "Các API này đã có nhãn " + name : "JCrawl tự gắn nhãn " + name + " khi API còn lỗi, câu hỏi hoặc ghi chú");
            return;
        }
        ui.tick(true);
        ui.undoable((on ? "Đã gắn nhãn " : "Đã gỡ nhãn ") + name + (d.apis > 1 ? " cho " + d.apis + " API" : ""), () -> {
            desk.undo(d);
            ui.tick(true);
        });
    }

    /** Everything this API was before: the request of the crawl account, and the versions that were replaced. */
    private static void versions(ClusterMenu m, MainPanel ui, List<ApiGroup> gs, At at) {
        Engine engine = ui.engine;
        ApiGroup g = gs.get(0);
        m.cluster(Theme.Cluster.REPLACE);
        m.item("Xem request của tài khoản crawl", Icons::pin, () -> {
            ui.jumpToGroup(g);
            ui.api.showOriginal();
        });
        m.item("Soạn request của tài khoản crawl...", Icons::edit, () -> ComposerForm.open(at.c(), engine, g, g.origResult(), at.after()));
        m.item("Khôi phục request lúc bắt", Icons::undo, g.originalEdited() ? null : "chưa sửa gì", g.originalEdited(), () -> {
            if (ui.confirmDialog("Khôi phục request lúc bắt cho " + Text.apiLabel(g.gid())
                    + "?\nBản đã sửa của tài khoản crawl sẽ bị thay bằng bản lúc bắt.")) {
                engine.restoreCapturedRequest(g);
                ui.tick(true);
                ui.flash("Đã khôi phục request lúc bắt của " + Text.apiLabel(g.gid()));
            }
        });
        m.item("Tạo lại các dòng vai trò", Icons::refresh, gs.size() + " API", () -> ui.rebuild(gs))
                .setToolTipText("Áp dụng lại cấu hình vai trò hiện tại cho các API này");
        List<ApiVersion> old = gs.size() == 1 ? new ArrayList<>(VersionsPane.old(g)) : List.of();
        if (!old.isEmpty()) {
            m.cluster(Theme.Cluster.REPLACE).note("Dùng lại bản đã bị thay, không gửi gì");
            for (ApiVersion v : old) {
                String when = DateTimeFormatter.ofPattern("dd/MM HH:mm").format(Instant.ofEpochMilli(v.replacedMs()).atZone(ZoneId.systemDefault()));
                m.item(v.exchange().status() + " của " + (v.row() == null ? "tài khoản crawl" : v.row()), Icons::undo, when,
                        () -> ui.background("restore-version", () -> engine.useVersion(g, v.id()),
                                ok -> ui.flash(ok ? "Đã dùng lại bản " + v.exchange().status() + ", không gửi gì" : "Không dùng lại được bản này")))
                        .setToolTipText(v.why());
            }
        }
    }
}
