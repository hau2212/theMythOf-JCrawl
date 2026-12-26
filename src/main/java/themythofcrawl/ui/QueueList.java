package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.List;

import javax.accessibility.AccessibleRole;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22: the requests that wait, two lines each. A row that is chosen has a tick: what the buttons do, they do to these. A click on a row chooses
 * just that one, a click on its box puts it to the others; a click on one of several that are chosen only shows it. EDT.
 */
final class QueueList extends JList<QueueList.Row> {
    private static final long serialVersionUID = 1L;
    /** Room for the box at the left. */
    private static final int BOX = 34;

    /** @param where the branch, and the host when they are of several; @param known "" = an API that is not on the tree yet */
    record Row(PendingRequest pr, String where, String known) {
        @Override
        public String toString() {                                  // read out by a screen reader
            return pr.method() + " " + pr.path() + ", " + where + (known.isEmpty() ? "" : ", " + known) + ", " + left(pr, System.currentTimeMillis());
        }
    }

    final DefaultListModel<Row> model = new DefaultListModel<>();
    private final transient java.util.function.Function<String, Theme.Token> lane;
    private final transient Runnable picked;
    private Row looked;

    /** @param lane the colour of a branch, null = none; @param picked another choice, or another one to show */
    QueueList(java.util.function.Function<String, Theme.Token> lane, Runnable picked) {
        this.lane = lane;
        this.picked = picked;
        setModel(model);
        setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        setCellRenderer(new Line());
        getAccessibleContext().setAccessibleName("Request đang chờ");
        addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling) {
                int i = getLeadSelectionIndex();
                looked = i >= 0 && i < model.size() && isSelectedIndex(i) ? model.get(i) : getSelectedValue();
                Ui.runSafe(null, picked);
            }
        });
        Ui.key(this, "SPACE", () -> flip(getLeadSelectionIndex()));
        looks();
    }

    private boolean filling;

    private void looks() {
        Theme t = Theme.current();
        setBackground(t.surface);
        setFixedCellHeight(t.scaled(50));
    }

    @Override
    public void updateUI() {
        super.updateUI();
        looks();
    }

    /** The same ones stay chosen. When none of them is left, it is the one that now stands where the one that was shown stood; none stays none. */
    void put(List<Row> rows) {
        List<Row> was = java.util.Collections.list(model.elements());
        if (was.equals(rows)) {
            return;
        }
        java.util.Set<Long> on = new java.util.HashSet<>();
        getSelectedValuesList().forEach(r -> on.add(r.pr().id()));
        long seen = looked == null ? -1 : looked.pr().id();
        int stood = 0;
        for (int i = 0; i < was.size() && was.get(i).pr().id() != seen; i++) {
            long id = was.get(i).pr().id();
            if (rows.stream().anyMatch(r -> r.pr().id() == id)) {
                stood++;
            }
        }
        filling = true;
        try {
            model.clear();
            model.addAll(rows);
            looked = null;
            for (int i = 0; i < rows.size(); i++) {
                if (on.contains(rows.get(i).pr().id())) {
                    addSelectionInterval(i, i);
                }
            }
            for (Row r : rows) {
                if (r.pr().id() == seen && getSelectedValuesList().contains(r)) {
                    looked = r;
                }
            }
            if (looked == null) {
                looked = getSelectedValue();
            }
            if (looked == null && !rows.isEmpty() && (seen >= 0 || was.isEmpty())) {
                int at = Math.min(stood, rows.size() - 1);
                looked = rows.get(at);
                setSelectedIndex(at);
            }
        } finally {
            filling = false;
        }
        picked.run();
    }

    /** The one whose request is shown at the right: always one of the chosen, null = none is chosen. */
    Row looked() {
        return looked;
    }

    void look(Row r) {
        looked = r;
        repaint();
        picked.run();
    }

    void flip(int i) {
        if (i < 0 || i >= model.size()) {
            return;
        }
        if (isSelectedIndex(i)) {
            removeSelectionInterval(i, i);
        } else {
            addSelectionInterval(i, i);
        }
    }

    void all(boolean on) {
        if (on && !model.isEmpty()) {
            Row r = looked;
            filling = true;
            setSelectionInterval(0, model.size() - 1);
            filling = false;
            look(r == null ? model.get(0) : r);
        } else {
            clearSelection();
        }
    }

    @Override
    protected void processMouseEvent(MouseEvent e) {
        if (SwingUtilities.isLeftMouseButton(e) && isEnabled() && (e.getID() == MouseEvent.MOUSE_PRESSED || e.getID() == MouseEvent.MOUSE_RELEASED)
                && !e.isShiftDown() && !e.isControlDown()) {
            int i = locationToIndex(e.getPoint());
            boolean in = i >= 0 && getCellBounds(i, i).contains(e.getPoint());
            boolean box = in && e.getX() < Theme.current().scaled(BOX + 4), one = in && isSelectedIndex(i) && getSelectedIndices().length > 1;
            if (box || one) {
                if (e.getID() == MouseEvent.MOUSE_PRESSED) {
                    requestFocusInWindow();
                    if (box) {
                        flip(i);
                    } else {
                        look(model.get(i));
                    }
                }
                e.consume();
                return;
            }
        }
        super.processMouseEvent(e);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = locationToIndex(e.getPoint());
        if (i < 0 || !getCellBounds(i, i).contains(e.getPoint())) {
            return null;
        }
        PendingRequest p = model.get(i).pr();
        return p.method() + " " + p.url() + "\nNhánh: " + p.branchName() + "\nĐến lúc " + p.timeHms() + ". " + p.reason();
    }

    // ------------------------------------------------------------------ the time that is left
    /** "còn 8:12". */
    static String left(PendingRequest p, long now) {
        if (p.timedOut()) {
            return "hết giờ chờ";
        }
        long ms = p.leftMs(now);
        if (ms < 0) {
            return "đang chờ";
        }
        long s = (ms + 999) / 1000;
        return s >= 3600 ? "còn " + s / 3600 + ":" + two(s / 60 % 60) + ":" + two(s % 60) : "còn " + s / 60 + ":" + two(s % 60);
    }

    private static String two(long n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    // ------------------------------------------------------------------ one row
    private final class Line extends Drawn implements ListCellRenderer<Row> {
        private static final long serialVersionUID = 1L;
        private transient Row row;
        private boolean on, focus;

        Line() {
            super(AccessibleRole.LABEL);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Row> l, Row r, int i, boolean sel, boolean cellFocus) {
            row = r;
            on = sel;
            focus = cellFocus;
            getAccessibleContext().setAccessibleName(r.toString() + (sel ? ", đã chọn" : ""));
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, QueueList.this.getFixedCellHeight());
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme t = Theme.current();
            Graphics2D g = (Graphics2D) g0.create();
            try {
                FontManager.applyTextHints(g);
                int w = getWidth(), h = getHeight(), edge = t.scaled(4), pad = t.scaled(Theme.SPACE_3);
                PendingRequest p = row.pr();
                g.setColor(on ? t.rowPick : t.surface);
                g.fillRect(0, 0, w, h);
                Theme.Token k = lane.apply(p.branchName());
                g.setColor(k == null ? t.neutral.base() : k.base());
                g.fillRect(0, 0, edge, h);
                g.setColor(t.border);
                g.fillRect(edge, h - 1, w - edge, 1);
                if (row.equals(looked) && getSelectedIndices().length > 1) {     // several are chosen: this one is shown at the right
                    g.setColor(t.rowPickEdge);
                    g.fillRect(w - t.scaled(3), 0, t.scaled(3), h);
                }
                int first = t.scaled(16), second = h - t.scaled(14);
                Icon box = Icons.tick(on ? t.accent.text() : t.muted, 16, on, true);
                box.paintIcon(this, g, edge + t.scaled(9), first - box.getIconHeight() / 2 + 1);

                long now = System.currentTimeMillis(), rest = p.leftMs(now);
                String time = left(p, now);
                boolean late = p.timedOut() || rest >= 0 && rest < 60_000;
                g.setFont(late ? t.smallBoldFont : t.smallFont);
                FontMetrics fm = g.getFontMetrics();
                int right = w - pad - fm.stringWidth(time);
                g.setColor(late ? t.danger.text() : t.muted);
                g.drawString(time, right, first - fm.getHeight() / 2 + fm.getAscent());

                int x = t.scaled(BOX + 4);
                x = chip(g, t, t.method(p.method()), p.method(), x, first) + t.scaled(Theme.SPACE_2);
                line(g, t.monoFont, t.fg, p.path(), x, first, right - t.scaled(Theme.SPACE_2) - x);
                line(g, t.smallFont, t.muted, row.where() + (row.known().isEmpty() ? "" : ", " + row.known()), t.scaled(BOX + 4), second, w - pad - t.scaled(BOX + 4));
                if (focus && isFocusOwner()) {
                    g.setColor(t.accent.base());
                    g.drawRect(edge, 0, w - edge - 1, h - 2);
                }
            } finally {
                g.dispose();
            }
        }

        private int chip(Graphics2D g, Theme t, Theme.Token k, String s, int x, int middle) {
            g.setFont(t.smallBoldFont);
            FontMetrics fm = g.getFontMetrics();
            int w = fm.stringWidth(s) + 2 * t.scaled(6), h = t.scaled(18);
            g.setColor(k.fill());
            g.fillRoundRect(x, middle - h / 2, w, h, 6, 6);
            g.setColor(k.border());
            g.drawRoundRect(x, middle - h / 2, w - 1, h - 1, 6, 6);
            g.setColor(k.text());
            g.drawString(s, x + t.scaled(6), middle - fm.getHeight() / 2 + fm.getAscent());
            return x + w;
        }

        private void line(Graphics2D g, java.awt.Font f, Color c, String s, int x, int middle, int room) {
            g.setFont(f);
            g.setColor(c);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(BarButton.clip(s, fm, Math.max(1, room)), x, middle - fm.getHeight() / 2 + fm.getAscent());
        }
    }

    /** The rows whose time runs. */
    void tick() {
        Rectangle r = getVisibleRect();
        repaint(r);
    }
}
