package themythofcrawl.ui;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JButton;

import themythofcrawl.excel.PatternSuggest;
import themythofcrawl.project.ProjectData;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17 "Gợi ý gộp API": paths of the list that differ in one part only. Nothing is ticked by itself: two functions can look like this
 * too, and a wrong merge hides one of them. What is merged can be taken apart again.
 */
final class MergeDialog {
    final DialogFrame frame;
    final TickTable<String> table;
    final JButton go = Ui.solidPrimary("Gộp", t -> Icons.check(t.accent.onSolid()), this::merge);
    private final MainPanel ui;

    static void open(MainPanel ui) {
        if (!ui.project.ready()) {
            return;
        }
        ui.background("merge-look", () -> {
            ProjectData d = ui.project.data();
            List<String[]> apis = new ArrayList<>();
            if (d != null) {
                // two rows of the standard file are two APIs: the file says so
                d.visibleRows().stream().filter(r -> r.source != ProjectData.Source.STANDARD).forEach(r -> apis.add(new String[] {r.method, r.path}));
            }
            return PatternSuggest.suggest(apis, 2, new LinkedHashSet<>(ui.engine.pathPatterns()));
        }, l -> {
            if (l.isEmpty()) {
                ui.flash("Không có API nào chỉ khác nhau ở một đoạn path");
            } else {
                new MergeDialog(ui, l).frame.show();
            }
        });
    }

    MergeDialog(MainPanel ui, List<PatternSuggest.Suggestion> l) {
        this.ui = ui;
        frame = new DialogFrame(ui, "Gợi ý gộp API", l.size() + " nhóm có path chỉ khác nhau ở một đoạn. Có thể là một API với id dạng chữ.", 900);
        frame.add(DialogFrame.note("Chỉ chọn khi phần thay đổi đúng là id (tên người, mã đơn...). Nếu đó là tên chức năng thì để riêng, gộp nhầm sẽ che mất API.", t -> t.warning));
        table = new TickTable<>("Các nhóm gợi ý", new String[] {"Gộp thành", "Số API", "Phần thay đổi"}, new int[] {400, 70, 340}, this::said);
        table.show(l.stream().map(s -> new TickTable.Row<>(s.line(), true, List.of(TickTable.Cell.mono(s.line()), TickTable.Cell.number(String.valueOf(s.paths().size())),
                TickTable.Cell.of(String.join(", ", values(s)))))).toList());
        var sp = MainPanel.scroll(table.table);
        sp.setPreferredSize(new Dimension(10, Theme.current().scaled(Math.min(360, 40 + 28 * Math.max(4, l.size())))));
        frame.fill(sp, 0);
        frame.right(frame.closeButton("Đóng"), go);
        said();
    }

    /** What stands at the place that changes. */
    static Set<String> values(PatternSuggest.Suggestion s) {
        int at = List.of(s.pattern().split("/", -1)).indexOf("{id}");
        Set<String> out = new LinkedHashSet<>();
        for (String p : s.paths()) {
            String[] seg = p.split("/", -1);
            if (at >= 0 && at < seg.length) {
                out.add(seg[at]);
            }
        }
        return out;
    }

    private void said() {
        int n = table == null ? 0 : table.ticked().size();
        go.setText(n == 0 ? "Gộp" : "Gộp " + n + " nhóm");
        go.setEnabled(n > 0);
    }

    private void merge() {
        List<String> of = List.copyOf(table.ticked());
        frame.work("Đang gộp...", () -> ui.marking.templates(of), e -> {
            frame.close();
            MarkDialogs.said(ui, "Đã gộp " + of.size() + " nhóm" + (e.folded() > 0 ? ", " + e.folded() + " API vào chung dòng với API khác" : ""), e);
        });
    }
}
