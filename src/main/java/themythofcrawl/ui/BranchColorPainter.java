package themythofcrawl.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Stroke;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import javax.swing.JTree;
import javax.swing.tree.TreePath;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchColors;
import themythofcrawl.core.BranchProgress;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.TreeSpacing;
import themythofcrawl.core.WorkScope;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: how a tree of branches looks, in its two shapes.
 * <ul>
 *   <li>The list of branches (left on "Theo nhánh" and "Bảng API", and where a branch is picked): one row for each branch, pushed in
 *       one step for each level, the colour of its cluster in its icon, the number of APIs at the right edge.</li>
 *   <li>The APIs under headings (right on "Theo nhánh"): each branch is a heading as wide as the page, its APIs lie flat below it.</li>
 * </ul>
 * {@link TreeRenderer} asks here for heights, colours and greys, so the rows and what is painted behind them always agree; all measures
 * come from {@link Config#treeSize()}. Colours of branches also outside the trees: {@link #tokenOf}.
 */
final class BranchColorPainter implements ThemedTree.RowDecorator {
    private static final String KEY = "tmoc.tree.look";
    /** The time, a seam for tests. */
    static java.util.function.LongSupplier now = System::currentTimeMillis;

    /** Room at both sides of a picked row in the list of branches. */
    static final int SIDE = 6;
    /** How far a role is pushed in below its API; the same whatever the step of the branches is. */
    static final int ROLE_STEP = 18;
    private static final double GREY_LINE = 0.24;
    /** V_16.24: how long and how high the line under "3/6" is. */
    private static final int LINE = 44, BAR = 3;

    private final Engine engine;
    /** Colours of the clusters, by path key; from every branch of the workspace, not only the shown ones. */
    private Map<String, String> clusters = Map.of();
    private WorkScope work;
    private final Map<Long, Color> readable = new HashMap<>();
    private int readableGen = -1;
    private final Map<String, Optional<Theme.Token>> tokens = new HashMap<>();
    private Theme tokensTheme;
    private Set<String> quiet = Set.of();
    private boolean sections;
    private int hovered = -1;
    private boolean whole;
    /** The branch new requests go to, and the row that says so now (the branch itself, or the closed one it is in). */
    private java.util.function.Supplier<String> capturing = () -> null;
    private java.util.function.Function<themythofcrawl.model.ApiGroup, String> lights = g -> null;
    private java.util.function.BooleanSupplier catches = () -> false;
    private Object marked;
    /** V_16.24: how far each branch is; nothing in a tree where that is not said. */
    private java.util.function.Supplier<BranchProgress> progress = () -> BranchProgress.NOTHING;

    BranchColorPainter(Engine engine) {
        this.engine = engine;
    }

    void install(ThemedTree tree) {
        tree.putClientProperty(KEY, this);
        tree.setRowDecorator(this);
        tree.setLanes(() -> lanes(Theme.of(tree.getBackground(), tree.getForeground())));
    }

    /** The APIs under headings instead of the list of branches. */
    void sections(boolean on) {
        sections = on;
    }

    boolean sections() {
        return sections;
    }

    /** The look of this tree, or null for a tree that is not a branch tree. */
    static BranchColorPainter of(JTree tree) {
        return tree != null && tree.getClientProperty(KEY) instanceof BranchColorPainter p ? p : null;
    }

    ThemedTree.Lanes lanes(Theme th) {
        return sections ? new ThemedTree.Lanes(th.scaled(24), th.scaled(ROLE_STEP), th.scaled(10), th.scaled(14), 1)
                : new ThemedTree.Lanes(th.scaled(SIDE + 20), th.scaled(size().indent()), th.scaled(10), th.scaled(14), 0);
    }

    /** How far before the cell the middle of the arrow is. */
    int arrowBack(Theme th) {
        return lanes(th).arrowToCell() - 1;
    }

    // ------------------------------------------------------------------ data
    /** Every branch of the workspace, in the order of the tree. */
    void colours(Collection<String> paths) {
        clusters = BranchColors.clusterColors(paths, config().treeClusterLevel);
        tokens.clear();
    }

    /** Branches (by {@link Hierarchy#key}) that are always grey: the one to pick is another one. */
    void quiet(Collection<String> keys) {
        quiet = Set.copyOf(keys);
    }

    void setWork(WorkScope scope) {
        work = scope;
    }

    WorkScope work() {
        return work;
    }

    /** Marks the branch new requests go to: a red dot while requests are captured, a hollow one while they are not. */
    void capturing(java.util.function.Supplier<String> branch, java.util.function.BooleanSupplier on) {
        capturing = branch;
        catches = on;
    }

    void progress(java.util.function.Supplier<BranchProgress> p) {
        progress = p;
    }

    /** How far the branch of this row is: a heading speaks for the APIs right below it, a row of the list for the branches in it too. */
    BranchProgress.Count progressOf(Node n) {
        String key = n.kind == Node.Kind.ROOT ? "" : n.kind == Node.Kind.FOLDER ? String.valueOf(n.key).substring(1) : null;
        return key == null ? BranchProgress.Count.NONE : sections ? progress.get().own(key) : progress.get().with(key);
    }

    /** The row under the mouse, -1 = none; true when that changed. */
    boolean hover(int row) {
        boolean other = hovered != row;
        hovered = row;
        return other;
    }

    int hovered() {
        return hovered;
    }

    /** V_16.23: with nothing picked, every branch is shown beside the list: the first row says so. */
    void whole(boolean on) {
        whole = on;
    }

    private Config config() {
        return engine.config();
    }

    TreeSpacing.Size size() {
        return RowSize.shown(config().treeSize());
    }

    // ------------------------------------------------------------------ rows
    /** The heading of a branch above its APIs. */
    boolean heading(Node n) {
        return sections && n.kind == Node.Kind.FOLDER;
    }

    /** Room above the row: a heading stands apart from what is before it. */
    int gap(Theme th, Node n) {
        return heading(n) && n.getParent() != null && n.getPreviousSibling() != null ? th.scaled(size().gap()) : 0;
    }

    /** Height of the row including the space above it; never less than its words need. */
    int height(Theme th, Node n) {
        int words = Fonts.height(heading(n) ? th.branchFont : th.boldFont) + th.scaled(6);
        return gap(th, n) + Math.max(th.scaled(size().row() + (heading(n) ? HeadPaint.MORE : 0)), words);
    }

    /** Heights of the fonts, asked for with every row. */
    private static final class Fonts {
        private static final Map<java.awt.Font, Integer> HEIGHTS = new java.util.concurrent.ConcurrentHashMap<>();

        static int height(java.awt.Font f) {
            if (HEIGHTS.size() > 200) {
                HEIGHTS.clear();
            }
            return HEIGHTS.computeIfAbsent(f, x -> new javax.swing.JLabel().getFontMetrics(x).getHeight());
        }
    }

    // ------------------------------------------------------------------ colours
    /** Colour for the icon of a branch: that of its cluster, so the tree, the tables and the lists agree; grey when colours are off. */
    Theme.Token iconToken(Theme th, String branch) {
        Theme.Token t = tokenOf(th, branch);
        return t == null ? th.slate : t;
    }

    /** The colour of the cluster of a branch path, also for a row outside the tree (the API table); null = none. */
    Theme.Token tokenOf(Theme th, String branch) {
        if (off() || branch == null) {
            return null;
        }
        if (tokensTheme != th) {
            tokensTheme = th;
            tokens.clear();
        }
        return tokens.computeIfAbsent(branch, b -> Optional.ofNullable(findToken(th, b))).orElse(null);
    }

    private Theme.Token findToken(Theme th, String branch) {
        List<String> levels = Hierarchy.levels(branch);
        BranchColors.Source source = BranchColors.Source.of(config().treeColorSource);
        for (int i = levels.size() - 1; i >= 0; i--) {
            int lv = i + 1;
            String key = BranchColors.ownColor(levels.get(i), source, engine::explicitBranchColor,
                    p -> lv == 1 ? null : engine.iconColorKey(p), p -> lv == config().treeClusterLevel ? clusters.get(Hierarchy.key(p)) : null);
            if (key != null) {
                return token(th, key, lv);
            }
        }
        return th.slate;
    }

    private boolean off() {
        return BranchColors.Style.of(config().treeColorStyle) == BranchColors.Style.OFF;
    }

    /** The one grey of outlines and marks outside the work. */
    static Color greyLane(Theme th) {
        return Theme.mix(th.bg, th.fg, GREY_LINE);
    }

    /** V_16.24: what an API says that the browser called just now ({@link Follow#word}); null = nothing. */
    void lights(java.util.function.Function<themythofcrawl.model.ApiGroup, String> w) {
        lights = w;
    }

    String word(themythofcrawl.model.ApiGroup g) {
        return lights.apply(g);
    }

    private boolean lit(Node n) {
        return n.kind == Node.Kind.GROUP && n.payload instanceof themythofcrawl.model.ApiGroup g && word(g) != null;
    }

    /** Lighter than a row that is picked: only the edge and the word are strong. */
    static Color litGround(Theme th, Color under) {
        return Theme.mix(under, th.accent.base(), th.dark ? 0.13 : 0.07);
    }

    /** What is behind the text of a row. */
    Color tint(Theme th, Node n, boolean grey) {
        if (!heading(n)) {
            return lit(n) ? litGround(th, th.bg) : th.bg;
        }
        return HeadPaint.ground(th, grey ? null : tokenOf(th, (String) n.payload), BranchColors.Style.of(config().treeColorStyle));
    }

    /** {@code ink}, moved just enough to be readable (4.5:1) on this row. */
    Color readable(Theme th, Color ink, Color under) {
        if (readableGen != Theme.generation()) {
            readable.clear();
            readableGen = Theme.generation();
        }
        return readable.computeIfAbsent(((long) ink.getRGB() << 32) ^ (under.getRGB() & 0xffffffffL),
                k -> Theme.ensureContrast(ink, under, 4.5, !th.dark));
    }

    // ------------------------------------------------------------------ grey
    /** True when the row is not part of the work: it is painted grey, and works like any other row. */
    boolean dimmed(Node n) {
        if (n.key instanceof String k && n.kind == Node.Kind.FOLDER && quiet.contains(k.substring(1))) {
            return true;
        }
        if (work == null || n.kind == Node.Kind.ROOT || n.kind == Node.Kind.HELD_PENDING) {
            return false;
        }
        Node f = n.folder();
        if (f == null) {
            return false;
        }
        WorkScope.Place p = work.placeOfKey(String.valueOf(f.key).substring(1));
        if (n == f) {
            return p == WorkScope.Place.OUTSIDE;
        }
        return p != WorkScope.Place.INSIDE && !lively(BranchTree.groupOf(n));
    }

    /** Never grey, wherever it is: a browser is waiting for it, it is being sent, or it was captured just now. */
    static boolean lively(ApiGroup g) {
        if (g == null) {
            return false;
        }
        if (g.heldAtProxy() || now.getAsLong() - g.createdMillis() < WorkScope.FRESH_MILLIS || moving(g.origResult())) {
            return true;
        }
        for (RoleResult r : g.results()) {
            if (moving(r)) {
                return true;
            }
        }
        return false;
    }

    private static boolean moving(RoleResult r) {
        String s = r == null ? null : r.state();
        return ResultState.SENDING.equals(s) || ResultState.QUEUED.equals(s) || ResultState.RETRY.equals(s);
    }

    // ------------------------------------------------------------------ painting
    @Override
    public void beginPaint(ThemedTree tree) {
        marked = null;
        String b = sections ? null : capturing.get();
        if (b == null || !(tree.getModel().getRoot() instanceof Node root)) {
            return;
        }
        // the branch itself, or the closest branch above it that can be seen
        Set<String> keys = new HashSet<>();
        Hierarchy.levels(b).forEach(p -> keys.add(Hierarchy.key(p)));
        Node at = root;
        while (at != null && (at == root || tree.isExpanded(new TreePath(at.getPath())))) {
            Node next = null;
            for (int i = 0; i < at.getChildCount() && next == null; i++) {
                if (at.getChildAt(i) instanceof Node c && c.kind == Node.Kind.FOLDER && c.chain().stream().anyMatch(p -> keys.contains(Hierarchy.key(p)))) {
                    next = c;
                }
            }
            if (next != null) {
                marked = next;
            }
            at = next;
        }
    }

    @Override
    public void paintRow(Graphics2D g, ThemedTree tree, int row, TreePath path, Rectangle b) {
        if (!(path.getLastPathComponent() instanceof Node n)) {
            return;
        }
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        CompareTable.quality(g);
        int w = tree.getWidth(), top = b.y + gap(th, n), h = b.y + b.height - top;
        boolean over = dropsOn(tree, path), picked = tree.isRowSelected(row) || over || whole && n.kind == Node.Kind.ROOT && tree.isSelectionEmpty(), grey = dimmed(n);
        Color under = picked ? th.rowPick : row == hovered && !heading(n) ? th.hover : tint(th, n, grey);
        if (sections) {
            wide(g, th, n, under, picked, grey, w, top, h);
        } else {
            boxed(g, th, under, picked, w, top, h);
        }
        if (!n.isLeaf() && n.getLevel() > 0) {
            arrow(g, th, b.x - arrowBack(th), top + h / 2, tree.isExpanded(row), readable(th, grey ? th.muted : Theme.mix(th.bg, th.fg, 0.72), under));
        }
        if (!sections) {
            ends(g, th, endOf(n, tree.isExpanded(row)), w, under, top, h, tree.isRowSelected(row), grey);
        }
    }

    /** A row of the page: from edge to edge, with a line below it like in every table. */
    private void wide(Graphics2D g, Theme th, Node n, Color under, boolean picked, boolean grey, int w, int top, int h) {
        if (heading(n) && !picked) {
            HeadPaint.back(g, th, under, w, top, h, top <= 0);
        } else {
            g.setColor(under);
            g.fillRect(0, top, w, h);
            g.setColor(picked ? th.rowPickEdge : th.grid);
            g.drawLine(0, top + h - 1, w, top + h - 1);
            if (picked) {
                g.drawLine(0, top, w, top);
            }
        }
        if (lit(n)) {
            HeadPaint.strip(g, th, th.accent.base(), top, h);
        }
        if (heading(n) && !off()) {
            HeadPaint.strip(g, th, grey ? greyLane(th) : iconToken(th, (String) n.payload).base(), top, h);
        }
    }

    /** A row of the list: the picked one is a box of its own, like a button that is pressed. */
    static void boxed(Graphics2D g, Theme th, Color under, boolean picked, int w, int top, int h) {
        if (under.equals(th.bg)) {
            return;
        }
        int x = th.scaled(SIDE), arc = th.scaled(Theme.ROUND) * 2;
        g.setColor(under);
        g.fillRoundRect(x, top + 1, w - 2 * x, h - 2, arc, arc);
        if (picked) {
            g.setColor(th.rowPickEdge);
            g.drawRoundRect(x, top + 1, w - 2 * x - 1, h - 3, arc, arc);
        }
    }

    /** What is said at the right end of a branch: how far it is, or how many APIs, how many of them need a look, a browser that waits. */
    record End(BranchProgress.Count far, String count, int needs, boolean waits, boolean marked) {
        String share() {
            return far.total() > 0 ? far.share() : count;
        }
    }

    End endOf(Node n, boolean open) {
        return new End(progressOf(n), countOf(n), needsOf(n, open), open && !n.isLeaf() ? n.waitsOwn : n.waitsAll, n == marked);
    }

    /** At the right edge, where the eye can run down over all branches: how many APIs, how many of them need a look, where requests go. */
    void ends(Graphics2D g, Theme th, End e, int right, Color under, int top, int h, boolean picked, boolean grey) {
        int x = right - th.scaled(SIDE + 8);
        BranchProgress.Count far = e.far;
        String s = e.share();
        if (!s.isEmpty()) {
            Font font = far.done() ? th.smallBoldFont : th.smallFont;
            FontMetrics fm = g.getFontMetrics(font);
            int wide = endWidth(th, fm, s, far), bar = far.total() > 0 ? th.scaled(BAR) : 0, under2 = bar == 0 ? 0 : bar + 1, y = top + (h - fm.getHeight() - under2) / 2;
            g.setFont(font);
            g.setColor(readable(th, far.done() && !grey ? th.success.text() : picked ? th.fg : th.muted, under));
            g.drawString(s, x - fm.stringWidth(s), y + fm.getAscent());
            if (bar > 0) {
                line(g, th, far, x - wide, y + fm.getHeight(), wide, bar, under, grey);
            }
            x -= wide + th.scaled(8);
        }
        if (e.needs > 0) {
            x -= needs(g, th, e, x, top, h, under, grey, th.scaled(2)) + th.scaled(8);
        }
        if (e.marked) {
            int d = th.scaled(7);
            here(g, th, x - d, top + (h - d) / 2, d);
        }
    }

    /** The number of APIs that need a look, in a round box that ends at {@code right}; its width. Full and red while a browser waits for an answer. */
    int needs(Graphics2D g, Theme th, End e, int right, int top, int h, Color under, boolean grey, int room) {
        g.setFont(th.smallBoldFont);
        FontMetrics fm = g.getFontMetrics();
        String say = e.needs > 999 ? "999+" : String.valueOf(e.needs);
        int ph = fm.getHeight() + room, pw = Math.max(ph, fm.stringWidth(say) + th.scaled(8) + room), y = top + (h - ph) / 2;
        Color ink = e.waits ? th.danger.onSolid() : grey ? readable(th, th.muted, under) : readable(th, th.warning.text(), under);
        g.setColor(e.waits ? th.danger.solidFill() : under);
        g.fillRoundRect(right - pw, y, pw, ph, ph, ph);
        if (!e.waits) {
            g.setColor(grey ? greyLane(th) : th.warning.base());
            g.drawRoundRect(right - pw, y, pw - 1, ph - 1, ph, ph);
        }
        g.setColor(ink);
        g.drawString(say, right - pw + (pw - fm.stringWidth(say)) / 2, y + (ph - fm.getHeight()) / 2 + fm.getAscent());
        return pw;
    }

    /** New requests go here: full while they are captured, only a ring while they are not. */
    void here(Graphics2D g, Theme th, int x, int y, int d) {
        g.setColor(catches.getAsBoolean() ? th.danger.base() : th.muted);
        if (catches.getAsBoolean()) {
            g.fillOval(x, y, d, d);
        } else {
            g.drawOval(x, y, d - 1, d - 1);
        }
    }

    /** The branch new requests go to; null = nobody said. */
    String target() {
        return capturing.get();
    }

    /** How much of the right end is taken. */
    int taken(java.util.function.Function<Font, FontMetrics> fonts, Theme th, End e) {
        String s = e.share();
        int taken = th.scaled(SIDE + 8);
        if (!s.isEmpty()) {
            taken += endWidth(th, fonts.apply(e.far.done() ? th.smallBoldFont : th.smallFont), s, e.far) + th.scaled(8);
        }
        if (e.needs > 0) {
            FontMetrics fm = fonts.apply(th.smallBoldFont);
            taken += Math.max(fm.getHeight() + th.scaled(2), fm.stringWidth(e.needs > 999 ? "999+" : String.valueOf(e.needs)) + th.scaled(10)) + th.scaled(8);
        }
        return taken + (e.marked ? th.scaled(12) : 0);
    }

    /** Green: tested. Yellow right behind it: only some of the roles were sent. The rest is still to do. */
    private static void line(Graphics2D g, Theme th, BranchProgress.Count far, int x, int y, int w, int h, Color under, boolean grey) {
        g.setColor(Theme.mix(under, th.fg, 0.18));
        g.fillRoundRect(x, y, w, h, h, h);
        int green = part(far.tested(), far.total(), w), yellow = Math.min(w - green, part(far.partly(), far.total(), w));
        if (yellow > 0) {
            g.setColor(grey ? greyLane(th) : th.warning.base());
            g.fillRoundRect(x, y, green + yellow, h, h, h);
        }
        if (green > 0) {
            g.setColor(grey ? greyLane(th) : th.success.base());
            g.fillRoundRect(x, y, green, h, h, h);
        }
    }

    /** Never nothing for something, and never everything while something is missing. */
    static int part(int n, int of, int w) {
        return n <= 0 || of <= 0 ? 0 : n >= of ? w : Math.max(3, Math.min(w - 3, Math.round(w * (float) n / of)));
    }

    /** All lines of a list are equally long, and stand below each other. */
    private static int endWidth(Theme th, FontMetrics fm, String s, BranchProgress.Count far) {
        return Math.max(fm.stringWidth(s), far.total() > 0 ? th.scaled(LINE) : s.matches("\\d*") ? fm.stringWidth("00") : 0);
    }

    /** V_16.24: {@code x} from the left edge of the tree lies on the number or the line of this row. */
    boolean onProgress(javax.swing.JComponent tree, Node n, int x) {
        BranchProgress.Count far = sections ? BranchProgress.Count.NONE : progressOf(n);
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        return far.total() > 0 && x >= tree.getWidth() - th.scaled(SIDE + 12) - endWidth(th, tree.getFontMetrics(th.smallBoldFont), far.share(), far);
    }

    /** "18" while the list stands beside the APIs, a few words where a branch is picked. */
    private static String countOf(Node n) {
        return (n.kind != Node.Kind.FOLDER && n.kind != Node.Kind.ROOT) || n.folderMeta == null || n.folderMeta.countChip() == null ? "" : n.folderMeta.countChip();
    }

    /** A closed branch speaks for the ones in it too. */
    private static int needsOf(Node n, boolean open) {
        return n.kind != Node.Kind.FOLDER ? 0 : open && !n.isLeaf() ? n.needsOwn : n.needsAll;
    }

    @Override
    public int room(ThemedTree tree, TreePath path, Rectangle b) {
        if (sections || !(path.getLastPathComponent() instanceof Node n)) {
            return tree.fits() ? tree.getWidth() - b.x : b.width;
        }
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        return Math.max(0, tree.getWidth() - b.x - taken(tree::getFontMetrics, th, endOf(n, tree.isExpanded(path))));
    }

    private static boolean dropsOn(JTree tree, TreePath path) {
        JTree.DropLocation d = tree.getDropLocation();
        return d != null && d.getChildIndex() == -1 && path.equals(d.getPath());
    }

    private static final Stroke[] ARROW = {new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND),
        new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)};

    static void arrow(Graphics2D g, Theme th, int cx, int cy, boolean open, Color c) {
        int r = th.scaled(3);
        Stroke s = g.getStroke();
        g.setStroke(ARROW[th.scale > 1.2f ? 1 : 0]);
        g.setColor(c);
        if (open) {
            g.drawPolyline(new int[] {cx - r - 1, cx, cx + r + 1}, new int[] {cy - r / 2 - 1, cy + r / 2 + 1, cy - r / 2 - 1}, 3);
        } else {
            g.drawPolyline(new int[] {cx - r / 2 - 1, cx + r / 2 + 1, cx - r / 2 - 1}, new int[] {cy - r - 1, cy, cy + r + 1}, 3);
        }
        g.setStroke(s);
    }

    static Theme.Token token(Theme th, String key, int depth) {
        int lv = BranchColors.levelOf(key);
        if (lv > 0) {
            return th.level(lv);
        }
        if (key.startsWith("#")) {
            return th.tokenForColorKey(null, key);
        }
        return th.tokenForColorKey(key, null);
    }
}
