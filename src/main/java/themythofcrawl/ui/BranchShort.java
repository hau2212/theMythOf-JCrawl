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
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import javax.swing.DefaultListModel;
import javax.swing.DropMode;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.TransferHandler;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.24: branches at hand, beside the list of all of them: the pinned ones above it ("Đã ghim"), and the narrow strip that takes its place
 * and shows nothing but pictures. A row is only another way to a branch: a click looks at it, a right click has the same menu, APIs are
 * dropped on it like on the branch itself, and what stands at its right end is the same as in the list. Pins are put in order by dragging
 * them, or with Alt and the arrow keys. EDT.
 */
final class BranchShort extends ThemedList<BranchShort.Row> {
    private static final long serialVersionUID = 1L;
    /** How wide the strip is, and one of its pictures. */
    static final int STRIP = 48, TILE = 36;

    enum Kind {
        /** "Tất cả nhánh". */
        ALL,
        /** Only a line between two kinds of rows. */
        LINE,
        BRANCH
    }

    record Row(Kind kind, String path) {
        static final Row ALL = new Row(Kind.ALL, ""), LINE = new Row(Kind.LINE, "");

        static Row of(String path) {
            return new Row(Kind.BRANCH, path);
        }
    }

    private final transient MainPanel main;
    private final transient BranchTree tree;
    private final boolean narrow;
    private final DefaultListModel<Row> rows;
    private transient Consumer<String> go = b -> { };
    /** The branches the page shows; none = all of them. */
    private transient List<String> chosen = List.of();
    private transient boolean arranging, dragging;
    private transient Point pressed;
    private int hovered = -1;
    /** Left free at the right, so that the numbers stand below each other with those of the list that has a scroll bar there. */
    private int edge;
    /** The row APIs would fall on, or the place a pin would go to: before this row, or behind the last one. */
    private int over = -1, between = -1;

    BranchShort(MainPanel ui, BranchTree tree, boolean narrow) {
        this(ui, tree, narrow, new DefaultListModel<>());
    }

    private BranchShort(MainPanel ui, BranchTree tree, boolean narrow, DefaultListModel<Row> rows) {
        super(rows);
        this.main = ui;
        this.tree = tree;
        this.narrow = narrow;
        this.rows = rows;
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setCellRenderer(new Cell());
        setLayoutOrientation(VERTICAL);
        setOpaque(true);
        getAccessibleContext().setAccessibleName(narrow ? "Các nhánh, dải hẹp" : "Nhánh đã ghim");
        addListSelectionListener(e -> {
            if (!arranging && !getValueIsAdjusting()) {
                pick(getSelectedValue());
            }
        });
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    menu(e.getX(), e.getY());
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                hover(rowAt(e.getPoint()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover(-1);
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        setDropMode(DropMode.ON_OR_INSERT);
        setTransferHandler(new Drops());
        addPropertyChangeListener("dropLocation", e -> {
            if (e.getNewValue() == null) {
                drop(-1, -1);
            }
        });
        Ui.key(this, "ESCAPE", () -> go.accept(null));
        Ui.key(this, "ENTER", () -> pick(getSelectedValue()));
        Ui.key(this, "shift F10", this::menuOfPicked);
        Ui.key(this, "CONTEXT_MENU", this::menuOfPicked);
        if (!narrow) {
            Ui.key(this, "alt UP", () -> shift(picked(), -1));
            Ui.key(this, "alt DOWN", () -> shift(picked(), 1));
        }
        ToolTipManager.sharedInstance().registerComponent(this);
        RowSize.follow(this, this::remeasure);
    }

    /** What a click means; null = every branch. */
    BranchShort onPick(Consumer<String> r) {
        go = r;
        return this;
    }

    // ------------------------------------------------------------------ what it shows
    void show(List<Row> now) {
        List<Row> had = java.util.Collections.list(rows.elements());
        if (!had.equals(now)) {
            arranging = true;
            try {
                rows.clear();
                rows.addAll(now);
            } finally {
                arranging = false;
            }
            mark();
        }
        repaint();
    }

    void edge(int free) {
        if (free != edge) {
            edge = free;
            repaint();
        }
    }

    List<String> paths() {
        return java.util.Collections.list(rows.elements()).stream().filter(r -> r.kind == Kind.BRANCH).map(Row::path).toList();
    }

    void chosen(List<String> branches) {
        chosen = branches;
        mark();
        repaint();
    }

    private void mark() {
        int at = -1;
        for (int i = 0; i < rows.size() && at < 0; i++) {
            at = is(rows.get(i)) ? i : -1;
        }
        arranging = true;
        try {
            if (at < 0) {
                clearSelection();
            } else if (at != getSelectedIndex()) {
                setSelectedIndex(at);
                ensureIndexIsVisible(at);
            }
        } finally {
            arranging = false;
        }
    }

    /** The page shows this row now. */
    private boolean is(Row r) {
        return r.kind == Kind.ALL ? chosen.isEmpty() : r.kind == Kind.BRANCH && chosen.stream().anyMatch(b -> Hierarchy.same(b, r.path));
    }

    private void pick(Row r) {
        if (r == null || r.kind == Kind.LINE) {
            mark();                                   // a line is nothing to look at: back to where it was
        } else {
            go.accept(r.kind == Kind.ALL ? null : r.path);
        }
    }

    private String picked() {
        Row r = getSelectedValue();
        return r == null || r.kind != Kind.BRANCH ? null : r.path;
    }

    private int rowAt(Point p) {
        int i = locationToIndex(p);
        Rectangle b = i < 0 ? null : getCellBounds(i, i);
        return b != null && b.contains(p) && rows.get(i).kind != Kind.LINE ? i : -1;
    }

    private void hover(int row) {
        if (row != hovered) {
            hovered = row;
            repaint();
        }
    }

    // ------------------------------------------------------------------ what can be done with a row
    private void menu(int x, int y) {
        int i = rowAt(new Point(x, y));
        if (i >= 0 && rows.get(i).kind == Kind.BRANCH) {
            go.accept(rows.get(i).path);
            main.useSource(tree);
            TreeMenus.show(main, tree, this, x, y, narrow ? null : this);
        }
    }

    private void menuOfPicked() {
        Rectangle b = getSelectedIndex() < 0 ? null : getCellBounds(getSelectedIndex(), getSelectedIndex());
        if (b != null) {
            menu(b.x + b.width / 2, b.y + b.height / 2);
        }
    }

    /** One place up (-1) or down (1) among the pins that are shown. */
    void shift(String path, int by) {
        List<String> all = paths();
        int i = at(all, path), to = i + by;
        if (i >= 0 && to >= 0 && to < all.size()) {
            put(path, by < 0 ? all.get(to) : to + 1 < all.size() ? all.get(to + 1) : null);
        }
    }

    boolean canShift(String path, int by) {
        int i = at(paths(), path);
        return i >= 0 && i + by >= 0 && i + by < paths().size();
    }

    private static int at(List<String> all, String path) {
        for (int i = 0; i < all.size(); i++) {
            if (path != null && Hierarchy.same(all.get(i), path)) {
                return i;
            }
        }
        return -1;
    }

    /** The pin stands before the other one from now on; null = behind all of them. */
    private void put(String path, String before) {
        List<String> was = main.engine.pins().all();
        if (main.engine.pins().move(path, before)) {
            main.pinsChanged("Đã đổi thứ tự nhánh ghim", was);
        }
    }

    // ------------------------------------------------------------------ mouse: a pin that is dragged is not looked at
    @Override
    protected void processMouseEvent(MouseEvent e) {
        if (e.getID() == MouseEvent.MOUSE_PRESSED) {
            pressed = SwingUtilities.isLeftMouseButton(e) ? e.getPoint() : null;
            dragging = false;
            if (rowAt(e.getPoint()) < 0) {
                requestFocusInWindow();
                return;                               // Swing would take the closest row
            }
        }
        super.processMouseEvent(e);
    }

    @Override
    protected void processMouseMotionEvent(MouseEvent e) {
        if (e.getID() != MouseEvent.MOUSE_DRAGGED) {
            super.processMouseMotionEvent(e);
        } else if (!narrow && !dragging && pressed != null && pressed.distance(e.getPoint()) > 5 && rowAt(pressed) >= 0) {
            dragging = true;
            Row r = rows.get(rowAt(pressed));
            arranging = true;
            try {
                setValueIsAdjusting(false);
            } finally {
                arranging = false;
            }
            mark();
            ((Drops) getTransferHandler()).drag(r.path, e);
        }
    }

    // ------------------------------------------------------------------ dropping APIs on a branch, and pins between pins
    private void drop(int on, int line) {
        if (on != over || line != between) {
            over = on;
            between = line;
            repaint();
        }
    }

    /** A pin on its way to another place. */
    record Pin(String path) implements Transferable {
        static final DataFlavor FLAVOR = new DataFlavor(Pin.class, "theMythOfCrawl pin");

        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] {FLAVOR};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor f) {
            return FLAVOR.equals(f);
        }

        @Override
        public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(f)) {
                throw new UnsupportedFlavorException(f);
            }
            return this;
        }
    }

    private final class Drops extends TransferHandler {
        private static final long serialVersionUID = 1L;
        private transient String moving;

        void drag(String path, MouseEvent e) {
            moving = path;
            exportAsDrag(BranchShort.this, e, MOVE);
        }

        @Override
        public int getSourceActions(JComponent c) {
            return moving == null ? NONE : MOVE;
        }

        @Override
        protected Transferable createTransferable(JComponent c) {
            return moving == null ? null : new Pin(moving);
        }

        @Override
        protected void exportDone(JComponent c, Transferable t, int action) {
            moving = null;
            drop(-1, -1);
        }

        @Override
        public boolean canImport(TransferSupport s) {
            if (s.isDrop()) {
                s.setShowDropLocation(false);         // painted by the rows themselves
            }
            Point p = s.isDrop() ? s.getDropLocation().getDropPoint() : null;
            if (p != null && s.isDataFlavorSupported(Pin.FLAVOR) && !narrow) {
                drop(-1, lineAt(p));
                return true;
            }
            int i = p == null ? getSelectedIndex() : rowAt(p);
            String to = i < 0 || rows.get(i).kind != Kind.BRANCH ? null : rows.get(i).path;
            boolean can = to != null && s.isDataFlavorSupported(BranchTree.DragPayload.FLAVOR) && BranchTree.moves(groups(s), to);
            drop(can && p != null ? i : -1, -1);
            return can;
        }

        @Override
        public boolean importData(TransferSupport s) {
            if (!canImport(s)) {
                return false;
            }
            try {
                if (s.isDataFlavorSupported(Pin.FLAVOR)) {
                    int at = lineAt(s.getDropLocation().getDropPoint());
                    put(((Pin) s.getTransferable().getTransferData(Pin.FLAVOR)).path, at < rows.size() ? rows.get(at).path : null);
                } else {
                    int i = s.isDrop() ? rowAt(s.getDropLocation().getDropPoint()) : getSelectedIndex();
                    tree.take(groups(s), rows.get(i).path);
                }
                return true;
            } catch (UnsupportedFlavorException | java.io.IOException e) {
                return false;
            } finally {
                drop(-1, -1);
            }
        }

        private static List<ApiGroup> groups(TransferSupport s) {
            return BranchTree.dragged(s.getTransferable());
        }

        private int lineAt(Point p) {
            int i = locationToIndex(p);
            Rectangle b = i < 0 ? null : getCellBounds(i, i);
            return b == null ? 0 : p.y > b.y + b.height / 2 ? i + 1 : i;
        }
    }

    // ------------------------------------------------------------------ words
    /** On the number at the right how far the branch is; elsewhere which one it is. The strip has no names, so it says everything. */
    @Override
    public String getToolTipText(MouseEvent e) {
        int i = rowAt(e.getPoint());
        Row r = i < 0 ? null : rows.get(i);
        if (r == null) {
            return null;
        }
        Node n = node(r);
        BranchColorPainter look = tree.look();
        if (!narrow) {
            return n != null && look.onProgress(this, n, e.getX() + edge) ? look.progressOf(n).says() : r.path;
        }
        List<String> l = new ArrayList<>();
        l.add(r.kind == Kind.ALL ? BranchTree.ALL : r.path);
        if (n != null) {
            BranchColorPainter.End end = look.endOf(n, false);
            if (end.far().total() > 0) {
                l.add(end.far().says());
            } else if (!end.count().isEmpty()) {
                l.add(end.count() + " API");
            }
            if (end.needs() > 0) {
                l.add(end.needs() + " cần xử lý");
            }
        }
        if (target() == i) {
            l.add("nhánh đang nhận request mới");
        }
        return String.join(". ", l);
    }

    private Node node(Row r) {
        return r.kind == Kind.ALL ? (Node) tree.model.getRoot() : r.kind == Kind.LINE ? null : tree.rowOfBranch(Hierarchy.key(r.path));
    }

    /** The row new requests go to: the branch itself, or the closest one it is in; -1 = none of these. */
    private int target() {
        String to = tree.look().target();
        int best = -1;
        for (int i = 0; to != null && i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.kind == Kind.BRANCH && Hierarchy.matchesPrefix(to, r.path) && (best < 0 || r.path.length() > rows.get(best).path.length())) {
                best = i;
            }
        }
        return best;
    }

    /** Two letters of a name; of 'button "Tìm kiếm"' those of what is written on the button. */
    static String letters(String name) {
        int a = name.indexOf('"'), b = name.lastIndexOf('"');
        String[] w = (b > a + 1 ? name.substring(a + 1, b) : name).replaceAll("[^\\p{L}\\p{N}]+", " ").trim().split(" ");
        if (w[0].isEmpty()) {
            return "";
        }
        if (w.length > 1) {
            return (first(w[0]) + first(w[1])).toUpperCase(Locale.ROOT);
        }
        String one = first(w[0]), rest = w[0].substring(one.length());
        return one.toUpperCase(Locale.ROOT) + (rest.isEmpty() ? "" : first(rest));
    }

    /** Several branches of one kind stand in the strip: the same picture for each of them would say nothing. */
    private boolean alike(NodeTypeCatalog.NodeType kind) {
        String id = kind == null ? NodeTypeCatalog.DEFAULT_ID : kind.id();
        int n = 0;
        for (int i = 0; i < rows.size() && n < 2; i++) {
            NodeTypeCatalog.NodeType k = rows.get(i).kind == Kind.BRANCH ? main.engine.nodeTypeOf(rows.get(i).path) : null;
            n += rows.get(i).kind == Kind.BRANCH && id.equals(k == null ? NodeTypeCatalog.DEFAULT_ID : k.id()) ? 1 : 0;
        }
        return n > 1;
    }

    private static String first(String word) {
        return word.substring(0, word.offsetByCodePoints(0, 1));
    }

    // ------------------------------------------------------------------ a row
    private final class Cell extends JPanel implements ListCellRenderer<Row> {
        private static final long serialVersionUID = 1L;
        private transient Row row = Row.LINE;
        private int index;

        @Override
        public Component getListCellRendererComponent(JList<? extends Row> list, Row value, int i, boolean selected, boolean focus) {
            setOpaque(false);
            row = value == null ? Row.LINE : value;
            index = i;
            getAccessibleContext().setAccessibleName(row.kind == Kind.ALL ? BranchTree.ALL : row.path);
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            Theme th = Theme.current();
            int h = row.kind == Kind.LINE ? th.scaled(13) : narrow ? th.scaled(TILE + 4)
                    : Math.max(RowSize.row(), getFontMetrics(th.boldFont).getHeight() + th.scaled(6));
            return new Dimension(th.scaled(narrow ? STRIP : 100), h);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme th = Theme.of(BranchShort.this.getBackground(), BranchShort.this.getForeground());
            int w = getWidth() - edge, h = getHeight();
            boolean picked = is(row) || over == index;
            Color under = picked ? th.rowPick : hovered == index ? th.hover : th.bg;
            if (row.kind == Kind.LINE) {
                g.setColor(th.grid);
                g.fillRect(th.scaled(10), h / 2, w - 2 * th.scaled(10), 1);
            } else if (narrow) {
                tile(g, th, under, picked, w, h);
            } else {
                line(g, th, under, picked, w, h);
            }
            if (!narrow && between >= 0 && (between == index || between == index + 1 && between == rows.size())) {
                int y = between == index ? 0 : h - 2;
                g.setColor(th.accent.base());
                g.fillRect(th.scaled(BranchColorPainter.SIDE), y, w - 2 * th.scaled(BranchColorPainter.SIDE), 2);
            }
            if (BranchShort.this.isFocusOwner() && index == getSelectedIndex()) {
                g.setColor(th.accent.base());
                int x = th.scaled(narrow ? 6 : BranchColorPainter.SIDE), arc = th.scaled(Theme.ROUND) * 2;
                g.drawRoundRect(x, 1, w - 2 * x - 1, h - 3, arc, arc);
            }
            g.dispose();
        }

        private BranchColorPainter.End end(Node n) {
            BranchColorPainter.End e = tree.look().endOf(n, false);
            return new BranchColorPainter.End(e.far(), e.count(), e.needs(), e.waits(), target() == index);
        }

        /** "Đơn hàng > Chi tiết", with what stands at the right end of its row in the list. */
        private void line(Graphics2D g, Theme th, Color under, boolean picked, int w, int h) {
            BranchColorPainter look = tree.look();
            BranchColorPainter.boxed(g, th, under, picked, w, 0, h);
            Node n = node(row);
            int x = th.scaled(BranchColorPainter.SIDE + 10), right = w;
            if (n != null) {
                BranchColorPainter.End e = end(n);
                look.ends(g, th, e, w, under, 0, h, picked, false);
                right = w - look.taken(this::getFontMetrics, th, e);
            }
            Icon i = Icons.nodeIcon(main.engine.nodeTypeOf(row.path), th, th.scaled(16), look.iconToken(th, row.path));
            i.paintIcon(this, g, x, (h - i.getIconHeight()) / 2);
            x += i.getIconWidth() + th.scaled(8);
            String leaf = Hierarchy.leaf(row.path), in = Hierarchy.depth(row.path) > 1 ? Hierarchy.leaf(Hierarchy.parent(row.path)) + Hierarchy.SEP : "";
            g.setFont(th.baseFont);
            FontMetrics fm = g.getFontMetrics();
            int room = right - x, y = (h - fm.getHeight()) / 2 + fm.getAscent(), own = fm.stringWidth(leaf);
            if (!in.isEmpty() && fm.stringWidth(in) + own > room) {
                // the name itself is what one looks for: where it is in gives way first
                String cut = BarButton.clip(in.substring(0, in.length() - Hierarchy.SEP.length()), fm, room - own - fm.stringWidth(Hierarchy.SEP));
                in = room - own - fm.stringWidth(Hierarchy.SEP) < fm.stringWidth("mm...") ? "" : cut + Hierarchy.SEP;
            }
            if (!in.isEmpty()) {
                g.setColor(look.readable(th, th.muted, under));
                g.drawString(in, x, y);
                x += fm.stringWidth(in);
            }
            g.setColor(th.fg);
            g.drawString(BarButton.clip(leaf, fm, right - x), x, y);
        }

        /** Only the picture, or two letters of the name where others have the same one. */
        private void tile(Graphics2D g, Theme th, Color under, boolean picked, int w, int h) {
            BranchColorPainter look = tree.look();
            int s = th.scaled(TILE), x = (w - s) / 2, y = (h - s) / 2, arc = th.scaled(Theme.ROUND) * 2;
            if (!under.equals(th.bg)) {
                g.setColor(under);
                g.fillRoundRect(x, y, s, s, arc, arc);
                if (picked) {
                    g.setColor(th.rowPickEdge);
                    g.drawRoundRect(x, y, s - 1, s - 1, arc, arc);
                }
            }
            if (row.kind == Kind.ALL) {
                Icon i = Icons.layers(picked ? th.fg : th.muted, th.scaled(18));
                i.paintIcon(this, g, (w - i.getIconWidth()) / 2, (h - i.getIconHeight()) / 2);
                return;
            }
            NodeTypeCatalog.NodeType kind = main.engine.nodeTypeOf(row.path);
            Theme.Token ink = look.iconToken(th, row.path);
            String say = letters(Hierarchy.leaf(row.path));
            if (!say.isEmpty() && alike(kind)) {
                g.setFont(th.boldFont);
                FontMetrics fm = g.getFontMetrics();
                g.setColor(look.readable(th, ink.text(), under));
                g.drawString(say, (w - fm.stringWidth(say)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
            } else {
                Icon i = Icons.kindIcon(kind, th, th.scaled(18), ink);
                i.paintIcon(this, g, (w - i.getIconWidth()) / 2, (h - i.getIconHeight()) / 2);
            }
            Node n = node(row);
            BranchColorPainter.End e = n == null ? null : end(n);
            if (e != null && e.needs() > 0) {
                int high = g.getFontMetrics(th.smallBoldFont).getHeight() - th.scaled(1);          // small: it lies on the picture
                look.needs(g, th, e, w - th.scaled(1), 0, high, th.bg, false, -th.scaled(1));
            }
            if (target() == index) {
                int d = th.scaled(7);
                g.setColor(th.bg);
                g.fillOval(x + s - d - 1, y + s - d - 1, d + 2, d + 2);
                look.here(g, th, x + s - d, y + s - d, d);
            }
        }
    }

    @Override
    public void setFont(Font f) {
        super.setFont(f);
        if (rows != null) {
            remeasure();                              // other letters, other rows
        }
    }
}
