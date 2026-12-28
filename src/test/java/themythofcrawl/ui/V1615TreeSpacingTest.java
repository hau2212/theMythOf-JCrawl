package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.TreeSpacing;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: rows are as high as the setting says, in all spacings and both shapes of the tree; the columns stay in line. */
class V1615TreeSpacingTest {
    @Test
    void heightsAreWhatTheSettingSays() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            for (TreeSpacing sp : TreeSpacing.values()) {
                s.set(c -> {
                    c.treeSpacing = sp.name();
                    c.treeRow = 37;
                    c.treeIndent = 21;
                    c.treeGap = 14;
                });
                TreeSpacing.Size size = sp == TreeSpacing.CUSTOM ? new TreeSpacing.Size(37, 21, 14) : sp.size;
                assertEquals(size, s.e.config().treeSize());
                for (boolean page : new boolean[] {false, true}) {
                    TreeSite.onEdt(() -> {
                        if (page) {
                            s.page();
                        } else {
                            s.build();
                        }
                        rows(s, size, sp + (page ? " page" : " list"));
                        int[] before = heights(s);
                        s.tree.updateUI();          // a new look and feel puts its own renderer sizes and indents back
                        s.tree.remeasure();
                        s.size();
                        rows(s, size, sp + " again");
                        assertEquals(Arrays.toString(before), Arrays.toString(heights(s)), "same after the look and feel changed");
                    });
                }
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

    private static void rows(TreeSite s, TreeSpacing.Size size, String at) {
        Theme th = s.th();
        int y = s.tree.getInsets().top;
        for (int r = 0; r < s.tree.getRowCount(); r++) {
            Node n = s.node(r);
            Rectangle b = s.tree.getRowBounds(r);
            boolean head = s.bt.look().heading(n);
            int gap = head && r > 0 ? th.scaled(size.gap()) : 0;
            assertEquals(gap, s.bt.look().gap(th, n), at + " " + n.label);
            assertEquals(gap + th.scaled(size.row() + (head ? HeadPaint.MORE : 0)), b.height, at + " " + n.label);
            assertEquals(y, b.y, "no holes, no overlap");
            y += b.height;
            assertEquals(TreeColumns.nodeX(s.tree, n.getLevel()), b.x, "content starts at the indentation of its level");
            if (!s.bt.look().sections() && n.getLevel() > 1) {
                assertEquals(s.bounds((Node) n.getParent()).x + th.scaled(size.indent()), b.x, at + " " + n.label);
            }
        }
    }

    @Test
    void widerIsWiderAndNothingIsOutOfItsLimits() {
        TreeSpacing.Size a = TreeSpacing.COMPACT.size, b = TreeSpacing.NORMAL.size, c = TreeSpacing.WIDE.size;
        assertTrue(a.row() < b.row() && b.row() < c.row());
        assertTrue(a.indent() < b.indent() && b.indent() < c.indent());
        assertTrue(a.gap() < b.gap() && b.gap() < c.gap());
        assertEquals(new TreeSpacing.Size(TreeSpacing.ROW_LEAST, TreeSpacing.INDENT_LEAST, TreeSpacing.GAP_LEAST), new TreeSpacing.Size(-5, 0, 0));
        assertEquals(new TreeSpacing.Size(TreeSpacing.ROW_MOST, TreeSpacing.INDENT_MOST, TreeSpacing.GAP_MOST), new TreeSpacing.Size(900, 900, 900));
        assertEquals(TreeSpacing.WIDE, c.preset());
        assertEquals(TreeSpacing.CUSTOM, new TreeSpacing.Size(33, 24, 8).preset());
        assertEquals(TreeSpacing.NORMAL, TreeSpacing.of("something old"));
        assertEquals(TreeSpacing.NORMAL, TreeSpacing.of(null));
    }

    @Test
    void theChoiceIsKeptWithTheOtherSettings() {
        try (TreeSite s = new TreeSite()) {
            s.set(c -> {
                c.treeSpacing = "WIDE";
                c.treeClusterLevel = 3;
                c.treeWorkMode = "NONE";
                c.treeChains = false;
                c.treeApiRow = true;
                c.treeRow = 41;
                c.treeIndent = 13;
                c.treeGap = 19;
                c.treeIcons = "WORD";
                c.treeStatics = !c.treeStatics;
                c.treeChips = !c.treeChips;
            });
            themythofcrawl.core.Config back = themythofcrawl.core.Config.fromMap(s.e.config().toMap());
            assertEquals("WIDE", back.treeSpacing);
            assertEquals(3, back.treeClusterLevel);
            assertEquals("NONE", back.treeWorkMode);
            back.treeWorkMode = "HIDE";          // of an older version
            assertEquals("DIM", themythofcrawl.core.Config.fromMap(back.toMap()).treeWorkMode);
            assertEquals(false, back.treeChains);
            assertEquals(true, back.treeApiRow);
            assertEquals(List.of(41, 13, 19), List.of(back.treeRow, back.treeIndent, back.treeGap));
            assertEquals("WORD", back.treeIcons);
            assertEquals(!new themythofcrawl.core.Config().treeStatics, back.treeStatics);
            assertEquals(false, back.treeChips);
        }
    }
}
