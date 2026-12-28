package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.core.ExpectedAccess;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Branch;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.Service;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.FileStorage;

/** V_16.21 (O4.4): renaming and deleting branches, deleting APIs, and taking exactly that back. */
@ExtendWith(NoHiddenErrors.class)
class V1621BranchUndoTest {
    private static final String CART = "Cửa hàng > Giỏ hàng", PAY = CART + " > Thanh toán", ORDER = "Cửa hàng > Đơn hàng";

    static final class Site implements Bridge {
        @Override
        public Sent send(Service s, byte[] request) {
            return new Sent("HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.UTF_8), 1, null);
        }

        @Override
        public void toRepeater(Service s, byte[] request, String caption) {
        }

        @Override
        public boolean inScope(String url) {
            return true;
        }

        @Override
        public void out(String line) {
        }

        @Override
        public void err(String line) {
        }
    }

    record Open(Engine e) implements AutoCloseable {
        @Override
        public void close() {
            e.close();
        }
    }

    static Open open(Storage st) {
        return new Open(engine(st));
    }

    private static Engine engine(Storage st) {
        Engine e = new Engine(new Site(), Prefs.memory(), RoleRules.INSTANCE);
        e.open(st);
        themythofcrawl.core.Config k = e.config().copy();
        k.captureEnabled = true;
        k.autoSend = false;
        k.confirmNewApis = false;
        e.applyConfig(k);
        e.roles().setAll(List.of(new Role("Admin", true, List.of(HeaderRule.of("Authorization", "Bearer A", "REPLACE"))),
                new Role("Khach", true, List.of(HeaderRule.of("Authorization", "", "REMOVE")))));
        return e;
    }

    static ApiGroup api(Engine e, String branch, String path) {
        byte[] req = ("GET " + path + " HTTP/1.1\r\nHost: shop.example.test\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] resp = ("HTTP/1.1 200 OK\r\n\r\n{\"p\":\"" + path + "\"}").getBytes(StandardCharsets.UTF_8);
        return e.process(new Engine.Message(new Service("shop.example.test", 443, true), req, resp, "https://shop.example.test" + path), "Proxy", true,
                e.findOrCreateBranch(branch, false).id());
    }

    /** Everything that hangs on branches and APIs, without the diary of what happened. */
    @SuppressWarnings("unchecked")
    static String state(Engine e) {
        Map<String, Object> m = Json.parseObject(e.stateJson()), out = new TreeMap<>();
        for (String k : List.of("branches", "active_branch", "recent_dest", "seen_gid", "path_node_types", "path_colors", "branch_rules", "clusters", "pins")) {
            out.put(k, k.startsWith("path") || k.equals("seen_gid") ? new TreeMap<>(Json.obj(m, k)) : m.get(k));
        }
        out.put("seen", Json.list(m, "seen").stream().map(String::valueOf).sorted().toList());
        Map<String, Object> places = new TreeMap<>();
        Json.obj(Json.parseObject(Json.str(m, "places", "{}")), "entries").forEach((k, v) -> {
            Map<String, Object> r = new TreeMap<>((Map<String, Object>) v);
            r.remove("history");
            places.put(k, r);
        });
        out.put("places", places);
        out.put("expected", Json.parse(e.expectedAccess().toJson()));
        out.put("gates", e.actionPolicyLedger().all().stream().map(p -> p.name() + " " + p.targetBranches()).toList());
        List<Object> gs = new ArrayList<>();
        for (ApiGroup g : e.allGroups().stream().sorted(java.util.Comparator.comparingInt(ApiGroup::gid)).toList()) {
            gs.add(g.gid() + " " + g.branchId() + " " + g.branch() + " " + g.path() + " n" + g.dupNo() + "/" + g.dupTotal() + (g.hidden() ? " hidden" : "")
                    + (g.pending() ? " pending" : "") + (g.dupPending() ? " dup" : "") + " in" + g.foldedInto() + " " + g.results().size());
        }
        out.put("groups", gs);
        out.put("order", e.groups().stream().map(ApiGroup::gid).toList());
        return Json.write(out).replace(",\"", ",\n\"").replace("\",", "\",\n");
    }

    private static void shop(Engine e) {
        api(e, CART, "/api/cart");
        api(e, CART, "/api/cart/items");
        api(e, PAY, "/api/pay");
        api(e, ORDER, "/api/orders");
        api(e, "Cửa hàng", "/api/shop");
        e.setDestination(PAY);
        e.setPathNodeType(CART, "icon");
        e.setBranchColor(PAY, "teal");
        e.applyRoleScope(List.of("Khach"), false, themythofcrawl.model.RoleScopes.Scope.BRANCH, List.of(CART), true);
        e.expectedAccess().put(new ExpectedAccess.Rule(PAY, Set.of("Admin"), "chỉ admin"));
        e.gate().branch(CART, ActionPolicy.ProxyEffect.INTERCEPT_WAIT);
        ActionPolicy named = e.gate().ofBranch(CART).on(List.of(CART), "Chặn chờ duyệt nhánh " + CART);
        e.actionPolicyLedger().upsert(named);
        e.createCluster(CART, "Nhóm giỏ", "accent", e.groupsUnder(CART).stream().filter(g -> g.branch().equals(CART)).toList());
        e.hide(List.of(api(e, CART, "/api/cart/old")), "x");
        List.of(PAY, ORDER, CART).forEach(e.pins()::pin);
    }

    @Test
    void everythingThatHangsOnTheNameGoesAlong() {
        try (Open w = open(new MemoryStorage())) {
            Engine e = w.e;
            shop(e);
            String before = state(e);
            BranchEdits.Done d = e.edits().rename(CART, "Cửa hàng > Giỏ");
            assertEquals(3, d.apis);
            assertFalse(d.merged);
            assertEquals(0, e.allGroups().stream().filter(g -> g.branch().contains("Giỏ hàng")).count(), "the one put aside too");
            assertEquals("Cửa hàng > Giỏ > Thanh toán", e.activeBranch().name());
            assertEquals("icon", e.explicitNodeTypeId("Cửa hàng > Giỏ"));
            assertEquals("teal", e.explicitBranchColor("Cửa hàng > Giỏ > Thanh toán"));
            assertEquals("Cửa hàng > Giỏ", e.branchRules().get(0).prefix());
            assertEquals("Cửa hàng > Giỏ > Thanh toán", e.expectedAccess().rules().get(0).branchPrefix(), "Quyền mong đợi was lost with the old name");
            assertEquals(Set.of("Cửa hàng > Giỏ"), e.actionPolicyLedger().all().get(0).targetBranches(), "and so was the rule that holds requests");
            assertEquals("Chặn chờ duyệt nhánh Cửa hàng > Giỏ", e.actionPolicyLedger().all().get(0).name());
            assertFalse(state(e).contains("Giỏ hàng"), state(e));
            assertTrue(e.edits().undo(d));
            assertEquals(before, state(e));
            assertTrue(e.edits().undo(d), "twice does nothing");
            assertEquals(before, state(e));
        }
    }

    @Test
    void twoBranchesBecomeOneAndTwoAgain() {
        try (Open w = open(new MemoryStorage())) {
            Engine e = w.e;
            shop(e);
            api(e, ORDER + " > Thanh toán", "/api/orders/pay");
            e.setPathNodeType(ORDER, "button");
            e.applyRoleScope(List.of("Khach"), true, themythofcrawl.model.RoleScopes.Scope.BRANCH, List.of(ORDER), true);
            String before = state(e);
            BranchEdits.Done d = e.edits().rename(CART, ORDER);
            assertTrue(d.merged);
            assertEquals(1, e.branches().stream().filter(b -> b.name().equals(ORDER)).count(), "there were two branches of one name");
            assertEquals(1, e.branches().stream().filter(b -> b.name().equals(ORDER + " > Thanh toán")).count());
            assertEquals(ORDER + " > Thanh toán", e.activeBranch().name());
            assertEquals("button", e.explicitNodeTypeId(ORDER), "what was there already says how it looks");
            for (ApiGroup g : e.allGroups()) {
                assertEquals(g.branch(), e.branch(g.branchId()).name());
            }
            assertEquals(Map.of("Khach", true), e.branchRules().get(0).roles());
            assertEquals(1, e.branchRules().size());
            ApiGroup late = api(e, ORDER, "/api/orders/late");
            assertTrue(e.edits().undo(d));
            assertEquals(ORDER, late.branch(), "captured into the branch that was there");
            e.remove(List.of(late), "");
            e.book().forget(late.bookKey());
            assertEquals(before, state(e));
        }
    }

    @Test
    void whatWasCapturedMeanwhileComesBackWithTheBranch() {
        try (Open w = open(new MemoryStorage())) {
            Engine e = w.e;
            shop(e);
            BranchEdits.Done d = e.edits().rename(CART, "Khác > Giỏ");
            ApiGroup late = api(e, "Khác > Giỏ", "/api/late");
            ApiGroup below = api(e, "Khác > Giỏ > Mới", "/api/below");
            ApiGroup away = e.groupsUnder("Khác > Giỏ").get(0);
            e.moveToPath(List.of(away), ORDER, "x");
            e.setPathNodeType("Khác > Giỏ", "tab");
            assertTrue(e.edits().undo(d));
            assertEquals(CART, late.branch());
            assertEquals(CART + " > Mới", below.branch());
            assertEquals(CART + " > Mới", e.book().get(below.bookKey()).place);
            assertEquals(ORDER, away.branch(), "moved by hand since: stays there");
            assertEquals(PAY, e.activeBranch().name());
            for (ApiGroup g : e.allGroups()) {
                assertEquals(g.branch(), e.branch(g.branchId()).name());
            }
        }
    }

    @Test
    void aBranchGoesAndItsApisMoveUp() {
        try (Open w = open(new MemoryStorage())) {
            Engine e = w.e;
            shop(e);
            String before = state(e);
            BranchEdits.Done d = e.edits().delete(CART, false);
            assertEquals(3, d.apis);
            assertEquals("Cửa hàng", e.activeBranch().name(), "new requests go to the branch above, not to any other");
            assertTrue(e.allGroups().stream().noneMatch(g -> g.branch().startsWith(CART)));
            assertTrue(e.branches().stream().noneMatch(b -> b.name().startsWith(CART)));
            assertNull(e.explicitNodeTypeId(CART));
            assertTrue(e.edits().undo(d));
            assertEquals(before, state(e));
        }
    }

    @Test
    void aBranchGoesWithItsApis(@TempDir Path dir) {
        try (Open w = open(new FileStorage(dir, "x"))) {
            Engine e = w.e;
            shop(e);
            e.flush();
            String before = state(e);
            byte[] had = Blob.bytesOf(e.groupsUnder(PAY).get(0).origResponse());
            BranchEdits.Done d = e.edits().delete(CART, true);
            assertEquals(2, e.groups().size());
            assertEquals(0, e.hiddenGroups().size(), "what was put aside in it is not left over");
            e.flush();                                       // saved while it can still be taken back
            assertTrue(e.edits().undo(d));
            assertEquals(before, state(e));
            org.junit.jupiter.api.Assertions.assertArrayEquals(had, Blob.bytesOf(e.groupsUnder(PAY).get(0).origResponse()), "their files are still there");
        }
    }

    @Test
    void deletedApisAndTheirFiles(@TempDir Path dir) {
        long[] now = {1_000};
        List<Integer> left;
        try (Open w = open(new FileStorage(dir, "x"))) {
            Engine e = w.e;
            shop(e);
            e.removals().clock = () -> now[0];
            ApiGroup a = e.groups().get(0), b = e.groups().get(1);
            Removals.Done d = e.removals().remove(List.of(a), ""), last = e.removals().remove(List.of(b), "");
            assertEquals(1, d.size());
            e.flush();
            assertTrue(dir.resolve("requests").toFile().exists() || dir.toFile().list().length > 0);
            now[0] += Removals.KEEP_MS;
            e.flush();
            assertEquals(0, e.removals().undo(d), "too late");
            assertEquals(0, e.removals().undo(last));
            Removals.Done again = e.removals().remove(List.of(e.groups().get(0)), "");
            assertEquals(1, e.removals().undo(again));
            e.removals().remove(List.of(e.groups().get(0)), "");
            left = e.allGroups().stream().map(ApiGroup::gid).sorted().toList();
        }
        try (Open w = open(new FileStorage(dir, "x"))) {
            Engine e = w.e;
            assertEquals(left, e.allGroups().stream().map(ApiGroup::gid).sorted().toList(), "closing ends the time to take back");
        }
    }

    /** JCrawl was killed two seconds after a delete. */
    @Test
    void deletedStaysDeletedAfterACrash(@TempDir Path dir, @TempDir Path copy) throws Exception {
        try (Open w = open(new FileStorage(dir, "x"))) {
            Engine e = w.e;
            shop(e);
            e.flush();
            ApiGroup g = e.groups().get(0);
            e.removals().remove(List.of(g), "");
            e.flush();
            try (var s = java.nio.file.Files.walk(dir)) {
                for (Path p : s.toList()) {
                    Path to = copy.resolve(dir.relativize(p).toString());
                    if (java.nio.file.Files.isDirectory(p)) {
                        java.nio.file.Files.createDirectories(to);
                    } else if (!p.getFileName().toString().contains("lock")) {
                        java.nio.file.Files.copy(p, to);
                    }
                }
            }
            try (Open w2 = open(new FileStorage(copy, "x"))) {
                Engine next = w2.e;
                assertNull(next.group(g.gid()));
                assertEquals(e.allGroups().size(), next.allGroups().size());
                next.flush();
            }
            assertEquals(1, e.removals().undo(e.removals().remove(List.of(e.groups().get(0)), "")));
        }
    }

    @Test
    void theFirstOfSeveralCaptures() {
        try (Open w = open(new MemoryStorage())) {
            Engine e = w.e;
            themythofcrawl.core.Config k = e.config().copy();
            k.dedupPerBranch = true;
            e.applyConfig(k);
            ApiGroup one = api(e, CART, "/api/x"), two = api(e, ORDER, "/api/x"), three = api(e, PAY, "/api/x");
            assertNotNull(two);
            assertNotNull(three);
            assertTrue(e.isOrigin(one));
            String before = state(e);
            Removals.Done d = e.removals().remove(List.of(one), "");
            assertTrue(e.isOrigin(two));
            assertEquals(1, e.removals().undo(d));
            assertEquals(before, state(e));
            assertSame(one, e.originOf(one.bookKey()));

            Removals.Done all = e.removals().remove(List.of(one, two, three), "");
            ApiGroup late = api(e, "Khác", "/api/x");
            assertNotNull(late, "captured again while they were gone");
            assertEquals(3, e.removals().undo(all));
            assertEquals(List.of(1, 2, 3, 4), List.of(one.dupNo(), two.dupNo(), three.dupNo(), late.dupNo()));
            assertEquals(4, late.dupTotal());
            assertTrue(e.isOrigin(one));
        }
    }

    @Test
    void theDeletedNumberIsNotGivenAway() {
        try (Open w = open(new MemoryStorage())) {
            Engine e = w.e;
            shop(e);
            Removals.Done d = e.removals().remove(List.of(e.groups().get(0)), "");
            e.clearAll();
            ApiGroup g = api(e, CART, "/api/first");
            assertEquals(1, g.gid());
            assertEquals(0, e.removals().undo(d), "the workspace was emptied since");
            assertSame(g, e.group(1));
            Removals.Done old = e.removals().remove(List.of(g), "");
            e.open(new MemoryStorage());
            assertEquals(0, e.removals().undo(old), "another workspace is open");
            assertEquals(0, e.allGroups().size());
        }
    }

    /** Workspaces made at random, each changed at random; every change is taken back and nothing may be different. */
    @Test
    void anythingAtRandomComesBackExactly() {
        int[] kinds = new int[4];
        for (int seed = 0; seed < Integer.getInteger("seeds", 150); seed++) {
            Random r = new Random(seed);
            try (Open w = open(new MemoryStorage())) {
                Engine e = w.e;
                some(e, r);
                for (int step = 0; step < 12; step++) {
                    String before = state(e);
                    Change c = change(e, r);
                    sound(e, "seed " + seed + ", step " + step + ", " + c.what);
                    if (r.nextInt(4) > 0) {
                        kinds[state(e).equals(before) ? 3 : c.what.startsWith("remove") ? 0 : c.what.startsWith("rename") ? 1 : 2]++;
                        c.back.run();
                        same(before, state(e), "seed " + seed + ", step " + step + ", " + c.what);
                    }
                }
            }
        }
        for (int i = 0; i < 3; i++) {
            assertTrue(kinds[i] > 200, java.util.Arrays.toString(kinds) + ": hardly anything was tried");
        }
    }

    /** The user goes on working, then presses "Hoàn tác": nothing is lost, nothing ends up nowhere. */
    @Test
    void workInBetweenIsNotLost() {
        for (int seed = 1000; seed < 1000 + Integer.getInteger("seeds", 200); seed++) {
            Random r = new Random(seed);
            try (Open w = open(new MemoryStorage())) {
                Engine e = w.e;
                some(e, r);
                for (int step = 0; step < 5; step++) {
                    Set<Integer> want = new java.util.TreeSet<>();
                    e.allGroups().forEach(g -> want.add(g.gid()));
                    Change c = change(e, r);
                    String all = "seed " + seed + ", step " + step + ": " + c.what;
                    for (int i = r.nextInt(6); i > 0; i--) {
                        ApiGroup one = e.groups().isEmpty() ? null : e.groups().get(r.nextInt(e.groups().size()));
                        String at = any(e, r);
                        switch (one == null ? 0 : r.nextInt(7)) {
                            case 0 -> {
                                ApiGroup g = api(e, r.nextBoolean() ? at : path(NAMES, r), "/api/late/" + "abcdefgh".charAt(r.nextInt(8)));
                                if (g != null) {
                                    want.add(g.gid());
                                }
                            }
                            case 1 -> e.moveToPath(List.of(one), at, "");
                            case 2 -> {
                                e.remove(List.of(one), "");
                                want.remove(one.gid());
                            }
                            case 3 -> e.setPathNodeType(at, "icon");
                            case 4 -> e.setDestination(path(NAMES, r));
                            case 5 -> all += "; " + change(e, new Random(r.nextInt()), false).what;
                            default -> e.createCluster(one.branch(), "Sau", "accent", List.of(one));
                        }
                    }
                    c.back.run();
                    sound(e, all);
                    assertEquals(want.toString(), e.allGroups().stream().map(ApiGroup::gid).sorted().toList().toString(), all);
                }
            }
        }
    }

    private static void same(String before, String after, String what) {
        List<String> a = before.lines().filter(l -> !l.isEmpty()).toList(), b = after.lines().filter(l -> !l.isEmpty()).toList();
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
            if (i >= a.size() || i >= b.size() || !a.get(i).equals(b.get(i))) {
                assertEquals(String.join(" ", a.subList(Math.max(0, i - 6), Math.min(a.size(), i + 6))),
                        String.join(" ", b.subList(Math.min(b.size(), Math.max(0, i - 6)), Math.min(b.size(), i + 6))), what);
            }
        }
    }

    private static final String[] NAMES = {"A", "B", "C", "a"};

    private record Change(String what, Runnable back) {
    }

    private static void some(Engine e, Random r) {
        themythofcrawl.core.Config k = e.config().copy();
        k.dedupPerBranch = r.nextInt(3) == 0;
        k.dupNewPlace = r.nextInt(3) > 0;
        k.confirmNewApis = r.nextInt(3) == 0;
        e.applyConfig(k);
        for (int i = 0; i < 25; i++) {
            api(e, path(NAMES, r), "/api/" + "abcdefgh".charAt(r.nextInt(8)) + "/" + "xyz".charAt(r.nextInt(3)));
        }
        for (int i = 0; i < 9; i++) {
            String at = any(e, r);
            switch (r.nextInt(8)) {
                case 0 -> e.setPathNodeType(at, "tab");
                case 1 -> e.setBranchColor(at, "teal");
                case 2 -> e.applyRoleScope(List.of("Khach"), r.nextBoolean(), themythofcrawl.model.RoleScopes.Scope.BRANCH, List.of(at), false);
                case 3 -> e.expectedAccess().put(new ExpectedAccess.Rule(at, Set.of("Admin"), ""));
                case 4 -> e.hide(e.groupsUnder(at).stream().limit(2).toList(), "");
                case 5 -> e.gate().branch(at, ActionPolicy.ProxyEffect.INTERCEPT_WAIT);
                case 6 -> e.moveToPath(e.groupsUnder(at).stream().limit(2).toList(), any(e, r), "");
                default -> e.setDestination(at);
            }
            List<ApiGroup> in = e.groups().stream().filter(g -> g.branch().equals(at)).toList();
            if (in.size() > 1) {
                e.createCluster(at, "N" + i, "accent", in.subList(0, 1 + r.nextInt(in.size())));
            }
        }
    }

    private static Change change(Engine e, Random r) {
        return change(e, r, true);
    }

    /** One rename or delete; {@code lose}: APIs may go too. */
    private static Change change(Engine e, Random r, boolean lose) {
        String at = any(e, r);
        if (lose && r.nextInt(3) == 0 && !e.groups().isEmpty()) {
            List<ApiGroup> gs = new ArrayList<>(e.groups());
            java.util.Collections.shuffle(gs, r);
            List<ApiGroup> some = List.copyOf(gs.subList(0, Math.min(gs.size(), 1 + r.nextInt(5))));
            Removals.Done d = e.removals().remove(some, "");
            return new Change("remove " + some.stream().map(ApiGroup::gid).toList(), () -> e.removals().undo(d));
        }
        if (r.nextBoolean()) {
            String to = r.nextInt(4) == 0 ? any(e, r) : path(NAMES, r);
            BranchEdits.Done d = e.edits().rename(at, to);
            return new Change("rename " + at + " to " + to, () -> e.edits().undo(d));
        }
        boolean with = lose && r.nextBoolean();
        BranchEdits.Done d = e.edits().delete(at, with);
        return new Change("delete " + at + (with ? " with its APIs" : ""), () -> e.edits().undo(d));
    }

    /** One branch for each name, every API in one that is there, every group with APIs of its branch. */
    private static void sound(Engine e, String what) {
        List<String> names = e.branches().stream().map(b -> Hierarchy.key(b.name())).toList();
        assertEquals(names.size(), Set.copyOf(names).size(), what + ": " + names);
        for (ApiGroup g : e.allGroups()) {
            Branch b = e.branch(g.branchId());
            assertNotNull(b, what + ": API " + g.gid() + " in " + g.branch());
            assertEquals(b.name(), g.branch(), what + ": API " + g.gid());
            assertTrue(g.bookKey() == null || e.copiesOf(g.bookKey()).contains(g), what);
            assertTrue(g.dupTotal() == e.copiesOf(g.bookKey()).size(), what);
        }
        assertNotNull(e.activeBranch(), what);
        Set<Integer> grouped = new java.util.HashSet<>();
        for (themythofcrawl.model.GroupCluster c : e.clusters()) {
            for (int id : c.gids()) {
                assertTrue(grouped.add(id), what + ": API " + id + " is in two groups");
                assertNotNull(e.group(id), what + ": API " + id + " of group " + c.name());
            }
        }
    }

    private static String path(String[] names, Random r) {
        List<String> l = new ArrayList<>();
        for (int i = 0, n = 1 + r.nextInt(3); i < n; i++) {
            l.add(names[r.nextInt(names.length)]);
        }
        return Hierarchy.join(l);
    }

    private static String any(Engine e, Random r) {
        List<String> all = new ArrayList<>(e.knownPaths());
        return all.get(r.nextInt(all.size()));
    }
}
