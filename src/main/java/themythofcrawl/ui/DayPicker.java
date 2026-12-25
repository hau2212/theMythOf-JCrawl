package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.KeyEvent;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: a month to pick a day from, under a date field. Arrows move the day, PageUp and PageDown the month, Enter takes it. EDT. */
final class DayPicker {
    private static final String[] WEEK = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};

    final JPopupMenu popup = new JPopupMenu();
    private final JLabel month = Ui.bold("");
    private final JPanel days = new JPanel(new GridLayout(0, 7, 2, 2));
    private final LocalDate today;
    private final LocalDate was;
    private final Consumer<LocalDate> chosen;
    private final Set<LocalDate> some;
    private final List<JButton> cells = new ArrayList<>();
    private LocalDate at;

    /** @param chosen gets null for "no date" */
    static DayPicker open(Component under, LocalDate now, LocalDate today, Consumer<LocalDate> chosen) {
        return new DayPicker(now, today, chosen, null).under(under);
    }

    private DayPicker under(Component c) {
        popup.show(c, 0, c.getHeight() + 2);
        focus();
        return this;
    }

    /** V_16.21: only days that have something can be taken. {@code chosen} gets null for "every day". */
    static DayPicker among(Component under, LocalDate now, LocalDate today, Set<LocalDate> some, Consumer<LocalDate> chosen) {
        return new DayPicker(now, today, chosen, some).under(under);
    }

    DayPicker(LocalDate now, LocalDate today, Consumer<LocalDate> chosen, Set<LocalDate> some) {
        this.today = today;
        this.was = now;
        this.chosen = chosen;
        this.some = some;
        at = now == null ? today : now;
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        month.setHorizontalAlignment(SwingConstants.CENTER);
        head.add(step("Tháng trước", -1), BorderLayout.WEST);
        head.add(month, BorderLayout.CENTER);
        head.add(step("Tháng sau", 1), BorderLayout.EAST);
        p.add(head, BorderLayout.NORTH);
        days.setOpaque(false);
        p.add(days, BorderLayout.CENTER);
        JPanel quick = Ui.flow(FlowLayout.LEFT);
        quick.setOpaque(false);
        if (some == null) {
            quick.add(soon("3 ngày nữa", 3));
            quick.add(soon("1 tuần nữa", 7));
        }
        if (now != null) {
            BarButton none = new BarButton(some == null ? "Bỏ hạn" : "Mọi ngày");
            none.addActionListener(Ui.safe(e -> take(null)));
            none.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            quick.add(none);
        }
        p.add(quick, BorderLayout.SOUTH);
        popup.add(p);
        fill();
    }

    private JButton step(String name, int by) {
        BarButton b = BarButton.icon((c, s) -> by < 0 ? Icons.chevronLeft(c, s) : Icons.chevronRight(c, s), name);
        b.setToolTipText(name);
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        b.addActionListener(Ui.safe(e -> go(at.plusMonths(by))));
        return b;
    }

    private JButton soon(String text, int n) {
        BarButton b = new BarButton(text);
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        b.addActionListener(Ui.safe(e -> take(today.plusDays(n))));
        return b;
    }

    private void take(LocalDate d) {
        popup.setVisible(false);
        chosen.accept(d);
    }

    private void go(LocalDate d) {
        at = d;
        fill();
        focus();
    }

    private void focus() {
        for (JButton b : cells) {
            if (at.toString().equals(b.getName())) {
                b.requestFocusInWindow();
            }
        }
    }

    LocalDate at() {
        return at;
    }

    private void fill() {
        Theme t = Theme.current();
        month.setText("Tháng " + at.getMonthValue() + ", " + at.getYear());
        days.removeAll();
        cells.clear();
        for (String w : WEEK) {
            JLabel l = Ui.muted(w);
            l.setHorizontalAlignment(SwingConstants.CENTER);
            days.add(l);
        }
        LocalDate first = at.withDayOfMonth(1), d = first.minusDays(first.getDayOfWeek().getValue() - 1);
        long weeks = (ChronoUnit.DAYS.between(d, first.plusMonths(1)) + 6) / 7;
        for (int i = 0; i < weeks * 7; i++, d = d.plusDays(1)) {
            LocalDate day = d;
            BarButton b = new BarButton(String.valueOf(day.getDayOfMonth()));
            b.setName(day.toString());
            boolean mine = day.getMonth() == at.getMonth();
            b.look(day.equals(was) ? BarButton.Look.SOLID : day.equals(today) ? BarButton.Look.TINT : BarButton.Look.BARE, mine || day.equals(was) ? x -> x.accent : x -> x.neutral);
            b.setPreferredSize(new Dimension(t.scaled(34), t.scaled(28)));
            b.setEnabled(some == null || some.contains(day));
            b.getAccessibleContext().setAccessibleName("Ngày " + day.getDayOfMonth() + " tháng " + day.getMonthValue());
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
            b.addActionListener(Ui.safe(e -> take(day)));
            keys(b);
            cells.add(b);
            days.add(b);
        }
        days.revalidate();
        days.repaint();
        if (popup.isVisible()) {
            popup.pack();
        }
    }

    private void keys(JButton b) {
        int[][] by = {{KeyEvent.VK_LEFT, -1}, {KeyEvent.VK_RIGHT, 1}, {KeyEvent.VK_UP, -7}, {KeyEvent.VK_DOWN, 7}};
        for (int[] k : by) {
            b.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(k[0], 0), "day" + k[1]);
            act(b, "day" + k[1], () -> go(LocalDate.parse(b.getName()).plusDays(k[1])));
        }
        b.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0), "month-");
        b.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0), "month+");
        b.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "take");
        act(b, "month-", () -> go(at.minusMonths(1)));
        act(b, "month+", () -> go(at.plusMonths(1)));
        act(b, "take", b::doClick);
    }

    private static void act(JButton b, String name, Runnable run) {
        b.getActionMap().put(name, new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                run.run();
            }
        });
    }
}
