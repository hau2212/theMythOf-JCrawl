package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchSearch;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16 (R5): several branches chosen with ticks. Ticking a branch ticks everything in it; when something in it is taken out again,
 * the rest stays, its own APIs included, and its count says how much. Space or a click on the row ticks it.
 */
final class BranchTicks extends JPanel {
    private static final long serialVersionUID = 1L;

    /** {@code own}: APIs right in this branch; {@code all}: with everything below. */
    private record Row(String path, String key, int depth, int own, int all) {
    }

    private final transient Engine engine;
    private final transient List<Row> rows = new ArrayList<>();
    /** Keys of the branches whose own APIs are chosen. */
    private final Set<String> ticked = new HashSet<>();
    /** Keys of the branches that have APIs of their own, and of those with nothing in them. */
    private final Set<String> counts = new HashSet<>();
    private final DefaultListModel<Row> shown = new DefaultListModel<>();
    final JList<Row> list = new JList<>(shown);
    final SearchField search = new SearchField("Tìm nhánh: gõ vài chữ, không cần dấu", 30);
    private final JLabel sum = Ui.muted(" ");
    private final transient Runnable changed;

    BranchTicks(Engine engine, Runnable changed) {
        super(new BorderLayout(0, Theme.SPACE_1));
        this.engine = engine;
        this.changed = changed;
        setOpaque(false);
        Map<String, String> paths = new HashMap<>();
        Map<String, Integer> own = new HashMap<>();
        Map<String, Integer> all = new HashMap<>();
        Collection<String> known = new ArrayList<>(engine.knownPaths());
        engine.branches().forEach(b -> known.add(b.name()));
        List<ApiGroup> apis = new ArrayList<>(engine.groups());
        apis.addAll(engine.hiddenGroups());
        apis.forEach(g -> known.add(g.branch()));
        known.forEach(p -> Hierarchy.levels(p).forEach(l -> paths.putIfAbsent(Hierarchy.key(l), l)));
        for (ApiGroup g : engine.groups()) {
            own.merge(Hierarchy.key(g.branch()), 1, Integer::sum);
            Hierarchy.levels(g.branch()).forEach(l -> all.merge(Hierarchy.key(l), 1, Integer::sum));
        }
        // name by name, so that what is in a branch always follows it: "Kho (cũ)" does not come between "Kho" and "Kho > Nhập"
        paths.forEach((k, p) -> rows.add(new Row(p, k, Hierarchy.split(p).size() - 1, own.getOrDefault(k, 0), all.getOrDefault(k, 0))));
        java.text.Collator vi = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("vi"));
        java.util.Comparator<String> byName = vi::compare;
        rows.sort((a, b) -> Arrays.compare(a.key().split(Hierarchy.SEP), b.key().split(Hierarchy.SEP), byName.thenComparing(x -> x)));
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.own() > 0 || i + 1 == rows.size() || !under(rows.get(i + 1).key(), r.key())) {
                counts.add(r.key());
            }
        }

        Theme t = Theme.current();
        search.setPreferredSize(new Dimension(10, t.scaled(Theme.CONTROL)));
        search.getAccessibleContext().setAccessibleName("Tìm nhánh");
        search.onChange(q -> show(q));
        search.setVisible(rows.size() > 8);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Cell());
        list.getAccessibleContext().setAccessibleName("Các nhánh mang theo");
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = list.locationToIndex(e.getPoint());
                if (i >= 0 && e.getButton() == MouseEvent.BUTTON1 && list.getCellBounds(i, i).contains(e.getPoint())) {
                    toggle(shown.get(i));
                }
            }
        });
        list.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "tick");
        list.getActionMap().put("tick", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (list.getSelectedValue() != null) {
                    toggle(list.getSelectedValue());
                }
            }
        });
        list.setVisibleRowCount(Math.max(4, Math.min(9, rows.size())));
        JScrollPane sp = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        add(search, BorderLayout.NORTH);
        add(sp, BorderLayout.CENTER);
        add(sum, BorderLayout.SOUTH);
        show("");
        said();
    }

    private void show(String q) {
        Set<String> hit = new HashSet<>();
        boolean all = BranchSearch.fold(q).isBlank();
        if (!all) {
            BranchSearch.find(q, rows.stream().map(Row::path).toList()).forEach(h -> hit.add(Hierarchy.key(h.path())));
        }
        shown.clear();
        rows.stream().filter(r -> all || hit.contains(r.key())).forEach(shown::addElement);
    }

    private static boolean under(String key, String of) {
        return key.equals(of) || key.startsWith(of + Hierarchy.SEP);
    }

    enum State { OFF, PART, ON }

    private State state(Row r) {
        boolean some = false;
        boolean all = true;
        for (Row x : rows) {
            if (under(x.key(), r.key()) && counts.contains(x.key())) {
                boolean on = ticked.contains(x.key());
                some |= on;
                all &= on;
            }
        }
        return all ? State.ON : some ? State.PART : State.OFF;
    }

    State state(String branch) {
        return rows.stream().filter(r -> r.key().equals(Hierarchy.key(branch))).findFirst().map(this::state).orElse(State.OFF);
    }

    private void toggle(Row r) {
        boolean on = state(r) != State.ON;
        List<String> in = rows.stream().map(Row::key).filter(k -> under(k, r.key()) && counts.contains(k)).toList();
        if (on) {
            ticked.addAll(in);
        } else {
            in.forEach(ticked::remove);
        }
        list.repaint();
        said();
        changed.run();
    }

    /** Ticks a branch as a click does. */
    void tick(String branch) {
        rows.stream().filter(r -> r.key().equals(Hierarchy.key(branch)) && state(r) != State.ON).findFirst().ifPresent(this::toggle);
    }

    void untick(String branch) {
        rows.stream().filter(r -> r.key().equals(Hierarchy.key(branch)) && state(r) == State.ON).findFirst().ifPresent(this::toggle);
    }

    /** The branches ticked whole, without those inside another one. */
    List<String> picked() {
        List<String> out = new ArrayList<>();
        String last = null;
        for (Row r : rows) {
            if ((last == null || !under(r.key(), last)) && state(r) == State.ON) {
                out.add(r.path());
                last = r.key();
            }
        }
        return out;
    }

    /** The branches of which only the APIs right in them are chosen. */
    List<String> pickedOwn() {
        return rows.stream().filter(r -> ticked.contains(r.key()) && r.own() > 0 && state(r) == State.PART).map(Row::path).toList();
    }

    int apis() {
        return rows.stream().filter(r -> ticked.contains(r.key())).mapToInt(Row::own).sum();
    }

    private int apis(Row of) {
        return rows.stream().filter(r -> ticked.contains(r.key()) && under(r.key(), of.key())).mapToInt(Row::own).sum();
    }

    private void said() {
        int n = picked().size() + pickedOwn().size();
        sum.setText(n == 0 ? "Chưa chọn nhánh nào. Chọn một nhánh là mang cả các nhánh con của nó." : "Đã chọn " + n + " nhánh, " + apis() + " API");
    }

    String said(int row) {
        Row r = shown.get(row);
        int in = apis(r);
        return in > 0 && in < r.all() ? in + " / " + r.all() + " API" : r.all() + " API";
    }

    private final class Cell extends JPanel implements ListCellRenderer<Row> {
        private static final long serialVersionUID = 1L;
        private final JCheckBox box = new JCheckBox();
        private final JLabel name = new JLabel();
        private final JLabel count = new JLabel();

        Cell() {
            super(new BorderLayout(Theme.SPACE_1, 0));
            box.setOpaque(false);
            add(box, BorderLayout.WEST);
            add(name, BorderLayout.CENTER);
            add(count, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Row> l, Row r, int i, boolean selected, boolean focus) {
            Theme t = Theme.current();
            State s = state(r);
            boolean on = s == State.ON;
            int in = on ? r.all() : apis(r);
            setBackground(selected ? t.selectionBg : l.getBackground());
            setBorder(BorderFactory.createEmptyBorder(1, Theme.SPACE_2 + r.depth() * t.scaled(18), 1, Theme.SPACE_3));
            box.setSelected(on);
            box.putClientProperty("JButton.selectedState", s == State.PART ? "indeterminate" : null);
            name.setText(Hierarchy.leaf(r.path()));
            name.setIcon(Icons.nodeIcon(engine.nodeTypeOf(r.path()), t, 14, null));
            name.setIconTextGap(Theme.SPACE_1);
            name.setFont(r.depth() == 0 ? t.boldFont : t.baseFont);
            name.setForeground(selected ? t.selectionFg : l.getForeground());
            count.setText(!on && in > 0 ? in + " / " + r.all() + " API" : r.all() + " API");
            count.setFont(t.smallFont);
            count.setForeground(selected ? t.selectionFg : !on && in > 0 ? t.info.text() : t.muted);
            setToolTipText(r.path());
            getAccessibleContext().setAccessibleName(r.path() + ", " + count.getText() + (on ? ", đã chọn" : s == State.PART ? ", chọn một phần" : ", chưa chọn"));
            return this;
        }
    }
}
