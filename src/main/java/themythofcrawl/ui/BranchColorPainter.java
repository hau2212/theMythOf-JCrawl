package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import javax.swing.tree.TreePath;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchColors;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_12.8 "Màu nhánh": every branch gets one colour (its icon colour, a palette colour per big branch, or the one
 * the user picked). Every row of the branch shows it as a strip on the tree's left edge and (style
 * "Dải màu + nền nhạt") a light tint of the whole row, so a long tree reads as blocks instead of one grey list.
 * V_12.9: nothing is drawn inside the indentation (it collided with the expand arrows in Burp's own theme).
 * Theme tokens keep it readable on light and dark Burp themes.
 */
final class BranchColorPainter implements ThemedTree.RowDecorator {
    private final Engine engine;
    /** Palette colours of the big branches, per parent node (nodes are rebuilt with the tree, so this stays fresh). */
    private final Map<Node, Map<String, String>> topColours = new WeakHashMap<>();

    BranchColorPainter(Engine engine) {
        this.engine = engine;
    }

    /** V_15.12: how strongly a row is tinted: the branch row itself, a sub-branch row, an API / role row inside it. */
    static final double BRANCH_ROW = 0.20;
    static final double SUB_BRANCH_ROW = 0.13;
    static final double CHILD_ROW = 0.075;
    static final double EDGE = 0.55;

    @Override
    public void paintRow(Graphics2D g, ThemedTree tree, int row, TreePath path, Rectangle b) {
        Config c = engine.config();
        BranchColors.Style style = BranchColors.Style.of(c.treeColorStyle);
        if (style == BranchColors.Style.OFF) {
            return;
        }
        Object[] nodes = path.getPath();
        int at = colouredIndex(path, BranchColors.Source.of(c.treeColorSource), tree);
        if (at < 0) {
            return;
        }
        Theme.Token tok = tokenAt;
        Color bg = tree.getBackground();
        boolean last = at == nodes.length - 1;
        boolean folderRow = nodes[nodes.length - 1] instanceof Node n && (n.kind == Node.Kind.FOLDER || n.kind == Node.Kind.APIS);
        // V_15.12: the colour runs across the whole row (every column), strong on the branch row, light on its APIs
        if (style == BranchColors.Style.RAIL_TINT) {
            double k = last ? BRANCH_ROW : folderRow ? SUB_BRANCH_ROW : CHILD_ROW;
            g.setColor(Theme.mix(bg, tok.base(), k));
            g.fillRect(0, b.y, tree.getWidth(), b.height);
            if (last) {
                g.setColor(Theme.mix(bg, tok.base(), EDGE));
                g.fillRect(0, b.y, tree.getWidth(), 1);
            }
        }
        g.setColor(tok.base());
        g.fillRect(0, b.y, stripWidth(tree), b.height);
    }

    private Theme.Token tokenAt;

    /** Index in the path of the node that gives this row its colour (and sets {@link #tokenAt}); -1 = none. EDT only. */
    private int colouredIndex(TreePath path, BranchColors.Source source, ThemedTree tree) {
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        Object[] nodes = path.getPath();
        for (int i = nodes.length - 1; i >= 0; i--) {
            if (!(nodes[i] instanceof Node n) || n.kind != Node.Kind.FOLDER || !(n.payload instanceof String p)) {
                continue;
            }
            String key = BranchColors.ownColor(p, source, engine::explicitBranchColor, engine::iconColorKey,
                    q -> topColor(n, q));
            if (key != null) {
                tokenAt = token(th, key, n.depth);
                return i;
            }
        }
        tokenAt = null;
        return -1;
    }

    /** Width of the colour strip on the tree's left edge (fits in the margin before the first expand arrow). */
    static int stripWidth(ThemedTree tree) {
        return Math.max(4, Theme.of(tree.getBackground(), tree.getForeground()).scaled(5));
    }

    /** The colour of a row: its own branch's, else the nearest coloured parent branch's; null = none. */
    Theme.Token rowColor(TreePath path, BranchColors.Source source, ThemedTree tree) {
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        Object[] nodes = path.getPath();
        for (int i = nodes.length - 1; i >= 0; i--) {
            if (!(nodes[i] instanceof Node n) || n.kind != Node.Kind.FOLDER || !(n.payload instanceof String p)) {
                continue;
            }
            String key = BranchColors.ownColor(p, source, engine::explicitBranchColor, engine::iconColorKey,
                    q -> topColor(n, q));
            if (key != null) {
                return token(th, key, n.depth);
            }
        }
        return null;
    }

    private String topColor(Node n, String path) {
        Node parent = n.getParent() instanceof Node pn ? pn : null;
        if (parent == null) {
            return BranchColors.assignPalette(List.of(path)).get(Hierarchy.key(path));
        }
        Map<String, String> m = topColours.get(parent);
        String key = Hierarchy.key(path);
        if (m == null || !m.containsKey(key)) {
            List<String> siblings = new ArrayList<>();
            for (int i = 0; i < parent.getChildCount(); i++) {
                if (parent.getChildAt(i) instanceof Node s && s.kind == Node.Kind.FOLDER && s.payload instanceof String sp) {
                    siblings.add(sp);
                }
            }
            if (!siblings.contains(path)) {
                siblings.add(path);
            }
            m = BranchColors.assignPalette(siblings);
            topColours.put(parent, m);
        }
        return m.get(key);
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
