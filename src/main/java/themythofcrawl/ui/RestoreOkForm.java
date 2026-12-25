package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Lấy lại bản 200" for many APIs (G4 of V_16.13): never by itself, the user sees which APIs first and may leave some out. Sends nothing. EDT.
 */
final class RestoreOkForm {
    final JPanel panel = new JPanel(new BorderLayout());
    final TickTable<Integer> table = new TickTable<>("API còn bản 200", new String[] {"API", "Method", "Đường dẫn", "Đang hiện", "Lấy lại"}, new int[] {54, 74, 360, 110, 80}, () -> told());
    final JButton go;
    private final MainPanel ui;
    private final List<ApiGroup> all;
    private Runnable done = () -> { };

    RestoreOkForm(MainPanel ui) {
        this.ui = ui;
        all = ui.engine.groups().stream().filter(ApiGroup::recoverableOk).sorted(Comparator.comparingInt(ApiGroup::gid)).toList();
        go = Ui.solidPrimary("Lấy lại", null, this::take);
        List<TickTable.Row<Integer>> l = new ArrayList<>();
        for (ApiGroup g : all) {
            l.add(new TickTable.Row<>(g.gid(), true, List.of(Cell.of(String.valueOf(g.gid())), Cell.chip(g.method(), t -> t.method(g.method())), Cell.mono(g.shownPath()),
                    Cell.chip(g.origStatus() == null ? "Lỗi kết nối" : String.valueOf(g.origStatus()), t -> t.danger), Cell.chip(String.valueOf(g.firstOkStatus()), t -> t.success))));
        }
        table.show(l);
        table.tick(all.stream().map(ApiGroup::gid).toList());
        JScrollPane s = MainPanel.scroll(table.table);
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(Math.min(420, 60 + 30 * Math.max(3, all.size())))));
        panel.setOpaque(false);
        panel.add(s, BorderLayout.CENTER);
    }

    private void told() {
        if (go != null) {
            int n = table.ticked().size();
            go.setEnabled(n > 0);
            go.setText(n == 0 ? "Lấy lại" : "Lấy lại " + HistoryPane.number(n) + " API");
        }
    }

    private void take() {
        Set<Integer> on = table.ticked();
        done.run();
        ui.restoreOk(all.stream().filter(g -> on.contains(g.gid())).toList());
    }

    static void open(MainPanel ui) {
        RestoreOkForm form = new RestoreOkForm(ui);
        if (form.all.isEmpty()) {
            ui.flash("Không có API nào còn bản 200 để lấy lại");
            return;
        }
        DialogFrame f = new DialogFrame(ui, "Lấy lại bản 200", "Các API này đang hiện lỗi vì đã gửi lại. Bản lỗi chuyển vào Bản cũ, dùng lại được. Không gửi gì tới site.", 780);
        f.fill(form.panel, 0);
        form.done = f::close;
        form.told();
        f.right(f.closeButton("Đóng"), form.go);
        f.show();
    }
}
