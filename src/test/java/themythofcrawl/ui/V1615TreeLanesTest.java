package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.BranchColors;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.ui.theme.Theme;

/** V_16.15: one vertical lane per branch above a row, colours per feature cluster, white API rows. */
class V1615TreeLanesTest {
    @Test
    void aRowHasOneLanePerBranchItIsIn() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            for (float scale : new float[] {1f, 1.15f, 1.4f, 0.9f}) {
                for (Color[] look : new Color[][] {{Color.WHITE, new Color(30, 30, 30)}, {new Color(43, 45, 48), new Color(223, 225, 229)}}) {
                    TreeSite.onEdt(() -> {
                        Theme.setFontScaleMultiplier(scale);
                        try {
                            s.build();
                            s.tree.setBackground(look[0]);
                            s.tree.setForeground(look[1]);
                            s.tree.remeasure();
                            s.size();
                            check(s, "scale " + scale + (s.th().dark ? " dark" : " light"));
                        } finally {
                            Theme.setFontScaleMultiplier(1f);
                        }
                    });
                }
            }
        }
    }

    private static void check(TreeSite s, String at) {
        Theme th = s.th();
        BufferedImage img = s.paint();
        int bg = TreeSite.rgb(th.bg);
        int apis = 0;
        for (int r = 1; r < s.tree.getRowCount(); r++) {
            Node n = s.node(r);
            int level = n.getLevel();
            String what = at + ", row " + r + " " + n.label;
            for (int i = 1; i < level; i++) {
                Node branch = (Node) n.getPath()[i];
                assertEquals(TreeSite.rgb(s.bt.look().lane(th, branch)), s.lane(img, r, i), what + ": lane " + i);
                assertNotEquals(bg, s.lane(img, r, i), what);
            }
            Rectangle b = s.tree.getRowBounds(r);
            if (n.kind == Node.Kind.FOLDER) {
                assertEquals(TreeSite.rgb(s.bt.look().lane(th, n)), s.lane(img, r, level), what + ": its own lane");
                assertEquals(TreeSite.rgb(s.bt.look().tint(th, n, false)), img.getRGB(img.getWidth() - 3, b.y + b.height - 4) & 0xffffff, what + ": tinted to the end");
            } else {
                apis++;
                assertEquals(bg, s.lane(img, r, level), what + ": no lane of its own");
                assertEquals(bg, img.getRGB(img.getWidth() - 3, b.y + b.height / 2) & 0xffffff, what + ": white, no band");
            }
            // nothing coloured where the arrow is drawn, next to the lanes
            int arrow = b.x - BranchColorPainter.lanes(th).arrowToCell() + 1 - th.scaled(4);
            for (int i = 1; i <= level; i++) {
                int right = BranchColorPainter.laneX(s.tree, th, i) + th.scaled(BranchColorPainter.FRAME_LEFT);
                assertTrue(right <= arrow, what + ": lane " + i + " ends at " + right + ", arrow at " + arrow);
            }
        }
        assertEquals(9, apis, at);
    }

    @Test
    void clustersGetColoursThatMeanNothingElse() throws Exception {
        // orange = sent to the site, amber = waiting, red = error: never a colour for a branch by itself
        Set<String> meaning = Set.of("critical", "warning", "danger", "orange", "amber", "red", "yellow", "rose");
        for (String c : BranchColors.CLUSTER_PALETTE) {
            assertFalse(meaning.contains(c), c);
        }
        List<String> paths = new ArrayList<>();
        for (int top = 0; top < 4; top++) {
            for (int i = 0; i < 40; i++) {
                paths.add("Top " + top + " > Cụm " + i + " > Con");
            }
        }
        Map<String, String> colours = BranchColors.clusterColors(paths, 2);
        for (int top = 0; top < 4; top++) {
            for (int i = 1; i < 40; i++) {
                String now = colours.get(Hierarchy.key("Top " + top + " > Cụm " + i));
                assertTrue(BranchColors.CLUSTER_PALETTE.contains(now));
                assertNotEquals(colours.get(Hierarchy.key("Top " + top + " > Cụm " + (i - 1))), now, "two clusters next to each other differ");
            }
        }
    }

    @Test
    void aPickedColourWinsAndIsInheritedAndNoneSwitchesOff() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            s.e.setBranchColor("Toppage > Orders > List", "#a1206b");
            s.e.setBranchColor("Toppage > Cart", BranchColors.NONE);
            TreeSite.onEdt(() -> {
                s.build();
                Theme th = s.th();
                BranchColorPainter look = s.bt.look();
                Theme.Token own = BranchColorPainter.token(th, "#a1206b", 1);
                assertEquals(own.base(), look.lane(th, s.row("Toppage > Orders > List")));
                assertEquals(own, look.tokenOf(th, "Toppage > Orders > List > Row"), "the table shows the same colour");
                assertEquals(own, look.tokenOf(th, "Toppage > Orders > List"));
                assertNotEquals(own, look.tokenOf(th, "Toppage > Orders"));
                assertEquals(Theme.mix(th.bg, th.frame, BranchColorPainter.SOFT_LANE), look.lane(th, s.row("Toppage > Cart > Button > Pay")),
                        "'Không tô': no colour of its own, the slate of the frame");
                assertEquals(th.slate, look.tokenOf(th, "Toppage > Cart > Button > Pay"));
                assertEquals(look.tokenOf(th, "Toppage > Users"), look.tokenOf(th, "Toppage > Users > Detail > Tab > Save"));
            });
        }
    }

    @Test
    void colourDoesNotDependOnWhatIsShownNow() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                Theme th = s.th();
                Color users = s.bt.look().lane(th, s.row("Toppage > Users"));
                Color orders = s.bt.look().lane(th, s.row("Toppage > Orders"));
                assertNotEquals(users, orders);
                s.bt.setFocus("Toppage > Orders", true);
                assertEquals(orders, s.bt.look().lane(th, s.row("Toppage > Orders")), "only one branch shown: same colour");
            });
            Set<String> tones = new HashSet<>();
            TreeSite.onEdt(() -> {
                s.bt.clearFocus();
                for (String style : List.of("RAIL_TINT", "RAIL", "OFF")) {
                    s.set(c -> c.treeColorStyle = style);
                    s.bt.rebuild(false);
                    s.size();
                    BufferedImage img = s.paint();
                    Rectangle b = s.bounds(s.row("Toppage > Orders"));
                    tones.add(style + (img.getRGB(img.getWidth() - 3, b.y + b.height - 4) & 0xffffff));
                    assertNotEquals(TreeSite.rgb(Color.WHITE), s.lane(img, s.rowNo(s.row("Toppage > Orders")), 2), style + ": the lane is there in every style");
                }
            });
            assertEquals(3, tones.size());
        }
    }
}
