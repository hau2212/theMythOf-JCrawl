package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.app.HistorySite;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.Workspaces;

/** V_16.23 "Theo nhánh": the branches on the left and their APIs on the right work together. Made-up data, nothing is sent. */
class V1623TwoPaneTest {
    private static ApiGroup api(Engine e, String path) {
        return e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow();
    }

    private static List<String> shown(BranchTree t) {
        List<String> l = new ArrayList<>();
        for (int r = 0; r < t.tree.getRowCount(); r++) {
            Node n = (Node) t.tree.getPathForRow(r).getLastPathComponent();
            if (n.kind == Node.Kind.GROUP) {
                l.add(((ApiGroup) n.payload).path());
            } else if (n.kind == Node.Kind.FOLDER) {
                l.add(String.valueOf(n.payload));
            }
        }
        return l;
    }

    private static int apis(BranchTree t) {
        t.expandFolders(true);
        return (int) shown(t).stream().filter(x -> x.startsWith("/")).count();
    }

    /** An API is picked on the right and dropped on a branch on the left: one step back brings it home. */
    @Test
    void anApiIsDraggedFromTheRightToABranchOnTheLeft(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            TreeTab t = ui.treeTab;
            t.look(List.of(), true);
            ApiGroup g = api(e, "/api/orders");
            String home = g.branch();
            t.tree.selectGroup(g);
            var payload = t.tree.createTransferableForSelection();
            assertNotNull(payload);
            var list = t.side.tree;
            // on its own branch: nothing to do
            assertTrue(list.selectBranchPath(home));
            assertFalse(list.tree.getTransferHandler().canImport(new TransferHandler.TransferSupport(list.tree, payload)), "it is there already");
            assertTrue(list.selectBranchPath("Trang chủ"));
            var drop = new TransferHandler.TransferSupport(list.tree, payload);
            assertTrue(list.tree.getTransferHandler().canImport(drop));
            assertTrue(list.tree.getTransferHandler().importData(drop));
            assertEquals("Trang chủ", g.branch());
            t.look(List.of("Trang chủ"), true);
            t.tree.rebuild(true);
            assertTrue(shown(t.tree).contains("/api/orders"), shown(t.tree).toString());
            ui.toastPane.triggerAction();
            assertEquals(home, g.branch(), "Hoàn tác");
            t.tree.rebuild(true);
            assertFalse(shown(t.tree).contains("/api/orders"), shown(t.tree).toString());
        });
    }

    /** What is typed over the list only makes the list shorter: what is shown on the right stays, until a branch is chosen. */
    @Test
    void aBranchIsFoundByItsName(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            BranchSide s = ui.treeTab.side;
            List<String> all = shown(s.tree), right = shown(ui.treeTab.tree);
            s.find("trang chu");
            List<String> some = shown(s.tree);
            assertTrue(some.contains("Trang chủ") && some.size() < all.size(), some + " of " + all);
            assertEquals(right, shown(ui.treeTab.tree));
            s.find("không có tên này");
            assertEquals(List.of(), shown(s.tree));
            s.find("");
            assertEquals(all, shown(s.tree), "everything is there again, open as before");
        });
    }

    /** Another page asks for a branch that is not there any more, or that is newer than the list: both sides show the same. */
    @Test
    void bothSidesAgreeOnABranchThatIsGoneOrNew(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            for (int page : new int[] {MainPanel.VIEW_BRANCH, MainPanel.VIEW_API}) {
                ui.showView(page);
                BranchSide s = page == MainPanel.VIEW_API ? ui.api.side : ui.treeTab.side;
                java.util.function.Consumer<List<String>> look = l -> {
                    if (page == MainPanel.VIEW_API) {
                        ui.api.look(l, true);
                    } else {
                        ui.treeTab.look(l, true);
                    }
                };
                look.accept(List.of("Trang chủ", "Không có nhánh này"));
                assertEquals(List.of("Trang chủ"), s.chosen());
                look.accept(List.of("Không có nhánh này"));
                assertEquals(List.of(), s.chosen(), "there is no such branch: every branch is shown");
                assertEquals(e.groups().size(), page == MainPanel.VIEW_API ? ui.api.table.getRowCount() : apis(ui.treeTab.tree));
                String made = "Trang chủ > Mới lúc nãy " + page;
                e.findOrCreateBranch(made, false);
                look.accept(List.of(made));
                assertEquals(List.of(made), s.chosen());
                assertEquals(List.of(made), s.tree.selectedBranches());
                look.accept(List.of());
            }
        });
    }

    /** Whatever is chosen: the right side has these APIs and no other, and the line above says how many. */
    @Test
    void theRightSideIsExactlyTheChosenBranch(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            TreeTab t = ui.treeTab;
            java.util.Random r = new java.util.Random(23);
            List<String> branches = new ArrayList<>(shown(t.side.tree).stream().filter(b -> b.indexOf('/') != 0).toList());
            assertTrue(branches.size() >= 3, branches.toString());
            for (int i = 0; i < 60; i++) {
                java.util.Collections.shuffle(branches, r);
                List<String> of = branches.subList(0, r.nextInt(3));
                boolean deep = r.nextBoolean();
                t.look(of, deep);
                t.tree.expandFolders(true);
                List<String> want = e.groups().stream().filter(g -> of.isEmpty() || Hierarchy.within(of, deep, g.branch())).map(ApiGroup::path).sorted().toList();
                assertEquals(want, shown(t.tree).stream().filter(x -> x.startsWith("/")).sorted().toList(), of + " deep " + deep);
                assertTrue((" " + t.head.path.after().replaceFirst(", [0-9/]+ đã test$", "")).endsWith(" " + want.size() + " API"), of + ": " + t.head.path.after() + ", " + want.size());
            }
        });
    }

    /** 5,000 APIs in 250 branches: every click is answered at once. */
    @Test
    @Speed
    void aBigWorkspaceAnswersAtOnce(@TempDir Path dir) throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless(), "cần màn hình");
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(dir);
        HistorySite site = new HistorySite();
        Engine e = V1614LinesTest.engine(site, ws.create("Shop", "admin"));
        MainPanel[] ui = new MainPanel[1];
        try {
            for (int i = 0; i < 5000; i++) {
                ListWorld.cap(e, "Khu " + i % 10 + " > Trang " + i % 50 + " > Mục " + i % 250, i % 5 == 0 ? "POST" : "GET", "/api/k" + i % 250 + "/viec-" + word(i), 200);
            }
            assertEquals(5000, e.groups().size());
            JFrame[] f = new JFrame[1];
            SwingUtilities.invokeAndWait(() -> {
                ui[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
                f[0] = new JFrame();
                f[0].getContentPane().add(ui[0].root(), BorderLayout.CENTER);
                f[0].setSize(1500, 900);
                f[0].setVisible(true);
            });
            Thread.sleep(1200);
            StringBuilder said = new StringBuilder();
            long worst = 0;
            List<Runnable> steps = new ArrayList<>();
            for (int k = 0; k < 6; k++) {
                int i = k;
                steps.add(() -> ui[0].treeTab.look(List.of("Khu " + i), true));
                steps.add(() -> ui[0].treeTab.look(List.of("Khu " + i + " > Trang " + i), false));
                steps.add(() -> ui[0].treeTab.tree.selectGroup(e.groups().get(i * 700)));
                steps.add(() -> ui[0].treeTab.look(List.of(), true));
                steps.add(() -> ui[0].treeTab.side.find("muc " + i));
                steps.add(() -> ui[0].treeTab.side.find(""));
                steps.add(() -> ui[0].showView(i % 2 == 0 ? MainPanel.VIEW_API : MainPanel.VIEW_BRANCH));
            }
            long[] each = new long[7];
            for (int i = 0; i < steps.size(); i++) {
                try (Pulse p = Pulse.start()) {
                    SwingUtilities.invokeAndWait(steps.get(i));
                    Thread.sleep(60);
                    long ms = p.worst();
                    each[i % 7] = Math.max(each[i % 7], ms);
                    worst = i < 7 ? 0 : Math.max(worst, ms);          // the first time Java still learns the code
                }
            }
            said.append("5.000 API: nhánh lớn, nhánh nhỏ, chọn API, tất cả, tìm, bỏ tìm, đổi kiểu xem = ").append(java.util.Arrays.toString(each)).append(" ms");
            System.out.println(said);
            if (System.getProperty("measure") != null) {
                java.nio.file.Files.writeString(Path.of(System.getProperty("measure")), said);
            }
            assertTrue(worst < 700, said.toString());
            assertEquals(List.of(), site.sent, "không gửi gì");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                for (Window w : Window.getWindows()) {
                    w.dispose();
                }
                if (ui[0] != null) {
                    ui[0].dispose();
                }
            });
            e.close();
        }
    }

    /** Letters only, so that no two of them look like the same API with another number. */
    private static String word(int i) {
        StringBuilder b = new StringBuilder();
        for (int k = i + 1; k > 0; k /= 17) {
            b.append("bcdghklmnprstvxyz".charAt(k % 17)).append("aeiou".charAt((k + i) % 5));
        }
        return b.toString();
    }
}
