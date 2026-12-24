package themythofcrawl.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.16: the APIs of one group of "Đối chiếu", under a row for each host. The first column ticks: one API, a whole host, or, in the
 * header, all that is shown. Arrows go from API to API, Space ticks the picked ones.
 */
final class CompareTable {
    static final int TICK = 0, METHOD = 1, PATH = 2, FIRST = 3;
    private static final String[] COLS = {"Chọn", "Method", "Đường dẫn", "", "", ""};

    /** The row above the APIs of one host. */
    private record Host(String name, List<CompareLine> of) {
    }

    final Model model = new Model();
    final ThemedTable table = new ThemedTable(model) {
        private static final long serialVersionUID = 1L;

        @Override
        public void changeSelection(int row, int column, boolean toggle, boolean extend) {
            int was = getSelectionModel().getLeadSelectionIndex(), to = row;
            if (host(row) != null) {             // the row of a host is passed over
                int step = row < was ? -1 : 1;
                to = next(row, step);
                to = to < 0 ? next(row, -step) : to;
            }
            if (to >= 0) {
                super.changeSelection(to, column, toggle, extend);
                if (to > 0 && host(to - 1) != null) {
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
    private List<CompareLine> all = List.of();
    private List<Object> rows = List.of();
    private String[] search = {};
    private Group group = Group.HISTORY;
    private final Set<String> ticked = new HashSet<>();
    private final Runnable changed;
    private final Consumer<Entry> picked;
    private boolean filling;
    /** Nothing can be ticked while something runs. */
    private boolean locked;

    /** {@code changed}: other ticks; {@code picked}: another row, null = none. */
    CompareTable(Runnable changed, Consumer<Entry> picked) {
        this.changed = changed;
        this.picked = picked;
        Ui.style(table);
        table.setRowHeight(Theme.current().scaled(29));
        table.setExtensionHeaderRenderer(new Head());
        table.getTableHeader().setReorderingAllowed(false);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.getAccessibleContext().setAccessibleName("API của nhóm đang xem");
        Cell cell = new Cell();
        int[] width = {36, 84, 420, 130, 170, 190}, least = {36, 76, 140, 70, 60, 80};
        for (int c = 0; c < COLS.length; c++) {
            var col = table.getColumnModel().getColumn(c);
            col.setCellRenderer(cell);
            col.setMinWidth(Theme.current().scaled(least[c]));
            col.setPreferredWidth(Theme.current().scaled(width[c]));
            if (c < PATH) {
                col.setMaxWidth(Theme.current().scaled(width[c]));
            }
        }
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling) {
                picked.accept(current());
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && r >= 0 && table.columnAtPoint(e.getPoint()) == TICK && !e.isShiftDown() && !e.isControlDown()) {
                    click(r);
                }
            }
        });
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && table.columnAtPoint(e.getPoint()) == TICK) {
                    tickAll();
                }
            }
        });
        Ui.key(table, "SPACE", this::space);
        group(Group.HISTORY);
    }

    // ------------------------------------------------------------------ rows
    /** Another group: nothing is ticked and the first API is picked. */
    void group(Group g) {
        group = g;
        ticked.clear();
        String[] names = CompareLine.columns(g);
        for (int i = 0; i < names.length; i++) {
            table.getColumnModel().getColumn(FIRST + i).setHeaderValue(names[i]);
        }
        table.getTableHeader().repaint();
    }

    Group group() {
        return group;
    }

    /** The APIs of the group. What is picked and ticked stays; when the picked one is gone, the one that took its place is picked. */
    void show(List<CompareLine> lines) {
        all = lines;
        Set<String> there = new HashSet<>();
        lines.forEach(l -> there.add(l.api().key()));
        ticked.retainAll(there);
        fill();
    }

    /** Every word has to be there; "" = all of them. */
    void search(String text) {
        String t = text.trim().toLowerCase(java.util.Locale.ROOT);
        search = t.isEmpty() ? new String[0] : t.split("\\s+");
        fill();
    }

    private void fill() {
        Entry was = current();
        int at = Math.max(0, table.getSelectedRow());
        Set<String> keep = new HashSet<>();
        picked().forEach(x -> keep.add(x.key()));
        List<Object> now = new ArrayList<>();
        Host host = null;
        for (CompareLine l : all) {
            if (!l.has(search)) {
                continue;
            }
            if (host == null || !host.name.equals(l.api().host())) {
                host = new Host(l.api().host(), new ArrayList<>());
                now.add(host);
            }
            host.of.add(l);
            now.add(l);
        }
        filling = true;
        try {
            rows = now;
            model.fireTableDataChanged();
            int lead = -1;
            for (int r = 0; r < now.size(); r++) {
                if (now.get(r) instanceof CompareLine l && keep.contains(l.api().key())) {
                    table.addRowSelectionInterval(r, r);
                    lead = was != null && l.api().key().equals(was.key()) || lead < 0 ? r : lead;
                }
            }
            if (lead < 0 && !now.isEmpty()) {
                int r = Math.min(at, now.size() - 1);
                lead = now.get(r) instanceof CompareLine ? r : next(r, 1);
                if (lead >= 0) {
                    table.setRowSelectionInterval(lead, lead);
                }
            }
            if (lead >= 0) {
                table.scrollRectToVisible(table.getCellRect(lead, 0, true));
                if (lead == 1) {
                    table.scrollRectToVisible(table.getCellRect(0, 0, true));
                }
            }
        } finally {
            filling = false;
        }
        table.getTableHeader().repaint();
        picked.accept(current());
        changed.run();
    }

    boolean empty() {
        return rows.isEmpty();
    }

    boolean searching() {
        return search.length > 0;
    }

    private Host host(int row) {
        return row >= 0 && row < rows.size() && rows.get(row) instanceof Host h ? h : null;
    }

    private CompareLine line(int row) {
        return row >= 0 && row < rows.size() && rows.get(row) instanceof CompareLine l ? l : null;
    }

    private int next(int row, int step) {
        for (int r = row; r >= 0 && r < rows.size(); r += step) {
            if (rows.get(r) instanceof CompareLine) {
                return r;
            }
        }
        return -1;
    }

    /** The API the pane on the right is about. */
    Entry current() {
        int lead = table.getSelectionModel().getLeadSelectionIndex();
        CompareLine l = lead >= 0 && table.isRowSelected(lead) ? line(lead) : null;
        for (int r : l != null ? new int[0] : table.getSelectedRows()) {
            l = l == null ? line(r) : l;
        }
        return l == null ? null : l.api();
    }

    /** The rows a right click is about. */
    List<Entry> highlighted() {
        return picked();
    }

    private List<Entry> picked() {
        List<Entry> out = new ArrayList<>();
        for (int r : table.getSelectedRows()) {
            if (line(r) != null) {
                out.add(line(r).api());
            }
        }
        return out;
    }

    /** Picks this API; false = it is not shown. */
    boolean pick(String key) {
        for (int r = 0; r < rows.size(); r++) {
            if (line(r) != null && line(r).api().key().equals(key)) {
                table.setRowSelectionInterval(r, r);
                table.scrollRectToVisible(table.getCellRect(Math.max(0, r - 1), 0, true));
                table.scrollRectToVisible(table.getCellRect(r, 0, true));
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ ticks
    /** Matches and questions are looked at one by one. */
    boolean ticks() {
        return group != Group.UNSURE && group != Group.SAME;
    }

    void lock(boolean on) {
        locked = on;
        table.repaint();
        table.getTableHeader().repaint();
    }

    /** The ticked APIs that are shown: one the search hides is never worked on. */
    List<Entry> ticked() {
        return rows.stream().filter(r -> r instanceof CompareLine l && ticked.contains(l.api().key())).map(r -> ((CompareLine) r).api()).toList();
    }

    void untick() {
        ticked.clear();
        told();
    }

    void click(int row) {
        Host h = host(row);
        if (h != null) {
            flip(h.of.stream().map(l -> l.api().key()).toList());
        } else if (line(row) != null) {
            flip(List.of(line(row).api().key()));
        }
    }

    void tickAll() {
        flip(shown());
    }

    List<String> shown() {
        return rows.stream().filter(CompareLine.class::isInstance).map(r -> ((CompareLine) r).api().key()).toList();
    }

    void space() {
        flip(picked().stream().map(Entry::key).toList());
    }

    /** All of them, or, when all of them are ticked, none. */
    private void flip(Collection<String> keys) {
        if (!ticks() || locked || keys.isEmpty()) {
            return;
        }
        if (ticked.containsAll(keys)) {
            ticked.removeAll(new LinkedHashSet<>(keys));
        } else {
            ticked.addAll(keys);
        }
        told();
    }

    private void told() {
        table.repaint();
        table.getTableHeader().repaint();
        changed.run();
    }

    /** 0 = none, 1 = all, 2 = some. */
    private int state(Collection<String> keys) {
        long n = keys.stream().filter(ticked::contains).count();
        return n == 0 ? 0 : n == keys.size() ? 1 : 2;
    }

    // ------------------------------------------------------------------ looks
    private String tip(int r, int c) {
        CompareLine l = line(r);
        if (l == null) {
            return c == TICK && host(r) != null && ticks() ? "Chọn hoặc bỏ chọn mọi API của " + host(r).name : null;
        }
        if (c == PATH) {
            String notes = String.join(". ", l.notes());
            return l.path() + (notes.isEmpty() ? "" : "  (" + notes + ")");
        }
        if (c < FIRST) {
            return null;
        }
        String name = CompareLine.columns(group)[c - FIRST], v = l.cells()[c - FIRST];
        if (name.equals("Đưa vào nhánh") && !v.equals(CompareLine.NO_BRANCH)) {
            return l.api().branch() + (l.api().like().isEmpty() ? "" : ". " + l.api().like());
        }
        return name.equals("Nhánh") && l.api().line() != null ? l.api().line().branch() : v.isEmpty() ? null : v;
    }

    final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return rows == null ? 0 : rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLS.length;
        }

        @Override
        public String getColumnName(int c) {
            return COLS[c];
        }

        /** What a screen reader says and a test reads. */
        @Override
        public Object getValueAt(int r, int c) {
            if (rows.get(r) instanceof Host h) {
                return c == TICK ? (Object) (state(h.of.stream().map(l -> l.api().key()).toList()) == 1) : c == METHOD ? h.name : c == PATH ? h.of.size() + " API" : "";
            }
            CompareLine l = (CompareLine) rows.get(r);
            return switch (c) {
                case TICK -> ticked.contains(l.api().key());
                case METHOD -> l.method();
                case PATH -> l.path();
                default -> l.cells()[c - FIRST];
            };
        }
    }

    static void quality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /** A box: 0 empty, 1 ticked, 2 some. */
    static void box(Graphics2D g, Theme t, int x, int y, int size, int state, boolean off) {
        if (state == 0) {
            g.setColor(off ? t.border : t.muted);
            g.drawRoundRect(x, y, size - 1, size - 1, 4, 4);
            return;
        }
        g.setColor(off ? t.off : t.accent.solidFill());
        g.fillRoundRect(x, y, size, size, 4, 4);
        g.setColor(off ? t.surface : t.accent.onSolid());
        java.awt.Stroke was = g.getStroke();
        g.setStroke(new BasicStroke(Math.max(1.6f, size / 8f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (state == 2) {
            g.drawLine(x + size / 4, y + size / 2, x + size - 1 - size / 4, y + size / 2);
        } else {
            g.drawPolyline(new int[] {x + size * 24 / 100, x + size * 42 / 100, x + size * 76 / 100}, new int[] {y + size * 52 / 100, y + size * 70 / 100, y + size * 32 / 100}, 3);
        }
        g.setStroke(was);
    }

    /** A small label with an edge; returns where the next thing starts. */
    static int chip(Graphics2D g, Theme.Token k, Font f, String s, int x, int h, int room) {
        FontMetrics fm = g.getFontMetrics(f);
        String say = BarButton.clip(s, fm, room - 12);
        int w = fm.stringWidth(say) + 12, ch = fm.getHeight() + 2, y = (h - ch) / 2;
        g.setColor(k.fill());
        g.fillRoundRect(x, y, w, ch, Theme.ROUND_CHIP * 2, Theme.ROUND_CHIP * 2);
        g.setColor(k.border());
        g.drawRoundRect(x, y, w - 1, ch - 1, Theme.ROUND_CHIP * 2, Theme.ROUND_CHIP * 2);
        g.setFont(f);
        g.setColor(k.text());
        g.drawString(say, x + 6, y + 1 + fm.getAscent());
        return x + w + 6;
    }

    private static int boxSize(Theme t) {
        return t.scaled(15);
    }

    private final class Cell extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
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
            on = sel && host(r) == null;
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
                quality(g);
                Theme t = Theme.of(of.getBackground(), of.getForeground());
                Host h = host(row);
                g.setColor(h != null ? t.surfaceAlt : on ? t.rowPick : AuditRenderer.isHovered(of, row) ? t.hover : t.surface);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (h != null) {
                    paintHost(g, t, h);
                    return;
                }
                CompareLine l = line(row);
                if (l == null) {
                    return;
                }
                switch (column) {
                    case TICK -> {
                        if (ticks()) {
                            box(g, t, (getWidth() - boxSize(t)) / 2, (getHeight() - boxSize(t)) / 2, boxSize(t), ticked.contains(l.api().key()) ? 1 : 0, locked);
                        }
                    }
                    case METHOD -> chip(g, l.api().method().isEmpty() ? t.neutral : t.method(l.api().method()), t.smallBoldFont, l.method(), 4, getHeight(), getWidth() - 4);
                    case PATH -> path(g, t, l);
                    default -> {
                        var tone = l.tones().get(column - FIRST);
                        text(g, tone == null ? t.fg : tone.apply(t).text(), t.baseFont, l.cells()[column - FIRST], 6, getWidth() - 12);
                    }
                }
                if (on) {
                    g.setColor(t.rowPickEdge);
                    g.drawLine(0, 0, getWidth(), 0);
                    g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                    if (column == TICK) {
                        g.fillRect(0, 0, 3, getHeight());
                    }
                }
            } finally {
                g.dispose();
            }
        }

        private int text(Graphics2D g, Color c, Font f, String s, int x, int room) {
            FontMetrics fm = g.getFontMetrics(f);
            g.setFont(f);
            g.setColor(c);
            String say = BarButton.clip(s, fm, room);
            g.drawString(say, x, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            return x + fm.stringWidth(say);
        }

        /** Its name goes on over all columns. */
        private void paintHost(Graphics2D g, Theme t, Host h) {
            if (column == TICK) {
                if (ticks()) {
                    box(g, t, (getWidth() - boxSize(t)) / 2, (getHeight() - boxSize(t)) / 2, boxSize(t), state(h.of.stream().map(l -> l.api().key()).toList()), locked);
                }
                return;
            }
            Rectangle me = of.getCellRect(row, column, true), first = of.getCellRect(row, METHOD, true);
            int x = text(g, t.fg, t.boldFont, h.name, 4 + first.x - me.x, Integer.MAX_VALUE);
            text(g, t.muted, t.baseFont, h.of.size() + " API", x + 10, Integer.MAX_VALUE);
        }

        /** The path with its variables in violet, then the first note. */
        private void path(Graphics2D g, Theme t, CompareLine l) {
            Font small = t.smallFont;
            String note = l.notes().isEmpty() ? null : l.notes().get(0) + (l.notes().size() > 1 ? " +" + (l.notes().size() - 1) : "");
            int need = note == null ? 0 : Math.min(g.getFontMetrics(small).stringWidth(note) + 20, getWidth() / 2);
            FontMetrics fm = g.getFontMetrics(t.monoFont);
            String s = clipLeft(l.path(), fm, getWidth() - 12 - need);
            int x = 6, y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g.setFont(t.monoFont);
            for (int i = 0; i < s.length();) {
                boolean var = s.charAt(i) == '{';
                int z = var ? s.indexOf('}', i) + 1 : s.indexOf('{', i);
                z = z <= i ? s.length() : z;
                String part = s.substring(i, z);
                int w = fm.stringWidth(part);
                if (var) {
                    g.setColor(t.dup.fill());
                    g.fillRoundRect(x - 1, y - fm.getAscent() + 1, w + 2, fm.getHeight() - 2, 4, 4);
                }
                g.setColor(var ? t.dup.text() : t.fg);
                g.drawString(part, x, y);
                x += w;
                i = z;
            }
            if (note != null) {
                chip(g, l.api().group() == Group.IGNORED ? t.neutral : t.warning, small, note, x + 10, getHeight(), getWidth() - x - 14);
            }
        }
    }

    /** The end of a path tells more than its start: "...orders/{id}/invoice". */
    static String clipLeft(String s, FontMetrics fm, int room) {
        if (fm.stringWidth(s) <= room) {
            return s;
        }
        int dots = fm.stringWidth("..."), from = 0;
        while (from < s.length() && dots + fm.stringWidth(s.substring(from)) > room) {
            from++;
        }
        return "..." + s.substring(from);
    }

    private final class Head extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private final AuditRenderer.HeaderRenderer words = new AuditRenderer.HeaderRenderer();
        private transient JTable of;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            if (c != TICK) {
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
            quality(g);
            Theme t = Theme.of(of.getBackground(), of.getForeground());
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(t.border);
            g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
            if (ticks() && !empty()) {
                box(g, t, (getWidth() - boxSize(t)) / 2, (getHeight() - boxSize(t)) / 2, boxSize(t), state(shown()), locked);
            }
            g.dispose();
        }
    }
}
