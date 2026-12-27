package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import themythofcrawl.ui.theme.Theme;

/** V_16.15 had a frame around a top branch. V_16.23: a heading has room above it and is as wide as the page, also beside a picked row. */
class V1615TopFrameTest {
    @Test
    void aHeadingIsOneBandFromEdgeToEdge() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            for (boolean picked : new boolean[] {false, true}) {
                TreeSite.onEdt(() -> {
                    s.page();
                    if (picked) {
                        s.pick(s.api("/api/orders"));   // a picked row does not cut the band of the headings around it
                    }
                    Theme th = s.th();
                    BufferedImage img = s.paint();
                    for (int r = 0; r < s.tree.getRowCount(); r++) {
                        Node n = s.node(r);
                        Rectangle b = s.tree.getRowBounds(r);
                        int gap = s.bt.look().gap(th, n);
                        if (n.kind != Node.Kind.FOLDER) {
                            assertEquals(0, gap, "rows of APIs lie close together");
                            continue;
                        }
                        assertEquals(r == 0 ? 0 : th.scaled(s.e.config().treeSize().gap()), gap, n.label);
                        int band = TreeSite.rgb(s.bt.look().tint(th, n, false)), y = b.y + gap + 2;
                        for (int x = th.scaled(BranchColorPainter.STRIP); x < img.getWidth(); x++) {
                            assertEquals(band, img.getRGB(x, y) & 0xffffff, n.label + ": a hole at x=" + x + ", picked=" + picked);
                        }
                        if (gap > 0) {
                            assertEquals(TreeSite.rgb(th.bg), img.getRGB(2, b.y + gap / 2) & 0xffffff, n.label + ": air above the heading");
                        }
                        assertTrue(b.height - gap > s.bounds(s.api("/api/orders")).height, "taller than a row");
                    }
                    if (picked) {
                        int row = s.rowNo(s.api("/api/orders"));
                        assertEquals(TreeSite.rgb(th.rowPick), s.ground(img, row));
                        assertNotEquals(TreeSite.rgb(th.bg), s.strip(img, row), "the whole row is painted, not only its words");
                    }
                });
            }
        }
    }
}
