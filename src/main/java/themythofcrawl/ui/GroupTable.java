package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: a table of lines that may stand under group rows. A click on a column sorts, a click on a group row closes it. Other lines
 * may come at any time: what is picked and what is seen stay where they are.
 */
final class GroupTable {
    enum Look { PLAIN, BOLD, MONO, PATH, CHIP, DOT, SWITCH, GRIP }

    /** {@code more}: grey words behind it; {@code key}: what it is sorted by; {@code tip} null = the words that are cut. */
    record Cell(String text, Function<Theme, Theme.Token> tone, Look look, String more, Comparable<?> key, String tip) {
        Cell(String text, Function<Theme, Theme.Token> tone, Look look, String more, Comparable<?> key) {
            this(text, tone, look, more, key, null);
        }

        static Cell of(String s) {
            return new Cell(s, null, Look.PLAIN, "", null);
        }

        static Cell in(String s, Function<Theme, Theme.Token> tone) {
            return new Cell(s, tone, Look.PLAIN, "", null);
        }

        static Cell mono(String s) {
            return new Cell(s, null, Look.MONO, "", null);
        }

        /** V_16.21: a name, and grey words behind it. */
        static Cell bold(String s, String more) {
            return new Cell(s, null, Look.BOLD, more, null);
        }

        /** V_16.21: on or off; {@code words} is what it means, for the tip and for reading it out. */
        static Cell flip(boolean on, String words) {
            return new Cell(on ? "Bật" : "Tắt", null, Look.SWITCH, "", on ? 0 : 1, words);
        }

        /** V_16.22: where the line is taken to be put somewhere else ({@link GroupTable#movable}). */
        static Cell grip() {
            return new Cell("", null, Look.GRIP, "", 0, "Kéo để đổi chỗ, hoặc bấm Alt và mũi tên");
        }

        /** The parts that change from call to call are grey. */
        static Cell path(String s) {
            return new Cell(s, null, Look.PATH, "", null);
        }

        static Cell chip(String s, Function<Theme, Theme.Token> tone, String tip) {
            return new Cell(s, tone, Look.CHIP, "", null, tip);
        }

        static Cell method(String m) {
            return new Cell(m, t -> t.method(m), Look.CHIP, "", null);
        }

        static Cell dot(String s, Function<Theme, Theme.Token> tone, String more) {
            return new Cell(s, tone, Look.DOT, more, null);
        }

        Cell by(Comparable<?> k) {
            return new Cell(text, tone, look, more, k, tip);
        }
    }

    /** {@code most} 0 = as wide as there is room. */
    record Column(String name, int width, int least, int most) {
    }

    /** {@code group} "" = under none; {@code tip} null = the words that are cut. */
    record Line(String id, String group, List<Cell> cells, String tip, Function<Theme, Theme.Token> lane) {
        Line(String id, String group, List<Cell> cells, String tip) {
            this(id, group, cells, tip, null);
        }
    }

    /**
     * How a group row looks when it is more than a name: {@code before} grey and {@code name} bold, then {@code more} grey, and
     * {@code chip} for what is to be looked at in it. {@code tone} is its ground and its edge.
     */
    record Group(String before, String name, String more, String chip, Theme.Token tone, java.util.function.IntFunction<javax.swing.Icon> icon, boolean grey) {
    }

    private static final int LANE = CellPaint.LANE;

    private static final class Head {
        final String name;
        int n;

        Head(String name) {
            this.name = name;
        }
    }

    final Model model = new Model();
    final ThemedTable table = new ThemedTable(model) {
        private static final long serialVersionUID = 1L;

        @Override
        public void changeSelection(int row, int column, boolean toggle, boolean extend) {
            if (taken != null && java.awt.EventQueue.getCurrentEvent() instanceof MouseEvent e && e.getID() == MouseEvent.MOUSE_DRAGGED) {
                return;                                                       // a line is being moved, not more of them picked
            }
            int was = getSelectionModel().getLeadSelectionIndex(), to = row;
            if (row >= 0 && row < rows.size() && rows.get(row) instanceof Head) {             // a group row is passed over
                int step = row < was ? -1 : 1;
                to = next(row, step);
                to = to < 0 ? next(row, -step) : to;
            }
            if (to >= 0) {
                boolean asWhole = still != null && column == 0 && to != was && GroupTable.this.column() < 0
                        && !(java.awt.EventQueue.getCurrentEvent() instanceof MouseEvent);          // up and down keep the row as a whole
                super.changeSelection(to, column, toggle, extend);
                if (asWhole) {
                    whole();
                }
                if (to > 0 && rows.get(to - 1) instanceof Head) {
                    scrollRectToVisible(getCellRect(to - 1, column, true));
                    scrollRectToVisible(getCellRect(to, column, true));
                }
            }
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            return tip(rowAtPoint(e.getPoint()), modelColumn(this, columnAtPoint(e.getPoint())));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (dropAt >= 0) {
                int y = dropAt < getRowCount() ? getCellRect(dropAt, 0, true).y : getCellRect(getRowCount() - 1, 0, true).y + getRowHeight();
                g.setColor(Theme.current().accent.base());
                g.fillRect(0, Math.max(0, y - 1), getWidth(), 3);
            }
        }
    };
    /** The line that is being moved, and the row it would stand before. */
    private String taken;
    private int dropAt = -1;
    private boolean fixed;
    private List<Column> columns = List.of();
    private List<Line> all = List.of();
    private List<Object> rows = List.of();
    private final Set<String> closed = new HashSet<>();
    private final Runnable picked;
    private boolean filling;
    /** -1 = in the order it came. */
    private int sorted = -1;
    private boolean down;
    private Runnable onSort = () -> { };
    private Function<String, Group> heads;
    private java.util.function.Predicate<String> grey = id -> false;
    private boolean free;
    /** V_16.21: the first columns, which stay where they are while the others move sideways; null = none do. */
    private ThemedTable still;
    private int frozen;
    private java.util.function.IntFunction<String> under;

    /** {@code picked}: other rows are picked. */
    GroupTable(String name, Runnable picked) {
        this.picked = picked;
        Ui.style(table);
        table.setRowHeight(Theme.current().scaled(30));
        table.setExtensionHeaderRenderer(new Top());
        table.getTableHeader().setReorderingAllowed(false);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.setFillsViewportHeight(true);
        table.getAccessibleContext().setAccessibleName(name);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling) {
                picked.run();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && r >= 0 && rows.get(r) instanceof Head h) {
                    fold(h.name);
                }
            }
        });
        table.getTableHeader().addMouseListener(new Sorts(table));
    }

    private final class Sorts extends MouseAdapter {
        private final JTable of;
        private int edge;

        Sorts(JTable of) {
            this.of = of;
        }

        @Override
        public void mousePressed(MouseEvent e) {
            edge = of.getTableHeader().getCursor().getType();
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            if (edge == java.awt.Cursor.E_RESIZE_CURSOR) {
                keep();
            }
        }

        @Override
        public void mouseClicked(MouseEvent e) {
            int c = of.columnAtPoint(e.getPoint());
            if (SwingUtilities.isLeftMouseButton(e) && c >= 0 && edge != java.awt.Cursor.E_RESIZE_CURSOR) {
                sort(of.convertColumnIndexToModel(c));
            }
        }
    }

    // ------------------------------------------------------------------ lines in an order of their own
    /** V_16.22: the order of the lines means something: a click on a heading does not sort them. */
    GroupTable fixed() {
        fixed = true;
        return this;
    }

    /** V_16.22: a line can be dragged; {@code moved} hears which one, and the line it stands before now (null = after the last one). */
    GroupTable movable(java.util.function.BiConsumer<String, String> moved) {
        fixed();
        MouseAdapter m = new MouseAdapter() {
            private int from;

            @Override
            public void mousePressed(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint()), c = table.columnAtPoint(e.getPoint());
                Line l = line(r);
                boolean grab = l != null && c >= 0 && SwingUtilities.isLeftMouseButton(e) && !e.isShiftDown() && !e.isControlDown() && !e.isMetaDown()
                        && l.cells.get(modelColumn(table, c)).look != Look.SWITCH;
                taken = grab ? l.id : null;
                from = e.getY();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (taken == null || dropAt < 0 && Math.abs(e.getY() - from) < 6) {
                    return;
                }
                int r = table.rowAtPoint(new Point(4, e.getY())), to = e.getY() < 0 ? 0 : r < 0 ? rows.size() : r;
                if (r >= 0) {
                    Rectangle at = table.getCellRect(r, 0, true);
                    to = e.getY() > at.y + at.height / 2 ? r + 1 : r;
                }
                if (to != dropAt) {
                    dropAt = to;
                    table.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.MOVE_CURSOR));
                    table.repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                String id = taken;
                int to = dropAt;
                taken = null;
                dropAt = -1;
                if (to >= 0) {
                    table.setCursor(null);
                    table.repaint();
                    Ui.runSafe(table, () -> drop(id, to, moved));
                }
            }
        };
        table.addMouseListener(m);
        table.addMouseMotionListener(m);
        return this;
    }

    private void drop(String id, int to, java.util.function.BiConsumer<String, String> moved) {
        Line before = to < rows.size() ? line(to) : null;
        if (before == null && to < rows.size()) {                                // on a group row: behind the last line above it
            before = to + 1 < rows.size() ? line(to + 1) : null;
        }
        Line above = to > 0 ? line(to - 1) : null;
        if (before != null && before.id.equals(id) || above != null && above.id.equals(id)) {
            return;                                                             // where it is
        }
        moved.accept(id, before == null ? null : before.id);
    }

    // ------------------------------------------------------------------ columns that stay
    /**
     * V_16.21: the first {@code n} columns stay where they are while the others move sideways. They are a table of their own on the same
     * rows with the same picked ones; the keyboard always works in {@link #table}. To be called before the columns are given.
     */
    GroupTable freeze(int n) {
        frozen = n;
        if (still != null) {
            return this;
        }
        still = new ThemedTable(model, null, table.getSelectionModel()) {
            private static final long serialVersionUID = 1L;

            @Override
            public String getToolTipText(MouseEvent e) {
                return tip(rowAtPoint(e.getPoint()), modelColumn(this, columnAtPoint(e.getPoint())));
            }
        };
        Ui.style(still);
        still.setRowHeight(table.getRowHeight());
        still.setExtensionHeaderRenderer(new Top());
        still.getTableHeader().setReorderingAllowed(false);
        still.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        still.setFillsViewportHeight(true);
        still.setFocusable(false);
        still.getAccessibleContext().setAccessibleName(table.getAccessibleContext().getAccessibleName() + ", các cột đứng yên");
        still.getTableHeader().addMouseListener(new Sorts(still));
        still.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {                       // the row as a whole: no column of the other part
                table.requestFocusInWindow();
                whole();
                picked.run();
            }
        });
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.getColumnModel().getSelectionModel().addListSelectionListener(e -> {
            table.repaint();
            if (!e.getValueIsAdjusting() && !filling) {
                picked.run();
            }
        });
        javax.swing.Action left = table.getActionMap().get("selectPreviousColumn");
        table.getActionMap().put("selectPreviousColumn", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {               // left of the first one: the row as a whole
                if (column() <= frozen) {
                    whole();
                } else {
                    left.actionPerformed(e);
                }
            }
        });
        AuditRenderer.sameHover(table, still);
        AuditRenderer.sameHover(still, table);
        return this;
    }

    /** The picked rows as they are, and no column. */
    private void whole() {
        var sel = table.getColumnModel().getSelectionModel();
        sel.clearSelection();
        sel.setAnchorSelectionIndex(-1);
        sel.setLeadSelectionIndex(-1);
    }

    /** Both parts in one frame. */
    javax.swing.JScrollPane frame() {
        javax.swing.JScrollPane s = MainPanel.scroll(table);
        s.setRowHeaderView(still);
        s.setCorner(javax.swing.ScrollPaneConstants.UPPER_LEADING_CORNER, still.getTableHeader());
        s.getRowHeader().addChangeListener(e -> {                            // the wheel over the part that stays moves both
            int y = s.getRowHeader().getViewPosition().y;
            Point p = s.getViewport().getViewPosition();
            if (p.y != y) {
                s.getViewport().setViewPosition(new Point(p.x, y));
            }
        });
        return s;
    }

    ThemedTable still() {
        return still;
    }

    /** The width of every column, in the order they were given; the part that stays gets as wide as its columns. */
    void widths(int[] w) {
        int all = 0;
        for (int c = 0; c < w.length; c++) {
            TableColumn col = part(c).getColumnModel().getColumn(c < frozen ? c : c - frozen);
            col.setPreferredWidth(w[c]);
            col.setWidth(w[c]);
            all += c < frozen ? w[c] : 0;
        }
        still.setPreferredScrollableViewportSize(new Dimension(all, 10));
        still.revalidate();
        table.revalidate();
    }

    private ThemedTable part(int column) {
        return still != null && column < frozen ? still : table;
    }

    private static int modelColumn(JTable of, int view) {
        return view < 0 ? -1 : of.convertColumnIndexToModel(view);
    }

    /** The column that is picked besides the row, -1 = the row as a whole. */
    int column() {
        int c = table.getColumnModel().getSelectionModel().getLeadSelectionIndex();
        return c < 0 || c >= table.getColumnCount() ? -1 : table.convertColumnIndexToModel(c);
    }

    /** The columns are other ones now: this one is the picked one, without telling anybody; -1 = the row as a whole. */
    void side(int column) {
        filling = true;
        try {
            if (column < frozen) {
                whole();
            } else {
                table.getColumnModel().getSelectionModel().setSelectionInterval(column - frozen, column - frozen);
            }
        } finally {
            filling = false;
        }
    }

    /** Picks a line and one of its columns; {@code column} -1 = the line as a whole. */
    boolean pick(String id, int column) {
        if (column < frozen) {
            whole();
        } else {
            table.getColumnModel().getSelectionModel().setSelectionInterval(column - frozen, column - frozen);
        }
        return pick(id);
    }

    /** V_16.21: a second, grey line under the name of a column; null = none. A name that is too long takes both lines. */
    GroupTable under(java.util.function.IntFunction<String> says) {
        under = says;
        return this;
    }

    /** V_16.21: group rows with a colour, a sign and more words, asked for by the name of the group each time they are drawn. */
    GroupTable heads(Function<String, Group> look) {
        heads = look;
        return this;
    }

    /** V_16.21: these lines are drawn in grey; they work like the others. */
    GroupTable grey(java.util.function.Predicate<String> line) {
        grey = line;
        return this;
    }

    /** V_16.21: nothing is picked before the user picks it, so nothing is sent or changed that was not asked for. */
    GroupTable free() {
        free = true;
        return this;
    }

    /** The group of this row, also of a line; null = none. */
    String groupAt(int row) {
        return head(row) ? ((Head) rows.get(row)).name : line(row) == null ? null : line(row).group;
    }

    // ------------------------------------------------------------------ columns
    /** Other columns; the widths the user gave the same ones before stay. */
    void columns(List<Column> cs) {
        if (cs.equals(columns)) {
            return;
        }
        if (!rows.isEmpty()) {
            held = pickedIds();
            heldLead = current();
        }
        columns = cs;
        sorted = -1;
        filling = true;
        try {
            all = List.of();
            rows = List.of();
            model.fireTableStructureChanged();
            if (still != null) {
                for (int c = cs.size() - 1; c >= 0; c--) {
                    ThemedTable other = part(c) == table ? still : table;
                    other.getColumnModel().removeColumn(other.getColumnModel().getColumn(c));
                }
            }
        } finally {
            filling = false;
        }
        Paint cell = new Paint();
        Theme t = Theme.current();
        for (int c = 0; c < cs.size(); c++) {
            TableColumn col = part(c).getColumnModel().getColumn(part(c) == table ? c - (still == null ? 0 : frozen) : c);
            Column of = cs.get(c);
            col.setCellRenderer(cell);
            col.setMinWidth(t.scaled(of.least));
            if (of.most > 0) {
                col.setMaxWidth(t.scaled(of.most));
            }
            col.setPreferredWidth(widths.containsKey(cs) ? widths.get(cs)[c] : t.scaled(of.width));
        }
    }

    /** What was picked before the columns changed; the next lines get it back. */
    private List<String> held = List.of();
    private String heldLead;

    private final Map<List<Column>, int[]> widths = new HashMap<>();

    /** The user dragged a border: the same columns come back like this. */
    private void keep() {
        if (still == null) {
            widths.put(columns, java.util.stream.IntStream.range(0, columns.size()).map(c -> table.getColumnModel().getColumn(c).getWidth()).toArray());
        } else {
            still.setPreferredScrollableViewportSize(new Dimension(still.getColumnModel().getTotalColumnWidth(), 10));
            still.revalidate();
        }
    }

    /** Up, down, and back to the order it came in. */
    void sort(int c) {
        if (fixed) {
            return;
        }
        if (sorted != c) {
            sorted = c;
            down = false;
        } else if (!down) {
            down = true;
        } else {
            sorted = -1;
            down = false;
        }
        fill(true);
        onSort.run();
    }

    int sorted() {
        return sorted;
    }

    // ------------------------------------------------------------------ rows
    /** The lines in their own order; groups stand in the order of their first line. */
    void show(List<Line> lines) {
        all = lines;
        fill(false);
    }

    /** One line has other words now; it stays where it is. */
    void change(Line now) {
        all = all.stream().map(l -> l.id.equals(now.id) ? now : l).toList();
        for (int r = 0; r < rows.size(); r++) {
            if (line(r) != null && line(r).id.equals(now.id)) {
                List<Object> l = new ArrayList<>(rows);
                l.set(r, now);
                rows = l;
                table.repaint(table.getCellRect(r, 0, true).union(table.getCellRect(r, table.getColumnCount() - 1, true)));
                if (still != null) {
                    still.repaint();
                }
            }
        }
    }

    /** Closes a group, or opens it again. */
    void fold(String group) {
        if (!closed.remove(group)) {
            closed.add(group);
        }
        fill(false);
    }

    /** All groups closed, or all open. */
    void foldAll(boolean shut) {
        closed.clear();
        if (shut) {
            all.forEach(l -> closed.add(l.group));
        }
        fill(false);
    }

    boolean folded(String group) {
        return closed.contains(group);
    }

    private static final Collator WORDS = Collator.getInstance(Locale.forLanguageTag("vi"));

    private List<Line> inOrder() {
        if (sorted < 0 || sorted >= columns.size()) {
            return all;
        }
        int c = sorted;
        record Keyed(Line line, Object key) {
        }
        List<Keyed> l = new ArrayList<>(all.size());
        for (Line x : all) {
            Cell cell = x.cells.get(c);
            l.add(new Keyed(x, cell.key != null ? cell.key : cell.text.isEmpty() ? "" : WORDS.getCollationKey(cell.text)));
        }
        Comparator<Keyed> by = (a, b) -> compare(a.key, b.key);
        l.sort(down ? by.reversed() : by);
        return l.stream().map(Keyed::line).toList();
    }

    /** What is empty stands at one end. */
    @SuppressWarnings("unchecked")
    private static int compare(Object a, Object b) {
        boolean x = "".equals(a), y = "".equals(b);
        if (x || y) {
            return x == y ? 0 : x ? -1 : 1;
        }
        return a.getClass() == b.getClass() ? ((Comparable<Object>) a).compareTo(b) : String.valueOf(a).compareTo(String.valueOf(b));
    }

    private void fill(boolean toPicked) {
        Set<String> keep = new HashSet<>(pickedIds());
        keep.addAll(held);
        String was = held.isEmpty() ? current() : heldLead;
        held = List.of();
        int at = table.getSelectedRow();
        // the line at the top of what is seen, and how much of it
        JViewport port = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, table);
        Point seen = port == null ? new Point() : port.getViewPosition();
        int top = table.rowAtPoint(new Point(0, seen.y)), off = top < 0 ? 0 : seen.y - table.getCellRect(top, 0, true).y;
        List<String> before = new ArrayList<>();
        for (int r = Math.max(0, top); r < rows.size() && before.size() < 40; r++) {
            before.add(key(rows.get(r)));
        }

        List<Object> now = new ArrayList<>();
        Map<String, List<Line>> groups = new LinkedHashMap<>();
        inOrder().forEach(l -> groups.computeIfAbsent(l.group, k -> new ArrayList<>()).add(l));
        groups.forEach((g, ls) -> {
            if (!g.isEmpty()) {
                Head h = new Head(g);
                h.n = ls.size();
                now.add(h);
            }
            if (!closed.contains(g)) {
                now.addAll(ls);
            }
        });
        int side = column();
        filling = true;
        try {
            rows = now;
            model.fireTableDataChanged();
            if (still != null && side >= frozen && side < columns.size()) {       // the picked column goes on being picked
                table.getColumnModel().getSelectionModel().setSelectionInterval(side - frozen, side - frozen);
            }
            Map<String, Integer> where = new HashMap<>();
            for (int r = 0; r < now.size(); r++) {
                where.put(key(now.get(r)), r);
            }
            int lead = -1;
            ListSelectionModel sel = table.getSelectionModel();
            sel.setValueIsAdjusting(true);
            for (String id : keep) {
                Integer r = where.get("l" + id);
                if (r != null) {
                    sel.addSelectionInterval(r, r);
                    lead = id.equals(was) || lead < 0 ? r : lead;
                }
            }
            if (heads != null) {
                int high = Theme.current().scaled(36);
                for (int r = 0; r < now.size(); r++) {
                    if (now.get(r) instanceof Head) {
                        table.setRowHeight(r, high);
                    }
                }
            }
            if (lead < 0 && !free && !now.isEmpty()) {            // the one that took its place
                int r = Math.max(0, Math.min(at, now.size() - 1));
                lead = now.get(r) instanceof Line ? r : next(r, 1);
                lead = lead < 0 ? next(r, -1) : lead;
            }
            if (lead >= 0) {
                sel.addSelectionInterval(lead, lead);                  // the last one added leads
            }
            sel.setValueIsAdjusting(false);
            if (port != null) {
                if (toPicked) {
                    if (lead >= 0) {
                        table.scrollRectToVisible(table.getCellRect(lead, 0, true));
                    }
                } else {
                    int y = seen.y;
                    for (int i = 0; i < before.size() && seen.y > 0; i++) {
                        Integer r = where.get(before.get(i));
                        if (r != null) {
                            y = table.getCellRect(r, 0, true).y + (i == 0 ? off : 0);
                            break;
                        }
                    }
                    int high = now.isEmpty() ? 0 : table.getCellRect(now.size() - 1, 0, true).y + table.getRowHeight(now.size() - 1);
                    port.setViewPosition(new Point(seen.x, Math.max(0, Math.min(y, high - port.getExtentSize().height))));
                }
            }
        } finally {
            filling = false;
        }
        table.getTableHeader().repaint();
        picked.run();
    }

    private static String key(Object row) {
        return row instanceof Line l ? "l" + l.id : "h" + ((Head) row).name;
    }

    private int next(int row, int step) {
        for (int r = row; r >= 0 && r < rows.size(); r += step) {
            if (rows.get(r) instanceof Line) {
                return r;
            }
        }
        return -1;
    }

    boolean empty() {
        return rows.isEmpty();
    }

    /** Lines, also those in a closed group. */
    int size() {
        return all.size();
    }

    boolean head(int row) {
        return row >= 0 && row < rows.size() && rows.get(row) instanceof Head;
    }

    private Line line(int row) {
        return row >= 0 && row < rows.size() && rows.get(row) instanceof Line l ? l : null;
    }

    /** The line the pane on the right is about; null = none. */
    String current() {
        int lead = table.getSelectionModel().getLeadSelectionIndex();
        Line l = lead >= 0 && table.isRowSelected(lead) ? line(lead) : null;
        for (int r : l != null ? new int[0] : table.getSelectedRows()) {
            l = l == null ? line(r) : l;
        }
        return l == null ? null : l.id;
    }

    /** From the top down. */
    List<String> pickedIds() {
        List<String> out = new ArrayList<>();
        for (int r : table.getSelectedRows()) {
            if (line(r) != null) {
                out.add(line(r).id);
            }
        }
        return out;
    }

    /** Every line that is shown, from the top down. */
    List<String> ids() {
        return rows.stream().filter(Line.class::isInstance).map(r -> ((Line) r).id).toList();
    }

    /** Picks this line and shows it; false = it is not among them. */
    boolean pick(String id) {
        for (Line l : all) {
            if (l.id.equals(id) && closed.remove(l.group)) {
                fill(false);
            }
        }
        for (int r = 0; r < rows.size(); r++) {
            if (line(r) != null && line(r).id.equals(id)) {
                table.setRowSelectionInterval(r, r);
                if (r > 0 && head(r - 1)) {
                    table.scrollRectToVisible(table.getCellRect(r - 1, 0, true));
                }
                table.scrollRectToVisible(table.getCellRect(r, 0, true));
                return true;
            }
        }
        return false;
    }

    /** Picks these lines, besides what is picked. */
    void pickAll(java.util.Collection<String> ids) {
        Set<String> want = new HashSet<>(ids);
        ListSelectionModel sel = table.getSelectionModel();
        sel.setValueIsAdjusting(true);
        for (int r = 0; r < rows.size(); r++) {
            if (line(r) != null && want.contains(line(r).id)) {
                sel.addSelectionInterval(r, r);
            }
        }
        sel.setValueIsAdjusting(false);
    }

    // ------------------------------------------------------------------ looks
    private String tip(int r, int c) {
        if (head(r)) {
            Head h = (Head) rows.get(r);
            Group look = heads == null ? null : heads.apply(h.name);
            return (closed.contains(h.name) ? "Bấm để mở: " : "Bấm để thu gọn: ") + (look == null ? h.name : look.before + look.name);
        }
        Line l = line(r);
        if (l == null || c < 0) {
            return null;
        }
        Cell x = l.cells.get(c);
        if (x.look == Look.DOT && l.tip != null) {
            return l.tip;
        }
        if (x.tip != null) {
            return x.tip;
        }
        return CellPaint.cut(part(c), x, r, part(c) == table && still != null ? c - frozen : c);
    }

    final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return rows == null ? 0 : rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns == null ? 0 : columns.size();
        }

        @Override
        public String getColumnName(int c) {
            return columns.get(c).name;
        }

        /** What a screen reader says, what Ctrl+C copies and a test reads. */
        @Override
        public Object getValueAt(int r, int c) {
            if (rows.get(r) instanceof Head h) {
                Group look = heads == null || c > 0 ? null : heads.apply(h.name);
                return c > 0 ? "" : look == null ? h.name + " (" + h.n + ")"
                        : look.before + look.name + (look.more.isEmpty() ? "" : ", " + look.more) + (look.chip.isEmpty() ? "" : ", " + look.chip);
            }
            Cell x = ((Line) rows.get(r)).cells.get(c);
            return x.more.isEmpty() ? x.text : x.text + " " + x.more;
        }
    }

    private final class Paint extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private transient JTable of;
        private int row;
        private int column;
        private boolean on;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            of = t;
            row = r;
            column = modelColumn(t, c);
            on = sel && !head(r);
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, 20);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                CompareTable.quality(g);
                Theme t = Theme.of(of.getBackground(), of.getForeground());
                int w = getWidth(), h = getHeight();
                Group look = head(row) && heads != null ? heads.apply(((Head) rows.get(row)).name) : null;
                if (head(row)) {
                    g.setColor(t.surfaceAlt);
                    g.fillRect(0, 0, w, h);
                }
                if (look != null) {
                    band(g, t, ((Head) rows.get(row)).name, look);
                    return;
                }
                if (head(row)) {
                    band(g, t, (Head) rows.get(row));
                    return;
                }
                Line l = line(row);
                if (l == null) {
                    return;
                }
                CellPaint.cell(g, of, t, w, h, l.cells.get(column), row, column, l.lane, on, !on && grey.test(l.id));
                if (still != null && on && column == column() && row == table.getSelectionModel().getLeadSelectionIndex()) {
                    g.setColor(t.accent.base());                          // the cell that what is said below is about
                    g.drawRect(0, 0, w - 1, h - 1);
                    g.drawRect(1, 1, w - 3, h - 3);
                }
            } finally {
                g.dispose();
            }
        }

        /** The branch, as its row in the tree looks: its colour as ground, a line above and an edge at the left. */
        private void band(Graphics2D g, Theme t, String name, Group k) {
            Theme.Token tone = k.grey ? t.neutral : k.tone;
            int gap = row == 0 ? 0 : t.scaled(6), w = getWidth(), h = getHeight(), high = h - gap;
            g.setColor(t.surface);
            g.fillRect(0, 0, w, gap);
            g.setColor(k.grey ? t.surfaceAlt : AuditRenderer.isHovered(of, row) ? tone.fillStrong() : tone.fill());
            g.fillRect(0, gap, w, high);
            g.setColor(tone.base());
            g.fillRect(0, gap, w, 2);
            Rectangle me = of.getCellRect(row, column, true);
            g.translate(-me.x, gap);
            if (column == 0) {
                g.fillRect(0, 0, LANE, high);
            }
            Color soft = Theme.ensureContrast(t.muted, k.grey ? t.surfaceAlt : tone.fill(), 4.5, !t.dark);
            int x = LANE + 7;
            var open = closed.contains(name) ? Icons.chevronRight(soft, t.scaled(12)) : Icons.chevronDown(soft, t.scaled(12));
            open.paintIcon(this, g, x, (high - open.getIconHeight()) / 2 + 1);
            x += t.scaled(20);
            if (k.icon != null) {
                var i = k.icon.apply(t.scaled(14));
                i.paintIcon(this, g, x, (high - i.getIconHeight()) / 2 + 1);
                x += t.scaled(20);
            }
            FontMetrics bold = g.getFontMetrics(t.boldFont), plain = g.getFontMetrics(t.baseFont);
            int chip = k.chip.isEmpty() ? 0 : g.getFontMetrics(t.smallFont).stringWidth(k.chip) + 32;
            int room = of.getWidth() - 10 - x - plain.stringWidth(k.more) - 10 - chip, own = bold.stringWidth(k.name);
            if (!k.before.isEmpty() && room - own > 60) {                 // the branch itself is never cut before the ones above it
                x = words(g, soft, t.baseFont, CompareTable.clipLeft(k.before, plain, room - own), x, high, room - own);
                room = of.getWidth() - 10 - x - plain.stringWidth(k.more) - 10 - chip;
            }
            x = words(g, k.grey ? soft : t.fg, t.boldFont, k.name, x, high, Math.max(60, room)) + 10;
            x = words(g, soft, t.baseFont, k.more, x, high, of.getWidth() - x) + 10;
            if (chip > 0) {
                CompareTable.chip(g, k.grey ? t.neutral : t.warning, t.smallFont, k.chip, x, high + 2, of.getWidth() - x);
            }
        }

        private int words(Graphics2D g, Color c, Font f, String s, int x, int high, int room) {
            FontMetrics fm = g.getFontMetrics(f);
            String say = BarButton.clip(s, fm, Math.max(0, room));
            g.setFont(f);
            g.setColor(c);
            g.drawString(say, x, (high + 2 - fm.getHeight()) / 2 + fm.getAscent());
            return x + fm.stringWidth(say);
        }

        /** Its name goes on over all columns. */
        private void band(Graphics2D g, Theme t, Head h) {
            Rectangle me = of.getCellRect(row, column, true);
            if (column == 0) {
                var i = closed.contains(h.name) ? Icons.chevronRight(t.muted, t.scaled(12)) : Icons.chevronDown(t.muted, t.scaled(12));
                i.paintIcon(this, g, 6, (getHeight() - i.getIconHeight()) / 2);
            }
            int from = 6 + t.scaled(12) + 6 - me.x, room = of.getWidth() - t.scaled(80);
            int x = CellPaint.text(g, t.fg, t.boldFont, h.name, from, getHeight(), Math.max(60, room));
            CellPaint.text(g, t.muted, t.baseFont, String.valueOf(h.n), x + 10, getHeight(), Integer.MAX_VALUE);
            g.setColor(t.border);
            g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
        }
    }

    /** The names of the columns, with the direction on the one it is sorted by. */
    private final class Top extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private transient JTable of;
        private int column;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            of = t;
            column = modelColumn(t, c);
            String name = columns.get(column).name, more = under == null ? null : under.apply(column);
            setToolTipText(fixed ? null : more == null ? "Bấm để xếp theo " + name.toLowerCase(Locale.ROOT) : name + ", " + more + "\nBấm để xếp theo cột này");
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, Theme.current().scaled(under == null ? 28 : 44));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.of(of.getBackground(), of.getForeground());
            CellPaint.head(g, this, t, getWidth(), getHeight(), columns.get(column).name, under == null ? null : under.apply(column), column,
                    sorted != column ? 0 : down ? -1 : 1);
            g.dispose();
        }
    }
}
