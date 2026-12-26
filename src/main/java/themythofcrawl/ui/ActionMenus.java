package themythofcrawl.ui;

import java.awt.Component;
import java.util.Collection;
import java.util.List;

import themythofcrawl.app.Engine;
import themythofcrawl.app.GateRules;
import themythofcrawl.app.Resends;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.IdSwap;
import themythofcrawl.core.Resend;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.theme.Theme;

/**
 * What the lists of all pages offer about stopping requests and about sending an API again. V_16.22: every line does its job at once, with the way
 * back, or opens the one place where it is set: Cài đặt > Chặn, Cài đặt > Gửi request, or the form of the API. EDT.
 */
final class ActionMenus {
    private ActionMenus() {
    }

    /** Sending this API again when its object is gone, and what happens to it while crawling: the list under a button. */
    static ClusterMenu forApi(MainPanel ui, ApiGroup g, Collection<RoleResult> rows, Runnable after) {
        ClusterMenu m = ClusterMenu.popup().head(Text.apiLabel(g.gid()), g.method() + " " + Text.shortPath(g.path(), 48), idWords(ui.engine, g));
        gate(m, ui, g, after);
        ids(m, ui, g, rows, after);
        m.cluster(Theme.Cluster.MINOR);
        m.item("Kho ID...", Icons::idPool, () -> IdsForm.open(ui, g));
        m.item("Hàng chờ duyệt...", Icons::hourglass, () -> ui.queue.show());
        return m;
    }

    static String idWords(Engine engine, ApiGroup g) {
        IdSwap.Place p = engine.actsOn(g);
        if (p != null) {
            return "ID " + Text.cut(p.value(), 40) + (engine.actionEngine().isConsumed(p) ? ", đã dùng" : ", còn dùng được");
        }
        List<String> all = engine.actionEngine().detectIds(g.path(), Blob.bytesOf(g.origRequest()));
        return all.isEmpty() ? "Không có ID trong request" : "Không tác động lên ID nào, trong request có " + Text.cut(String.join(", ", all), 40);
    }

    /** Sending again when the object of the request is gone: with the next ID, another one, a new one, or as it is, and what is done without being asked. */
    static void ids(ClusterMenu m, MainPanel ui, ApiGroup g, Collection<RoleResult> picked, Runnable after) {
        Engine engine = ui.engine;
        Collection<RoleResult> rows = picked == null || picked.isEmpty() ? engine.defaultTargets(g, true) : picked;
        byte[] request = g.bare() ? null : Blob.bytesOf(g.origRequest());
        IdSwap.Place on = request == null ? null : engine.actsOn(g);
        List<String> live = engine.actionEngine().live(on);
        String none = request == null ? "chưa có request" : "không có ID";
        m.cluster(Theme.Cluster.SEND).note("Khi gửi lại");
        if (on != null && !live.isEmpty()) {
            m.item("Gửi với ID kế tiếp", Icons::strategySwap, Text.cut(live.get(0), 24), () -> send(ui, g, rows, "Đổi sang ID " + live.get(0) + " rồi gửi", engine::sendWithNextLiveId, after));
        } else {
            m.off("Gửi với ID kế tiếp", Icons::strategySwap, on == null ? none : "Kho ID trống");
        }
        if (request == null || engine.actionEngine().ids(g.path(), request).places().isEmpty()) {
            m.off("Đổi ID rồi gửi...", Icons::edit, none);
        } else {
            m.item("Đổi ID rồi gửi...", Icons::edit, live.isEmpty() ? null : live.size() + " ID", () -> SwapIdForm.open(ui, g, rows, after));
        }
        ApiGroup maker = on == null ? null : engine.resends().maker(g);
        if (maker != null) {
            String by = Text.apiLabel(maker.gid());
            m.item("Gọi API tạo trước rồi gửi", Icons::strategyChain, by, () -> send(ui, g, rows, "Gọi " + by + " " + maker.method() + " " + Text.shortPath(maker.path(), 60)
                    + " trước mỗi lần gửi, mỗi tài khoản một bản ghi mới", engine::sendEachRoleOwnObject, after));
        } else {
            m.off("Gọi API tạo trước rồi gửi", Icons::strategyChain, on == null ? none : "không thấy API tạo");
        }
        if (request != null && engine.actionEngine().refreshUniqueFields(request) != request) {
            m.item("Đổi trường không được trùng rồi gửi", Icons::refresh, "email, mã, tên đăng nhập", () -> send(ui, g, rows,
                    "Mỗi tài khoản có email, mã, tên đăng nhập khác, chỉ lần này", engine::sendFresh, after));
        }
        if (ActionEngine.isActionMethod(g.method()) && request != null) {
            m.item("Gửi y nguyên, không đổi ID", Icons::send, () -> send(ui, g, rows, "Đúng request đang lưu, ID đã dùng cũng gửi", engine::forceRawReplay, after));
        }
        if (ActionEngine.isActionMethod(g.method())) {
            m.item("Cách gửi lại...", Icons::sliders, Resend.of(engine.effectiveActionMode(g)).label, () -> ResendForm.open(ui, g, rows, null));
        }
    }

    private interface Sends {
        void go(ApiGroup g, Collection<RoleResult> rows);
    }

    private static void send(MainPanel ui, ApiGroup g, Collection<RoleResult> rows, String note, Sends how, Runnable after) {
        SiteSend.ask(ui, SiteSend.Plan.of(g, rows).note(note), p -> {
            p.rows().forEach(how::go);
            after(after);
        });
    }

    /** What happens to this API while crawling: wait for the user, hold, let through, or by rule. */
    static void gate(ClusterMenu m, MainPanel ui, ApiGroup g, Runnable after) {
        Engine engine = ui.engine;
        ActionPolicy own = engine.gate().of(g);
        ProxyEffect now = own == null || !own.enabled() ? null : own.proxyEffect();
        String api = Text.apiLabel(g.gid());
        m.cluster(Theme.Cluster.ROLE).note("Khi crawl");
        m.check("Chờ duyệt: dừng ở Burp, đợi bấm Gửi", now == ProxyEffect.INTERCEPT_WAIT, on -> {
            did(ui, on ? api + " sẽ chờ bạn duyệt" : api + " không còn chờ duyệt", engine.gate().api(g, on ? ProxyEffect.INTERCEPT_WAIT : null), after);
            if (on) {
                ui.queue.show();
            }
        });
        m.check("Giữ lại: không gửi đi, trình duyệt nhận 200 giả", now == ProxyEffect.HOLD_SPOOF,
                on -> did(ui, on ? api + " sẽ bị giữ lại" : api + " không còn bị giữ lại", engine.gate().api(g, on ? ProxyEffect.HOLD_SPOOF : null), after));
        m.check("Cho đi thẳng, site trả kết quả thật", now == ProxyEffect.ALLOW_EXPLICIT,
                on -> did(ui, on ? api + " sẽ đi thẳng tới site" : api + " theo thiết lập chung", engine.gate().api(g, on ? ProxyEffect.ALLOW_EXPLICIT : null), after));
        m.item("Luật của API này...", Icons::sliders, own == null ? "chưa có" : now == null ? "đang tắt" : now.label.toLowerCase(java.util.Locale.ROOT), () -> GateRuleForm.api(ui, g, after));
    }

    /** Said with its way back; a change that changed nothing is not said. */
    static void did(MainPanel ui, String said, GateRules.Change c, Runnable after) {
        Runnable back = SettingLines.back(ui, c);
        if (back != null) {
            ui.undoable(said, () -> {
                back.run();
                ui.syncHeader();
            });
        }
        ui.syncHeader();
        after(after);
    }

    private static void after(Runnable r) {
        if (r != null) {
            r.run();
        }
    }

    /** Stopping requests and sending again for the whole workspace. {@code at}: what the guide stands under. */
    static void general(ClusterMenu m, MainPanel ui, Component at, Runnable after) {
        Engine engine = ui.engine;
        int held = engine.proxyQueue().pendingCount(), log = engine.actionGateAuditLog().size();
        long rules = GateList.rules(engine).stream().filter(ActionPolicy::enabled).count();
        m.cluster(Theme.Cluster.ROLE);
        m.item("Thiết lập chặn...", Icons::strategyShield, engine.gate().on() ? "đang bật" : "đang tắt", () -> ui.settings.go(Setting.Part.GATE));
        m.item("Luật riêng...", Icons::sliders, rules == 0 ? "chưa có" : rules + " đang bật", () -> ui.settings.show(GateList.KEY));
        m.item("Hàng chờ duyệt...", Icons::hourglass, held > 0 ? held + " request" : "trống", () -> ui.queue.show());
        m.item("Nhật ký chặn...", Icons::clock, log + " dòng", () -> GateLogForm.open(ui));
        m.item("Thử luật chặn...", Icons::playTest, () -> GateTryForm.open(ui));
        m.check("Giữ lại mọi API thao tác khi crawl", engine.gate().holdsActions(),
                on -> did(ui, on ? "Mọi API thao tác sẽ bị giữ lại" : "Không còn giữ lại mọi API thao tác", engine.gate().holdActions(on), after));
        m.item("Tắt mọi chặn, đặt lại từ đầu", Icons::undo, () -> reset(ui, after));
        m.cluster(Theme.Cluster.SEND);
        m.item("Cách gửi lại...", Icons::strategySwap, Resend.of(engine.config().actionMode).label, () -> ui.settings.show(ResendList.Ways.KEY));
        m.item("Kho ID...", Icons::idPool, engine.actionEngine().pool().count().ids() + " ID", () -> IdsForm.open(ui, null));
        m.cluster(Theme.Cluster.MINOR);
        m.item("Hướng dẫn chặn và gửi lại...", Icons::info, () -> Ui.popover(at, "Chặn và gửi lại", Help.GATE));
    }

    /** No rule, no way of an API or a branch: as a new workspace. The IDs stay. */
    static void reset(MainPanel ui, Runnable after) {
        Resends.Change c = ui.engine.resends().reset();
        if (c.none()) {
            ui.flash("Đang không chặn gì, mọi API được gửi y nguyên");
            return;
        }
        Runnable back = ResendForm.back(ui, c);
        ui.undoable("Đã tắt mọi chặn, mọi API được gửi y nguyên", () -> {
            back.run();
            ui.settings.load();
            ui.syncHeader();
        });
        ui.settings.load();
        ui.syncHeader();
        after(after);
    }
}
