package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.BranchColors;
import themythofcrawl.core.Config;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.ThemedTree;

/** V_12.9: branch colours never draw inside the indentation; the workspace is found again after a jar swap. */
class V129HotfixTest {

    private static Node folder(String path, int depth) {
        return new Node(Node.Kind.FOLDER, path, path, AuditLevel.NONE, "F" + path, depth);
    }

    @Test
    void colourIsAStripOnTheLeftEdgePlusOptionalTintNeverInsideTheIndentation() {
        Engine e = new Engine(new V128TreeTest.V37StubBridge(), Prefs.memory(), null);
        e.open(new MemoryStorage());
        try {
            Node root = new Node(Node.Kind.ROOT, "", "root", AuditLevel.NONE, "ROOT", 0);
            Node top = folder("Toppage", 1);
            Node btn = folder("Toppage > button \"Lưu\"", 2);
            Node api = new Node(Node.Kind.GROUP, null, "API 1", AuditLevel.NONE, "G1", 3);
            root.add(top);
            top.add(btn);
            btn.add(api);
            ThemedTree tree = new ThemedTree(new DefaultTreeModel(root));
            tree.setBackground(java.awt.Color.WHITE);
            tree.setForeground(java.awt.Color.BLACK);
            tree.setSize(400, 200);
            BranchColorPainter painter = new BranchColorPainter(e);
            TreePath apiPath = new TreePath(new Object[] {root, top, btn, api});

            // the row takes the colour of its nearest branch (the button's icon colour), not the top one
            assertEquals(painter.rowColor(new TreePath(new Object[] {root, top, btn}), BranchColors.Source.ICON, tree),
                    painter.rowColor(apiPath, BranchColors.Source.ICON, tree));
            e.setBranchColor("Toppage > button \"Lưu\"", BranchColors.NONE);
            e.setBranchColor("Toppage", "pink");
            assertEquals(BranchColorPainter.token(themythofcrawl.ui.theme.Theme.of(java.awt.Color.WHITE, java.awt.Color.BLACK), "pink", 1),
                    painter.rowColor(apiPath, BranchColors.Source.ICON, tree), "'Không tô' on the button: the parent's colour");
            assertNull(painter.rowColor(new TreePath(new Object[] {root}), BranchColors.Source.ICON, tree));

            int strip = BranchColorPainter.stripWidth(tree);
            for (String style : List.of("RAIL", "RAIL_TINT")) {
                Config c = e.config().copy();
                c.treeColorStyle = style;
                e.applyConfig(c);
                BufferedImage img = new BufferedImage(400, 20, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                g.setColor(java.awt.Color.WHITE);
                g.fillRect(0, 0, 400, 20);
                painter.paintRow(g, tree, 0, apiPath, new Rectangle(60, 0, 200, 20));
                g.dispose();
                int stripPx = img.getRGB(0, 10);
                assertNotEquals(0xFFFFFFFF, stripPx, "strip on the left edge");
                // inside the indentation (where Burp draws the expand arrows) only the tint, never a strip / rail
                for (int x = strip; x < 60; x++) {
                    assertNotEquals(stripPx, img.getRGB(x, 10), style + ": nothing strip-coloured at x=" + x);
                }
                if (style.equals("RAIL")) {
                    assertEquals(0xFFFFFFFF, img.getRGB(30, 10), "RAIL: no tint");
                } else {
                    assertNotEquals(0xFFFFFFFF, img.getRGB(300, 10), "RAIL_TINT: the whole row is tinted");
                }
            }
            Config off = e.config().copy();
            off.treeColorStyle = "OFF";
            e.applyConfig(off);
            BufferedImage img = new BufferedImage(100, 20, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, 100, 20);
            painter.paintRow(g, tree, 0, apiPath, new Rectangle(60, 0, 40, 20));
            g.dispose();
            assertEquals(0xFFFFFFFF, img.getRGB(1, 10), "OFF paints nothing");
        } finally {
            e.close();
        }
    }

    @Test
    void workspaceIsFoundAgainWhenBurpForgotTheLink(@TempDir Path dir) throws Exception {
        Path recent = dir.resolve("home/.theMythOfCrawl/recent-workspaces.txt");
        Path oldJarDir = dir.resolve("old");
        Files.createDirectories(oldJarDir);
        Workspaces first = new Workspaces(Prefs.memory(), Prefs.memory(), oldJarDir.resolve("theMythOf-JCrawl.jar").toString());
        first.useRecentFile(recent);
        FileStorage st = first.start("pid", "Bank");
        assertEquals(Workspaces.StartReason.NEW, first.lastStartReason());
        first.remember("pid", st);
        assertTrue(Files.isRegularFile(recent));
        assertEquals(List.of(st.dir().toAbsolutePath().normalize()), first.recentWorkspaces().stream()
                .map(p -> p.toAbsolutePath().normalize()).toList());

        // the jar was removed and added again from another folder, and Burp's settings are empty
        Path newJarDir = dir.resolve("new");
        Files.createDirectories(newJarDir);
        Workspaces again = new Workspaces(Prefs.memory(), Prefs.memory(), newJarDir.resolve("theMythOf-JCrawl.jar").toString());
        again.useRecentFile(recent);
        FileStorage back = again.start("pid", "Bank");
        assertEquals(st.dir().toAbsolutePath().normalize(), back.dir().toAbsolutePath().normalize(), "the old workspace, not a new empty one");
        assertEquals(Workspaces.StartReason.LAST_ANY, again.lastStartReason(), "the user is asked to confirm");

        // without the recent file (tests, or the file deleted) it is a new workspace next to the jar, as before
        Workspaces none = new Workspaces(Prefs.memory(), Prefs.memory(), newJarDir.resolve("theMythOf-JCrawl.jar").toString());
        none.start("pid", "Bank");
        assertEquals(Workspaces.StartReason.NEW, none.lastStartReason());

        // "Tìm workspace cũ trên máy" finds both, the one with the most APIs first
        Files.createDirectories(st.dir().resolve("apis"));
        Files.writeString(st.dir().resolve("apis/1.json"), "{}");
        List<Workspaces.Info> found = none.findOnDisk(List.of(dir));
        assertTrue(found.size() >= 2, found.toString());
        assertEquals(st.dir().toAbsolutePath().normalize(), found.get(0).dir().toAbsolutePath().normalize());
        assertEquals(1, found.get(0).apis());
    }
}
