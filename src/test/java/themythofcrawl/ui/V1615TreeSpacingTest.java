package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.TreeSpacing;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: rows are as high as their kind says, in all three spacings; the columns stay in line. */
class V1615TreeSpacingTest {
    @Test
    void heightsByKindOfRow() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            for (TreeSpacing sp : TreeSpacing.values()) {
                s.set(c -> c.treeSpacing = sp.name());
                TreeSite.onEdt(() -> {
                    s.build();
                    rows(s, sp);
                    int[] before = heights(s);
                    s.tree.updateUI();          // a new look and feel puts its own renderer sizes and indents back
                    s.tree.remeasure();
                    s.size();
                    rows(s, sp);
                    assertEquals(Arrays.toString(before), Arrays.toString(heights(s)), "same after the look and feel changed");
                });
            }
        }
    }

    private static int[] heights(TreeSite s) {
        int[] h = new int[s.tree.getRowCount()];
        for (int r = 0; r < h.length; r++) {
            h[r] = s.tree.getRowBounds(r).height;
        }
        return h;
    }

    private static void rows(TreeSite s, TreeSpacing sp) {
        Theme th = s.th();
        int y = s.tree.getInsets().top;
        int x = -1;
        for (int r = 0; r < s.tree.getRowCount(); r++) {
            Node n = s.node(r);
            TreeSpacing.Row kind = switch (n.kind) {
                case ROOT -> TreeSpacing.Row.ROOT;
                case FOLDER -> n.firstLevel() == 1 ? TreeSpacing.Row.TOP : n.firstLevel() == 2 ? TreeSpacing.Row.CLUSTER : TreeSpacing.Row.BRANCH;
                default -> TreeSpacing.Row.ITEM;
            };
            int gap = sp.gap(kind) == 0 ? 0 : th.scaled(sp.gap(kind));
            assertEquals(th.scaled(sp.height(kind)) + gap, s.tree.getRowBounds(r).height, sp + " " + n.label);
            assertEquals(y, s.tree.getRowBounds(r).y, "no holes, no overlap");
            y += s.tree.getRowBounds(r).height;
            if (n.kind == Node.Kind.GROUP) {
                int col = TreeColumns.nodeX(s.tree, n.getLevel());
                assertEquals(col, s.tree.getRowBounds(r).x, "content starts at the indentation of its level");
                x = Math.max(x, col);
            }
        }
        assertTrue(x > 0);
    }

    @Test
    void widerIsWiderAndBranchesStandOutFromApis() {
        for (TreeSpacing.Row row : TreeSpacing.Row.values()) {
            assertTrue(TreeSpacing.COMPACT.height(row) < TreeSpacing.NORMAL.height(row));
            assertTrue(TreeSpacing.NORMAL.height(row) < TreeSpacing.WIDE.height(row));
        }
        for (TreeSpacing sp : TreeSpacing.values()) {
            assertTrue(sp.height(TreeSpacing.Row.CLUSTER) > sp.height(TreeSpacing.Row.BRANCH));
            assertTrue(sp.height(TreeSpacing.Row.BRANCH) > sp.height(TreeSpacing.Row.ITEM));
            assertTrue(sp.gap(TreeSpacing.Row.CLUSTER) > sp.gap(TreeSpacing.Row.BRANCH));
            assertEquals(0, sp.gap(TreeSpacing.Row.ITEM));
        }
        assertEquals(TreeSpacing.NORMAL, TreeSpacing.of("something old"));
        assertEquals(TreeSpacing.NORMAL, TreeSpacing.of(null));
    }

    @Test
    void theChoiceIsKeptWithTheOtherSettings() {
        try (TreeSite s = new TreeSite()) {
            s.set(c -> {
                c.treeSpacing = "WIDE";
                c.treeClusterLevel = 3;
                c.treeWorkMode = "HIDE";
                c.treeChains = false;
                c.treeApiRow = true;
            });
            themythofcrawl.core.Config back = themythofcrawl.core.Config.fromMap(s.e.config().toMap());
            assertEquals("WIDE", back.treeSpacing);
            assertEquals(3, back.treeClusterLevel);
            assertEquals("HIDE", back.treeWorkMode);
            assertEquals(false, back.treeChains);
            assertEquals(true, back.treeApiRow);
        }
    }
}
