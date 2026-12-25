package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;

/** V_16.21: the log of what was found, and the words and kinds that every page of Thu thập shares. */
class V1621TimeLogTest {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private static long at(int day, int hour, int min) {
        return LocalDateTime.of(2026, 3, day, hour, min).atZone(VN).toInstant().toEpochMilli();
    }

    private static ApiGroup g(int gid, String branch, long ms) {
        return new ApiGroup(gid, new Service("shop.test", 443, true), "GET", "/api/" + gid, "https://shop.test/api/" + gid, "Proxy", 1, branch, null, null, "", ms);
    }

    private static List<List<Integer>> ids(List<TimeLog.Run> of) {
        return of.stream().map(r -> r.apis().stream().map(ApiGroup::gid).toList()).toList();
    }

    @Test
    void theNewestIsOnTopAndComingBackIsAnotherRun() {
        List<ApiGroup> l = List.of(g(1, "Trang chủ", at(5, 9, 0)), g(2, "Trang chủ", at(5, 9, 1)), g(3, "Giỏ hàng", at(5, 9, 2)), g(4, "Trang chủ", at(5, 9, 3)));
        List<TimeLog.Run> r = TimeLog.runs(l, VN);
        assertEquals(List.of(List.of(4), List.of(3), List.of(2, 1)), ids(r));
        assertEquals(List.of("r4", "r3", "r1"), r.stream().map(TimeLog.Run::id).toList());
        assertEquals(at(5, 9, 0), r.get(2).from());
        assertEquals(at(5, 9, 1), r.get(2).to());
        assertTrue(TimeLog.runs(List.of(), VN).isEmpty());
    }

    @Test
    void aRunKeepsItsNameWhileItGrowsSoAClosedOneStaysClosed() {
        List<ApiGroup> l = new ArrayList<>(List.of(g(7, "A", at(5, 9, 0))));
        String id = TimeLog.runs(l, VN).get(0).id();
        for (int i = 8; i < 40; i++) {
            l.add(g(i, i % 2 == 0 ? "A" : " a ", at(5, 9, i)));       // the same branch however it is written
            assertEquals(1, TimeLog.runs(l, VN).size());
            assertEquals(id, TimeLog.runs(l, VN).get(0).id());
        }
    }

    @Test
    void aLongRestAndMidnightStartAnotherRun() {
        assertEquals(1, TimeLog.runs(List.of(g(1, "A", at(5, 9, 0)), g(2, "A", at(5, 9, 30))), VN).size());
        assertEquals(2, TimeLog.runs(List.of(g(1, "A", at(5, 9, 0)), g(2, "A", at(5, 9, 31))), VN).size());
        assertEquals(2, TimeLog.runs(List.of(g(1, "A", at(5, 23, 58)), g(2, "A", at(6, 0, 1))), VN).size());
        // the same two moments are one day somewhere else
        assertEquals(1, TimeLog.runs(List.of(g(1, "A", at(5, 23, 58)), g(2, "A", at(6, 0, 1))), ZoneId.of("Asia/Tokyo")).size());
    }

    @Test
    void whatHasNoTimeIsLastAndIsInNoDay() {
        List<ApiGroup> l = List.of(g(9, "A", 0), g(1, "A", at(5, 9, 0)), g(8, "A", -4), g(2, "A", at(4, 9, 0)));
        List<TimeLog.Run> r = TimeLog.runs(l, VN);
        assertEquals(List.of(List.of(1), List.of(2), List.of(9, 8)), ids(r));
        assertNull(r.get(2).day(VN));
        assertEquals(0, r.get(2).from());
        var days = TimeLog.days(l, VN);
        assertEquals(List.of(LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 4)), new ArrayList<>(days.keySet()));
        assertEquals(2, days.values().stream().mapToInt(x -> x).sum());
        assertNull(TimeLog.day(0, VN));
    }

    /** Whatever the order they come in: nothing is lost, nothing is there twice, no two neighbours could have been one. */
    @Test
    void anyOrderGivesTheSameLog() {
        Random rnd = new Random(1621);
        for (int round = 0; round < 60; round++) {
            List<ApiGroup> l = new ArrayList<>();
            int n = rnd.nextInt(120);
            for (int i = 1; i <= n; i++) {
                l.add(g(i, "Nhánh " + rnd.nextInt(4), rnd.nextInt(9) == 0 ? 0 : at(1 + rnd.nextInt(4), rnd.nextInt(24), rnd.nextInt(60))));
            }
            List<TimeLog.Run> a = TimeLog.runs(l, VN);
            List<ApiGroup> mixed = new ArrayList<>(l);
            Collections.shuffle(mixed, rnd);
            assertEquals(ids(a), ids(TimeLog.runs(mixed, VN)));
            Set<Integer> seen = new HashSet<>();
            long last = Long.MAX_VALUE;
            for (TimeLog.Run r : a) {
                for (ApiGroup g : r.apis()) {
                    assertTrue(seen.add(g.gid()));
                    assertTrue(g.createdMillis() <= last);
                    last = g.createdMillis();
                    assertEquals(r.branch(), g.branch());
                }
            }
            assertEquals(n, seen.size());
            assertEquals(a.size(), a.stream().map(TimeLog.Run::id).distinct().count());
        }
    }

    // ------------------------------------------------------------------ kinds and words
    private static RoleResult role(String name, Integer status, String state) {
        RoleResult r = new RoleResult(name, name, 0, false, false, List.of());
        r.setStatus(status);
        r.setLength(status == null ? null : 10);
        r.setState(state);
        return r;
    }

    private static ApiGroup with(RoleResult... rs) {
        ApiGroup g = g(1, "A", at(5, 9, 0));
        g.setOrigMeta(200, 10);
        g.setResults(List.of(rs));
        Audit.recalc(g);
        return g;
    }

    private static RoleResult done(String name, int status) {
        return role(name, status, ResultState.DONE);
    }

    @Test
    void whatTheRolesSaidInWords() {
        assertEquals("Lúc crawl gọi được", ApiLook.words(with()));
        assertEquals("Chưa gửi", ApiLook.words(with(role("a", null, ResultState.NOT_SENT), role("b", null, ResultState.NOT_SENT))));
        assertEquals("Đang gửi", ApiLook.words(with(role("a", null, ResultState.QUEUED))));
        assertEquals("1 gọi được", ApiLook.words(with(done("a", 200))));
        assertEquals("Cả 2 gọi được", ApiLook.words(with(done("a", 200), done("b", 204))));
        assertEquals("Cả 2 bị chặn", ApiLook.words(with(done("a", 401), done("b", 403))));
        assertEquals("1 gọi được, 1 bị chặn", ApiLook.words(with(done("a", 200), done("b", 403))));
        assertEquals("1 gọi được, 1 chưa gửi", ApiLook.words(with(done("a", 200), role("b", null, ResultState.NOT_SENT))));
        assertEquals("1 gọi được, 1 đang gửi", ApiLook.words(with(done("a", 200), role("b", null, ResultState.SENDING))));
        assertEquals("1 gọi được, 1 bị chặn, 2 lỗi, 1 trả mã 4xx, 1 chuyển hướng", ApiLook.words(with(done("a", 200), done("b", 403), done("c", 500),
                role("d", null, ResultState.ERROR), done("e", 404), done("f", 302))));
    }

    @Test
    void aRoleInWords() {
        ApiGroup g = with();
        assertEquals("03_User: Chưa gửi", ApiLook.roleWords(g, role("03_User", null, ResultState.NOT_SENT)));
        assertEquals("03_User: Đang gửi", ApiLook.roleWords(g, role("03_User", null, ResultState.SENDING)));
        RoleResult bad = role("03_User", null, ResultState.ERROR);
        assertEquals("03_User: Không gửi được", ApiLook.roleWords(g, bad));
        bad.setError("hết thời gian chờ");
        assertEquals("03_User: Không gửi được, hết thời gian chờ", ApiLook.roleWords(g, bad));
        String s = ApiLook.roleWords(g, done("03_User", 403));
        assertTrue(s.startsWith("03_User: ") && s.contains("403") && s.endsWith(", 10 B") && s.indexOf("403") == s.lastIndexOf("403"), s);
    }

    /** The number on a chip is how many rows are left after a click on it, and the kinds that exclude each other do. */
    @Test
    void theNumbersAreTheRows() {
        Random rnd = new Random(7);
        List<ApiGroup> l = new ArrayList<>();
        int[] codes = {200, 200, 204, 301, 401, 403, 404, 500, 503};
        for (int i = 0; i < 400; i++) {
            RoleResult[] rs = new RoleResult[rnd.nextInt(5)];
            for (int k = 0; k < rs.length; k++) {
                rs[k] = switch (rnd.nextInt(5)) {
                    case 0 -> role("r" + k, null, ResultState.NOT_SENT);
                    case 1 -> role("r" + k, null, ResultState.ERROR);
                    default -> done("r" + k, codes[rnd.nextInt(codes.length)]);
                };
            }
            l.add(with(rs));
        }
        var n = ApiLook.count(l);
        assertEquals(List.of(ApiLook.values()), new ArrayList<>(n.keySet()));
        for (ApiLook k : ApiLook.values()) {
            assertEquals(l.stream().filter(k::is).count(), (long) n.get(k), k.label);
        }
        for (ApiGroup g : l) {
            assertFalse(ApiLook.FINE.is(g) && (ApiLook.LOOK.is(g) || ApiLook.BROKEN.is(g) || ApiLook.UNSENT.is(g)), ApiLook.words(g));
            assertFalse(ApiLook.words(g).isBlank());
        }
        assertTrue(n.get(ApiLook.BROKEN) > 0 && n.get(ApiLook.LOOK) > 0 && n.get(ApiLook.UNSENT) > 0 && n.get(ApiLook.FINE) > 0, n.toString());
    }
}
