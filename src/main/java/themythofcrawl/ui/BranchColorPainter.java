package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.TreePath;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchColors;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_12.8 "Màu nhánh": every branch gets one colour (its icon colour, a palette colour per big branch, or the one
 * the user picked). A coloured rail runs down from the branch's icon along everything inside it, and (style
 * "Dải màu + nền nhạt") the rows of the branch get a light tint of the same colour, so a long tree reads as
 * blocks instead of one grey list. Theme tokens keep it readable on light and dark Burp themes.
 */
final class BranchColorPainter implements ThemedTree.RowDecorator {
    private final Engine engine;
    /** Palette colours of the big branches, per parent node (nodes are rebuilt with the tree, so this stays fresh). */
    private final Map<Node, Map<String, String>> topColours = new WeakHashMap<>();

    BranchColorPainter(Engine engine) {
        this.engine = engine;
    }

    @Override
    public void paintRow(Graphics2D g, ThemedTree tree, int row, TreePath path, Rectangle b) {
        Config c = engine.config();
        BranchColors.Style style = BranchColors.Style.of(c.treeColorStyle);
        if (style == BranchColors.Style.OFF) {
            return;
        }
        BranchColors.Source source = BranchColors.Source.of(c.treeColorSource);
        Theme th = Theme.of(tree.getBackground(), tree.getForeground());
        Object[] nodes = path.getPath();
        int level = nodes.length - 1;
        int indent = indent(tree, th);
        int railW = Math.max(2, th.scaled(3));
        int iconCenter = th.scaled(6) + th.scaled(7);

        List<int[]> rails = new ArrayList<>();
        List<Color> railColors = new ArrayList<>();
        Theme.Token tint = null;
        int tintX = -1;
        for (int i = 0; i < nodes.length; i++) {
            if (!(nodes[i] instanceof Node n) || n.kind != Node.Kind.FOLDER || !(n.payload instanceof String p)) {
                continue;
            }
            String key = BranchColors.ownColor(p, source, engine::explicitBranchColor, engine::iconColorKey,
                    q -> topColor(n, q));
            if (key == null) {
                continue;
            }
            Theme.Token tok = token(th, key, n.depth);
            int x = b.x - (level - i) * indent + iconCenter - railW / 2;
            boolean self = i == level;
            if (!self) {
                rails.add(new int[] {x, b.y, b.height});
                railColors.add(tok.base());
            } else if (tree.isExpanded(path) && n.getChildCount() > 0) {
                int top = b.y + b.height * 3 / 4;
                rails.add(new int[] {x, top, b.y + b.height - top});
                railColors.add(tok.base());
            }
            tint = tok;
            tintX = x;
        }
        if (style == BranchColors.Style.RAIL_TINT && tint != null) {
            g.setColor(Theme.mix(tree.getBackground(), tint.fill(), 0.6));
            g.fillRect(Math.max(0, tintX), b.y, Math.max(0, tree.getWidth() - tintX), b.height);
        }
        for (int i = 0; i < rails.size(); i++) {
            int[] r = rails.get(i);
            g.setColor(railColors.get(i));
            g.fillRect(r[0], r[1], railW, r[2]);
        }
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

    private static int indent(ThemedTree tree, Theme th) {
        if (tree.getUI() instanceof BasicTreeUI bui) {
            int v = bui.getLeftChildIndent() + bui.getRightChildIndent();
            if (v > 0) {
                return v;
            }
        }
        return th.scaled(20);
    }
}
