package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JPanel;

import themythofcrawl.project.HandEdits;
import themythofcrawl.project.HandEdits.Change;
import themythofcrawl.project.HandEdits.Field;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/** V_16.18 (Q6): what was typed into the file of the project by hand: which of it goes into the project. EDT. */
final class HandForm {
    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final TickTable<Integer> table;
    final SegmentedToggle part = new SegmentedToggle("Lấy vào được", "Không lấy được");
    List<Change> all = List.of();

    HandForm(Runnable changed) {
        table = new TickTable<>("Chỗ bạn sửa tay trong file tổng", new String[] {"API hoặc câu hỏi", "Chỗ sửa", "Trước đó", "Bạn gõ", "Cần biết"}, new int[] {290, 170, 170, 200, 240}, changed);
        table.tall(3, 44, null).oneOf(i -> all.get(i).rival() ? all.get(i).cell().row() + "|" + all.get(i).cell().col() : null);
        part.onChange(i -> fill());
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(part, BorderLayout.WEST);
        panel.setOpaque(false);
        panel.add(top, BorderLayout.NORTH);
        javax.swing.JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new java.awt.Dimension(Theme.current().scaled(1060), Theme.current().scaled(380)));
        panel.add(s, BorderLayout.CENTER);
    }

    /** What nothing speaks against is ticked. What the user has ticked before stays so. */
    void show(List<Change> now) {
        Set<Change> had = new HashSet<>(), was = new HashSet<>(all);
        table.ticked().forEach(i -> had.add(all.get(i)));
        all = now;
        Set<Integer> on = new LinkedHashSet<>();
        for (int i = 0; i < now.size(); i++) {
            if (was.contains(now.get(i)) ? had.contains(now.get(i)) : now.get(i).clear()) {
                on.add(i);
            }
        }
        table.tick(on);
        int can = (int) now.stream().filter(Change::can).count();
        part.setOptionText(0, "Lấy vào được " + can);
        part.setOptionText(1, "Không lấy được " + (now.size() - can));
        if (can == 0 && !now.isEmpty()) {
            part.setSelectedIndex(1, false);
        } else if (can == now.size()) {
            part.setSelectedIndex(0, false);
        }
        fill();
    }

    private void fill() {
        List<TickTable.Row<Integer>> rows = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Change c = all.get(i);
            if (c.can() == (part.selectedIndex() == 0)) {
                rows.add(new TickTable.Row<>(i, c.can(), List.of(
                        c.what().isEmpty() ? TickTable.Cell.in(c.cell().sheet().isEmpty() ? "Cả file" : "Cả sheet", t -> t.neutral) : TickTable.Cell.of(c.what()),
                        TickTable.Cell.of(where(c)), c.can() && c.cell().was().isEmpty() ? TickTable.Cell.in("trống", t -> t.neutral) : TickTable.Cell.of(c.cell().was()), TickTable.Cell.of(typed(c)), about(c)),
                        !c.can() ? null : c.clear() ? t -> t.success : t -> t.warning));
            }
        }
        table.show(rows);
    }

    private static String where(Change c) {
        String in = c.sheets().size() > 1 ? c.sheets().size() + " sheet: " + String.join(", ", c.sheets()) : c.cell().sheet() + (c.cell().line() > 0 ? ", dòng " + c.cell().line() : "");
        return c.cell().head() + (in.isEmpty() ? "" : "\n" + in);
    }

    private static String typed(Change c) {
        String s = c.cell().typed();
        return s.isEmpty() ? c.can() ? "xóa trống" : "" : c.can() && c.field() == Field.STATUS && !s.equalsIgnoreCase(c.says()) ? s + "\nhiểu là " + c.says() : s;
    }

    private static TickTable.Cell about(Change c) {
        if (!c.can()) {
            return TickTable.Cell.in(c.no(), t -> t.neutral);
        }
        List<String> l = new ArrayList<>();
        if (c.rival()) {
            l.add("Hai sheet ghi khác nhau, chọn một.");
        }
        if (c.moved()) {
            l.add("Dự án đã đổi thành " + (c.now().isEmpty() ? "ô trống" : "\"" + c.now() + "\"") + " sau khi ghi file.");
        }
        if (!c.cell().sure()) {
            l.add("Chưa chắc là dòng của API này, xem lại rồi hãy lấy.");
        }
        return l.isEmpty() ? TickTable.Cell.of("") : TickTable.Cell.in(String.join(" ", l), t -> t.warning);
    }

    List<Change> taken() {
        return table.ticked().stream().sorted().map(all::get).filter(Change::can).toList();
    }

    String count() {
        List<Change> l = taken();
        return l.isEmpty() ? "Chưa chọn chỗ nào" : "Lấy " + HandEdits.count(l);
    }
}
