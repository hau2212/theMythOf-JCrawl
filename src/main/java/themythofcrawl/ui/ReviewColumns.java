package themythofcrawl.ui;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportSpec.Stand;
import themythofcrawl.project.Columns;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.18: which columns of a sheet may be seen in the file: those that are in it, those that came with a newer version and wait for a word, those
 * that stay out, and those the client has no business with. A click puts one in or takes it out; those in the file can be dragged. EDT.
 */
final class ReviewColumns {
    interface Does {
        void columnMenu(String col, Component on, Point at);

        void rename(String col);

        /** A column that is only for the team goes into a file for the client: the user has to say so. */
        boolean sure(String name);
    }

    record Line(String col, Stand stand, String name, String hint) {
    }

    record Group(String name, String note) {
    }

    /** What the client fills in. */
    private static final Set<String> FILLED = Set.of(Columns.Q_ANSWER, Columns.Q_STATE, Columns.Q_ANSWERED_BY, Columns.Q_ANSWERED_AT);

    final DefaultListModel<Object> model = new DefaultListModel<>();
    final ThemedList<Object> list = new ThemedList<>(model) {
        private static final long serialVersionUID = 1L;

        @Override
        public String getToolTipText(MouseEvent e) {
            Line l = at(e.getPoint());
            String s = l == null ? "" : Columns.explain(l.col());
            return s.isEmpty() ? null : s;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (dropAt >= 0) {
                Rectangle r = getCellBounds(dropAt, dropAt);
                g.setColor(Theme.current().accent.base());
                g.fillRect(0, (dropBelow ? r.y + r.height : r.y) - 1, getWidth(), 3);
            }
        }
    };
    final JScrollPane pane = MainPanel.scroll(list);
    private final ExportDesk desk;
    private final Does does;
    private int dropAt = -1;
    private boolean dropBelow;
    private Object shown;

    ReviewColumns(ExportDesk desk, Does does) {
        this.desk = desk;
        this.does = does;
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Paint());
        list.getAccessibleContext().setAccessibleName("Cột của file");
        list.setToolTipText("");
        pane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(BorderFactory.createEmptyBorder());
        Ui.key(list, "SPACE", this::flip);
        Ui.key(list, "ENTER", this::flip);
        Ui.key(list, "F2", () -> {
            if (picked() != null) {
                does.rename(picked().col());
            }
        });
        Ui.key(list, "alt UP", () -> move(-1));
        Ui.key(list, "alt DOWN", () -> move(1));
        Ui.key(list, "CONTEXT_MENU", this::menu);
        Ui.key(list, "shift F10", this::menu);
        MouseAdapter m = new MouseAdapter() {
            private Line from;

            @Override
            public void mousePressed(MouseEvent e) {
                from = SwingUtilities.isLeftMouseButton(e) ? at(e.getPoint()) : null;
                popup(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (from == null || from.stand() != Stand.IN) {
                    return;
                }
                int i = list.locationToIndex(e.getPoint());
                Rectangle r = i < 0 ? null : list.getCellBounds(i, i);
                boolean over = r != null && model.get(i) instanceof Line l && l.stand() == Stand.IN && !(l == from && dropAt < 0);
                dropAt = over ? i : -1;
                dropBelow = over && e.getY() > r.y + r.height / 2;
                list.scrollRectToVisible(new Rectangle(0, e.getY() - 12, 1, 24));
                list.repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int to = dropAt;
                boolean below = dropBelow;
                Line was = from;
                dropAt = -1;
                from = null;
                if (to >= 0) {
                    list.repaint();
                    Ui.runSafe(list, () -> drop(was, to + (below ? 1 : 0)));
                } else if (was != null && at(e.getPoint()) == was && list.contains(e.getPoint())) {
                    Ui.runSafe(list, () -> flip(was));
                } else {
                    popup(e);
                }
            }

            private void popup(MouseEvent e) {
                Line l = at(e.getPoint());
                if (e.isPopupTrigger() && l != null) {
                    list.setSelectedValue(l, false);
                    Ui.runSafe(list, () -> does.columnMenu(l.col(), list, e.getPoint()));
                }
            }
        };
        list.addMouseListener(m);
        list.addMouseMotionListener(m);
    }

    private Line at(Point p) {
        int i = list.locationToIndex(p);
        return i >= 0 && list.getCellBounds(i, i).contains(p) && model.get(i) instanceof Line l ? l : null;
    }

    Line picked() {
        return list.getSelectedValue() instanceof Line l ? l : null;
    }

    private ExportSpec.Sheet sheet() {
        return desk.tab() == null ? null : desk.spec().sheet(desk.tab().sheet());
    }

    private void menu() {
        Line l = picked();
        if (l != null) {
            Rectangle r = list.getCellBounds(list.getSelectedIndex(), list.getSelectedIndex());
            does.columnMenu(l.col(), list, new Point(24, r.y + r.height));
        }
    }

    // ------------------------------------------------------------------ what there is
    void show() {
        ExportSpec sp = desk.spec();
        ExportSpec.Sheet s = sheet();
        Object now = s == null ? "" : List.of(s, sp.lang(), sp.reader());
        if (now.equals(shown)) {
            return;
        }
        shown = now;
        String was = picked() == null ? null : picked().col();
        Point top = pane.getViewport().getViewPosition();
        List<Object> l = lines(sp, s);
        model.clear();
        model.addAll(l);
        for (int i = 0; i < l.size() && was != null; i++) {
            if (l.get(i) instanceof Line k && k.col().equals(was)) {
                list.setSelectedIndex(i);
            }
        }
        SwingUtilities.invokeLater(() -> pane.getViewport().setViewPosition(new Point(0, Math.min(top.y, Math.max(0, list.getHeight() - pane.getViewport().getHeight())))));
    }

    /** A {@link Group} and its {@link Line}s, one after another; {@code s} null = nothing. */
    static List<Object> lines(ExportSpec sp, ExportSpec.Sheet s) {
        List<Object> l = new ArrayList<>();
        if (s != null) {
            for (Stand k : new Stand[] {Stand.IN, Stand.NEW, Stand.OUT, Stand.INTERNAL}) {
                List<Line> of = new ArrayList<>();
                for (String id : sp.all(s)) {
                    if (sp.stand(s, id) == k) {
                        ExportSpec.Col c = s.col(id) == null ? ExportSpec.Col.of(id, false) : s.col(id);
                        of.add(new Line(id, k, c.called(sp.labels()).isEmpty() ? "Cột chưa có tên" : c.called(sp.labels()), hint(sp, c, k)));
                    }
                }
                if (!of.isEmpty() || k == Stand.IN) {
                    l.add(switch (k) {
                        case IN -> new Group("Được xuất hiện", of.size() + " cột");
                        case NEW -> new Group("Chờ bạn duyệt", of.size() + " cột mới");
                        case OUT -> new Group("Không xuất", of.size() + " cột");
                        case INTERNAL -> new Group("Chỉ nội bộ", "không vào file khách");
                    });
                    l.addAll(of);
                }
            }
        }
        return l;
    }

    private static String hint(ExportSpec sp, ExportSpec.Col c, Stand k) {
        if (k == Stand.NEW) {
            return "mới có";
        }
        boolean own = sp.client() && Columns.internal(c.id());
        return own && k == Stand.IN ? "nội bộ" : sp.client() && (c.added() ? c.open() : FILLED.contains(c.id())) ? "khách ghi" : c.added() ? "cột của bạn" : "";
    }

    // ------------------------------------------------------------------ changing
    private void flip() {
        if (picked() != null) {
            flip(picked());
        }
    }

    void flip(Line l) {
        set(l.col(), l.stand() != Stand.IN);
    }

    void set(String col, boolean in) {
        ExportSpec.Sheet s = sheet();
        if (s == null) {
            return;
        }
        ExportSpec.Col c = s.col(col) == null ? ExportSpec.Col.of(col, false) : s.col(col);
        boolean own = desk.spec().client() && Columns.internal(col);
        if (in && own && !does.sure(c.called(desk.spec().labels()))) {
            return;
        }
        desk.draft.look(sp -> sp.sheet(s.id(), x -> x.col(c.on(in).sure(in && own))));
    }

    private List<String> in() {
        ExportSpec.Sheet s = sheet();
        return s == null ? List.of() : desk.spec().shown(s).stream().map(ExportSpec.Col::id).toList();
    }

    private void move(int by) {
        if (picked() != null) {
            move(picked().col(), by);
        }
    }

    /** @param by -1 = one place to the front */
    void move(String col, int by) {
        List<String> l = in();
        int i = l.indexOf(col), to = i + by;
        if (i >= 0 && to >= 0 && to < l.size()) {
            before(col, by < 0 ? l.get(to) : to + 1 < l.size() ? l.get(to + 1) : null);
        }
    }

    boolean canMove(String col, int by) {
        List<String> l = in();
        int i = l.indexOf(col);
        return i >= 0 && i + by >= 0 && i + by < l.size();
    }

    private void drop(Line what, int index) {
        String before = null;
        for (int i = index; i < model.size() && before == null; i++) {
            before = model.get(i) instanceof Line l && l.stand() == Stand.IN && !l.col().equals(what.col()) ? l.col() : null;
        }
        before(what.col(), before);
    }

    private void before(String col, String before) {
        desk.draft.look(sp -> sp.move(desk.tab().sheet(), col, before));
    }

    // ------------------------------------------------------------------ painting
    static Function<Theme, Theme.Token> tone(Stand k) {
        return switch (k) {
            case IN -> t -> t.success;
            case NEW -> t -> t.orange;
            case OUT -> t -> t.neutral;
            case INTERNAL -> t -> t.slate;
        };
    }

    private static final class Paint extends Drawn implements ListCellRenderer<Object> {
        private static final long serialVersionUID = 1L;
        private transient Object v;
        private boolean on, first;

        Paint() {
            super(AccessibleRole.CHECK_BOX);
        }

        @Override
        public Component getListCellRendererComponent(JList<?> l, Object value, int i, boolean sel, boolean focus) {
            v = value;
            on = sel;
            first = i == 0;
            getAccessibleContext().setAccessibleName(value instanceof Line k ? k.name() + (k.stand() == Stand.IN ? ", được xuất hiện" : ", không xuất") : value instanceof Group g ? g.name() + ", " + g.note() : "");
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(100, Theme.current().scaled(v instanceof Group ? first ? 32 : 38 : 30));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.current();
            int w = getWidth(), h = getHeight(), pad = t.scaled(14), end = w - t.scaled(12);
            boolean head = v instanceof Group;
            g.setColor(on && !head ? t.rowPick : t.surface);
            g.fillRect(0, 0, w, h);
            String name = v instanceof Group k ? k.name() : v instanceof Line l ? l.name() : "", note = v instanceof Group k ? k.note() : v instanceof Line l ? l.hint() : "";
            Font f = head ? t.boldFont : t.baseFont;
            FontMetrics fm = g.getFontMetrics(f), sm = g.getFontMetrics(t.smallFont);
            int y = (head ? h - t.scaled(28) + (t.scaled(28) - fm.getHeight()) / 2 : (h - fm.getHeight()) / 2) + fm.getAscent();
            int nw = note.isEmpty() ? 0 : sm.stringWidth(note), x = pad;
            if (v instanceof Line l) {
                g.setColor(tone(l.stand()).apply(t).base());
                g.fillRect(0, 0, t.scaled(4), h);
                int s = t.scaled(15);
                CompareTable.box(g, t, x, (h - s) / 2, s, l.stand() == Stand.IN ? 1 : 0, false);
                x += s + t.scaled(9);
                g.setColor(t.grid);
                g.drawLine(t.scaled(4), h - 1, w, h - 1);
            } else if (!first) {
                g.setColor(t.border);
                g.drawLine(0, t.scaled(4), w, t.scaled(4));
            }
            g.setFont(t.smallFont);
            g.setColor(v instanceof Line l && l.stand() == Stand.NEW ? t.orange.text() : t.muted);
            if (nw > 0) {
                g.drawString(note, end - nw, y);
            }
            g.setFont(f);
            g.setColor(v instanceof Line l && l.stand() != Stand.IN ? t.muted : t.fg);
            g.drawString(BarButton.clip(name, fm, end - x - (nw > 0 ? nw + 8 : 0)), x, y);
            g.dispose();
        }
    }
}
