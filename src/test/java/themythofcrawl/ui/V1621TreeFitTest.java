package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import javax.swing.JScrollPane;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.TreeColumns.Col;

/** V_16.21: the tree has nothing to scroll sideways: its columns share the width that is seen, nothing is lost without a word. */
class V1621TreeFitTest {
    private static final Col[] COLS = Col.values();

    @BeforeEach
    @AfterEach
    void defaults() {
        TreeColumns.reset();
    }

    @Test
    void theColumnsAlwaysAddUpToTheRoom() {
        int least = Arrays.stream(COLS).mapToInt(c -> c.minWidth).sum();
        for (long seed = 1; seed <= 20000; seed++) {
            Random r = new Random(seed);
            int unit = 80 + r.nextInt(160);
            int[] wide = new int[COLS.length];
            for (int i = 0; i < wide.length; i++) {
                wide[i] = (COLS[i].minWidth + r.nextInt(700)) * unit / 100;
            }
            int[] was = wide.clone();
            int room = least * unit / 100 + 20 + r.nextInt(3000), first = r.nextInt(room * 45 / 100);
            TreeColumns.share(wide, room, first, unit);
            String at = "seed " + seed;
            int sum = Arrays.stream(wide).sum(), low = Arrays.stream(COLS).mapToInt(c -> c.minWidth * unit / 100).sum();
            assertTrue(wide[0] >= first, at);
            for (Col c : COLS) {
                assertTrue(wide[c.ordinal()] >= c.minWidth * unit / 100, at + " " + c);
            }
            if (room >= low - COLS[0].minWidth * unit / 100 + Math.max(first, COLS[0].minWidth * unit / 100)) {
                assertEquals(room, sum, at);
            }
            if (Arrays.stream(was).sum() <= room && was[0] >= first) {
                for (Col c : COLS) {
                    assertTrue(wide[c.ordinal()] >= was[c.ordinal()], at + ": nobody gives while there is room, " + c);
                }
            }
        }
    }

    @Test
    void theEdgeThatIsPulledFollowsTheMouse() {
        for (long seed = 1; seed <= 20000; seed++) {
            Random r = new Random(seed);
            int[] wide = new int[COLS.length];
            for (int i = 0; i < wide.length; i++) {
                wide[i] = COLS[i].minWidth + r.nextInt(300);
            }
            int[] was = wide.clone();
            int k = r.nextInt(COLS.length - 1), by = r.nextInt(400) - 200;
            TreeColumns.pull(wide, COLS[k], by, 100);
            assertEquals(Arrays.stream(was).sum(), Arrays.stream(wide).sum(), "seed " + seed);
            int moved = wide[k] - was[k];
            assertTrue(by >= 0 ? moved >= 0 && moved <= by : moved <= 0 && moved >= by, "seed " + seed + ": " + by + " gave " + moved);
            for (Col c : COLS) {
                assertTrue(wide[c.ordinal()] >= c.minWidth, "seed " + seed + " " + c);
                int edge = end(was, c.ordinal()), now = end(wide, c.ordinal());
                boolean stays = k < Col.PATH.ordinal() ? c.ordinal() < k || c.ordinal() >= Col.PATH.ordinal() : c.ordinal() < k || c == Col.VERDICT;
                assertEquals(stays ? edge : edge + moved, now, "seed " + seed + ": the edge of " + c);
            }
        }
    }

    private static int end(int[] wide, int upTo) {
        return Arrays.stream(wide, 0, upTo + 1).sum();
    }

    @Test
    void chosenWidthsComeBackInTheSameWindow() throws Exception {
        try (TreeSite s = grid(new TreeSite().shop(), 1300)) {
            TreeSite.onEdt(() -> {
                TreeColumns.Fit f = TreeColumns.fit(s.tree, s.th());
                assertEquals(1300, f.end(Col.VERDICT));
                assertTrue(f == TreeColumns.fit(s.tree, s.th()), "the same one while nothing changes");
                int[] wide = new int[COLS.length];
                Arrays.setAll(wide, i -> f.width(COLS[i]));
                TreeColumns.pull(wide, Col.TREE, -60, s.th().scaled(100));
                TreeColumns.pull(wide, Col.PATH, 40, s.th().scaled(100));
                TreeColumns.keep(wide, s.th().scaled(100));
                TreeColumns.Fit g = TreeColumns.fit(s.tree, s.th());
                for (Col c : COLS) {
                    assertTrue(Math.abs(g.width(c) - wide[c.ordinal()]) <= 4, c + ": " + g.width(c) + " for " + wide[c.ordinal()]);
                }
                assertEquals(1300, g.end(Col.VERDICT));
                s.tree.setSize(1900, s.tree.getHeight());
                assertEquals(1900, TreeColumns.fit(s.tree, s.th()).end(Col.VERDICT), "a wider window is used to its end");
            });
        }
    }

    @Test
    void nothingToScrollAndWhatFindsNoRoomIsSaidOnHover() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            ApiGroup g = s.e.groups().get(0);
            for (ApiTagCatalog.TagDef tag : s.e.tagCatalog().all()) {
                s.e.setApiTag(List.of(g), tag.id(), true);
            }
            s.api("Toppage > Orders", "GET", "/api/users");       // the same call again: "Gốc" and "#2/2"
            ApiGroup longOne = s.api("Toppage > Orders", "GET", "/api/orders/history/of/the/whole/year/with/every/line/and/all/of/its/details");
            assertNotNull(longOne);
            grid(s, 1500);
            TreeSite.onEdt(() -> {
                String all = said(s, g, 1900), some = said(s, g, 560);
                assertTrue(some != null && !some.isBlank(), "at 560 the chips do not fit: " + some);
                assertTrue(all == null || all.length() < some.length(), "less is hidden in a wide window: " + all);
                String path = said(s, longOne, 700);
                assertTrue(path != null && path.contains(longOne.shownPath()), "the full path is said: " + path);
                JScrollPane sp = MainPanel.scroll(s.tree);
                sp.setSize(700, 400);
                sp.doLayout();
                sp.getViewport().doLayout();
                assertEquals(sp.getViewport().getWidth(), s.tree.getWidth());
                assertTrue(!sp.getHorizontalScrollBar().isVisible(), "nothing to scroll sideways");
                assertTrue(sp.getPreferredSize().width < 1200, "the scroll pane does not ask for the width of the rows: " + sp.getPreferredSize());
            });
        }
    }

    /** What the row of {@code g} says on hover when the tree is that wide. */
    private static String said(TreeSite s, ApiGroup g, int wide) {
        s.tree.setSize(wide, s.tree.getHeight());
        Rectangle b = s.tree.getRowBounds(row(s, g));
        MouseEvent e = new MouseEvent(s.tree, MouseEvent.MOUSE_MOVED, 0, 0, b.x + 90, b.y + b.height / 2, 0, false);
        return s.tree.getToolTipText(e);
    }

    private static int row(TreeSite s, ApiGroup g) {
        for (int r = 0; r < s.tree.getRowCount(); r++) {
            if (s.node(r).payload == g) {
                return r;
            }
        }
        throw new AssertionError("no row for API " + g.gid());
    }

    @Test
    void chipsCanBeClickedWhereTheyAreAfterTheWindowChanged() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            ApiGroup g = s.e.groups().get(0);
            s.api("Toppage > Orders", "GET", "/api/users");
            grid(s, 900);
            TreeSite.onEdt(() -> {
                for (int wide : new int[] {900, 1300, 2200, 1100, 800, 1700}) {
                    s.tree.setSize(wide, s.tree.getHeight());
                    Rectangle b = s.tree.getRowBounds(row(s, g));
                    TreeColumns.Fit f = TreeColumns.fit(s.tree, s.th());
                    int y = b.y + b.height / 2;
                    Object[] first = null;                 // V_16.23: behind the words, which are not a chip while all is well
                    for (int x = f.start(Col.VERDICT); first == null && x < wide; x++) {
                        first = s.bt.chipAt(x, y);
                    }
                    assertNotNull(first, "the first chip of the last column at " + wide);
                    assertEquals(BranchTree.Chip.DUP, first[0], "all is well with it, so what is known about it stands first, at " + wide);
                    boolean origin = false;
                    for (int x = f.start(Col.VERDICT); x < wide; x += 3) {
                        Object[] c = s.bt.chipAt(x, y);
                        origin |= c != null && c[0] == BranchTree.Chip.DUP;
                    }
                    if (wide >= 1300) {
                        assertTrue(origin, "'Gốc' can be clicked at " + wide);
                    }
                    assertNull(s.bt.chipAt(f.start(Col.PATH) + 30, y), "no chip on the path at " + wide);
                }
            });
        }
    }

    @Test
    void theNumberOfADeepApiIsReadAndItsColumnsStayInLine() throws Exception {
        String deep = "Toppage";
        try (TreeSite s = new TreeSite().shop()) {
            for (int i = 1; i <= 11; i++) {
                deep += " > Cap " + i;
                s.api(deep, "GET", "/api/deep/" + "abcdefghijk".charAt(i - 1));
            }
            grid(s, 1300);
            TreeSite.onEdt(() -> {
                TreeColumns.Fit f = TreeColumns.fit(s.tree, s.th());
                int cell = 0, heads = 0;
                for (int r = 0; r < s.tree.getRowCount(); r++) {
                    Node n = s.node(r);
                    TreeRenderer c = (TreeRenderer) s.tree.getCellRenderer().getTreeCellRendererComponent(s.tree, n, false, false, true, r, false);
                    if (n.kind == Node.Kind.FOLDER) {
                        heads++;
                        assertTrue(c.getText().endsWith(themythofcrawl.core.Hierarchy.leaf((String) n.payload)), "the last name is whole: " + c.getText());
                        continue;
                    }
                    assertEquals(String.valueOf(((ApiGroup) n.payload).gid()), c.getText(), "the number is whole under " + n.folder().payload);
                    cell = Math.max(cell, s.tree.getRowBounds(r).x);
                }
                assertTrue(heads > 11, "every branch is a heading: " + heads);
                assertTrue(cell < 40, "however deep the branch is, its APIs begin at the edge: " + cell);
                assertTrue(f.width(Col.TREE) <= s.th().scaled(160), "so the first column stays small: " + f.width(Col.TREE));
                assertEquals(1300, f.end(Col.VERDICT));
            });
        }
    }

    @Test
    void everyRoleHasItsSquareHoweverManyThereAre() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            ApiGroup g = s.e.groups().get(0);
            List<RoleResult> all = new java.util.ArrayList<>(g.results());
            for (int i = 0; i < 30; i++) {
                RoleResult r = new RoleResult("Vai " + i, "Vai " + i, i, false, false, List.of());
                r.setStatus(i % 2 == 0 ? 200 : 403);
                all.add(r);
            }
            g.setResults(all);
            int roles = g.results().size();
            grid(s, 2600);
            TreeSite.onEdt(() -> {
                int[] wide = new int[COLS.length];
                Arrays.setAll(wide, i -> TreeColumns.fit(s.tree, s.th()).width(COLS[i]));
                TreeColumns.pull(wide, Col.ROLES, 600, s.th().scaled(100));
                TreeColumns.keep(wide, s.th().scaled(100));
                s.tree.remeasure();
                BufferedImage img = s.paint();
                Rectangle b = s.tree.getRowBounds(row(s, g));
                TreeColumns.Fit f = TreeColumns.fit(s.tree, s.th());
                int y = b.y + b.height / 2, squares = 0, drawn = f.start(Col.ROLES) + TreeColumns.PAD + 13 * roles, bg = img.getRGB(f.end(Col.ROLES) - 3, y);
                for (int x = f.start(Col.ROLES) + 1, was = bg; x < drawn; was = img.getRGB(x++, y)) {
                    squares += was == bg && img.getRGB(x, y) != bg ? 1 : 0;
                }
                assertEquals(roles, squares);
                TreeColumns.reset();                       // in the usual width the rest is a number, and the mouse says every role
                String said = s.tree.getToolTipText(new MouseEvent(s.tree, MouseEvent.MOUSE_MOVED, 0, 0, TreeColumns.fit(s.tree, s.th()).start(Col.ROLES) + 12, y, 0, false));
                for (RoleResult r : g.results().subList(0, 14)) {
                    assertTrue(said.contains(r.roleName()), r.roleName() + " in " + said);
                }
                assertTrue(said.contains("và " + (roles - 14) + " vai trò nữa"), said);
            });
        }
    }

    @Test
    void longBranchNamesGiveWayInANarrowTree() throws Exception {
        try (TreeSite s = new TreeSite()) {
            s.api("Trang quản lý đơn hàng của toàn bộ cửa hàng trên cả nước > Màn hình tìm kiếm nâng cao theo nhiều điều kiện > "
                    + "Hộp thoại xem lại trước khi xuất ra file", "GET", "/api/one");
            grid(s, 620);
            TreeSite.onEdt(() -> {
                Node n = null;
                for (int r = 0; r < s.tree.getRowCount(); r++) {
                    if (s.node(r).kind == Node.Kind.FOLDER) {
                        n = s.node(r);
                        TreeRenderer c = (TreeRenderer) s.tree.getCellRenderer().getTreeCellRendererComponent(s.tree, n, false, true, false, r, false);
                        assertTrue(s.tree.getRowBounds(r).x + c.written(s.tree, n) <= 620, "row " + r + " fits: " + c.getText());
                        assertEquals(n.payload, c.getToolTipText(), "and says the whole path on hover");
                        assertTrue(c.getText().length() > 15 || c.getText().equals(n.payload), "something of the name is left: " + c.getText());
                    }
                }
                assertNotNull(n);
            });
        }
    }

    /** The chips that say something; the icons of a row only show under the mouse, and what they do is in the menu too. */
    private static final java.util.Set<BranchTree.Chip> SAYS = java.util.Set.of(BranchTree.Chip.VERDICT, BranchTree.Chip.BUG, BranchTree.Chip.QA, BranchTree.Chip.DUP,
            BranchTree.Chip.SERVER, BranchTree.Chip.MORE);

    /** What finds no room stands behind "+n": a click there names it all and does the same as the chip would. */
    @Test
    void theChipsBehindPlusCanStillBeUsed() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            ApiGroup g = s.e.groups().get(0);
            for (int i = 0; i < 2; i++) {
                s.e.putBug(g, themythofcrawl.model.BugMark.create(themythofcrawl.model.BugMark.Type.IDOR, themythofcrawl.model.BugMark.Severity.HIGH,
                        themythofcrawl.model.BugMark.Status.CONFIRMED, "", "ghi chú " + i, ""));
            }
            s.e.setApiTag(List.of(g), s.e.tagCatalog().all().get(0).id(), true);
            grid(s, 1500);
            List<BranchTree.Chip> wide = new java.util.ArrayList<>(), folded = new java.util.ArrayList<>();
            for (int w : new int[] {1500, 760, 640, 560, 510}) {
                TreeSite.onEdt(() -> {
                    s.tree.setSize(w, s.tree.getHeight());
                    s.tree.doLayout();
                    Rectangle b = s.tree.getRowBounds(row(s, g));
                    s.bt.look().hover(row(s, g));             // the row under the mouse is the one that is asked
                    java.util.Set<BranchTree.Chip> can = new java.util.LinkedHashSet<>();
                    for (int x = 0; x < w; x += 2) {
                        Object[] hit = s.bt.chipAt(x, b.y + b.height / 2);
                        if (hit == null || !SAYS.contains(hit[0])) {
                            continue;
                        }
                        if (hit[0] != BranchTree.Chip.MORE) {
                            can.add((BranchTree.Chip) hit[0]);
                            continue;
                        }
                        List<TreeRenderer.Folded> l = s.bt.foldedAt(x, b.y + b.height / 2);
                        assertFalse(l.isEmpty(), "the chip says how many there are");
                        l.stream().filter(f -> f.does() != null).forEach(f -> {
                            can.add(f.does());
                            folded.add(f.does());
                        });
                        l.forEach(f -> assertTrue(((TreeRenderer) s.tree.getCellRenderer().getTreeCellRendererComponent(s.tree, s.node(row(s, g)), false, false, false,
                                row(s, g), false)).getToolTipText().contains(f.text()), "hover and click say the same: " + f));
                    }
                    if (w == 1500) {
                        wide.addAll(can);
                        assertTrue(can.contains(BranchTree.Chip.BUG), "" + can);
                    }
                    assertEquals(java.util.Set.copyOf(wide), can, "nothing that could be clicked is lost at " + w + " px");
                });
            }
            assertFalse(folded.isEmpty(), "in a narrow tree something is folded");
        }
    }

    private static TreeSite grid(TreeSite s, int wide) throws Exception {
        TreeSite.onEdt(() -> {
            s.page();
            s.bt.expandFolders(true);
            s.tree.remeasure();
            s.tree.setSize(wide, s.tree.getPreferredSize().height);
            s.tree.doLayout();
        });
        return s;
    }
}
