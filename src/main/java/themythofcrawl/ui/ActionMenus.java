package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Text;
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
        String id = idOf(engine, g);
        return id == null ? "Không có ID trong request" : "ID " + id + (engine.actionEngine().isConsumed(id) ? ", đã dùng" : ", còn dùng được");
    }

    private static String idOf(Engine engine, ApiGroup g) {
        List<String> ids = engine.actionEngine().detectIds(g.path(), Blob.bytesOf(g.origRequest()));
        return ids.isEmpty() ? null : ids.get(0);
    }

    /** Sending again when the object of the request is gone: the next ID, another one, a new one, or as it was at 200. */
    static void ids(ClusterMenu m, Component parent, Engine engine, ApiGroup g, Collection<RoleResult> explicitTargets, Runnable onAfterAction) {
        Collection<RoleResult> targets = explicitTargets == null || explicitTargets.isEmpty() ? engine.defaultTargets(g, true) : explicitTargets;
        List<String> found = engine.actionEngine().detectIds(g.path(), Blob.bytesOf(g.origRequest()));
        String current = found.isEmpty() ? null : found.get(0);
        List<String> live = engine.actionEngine().getAvailableLiveIds(g.path(), current);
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
        m.item("Đổi sang ID khác rồi gửi...", Icons::edit, live.isEmpty() ? null : live.size() + " ID",
                () -> showManualIdReplaceDialog(parent, engine, g, found, live, targets, onAfterAction));
        m.item("Tạo trước để lấy ID mới...", Icons::strategyChain, () -> ActionWorkbenchDialog.show(parent, engine, g, targets,
                ActionWorkbenchDialog.TAB_CHAIN, onAfterAction));
        m.item("Bằng chứng 200 và cách gửi lại...", Icons::strategySnapshot, g.hasFirstOkSnapshot() ? "đã có " + g.firstOkStatus() : null,
                () -> ActionWorkbenchDialog.show(parent, engine, g, targets, ActionWorkbenchDialog.TAB_LOCK200, onAfterAction));
        m.item("Kho ID...", Icons::idPool, () -> ActionWorkbenchDialog.show(parent, engine, g, targets, ActionWorkbenchDialog.TAB_POOL, onAfterAction));
    }

    /** What happens to this API while crawling: wait for the user, hold, let through, or by rule. */
    static void gate(ClusterMenu m, Component parent, Engine engine, ApiGroup g, Collection<RoleResult> explicitTargets, Runnable onAfterAction) {
        Collection<RoleResult> targets = explicitTargets == null || explicitTargets.isEmpty() ? engine.defaultTargets(g, true) : explicitTargets;
        boolean waits = engine.actionEngine().isEndpointInterceptWait(g.method(), g.path()) && engine.actionEngine().isInterceptWaitEnabled();
        m.cluster(Theme.Cluster.ROLE);
        m.check("Chờ duyệt: dừng ở Burp, đợi bấm Gửi", waits, on -> {
            engine.toggleEndpointInterceptWait(g, on);
            if (on) {
                MainPanel.openInterceptQueue(engine);
            }
            after(onAfterAction);
        });
        m.check("Giữ lại: không gửi đi, trình duyệt nhận 200 giả", engine.actionEngine().isEndpointProxyHold(g.method(), g.path()), on -> {
            engine.toggleEndpointProxyHold(g, on);
            after(onAfterAction);
        });
        m.item("Cho đi thẳng, site trả kết quả thật", Icons::undo, () -> {
            engine.releaseApiToNone(g, false);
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
        m.item("Thiết lập chặn...", Icons::strategyShield, engine.isAnyActionControlActive() ? "đang bật" : "đang tắt", () -> {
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
        m.check("Giữ lại mọi API thao tác khi crawl", engine.config().holdActionAtProxy, on -> {
            Config next = engine.config().copy();
            next.holdActionAtProxy = on;
            engine.applyConfig(next);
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

    /** Quick modal for typing a custom ID to replace &amp; send immediately. */
    public static void showManualIdReplaceDialog(Component parent, Engine engine, ApiGroup g,
                                                 List<String> detectedIds, List<String> liveIds,
                                                 Collection<RoleResult> targets, Runnable onAfterAction) {
        Window win = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dlg = new JDialog(Ui.ownerWindow(win), "Đổi ID & Gửi ngay: " + Text.apiLabel(g.gid()) + " " + g.method() + " " + g.path(),
                JDialog.ModalityType.APPLICATION_MODAL);
        Theme th = Theme.current();

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBackground(th.surface);
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 4, 4, 4);
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.WEST;

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0;
        form.add(new JLabel("ID cũ cần thay trong Request:"), gc);
        JComboBox<String> oldIdCombo = new JComboBox<>(detectedIds.toArray(new String[0]));
        oldIdCombo.setEditable(true);
        if (detectedIds.isEmpty()) {
            oldIdCombo.setSelectedItem("");
        }
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(oldIdCombo, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0;
        form.add(new JLabel("ID mới (hoặc chọn từ Kho ID sống):"), gc);
        JComboBox<String> newIdCombo = new JComboBox<>(liveIds.toArray(new String[0]));
        newIdCombo.setEditable(true);
        if (!liveIds.isEmpty()) {
            newIdCombo.setSelectedIndex(0);
        }
        gc.gridx = 1; gc.weightx = 1.0;
        form.add(newIdCombo, gc);

        JCheckBox updateGroupChk = new JCheckBox("Cập nhật ID mới làm trạng thái chính của API này", true);
        updateGroupChk.setOpaque(false);
        gc.gridx = 0; gc.gridy = 2; gc.gridwidth = 2;
        form.add(updateGroupChk, gc);

        JCheckBox alsoAddToPoolChk = new JCheckBox("Lưu ID mới vào Kho ID sống của '"
                + engine.actionEngine().resource(g.path()) + "'", true);
        alsoAddToPoolChk.setOpaque(false);
        gc.gridy = 3;
        form.add(alsoAddToPoolChk, gc);

        root.add(form, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        JButton cancelBtn = Ui.button("Hủy", dlg::dispose);
        JButton sendBtn = Ui.solidSend("Thay ID & Gửi ngay", t -> Icons.send(t.send.onSolid()), () -> {
            Object oldObj = oldIdCombo.getEditor().getItem();
            Object newObj = newIdCombo.getEditor().getItem();
            String oldId = oldObj != null ? oldObj.toString().trim() : "";
            String newId = newObj != null ? newObj.toString().trim() : "";
            if (newId.isEmpty()) {
                Ask.showMessageDialog(Ui.ownerWindow(dlg), "Vui lòng nhập hoặc chọn ID mới.", "Thiếu ID mới", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (alsoAddToPoolChk.isSelected()) {
                engine.actionEngine().addLiveId(engine.actionEngine().family(g.path()), newId, "nhập tay", g.method() + " " + g.path(), 0);
            }
            engine.replaceIdAndSend(g, oldId, newId, updateGroupChk.isSelected(), targets);
            dlg.dispose();
            if (onAfterAction != null) onAfterAction.run();
        });
        actions.add(cancelBtn);
        actions.add(sendBtn);
        root.add(actions, BorderLayout.SOUTH);

        dlg.setContentPane(root);
        Theme.track(dlg);
        dlg.pack();
        dlg.setMinimumSize(new Dimension(520, 210));
        dlg.setLocationRelativeTo(win);
        WindowHabits.show(dlg, "change-id");
    }
}
