package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.BranchColors;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: every top branch has one thick frame on top and on the left, unbroken down to its last row. */
class V1615TopFrameTest {
    @Test
    void theFrameIsUnbrokenAndHasAColourOfItsOwn() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            for (boolean picked : new boolean[] {false, true}) {
                TreeSite.onEdt(() -> {
                    s.build();
                    if (picked) {
                        s.pick(s.api("/api/orders"));   // a picked row does not cut the frame of the branches it is in
                    }
                    Theme th = s.th();
                    BufferedImage img = s.paint();
                    int frame = TreeSite.rgb(th.frame);
                    for (String name : new String[] {"Toppage", "Admin"}) {
                        Node top = s.row(name);
                        int first = s.rowNo(top);
                        int last = first;
                        while (last + 1 < s.tree.getRowCount() && s.node(last + 1).isNodeAncestor(top)) {
                            last++;
                        }
                        assertTrue(last > first);
                        int x = BranchColorPainter.laneX(s.tree, th, 1);
                        int y0 = s.tree.getRowBounds(first).y + s.bt.look().gap(th, top);
                        Rectangle end = s.tree.getRowBounds(last);
                        for (int y = y0; y < end.y + end.height; y++) {
                            for (int dx = 0; dx < th.scaled(BranchColorPainter.FRAME_LEFT); dx++) {
                                assertEquals(frame, img.getRGB(x + dx, y) & 0xffffff, name + ": left side at y=" + y + ", picked=" + picked);
                            }
                        }
                        for (int px = x; px < img.getWidth(); px++) {
                            for (int dy = 0; dy < th.scaled(BranchColorPainter.FRAME_TOP); dy++) {
                                assertEquals(frame, img.getRGB(px, y0 + dy) & 0xffffff, name + ": top side at x=" + px);
                            }
                        }
                        assertEquals(TreeSite.rgb(th.bg), img.getRGB(x + 2, y0 - 2) & 0xffffff, name + ": a gap above the frame");
                    }
                    for (String c : BranchColors.CLUSTER_PALETTE) {
                        assertNotEquals(th.frame, BranchColorPainter.token(th, c, 2).base(), "the frame looks like no cluster");
                    }
                });
            }
        }
    }
}
