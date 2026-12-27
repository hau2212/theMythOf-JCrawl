package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.tree.DefaultTreeModel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/** V_12.9: branch colours never draw inside the indentation; the workspace is found again after a jar swap. */
class V129HotfixTest {

    private static Node folder(String path, int depth) {
        return new Node(Node.Kind.FOLDER, path, path, AuditLevel.NONE, "F" + path, depth);
    }

    /**
     * V_12.9 fixed colours drawn over the expand arrows by painting only at the left edge. V_16.15 painted lanes in the
     * indentation; V_16.23 paints nothing there again, and the arrow of a level lies before the name of that level.
     */
    @Test
    void coloursNeverReachTheExpandArrows() {
        Engine e = new Engine(new V128TreeTest.V37StubBridge(), Prefs.memory(), null);
        e.open(new MemoryStorage());
        try {
            Theme th = Theme.of(java.awt.Color.WHITE, java.awt.Color.BLACK);
            Node root = new Node(Node.Kind.ROOT, "", "root", AuditLevel.NONE, "ROOT", 0);
            Node top = folder("Toppage", 1);
            Node btn = folder("Toppage > button \"Lưu\"", 2);
            root.add(top);
            top.add(btn);
            ThemedTree tree = new ThemedTree(new DefaultTreeModel(root));
            tree.setBackground(java.awt.Color.WHITE);
            tree.setForeground(java.awt.Color.BLACK);
            tree.setShowsRootHandles(false);
            BranchColorPainter look = new BranchColorPainter(e);
            look.install(tree);
            for (boolean page : new boolean[] {false, true}) {
                look.sections(page);
                ThemedTree.Lanes l = look.lanes(th);
                for (int level = 1; level < 6; level++) {
                    int arrow = tree.nodeX(level) - look.arrowBack(th), half = th.scaled(4);
                    assertTrue(arrow - half > (page ? th.scaled(BranchColorPainter.STRIP) : 0), "level " + level + ": the arrow is not under the colour, x=" + arrow);
                    assertTrue(arrow + half <= tree.nodeX(level), "level " + level + ": the arrow does not touch the name");
                    assertTrue(l.arrowWidth() >= 2 * half, "it can be hit");
                    if (!page) {
                        assertTrue(level < 2 || arrow - half > tree.nodeX(level - 1) - look.arrowBack(th), "one step to the right for each level");
                    }
                }
            }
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

        // "Tìm trên máy" finds both
        Files.createDirectories(st.dir().resolve("apis"));
        Files.writeString(st.dir().resolve("apis/1.json"), "{}");
        List<Workspaces.Info> found = new java.util.ArrayList<>();
        Workspaces.search(List.of(dir), 3, () -> false, found::add, n -> { });
        found.sort(java.util.Comparator.comparingInt(Workspaces.Info::apis).reversed());
        assertTrue(found.size() >= 2, found.toString());
        assertEquals(st.dir().toAbsolutePath().normalize(), found.get(0).dir().toAbsolutePath().normalize());
        assertEquals(1, found.get(0).apis());
    }
}
