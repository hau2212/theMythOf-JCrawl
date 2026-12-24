package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import javax.swing.JMenu;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Audit;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.theme.Theme;

/**
 * V_8.2: one "Gửi lại" submenu used by the Cây and API tabs, so every send scope is one click away
 * without making the main menu longer: everything / only the crawl account / only roles / one role /
 * only flagged rows / choose roles, plus "Mỗi vai trò 1 bản ghi" for DELETE / PUT sent to many roles.
 */
final class SendMenus {
    private SendMenus() {
    }

    static JMenu build(MainPanel ui, List<ApiGroup> gs, RoleResult nodeRole) {
        JMenu m = ClusterMenu.parent("Gửi cách khác", Icons::sliders, Theme.Cluster.SEND);
        fill(ClusterMenu.in(m), ui, gs, nodeRole);
        return m;
    }

    static void fill(ClusterMenu m, MainPanel ui, List<ApiGroup> gs, RoleResult nodeRole) {
        Engine engine = ui.engine;
        m.cluster(Theme.Cluster.SEND);
        if (gs == null || gs.isEmpty()) {
            m.off("Chưa chọn API", Icons::info, "");
            return;
        }
        int roles = 0;
        int flagged = 0;
        boolean anyAction = false;
        for (ApiGroup g : gs) {
            roles += g.results().size();
            for (RoleResult r : g.results()) {
                if (Audit.level(g, r).flagged()) {
                    flagged++;
                }
            }
            anyAction |= ActionEngine.isActionMethod(g.method());
        }
        String apis = gs.size() == 1 ? Text.apiLabel(gs.get(0).gid()) : gs.size() + " API";

        m.item("Tất cả: tài khoản crawl và mọi vai trò", Icons::sendAll, roles + gs.size() + " request",
                () -> send(ui, gs, g -> engine.defaultTargets(g, true), "tài khoản crawl và vai trò"))
                .setToolTipText("Gửi " + apis + " bằng tài khoản crawl rồi tất cả vai trò đang bật");
        m.item("Chỉ vai trò", Icons::role, roles + " request", () -> send(ui, gs, g -> engine.defaultTargets(g, false), "vai trò"));
        m.item("Chỉ tài khoản crawl", Icons::pin, gs.size() + " request", () -> send(ui, gs, g -> List.of(g.origResult()), "tài khoản crawl"));
        if (nodeRole != null && !nodeRole.original() && gs.size() == 1) {
            m.item("Chỉ " + nodeRole.roleName(), Icons::send, () -> send(ui, gs, g -> List.of(nodeRole), nodeRole.roleName()));
        }
        m.item("Chỉ dòng lỗi hoặc nghi BAC", Icons::alertMark, flagged + " request", flagged > 0,
                () -> send(ui, gs, g -> g.results().stream().filter(r -> Audit.level(g, r).flagged()).toList(), "dòng lỗi hoặc nghi BAC"));
        m.item("Chọn vai trò...", Icons::target, () -> ui.pushDialog(true, new ArrayList<>(gs), apis));
        if (anyAction) {
            ApiGroup first = gs.get(0);
            Engine.PerRolePlan plan = engine.perRolePlan(first, first.results().size() + 1);
            m.item("Mỗi vai trò 1 bản ghi riêng", Icons::strategyChain, plan.hasId() && !plan.enough() ? "thiếu ID" : null, () -> eachItsOwn(ui, gs))
                    .setToolTipText("DELETE, PUT gửi cho nhiều vai trò: mỗi vai trò nhận 1 bản ghi khác nhau (tạo trước hoặc lấy"
                            + " từ Kho ID), tài khoản crawl gửi cuối để đối chứng. " + (gs.size() == 1 ? plan.sentence() : ""));
        }
        m.cluster(Theme.Cluster.SEND);
        m.item("Gửi riêng, không qua Burp", Icons::send, "Logger++ không thấy", () -> quiet(ui, gs))
                .setToolTipText("JCrawl tự gửi thẳng tới site, không qua Burp: Logger, Logger++ không ghi, không đẩy nhầm lên server theo dõi");
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở trong Repeater", Icons::repeater, gs.size() + " API", () -> ui.push(gs));
        m.item("Mở trong Repeater, chọn vai trò...", Icons::target, () -> ui.pushDialog(false, new ArrayList<>(gs), apis));
    }

    private static void quiet(MainPanel ui, List<ApiGroup> gs) {
        Engine engine = ui.engine;
        int rows = 0;
        for (ApiGroup g : gs) {
            rows += engine.defaultTargets(g, true).size();
        }
        if (!SiteSend.ok(ui.root(), gs, rows)) {
            return;
        }
        for (ApiGroup g : gs) {
            engine.replayQuiet(g, engine.defaultTargets(g, true));
        }
        ui.flash("Gửi riêng " + rows + " request (Logger++ không thấy)");
    }

    private static void eachItsOwn(MainPanel ui, List<ApiGroup> gs) {
        List<ApiGroup> actions = gs.stream().filter(g -> ActionEngine.isActionMethod(g.method())).toList();
        if (!SiteSend.ok(ui.root(), gs, actions.stream().mapToInt(g -> g.results().size() + 1).sum())) {
            return;
        }
        for (ApiGroup g : actions) {
            ui.engine.sendEachRoleOwnObject(g, ui.engine.defaultTargets(g, true));
        }
        ui.flash("Mỗi vai trò 1 bản ghi: đang chuẩn bị ID cho " + actions.size() + " API thao tác");
    }

    interface Targets {
        Collection<RoleResult> of(ApiGroup g);
    }

    private static void send(MainPanel ui, List<ApiGroup> gs, Targets targets, String what) {
        int rows = 0;
        java.util.Map<ApiGroup, Collection<RoleResult>> plan = new java.util.LinkedHashMap<>();
        for (ApiGroup g : gs) {
            Collection<RoleResult> t = targets.of(g);
            if (!t.isEmpty()) {
                plan.put(g, t);
                rows += t.size();
            }
        }
        if (!SiteSend.ok(ui.root(), plan.keySet(), rows)) {
            return;
        }
        plan.forEach(ui.engine::replay);
        ui.flash(rows == 0 ? "Không có dòng nào để gửi (" + what + ")"
                : "Xếp hàng gửi " + rows + " request (" + what + ")");
    }
}
