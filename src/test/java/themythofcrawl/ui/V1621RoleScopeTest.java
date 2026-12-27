package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BranchRule;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.model.RoleScopes.Scope;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Workspaces;

/** V_16.21 "Bật, tắt vai trò": what stands in the window, what it does, and that it can all be taken back. */
class V1621RoleScopeTest {
    static final String SHOP = "Shop", CART = "Shop > Giỏ hàng", PAY = "Shop > Giỏ hàng > Thanh toán", USER = "Tài khoản";

    @TempDir
    Path dir;

    /** Two APIs a branch, three roles, "Khach" is switched off. */
    private static final class World implements AutoCloseable {
        final Engine e = new Engine(new V1621RoleTokenTest.Site(), Prefs.memory(), RoleRules.INSTANCE);
        final MainPanel ui;

        World(Path dir) throws Exception {
            e.open(new themythofcrawl.app.MemoryStorage());
            themythofcrawl.core.Config c = e.config().copy();
            c.captureEnabled = true;
            c.autoSend = false;
            c.confirmNewApis = false;
            c.sendDelayMs = 0;
            c.sendJitterPct = 0;
            e.applyConfig(c);
            e.roles().setAll(List.of(role("Admin", true), role("NhanVien", true), role("Khach", false)));
            e.saveRoles();
            for (String b : List.of(SHOP, CART, PAY, USER)) {
                e.setDestination(b);
                for (String x : List.of("mot", "hai")) {
                    e.process(V70MultiRoleTeamTest.msg("GET", "/api/" + (List.of(SHOP, CART, PAY, USER).indexOf(b)) + "x/" + x, "CRAWL"), "Proxy", true, e.activeBranch().id());
                }
            }
            Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
            ws.setRoot(dir);
            MainPanel[] p = {null};
            act(() -> p[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "roles"));
            ui = p[0];
        }

        static Role role(String name, boolean on) {
            return new Role(name, on, List.of(HeaderRule.of("Authorization", "Bearer " + name, "REPLACE")));
        }

        void act(Runnable r) throws Exception {
            FakeTracking.edt(r::run);
        }

        void idle() throws Exception {
            long end = System.currentTimeMillis() + 15_000;
            for (int quiet = 0; quiet < 3; Thread.sleep(3)) {
                boolean busy = Thread.getAllStackTraces().keySet().stream().anyMatch(x -> x.isAlive() && x.getName().startsWith("JCrawl-list"));
                FakeTracking.edt(() -> { });
                quiet = busy ? 0 : quiet + 1;
                assertTrue(System.currentTimeMillis() < end, "vẫn còn chạy");
            }
        }

        ScopeForm form(boolean on, Scope at, List<String> branches, List<ApiGroup> apis, List<String> names) throws Exception {
            ScopeForm[] f = {null};
            act(() -> f[0] = new ScopeForm(ui, on, at, branches, apis, names));
            return f[0];
        }

        void press(ScopeForm f) throws Exception {
            act(() -> f.go.doClick(0));
            idle();
        }

        /** "0x/mot: Admin,NhanVien" for every API. */
        List<String> lines() {
            return e.groups().stream().map(g -> g.path().substring(5) + ": " + String.join(",", g.results().stream().map(RoleResult::roleKey).toList())).sorted().toList();
        }

        ApiGroup api(String end) {
            return e.groups().stream().filter(g -> g.path().endsWith(end)).findFirst().orElseThrow();
        }

        void answered(ApiGroup g, String role, int status) {
            for (RoleResult r : g.results()) {
                if (r.roleKey().equals(role)) {
                    r.setStatus(status);
                }
            }
        }

        @Override
        public void close() throws Exception {
            act(ui::dispose);
            e.close();
        }
    }

    private static List<List<String>> table(TickTable<?> t) {
        List<List<String>> l = new ArrayList<>();
        for (var r : t.rows()) {
            l.add(r.cells().stream().map(TickTable.Cell::text).toList());
        }
        return l;
    }

    // ------------------------------------------------------------------ what stands there
    @Test
    void nothingIsChosenThatWasNotAskedFor() throws Exception {
        try (World w = new World(dir)) {
            ScopeForm f = w.form(false, Scope.API, null, List.of(w.api("1x/mot")), null);
            w.act(() -> {
                assertEquals(List.of(List.of("Admin", "bật"), List.of("NhanVien", "bật"), List.of("Khach", "tắt")), table(f.roles));
                assertTrue(f.roles.ticked().isEmpty(), "a stray Enter must not switch every role off");
                assertEquals(1, f.apis.ticked().size());
                assertFalse(f.go.isEnabled());
                assertEquals("Tắt vai trò", f.go.getText());
                assertEquals("Chọn vai trò ở bên trái", f.words());
                f.roles.flip("Admin");
                assertTrue(f.go.isEnabled());
                assertEquals("Tắt Admin cho 1 API", f.go.getText());
                assertEquals("1 API đã bắt sẽ đổi, bỏ 1 dòng vai trò", f.words());
                f.roles.flip("NhanVien");
                assertEquals("Tắt 2 vai trò cho 1 API", f.go.getText());
                f.apis.tick(List.of());
                assertEquals("Chọn API ở bên phải", f.words());
                assertFalse(f.go.isEnabled());
                f.where.setSelectedIndex(1, true);
                assertEquals("Chọn nhánh ở bên phải", f.words());
                f.where.setSelectedIndex(0, true);
                assertEquals("Tắt 2 vai trò", f.go.getText());
                assertEquals("8 API đã bắt sẽ đổi, bỏ 16 dòng vai trò", f.words());
                f.now.setOn(false, true);
                assertEquals("API đã bắt giữ nguyên, chỉ API bắt sau này đổi", f.words());
            });
        }
    }

    @Test
    void theBranchesStandInTheOrderOfTheTreeWithWhatIsSetForThem() throws Exception {
        try (World w = new World(dir)) {
            w.e.applyRoleScope(List.of("Admin"), false, Scope.BRANCH, List.of(CART), true);
            w.e.applyRoleScope(List.of("Khach"), true, Scope.BRANCH, List.of(CART), true);
            w.e.applyRoleScope(List.of("Khach"), true, Scope.API, List.of(w.api("3x/hai")), true);
            ScopeForm f = w.form(true, Scope.BRANCH, List.of("shop > giỏ hàng"), null, List.of("Khach", "đã xóa rồi"));
            w.act(() -> {
                List<List<String>> l = table(f.branches);
                assertEquals(List.of("Shop", "6", ""), l.get(l.indexOf(List.of("Shop", "6", ""))));
                assertTrue(l.contains(List.of(CART, "4", "Tắt Admin, bật Khach")), "" + l);
                assertTrue(l.contains(List.of(PAY, "2", "")), "" + l);
                assertTrue(l.contains(List.of(USER, "2", "")), "" + l);
                List<String> names = l.stream().map(r -> r.get(0)).toList();
                assertTrue(names.indexOf("Shop") + 1 == names.indexOf(CART) && names.indexOf(CART) + 1 == names.indexOf(PAY), "" + names);
                assertEquals(java.util.Set.of(CART), f.branches.ticked(), "the same branch, however it is written");
                assertEquals(java.util.Set.of("Khach"), f.roles.ticked());
                assertEquals("Bật Khach ở 1 nhánh", f.go.getText());
                assertEquals("Không API đã bắt nào đổi", f.words());
                assertEquals("1", f.own.count());

                f.own.doClick(0);
                assertEquals(1, f.branches.rows().size());
                f.own.doClick(0);
                f.find.setText("thanh toan");
                assertEquals(List.of(PAY), table(f.branches).stream().map(r -> r.get(0)).toList(), "without accents");
                f.find.setText("");
                f.picked.doClick(0);
                assertEquals(List.of(CART), table(f.branches).stream().map(r -> r.get(0)).toList());

                f.where.setSelectedIndex(2, true);
                assertEquals("1", f.own.count());
                f.own.doClick(0);
                assertEquals(1, f.apis.rows().size());
                assertEquals("Bật Khach", table(f.apis).get(0).get(4));
                f.find.setText("khong co gi");
                assertEquals(0, f.apis.rows().size());
                f.find.setText("");
                f.where.setSelectedIndex(0, true);
                assertTrue(f.everywhere.getText().contains("Riêng 1 nhánh và 1 API đang đặt riêng thì giữ cách của mình."), f.everywhere.getText());
                f.seeOwn.doClick(0);
                assertEquals(1, f.where.selectedIndex());
                assertEquals(List.of(CART), table(f.branches).stream().map(r -> r.get(0)).toList());
            });
        }
    }

    // ------------------------------------------------------------------ doing it, and back
    @Test
    void switchingOffCanBeTakenBackWithTheAnswers() throws Exception {
        try (World w = new World(dir)) {
            List<String> before = w.lines();
            ApiGroup cart = w.api("1x/mot"), pay = w.api("2x/hai");
            w.answered(cart, "Admin", 200);
            w.answered(pay, "Admin", 403);
            RoleResult kept = cart.results().get(0);
            ScopeForm f = w.form(false, Scope.BRANCH, List.of(CART), null, List.of("Admin"));
            w.act(() -> assertEquals("4 API đã bắt sẽ đổi, bỏ 4 dòng vai trò (2 dòng đã có kết quả, hoàn tác được)", f.words()));
            w.press(f);
            assertEquals(List.of("0x/hai: Admin,NhanVien", "0x/mot: Admin,NhanVien", "1x/hai: NhanVien", "1x/mot: NhanVien", "2x/hai: NhanVien", "2x/mot: NhanVien",
                    "3x/hai: Admin,NhanVien", "3x/mot: Admin,NhanVien"), w.lines());
            w.act(() -> assertEquals("Đã tắt Admin ở 1 nhánh, 4 API đã bắt đổi theo", w.ui.toastPane.lastMessage()));
            // the site answers another role meanwhile: that stays
            w.answered(cart, "NhanVien", 500);
            w.act(() -> w.ui.toastPane.triggerAction());
            w.idle();
            assertEquals(before, w.lines());
            assertSame(kept, cart.results().get(0), "the answer itself came back");
            assertEquals(200, cart.results().get(0).status());
            assertEquals(500, cart.results().get(1).status());
            assertEquals(403, pay.results().get(0).status());
            assertTrue(w.e.branchRules().isEmpty());
        }
    }

    @Test
    void theWholeWorkspaceAndBack() throws Exception {
        try (World w = new World(dir)) {
            List<String> before = w.lines();
            w.e.applyRoleScope(List.of("Khach"), true, Scope.API, List.of(w.api("3x/mot")), true);
            List<String> own = w.lines();
            ScopeForm f = w.form(false, Scope.GLOBAL, null, null, List.of("Admin", "NhanVien"));
            w.press(f);
            assertEquals(0, w.e.roles().enabledCount());
            assertEquals(1, w.lines().stream().filter(s -> !s.endsWith(": ")).count(), "that one goes its own way: " + w.lines());
            w.act(() -> w.ui.toastPane.triggerAction());
            w.idle();
            assertEquals(own, w.lines());
            assertEquals(2, w.e.roles().enabledCount());
            assertFalse(w.e.roles().all().get(2).enabled());

            // on: the role that was off gets lines that have not been sent
            ScopeForm g = w.form(true, Scope.GLOBAL, null, null, List.of("Khach"));
            w.act(() -> assertEquals("7 API đã bắt sẽ đổi, thêm 7 dòng vai trò chưa gửi", g.words()));
            w.press(g);
            assertTrue(w.lines().stream().allMatch(s -> s.endsWith(": Admin,NhanVien,Khach")), "" + w.lines());
            w.act(() -> w.ui.toastPane.triggerAction());
            w.idle();
            assertEquals(own, w.lines());

            // only what is captured from now on
            ScopeForm later = w.form(false, Scope.GLOBAL, null, null, List.of("Admin"));
            w.act(() -> later.now.setOn(false, true));
            w.press(later);
            assertEquals(own, w.lines());
            assertFalse(w.e.roles().all().get(0).enabled());
            w.act(() -> assertEquals("Đã tắt Admin cho mọi API", w.ui.toastPane.lastMessage()));
            assertNotSame(before, own);
        }
    }

    @Test
    void whatIsSetForOneAlonIsTakenAwayInItsLine() throws Exception {
        try (World w = new World(dir)) {
            w.e.applyRoleScope(List.of("Admin"), false, Scope.BRANCH, List.of(CART), true);
            ApiGroup one = w.api("3x/hai");
            w.e.applyRoleScope(List.of("NhanVien"), false, Scope.API, List.of(one), true);
            List<String> set = w.lines();
            ScopeForm f = w.form(true, Scope.BRANCH, null, null, null);
            w.act(() -> f.free(CART));
            w.idle();
            assertTrue(w.e.branchRules().isEmpty());
            assertTrue(w.lines().contains("1x/mot: Admin,NhanVien"), "" + w.lines());
            w.act(() -> {
                assertFalse(f.own.isVisible());
                assertEquals("Đã bỏ phần đặt riêng của nhánh " + CART + ", 4 API đã bắt đổi theo", w.ui.toastPane.lastMessage());
                w.ui.toastPane.triggerAction();
            });
            w.idle();
            assertEquals(set, w.lines());
            w.act(() -> {
                assertEquals("1", f.own.count(), "the window shows it again");
                f.where.setSelectedIndex(2, true);
                f.free(one);
            });
            w.idle();
            assertTrue(one.roleOverrides().isEmpty());
            assertEquals(2, one.results().size());
            w.act(() -> w.ui.toastPane.triggerAction());
            w.idle();
            assertEquals(set, w.lines());
            assertEquals(Map.of("NhanVien", false), one.roleOverrides());
        }
    }

    @Test
    void noWayBackOverARenamedRoleOrIntoAnotherWorkspace() throws Exception {
        try (World w = new World(dir)) {
            BooleanSupplier back = w.e.rolesBack();
            w.e.applyRoleScope(List.of("Admin"), false, Scope.GLOBAL, List.of(), true);
            w.e.renameRole("NhanVien", "Kho");
            List<String> now = w.lines();
            assertFalse(back.getAsBoolean());
            assertEquals(now, w.lines());

            BooleanSupplier other = w.e.rolesBack();
            w.e.open(new themythofcrawl.store.FileStorage(java.nio.file.Files.createDirectories(dir.resolve("noi-khac")), "noi-khac"));
            assertFalse(other.getAsBoolean());
        }
    }

    // ------------------------------------------------------------------ the rules behind it
    @Test
    void aBranchInsideAChosenOneNeedsNoRuleOfItsOwn() {
        List<Role> roles = List.of(new Role("A", true, List.of()), new Role("B", false, List.of()));
        List<BranchRule> none = List.of();
        assertEquals(List.of(SHOP), RoleScopes.needed(roles, none, List.of("A"), false, List.of(PAY, CART, SHOP)));
        assertEquals(List.of(SHOP, USER), RoleScopes.needed(roles, none, List.of("A"), false, List.of(USER, "shop > giỏ hàng", SHOP, SHOP)).stream().sorted().toList());
        assertEquals(List.of(PAY), RoleScopes.needed(roles, none, List.of("B"), false, List.of(PAY)), "said although it is off everywhere: it stays off here later as well");
        List<BranchRule> against = List.of(new BranchRule(CART, Map.of("A", true)));
        assertEquals(List.of(SHOP, CART), RoleScopes.needed(roles, against, List.of("A"), false, List.of(SHOP, CART, PAY)), "its own rule says the opposite");
        assertEquals(List.of(SHOP, PAY), RoleScopes.needed(roles, against, List.of("A"), false, List.of(SHOP, PAY)), "the branch between them was not chosen");
        assertEquals(List.of(SHOP), RoleScopes.needed(roles, against, List.of("B"), true, List.of(SHOP, CART, PAY)), "that rule is about another role");
    }

    /** With and without the rules that say nothing new: every branch ends with the same roles. 2,000 trees by chance. */
    @Test
    void leavingARuleOutChangesNothing() {
        Random x = new Random(1621);
        List<String> names = List.of("A", "B", "C");
        for (int n = 0; n < 2_000; n++) {
            List<Role> roles = names.stream().map(s -> new Role(s, x.nextBoolean(), List.of())).toList();
            List<String> all = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                all.add(all.isEmpty() || x.nextInt(3) == 0 ? "N" + i : all.get(x.nextInt(all.size())) + " > N" + i);
            }
            List<BranchRule> rules = new ArrayList<>();
            for (String b : all) {
                if (x.nextInt(3) == 0) {
                    rules.add(new BranchRule(b, Map.of(names.get(x.nextInt(3)), x.nextBoolean())));
                }
            }
            List<String> who = names.stream().filter(s -> x.nextBoolean()).toList(), to = all.stream().filter(s -> x.nextInt(2) == 0).toList();
            boolean on = x.nextBoolean();
            if (who.isEmpty()) {
                continue;
            }
            List<BranchRule> every = rules, few = rules;
            for (String b : to) {
                every = RoleScopes.withRule(every, b, who, on);
            }
            for (String b : RoleScopes.needed(roles, rules, who, on, to)) {
                few = RoleScopes.withRule(few, b, who, on);
            }
            for (String b : all) {
                assertEquals(RoleScopes.states(roles, b, every, null), RoleScopes.states(roles, b, few, null), b + " in " + all + " " + rules + " " + to);
                assertEquals(RoleScopes.states(roles, b + " > sau", every, null), RoleScopes.states(roles, b + " > sau", few, null));
            }
        }
    }

    /** What is said before is what happens: by chance, on the engine itself. */
    @Test
    void whatIsSaidBeforeIsWhatHappens() throws Exception {
        Random x = new Random(7);
        List<String> names = List.of("Admin", "NhanVien", "Khach"), branches = List.of(SHOP, CART, PAY, USER);
        try (World w = new World(dir)) {
            for (int n = 0; n < 300; n++) {
                Scope at = Scope.values()[x.nextInt(3)];
                boolean on = x.nextBoolean();
                List<String> who = names.stream().filter(s -> x.nextBoolean()).toList();
                List<ApiGroup> all = w.e.groups();
                List<?> to = at == Scope.API ? all.stream().filter(g -> x.nextInt(3) == 0).toList()
                        : at == Scope.BRANCH ? RoleScopes.needed(w.e.roles().all(), w.e.branchRules(), who, on, branches.stream().filter(s -> x.nextBoolean()).toList()) : List.of();
                int lines = all.stream().mapToInt(g -> g.results().size()).sum();
                List<String> before = w.lines();
                RoleScopes.Preview p = RoleScopes.preview(w.e.roles().all(), all, w.e.branchRules(), who, on, at, to);
                BooleanSupplier back = w.e.rolesBack();
                assertEquals(p.changed(), w.e.applyRoleScope(who, on, at, to, true), at + " " + who + " " + on + " " + to);
                assertEquals(lines + p.added() - p.removed(), w.e.groups().stream().mapToInt(g -> g.results().size()).sum());
                if (n % 3 == 0) {
                    assertTrue(back.getAsBoolean());
                    assertEquals(before, w.lines());
                }
            }
        }
    }

    /** 3,000 APIs in 400 branches, every branch ticked: a click answers at once. */
    @Test
    @Speed
    void aLargeTreeAnswersAtOnce() {
        List<ApiGroup> all = new ArrayList<>();
        List<String> branches = new ArrayList<>();
        for (int b = 0; b < 400; b++) {
            branches.add("Khu " + b / 40 + " > Trang " + b / 4 + " > Nút " + b);
        }
        for (int i = 0; i < 3_000; i++) {
            ApiGroup g = new ApiGroup(i + 1, new themythofcrawl.model.Service("api.example.test", 443, true), "GET", "/api/x" + i, "https://api.example.test/api/x" + i, "Proxy", 1, branches.get(i % 400), null, null, "10:00:00", 0L);
            g.setResults(List.of(new RoleResult("A", "A", 0, false, false, List.of())));
            all.add(g);
        }
        List<Role> roles = List.of(new Role("A", true, List.of()), new Role("B", true, List.of()));
        List<BranchRule> rules = new ArrayList<>();
        for (int b = 0; b < 400; b += 2) {
            rules.add(new BranchRule(branches.get(b), Map.of("A", true)));
        }
        long best = Long.MAX_VALUE;
        for (int n = 0; n < 6; n++) {
            long t = System.nanoTime();
            List<String> to = RoleScopes.needed(roles, rules, List.of("A"), false, branches);
            RoleScopes.Preview p = RoleScopes.preview(roles, all, rules, List.of("A"), false, Scope.BRANCH, to);
            best = Math.min(best, System.nanoTime() - t);
            assertEquals(new RoleScopes.Preview(3_000, 3_000, 3_000, 0), p);
        }
        assertTrue(best < 400_000_000L, best / 1_000_000 + " ms");
    }
}
