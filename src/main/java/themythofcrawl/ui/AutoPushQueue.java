package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.ui.theme.Theme;

/**
 * V_14.10 Hộp việc > "Chờ đẩy lên server": exchanges "Tự đẩy lên server" asks about (duplicate API, not in Excel...).
 * The request already reached the web site normally; the only question is whether to write it to the server.
 */
final class AutoPushQueue {
    final JPanel panel = new JPanel(new BorderLayout(0, 4));
    private final MainPanel ui;
    private final ServerTab.Table waiting = new ServerTab.Table("Lúc", "Method", "Host", "Path", "Status", "Lý do hỏi");
    private final JLabel status = new JLabel(" ");
    private final JLabel empty = new JLabel(" ");
    private static final DateTimeFormatter HMS = DateTimeFormatter.ofPattern("HH:mm:ss");

    AutoPushQueue(MainPanel ui) {
        this.ui = ui;
        JPanel top = new JPanel(new BorderLayout(0, 2));
        top.add(Ui.flow(FlowLayout.LEFT,
                Ui.accent("Đẩy", t -> Icons.upload(t.accent.onSolid(), 13), t -> t.accent, () -> decide(true, false)),
                Ui.button("Bỏ", Icons::trash, () -> decide(false, false)),
                Ui.button("Luôn đẩy API này", Icons::check, () -> decide(true, true)),
                Ui.button("Không bao giờ đẩy API này", Icons::hide, () -> decide(false, true)),
                Ui.secondaryBtn("Cài đặt tự đẩy...", Icons::sliders, () -> AutoPushDialog.open(ui))), BorderLayout.NORTH);
        status.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        top.add(status, BorderLayout.CENTER);
        empty.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        top.add(empty, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);
        panel.add(MainPanel.scroll(waiting.table), BorderLayout.CENTER);
        Ui.widths(waiting.table, 70, 60, 160, 380, 54, 420);
        ui.autoPush.addListener(this::reload);
        reload();
    }

    int count() {
        return ui.autoPush.pending().size();
    }

    private List<AutoPushService.Pending> selected() {
        List<AutoPushService.Pending> out = new ArrayList<>();
        for (Object o : waiting.selectedAll()) {
            if (o instanceof AutoPushService.Pending pd) {
                out.add(pd);
            }
        }
        return out;
    }

    private void decide(boolean push, boolean remember) {
        List<AutoPushService.Pending> sel = selected();
        if (sel.isEmpty()) {
            ui.flash("Chọn ít nhất 1 dòng trong Chờ đẩy lên server");
            return;
        }
        if (push && !ui.autoPush.ready()) {
            ui.flash("Chưa cấu hình Elastic (Cài đặt tự đẩy...): chưa đẩy được");
            return;
        }
        if (push) {
            ui.autoPush.approve(sel, remember);
        } else {
            ui.autoPush.reject(sel, remember);
        }
    }

    void reload() {
        Theme th = Theme.current();
        status.setText(ui.autoPush.statusLine());
        status.setForeground(th.muted);
        List<AutoPushService.Pending> all = ui.autoPush.pending();
        empty.setText(all.isEmpty()
                ? (ui.autoPush.settings().enabled() ? "Không có request nào chờ quyết định." : "Tự đẩy đang tắt: bật ở Cài đặt tự đẩy...")
                : "Request đã tới web bình thường; ở đây chỉ chọn có ghi lên server hay không. Chọn nhiều dòng được. Giữ 2 giờ.");
        empty.setForeground(th.muted);
        waiting.clear();
        for (AutoPushService.Pending pd : all) {
            waiting.add(pd, Instant.ofEpochMilli(pd.atMs()).atZone(ZoneId.systemDefault()).format(HMS), pd.method(),
                    pd.service().host(), pd.path(), pd.status(), pd.reason());
        }
        ui.shellChanged();
    }
}
