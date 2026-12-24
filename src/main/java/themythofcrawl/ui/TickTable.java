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

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16: a list in a dialog whose rows are ticked: a click anywhere in a row, Space on the picked ones, the box in the header for all
 * that is shown. A row that cannot be ticked says why in its own cells.
 */
final class TickTable<K> {
    /** {@code tone}: null = plain; {@code chip}: with an edge around it; {@code mono}: a path or a host. */
    record Cell(String text, Function<Theme, Theme.Token> tone, boolean chip, boolean mono) {
        static Cell of(String s) {
            return new Cell(s, null, false, false);
        }

        static Cell mono(String s) {
            return new Cell(s, null, false, true);
        }

        static Cell chip(String s, Function<Theme, Theme.Token> tone) {
            return new Cell(s, tone, true, false);
        }

        static Cell in(String s, Function<Theme, Theme.Token> tone) {
            return new Cell(s, tone, false, false);
        }
    }

    record Row<K>(K key, boolean can, List<Cell> cells) {
    }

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
                return fm.stringWidth(x.text) > getCellRect(r, c, false).width - (x.chip ? 24 : 12) ? x.text : null;
            }
        };
        model.fireTableStructureChanged();
        Ui.style(table);
        table.setRowHeight(Theme.current().scaled(28));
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
        }
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && r >= 0 && !e.isShiftDown() && !e.isControlDown()) {
                    flip(List.of(rows.get(r)));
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

    /** Other rows; ticks of rows that are not shown stay. */
    void show(List<Row<K>> now) {
        Set<K> picked = new HashSet<>();
        for (int r : table.getSelectedRows()) {
            picked.add(rows.get(r).key);
        }
        rows = now;
        model.fireTableDataChanged();
        for (int r = 0; r < now.size(); r++) {
            if (picked.contains(now.get(r).key)) {
                table.addRowSelectionInterval(r, r);
            }
        }
        table.getTableHeader().repaint();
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

    private void flip(List<Row<K>> l) {
        List<K> keys = l.stream().filter(Row::can).map(Row::key).toList();
        if (keys.isEmpty()) {
            return;
        }
        if (on.containsAll(keys)) {
            keys.forEach(on::remove);
        } else {
            on.addAll(keys);
        }
        told();
    }

    private void told() {
        table.repaint();
        table.getTableHeader().repaint();
        changed.run();
    }

    private static Font font(Cell c, Theme t) {
        return c.mono ? t.monoFont : c.chip ? t.smallFont : t.baseFont;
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
            g.setColor(picked && of.isFocusOwner() ? t.rowPick : AuditRenderer.isHovered(of, row) ? t.hover : t.surface);
            g.fillRect(0, 0, w, h);
            if (column == 0) {
                int s = t.scaled(15);
                CompareTable.box(g, t, (w - s) / 2, (h - s) / 2, s, on.contains(r.key) ? 1 : 0, !r.can);
            } else {
                Cell c = r.cells.get(column - 1);
                Theme.Token k = c.tone == null ? null : c.tone.apply(t);
                Font f = font(c, t);
                if (c.chip) {
                    CompareTable.chip(g, k == null ? t.neutral : k, f, c.text, 4, h, w - 8);
                } else {
                    FontMetrics fm = g.getFontMetrics(f);
                    g.setFont(f);
                    g.setColor(k != null ? k == t.neutral ? t.muted : k.text() : r.can ? t.fg : t.muted);
                    String s = c.mono ? CompareTable.clipLeft(c.text, fm, w - 12) : BarButton.clip(c.text, fm, w - 12);
                    g.drawString(s, 6, (h - fm.getHeight()) / 2 + fm.getAscent());
                }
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
                return words.getTableCellRendererComponent(t, v, sel, focused, r, c);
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
