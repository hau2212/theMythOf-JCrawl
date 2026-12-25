package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/**
 * V_14.10 "Tự đẩy đang hỏi": exchanges "Tự đẩy lên server" asks about (duplicate API, not in Excel...). The request already reached the web site
 * normally; the only question is whether to write it to the server. V_16.21: the ticked ones, one button for each answer, and a No can be undone. EDT.
 */
final class AutoPushQueue {
    private static final DateTimeFormatter HMS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MOST = 5;

    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow bar = new OneRow(Theme.BAR_PAGE);
    final TickTable<Long> table = new TickTable<>("Tự đẩy đang hỏi", new String[] {"Giờ", "Method", "Đường dẫn", "Mã", "Vì sao hỏi"}, new int[] {70, 74, 300, 44, 420}, () -> told());
    final BarButton push = new BarButton("Đẩy").glyph(Icons::upload).look(BarButton.Look.TINT, t -> t.send);
    final BarButton drop = new BarButton("Bỏ");
    final BarButton more = new BarButton("Khác");
    final JLabel title = new JLabel();
    private final JLabel says = Ui.muted("");
    private final JScrollPane scroll;
    private final MainPanel ui;
    private Set<Long> seen = new HashSet<>();

    AutoPushQueue(MainPanel ui) {
        this.ui = ui;
        push.setToolTipText("Ghi các request đang chọn lên round đang mở. Không gửi lại tới site");
        push.addActionListener(Ui.safe(e -> decide(true, false)));
        drop.setToolTipText("Không ghi các request đang chọn lên server");
        drop.addActionListener(Ui.safe(e -> decide(false, false)));
        more.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            int n = table.ticked().size();
            m.item("Luôn đẩy các API này", Icons::check, n == 0 ? "chưa chọn request nào" : "lần sau không hỏi", n > 0, () -> decide(true, true));
            m.item("Không bao giờ đẩy các API này", Icons::hide, n == 0 ? "chưa chọn request nào" : "lần sau không hỏi", n > 0, () -> decide(false, true));
            m.item("Thiết lập tự đẩy...", Icons::sliders, () -> AutoPushDialog.open(ui));
            return m.menu();
        });
        says.setMinimumSize(new Dimension(60, 1));
        bar.left(title).middle(says).right(drop, push, more);
        panel.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        scroll = MainPanel.scroll(table.table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        panel.add(scroll, BorderLayout.CENTER);
        ui.autoPush.addListener(this::reload);
        reload();
    }

    int count() {
        return ui.autoPush.pending().size();
    }

    private List<AutoPushService.Pending> chosen() {
        Set<Long> on = table.ticked();
        return ui.autoPush.pending().stream().filter(p -> on.contains(p.id())).toList();
    }

    void decide(boolean yes, boolean remember) {
        List<AutoPushService.Pending> l = chosen();
        if (l.isEmpty()) {
            Ui.hint(table.table, "Chọn ít nhất 1 dòng ở ô đầu dòng");
            return;
        }
        if (yes && !ui.autoPush.ready()) {
            ui.flash(PushLook.notReady(ui) + ", nhập ở đây rồi đẩy lại");
            AutoPushDialog.open(ui);
            return;
        }
        if (yes) {
            ui.autoPush.approve(l, remember);
            ui.flash("Đang đẩy " + l.size() + " request lên round " + ui.autoPush.index());
        } else {
            ui.autoPush.reject(l, remember);
            ui.toastPane.showUndoToast("Đã bỏ " + l.size() + " request, không ghi lên server" + (remember ? ". Lần sau cũng không hỏi" : ""), "Hoàn tác",
                    () -> ui.autoPush.askAgain(l, remember));
        }
    }

    private void told() {
        if (title == null || push == null || more == null) {
            return;                                                 // still being built
        }
        int n = table.ticked().size();
        push.setText(n == 0 ? "Đẩy" : "Đẩy " + n + " request");
        push.setEnabled(n > 0);
        drop.setText(n == 0 ? "Bỏ" : "Bỏ " + n);
        drop.setEnabled(n > 0);
        bar.revalidate();
    }

    void reload() {
        List<AutoPushService.Pending> all = ui.autoPush.pending();
        title.setText(all.isEmpty() ? "Tự đẩy" : "Tự đẩy đang hỏi " + all.size() + " request");
        title.setFont(Theme.current().boldFont);
        says.setText(!all.isEmpty() ? "Đã tới site rồi, chỉ chọn có ghi lên server hay không. Chờ tối đa 2 giờ"
                : ui.autoPush.settings().enabled() ? "Không có request nào chờ bạn quyết định" : "Đang tắt. Bật ở Khác > Thiết lập tự đẩy");
        says.setToolTipText(says.getText());
        boolean hosts = all.stream().map(p -> p.service().hostLabel()).distinct().count() > 1;
        List<TickTable.Row<Long>> l = new ArrayList<>();
        Set<Long> now = new HashSet<>();
        for (AutoPushService.Pending p : all) {
            now.add(p.id());
            l.add(new TickTable.Row<>(p.id(), true, List.of(Cell.of(HMS.format(Instant.ofEpochMilli(p.atMs()).atZone(ZoneId.systemDefault()))),
                    Cell.chip(p.method(), t -> t.method(p.method())), Cell.mono((hosts ? p.service().hostLabel() : "") + p.path()),
                    p.status() == 0 ? Cell.of("") : Cell.in(String.valueOf(p.status()), t -> p.status() < 400 ? t.success : t.danger), Cell.in(p.reason(), t -> t.warning)), t -> t.teal));
        }
        Set<Long> on = table.ticked();
        on.retainAll(now);
        if (all.size() == 1 && !seen.contains(all.get(0).id())) {
            on.add(all.get(0).id());                                // the only one there is: nothing to choose
        }
        seen = now;
        table.show(l);
        table.tick(on);
        scroll.setVisible(!all.isEmpty());
        int rows = Math.min(MOST, all.size()), head = table.table.getTableHeader().getPreferredSize().height;
        scroll.setPreferredSize(new Dimension(10, rows * table.table.getRowHeight() + head + 2));
        bar.want(push, !all.isEmpty());
        bar.want(drop, !all.isEmpty());
        panel.revalidate();
        ui.shellChanged();
    }
}
