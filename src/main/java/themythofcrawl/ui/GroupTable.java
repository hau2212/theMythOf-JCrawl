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
    enum Look { PLAIN, MONO, CHIP, DOT }

    /** {@code more}: grey words behind it; {@code key}: what it is sorted by. */
    record Cell(String text, Function<Theme, Theme.Token> tone, Look look, String more, Comparable<?> key) {
        static Cell of(String s) {
            return new Cell(s, null, Look.PLAIN, "", null);
        }

        static Cell in(String s, Function<Theme, Theme.Token> tone) {
            return new Cell(s, tone, Look.PLAIN, "", null);
        }

        static Cell mono(String s) {
            return new Cell(s, null, Look.MONO, "", null);
        }

        static Cell method(String m) {
            return new Cell(m, t -> t.method(m), Look.CHIP, "", null);
        }

        static Cell dot(String s, Function<Theme, Theme.Token> tone, String more) {
            return new Cell(s, tone, Look.DOT, more, null);
        }

        Cell by(Comparable<?> k) {
            return new Cell(text, tone, look, more, k);
        }
    }

    /** {@code most} 0 = as wide as there is room. */
    record Column(String name, int width, int least, int most) {
    }

    /** {@code group} "" = under none; {@code tip} null = the words that are cut. */
    record Line(String id, String group, List<Cell> cells, String tip) {
    }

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
            int was = getSelectionModel().getLeadSelectionIndex(), to = row;
            if (row >= 0 && row < rows.size() && rows.get(row) instanceof Head) {             // a group row is passed over
                int step = row < was ? -1 : 1;
                to = next(row, step);
                to = to < 0 ? next(row, -step) : to;
            }
            if (to >= 0) {
                super.changeSelection(to, column, toggle, extend);
                if (to > 0 && rows.get(to - 1) instanceof Head) {
                    scrollRectToVisible(getCellRect(to - 1, column, true));
                    scrollRectToVisible(getCellRect(to, column, true));
                }
            }
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            return tip(rowAtPoint(e.getPoint()), columnAtPoint(e.getPoint()));
        }
    };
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
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            private int edge;

            @Override
            public void mousePressed(MouseEvent e) {
                edge = table.getTableHeader().getCursor().getType();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (edge == java.awt.Cursor.E_RESIZE_CURSOR) {
                    keep();
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int c = table.columnAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && c >= 0 && edge != java.awt.Cursor.E_RESIZE_CURSOR) {
                    sort(c);
                }
            }
        });
    }

    GroupTable onSort(Runnable r) {
        onSort = r;
        return this;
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
        } finally {
            filling = false;
        }
        Paint cell = new Paint();
        Theme t = Theme.current();
        for (int c = 0; c < cs.size(); c++) {
            TableColumn col = table.getColumnModel().getColumn(c);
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
        widths.put(columns, java.util.stream.IntStream.range(0, columns.size()).map(c -> table.getColumnModel().getColumn(c).getWidth()).toArray());
    }

    /** Up, down, and back to the order it came in. */
    void sort(int c) {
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
                table.repaint(table.getCellRect(r, 0, true).union(table.getCellRect(r, columns.size() - 1, true)));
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
        filling = true;
        try {
            rows = now;
            model.fireTableDataChanged();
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
            if (lead < 0 && !now.isEmpty()) {                     // the one that took its place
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
                    int high = now.size() * table.getRowHeight();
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

    // ------------------------------------------------------------------ looks
    private String tip(int r, int c) {
        if (head(r)) {
            Head h = (Head) rows.get(r);
            return (closed.contains(h.name) ? "Bấm để mở: " : "Bấm để thu gọn: ") + h.name;
        }
        Line l = line(r);
        if (l == null || c < 0) {
            return null;
        }
        Cell x = l.cells.get(c);
        if (x.look == Look.DOT && l.tip != null) {
            return l.tip;
        }
        String s = x.text + (x.more.isEmpty() ? "" : " " + x.more);
        return table.getFontMetrics(font(x, Theme.current())).stringWidth(s) > table.getCellRect(r, c, false).width - 14 ? s : null;
    }

    private static Font font(Cell c, Theme t) {
        return switch (c.look) {
            case MONO -> t.monoFont;
            case CHIP -> t.smallBoldFont;
            default -> t.baseFont;
        };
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
                return c == 0 ? h.name + " (" + h.n + ")" : "";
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
            column = c;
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
                g.setColor(head(row) ? t.surfaceAlt : on ? t.rowPick : AuditRenderer.isHovered(of, row) ? t.hover : t.surface);
                g.fillRect(0, 0, w, h);
                if (head(row)) {
                    band(g, t, (Head) rows.get(row));
                    return;
                }
                Line l = line(row);
                if (l == null) {
                    return;
                }
                Cell x = l.cells.get(column);
                Theme.Token k = x.tone == null ? null : x.tone.apply(t);
                Color ink = k == null ? t.fg : k == t.neutral ? t.muted : k.text();
                Font f = font(x, t);
                switch (x.look) {
                    case CHIP -> CompareTable.chip(g, k == null ? t.neutral : k, f, x.text, 6, h, w - 8);
                    case MONO -> text(g, ink, f, CompareTable.clipLeft(x.text, g.getFontMetrics(f), w - 14), 7, w);
                    case DOT -> {
                        int d = t.scaled(8);
                        g.setColor(k == null ? t.muted : k.base());
                        g.fillOval(7, (h - d) / 2, d, d);
                        int end = text(g, t.fg, f, x.text, 7 + d + 7, w - d - 20);
                        if (!x.more.isEmpty()) {
                            text(g, t.muted, f, x.more, end + 8, w - end - 12);
                        }
                    }
                    default -> {
                        int end = text(g, ink, f, x.text, 7, w - 14);
                        if (!x.more.isEmpty()) {
                            text(g, t.muted, f, x.more, end + (x.text.isEmpty() ? 0 : 8), w - end - 12);
                        }
                    }
                }
                g.setColor(t.grid);
                g.drawLine(0, h - 1, w, h - 1);
                if (on) {
                    g.setColor(t.rowPickEdge);
                    g.drawLine(0, 0, w, 0);
                    g.drawLine(0, h - 1, w, h - 1);
                    if (column == 0) {
                        g.fillRect(0, 0, 3, h);
                    }
                }
            } finally {
                g.dispose();
            }
        }

        private int text(Graphics2D g, Color c, Font f, String s, int x, int room) {
            if (room < 8) {
                return x;
            }
            FontMetrics fm = g.getFontMetrics(f);
            g.setFont(f);
            g.setColor(c);
            String say = BarButton.clip(s, fm, room);
            g.drawString(say, x, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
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
            int x = text(g, t.fg, t.boldFont, h.name, from, Math.max(60, room));
            text(g, t.muted, t.baseFont, String.valueOf(h.n), x + 10, Integer.MAX_VALUE);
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
            column = c;
            setToolTipText("Bấm để xếp theo " + columns.get(c).name.toLowerCase(Locale.ROOT));
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, Theme.current().scaled(28));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.of(of.getBackground(), of.getForeground());
            int w = getWidth(), h = getHeight();
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, w, h);
            FontMetrics fm = g.getFontMetrics(t.boldFont);
            g.setFont(t.boldFont);
            g.setColor(t.fg);
            boolean mine = sorted == column;
            int arrow = mine ? t.scaled(14) : 0;
            String s = BarButton.clip(columns.get(column).name, fm, w - 12 - arrow);
            g.drawString(s, 7, (h - fm.getHeight()) / 2 + fm.getAscent());
            if (mine) {
                var i = down ? Icons.chevronDown(t.accent.text(), t.scaled(11)) : Icons.chevronUp(t.accent.text(), t.scaled(11));
                i.paintIcon(this, g, 7 + fm.stringWidth(s) + 4, (h - i.getIconHeight()) / 2);
            }
            g.setColor(t.border);
            g.drawLine(0, h - 1, w, h - 1);
            if (column > 0) {
                g.drawLine(0, 6, 0, h - 8);
            }
            g.dispose();
        }
    }
}
