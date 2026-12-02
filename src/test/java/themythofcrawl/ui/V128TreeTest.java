package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.BranchColors;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.ui.theme.Theme;

/** V_12.8 tree: branch colours, compact rename, long names. */
class V128TreeTest {

    private static Engine engine() {
        Engine e = new Engine(new V37StubBridge(), Prefs.memory(), null);
        e.open(new MemoryStorage());
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.apiRegexEnabled = false;
        c.inScopeOnly = false;
        e.applyConfig(c);
        return e;
    }

    static final class V37StubBridge implements themythofcrawl.app.Bridge {
        @Override public boolean inScope(String url) { return true; }
        @Override public Sent send(themythofcrawl.model.Service s, byte[] req) { return new Sent(null, 0, "x"); }
        @Override public void toRepeater(themythofcrawl.model.Service service, byte[] request, String tabName) { }
        @Override public void out(String line) { }
        @Override public void err(String line) { }
    }

    @Test
    void ownColourRules() {
        Map<String, String> picked = Map.of(Hierarchy.key("Toppage > Orders"), "pink",
                Hierarchy.key("Toppage > Orders > Old"), BranchColors.NONE);
        java.util.function.Function<String, String> explicit = p -> picked.get(Hierarchy.key(p));
        java.util.function.Function<String, String> icon = p -> "level:" + Hierarchy.depth(p);
        java.util.function.Function<String, String> top = p -> "teal";

        // a picked colour wins in every mode, "none" switches a branch off
        for (BranchColors.Source s : BranchColors.Source.values()) {
            assertEquals("pink", BranchColors.ownColor("Toppage > Orders", s, explicit, icon, top));
            assertNull(BranchColors.ownColor("Toppage > Orders > Old", s, explicit, icon, top));
        }
        assertEquals("level:3", BranchColors.ownColor("Toppage > Users > Edit", BranchColors.Source.ICON, explicit, icon, top));
        assertNull(BranchColors.ownColor("Toppage > Users > Edit", BranchColors.Source.CUSTOM, explicit, icon, top));
        assertEquals("teal", BranchColors.ownColor("Toppage > Users", BranchColors.Source.TOP_BRANCH, explicit, icon, top));
        assertNull(BranchColors.ownColor("Toppage > Users > Edit", BranchColors.Source.TOP_BRANCH, explicit, icon, top),
                "inside a big branch: inherits, no own colour");
        assertTrue(BranchColors.isTopBranch("Toppage > Users"));
        assertTrue(BranchColors.isTopBranch("Admin"));
        assertFalse(BranchColors.isTopBranch("Toppage"));
        assertEquals(3, BranchColors.levelOf("level:3"));
        assertEquals(-1, BranchColors.levelOf("pink"));
        assertEquals("#a1b2c3", BranchColors.clean("#A1B2C3"));
        assertNull(BranchColors.clean("javascript:"));
        assertNull(BranchColors.clean(""));
        assertEquals(BranchColors.PALETTE.size(), BranchColors.PALETTE_NAMES.size());
    }

    @Test
    void siblingsGetDifferentPaletteColoursAndKeepThem() {
        List<String> sibs = List.of("Toppage > A", "Toppage > B", "Toppage > C", "Toppage > D", "Toppage > E",
                "Toppage > F", "Toppage > G", "Toppage > H");
        Map<String, String> m = BranchColors.assignPalette(sibs);
        assertEquals(sibs.size(), m.size());
        assertEquals(sibs.size(), new java.util.HashSet<>(m.values()).size(), "up to 12 siblings never share a colour");
        // the same set in another order gives the same colours
        List<String> shuffled = new java.util.ArrayList<>(sibs);
        java.util.Collections.reverse(shuffled);
        assertEquals(m, BranchColors.assignPalette(shuffled));
        // 13+ siblings: still a colour for everyone
        List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add("Toppage > S" + i);
        }
        assertEquals(20, BranchColors.assignPalette(many).size());
    }

    @Test
    void pickedColourFollowsRenameAndGoesWithDelete() {
        Engine e = engine();
        try {
            e.startNewBranch("Toppage > Orders > Edit");
            e.startNewBranch("Toppage > Orders > List");
            e.setBranchColor("Toppage > Orders", "pink");
            e.setBranchColor("Toppage > Orders > Edit", "#00AA00");
            e.setBranchColor("Toppage > Orders > List", "bogus");
            assertEquals("pink", e.explicitBranchColor("toppage > orders"));
            assertNull(e.explicitBranchColor("Toppage > Orders > List"), "invalid values are not stored");

            e.renamePrefix("Toppage > Orders", "Toppage > Đơn hàng");
            assertNull(e.explicitBranchColor("Toppage > Orders"));
            assertEquals("pink", e.explicitBranchColor("Toppage > Đơn hàng"));
            assertEquals("#00aa00", e.explicitBranchColor("Toppage > Đơn hàng > Edit"));

            e.setBranchColor("Toppage > Đơn hàng", null);
            assertNull(e.explicitBranchColor("Toppage > Đơn hàng"), "back to automatic");

            e.deletePrefix("Toppage > Đơn hàng", false);
            assertNull(e.explicitBranchColor("Toppage > Đơn hàng > Edit"));

            assertEquals("level:2", e.iconColorKey("Toppage > Plain"));
            assertEquals("warn", e.iconColorKey("Toppage > button \"Login\""), "a button branch takes its icon colour");
        } finally {
            e.close();
        }
    }

    @Test
    void configRoundTrip() {
        Config c = new Config();
        assertEquals(BranchColors.Style.RAIL_TINT.name(), c.treeColorStyle);
        assertEquals(BranchColors.Source.ICON.name(), c.treeColorSource);
        assertFalse(c.treeAccordion);
        c.treeColorStyle = "OFF";
        c.treeColorSource = "TOP_BRANCH";
        c.treeAccordion = true;
        Config back = Config.fromMap(c.toMap());
        assertEquals("OFF", back.treeColorStyle);
        assertEquals("TOP_BRANCH", back.treeColorSource);
        assertTrue(back.treeAccordion);
        assertEquals(BranchColors.Style.RAIL_TINT.name(), Config.fromMap(Map.of("tree_color_style", "weird")).treeColorStyle);
    }

    @Test
    void renamePlanEditsTheLastNameAndCountsWhatFollows() {
        Engine e = engine();
        try {
            String old = "Toppage > Orders > Checkout";
            e.startNewBranch(old + " > Step 1");
            e.startNewBranch(old + " > Step 2 > Pay");
            e.startNewBranch("Toppage > Orders > Thanh toán");

            RenameBranchDialog.Plan p = RenameBranchDialog.plan(e, old, "Thanh toán mới", null, false);
            assertTrue(p.ok(), p.problem());
            assertEquals("Toppage > Orders", p.parent());
            assertEquals("Checkout", p.oldLeaf());
            assertEquals("Toppage > Orders > Thanh toán mới", p.newPath());
            assertEquals(3, p.subBranches(), "Step 1, Step 2, Step 2 > Pay");
            assertFalse(p.mergesIntoExisting());

            assertTrue(RenameBranchDialog.plan(e, old, "Thanh toán", null, false).mergesIntoExisting());
            assertEquals("Tên chưa đổi.", RenameBranchDialog.plan(e, old, "Checkout", null, false).problem());
            assertNotNull(RenameBranchDialog.plan(e, old, "  ", null, false).problem());
            assertNotNull(RenameBranchDialog.plan(e, old, "A > B", null, false).problem(), "'>' needs the full-path mode");
            assertTrue(RenameBranchDialog.plan(e, old, "checkout", null, false).ok(), "a case-only rename is allowed");

            RenameBranchDialog.Plan moved = RenameBranchDialog.plan(e, old, null, "Toppage > Cart > Checkout", true);
            assertTrue(moved.ok());
            assertEquals("Toppage > Cart > Checkout", moved.newPath());
            assertNotNull(RenameBranchDialog.plan(e, old, null, old + " > Step 1 > X", true).problem(),
                    "cannot move a branch inside itself");

            String longPath = "Toppage > Quản trị hệ thống > Cấu hình nâng cao > Người dùng > Phân quyền > Nhóm quyền > Sửa";
            String shown = RenameBranchDialog.shortPath(longPath, RenameBranchDialog.SHOWN_PATH_CHARS);
            assertTrue(shown.length() <= RenameBranchDialog.SHOWN_PATH_CHARS, shown);
            assertTrue(shown.startsWith("Toppage > ... > ") && shown.endsWith("Sửa"), shown);
            assertEquals("Toppage > A", RenameBranchDialog.shortPath("Toppage > A", 64));
        } finally {
            e.close();
        }
    }

    @Test
    void longBranchNamesAreShortenedOnTheRow() {
        String name = "button \"Xác nhận thanh toán đơn hàng và gửi email thông báo cho khách hàng\"";
        String s = TreeRenderer.shortName(name);
        assertTrue(s.length() <= TreeRenderer.MAX_NAME_CHARS, s);
        assertTrue(s.startsWith("button \"Xác") && s.contains("..."), s);
        assertEquals("menu", TreeRenderer.shortName("menu"));
    }

    @Test
    void paletteTokensResolveOnLightAndDark() {
        Theme light = Theme.of(java.awt.Color.WHITE, java.awt.Color.BLACK);
        Theme dark = Theme.of(new java.awt.Color(30, 31, 34), new java.awt.Color(220, 220, 220));
        for (Theme th : List.of(light, dark)) {
            java.util.Set<Integer> bases = new java.util.HashSet<>();
            for (String key : BranchColors.PALETTE) {
                Theme.Token t = BranchColorPainter.token(th, key, 1);
                assertNotNull(t.base());
                assertNotNull(t.fill());
                bases.add(t.base().getRGB());
            }
            assertEquals(BranchColors.PALETTE.size(), bases.size(), "12 distinct colours");
            assertEquals(th.level(2), BranchColorPainter.token(th, "level:2", 2));
            assertNotNull(BranchColorPainter.token(th, "#123456", 1).base());
        }
    }
}
