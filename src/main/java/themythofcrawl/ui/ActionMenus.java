package themythofcrawl.ui;

import java.awt.Component;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.swing.JPopupMenu;

import themythofcrawl.app.Engine;
import themythofcrawl.core.IdSwap;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.theme.Theme;

/**
 * Streamlined Action API right-click &amp; toolbar menu v2.1:
 * replaces the legacy 18-item cryptic PP1..PP4 menu with 5 crystal-clear actions
 * backed by the visual 4-tab {@link ActionWorkbenchDialog}.
 */
public final class ActionMenus {
    private ActionMenus() {
    }

    /** Sending this API again when its object is gone, and what happens to it while crawling: the list under a button. */
    static ClusterMenu forApi(Component parent, Engine engine, ApiGroup g, Collection<RoleResult> explicitTargets, Runnable onAfterAction) {
        ClusterMenu m = ClusterMenu.popup().head(Text.apiLabel(g.gid()), g.method() + " " + Text.shortPath(g.path(), 48), idWords(engine, g));
        ids(m, parent, engine, g, explicitTargets, onAfterAction);
        gate(m, parent, engine, g, explicitTargets, onAfterAction);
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

    /** Sending again when the object of the request is gone: the next ID, another one, a new one, or as it was at 200. */
    static void ids(ClusterMenu m, Component parent, Engine engine, ApiGroup g, Collection<RoleResult> explicitTargets, Runnable onAfterAction) {
        Collection<RoleResult> targets = explicitTargets == null || explicitTargets.isEmpty() ? engine.defaultTargets(g, true) : explicitTargets;
        IdSwap.Place current = engine.actsOn(g);
        List<String> live = engine.actionEngine().live(current);
        m.cluster(Theme.Cluster.SEND);
        if (current != null && !live.isEmpty()) {
            m.item("Gửi với ID kế tiếp", Icons::strategySwap, live.get(0), () -> {
                SiteSend.ask(MainPanel.forEngine(engine), SiteSend.Plan.of(g, targets).note("Đổi sang ID " + live.get(0) + " rồi gửi"), p -> {
                    p.rows().forEach(engine::sendWithNextLiveId);
                    after(onAfterAction);
                });
            });
        } else {
            m.off("Gửi với ID kế tiếp", Icons::strategySwap, current == null ? "không có ID" : "Kho ID trống");
        }
        if (g.bare() || engine.actionEngine().ids(g.path(), Blob.bytesOf(g.origRequest())).places().isEmpty()) {
            m.off("Đổi ID rồi gửi...", Icons::edit, g.bare() ? "chưa có request" : "không có ID");
        } else {
            m.item("Đổi ID rồi gửi...", Icons::edit, live.isEmpty() ? null : live.size() + " ID", () -> SwapIdForm.open(MainPanel.forEngine(engine), g, targets, onAfterAction));
        }
        m.item("Tạo trước để lấy ID mới...", Icons::strategyChain, () -> ActionWorkbenchDialog.show(parent, engine, g, targets,
                ActionWorkbenchDialog.TAB_CHAIN, onAfterAction));
        m.item("Bằng chứng 200 và cách gửi lại...", Icons::strategySnapshot, g.hasFirstOkSnapshot() ? "đã có " + g.firstOkStatus() : null,
                () -> ActionWorkbenchDialog.show(parent, engine, g, targets, ActionWorkbenchDialog.TAB_LOCK200, onAfterAction));
        m.item("Kho ID...", Icons::idPool, () -> ActionWorkbenchDialog.show(parent, engine, g, targets, ActionWorkbenchDialog.TAB_POOL, onAfterAction));
    }

    /** What happens to this API while crawling: wait for the user, hold, let through, or by rule. */
    static void gate(ClusterMenu m, Component parent, Engine engine, ApiGroup g, Collection<RoleResult> explicitTargets, Runnable onAfterAction) {
        Collection<RoleResult> targets = explicitTargets == null || explicitTargets.isEmpty() ? engine.defaultTargets(g, true) : explicitTargets;
        ActionPolicy own = engine.gate().of(g);
        ActionPolicy.ProxyEffect now = own == null || !own.enabled() ? null : own.proxyEffect();
        m.cluster(Theme.Cluster.ROLE);
        m.check("Chờ duyệt: dừng ở Burp, đợi bấm Gửi", now == ActionPolicy.ProxyEffect.INTERCEPT_WAIT, on -> {
            engine.gate().api(g, on ? ActionPolicy.ProxyEffect.INTERCEPT_WAIT : null);
            if (on) {
                MainPanel.openInterceptQueue(engine);
            }
            after(onAfterAction);
        });
        m.check("Giữ lại: không gửi đi, trình duyệt nhận 200 giả", now == ActionPolicy.ProxyEffect.HOLD_SPOOF, on -> {
            engine.gate().api(g, on ? ActionPolicy.ProxyEffect.HOLD_SPOOF : null);
            after(onAfterAction);
        });
        m.check("Cho đi thẳng, site trả kết quả thật", now == ActionPolicy.ProxyEffect.ALLOW_EXPLICIT, on -> {
            engine.gate().api(g, on ? ActionPolicy.ProxyEffect.ALLOW_EXPLICIT : null);
            after(onAfterAction);
        });
        m.item("Luật của API này...", Icons::sliders, () -> ActionWorkbenchDialog.show(parent, engine, g, targets,
                ActionWorkbenchDialog.TAB_LEDGER, onAfterAction));
        m.item("Chặn và gửi lại cho API này...", Icons::workbench, () -> DataProtectionDialog.show(parent, engine, g, onAfterAction));
        m.item("Hàng chờ duyệt...", Icons::hourglass, () -> MainPanel.openInterceptQueue(engine));
    }

    private static void after(Runnable r) {
        if (r != null) {
            r.run();
        }
    }

    /** Blocking and sending again for the whole workspace, in the toolbar menu of a page. */
    public static void populateToolbarDropdown(JPopupMenu menu, Component parent, Engine engine,
                                               Supplier<ApiGroup> activeGroupSupplier, Runnable onAfterAction) {
        general(ClusterMenu.in(menu), parent, engine, activeGroupSupplier == null ? null : activeGroupSupplier.get(), onAfterAction);
    }

    static void general(ClusterMenu m, Component parent, Engine engine, ApiGroup active, Runnable onAfterAction) {
        m.cluster(Theme.Cluster.ROLE);
        m.item("Thiết lập chặn...", Icons::strategyShield, engine.gate().on() ? "đang bật" : "đang tắt", () -> {
            MainPanel mp = MainPanel.forEngine(engine);
            if (mp != null) {
                ProxyGateDialog.show(mp);
            }
        });
        m.item("Hàng chờ duyệt...", Icons::hourglass, engine.proxyQueue().pendingCount() > 0 ? engine.proxyQueue().pendingCount() + " request" : "trống",
                () -> MainPanel.openInterceptQueue(engine));
        m.item("Chặn và gửi lại...", Icons::workbench, () -> DataProtectionDialog.show(parent, engine, active, onAfterAction));
        m.item("Luật...", Icons::sliders, engine.actionEngine().policyLedger().activeCount() + " đang bật", () -> ActionWorkbenchDialog.show(parent, engine,
                active, null, ActionWorkbenchDialog.TAB_LEDGER, onAfterAction));
        m.item("Nhật ký chặn, thử luật...", Icons::playTest, engine.actionEngine().gateAuditLog().size() + " dòng",
                () -> ActionWorkbenchDialog.show(parent, engine, active, null, ActionWorkbenchDialog.TAB_PROTOCOL_AUDIT, onAfterAction));
        m.check("Giữ lại mọi API thao tác khi crawl", engine.gate().holdsActions(), on -> {
            engine.gate().holdActions(on);
            after(onAfterAction);
        });
        m.item("Tắt mọi chặn, đặt lại từ đầu", Icons::undo, () -> {
            engine.resetAllActionControls();
            after(onAfterAction);
        });
        m.cluster(Theme.Cluster.SEND);
        Map<String, List<String>> pool = engine.actionEngine().getAllResourceLiveIds();
        m.item("Kho ID...", Icons::idPool, pool.values().stream().mapToInt(List::size).sum() + " ID",
                () -> ActionWorkbenchDialog.show(parent, engine, active, null, ActionWorkbenchDialog.TAB_POOL, onAfterAction));
        m.item("Tạo trước để lấy ID mới...", Icons::strategyChain, () -> ActionWorkbenchDialog.show(parent, engine, active, null,
                ActionWorkbenchDialog.TAB_CHAIN, onAfterAction));
        m.cluster(Theme.Cluster.MINOR);
        m.item("Hướng dẫn và ví dụ...", Icons::info, () -> ActionWorkbenchDialog.show(parent, engine, active, null,
                ActionWorkbenchDialog.TAB_GUIDE, onAfterAction));
    }
}
