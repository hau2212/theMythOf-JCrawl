package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.ui.GroupTable.Look;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16: a list in a dialog whose rows are ticked: a click anywhere in a row, Space on the picked ones, the box in the header for all
 * that is shown. A row that cannot be ticked says why in its own cells.
 */
final class TickTable<K> {
    /** {@code tone}: null = plain; {@code chip}: with an edge around it; {@code mono}: a path or a host; {@code link}: words after it to click. */
    record Cell(String text, Function<Theme, Theme.Token> tone, Look look, String link) {
        private Cell(String text, Function<Theme, Theme.Token> tone, Look look) {
            this(text, tone, look, "");
        }

        Cell link(String words) {
            return new Cell(text, tone, look, words);
        }

        boolean chip() {
            return look == Look.CHIP;
        }

        boolean mono() {
            return look == Look.MONO;
        }

        static Cell of(String s) {
            return new Cell(s, null, Look.PLAIN);
        }

        static Cell mono(String s) {
            return new Cell(s, null, Look.MONO);
        }

        static Cell chip(String s, Function<Theme, Theme.Token> tone) {
            return new Cell(s, tone, Look.CHIP);
        }

        static Cell in(String s, Function<Theme, Theme.Token> tone) {
            return new Cell(s, tone, Look.PLAIN);
        }

        /** V_16.23: these look as in {@link GroupTable.Cell}. */
        static Cell method(String m) {
            return new Cell(m, null, Look.METHOD);
        }

        static Cell number(String s) {
            return new Cell(s, null, Look.NUMBER);
        }

        static Cell api(int gid) {
            return number(String.valueOf(gid));
        }

        /** 0 = nothing came back. */
        static Cell status(int code) {
            return code <= 0 ? of("") : new Cell(String.valueOf(code), null, Look.STATUS);
        }
    }

    /** {@code edge}: the colour at the left of the row, null = none. */
    record Row<K>(K key, boolean can, List<Cell> cells, Function<Theme, Theme.Token> edge) {
        Row(K key, boolean can, List<Cell> cells) {
            this(key, can, cells, null);
        }
    }

    private static final int PAD = 6;
    /** How many lines a cell may have, 1 = one and cut. */
    private int most = 1;
    private int least;
    private java.util.function.Consumer<K> onLink;
    /** The column that is typed in, -1 = none. */
    private int typed = -1;
    private java.util.function.BiConsumer<K, String> onType;
    /** On a page a click picks the row, only the box ticks it. */
    private boolean page;

    final ThemedTable table;
    private final Model model = new Model();
    private final String[] columns;
    private final Runnable changed;
    private List<Row<K>> rows = List.of();
    private final Set<K> on = new LinkedHashSet<>();

    TickTable(String name, String[] columns, int[] widths, Runnable changed) {
        this.columns = columns;
        this.changed = changed;
        table = new ThemedTable(model) {
            private static final long serialVersionUID = 1L;

            @Override
            public String getToolTipText(MouseEvent e) {
                int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
                if (r < 0 || c < 1) {
                    return null;
                }
                Cell x = rows.get(r).cells.get(c - 1);
                FontMetrics fm = getFontMetrics(font(x, Theme.current()));
                int w = getCellRect(r, c, false).width - (x.chip() ? 24 : 12);
                return fm.stringWidth(x.text) > w && (most == 1 || lines(x.text, fm, w, Integer.MAX_VALUE).size() > most) ? x.text : null;
            }
        };
        model.fireTableStructureChanged();
        Ui.style(table);
        RowSize.follow(table, this::heights);
        table.setExtensionHeaderRenderer(new Head());
        table.getTableHeader().setReorderingAllowed(false);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.getAccessibleContext().setAccessibleName(name);
        Paint cell = new Paint();
        for (int c = 0; c <= columns.length; c++) {
            var col = table.getColumnModel().getColumn(c);
            int w = Theme.current().scaled(c == 0 ? 36 : widths[c - 1]);
            col.setCellRenderer(cell);
            col.setPreferredWidth(w);
            if (c == 0 || w < Theme.current().scaled(160)) {
                col.setMaxWidth(w);
            }
            // a code, a time, a method: narrower would only show dots, so the columns with words give way
            int head = c == 0 ? 0 : table.getFontMetrics(Theme.current().boldFont).stringWidth(columns[c - 1]) + 16;
            col.setMinWidth(c == 0 ? Theme.current().scaled(28) : w < Theme.current().scaled(120) ? w : Math.min(w, head));
        }
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint());
                int c = table.columnAtPoint(e.getPoint());
                if (page ? c != 0 && linkAt(e) == null : typed >= 0 && c == typed + 1) {
                    return;                                      // that click picks, or types
                }
                if (SwingUtilities.isLeftMouseButton(e) && r >= 0 && !e.isShiftDown() && !e.isControlDown()) {
                    if (linkAt(e) == null) {
                        flip(List.of(rows.get(r)));
                    } else if (onLink != null) {
                        K k = rows.get(r).key;
                        Ui.runSafe(table, () -> onLink.accept(k));
                    }
                }
            }
        });
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && table.columnAtPoint(e.getPoint()) == 0) {
                    flip(rows);
                }
            }
        });
        Ui.key(table, "SPACE", () -> {
            List<Row<K>> l = new ArrayList<>();
            for (int r : table.getSelectedRows()) {
                l.add(rows.get(r));
            }
            flip(l);
        });
    }

    // ------------------------------------------------------------------ V_16.17: rows with several lines, a coloured edge, words to click
    /** Rows as high as their words need, {@code lines} lines at most. */
    TickTable<K> tall(int lines, int leastHigh, java.util.function.Consumer<K> link) {
        most = lines;
        least = leastHigh;
        onLink = link;
        table.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                heights();
            }
        });
        table.getColumnModel().addColumnModelListener(new javax.swing.event.TableColumnModelListener() {
            @Override
            public void columnMarginChanged(javax.swing.event.ChangeEvent e) {
                heights();
            }

            @Override
            public void columnAdded(javax.swing.event.TableColumnModelEvent e) {
                // the columns stay
            }

            @Override
            public void columnRemoved(javax.swing.event.TableColumnModelEvent e) {
                // the columns stay
            }

            @Override
            public void columnMoved(javax.swing.event.TableColumnModelEvent e) {
                // the columns stay
            }

            @Override
            public void columnSelectionChanged(javax.swing.event.ListSelectionEvent e) {
                // no other height
            }
        });
        table.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                table.setCursor(java.awt.Cursor.getPredefinedCursor(linkAt(e) == null ? java.awt.Cursor.DEFAULT_CURSOR : java.awt.Cursor.HAND_CURSOR));
            }
        });
        Ui.key(table, "ENTER", () -> {
            int r = table.getSelectedRow();
            if (r >= 0 && rows.get(r).cells.stream().anyMatch(c -> !c.link.isEmpty())) {
                onLink.accept(rows.get(r).key);
            }
        });
        return this;
    }

    /** Column {@code c} is typed in: a click, F2, or simply typing. {@code said} hears what was typed when the cell is left. */
    TickTable<K> types(int c, java.util.function.BiConsumer<K, String> said) {
        typed = c;
        onType = said;
        javax.swing.JTextField f = new javax.swing.JTextField();
        f.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, PAD - 2, 0, PAD - 2));
        javax.swing.DefaultCellEditor e = new javax.swing.DefaultCellEditor(f);
        e.setClickCountToStart(1);
        table.getColumnModel().getColumn(c + 1).setCellEditor(e);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.setSurrendersFocusOnKeystroke(true);
        Ui.key(table, "F2", () -> {
            int r = table.getSelectedRow();
            if (r >= 0 && table.editCellAt(r, typed + 1)) {
                f.requestFocusInWindow();
                f.selectAll();
            }
        });
        return this;
    }

    /** V_16.21: for a page: a click picks rows and shows them ({@code picked} hears of it), the box ticks, what is typed in needs a double click or F2. */
    TickTable<K> page(Runnable picked) {
        page = true;
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling) {
                picked.run();
            }
        });
        if (typed >= 0 && table.getColumnModel().getColumn(typed + 1).getCellEditor() instanceof javax.swing.DefaultCellEditor e) {
            e.setClickCountToStart(2);
        }
        return this;
    }

    /** V_16.25: a list to pick from, nothing to tick. */
    TickTable<K> plain(Runnable picked) {
        want(-1, false);
        return page(picked);
    }

    /** What the columns are when they are shown: least, most, usual. */
    private final java.util.Map<Integer, int[]> sizes = new java.util.HashMap<>();

    /** V_16.25: column {@code c} goes when there is no room for it, and comes back; -1 = the box. */
    TickTable<K> want(int c, boolean on) {
        var col = table.getColumnModel().getColumn(c + 1);
        int[] was = sizes.get(c);
        if (on == (was == null)) {
            return this;
        }
        if (on) {
            sizes.remove(c);
            col.setMaxWidth(was[1]);
            col.setPreferredWidth(was[2]);
            col.setMinWidth(was[0]);
        } else {
            sizes.put(c, new int[] {col.getMinWidth(), col.getMaxWidth(), col.getPreferredWidth()});
            col.setMinWidth(0);
            col.setPreferredWidth(0);
            col.setMaxWidth(0);
        }
        return this;
    }

    /** Column {@code c} is never narrower than it usually is: its words are the ones that count. */
    TickTable<K> keep(int c) {
        var col = table.getColumnModel().getColumn(c + 1);
        col.setMinWidth(col.getPreferredWidth());
        return this;
    }

    private boolean filling;

    /** The rows that are picked, as they stand. */
    List<K> picked() {
        List<K> l = new ArrayList<>();
        for (int r : table.getSelectedRows()) {
            l.add(rows.get(r).key);
        }
        return l;
    }

    /** What is still being typed counts. */
    void done() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
    }

    private void heights() {
        if (table.getRowHeight() != RowSize.row()) {
            table.rowHeight(RowSize.row());
        }
        if (most == 1) {
            return;
        }
        Theme t = Theme.current();
        for (int r = 0; r < rows.size(); r++) {
            int h = Math.max(RowSize.row(), t.scaled(least));
            for (int c = 1; c <= columns.length; c++) {
                Cell x = rows.get(r).cells.get(c - 1);
                if (!x.chip() && !x.mono()) {
                    FontMetrics fm = table.getFontMetrics(font(x, t));
                    h = Math.max(h, lines(x.text, fm, table.getColumnModel().getColumn(c).getWidth() - 2 * PAD, most).size() * fm.getHeight() + t.scaled(14));
                }
            }
            if (table.getRowHeight(r) != h) {
                table.rowHeight(r, h);
            }
        }
    }

    /** The words in lines no wider than {@code width}; what does not fit into {@code most} lines ends with dots. */
    static List<String> lines(String text, FontMetrics fm, int width, int most) {
        List<String> out = new ArrayList<>();
        for (String part : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : part.split(" ")) {
                String with = line.length() == 0 ? word : line + " " + word;
                if (line.length() > 0 && fm.stringWidth(with) > width) {
                    out.add(line.toString());
                    line.setLength(0);
                    with = word;
                }
                while (fm.stringWidth(with) > width && with.length() > 1) {             // one long word, a path
                    int n = with.length() - 1;
                    while (n > 1 && fm.stringWidth(with.substring(0, n)) > width) {
                        n--;
                    }
                    out.add(with.substring(0, n));
                    with = with.substring(n);
                }
                line.setLength(0);
                line.append(with);
                if (out.size() > most) {
                    break;
                }
            }
            out.add(line.toString());
            if (out.size() > most) {
                break;
            }
        }
        if (out.size() > most) {
            String last = String.join(" ", out.subList(most - 1, out.size()));
            out = new ArrayList<>(out.subList(0, most - 1));
            out.add(BarButton.clip(last + "...", fm, width));
        }
        return out;
    }

    /** The words to click under the mouse, null = none. */
    private String linkAt(MouseEvent e) {
        int r = table.rowAtPoint(e.getPoint()), c = table.columnAtPoint(e.getPoint());
        if (r < 0 || c < 1 || rows.get(r).cells.get(c - 1).link.isEmpty()) {
            return null;
        }
        Cell x = rows.get(r).cells.get(c - 1);
        int from = table.getCellRect(r, c, false).x + linkFrom(x, Theme.current()), w = table.getFontMetrics(Theme.current().baseFont).stringWidth(x.link);
        return e.getX() >= from - 4 && e.getX() <= from + w + 4 ? x.link : null;
    }

    private int linkFrom(Cell c, Theme t) {
        int w = table.getFontMetrics(font(c, t)).stringWidth(c.text);
        return c.text.isEmpty() ? PAD : c.chip() ? 4 + w + 14 + Theme.SPACE_2 : PAD + w + Theme.SPACE_2;
    }

    /** Numbers stand at the right edge, and so does the name of their column. */
    private boolean numbers(int column) {
        for (Row<K> r : rows) {
            if (!r.cells.get(column).text.isEmpty()) {
                return r.cells.get(column).look == Look.NUMBER;
            }
        }
        return false;
    }

    List<Row<K>> rows() {
        return rows;
    }

    /** Other rows; ticks of rows that are not shown stay. */
    void show(List<Row<K>> now) {
        Set<K> picked = new HashSet<>();
        for (int r : table.getSelectedRows()) {
            picked.add(rows.get(r).key);
        }
        boolean same = page && now.size() == rows.size() && java.util.stream.IntStream.range(0, now.size()).allMatch(i -> now.get(i).key.equals(rows.get(i).key));
        if (same) {                                              // what is picked and what is being typed stays
            rows = now;
            table.repaint();
        } else {
            if (page) {
                done();                                          // goes to the row it was typed in
            }
            filling = true;
            rows = now;
            model.fireTableDataChanged();
            for (int r = 0; r < now.size(); r++) {
                if (picked.contains(now.get(r).key)) {
                    table.addRowSelectionInterval(r, r);
                }
            }
            filling = false;
        }
        table.getTableHeader().repaint();
        heights();
    }

    Set<K> ticked() {
        return new LinkedHashSet<>(on);
    }

    void tick(java.util.Collection<K> keys) {
        on.clear();
        on.addAll(keys);
        told();
    }

    /** All that is shown; again: none of it. */
    void flipAll() {
        flip(rows);
    }

    /** What a click on that row does. */
    void flip(K key) {
        flip(rows.stream().filter(r -> r.key.equals(key)).toList());
    }

    private Function<K, Object> place;

    /** V_16.18: of the rows with the same {@code place} only one is ticked, the last one clicked; null = a row on its own. */
    TickTable<K> oneOf(Function<K, Object> of) {
        place = of;
        return this;
    }

    /** One for each place, the ticked one before the others. */
    private List<K> onePerPlace(List<K> keys) {
        java.util.Map<Object, K> of = new java.util.HashMap<>();
        for (K k : keys) {
            Object p = place.apply(k);
            if (p != null && (!of.containsKey(p) || on.contains(k))) {
                of.put(p, k);
            }
        }
        return keys.stream().filter(k -> place.apply(k) == null || of.get(place.apply(k)).equals(k)).toList();
    }

    private void flip(List<Row<K>> l) {
        List<K> keys = l.stream().filter(Row::can).map(Row::key).toList();
        keys = place == null ? keys : onePerPlace(keys);
        if (keys.isEmpty()) {
            return;
        }
        if (on.containsAll(keys)) {
            keys.forEach(on::remove);
        } else {
            for (K k : keys) {
                Object p = place == null ? null : place.apply(k);
                if (p != null) {
                    on.removeIf(o -> p.equals(place.apply(o)));
                }
                on.add(k);
            }
        }
        told();
    }

    private void told() {
        table.repaint();
        table.getTableHeader().repaint();
        changed.run();
    }

    private static Font font(Cell c, Theme t) {
        return switch (c.look) {
            case MONO -> t.monoFont;
            case CHIP -> t.smallFont;
            case METHOD -> t.smallBoldFont;
            case STATUS -> t.boldFont;
            default -> t.baseFont;
        };
    }

    private final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return rows == null ? 0 : rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns == null ? 0 : columns.length + 1;
        }

        @Override
        public String getColumnName(int c) {
            return c == 0 ? "Chọn" : columns[c - 1];
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            return typed >= 0 && c == typed + 1;
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            K k = rows.get(r).key;
            String s = String.valueOf(v).trim();
            if (!s.equals(rows.get(r).cells.get(c - 1).text)) {
                Ui.runSafe(table, () -> onType.accept(k, s));
            }
        }

        @Override
        public Object getValueAt(int r, int c) {
            return c == 0 ? (Object) on.contains(rows.get(r).key) : rows.get(r).cells.get(c - 1).text;
        }
    }

    private final class Paint extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private transient JTable of;
        private int row;
        private int column;
        private boolean picked;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            of = t;
            row = r;
            column = c;
            picked = sel;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, 20);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.of(of.getBackground(), of.getForeground());
            Row<K> r = rows.get(row);
            int w = getWidth(), h = getHeight();
            g.setColor(picked && (page || of.isFocusOwner()) ? t.rowPick : AuditRenderer.isHovered(of, row) ? t.hover : t.surface);
            g.fillRect(0, 0, w, h);
            if (column == 0) {
                int s = t.scaled(15);
                CompareTable.box(g, t, (w - s) / 2, (h - s) / 2, s, on.contains(r.key) ? 1 : 0, !r.can);
            } else {
                Cell c = r.cells.get(column - 1);
                Theme.Token k = c.tone == null ? null : c.tone.apply(t);
                Font f = font(c, t);
                if (c.chip()) {
                    CompareTable.chip(g, k == null ? t.neutral : k, f, c.text, 4, h, w - 8);
                } else if (c.look == Look.METHOD) {
                    CellPaint.method(g, r.can ? CellPaint.methodInk(t, c.text) : t.muted, t, c.text, PAD, h, w - 2 * PAD);
                } else if (c.look == Look.NUMBER) {
                    CellPaint.right(g, k == null ? t.muted : k.text(), f, c.text, PAD, w - PAD, h);
                } else if (c.look == Look.STATUS) {
                    CellPaint.text(g, r.can ? t.statusColor(Integer.parseInt(c.text)) : t.muted, f, c.text, PAD, h, w - 2 * PAD);
                } else if (most > 1 && !c.mono()) {
                    FontMetrics fm = g.getFontMetrics(f);
                    g.setFont(f);
                    g.setColor(k != null ? t.words(k) : t.fg);
                    List<String> l = lines(c.text, fm, w - 2 * PAD, most);
                    int y = (h - l.size() * fm.getHeight()) / 2 + fm.getAscent();
                    for (String s : l) {
                        g.drawString(s, PAD, y);
                        y += fm.getHeight();
                    }
                } else {
                    FontMetrics fm = g.getFontMetrics(f);
                    g.setFont(f);
                    g.setColor(k != null ? t.words(k) : r.can ? t.fg : t.muted);
                    String s = c.mono() ? CompareTable.clipLeft(c.text, fm, w - 12) : BarButton.clip(c.text, fm, w - 12);
                    g.drawString(s, 6, (h - fm.getHeight()) / 2 + fm.getAscent());
                }
                if (!c.link.isEmpty()) {
                    FontMetrics fm = g.getFontMetrics(t.baseFont);
                    g.setFont(t.baseFont);
                    g.setColor(t.accent.text());
                    g.drawString(c.link, linkFrom(c, t), (h - fm.getHeight()) / 2 + fm.getAscent());
                }
            }
            if (column == 0 && r.edge != null) {
                g.setColor(r.edge.apply(t).base());
                g.fillRect(0, 0, t.scaled(4), h);
            }
            g.dispose();
        }
    }

    private final class Head extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private final AuditRenderer.HeaderRenderer words = new AuditRenderer.HeaderRenderer();
        private transient JTable of;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            if (c != 0) {
                return words.right(numbers(c - 1)).getTableCellRendererComponent(t, v, sel, focused, r, c);
            }
            of = t;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(36, 24);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.of(of.getBackground(), of.getForeground());
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(t.border);
            g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
            List<Row<K>> can = rows.stream().filter(Row::can).toList();
            long n = can.stream().filter(r -> on.contains(r.key)).count();
            int s = t.scaled(15);
            CompareTable.box(g, t, (getWidth() - s) / 2, (getHeight() - s) / 2, s, n == 0 ? 0 : n == can.size() ? 1 : 2, can.isEmpty());
            g.dispose();
        }
    }
}
