package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.place.PlacementBook;

/** V_16.15 (M): "Hoàn tác" after a move gives back exactly what was there, however the APIs stood before it. */
class V1615PlaceMovesTest {
    private static final String[] AT = {"Trang chủ", "Trang chủ > Tìm kiếm", "Giỏ hàng", "Giỏ hàng > button \"Thanh toán\"", "Đơn đã mua > Chi tiết"};

    private static Engine engine(int apis, Random r) {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        for (int i = 0; i < apis; i++) {
            e.setDestination(AT[r == null ? i % AT.length : r.nextInt(AT.length)]);
            V1614LinesTest.capture(e, SiteTraffic.sent(i % 3 == 0 ? "DELETE" : "GET", "shop.test", "/api/a" + i + "/list", 200, null, "{\"ok\":" + i + "}", null, Map.of(), ""));
        }
        e.setDestination(AT[0]);
        assertEquals(apis, e.groups().size());
        return e;
    }

    /** All a move can touch. */
    private static Map<String, String> state(Engine e) {
        Map<String, String> out = new TreeMap<>();
        for (ApiGroup g : e.groups()) {
            PlacementBook.Record b = e.book().get(g.bookKey());
            GroupCluster c = e.clusterOf(g.gid());
            out.put("api " + g.gid(), g.branch() + " | pending " + g.pending() + g.dupPending() + g.placeHint()
                    + " | book " + b.place + " " + b.placeConfirmed + " " + b.originGid + " " + b.originBranch
                    + " | group " + (c == null ? "-" : c.branchPath() + "/" + c.name() + "/" + c.colorKey() + new TreeSet<>(c.gids())));
        }
        out.put("branches", new TreeSet<>(e.branches().stream().map(b -> b.name()).toList()).toString());
        out.put("places", new TreeSet<>(e.knownPaths()).toString());
        out.put("target", e.activeBranch().name());
        return out;
    }

    @Test
    void anyMoveCanBeTakenBackToTheLetter() {
        int already = 0;
        int newBranches = 0;
        int bundles = 0;
        for (int seed = 0; seed < 120; seed++) {
            Random r = new Random(seed);
            Engine e = engine(4 + r.nextInt(9), r);
            try {
                List<ApiGroup> gs = new ArrayList<>(e.groups());
                for (int i = r.nextInt(4); i > 0; i--) {                       // some history before the move
                    e.moveToPath(some(gs, r), AT[r.nextInt(AT.length)], "trước đó");
                }
                for (int i = r.nextInt(3); i > 0; i--) {
                    ApiGroup g = gs.get(r.nextInt(gs.size()));
                    e.createCluster(g.branch(), "Nhóm " + i, "teal", gs.stream().filter(o -> Hierarchy.same(o.branch(), g.branch())).limit(1 + r.nextInt(3)).toList());
                }
                for (ApiGroup g : gs) {
                    if (r.nextInt(4) == 0) {
                        g.setPlaceHint(new PlaceHint(g.branch(), AT[r.nextInt(AT.length)], false, 1));
                        g.setDupPending(r.nextBoolean());
                        g.setPending(true);
                        e.book().setPending(g.bookKey(), true);
                    }
                }
                Map<String, String> before = state(e);
                String to = AT[r.nextInt(AT.length)] + (r.nextInt(3) == 0 ? " > Mới " + seed + (r.nextBoolean() ? " > Sâu hơn" : "") : "");
                List<ApiGroup> moving = some(gs, r);
                already += (int) moving.stream().filter(g -> Hierarchy.same(g.branch(), to)).count();
                bundles += (int) moving.stream().filter(g -> e.clusterOf(g.gid()) != null).count();
                PlaceMoves.Done d = e.moves().move(moving, to, null, "thử");
                newBranches += d.added.size();
                assertTrue(moving.stream().allMatch(g -> Hierarchy.same(g.branch(), to) && !g.pending()), "seed " + seed);
                assertEquals(d.moved, e.moves().undo(d), "seed " + seed);
                assertEquals(before, state(e), "seed " + seed + ": " + moving.size() + " API to " + to);
                assertEquals(0, e.moves().undo(d), "only once");
                assertEquals(before, state(e), "seed " + seed);
            } finally {
                e.close();
            }
        }
        assertTrue(already > 30 && newBranches > 30 && bundles > 30, already + " " + newBranches + " " + bundles);
    }

    private static List<ApiGroup> some(List<ApiGroup> gs, Random r) {
        List<ApiGroup> out = new ArrayList<>(gs.stream().filter(g -> r.nextInt(3) > 0).toList());
        return out.isEmpty() ? List.of(gs.get(0)) : out;
    }

    /** The old way back went one step back in the history of each API: one that did not move left the branch it was in. */
    @Test
    void anApiThatWasThereAlreadyStaysThere() {
        Engine e = engine(2, null);
        try {
            ApiGroup a = e.groups().get(0);
            ApiGroup b = e.groups().get(1);
            e.moveToPath(List.of(a), "Giỏ hàng", "");
            PlaceMoves.Done d = e.moves().move(List.of(a, b), "Giỏ hàng", null, "");
            assertEquals(1, d.moved);
            assertEquals(1, e.moves().undo(d));
            assertEquals("Giỏ hàng", a.branch());
            assertEquals("Trang chủ > Tìm kiếm", b.branch());
        } finally {
            e.close();
        }
    }

    @Test
    void whatWasDoneSinceIsNotTouched() {
        Engine e = engine(4, null);
        try {
            List<ApiGroup> gs = List.copyOf(e.groups());
            PlaceMoves.Done d = e.moves().move(gs, "Trang chủ > Kho", null, "");
            assertEquals(List.of("Trang chủ > Kho"), d.added);
            e.moveToPath(List.of(gs.get(1)), "Đơn đã mua > Chi tiết", "sau đó");
            e.remove(List.of(gs.get(2)), "sau đó");
            V1614LinesTest.capture(e, SiteTraffic.sent("GET", "shop.test", "/api/zz/list", 200, null, "{}", null, Map.of(), ""));
            ApiGroup later = e.groups().get(e.groups().size() - 1);
            e.moveToPath(List.of(later), "Trang chủ > Kho", "");
            assertEquals(2, e.moves().undo(d));
            assertEquals("Trang chủ", gs.get(0).branch());
            assertEquals("Đơn đã mua > Chi tiết", gs.get(1).branch());
            assertNull(e.group(gs.get(2).gid()));
            assertTrue(e.knownPaths().contains("Trang chủ > Kho"), "another API is in it now");
            assertEquals("Trang chủ > Kho", later.branch());
        } finally {
            e.close();
        }
    }

    @Test
    void aBranchMadeByTheMoveStaysWhenItIsTheTarget() {
        Engine e = engine(2, null);
        try {
            PlaceMoves.Done d = e.moves().move(e.groups(), "Kho > Kệ > Hộp", "button", "");
            assertEquals(List.of("Kho", "Kho > Kệ", "Kho > Kệ > Hộp"), d.added);
            assertEquals("button", e.nodeTypeOf("Kho > Kệ > Hộp").id());
            e.setDestination("Kho > Kệ");
            e.moves().undo(d);
            assertTrue(e.knownPaths().contains("Kho > Kệ"), "requests go there");
            assertFalse(e.knownPaths().contains("Kho > Kệ > Hộp"));
            assertNotNull(e.activeBranch());
            assertEquals("Kho > Kệ", e.activeBranch().name());
        } finally {
            e.close();
        }
    }
}
