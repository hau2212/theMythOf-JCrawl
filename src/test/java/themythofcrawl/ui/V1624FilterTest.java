package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.tree.TreePath;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.app.HistorySite;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Audit;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.store.Workspaces;

/** V_16.24: the filters under the name of the branch on "Theo nhánh" are those of "Bảng API". Made-up data, nothing is sent. */
class V1624FilterTest {
    private static final String[] AT = {"Shop", "Shop > Đơn hàng", "Shop > Đơn hàng > Chi tiết", "Shop > Giỏ hàng", "Quản trị > Người dùng", "Quản trị"};

    /** 60 APIs in six branches, with every kind of result. */
    private static void fill(Engine e, int n) {
        e.roles().setAll(Arrays.stream(new String[] {"admin", "user", "khach"}).map(x -> new Role(x, true, List.of(HeaderRule.of("Authorization", "Bearer " + x, "REPLACE")))).toList());
        Random r = new Random(5);
        for (int i = 0; i < n; i++) {
            ApiGroup g = ListWorld.cap(e, AT[i % AT.length] + (n > 1000 ? " > Mục " + i % 300 : ""), "GET", "/api/k" + i % 40 + "/viec-" + ListWorld.word(i), 200);
            for (RoleResult x : g.results()) {
                if (i % 7 != 0) {
                    got(g, x, new int[] {200, 200, 403, 500}[r.nextInt(4)]);
                }
            }
        }
    }

    private static void got(ApiGroup g, RoleResult x, int status) {
        x.setStatus(status);
        x.setLength(20);
        x.setState(ResultState.DONE);
        Audit.recalc(g);
    }

    private static List<String> rows(BranchTree t, Node.Kind kind) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < t.tree.getRowCount(); i++) {
            Node n = (Node) t.tree.getPathForRow(i).getLastPathComponent();
            if (n.kind == kind) {
                l.add(n.payload instanceof ApiGroup g ? g.path() : n.kind == Node.Kind.FOLDER ? String.valueOf(n.payload) : n.label);
            }
        }
        return l;
    }

    private static List<String> apis(TreeTab t) {
        t.tree.expandFolders(true);
        return rows(t.tree, Node.Kind.GROUP).stream().sorted().toList();
    }

    private static List<String> table(ApiTab a) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < a.table.getRowCount(); i++) {
            l.add(((GroupTableModel) a.table.getModel()).at(a.table.convertRowIndexToModel(i)).path());
        }
        return l.stream().sorted().toList();
    }

    /** Whatever branch and whatever filter: the rows are the ones the chip counts, and the same as on "Bảng API". */
    @Test
    void theChipCountsTheRowsItLeavesAndBothPagesAgree(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(e, 60);
            ui.tick(true);
            TreeTab t = ui.treeTab;
            Random r = new Random(16);
            List<String> every = new ArrayList<>(BranchTree.allBranches(e, e.groups()));
            ApiLook[] kinds = Arrays.copyOf(ApiLook.values(), ApiLook.values().length + 1);          // and none
            int some = 0;
            for (int i = 0; i < 140; i++) {
                java.util.Collections.shuffle(every, r);
                List<String> of = List.copyOf(every.subList(0, r.nextInt(3)));
                boolean deep = r.nextBoolean();
                ApiLook k = kinds[i % kinds.length];
                if (r.nextBoolean()) {                        // either first
                    t.look(of, deep);
                    t.setKind(k);
                } else {
                    t.setKind(k);
                    t.look(of, deep);
                }
                List<ApiGroup> want = e.groups().stream().filter(g -> Hierarchy.within(of, deep, g.branch()) && (k == null || k.is(g))).toList();
                String at = of + " deep " + deep + " " + k;
                assertEquals(want.stream().map(ApiGroup::path).sorted().toList(), apis(t), at);
                assertEquals(String.valueOf(want.size()), (k == null ? t.chips.all : t.chips.of.get(k)).count(), at);
                // a heading only where something is, or where a request waits
                List<String> heads = want.stream().map(g -> Hierarchy.key(g.branch())).distinct().sorted().toList();
                List<String> waits = e.proxyQueue().pending().stream().filter(p -> Hierarchy.within(of, deep, p.branchName())).map(p -> Hierarchy.key(p.branchName())).toList();
                if (k != null) {
                    assertEquals(java.util.stream.Stream.concat(heads.stream(), waits.stream()).distinct().sorted().toList(),
                            rows(t.tree, Node.Kind.FOLDER).stream().map(Hierarchy::key).sorted().toList(), at);
                }
                assertEquals(waits.size(), rows(t.tree, Node.Kind.HELD_PENDING).size(), "a browser stands still because of them: " + at);
                ui.showView(MainPanel.VIEW_API);
                assertEquals(k, ui.api.chips.on(), at);
                assertEquals(apis(t), table(ui.api), at);
                for (ApiLook l : ApiLook.values()) {
                    assertEquals(t.chips.of.get(l).count(), ui.api.chips.of.get(l).count(), at + " " + l);
                }
                ApiLook other = kinds[r.nextInt(kinds.length)];
                ui.api.setKind(other);
                ui.showView(MainPanel.VIEW_BRANCH);
                assertEquals(other, t.chips.on(), "back on Theo nhánh: " + at);
                assertEquals(table(ui.api), apis(t), at);
                some += want.isEmpty() ? 0 : 1;
            }
            assertTrue(some > 60, "the data is too thin: " + some);
        });
    }

    /** It was sent, so it is no longer "Chưa gửi": the row stays as long as it is the one that is worked on. */
    @Test
    void theRowThatIsWorkedOnStays(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(e, 60);
            ui.tick(true);
            TreeTab t = ui.treeTab;
            t.look(List.of(), true);
            t.setKind(ApiLook.UNSENT);
            int n = apis(t).size();
            ApiGroup g = e.groups().stream().filter(ApiLook.UNSENT::is).skip(3).findFirst().orElseThrow();
            t.tree.selectGroup(g);
            assertEquals(List.of(g), t.tree.selectedGroups());
            g.results().forEach(x -> got(g, x, 200));
            assertFalse(ApiLook.UNSENT.is(g));
            t.stale = true;
            t.onProxyQueueChanged(true);                      // builds the page again
            assertEquals(n, apis(t).size(), "still there");
            assertEquals(List.of(g), t.tree.selectedGroups());
            assertEquals(String.valueOf(n - 1), t.chips.of.get(ApiLook.UNSENT).count(), "the number says how it is");
            t.tree.selectGroup(e.groups().stream().filter(ApiLook.UNSENT::is).findFirst().orElseThrow());
            t.onProxyQueueChanged(true);
            assertEquals(n - 1, apis(t).size(), "another one is worked on");
            assertFalse(apis(t).contains(g.path()));
        });
    }

    /** A heading speaks for its branch, but only what is seen under it is sent. */
    @Test
    void aHeadingBringsOnlyTheRowsThatAreSeen(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(e, 60);
            ui.tick(true);
            TreeTab t = ui.treeTab;
            t.look(List.of("Shop > Giỏ hàng"), true);
            t.setKind(ApiLook.FINE);
            int fine = apis(t).size();
            assertTrue(fine > 0 && fine < 10, String.valueOf(fine));
            t.tree.tree.setSelectionPath(new TreePath(t.tree.rowOfBranch(Hierarchy.key("Shop > Giỏ hàng")).getPath()));
            assertEquals(fine, t.tree.selectedGroups().size());
            assertEquals("10 API", t.tree.rowOfBranch(Hierarchy.key("Shop > Giỏ hàng")).folderMeta.countChip());
        });
    }

    @Test
    void nothingOfThatKindIsSaidWithAWayOut(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(e, 60);
            ui.tick(true);
            TreeTab t = ui.treeTab;
            t.look(List.of("Shop > Giỏ hàng"), true);
            t.setKind(ApiLook.TWICE);
            assertTrue(t.tree.empty());
            assertTrue(t.blank.panel.isVisible());
            assertEquals("Bỏ lọc", t.blank.main.getText());
            assertTrue(t.chips.of.get(ApiLook.TWICE).isVisible(), "the filter that is on can be seen, also with 0");
            t.blank.main.doClick();
            assertNull(t.chips.on());
            assertEquals(10, apis(t).size());
        });
    }

    /** Another page asks for an API that is filtered away: the API wins. */
    @Test
    void anApiThatIsAskedForIsShown(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(e, 60);
            ui.tick(true);
            TreeTab t = ui.treeTab;
            t.setKind(ApiLook.UNSENT);
            ApiGroup in = e.groups().stream().filter(ApiLook.UNSENT::is).skip(2).findFirst().orElseThrow(), out = e.groups().stream().filter(ApiLook.FINE::is).findFirst().orElseThrow();
            t.jumpTo(in, null, false);
            assertEquals(ApiLook.UNSENT, t.chips.on());
            assertEquals(List.of(in), t.tree.selectedGroups());
            t.jumpTo(out, null, false);
            assertNull(t.chips.on());
            assertEquals(List.of(out), t.tree.selectedGroups());
        });
    }

    /** "Hiển thị" takes the row away, and with it what it filters: nobody could see why something is missing. */
    @Test
    void theRowCanBeSwitchedOff(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(e, 60);
            ui.tick(true);
            TreeTab t = ui.treeTab;
            t.look(List.of(), true);
            int all = apis(t).size();
            t.setKind(ApiLook.UNSENT);
            assertTrue(t.filters.getParent().isVisible());
            LookPanel p = new LookPanel(ui);
            assertEquals(0, p.chips.selectedIndex());
            p.chips.setSelectedIndex(1);
            ui.update(c -> c.treeChips = false);
            t.onProxyQueueChanged(true);
            assertFalse(t.filters.getParent().isVisible());
            assertNull(t.chips.on());
            assertEquals(all, apis(t).size());
            // what is filtered on "Bảng API" stays there and does not come along
            ui.showView(MainPanel.VIEW_API);
            ui.api.setKind(ApiLook.FINE);
            ui.showView(MainPanel.VIEW_BRANCH);
            assertEquals(all, apis(t).size());
            ui.showView(MainPanel.VIEW_API);
            assertEquals(ApiLook.FINE, ui.api.chips.on());
            assertFalse(themythofcrawl.core.Config.fromMap(e.config().toMap()).treeChips, "kept");
            assertEquals(1, new LookPanel(ui).chips.selectedIndex());
        });
    }

    /** The line above the APIs and the headings say how much is tested, as soon as it is counted, and after every answer. */
    @Test
    void theNamesOfTheBranchesSayHowMuchIsTested(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            fill(e, 60);
            ui.tick(true);
            java.util.function.Consumer<BooleanSupplier> wait = c -> {
                for (int i = 0; i < 400 && !c.getAsBoolean(); i++) {
                    java.awt.SecondaryLoop l = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
                    javax.swing.Timer x = new javax.swing.Timer(10, a -> l.exit());
                    x.setRepeats(false);
                    x.start();
                    l.enter();
                }
                assertTrue(c.getAsBoolean());
            };
            wait.accept(() -> ui.progress.idle() && ui.progress.now().with("").total() > 0);
            TreeTab t = ui.treeTab;
            t.look(List.of("Shop > Giỏ hàng"), true);
            int done = ui.progress.now().with(Hierarchy.key("Shop > Giỏ hàng")).tested();
            assertEquals("10 API, " + done + " đã test", t.head.path.after());
            ApiGroup g = e.groups().stream().filter(x -> x.branch().equals("Shop > Giỏ hàng") && ApiLook.UNSENT.is(x)).findFirst().orElseThrow();
            g.results().forEach(x -> got(g, x, 403));
            e.changes().dirty(g);
            ui.tick(false);
            wait.accept(() -> t.head.path.after().equals("10 API, " + (done + 1) + " đã test"));
            ui.showView(MainPanel.VIEW_API);
            assertEquals("10 API, " + (done + 1) + " đã test", ui.api.head.path.after());
        });
    }

    /** 5,000 APIs in 1,800 branches: a filter is there at once. */
    @Test
    @Speed
    void aBigWorkspaceIsFilteredAtOnce(@TempDir Path dir) throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless(), "cần màn hình");
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(dir);
        Engine e = V1614LinesTest.engine(new HistorySite(), ws.create("Shop", "admin"));
        MainPanel[] ui = new MainPanel[1];
        JFrame[] f = new JFrame[1];
        try {
            fill(e, 5000);
            SwingUtilities.invokeAndWait(() -> {
                ui[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
                f[0] = new JFrame();
                f[0].getContentPane().add(ui[0].root(), BorderLayout.CENTER);
                f[0].setSize(1500, 900);
                f[0].setVisible(true);
            });
            Thread.sleep(1200);
            long worst = 0;
            StringBuilder said = new StringBuilder();
            for (int round = 0; round < 3; round++) {
                for (ApiLook k : new ApiLook[] {ApiLook.LOOK, ApiLook.UNSENT, ApiLook.FINE, ApiLook.BROKEN, null}) {
                    try (Pulse p = Pulse.start()) {
                        SwingUtilities.invokeAndWait(() -> ui[0].treeTab.setKind(k));
                        Thread.sleep(60);
                        long ms = p.worst();
                        worst = round == 0 ? 0 : Math.max(worst, ms);
                        said.append(' ').append(ms);
                    }
                }
            }
            System.out.println("Lọc 5.000 API ở Theo nhánh:" + said + " ms");
            assertTrue(worst < 900, said.toString());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (ui[0] != null) {
                    ui[0].dispose();
                }
                if (f[0] != null) {
                    f[0].dispose();
                }
            });
            e.close();
        }
    }
}
