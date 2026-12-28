package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.core.BranchProgress;
import themythofcrawl.core.BranchProgress.Count;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.ui.theme.Theme;

/** V_16.24 "3/6": how many APIs of a branch were sent with every role that is on, and got an answer. Made-up data, nothing is sent. */
class V1624ProgressTest {
    private static Role role(String name, boolean on) {
        return new Role(name, on, List.of(HeaderRule.of("Authorization", "Bearer " + name, "REPLACE")));
    }

    /** Static files are kept too: the user can want them. */
    private static TreeSite site() {
        TreeSite s = new TreeSite();
        s.set(c -> c.ignoreStatic = false);
        return s;
    }

    private static BranchProgress count(TreeSite s) {
        return BranchProgress.count(s.e.groups(), s.e.roles().all(), s.e.branchRules(), s.e::isStaticPath);
    }

    private static void got(ApiGroup g, String role, Integer status, String state) {
        RoleResult r = g.results().stream().filter(x -> x.roleKey().equals(role)).findFirst().orElseThrow();
        r.setStatus(status);
        r.setState(state);
    }

    private static Count at(BranchProgress p, String branch) {
        return p.with(Hierarchy.key(branch));
    }

    // ------------------------------------------------------------------ what counts
    @Test
    void testedMeansEveryRoleGotAnAnswer() {
        try (TreeSite s = site()) {
            s.e.roles().setAll(List.of(role("admin", true), role("user", true), role("khach", false)));
            ApiGroup g = s.api("Shop > Đơn hàng", "GET", "/api/orders");
            assertEquals(new Count(1, 0, 0, 0), at(count(s), "Shop"));
            got(g, "admin", 200, ResultState.DONE);
            assertEquals(new Count(1, 0, 1, 0), at(count(s), "Shop"), "one of two");
            got(g, "user", null, ResultState.ERROR);
            assertEquals(new Count(1, 0, 1, 0), at(count(s), "Shop"), "Không gửi được is no answer");
            got(g, "user", 403, ResultState.DONE);
            assertEquals(new Count(1, 1, 0, 0), at(count(s), "Shop"), "refused is an answer");
            got(g, "user", 403, ResultState.QUEUED);
            assertEquals(1, at(count(s), "Shop").tested(), "it is sent again: the answer of before is still there");
            s.api("Shop > Đơn hàng", "GET", "/api/static/logo.png");
            assertEquals(new Count(1, 1, 0, 1), at(count(s), "Shop"), "a static file has nothing to test");
            // a role that is switched on later was not sent yet, also when the rows of the APIs do not know it
            s.e.roles().setAll(List.of(role("admin", true), role("user", true), role("khach", true)));
            assertEquals(new Count(1, 0, 1, 1), at(count(s), "Shop"));
            s.e.roles().setAll(List.of(role("admin", false), role("user", false), role("khach", false)));
            assertEquals(0, count(s).with("").total(), "no role is on: there is nothing to say");
            assertEquals("", count(s).with("").share());
        }
    }

    @Test
    void theWordsAreFullSentences() {
        assertEquals("3 trong 6 API đã gửi bằng mọi vai trò đang bật, 1 API mới gửi bằng vài vai trò", new Count(6, 3, 1, 0).says());
        assertEquals("Cả 6 API đã gửi bằng mọi vai trò đang bật. Không tính 2 file tĩnh", new Count(6, 6, 0, 2).says());
        assertEquals("API này đã gửi bằng mọi vai trò đang bật", new Count(1, 1, 0, 0).says());
        assertEquals("0 trong 1 API đã gửi bằng mọi vai trò đang bật", new Count(1, 0, 0, 0).says());
        assertEquals("", Count.NONE.says());
        assertEquals(", 3 đã test", new Count(6, 3, 1, 0).after(6));
        assertEquals(", 3/6 đã test", new Count(6, 3, 1, 2).after(8), "with files the 6 of the list is said too");
        assertEquals("", Count.NONE.after(8));
    }

    /** Against counting by hand, with everything at random: roles on and off, also for one branch or one API, half sent, failed, files, twelve levels. */
    @Test
    void theNumbersAreThoseOneCountsByHand() {
        Random r = new Random(24);
        for (int round = 0; round < 12; round++) {
            try (TreeSite s = site()) {
                List<Role> roles = new ArrayList<>();
                for (int i = 0; i < 1 + r.nextInt(5); i++) {
                    roles.add(role("r" + i, r.nextInt(4) > 0));
                }
                s.e.roles().setAll(roles);
                List<String> branches = new ArrayList<>();
                for (int i = 0; i < 14; i++) {
                    StringBuilder b = new StringBuilder("Khu " + r.nextInt(3));
                    for (int d = r.nextInt(12); d > 0; d--) {
                        b.append(" > Tầng ").append(r.nextInt(2));
                    }
                    branches.add(b.toString());
                }
                for (int i = 0; i < 90; i++) {
                    String b = branches.get(r.nextInt(branches.size()));
                    // the same API in two branches is two APIs to look at
                    s.api(b, r.nextInt(4) == 0 ? "POST" : "GET", r.nextInt(6) == 0 ? "/api/img/anh" + (char) ('a' + i % 20) + ".png" : "/api/viec/" + ListWorld.word(r.nextInt(60)));
                }
                if (round % 2 == 0) {
                    s.e.applyRoleScope(List.of(roles.get(0).name()), r.nextBoolean(), RoleScopes.Scope.BRANCH, List.of("Khu 1"), r.nextBoolean());
                }
                List<ApiGroup> all = s.e.groups();
                s.e.applyRoleScope(List.of(roles.get(roles.size() - 1).name()), r.nextBoolean(), RoleScopes.Scope.API, all.subList(0, 5), true);
                for (ApiGroup g : all) {
                    for (RoleResult x : g.results()) {
                        switch (r.nextInt(5)) {
                            case 0 -> got(g, x.roleKey(), null, ResultState.ERROR);
                            case 1 -> { }
                            default -> got(g, x.roleKey(), new int[] {200, 403, 500, 302}[r.nextInt(4)], ResultState.DONE);
                        }
                    }
                }
                BranchProgress p = count(s);
                List<String> every = new ArrayList<>(BranchTree.allBranches(s.e, all));
                every.add("Không có");
                for (String b : every) {
                    assertEquals(hand(s, List.of(b), true), at(p, b), b);
                    assertEquals(hand(s, List.of(b), false), p.own(Hierarchy.key(b)), b);
                }
                assertEquals(hand(s, List.of(), true), p.with(""));
                for (int i = 0; i < 30; i++) {
                    List<String> of = new ArrayList<>();
                    for (int k = r.nextInt(4); k > 0; k--) {
                        of.add(every.get(r.nextInt(every.size())));
                    }
                    boolean deep = r.nextBoolean();
                    assertEquals(hand(s, of, deep), p.of(of, deep), of + " deep " + deep);
                }
            }
        }
    }

    private static Count hand(TreeSite s, List<String> of, boolean deep) {
        int total = 0, tested = 0, partly = 0, files = 0;
        for (ApiGroup g : s.e.groups()) {
            if (!Hierarchy.within(of, deep, g.branch())) {
                continue;
            }
            if (g.method().equals("GET") && g.path().endsWith(".png")) {
                files++;
                continue;
            }
            List<String> need = RoleScopes.effective(s.e.roles().all(), g.branch(), s.e.branchRules(), g.roleOverrides()).stream().map(i -> i.role().name()).toList();
            long got = need.stream().filter(n -> g.results().stream().anyMatch(x -> x.roleKey().equals(n) && x.status() != null)).count();
            if (!need.isEmpty()) {
                total++;
                tested += got == need.size() ? 1 : 0;
                partly += got > 0 && got < need.size() ? 1 : 0;
            }
        }
        return new Count(total, tested, partly, files);
    }

    // ------------------------------------------------------------------ how it looks
    @Test
    void theLineIsNeverFullBeforeEverythingIsTested() {
        for (int w : new int[] {44, 66, 88}) {
            assertEquals(0, BranchColorPainter.part(0, 5000, w));
            assertEquals(w, BranchColorPainter.part(5000, 5000, w));
            for (int n = 1; n < 5000; n += 7) {
                int p = BranchColorPainter.part(n, 5000, w);
                assertTrue(p >= 3 && p <= w - 3, n + ": " + p);
            }
        }
    }

    @Test
    void theListSaysItWithANumberAndALine() throws Exception {
        TreeSite.onEdt(() -> {
            try (TreeSite s = site()) {
                s.e.roles().setAll(List.of(role("admin", true), role("user", true)));
                List<ApiGroup> gs = new ArrayList<>();
                for (int i = 0; i < 6; i++) {
                    gs.add(s.api("Shop > Đơn hàng", "GET", "/api/" + ListWorld.word(i)));
                }
                s.api("Shop > Ảnh", "GET", "/api/img/logo.png");
                for (int i = 0; i < 4; i++) {
                    got(gs.get(i), "admin", 200, ResultState.DONE);
                    if (i < 3) {
                        got(gs.get(i), "user", 403, ResultState.DONE);
                    }
                }
                BranchProgress[] now = {BranchProgress.NOTHING};
                s.build(b -> {
                    b.side(false, false);
                    b.progress(() -> now[0]);
                });
                s.tree.setSize(290, 400);
                s.tree.doLayout();
                Node n = s.row("Shop > Đơn hàng"), pics = s.row("Shop > Ảnh");
                Rectangle b = s.bounds(n);
                int before = colours(s, n), least = s.bt.look().room(s.tree, new javax.swing.tree.TreePath(n.getPath()), b);
                now[0] = count(s);
                assertNotEquals(before, colours(s, n), "nothing is drawn");
                assertTrue(s.bt.look().room(s.tree, new javax.swing.tree.TreePath(n.getPath()), b) < least, "the name must leave the room");
                Theme t = s.th();
                BufferedImage img = s.paint();
                int green = 0, yellow = 0;
                for (int y = b.y; y < b.y + b.height; y++) {
                    int g = 0, w = 0;
                    for (int x = b.x; x < 290; x++) {
                        g += (img.getRGB(x, y) & 0xffffff) == TreeSite.rgb(t.success.base()) ? 1 : 0;
                        w += (img.getRGB(x, y) & 0xffffff) == TreeSite.rgb(t.warning.base()) ? 1 : 0;
                    }
                    green = Math.max(green, g);
                    yellow = Math.max(yellow, w);
                }
                assertEquals(22, green, 3, "three of six, of 44");
                assertEquals(7, yellow, 3, "one of six");
                // the mouse on the number, on the name, on a branch that has only files
                assertEquals("3 trong 6 API đã gửi bằng mọi vai trò đang bật, 1 API mới gửi bằng vài vai trò", tip(s, n, 270));
                assertEquals("Shop > Đơn hàng", tip(s, n, b.x + 30));
                assertNull(tip(s, pics, 270));
                assertFalse(s.bt.look().onProgress(s.tree, pics, 280));
            }
        });
    }

    private static String tip(TreeSite s, Node n, int x) {
        Rectangle b = s.bounds(n);
        return s.tree.getToolTipText(new MouseEvent(s.tree, MouseEvent.MOUSE_MOVED, 0, 0, x, b.y + b.height / 2, 0, false));
    }

    private static int colours(TreeSite s, Node n) {
        Rectangle b = s.bounds(n);
        BufferedImage img = s.paint();
        return java.util.Arrays.hashCode(img.getRGB(200, b.y, 90, b.height, null, 0, 90));
    }

    /** 5,000 APIs in 300 branches with five roles: quick enough to be done after every answer. */
    @Test
    @Speed
    void fiveThousandAreCountedInNoTime() {
        try (TreeSite s = site()) {
            s.e.roles().setAll(List.of(role("a", true), role("b", true), role("c", true), role("d", true), role("e", true)));
            for (int i = 0; i < 5000; i++) {
                s.api("Khu " + i % 10 + " > Trang " + i % 60 + " > Mục " + i % 300, "GET", "/api/k" + i % 300 + "/viec-" + ListWorld.word(i));
            }
            long best = Long.MAX_VALUE;
            for (int i = 0; i < 12; i++) {
                long t = System.nanoTime();
                assertEquals(5000, count(s).with("").total());
                best = Math.min(best, System.nanoTime() - t);
            }
            System.out.println("Đếm tiến độ 5.000 API: " + best / 1_000_000 + " ms");
            assertTrue(best < 150_000_000L, best / 1_000_000 + " ms");
        }
    }
}
