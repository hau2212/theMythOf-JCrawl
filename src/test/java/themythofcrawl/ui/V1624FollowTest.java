package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static themythofcrawl.ui.V1615MenuTest.withUi;

import java.awt.Dimension;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.Speed;
import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Changes;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.theme.Theme;

/** V_16.24 "Đi theo nhánh đang bắt": the lists go where the browser is at work, and never out of the hands of the user. */
@ExtendWith(NoHiddenErrors.class)
class V1624FollowTest {
    private static final String CART = "Cửa hàng > Giỏ hàng", PAY = "Cửa hàng > Giỏ hàng > Thanh toán", ORDER = "Cửa hàng > Đơn hàng", USER = "Quản trị > Người dùng";

    /** A real page that says it is on the screen, and writes down where it was sent. */
    private static final class Shown implements Follow.Page {
        final Follow.Page of;
        final List<String> went = new ArrayList<>();
        final List<ApiGroup> revealed = new ArrayList<>();
        final Set<ApiGroup> seen = new HashSet<>();
        boolean on = true, typing;

        Shown(Follow.Page of) {
            this.of = of;
        }

        @Override
        public boolean showing() {
            return on;
        }

        @Override
        public BranchHead head() {
            return of.head();
        }

        @Override
        public List<String> branches() {
            return of.branches();
        }

        @Override
        public boolean passes(ApiGroup g) {
            return of.passes(g);
        }

        @Override
        public void unfilter() {
            of.unfilter();
        }

        @Override
        public void follow(String branch) {
            went.add(branch);
            of.follow(branch);
        }

        @Override
        public void reveal(ApiGroup g) {
            revealed.add(g);
            of.reveal(g);
        }

        @Override
        public boolean seen(ApiGroup g) {
            return seen.contains(g);
        }

        @Override
        public boolean typing() {
            return typing || of.typing();
        }

        @Override
        public void repaintRows() {
            of.repaintRows();
        }
    }

    /** The two pages, a clock that is moved by hand, and a browser. */
    private static final class World {
        final MainPanel ui;
        final Engine e;
        final Shown tree, table;
        final Follow follow;
        long now = 1_000_000;
        int n;

        World(MainPanel ui, Engine e) {
            this.ui = ui;
            this.e = e;
            tree = new Shown(ui.treeTab.following());
            table = new Shown(ui.api.following());
            table.on = false;
            follow = new Follow(ui, () -> now, tree, table);
            for (String b : List.of(CART, PAY, ORDER, USER)) {
                make(b);
            }
            fresh();
            went().clear();
        }

        List<String> went() {
            return tree.went;
        }

        ApiGroup make(String branch) {
            ApiGroup g = ListWorld.cap(e, branch, "GET", "/api/f" + n++, 200);
            assertNotNull(g);
            return g;
        }

        void fresh() {
            ui.tick(true);
            ui.treeTab.side.rebuild();
            ui.treeTab.tree.rebuild(true);
            ui.api.side.rebuild();
        }

        /** A new API is captured, or this one is called again. */
        ApiGroup browse(String branch) {
            ApiGroup g = make(branch);
            fresh();
            follow.tick(List.of(new Changes.Met(g, true)));
            return g;
        }

        void again(ApiGroup g) {
            follow.tick(List.of(new Changes.Met(g, false)));
        }

        /** So many ms go by, with a tick every 200. */
        void wait(int ms) {
            for (int t = 0; t < ms; t += 200) {
                now += 200;
                follow.tick(List.of());
            }
        }

        String button() {
            return (tree.on ? tree : table).head().fresh.getText();
        }
    }

    interface Body {
        void run(World w) throws Exception;
    }

    private static void world(Path dir, Body b) throws Exception {
        withUi(dir, (ui, e) -> {
            World w = new World(ui, e);
            w.ui.treeTab.look(List.of(ORDER), true);
            b.run(w);
        });
    }

    @Test
    void goesThereOnceTheBrowserIsQuiet(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            ApiGroup g = w.browse(PAY);
            assertEquals("Vừa bắt", w.follow.word(g));
            w.wait(400);
            assertEquals(List.of(), w.went(), "more may come");
            w.wait(400);
            assertEquals(List.of(PAY), w.went());
            assertEquals(List.of(g), w.tree.revealed);
            assertEquals(List.of(PAY), w.ui.treeTab.side.chosen());
            assertTrue(w.ui.treeTab.tree.has(g));
            assertEquals("", w.button());
            w.wait(Follow.LIT);
            assertNull(w.follow.word(g), "for some seconds only");
            assertEquals(1, w.went().size());

            // called again: it lights up, and the list is there already
            w.again(g);
            assertEquals("Vừa gọi", w.follow.word(g));
            w.wait(800);
            assertEquals(1, w.went().size());
            assertEquals(2, w.tree.revealed.size());
            // an old one of another branch
            ApiGroup user = w.e.groups().stream().filter(x -> x.branch().equals(USER)).findFirst().orElseThrow();
            w.again(user);
            w.wait(800);
            assertEquals(List.of(PAY, USER), w.went());
        });
    }

    @Test
    void whereItIsShownAlreadyNothingElseIsChosen(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            w.ui.treeTab.look(List.of(), true);
            ApiGroup a = w.browse(PAY);
            w.wait(800);
            w.ui.treeTab.look(List.of("Cửa hàng"), true);
            ApiGroup b = w.browse(PAY);
            w.wait(800);
            assertEquals(List.of(), w.went());
            assertEquals(List.of(a, b), w.tree.revealed);
            w.ui.treeTab.look(List.of("Cửa hàng"), false);
            w.browse(PAY);
            w.wait(800);
            assertEquals(List.of(PAY), w.went(), "without the branches below it, it is not shown");
            assertFalse(w.ui.treeTab.head.deep());
        });
    }

    @Test
    void fiveHundredInFiveSecondsAreOneJump(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            List<String> of = List.of(CART, PAY, USER);
            List<Changes.Met> all = new ArrayList<>();
            for (int i = 0; i < 500; i++) {
                all.add(new Changes.Met(w.make(of.get(i % 3)), true));
            }
            w.fresh();
            for (int t = 0; t < 25; t++) {
                w.now += 200;
                w.follow.tick(all.subList(t * 20, t * 20 + 20));
            }
            assertEquals(List.of(), w.went());
            w.wait(3000);
            assertEquals(List.of(of.get(499 % 3)), w.went(), "to the last one");
            assertSame(all.get(499).api(), w.tree.revealed.get(0));
            // without a pause it does not wait for ever
            ApiGroup g = null;
            for (int i = 0; i < 60; i++) {
                g = w.browse(i < 55 ? CART : ORDER);
                w.now += 200;
            }
            assertEquals(1, w.went().stream().filter(CART::equals).count());
            assertNotNull(g);
        });
    }

    @Test
    void underTheHandsOfTheUserNothingMoves(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            w.follow.touched();
            w.browse(CART);
            w.wait(5000);
            ApiGroup two = w.browse(CART);
            w.wait(20_000);
            assertEquals(List.of(), w.went(), "and it does not jump later, when nobody expects it");
            assertEquals("2 API mới ở Giỏ hàng", w.button());
            assertEquals(List.of(ORDER), w.ui.treeTab.side.chosen());
            w.follow.touched();
            w.browse(PAY);
            w.wait(1000);
            assertEquals("3 API mới ở 2 nhánh", w.button());
            w.follow.show(w.tree.head());
            assertEquals(List.of(PAY), w.went());
            assertEquals("2 API mới ở Giỏ hàng", w.button(), "what is left");
            w.follow.show(w.tree.head());
            assertEquals(List.of(PAY, CART), w.went());
            assertSame(two, w.tree.revealed.get(w.tree.revealed.size() - 1));
            assertEquals("", w.button());

            // seen on the screen it is not news any more, neither when it is deleted
            w.follow.touched();
            ApiGroup a = w.browse(USER), b = w.browse(USER);
            w.wait(1000);
            assertEquals("2 API mới ở Người dùng", w.button());
            w.tree.seen.add(a);
            w.wait(200);
            assertEquals("1 API mới ở Người dùng", w.button());
            w.e.remove(List.of(b), "thử");
            w.fresh();
            w.wait(200);
            assertEquals("", w.button());
            // an old API that is called again does not ask for anything while the user is busy
            w.follow.touched();
            w.again(a);
            w.wait(1000);
            assertEquals("", w.button());
            assertEquals(2, w.went().size());
        });
    }

    @Test
    void everythingThatMeansTheUserIsAtWork(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            w.follow.pressed(true);
            w.now += 30_000;                            // a long drag
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(), w.went(), "the mouse is held");
            w.follow.pressed(false);
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(), w.went(), "just let go");
            w.now += Follow.HANDS_OFF;
            w.tree.typing = true;
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(), w.went(), "something is typed and not sent");
            w.tree.typing = false;
            w.ui.treeTab.side.find("đơn");
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(), w.went(), "a branch is looked for");
            w.ui.treeTab.side.find("");
            javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
            javax.swing.MenuSelectionManager.defaultManager().setSelectedPath(new javax.swing.MenuElement[] {m});
            try {
                w.browse(CART);
                w.wait(1000);
                assertEquals(List.of(), w.went(), "a menu is open");
            } finally {
                javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
            }
            assertEquals("5 API mới ở Giỏ hàng", w.button());
            w.browse(ORDER);
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(CART), w.went(), "the hands are off again");
            assertEquals("", w.button());
            // a drag whose end nobody said
            w.follow.pressed(true);
            w.now += 61_000;
            w.browse(USER);
            w.wait(1000);
            assertEquals(List.of(CART, USER), w.went());
        });
    }

    @Test
    void aPageThatAsksByItselfDoesNotPullTheListBack(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            ApiGroup poll = w.browse(USER);
            w.wait(1000);
            assertEquals(List.of(USER), w.went());
            for (int every : new int[] {5_000, 30_000}) {
                for (int i = 0; i < 6; i++) {
                    w.again(poll);
                    w.wait(every);
                }
                w.ui.treeTab.look(List.of(ORDER), true);
                w.went().clear();
                for (int i = 0; i < 12; i++) {
                    w.again(poll);
                    assertEquals("Vừa gọi", w.follow.word(poll), "it still lights up");
                    w.wait(every);
                }
                assertEquals(List.of(), w.went(), "every " + every + " ms");
            }
            // it does not keep the others from being followed
            for (int i = 0; i < 4; i++) {
                w.again(poll);
                w.wait(400);
            }
            w.browse(CART);
            for (int i = 0; i < 3; i++) {
                w.again(poll);
                w.wait(400);
            }
            assertEquals(List.of(CART), w.went());
        });
    }

    @Test
    void aFilterIsNeverTakenAwayByItself(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            TreeTab t = w.ui.treeTab;
            t.setKind(ApiLook.BROKEN);
            ApiGroup g = w.browse(CART);
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(), w.went());
            assertSame(ApiLook.BROKEN, t.tree.kind());
            assertEquals("2 API mới đang bị lọc", w.button());
            w.follow.show(w.tree.head());
            assertNull(t.tree.kind());
            assertEquals(List.of(CART), w.went());
            assertEquals("", w.button());
            assertTrue(t.tree.has(g));

            // on "Bảng API" the letters that are looked for are a filter too
            w.tree.on = false;
            w.table.on = true;
            w.ui.api.find("không-có-cái-nào");
            ApiGroup h = w.browse(USER);
            w.wait(1000);
            assertEquals(List.of(), w.table.went);
            assertEquals("1 API mới đang bị lọc", w.button());
            w.follow.show(w.table.head());
            assertEquals("", w.ui.api.search.getText());
            assertEquals(List.of(), w.table.went, "every branch is shown there: only its row is looked for");
            assertEquals(List.of(h), w.table.revealed);
        });
    }

    @Test
    void whatIsReadBelowStays(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            w.tree.on = false;
            w.table.on = true;
            ApiTab api = w.ui.api;
            api.look(List.of(ORDER), true);
            ApiGroup read = api.groupModel.at(0);
            api.select(read, null);
            assertSame(read, api.pane.shown());
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(CART), w.table.went);
            assertEquals(List.of(CART), api.branches());
            assertEquals(List.of(), api.selectedGroups());
            assertSame(read, api.pane.shown(), "the user reads it");
            assertTrue(api.side.itself());
            w.browse(CART);
            w.e.changes().dirty(read);
            w.fresh();
            assertSame(read, api.pane.shown(), "also after more of them came");
            w.wait(1000);

            // back to where it stands: its row is picked again
            w.browse(ORDER);
            w.wait(1000);
            assertEquals(List.of(read), api.selectedGroups());
            assertSame(read, api.pane.shown());
            // away, and then the user goes somewhere himself: the table is what counts
            w.browse(CART);
            w.wait(1000);
            assertSame(read, api.pane.shown());
            api.side.tree.selectBranchPath(USER);
            assertEquals(List.of(USER), api.branches());
            assertNull(api.pane.shown());
            assertFalse(api.side.itself());
            // away, and it is deleted meanwhile
            api.look(List.of(ORDER), true);
            api.select(read, null);
            w.browse(CART);
            w.wait(1000);
            assertSame(read, api.pane.shown());
            w.e.remove(List.of(read), "thử");
            w.fresh();
            assertNull(api.pane.shown(), "nothing is shown of an API that is gone");
        });
    }

    @Test
    void onTheTreeToo(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            TreeTab t = w.ui.treeTab;
            ApiGroup read = w.e.groups().stream().filter(x -> x.branch().equals(ORDER)).findFirst().orElseThrow();
            t.tree.selectGroup(read);
            assertEquals(List.of(read), w.ui.shortcutTargetGroups());
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(CART), t.side.chosen());
            assertEquals(0, t.tree.selectionCount());
            assertSame(read, t.callTabs.shown());
            // a key must not take the branch the list went to for what the user means
            assertEquals(List.of(), w.ui.shortcutTargetGroups());
            w.ui.showView(MainPanel.VIEW_API);
            assertEquals(List.of(CART), w.ui.api.branches());
            assertEquals(List.of(), w.ui.shortcutTargetGroups(), "neither on the other page");
            w.ui.showView(MainPanel.VIEW_BRANCH);
            assertEquals(List.of(), w.ui.shortcutTargetGroups());
            t.side.tree.tree.clearSelection();
            t.side.tree.selectBranchPath(CART);
            assertFalse(w.ui.shortcutTargetGroups().isEmpty(), "now he picked it");
        });
    }

    @Test
    void switchedOff(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            w.follow.touched();
            ApiGroup g = w.browse(CART);
            w.wait(1000);
            assertEquals("1 API mới ở Giỏ hàng", w.button());
            BranchSide s = w.ui.treeTab.side;
            assertTrue(s.aim.getAccessibleContext().getAccessibleName().endsWith("đang bật"));
            w.follow.on(false);
            assertEquals("", w.button());
            assertNull(w.follow.word(g));
            for (BranchSide x : List.of(s, w.ui.api.side)) {
                assertTrue(x.aim.getAccessibleContext().getAccessibleName().endsWith("đang tắt"));
                assertTrue(x.stripBox.aim.getAccessibleContext().getAccessibleName().endsWith("đang tắt"));
            }
            w.now += 60_000;
            g = w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(), w.went());
            assertNull(w.follow.word(g));
            assertFalse(themythofcrawl.core.Config.fromMap(w.e.config().toMap()).treeFollow, "kept");
            w.follow.on(true);
            w.browse(CART);
            w.wait(1000);
            assertEquals(List.of(CART), w.went());
        });
    }

    @Test
    void whileAnotherPageIsOpen(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            w.tree.on = false;
            for (int i = 0; i < 5; i++) {
                w.browse(i < 3 ? CART : USER);
                w.wait(3000);
            }
            assertEquals(List.of(), w.went());
            w.tree.on = true;
            w.wait(200);
            assertEquals(List.of(USER), w.went(), "there as soon as the page is open");
            w.wait(5000);
            assertEquals(1, w.went().size());
        });
    }

    /** Anything in any order: never a jump under the hands, never to a place where the API is not, and the button counts what was not seen. */
    @Test
    void anyOrder(@TempDir Path dir) throws Exception {
        world(dir, w -> {
            Random r = new Random(1624);
            List<String> of = List.of(CART, PAY, ORDER, USER);
            for (int i = 0; i < 700; i++) {
                int before = w.went().size(), at = w.tree.revealed.size();
                boolean busy = false;
                switch (r.nextInt(9)) {
                    case 0, 1 -> w.browse(of.get(r.nextInt(4)));
                    case 2, 3 -> w.again(w.e.groups().get(r.nextInt(w.e.groups().size())));
                    case 4 -> {
                        w.follow.touched();
                        busy = true;
                    }
                    case 5 -> w.ui.treeTab.look(r.nextBoolean() ? List.of() : List.of(of.get(r.nextInt(4))), r.nextBoolean());
                    case 6 -> w.follow.show(w.tree.head());
                    case 7 -> {
                        w.e.remove(List.of(w.e.groups().get(r.nextInt(w.e.groups().size()))), "thử");
                        w.browse(of.get(r.nextInt(4)));
                    }
                    default -> w.ui.treeTab.setKind(r.nextInt(3) > 0 ? null : ApiLook.BROKEN);
                }
                w.wait(busy ? 9_000 : r.nextInt(12) * 1000);
                if (busy) {
                    assertEquals(before, w.went().size(), "step " + i);
                    assertEquals(at, w.tree.revealed.size(), "step " + i);
                }
                for (int k = before; k < w.went().size(); k++) {
                    String b = w.went().get(k);
                    assertTrue(w.e.groups().stream().anyMatch(g -> Hierarchy.same(g.branch(), b)), b);
                }
                for (int k = at; k < w.tree.revealed.size(); k++) {
                    ApiGroup g = w.tree.revealed.get(k);
                    assertTrue(w.ui.treeTab.tree.has(g) || w.e.group(g.gid()) != g, "step " + i + ": its row is there");
                }
            }
            assertTrue(w.went().size() > 40);
        });
    }

    // ------------------------------------------------------------------ in a window
    private static MainPanel window(Engine e, JFrame[] f, Path dir) throws Exception {
        MainPanel[] p = new MainPanel[1];
        TreeSite.onEdt(() -> {
            p[0] = new MainPanel(e, new themythofcrawl.store.Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString()), new UiSmokeTest.HeadlessHost(), "");
            f[0] = new JFrame("follow");
            f[0].setContentPane(p[0].root());
            f[0].setSize(1400, 800);
            f[0].setVisible(true);
        });
        return p[0];
    }

    private static void until(String what, java.util.function.Supplier<Boolean> is) throws Exception {
        long end = System.currentTimeMillis() + 15_000;
        while (!ListWorld.get(is::get)) {
            assertTrue(System.currentTimeMillis() < end, what);
            Thread.sleep(50);
        }
    }

    @Test
    void inARealWindow(@TempDir Path dir) throws Exception {
        Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "needs a window");
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        Engine e = new Engine(site, Prefs.memory(), null);
        JFrame[] f = new JFrame[1];
        MainPanel ui = null;
        try {
            e.open(new MemoryStorage());
            ListWorld.ready(e);
            for (int i = 0; i < 60; i++) {
                ListWorld.cap(e, List.of(CART, ORDER, USER).get(i % 3), "GET", "/api/w" + i, 200);
            }
            MainPanel p = ui = window(e, f, dir);
            until("drawn", () -> p.treeTab.tree.tree.getRowCount() > 3);
            TreeSite.onEdt(() -> p.treeTab.look(List.of(ORDER), true));
            byte[][] seen = {ListWorld.msg("GET", "/api/live/1", 200).request().clone()};

            e.setDestination(USER);
            Engine.Message m = ListWorld.msg("GET", "/api/live/1", 200);
            e.onProxyMessage(m);
            until("the list goes to the branch", () -> p.treeTab.side.chosen().equals(List.of(USER)));
            ApiGroup g = e.groups().stream().filter(x -> x.path().equals("/api/live/1")).findFirst().orElseThrow();
            until("its row is on the screen", () -> p.treeTab.tree.seen(g));
            assertEquals("Vừa bắt", ListWorld.get(() -> p.justCalled(g)));
            org.junit.jupiter.api.Assertions.assertArrayEquals(seen[0], m.request(), "the request is as it was");
            assertEquals(List.of(), site.sent, "and nothing else was sent to the site");

            // a click on the list: the hands of the user are on it
            for (int kind = 0; kind < 3; kind++) {
                int k = kind;
                TreeSite.onEdt(() -> {
                    p.treeTab.look(List.of(ORDER), true);
                    java.awt.Component c = p.treeTab.tree.tree;
                    long at = System.currentTimeMillis();
                    java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(k == 0
                            ? new MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, at, 0, 20, 400, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, 1)
                            : k == 1 ? new KeyEvent(c, KeyEvent.KEY_PRESSED, at, 0, KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED)
                            : new MouseEvent(c, MouseEvent.MOUSE_PRESSED, at, InputEvent.BUTTON1_DOWN_MASK, 20, c.getHeight() - 2, 1, false, MouseEvent.BUTTON1));
                });
                TreeSite.onEdt(() -> { });
                e.setDestination(CART);
                e.onProxyMessage(ListWorld.msg("GET", "/api/busy/" + k, 200));
                String words = "1 API mới ở Giỏ hàng";
                until("the button says so, " + k + ": " + ListWorld.get(() -> p.treeTab.head.fresh.getText()), () -> p.treeTab.head.fresh.getText().equals(words) && p.treeTab.head.fresh.isShowing());
                assertEquals(List.of(ORDER), ListWorld.get(() -> p.treeTab.side.chosen()));
                TreeSite.onEdt(() -> p.treeTab.head.fresh.doClick());
                assertEquals(List.of(CART), ListWorld.get(() -> p.treeTab.side.chosen()));
                until("and is gone", () -> !p.treeTab.head.fresh.isVisible());
            }
            // something of Burp itself is clicked: that is not us
            TreeSite.onEdt(() -> assertFalse(p.ours(new javax.swing.JLabel())));
            TreeSite.onEdt(() -> assertTrue(p.ours(p.treeTab.tree.tree)));
            javax.swing.JPopupMenu[] pop = new javax.swing.JPopupMenu[1];
            TreeSite.onEdt(() -> {
                pop[0] = new javax.swing.JPopupMenu();
                pop[0].add("x");
                pop[0].show(p.treeTab.tree.tree, 5, 5);
                assertTrue(p.ours(pop[0].getComponent(0)), "a menu that was opened here");
                pop[0].setVisible(false);
            });
        } finally {
            MainPanel q = ui;
            TreeSite.onEdt(() -> {
                if (q != null) {
                    q.dispose();
                }
                if (f[0] != null) {
                    f[0].dispose();
                }
            });
            e.close();
        }
    }

    @Test
    void aLitRowIsDrawnWithoutLosingAnything(@TempDir Path dir) throws Exception {
        world(dir, V1624FollowTest::drawn);
    }

    private static void drawn(World w) {
        // the page of the window asks its own Follow: the light is put there
        ApiGroup g = w.make(ORDER);
        w.fresh();
        w.ui.follow.tick(List.of(new Changes.Met(g, true)));
        w.ui.treeTab.look(List.of(ORDER), true);
        Theme th = Theme.current();
        for (int width : new int[] {520, 900, 1500}) {
            javax.swing.JTree t = w.ui.treeTab.tree.tree;
            t.setSize(new Dimension(width, Math.max(200, t.getPreferredSize().height)));
            int row = -1;
            for (int i = 0; i < t.getRowCount(); i++) {
                if (t.getPathForRow(i).getLastPathComponent() instanceof Node n && n.payload == g) {
                    row = i;
                }
            }
            assertTrue(row >= 0);
            BufferedImage img = new BufferedImage(width, t.getHeight(), BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g2 = img.createGraphics();
            t.paint(g2);
            g2.dispose();
            java.awt.Rectangle b = t.getRowBounds(row);
            assertEquals(th.accent.base().getRGB(), img.getRGB(1, b.y + b.height / 2), "the edge at " + width);
            assertEquals(BranchColorPainter.litGround(Theme.of(t.getBackground(), t.getForeground()), Theme.of(t.getBackground(), t.getForeground()).bg).getRGB(),
                    img.getRGB(width - 3, b.y + 3), "its ground at " + width);
        }
        int r = w.ui.api.groupModel.rowOf(g);
        assertTrue(r >= 0);
        GroupTable.Cell c = w.ui.api.cells.cell(r, GroupTableModel.AUDIT_COL);
        assertEquals("Vừa bắt", c.text());
        assertEquals(ApiLook.words(g), c.more(), "what is known about it stays readable");
    }

    /** 5,000 APIs in 300 branches, and the browser calls 500 more within five seconds: the window answers, and the list goes there once. */
    @Test
    @Speed
    void aBigWorkspaceWhileTheBrowserIsBusy(@TempDir Path dir) throws Exception {
        Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "needs a window");
        Engine e = new Engine(new V1613KeepOkTest.Site(), Prefs.memory(), null);
        JFrame[] f = new JFrame[1];
        MainPanel ui = null;
        try {
            e.open(new MemoryStorage());
            ListWorld.ready(e);
            for (int i = 0; i < 5000; i++) {
                ListWorld.cap(e, "Khu " + i % 20 + " > Màn " + i % 300, "GET", "/api/b" + i, 200);
            }
            MainPanel p = ui = window(e, f, dir);
            until("drawn", () -> p.treeTab.tree.tree.getRowCount() > 3);
            StringBuilder said = new StringBuilder();
            long[] worst = new long[2];
            for (int on = 0; on < 2; on++) {
                boolean follows = on == 1;
                TreeSite.onEdt(() -> {
                    p.follow.on(follows);
                    p.treeTab.look(List.of("Khu 1"), true);
                });
                Thread.sleep(700);
                try (Pulse pulse = Pulse.start()) {
                    for (int i = 0; i < 500; i++) {
                        e.setDestination("Khu 7 > Màn " + (7 + 20 * (i % 3)));
                        e.onProxyMessage(ListWorld.msg("GET", "/api/more" + on + "/" + i, 200));
                        Thread.sleep(9);
                    }
                    e.awaitCaptures();
                    if (follows) {
                        until("it goes there", () -> p.treeTab.side.chosen().equals(List.of("Khu 7 > Màn 27")));
                    }
                    Thread.sleep(500);
                    worst[on] = pulse.worst();
                }
                said.append(follows ? ", có đi theo " : "không đi theo ").append(worst[on]).append(" ms");
            }
            System.out.println("5.000 API, 300 nhánh, đang bắt 500 API: chờ lâu nhất " + said);
            assertTrue(worst[1] < 900 || worst[1] < worst[0] * 2, said.toString());
        } finally {
            MainPanel q = ui;
            TreeSite.onEdt(() -> {
                if (q != null) {
                    q.dispose();
                }
                if (f[0] != null) {
                    f[0].dispose();
                }
            });
            e.close();
        }
    }
}
