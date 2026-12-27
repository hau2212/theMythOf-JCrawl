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

/** V_16.15: colours per feature cluster, white API rows. V_16.23: no stripes; a level is a step to the right, a branch a heading. */
class V1615TreeLanesTest {
    private static void everyLook(TreeSite s, Runnable build, java.util.function.Consumer<String> check) throws Exception {
        for (float scale : new float[] {1f, 1.15f, 1.4f, 0.9f}) {
            for (Color[] look : new Color[][] {{Color.WHITE, new Color(30, 30, 30)}, {new Color(43, 45, 48), new Color(223, 225, 229)}}) {
                TreeSite.onEdt(() -> {
                    Theme.setFontScaleMultiplier(scale);
                    try {
                        build.run();
                        s.tree.setBackground(look[0]);
                        s.tree.setForeground(look[1]);
                        s.tree.remeasure();
                        s.size();
                        check.accept("scale " + scale + (s.th().dark ? " dark" : " light"));
                    } finally {
                        Theme.setFontScaleMultiplier(1f);
                    }
                });
            }
        }
    }

    @Test
    void aBranchIsOneStepToTheRightOfTheOneItIsIn() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            everyLook(s, s::build, at -> {
                Theme th = s.th();
                BufferedImage img = s.paint();
                int bg = TreeSite.rgb(th.bg), step = th.scaled(s.e.config().treeSize().indent());
                for (int r = 0; r < s.tree.getRowCount(); r++) {
                    Node n = s.node(r);
                    Rectangle b = s.tree.getRowBounds(r);
                    String what = at + ", row " + r + " " + n.label;
                    if (n.getLevel() > 1) {
                        assertEquals(s.bounds((Node) n.getParent()).x + step, b.x, what);
                    }
                    // left of the arrow there is nothing but the ground: no stripe, no line
                    int arrow = b.x - s.bt.look().arrowBack(th) - th.scaled(5);
                    for (int x = 0; x < arrow; x++) {
                        for (int y = b.y; y < b.y + b.height; y++) {
                            assertEquals(bg, img.getRGB(x, y) & 0xffffff, what + ": something at " + x + "," + y);
                        }
                    }
                    assertEquals(bg, s.ground(img, r), what + ": no band");
                }
            });
        }
    }

    @Test
    void aBranchIsAHeadingAndItsApisLieFlatBelowIt() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            everyLook(s, s::page, at -> {
                Theme th = s.th();
                BufferedImage img = s.paint();
                int bg = TreeSite.rgb(th.bg), apis = 0, heads = 0, x = s.tree.getRowBounds(0).x;
                for (int r = 0; r < s.tree.getRowCount(); r++) {
                    Node n = s.node(r);
                    String what = at + ", row " + r + " " + n.label;
                    assertEquals(x, s.tree.getRowBounds(r).x, what + ": all start at the same place");
                    if (n.kind == Node.Kind.FOLDER) {
                        heads++;
                        assertEquals(TreeSite.rgb(s.bt.look().iconToken(th, (String) n.payload).base()), s.strip(img, r), what + ": the colour of its cluster");
                        assertEquals(TreeSite.rgb(s.bt.look().tint(th, n, false)), s.ground(img, r), what + ": the band to the edge");
                        assertNotEquals(bg, s.ground(img, r), what);
                        assertEquals(n.payload, String.join(Hierarchy.SEP, n.way), what + ": the whole way is written");
                    } else {
                        apis++;
                        assertEquals(bg, s.strip(img, r), what + ": white");
                        assertEquals(bg, s.ground(img, r), what + ": white, no band");
                    }
                }
                assertEquals(9, apis, at);
                assertEquals(9, heads, at + ": a branch without an API of its own has no heading");
            });
        }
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
                assertEquals(own, look.iconToken(th, "Toppage > Orders > List"));
                assertEquals(own, look.tokenOf(th, "Toppage > Orders > List > Row"), "the table shows the same colour");
                assertEquals(own, look.tokenOf(th, "Toppage > Orders > List"));
                assertNotEquals(own, look.tokenOf(th, "Toppage > Orders"));
                assertEquals(th.slate, look.tokenOf(th, "Toppage > Cart > Button > Pay"), "'Không tô': grey, no colour of its own");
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
                Theme.Token users = s.bt.look().iconToken(th, "Toppage > Users"), orders = s.bt.look().iconToken(th, "Toppage > Orders");
                assertNotEquals(users, orders);
                s.bt.setFocus("Toppage > Orders", true);
                assertEquals(orders, s.bt.look().iconToken(th, "Toppage > Orders"), "only one branch shown: same colour");
            });
            Set<String> tones = new HashSet<>();
            TreeSite.onEdt(() -> {
                for (String style : List.of("RAIL_TINT", "RAIL", "OFF")) {
                    s.set(c -> c.treeColorStyle = style);
                    s.page();
                    BufferedImage img = s.paint();
                    int head = s.rowNo(s.row("Toppage > Orders"));
                    tones.add(s.strip(img, head) + " " + s.ground(img, head));
                    assertNotEquals(TreeSite.rgb(Color.WHITE), s.ground(img, head), style + ": a heading is a heading in every style");
                }
            });
            assertEquals(3, tones.size());
        }
    }
}
