package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;

/** V_16.21 (S15, O4.4): one window for a branch, new or old, and one way back for everything done to branches. */
@ExtendWith(NoHiddenErrors.class)
class V1621BranchFormTest {
    private static final String CART = ListWorld.CART, ORDER = ListWorld.ORDER, SHOP = "Cửa hàng";

    @TempDir
    Path dir;
    private ListWorld w;
    private MainPanel ui;
    private Engine e;

    @BeforeEach
    void open() throws Exception {
        w = new ListWorld().bare(dir);
        ui = w.t.ui;
        e = w.t.engine;
    }

    @AfterEach
    void close() throws Exception {
        w.close();
    }

    /** Which branches there are, which ones are known (the remembered places of deleted APIs too), what is in them and of what kind they are. */
    private String state() {
        List<String> l = new ArrayList<>(e.branches().stream().flatMap(b -> Hierarchy.levels(b.name()).stream()).distinct().sorted().toList());
        e.knownPaths().forEach(p -> l.add(p + " = " + e.explicitNodeTypeId(p)));
        e.groups().stream().sorted(Comparator.comparingInt(ApiGroup::gid)).forEach(g -> l.add(g.gid() + " " + g.branch() + " " + g.results().size()));
        l.add("đích " + e.activeBranch().name());
        return String.join("\n", l);
    }

    private boolean known(String path) {
        return e.knownPaths().stream().anyMatch(p -> Hierarchy.same(p, path));
    }

    @Test
    void aNewBranchIsToldBeforeItIsMade() throws Exception {
        w.act(() -> {
            BranchForm f = new BranchForm(ui, null, CART);
            assertFalse(f.go.isEnabled(), "no name yet");
            f.name.setText("Thẻ > Visa");
            assertEquals("Sẽ tạo 2 nhánh, cái sau nằm trong cái trước", f.box.title());
            assertEquals(CART + " > Thẻ > Visa", f.box.where());
            assertEquals("Tạo nhánh", f.go.getText());
            f.kinds.choose("modal");
            f.apply();
            assertTrue(known(CART + " > Thẻ") && known(CART + " > Thẻ > Visa"));
            assertEquals(CART + " > Thẻ > Visa", e.activeBranch().name());
            assertEquals("modal", e.explicitNodeTypeId(CART + " > Thẻ > Visa"));
            assertEquals(CART + " > Thẻ > Visa", ui.pickedBranches.getFirst());

            // without going there
            BranchForm g = new BranchForm(ui, null, ORDER);
            g.name.setText("Lọc");
            g.target.setOn(false, true);
            assertEquals("", g.box.more());
            g.apply();
            assertTrue(known(ORDER + " > Lọc"));
            assertEquals(CART + " > Thẻ > Visa", e.activeBranch().name(), "where new requests go stays");

            // one that is there already
            BranchForm h = new BranchForm(ui, null, ORDER);
            h.name.setText("lọc");
            assertEquals("Nhánh này đã có", h.box.title());
            assertEquals("Đặt làm nhánh đích", h.go.getText());
            h.target.setOn(false, true);
            assertFalse(h.go.isEnabled(), "nothing to do");

            // one of the uppermost
            BranchForm top = new BranchForm(ui, null, SHOP);
            top.parent("");
            top.name.setText("Kho");
            top.apply();
            assertEquals("Kho", e.activeBranch().name());
            // the button beside "Nhánh đích": next to one that has nothing above
            assertEquals("", BranchForm.above("Kho"));
        });
    }

    @Test
    void anotherNameKeepsWhatIsOpenPickedAndLookedAt() throws Exception {
        String to = SHOP + " > Giỏ và thẻ";
        w.act(() -> {
            String was = state();
            BranchTree tree = ui.treeTab.tree;
            e.findOrCreateBranch(CART + " > Thẻ", false);
            e.findOrCreateBranch(ORDER + " > Lọc", false);
            String before = state();
            tree.rebuild(true);
            tree.expandFolders(true);
            tree.selectBranchPath(ORDER);
            tree.tree.collapsePath(tree.tree.getSelectionPath());
            tree.selectBranchPath(CART);
            List<String> open = shape(tree);

            BranchForm f = new BranchForm(ui, CART, null);
            assertEquals("Giỏ hàng", f.name.getText());
            assertEquals("Chưa đổi gì", f.box.title());
            assertFalse(f.go.isEnabled());
            f.name.setText("Giỏ và thẻ");
            assertEquals("Sẽ thành", f.box.title());
            assertEquals("Đi theo: 1 nhánh con, " + e.groupsUnder(CART).size() + " API.", f.box.more());
            f.apply();
            tree.rebuild(true);
            assertFalse(known(CART));
            assertTrue(known(to + " > Thẻ"));
            assertEquals(List.of(to), tree.selectedBranches());
            assertEquals(open.stream().map(x -> x.replace("Giỏ hàng", "Giỏ và thẻ")).toList(), shape(tree));

            ui.undoLast();
            tree.rebuild(true);
            assertEquals(before, state());
            assertEquals(List.of(CART), tree.selectedBranches());
            assertEquals(open, shape(tree));
            assertFalse(was.equals(before));

            // only this branch is looked at
            ui.treeTab.setFocusBranch(CART + " > Thẻ", true);
            BranchForm g = new BranchForm(ui, CART, null);
            g.name.setText("Giỏ và thẻ");
            g.apply();
            assertEquals(to + " > Thẻ", tree.focusPath());
            ui.undoLast();
            assertEquals(CART + " > Thẻ", tree.focusPath());
        });
    }

    /** The rows that can be seen, as they stand. */
    private static List<String> shape(BranchTree t) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < t.tree.getRowCount(); i++) {
            var p = t.tree.getPathForRow(i);
            Node n = (Node) p.getLastPathComponent();
            l.add(p.getPathCount() + " " + n.kind + " " + (n.kind == Node.Kind.FOLDER ? n.branch() : "") + " " + t.tree.isExpanded(i));
        }
        return l;
    }

    @Test
    void theApiTableGoesOnShowingTheSameRows() throws Exception {
        w.act(() -> {
            ui.selectTab(ui.api.panel);
            ui.api.setFocusBranch(CART, true);
            List<ApiGroup> rows = ui.api.groupModel.rows();
            assertTrue(rows.size() > 1);
            ui.api.select(rows.get(1), null);
            BranchForm f = new BranchForm(ui, CART, null);
            f.name.setText("Giỏ mới");
            f.apply();
            ui.tick(true);
            assertEquals(List.of(SHOP + " > Giỏ mới"), ui.api.branches());
            assertEquals(rows, ui.api.groupModel.rows());
            assertEquals(List.of(rows.get(1)), ui.api.selectedGroups());
            ui.undoLast();
            assertEquals(List.of(CART), ui.api.branches());
            assertEquals(List.of(rows.get(1)), ui.api.selectedGroups());

            // into another branch
            BranchForm g = new BranchForm(ui, CART, null);
            g.parent(ListWorld.USER);
            assertEquals(ListWorld.USER + " > Giỏ hàng", g.box.where());
            g.apply();
            assertEquals("Đã chuyển nhánh Giỏ hàng sang chỗ mới", ui.toastPane.lastMessage());
            assertEquals(rows, ui.api.groupModel.rows());
        });
    }

    @Test
    void twoBranchesOfOneNameBecomeOneAndTwoAgain() throws Exception {
        w.act(() -> {
            String was = state();
            BranchForm f = new BranchForm(ui, CART, null);
            f.name.setText("đơn hàng");
            assertEquals("Đã có nhánh tên này, hai nhánh sẽ gộp làm một", f.box.title());
            assertTrue(f.box.more().startsWith("Nhánh đó đang có " + e.groupsUnder(ORDER).size() + " API."), f.box.more());
            assertEquals("Gộp hai nhánh", f.go.getText());
            int all = e.groupsUnder(CART).size() + e.groupsUnder(ORDER).size();
            f.apply();
            assertEquals(all, e.groupsUnder(ORDER).size());
            ui.toastPane.triggerAction();
            assertEquals(was, state());

            BranchForm in = new BranchForm(ui, SHOP, null);
            in.parent(CART);
            assertEquals("Không chuyển được một nhánh vào bên trong chính nó", in.box.title());
            assertFalse(in.go.isEnabled());
            in.apply();
            assertEquals(was, state());
        });
    }

    @Test
    void onlyTheKindCanBeChanged() throws Exception {
        w.act(() -> {
            String was = state();
            BranchForm f = new BranchForm(ui, CART, null);
            assertEquals("", f.kinds.picked(), "by its name");
            f.kinds.choose("modal");
            assertEquals("Chỉ đổi loại, tên giữ nguyên", f.box.title());
            assertTrue(f.go.isEnabled());
            f.apply();
            assertEquals("modal", e.explicitNodeTypeId(CART));
            BranchForm g = new BranchForm(ui, CART, null);
            assertEquals("modal", g.kinds.picked());
            g.kinds.choose("");
            g.name.setText("Giỏ");
            g.apply();
            assertNull(e.explicitNodeTypeId(SHOP + " > Giỏ"));
            ui.undoLast();
            assertEquals("modal", e.explicitNodeTypeId(CART));
            ui.undoLast();
            assertEquals(was, state());
        });
    }

    @Test
    void theMenuOffersTheBranchesAbove() throws Exception {
        w.act(() -> {
            BranchForm f = new BranchForm(ui, CART, null);
            List<String> words = V1615MenuTest.words(f.menu().menu());
            assertTrue(words.contains(SHOP) && words.contains("Không nằm trong nhánh nào") && words.contains("Nhánh khác..."), "" + words);
            assertFalse(words.contains("Giỏ hàng"), "not into itself: " + words);
            f.parent("");
            assertEquals("Giỏ hàng", f.box.where());
            f.apply();
            assertTrue(known("Giỏ hàng"));
        });
    }

    @Test
    void anEmptyBranchGoesAtOnceAFullOneEitherWay() throws Exception {
        w.act(() -> {
            e.findOrCreateBranch(CART + " > Trống > Con", false);
            String was = state();
            assertTrue(BranchDelete.In.of(e, CART + " > Trống").empty());
            ui.treeTab.setFocusBranch(CART + " > Trống", true);
            ui.deleteBranchDialog(CART + " > Trống");
            assertFalse(known(CART + " > Trống"));
            assertNull(ui.treeTab.tree.focusPath(), "nothing is left to look at");
            ui.undoLast();
            assertEquals(was, state());

            int n = e.groupsUnder(CART).size(), up = e.groupsUnder(SHOP).size(), all = e.groups().size();
            assertEquals("Bên trong có 2 nhánh con, " + n + " API.", BranchDelete.In.of(e, CART).said());
            BranchDelete.run(ui, CART, false);
            assertEquals("Đã xóa nhánh Giỏ hàng, " + n + " API chuyển lên Cửa hàng", ui.toastPane.lastMessage());
            assertEquals(up, e.groupsUnder(SHOP).size());
            ui.toastPane.triggerAction();
            assertEquals(was, state());

            BranchDelete.run(ui, CART, true);
            assertEquals("Đã xóa nhánh Giỏ hàng và " + n + " API", ui.toastPane.lastMessage());
            assertEquals(all - n, e.groups().size());
            ui.undoLast();
            assertEquals(was, state());
            assertEquals("Đã lấy lại nhánh Giỏ hàng", ui.toastPane.lastMessage());

            // two minutes later
            BranchDelete.run(ui, CART, true);
            themythofcrawl.app.Quiet.flush(e);
            ui.undoLast();
            assertTrue(ui.toastPane.lastMessage().contains("không lấy lại được"), ui.toastPane.lastMessage());
            assertTrue(known(CART));
            assertEquals(all - n, e.groups().size());
        });
    }

    @Test
    void theTopBranchCanBeEmptiedToo() throws Exception {
        w.act(() -> {
            ListWorld.cap(e, Hierarchy.ROOT + " > Banner", "GET", "/api/v1/banner", 200);
            e.setDestination(Hierarchy.ROOT + " > Banner");
            String was = state();
            assertEquals(Hierarchy.ROOT, BranchDelete.above(Hierarchy.ROOT));
            assertEquals(Hierarchy.ROOT, BranchDelete.above(SHOP));
            BranchDelete.run(ui, Hierarchy.ROOT, false);
            assertFalse(known(Hierarchy.ROOT + " > Banner"));
            assertEquals(1, e.groupsUnder(Hierarchy.ROOT).size());
            ui.undoLast();
            assertEquals(was, state());
        });
    }

    @Test
    void apisThatWereDeletedComeBackTheSameWay() throws Exception {
        w.act(() -> {
            String was = state();
            ui.setConfirmHook(q -> true);
            List<ApiGroup> gs = e.groupsUnder(CART);
            ui.delete(gs);
            assertEquals("Đã xóa " + gs.size() + " API", ui.toastPane.lastMessage());
            assertTrue(e.groupsUnder(CART).isEmpty());
            BranchForm f = new BranchForm(ui, ORDER, null);
            f.name.setText("Đơn");
            f.apply();
            ui.undoLast();
            ui.undoLast();
            assertEquals(was, state());
            assertEquals("Đã lấy lại " + gs.size() + " API", ui.toastPane.lastMessage());
            ui.undoLast();
            assertEquals("Không còn gì để hoàn tác", ui.toastPane.lastMessage());
            assertEquals(was, state());
        });
    }

    @Test
    void oneStepIsTakenBackOnce() throws Exception {
        w.act(() -> {
            int[] n = {0, 0};
            BackSteps s = new BackSteps(ui.toastPane);
            s.did("một", () -> n[0]++, null, null);
            s.did("hai", () -> n[1]++, "Mở", () -> { });
            ui.toastPane.triggerAction();
            assertTrue(s.back());
            assertFalse(s.back());
            assertEquals("[1, 1]", java.util.Arrays.toString(n));
            s.did("ba", () -> n[0]++, null, null);
            assertTrue(s.back());
            assertFalse(ui.toastPane.isToastVisible() && ui.toastPane.hasAction(), "the message does not offer it any more");
            for (int i = 0; i < 100; i++) {
                s.did("x", () -> n[1]++, null, null);
            }
            int back = 0;
            while (s.back()) {
                back++;
            }
            assertEquals(30, back);
            s.did("x", () -> n[1]++, null, null);
            s.forget();
            assertFalse(s.back());
        });
    }

    /** Anything in any order, then everything back. */
    @Test
    void whateverWasDoneGoesBackStepByStep() throws Exception {
        for (int seed = 0; seed < Integer.getInteger("seeds", 12); seed++) {
            Random r = new Random(seed);
            int s = seed;
            w.act(() -> {
                ui.setConfirmHook(q -> true);
                List<String> states = new ArrayList<>();
                List<String> did = new ArrayList<>();
                ui.steps.forget();
                for (int i = 0; i < 12; i++) {
                    List<String> paths = new ArrayList<>(e.knownPaths());               // with the remembered ones
                    String p = paths.get(r.nextInt(paths.size())), q = paths.get(r.nextInt(paths.size())), was = state();
                    switch (r.nextInt(6)) {
                        case 0, 1 -> {
                            BranchForm f = new BranchForm(ui, p, null);
                            f.name.setText(r.nextBoolean() ? "Tên " + r.nextInt(5) : Hierarchy.leaf(q));
                            f.apply();
                        }
                        case 2 -> {
                            BranchForm f = new BranchForm(ui, p, null);
                            f.parent(r.nextInt(4) == 0 ? "" : q);
                            f.kinds.choose(r.nextBoolean() ? "modal" : "");
                            f.apply();
                        }
                        case 3 -> BranchDelete.run(ui, p, r.nextBoolean());
                        case 4 -> {
                            List<ApiGroup> gs = e.groups().stream().filter(g -> r.nextInt(6) == 0).toList();
                            if (!gs.isEmpty()) {
                                ui.delete(gs);
                            }
                        }
                        default -> {
                            BranchForm f = new BranchForm(ui, p, null);
                            f.kinds.choose(List.of("modal", "tab", "").get(r.nextInt(3)));
                            f.apply();
                        }
                    }
                    ui.treeTab.tree.rebuild(true);
                    boolean step = ui.steps.size() > states.size();
                    if (step) {
                        states.add(was);
                        did.add(ui.toastPane.lastMessage());
                    }
                    assertEquals(step, !state().equals(was), "seed " + s + ": a step for each change and for nothing else: " + did);
                }
                for (int i = states.size() - 1; i >= 0; i--) {
                    ui.undoLast();
                    ui.treeTab.tree.rebuild(true);
                    assertEquals(states.get(i), state(), "seed " + s + ", back over step " + i + " of " + did);
                }
            });
        }
    }
}
