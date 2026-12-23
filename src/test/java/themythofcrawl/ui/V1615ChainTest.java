package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.tree.TreePath;

import org.junit.jupiter.api.Test;

import themythofcrawl.model.ApiGroup;

/** V_16.15: branches that hold nothing but one other branch share its row ("A > B > C"); the data does not change. */
class V1615ChainTest {
    @Test
    void onlyBranchesWithoutAnythingOfTheirOwnShareARow() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            List<String> before = s.e.groups().stream().map(ApiGroup::branch).toList();
            TreeSite.onEdt(() -> {
                s.build();
                Node top = s.row("Toppage");
                assertEquals(List.of("Toppage > menu|Toppage > menu > button \"Search\"", "Toppage > Users", "Toppage > Orders",
                        "Toppage > Cart|Toppage > Cart > Button|Toppage > Cart > Button > Pay"), TreeSite.names(top));
                assertEquals(List.of("GROUP", "Toppage > Users > Edit",
                        "Toppage > Users > Detail|Toppage > Users > Detail > Tab|Toppage > Users > Detail > Tab > Save"),
                        TreeSite.names(s.row("Toppage > Users")), "own APIs directly below the branch, then the sub-branches");
                assertEquals(List.of("GROUP", "Toppage > Orders > List"), TreeSite.names(s.row("Toppage > Orders")));
                assertEquals(List.of("GROUP", "Toppage > Orders > List > Row"), TreeSite.names(s.row("Toppage > Orders > List")),
                        "one sub-branch and an API of its own: two rows");
                assertEquals(List.of("GROUP", "Admin > Settings|Admin > Settings > Roles"), TreeSite.names(s.row("Admin")));
                assertSame(s.row("Toppage > Cart"), s.row("Toppage > Cart > Button > Pay"), "every name of the row leads to it");
                // a top branch always has a row of its own, it carries the frame
                assertEquals(1, top.chain().size());
            });
            assertEquals(before, s.e.groups().stream().map(ApiGroup::branch).toList(), "paths of the data are the same");
        }
    }

    @Test
    void anApiInTheMiddleSplitsTheRowAndTheSelectionStays() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                Node pay = s.row("Toppage > Cart > Button > Pay");
                s.pick(pay);
                pay.pickPart("Toppage > Cart > Button");
                assertEquals(List.of("Toppage > Cart > Button"), s.bt.selectedBranches());
            });
            s.api("Toppage > Cart > Button", "GET", "/api/cart/button");
            TreeSite.onEdt(() -> {
                s.bt.rebuild(false);
                assertEquals(List.of("Toppage > Cart|Toppage > Cart > Button"),
                        TreeSite.names(s.row("Toppage")).stream().filter(x -> x.contains("Cart")).toList());
                assertEquals(List.of("GROUP", "Toppage > Cart > Button > Pay"), TreeSite.names(s.row("Toppage > Cart")));
                assertEquals(List.of("Toppage > Cart > Button"), s.bt.selectedBranches(), "still the branch the user had picked");
                assertTrue(s.tree.isExpanded(new TreePath(s.row("Toppage > Cart").getPath())));
            });
        }
    }

    @Test
    void closedStaysClosedWhenTheRowChanges() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                s.tree.collapsePath(new TreePath(s.row("Toppage > Cart").getPath()));
                s.bt.rebuild(false);
                assertTrue(!s.tree.isExpanded(new TreePath(s.row("Toppage > Cart").getPath())));
                s.tree.expandPath(new TreePath(s.row("Toppage > Cart").getPath()));
                s.bt.rebuild(false);
                assertTrue(s.tree.isExpanded(new TreePath(s.row("Toppage > Cart").getPath())));
            });
        }
    }

    @Test
    void everyNameOnTheRowCanBeClicked() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.build();
                s.paint();
                Node n = s.row("Toppage > Users > Detail > Tab > Save");
                Rectangle b = s.bounds(n);
                int y = b.y + b.height - 8;
                List<String> met = new ArrayList<>();
                List<Integer> at = new ArrayList<>();
                for (int x = b.x; x < b.x + b.width; x++) {
                    String part = s.bt.partAt(x, y);
                    if (part != null && !met.contains(part)) {
                        met.add(part);
                        at.add(x + 2);
                    }
                }
                assertEquals(n.chain(), met, "all three names, from left to right");
                assertNull(s.bt.partAt(5, 5));
                if (java.awt.GraphicsEnvironment.isHeadless()) {
                    return;   // Swing's mouse code needs a screen
                }
                List<String> events = new ArrayList<>();
                s.tree.addTreeSelectionListener(ev -> events.add(String.join(",", s.bt.selectedBranches())));
                for (int i = 0; i < 3; i++) {
                    click(s, at.get(i), y);
                    assertEquals(List.of(n.chain().get(i)), s.bt.selectedBranches());
                }
                assertEquals(n.chain(), events, "the page hears about each of them");
                click(s, b.x + b.width - 2, y);
                assertEquals(List.of("Toppage > Users > Detail > Tab > Save"), s.bt.selectedBranches(), "anywhere else = the branch itself");
                s.pick(s.row("Admin"));
                assertEquals(List.of("Admin"), s.bt.selectedBranches());
            });
        }
    }

    private static void click(TreeSite s, int x, int y) {
        long t = System.currentTimeMillis();
        s.tree.dispatchEvent(new MouseEvent(s.tree, MouseEvent.MOUSE_PRESSED, t, InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
        s.tree.dispatchEvent(new MouseEvent(s.tree, MouseEvent.MOUSE_RELEASED, t, 0, x, y, 1, false, MouseEvent.BUTTON1));
    }

    @Test
    void canBeSwitchedOff() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            s.set(c -> c.treeChains = false);
            TreeSite.onEdt(() -> {
                s.build();
                assertEquals(List.of("Toppage > menu", "Toppage > Users", "Toppage > Orders", "Toppage > Cart"), TreeSite.names(s.row("Toppage")));
                assertEquals(List.of("Toppage > Cart > Button"), TreeSite.names(s.row("Toppage > Cart")));
            });
        }
    }
}
