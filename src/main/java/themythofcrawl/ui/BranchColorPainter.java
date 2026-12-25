package themythofcrawl.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.swing.JTree;
import javax.swing.tree.TreePath;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchColors;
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
 * V_16.15: how a branch tree looks. One vertical lane per branch a row is in, at the start of that branch's
 * indentation; a horizontal tint only on branch rows, lighter the deeper they are; a thick frame around each top branch
 * and a thin one around each feature cluster; API rows stay white. While a branch is being worked on
 * ({@link WorkScope}) the rest of the tree is grey. {@link TreeRenderer} asks here for heights, colours and greys, so
 * the rows and what is painted behind them always agree.
 */
final class BranchColorPainter implements ThemedTree.RowDecorator {
    private static final String KEY = "tmoc.tree.look";
    /** The time, a seam for tests. */
    static java.util.function.LongSupplier now = System::currentTimeMillis;

    /** How strongly a branch row is tinted: a cluster (or top branch), a branch in it, anything deeper. */
    static final double BRANCH_ROW = 0.20;
    static final double SUB_BRANCH_ROW = 0.12;
    static final double DEEP_ROW = 0.075;
    /** The lighter of the two lane colours that take turns inside a cluster. */
    static final double SOFT_LANE = 0.60;
    private static final double GREY_LANE = 0.24;
    private static final double GREY_ROW = 0.05;
    private static final double GREY_TOP = 0.09;

    static final int FRAME_LEFT = 6;
    /** Height of a row of the tree beside a table. */
    private static final int COMPACT = 28;
    static final int FRAME_TOP = 4;
    static final int CLUSTER_LEFT = 5;
    static final int CLUSTER_TOP = 2;
    static final int LANE = 4;

    private final Engine engine;
    /** Colours of the clusters, by path key; from every branch of the workspace, not only the shown ones. */
    private Map<String, String> clusters = Map.of();
    private Function<String, Node> rowsByBranch = k -> null;
    private WorkScope work;
    private int lastWorkRow = -1;
    private final Map<Node, Owner> owners = new IdentityHashMap<>();
    private final Map<Long, Color> readable = new HashMap<>();
    private int readableGen = -1;
    private final Map<String, java.util.Optional<Theme.Token>> tokens = new HashMap<>();
    private Theme tokensTheme;

    /** The branch row a colour comes from; {@code key} null = no colour of its own (grey-blue like the frame). */
    private record Owner(String key, Node node, boolean picked) {
    }

    private java.util.Set<String> quiet = java.util.Set.of();
    private boolean compact;

    BranchColorPainter(Engine engine) {
        this.engine = engine;
    }

    void install(ThemedTree tree) {
        tree.putClientProperty(KEY, this);
        tree.setRowDecorator(this);
        tree.setLanes(() -> lanes(Theme.of(tree.getBackground(), tree.getForeground()), compact));
    }

    /**
     * V_16.21: the tree beside a table, which only says what the table shows: low rows without a space between them, the name, and the
     * number of APIs at the right edge.
     */
    void compact(boolean on) {
        compact = on;
    }

    boolean compact() {
        return compact;
    }

    /** The look of this tree, or null for a tree that is not a branch tree. */
    static BranchColorPainter of(JTree tree) {
        return tree != null && tree.getClientProperty(KEY) instanceof BranchColorPainter p ? p : null;
    }

    static ThemedTree.Lanes lanes(Theme th) {
        return lanes(th, false);
    }

    private static ThemedTree.Lanes lanes(Theme th, boolean compact) {
        return compact ? new ThemedTree.Lanes(th.scaled(11), th.scaled(6), th.scaled(12)) : new ThemedTree.Lanes(th.scaled(14), th.scaled(8), th.scaled(14));
    }

    // ------------------------------------------------------------------ data
    /** Every branch of the workspace, in the order of the tree. */
    void colours(Collection<String> paths) {
        clusters = BranchColors.clusterColors(paths, level());
        owners.clear();
        tokens.clear();
    }

    /** How to find the row of a branch, by its {@link Hierarchy#key}. */
    void rows(Function<String, Node> find) {
        rowsByBranch = find;
    }

    /** Branches (by {@link Hierarchy#key}) that are always grey: the one to pick is another one. */
    void quiet(Collection<String> keys) {
        quiet = java.util.Set.copyOf(keys);
    }

    void setWork(WorkScope scope) {
        work = scope;
    }

    WorkScope work() {
        return work;
    }

    private Config config() {
        return engine.config();
    }

    private int level() {
        return config().treeClusterLevel;
    }

    TreeSpacing spacing() {
        return TreeSpacing.of(config().treeSpacing);
    }

    // ------------------------------------------------------------------ rows
    TreeSpacing.Row rowOf(Node n) {
        return switch (n.kind) {
            case ROOT -> TreeSpacing.Row.ROOT;
            case FOLDER -> n.firstLevel() <= 1 ? TreeSpacing.Row.TOP
                    : n.firstLevel() <= level() ? TreeSpacing.Row.CLUSTER : TreeSpacing.Row.BRANCH;
            case CLUSTER -> TreeSpacing.Row.BRANCH;
            default -> TreeSpacing.Row.ITEM;
        };
    }

    int gap(Theme th, Node n) {
        int g = compact ? 0 : spacing().gap(rowOf(n));
        return g == 0 ? 0 : th.scaled(g);
    }

    /** Height of the row including the space above it. */
    int height(Theme th, Node n) {
        return compact ? th.scaled(COMPACT) : gap(th, n) + th.scaled(spacing().height(rowOf(n)));
    }

    // ------------------------------------------------------------------ colours
    private Owner owner(Node folder) {
        Owner known = owners.get(folder);
        if (known != null) {
            return known;
        }
        BranchColors.Source source = BranchColors.Source.of(config().treeColorSource);
        Owner found = null;
        Node last = folder;
        for (Node f = folder; f != null && found == null; f = f.getParent() instanceof Node p ? p.folder() : null) {
            last = f;
            List<String> parts = f.chain();
            for (int i = parts.size() - 1; i >= 0 && found == null; i--) {
                String own = engine.explicitBranchColor(parts.get(i));
                if (own != null && !BranchColors.NONE.equals(own)) {
                    found = new Owner(own, f, true);
                }
            }
            for (int i = 0; i < parts.size() && found == null; i++) {
                String key = automatic(f, i, source);
                if (key != null) {
                    found = new Owner(key, f, false);
                }
            }
        }
        if (found == null) {
            found = new Owner(null, last, false);
        }
        owners.put(folder, found);
        return found;
    }

    /** Colour a branch gets by itself; a branch whose colour was switched off ("Không tô") gets none. */
    private String automatic(Node f, int part, BranchColors.Source source) {
        String path = f.chain().get(part);
        // the icon on the row is the first branch's; the frame of a top branch keeps its own colour
        boolean icon = source == BranchColors.Source.ICON && part == 0 && f.firstLevel() > 1;
        boolean cluster = source == BranchColors.Source.CLUSTER && f.firstLevel() + part == level();
        if (!icon && !cluster) {
            return null;
        }
        return BranchColors.ownColor(path, source, engine::explicitBranchColor, engine::iconColorKey,
                p -> clusters.get(Hierarchy.key(p)));
    }

    /** What the colours of a row depend on; a row is laid out again when it changes. */
    String colourKey(Node folder) {
        Owner o = owner(folder);
        return config().treeColorStyle + "|" + config().treeColorSource + "|" + (o.key() == null ? "" : o.key());
    }

    /** Colour for the icon of a branch: its cluster's; null = the icon keeps the colour of its own type. */
    Theme.Token iconToken(Theme th, Node folder) {
        if (off() || BranchColors.Source.of(config().treeColorSource) != BranchColors.Source.CLUSTER) {
            return null;
        }
        Owner o = owner(folder);
        return o.key() == null ? th.slate : token(th, o.key(), folder.depth);
    }

    /** The colour of the cluster of a branch path, for a row outside the tree (the API table); null = none. */
    Theme.Token tokenOf(Theme th, String branch) {
        if (off() || branch == null) {
            return null;
        }
        if (tokensTheme != th) {
            tokensTheme = th;
            tokens.clear();
        }
        return tokens.computeIfAbsent(branch, b -> java.util.Optional.ofNullable(findToken(th, b))).orElse(null);
    }

    private Theme.Token findToken(Theme th, String branch) {
        List<String> levels = Hierarchy.levels(branch);
        BranchColors.Source source = BranchColors.Source.of(config().treeColorSource);
        for (int i = levels.size() - 1; i >= 0; i--) {
            int lv = i + 1;
            String key = BranchColors.ownColor(levels.get(i), source, engine::explicitBranchColor,
                    p -> lv == 1 ? null : engine.iconColorKey(p), p -> lv == level() ? clusters.get(Hierarchy.key(p)) : null);
            if (key != null) {
                return token(th, key, lv);
            }
        }
        return th.slate;
    }

    private boolean off() {
        return BranchColors.Style.of(config().treeColorStyle) == BranchColors.Style.OFF;
    }

    private Color strong(Theme th, Owner o, int depth) {
        if (off() || o.key() == null) {
            return th.frame;
        }
        Color base = token(th, o.key(), depth).base();
        return th.dark ? Theme.mix(base, th.fg, 0.22) : base;
    }

    /** Colour of the lane of a branch: strong for the branch the colour belongs to, then soft and strong in turn. */
    Color lane(Theme th, Node folder) {
        Owner o = owner(folder);
        if (folder.firstLevel() <= 1) {
            return o.picked() ? strong(th, o, folder.depth) : off() ? Theme.mix(th.bg, th.fg, 0.45) : th.frame;
        }
        int steps = 0;
        for (Node f = folder; f != null && f != o.node(); f = f.getParent() instanceof Node p ? p.folder() : null) {
            steps++;
        }
        if (off()) {
            return Theme.mix(th.bg, th.fg, (steps & 1) == 0 ? 0.30 : 0.20);
        }
        Color c = strong(th, o, folder.depth);
        return (steps & 1) == 0 ? c : Theme.mix(th.bg, c, SOFT_LANE);
    }

    /** The one grey of lanes, outlines and marks outside the work. */
    static Color greyLane(Theme th) {
        return Theme.mix(th.bg, th.fg, GREY_LANE);
    }

    /** What is behind the text of a branch row. */
    Color tint(Theme th, Node folder, boolean grey) {
        boolean top = folder.firstLevel() <= 1;
        if (grey) {
            return Theme.mix(th.bg, th.fg, GREY_ROW);
        }
        if (BranchColors.Style.of(config().treeColorStyle) != BranchColors.Style.RAIL_TINT) {
            return th.bg;
        }
        Owner o = owner(folder);
        if (o.key() == null) {
            return Theme.mix(th.bg, th.frame, top ? 0.18 : 0.10);
        }
        int below = Math.max(0, folder.firstLevel() - Math.max(o.node().firstLevel(), 1));
        double k = below == 0 ? BRANCH_ROW : below == 1 ? SUB_BRANCH_ROW : DEEP_ROW;
        return Theme.mix(th.bg, token(th, o.key(), folder.depth).base(), th.dark ? k * 1.35 : k);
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
        WorkScope.Place p = placeOf(f);
        if (n == f) {
            return p == WorkScope.Place.OUTSIDE;
        }
        return p != WorkScope.Place.INSIDE && !lively(BranchTree.groupOf(n));
    }

    private WorkScope.Place placeOf(Node folder) {
        return work.placeOfKey(String.valueOf(folder.key).substring(1));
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

    /** Row of the last thing in the work: the lanes of the branches above it stay in colour down to there. */
    private int lastWorkRow(ThemedTree tree) {
        int last = -1;
        for (String path : work.paths()) {
            Node n = rowsByBranch.apply(Hierarchy.key(path));
            if (n == null) {
                continue;
            }
            TreePath p = new TreePath(n.getPath());
            int row = tree.getRowForPath(p);
            while (row < 0 && p.getParentPath() != null) {
                p = p.getParentPath();
                row = tree.getRowForPath(p);
            }
            while (tree.isExpanded(p) && ((Node) p.getLastPathComponent()).getChildCount() > 0) {
                p = p.pathByAddingChild(((Node) p.getLastPathComponent()).getLastChild());
            }
            last = Math.max(last, tree.getRowForPath(p));
        }
        return last;
    }

    // ------------------------------------------------------------------ painting
    @Override
    public void beginPaint(ThemedTree tree) {
        owners.clear();
        lastWorkRow = work == null ? -1 : lastWorkRow(tree);
    }

    /** x of the lane of a branch at this tree level (1 = right below the root row). */
    static int laneX(JTree tree, Theme th, int level) {
        BranchColorPainter look = of(tree);
        return TreeColumns.nodeX(tree, level) - lanes(th, look != null && look.compact).step();
    }

    private int laneWidth(Theme th, TreeSpacing.Row row) {
        return compact ? th.scaled(CellPaint.LANE) : th.scaled(row == TreeSpacing.Row.TOP ? FRAME_LEFT : row == TreeSpacing.Row.CLUSTER ? CLUSTER_LEFT : LANE);
    }

    @Override
    public void paintRow(Graphics2D g, ThemedTree tree, int row, TreePath path, Rectangle b) {
        if (!(path.getLastPathComponent() instanceof Node n)) {
            return;
        }
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        Object[] nodes = path.getPath();
        int at = nodes.length - 1;
        int w = tree.getWidth();
        TreeSpacing.Row kind = rowOf(n);
        int top = b.y + gap(th, n);
        int bottom = b.y + b.height;
        boolean picked = tree.isRowSelected(row) || dropsOn(tree, path);
        boolean grey = dimmed(n);
        boolean branch = n.kind == Node.Kind.FOLDER;
        int own = branch ? laneX(tree, th, at) : 0;

        if (picked) {
            // below the lanes: the frames stay in one piece
            g.setColor(th.rowPick);
            g.fillRect(0, top, w, bottom - top);
            g.setColor(th.rowPickEdge);
            g.drawRect(0, top, w - 1, bottom - top - 1);
        } else if (branch) {
            g.setColor(tint(th, n, grey));
            if (grey && kind == TreeSpacing.Row.TOP) {
                g.setColor(Theme.mix(th.bg, th.fg, GREY_TOP));
            }
            g.fillRect(own, top, w - own, bottom - top);
        } else {
            g.setColor(Theme.mix(th.bg, th.fg, 0.10));
            g.fillRect(0, bottom - 1, w, 1);
        }
        for (int i = 1; i < at; i++) {
            if (nodes[i] instanceof Node f && f.kind == Node.Kind.FOLDER) {
                boolean out = work != null && (row > lastWorkRow || placeOf(f) == WorkScope.Place.OUTSIDE);
                g.setColor(out ? greyLane(th) : lane(th, f));
                g.fillRect(laneX(tree, th, i), b.y, laneWidth(th, rowOf(f)), b.height);
            }
        }
        if (branch) {
            g.setColor(grey ? greyLane(th) : lane(th, n));
            g.fillRect(own, top, laneWidth(th, kind), bottom - top);
            if (compact) {
                if (!picked) {
                    g.setColor(th.bg);
                    g.fillRect(own, bottom - 1, w - own, 1);
                }
                count(g, tree, th, n, top, bottom, picked, grey);
            } else if (kind != TreeSpacing.Row.BRANCH) {
                int edge = th.scaled(kind == TreeSpacing.Row.TOP ? FRAME_TOP : CLUSTER_TOP);
                g.fillRect(own, top, w - own, edge);
            }
        }
        if (at > 0 && !n.isLeaf()) {
            arrow(g, th, b.x - lanes(th).arrowToCell() + 1, (top + bottom) / 2, tree.isExpanded(row),
                    grey ? readable(th, th.muted, branch && !picked ? tint(th, n, true) : th.bg) : Theme.mix(th.bg, th.fg, 0.72));
        }
    }

    /** "18 API" at the right edge, where the eye can run down over all branches. */
    private void count(Graphics2D g, JTree tree, Theme th, Node n, int top, int bottom, boolean picked, boolean grey) {
        String s = countOf(n);
        if (s.isEmpty()) {
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(th.smallFont);
        java.awt.FontMetrics fm = g.getFontMetrics();
        g.setColor(readable(th, th.muted, picked ? th.rowPick : tint(th, n, grey)));
        g.drawString(s, tree.getWidth() - fm.stringWidth(s) - th.scaled(10), top + (bottom - top - fm.getHeight()) / 2 + fm.getAscent());
    }

    private static String countOf(Node n) {
        return n.kind != Node.Kind.FOLDER || n.folderMeta == null || n.folderMeta.countChip() == null ? "" : n.folderMeta.countChip();
    }

    @Override
    public int room(ThemedTree tree, TreePath path, Rectangle b) {
        if (!compact || !(path.getLastPathComponent() instanceof Node n)) {
            return b.width;
        }
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        String s = countOf(n);
        int taken = s.isEmpty() ? th.scaled(4) : tree.getFontMetrics(th.smallFont).stringWidth(s) + th.scaled(18);
        return Math.min(b.width, tree.getWidth() - b.x - taken);
    }

    private static boolean dropsOn(JTree tree, TreePath path) {
        JTree.DropLocation d = tree.getDropLocation();
        return d != null && d.getChildIndex() == -1 && path.equals(d.getPath());
    }

    private static final Stroke[] ARROW = {new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND),
        new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)};

    private static void arrow(Graphics2D g, Theme th, int cx, int cy, boolean open, Color c) {
        int r = th.scaled(3);
        Object aa = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        Stroke s = g.getStroke();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setStroke(ARROW[th.scale > 1.2f ? 1 : 0]);
        g.setColor(c);
        if (open) {
            g.drawPolyline(new int[] {cx - r - 1, cx, cx + r + 1}, new int[] {cy - r / 2 - 1, cy + r / 2 + 1, cy - r / 2 - 1}, 3);
        } else {
            g.drawPolyline(new int[] {cx - r / 2 - 1, cx + r / 2 + 1, cx - r / 2 - 1}, new int[] {cy - r - 1, cy, cy + r + 1}, 3);
        }
        g.setStroke(s);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, aa == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : aa);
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
