package themythofcrawl.app;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.SiteTraffic;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Service;

import static org.junit.jupiter.api.Assertions.*;

/** V_16.14: a row /users/{id} of the Excel list holds the users, not the functions next to them that the list forgot. */
class V1614ExcelRowTest {
    private static final Service S = new Service("shop.test", 443, true);

    static TargetList excel(String... rows) {
        List<List<Object>> l = new ArrayList<>();
        l.add(List.of("STT", "PROTOCOL", "PATH"));
        for (String r : rows) {
            String[] mp = r.split(" ");
            l.add(List.of(String.valueOf(l.size()), mp[0], mp[1]));
        }
        return TargetList.fromRows(l, "danh_sach.xlsx", "S");
    }

    static SiteTraffic.Sent call(String method, String path, String json) {
        return SiteTraffic.sent(method, "shop.test", path, 200, "application/json", json, "POST".equals(method) ? "{}" : null, Map.of(), "");
    }

    private static final String USER = "{\"user\":\"%s\",\"mail\":\"x\",\"phone\":\"1\",\"role\":\"y\"}";

    private static Integer row(Engine e, String method, String path) {
        var t = e.sameApi().row(method, path, S);
        return t == null ? null : t.rowNo();
    }

    @Test
    void theRowOfTheUsersDoesNotSwallowFunctions() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            e.setTargets(excel("GET /api/users/{id}", "GET /api/users/export", "POST /api/users/{id}/lock"));
            for (String u : List.of("an", "binh", "nguyen-van-c", "15", "d@x.vn")) {
                V1614LinesTest.capture(e, call("GET", "/api/users/" + u, USER.formatted(u)));
            }
            V1614LinesTest.capture(e, call("GET", "/api/users/export", "{\"file\":\"a.xlsx\",\"rows\":4}"));
            V1614LinesTest.capture(e, call("GET", "/api/users/me", USER.formatted("an")));
            V1614LinesTest.capture(e, call("GET", "/api/users/search", "{\"items\":[],\"total\":0}"));
            V1614LinesTest.capture(e, call("GET", "/api/users/newest", "{\"items\":[],\"total\":0}"));
            V1614LinesTest.capture(e, call("GET", "/api/users/vip", "{\"items\":[{\"user\":\"an\",\"since\":1}],\"total\":1}"));
            e.sameApi().settleNow();
            Map<String, ApiGroup> by = new java.util.TreeMap<>();
            e.groups().forEach(g -> g.calls().stream().map(CallSeen::path).forEach(p -> assertNull(by.put(p, g), p)));
            ApiGroup users = by.get("/api/users/an");
            for (String u : List.of("binh", "nguyen-van-c", "15", "d@x.vn")) {
                assertSame(users, by.get("/api/users/" + u), u);
            }
            int first = users.target().rowNo();
            assertEquals(first, row(e, "GET", "/api/users/chi"), "người chưa gặp vẫn thuộc dòng Excel của người dùng");
            assertEquals(first + 1, by.get("/api/users/export").target().rowNo(), "dòng ghi rõ luôn thắng dòng có {id}");
            assertEquals(first + 1, row(e, "GET", "/api/users/export"));
            for (String f : List.of("me", "search", "newest")) {
                assertNotSame(users, by.get("/api/users/" + f), f);
                assertNull(by.get("/api/users/" + f).target(), f + " là chức năng thiếu trong file Excel");
                assertNull(row(e, "GET", "/api/users/" + f), f);
            }
            assertNotSame(users, by.get("/api/users/vip"), "trả lời khác hẳn các người dùng khác");
            assertNull(by.get("/api/users/vip").target());
            // a function nobody called yet: the server or a teammate may have it
            assertNull(row(e, "GET", "/api/users/import"));
            assertNull(row(e, "POST", "/api/users/all/lock"));
            assertEquals(first + 2, row(e, "POST", "/api/users/an/lock"));
        } finally {
            e.close();
        }
    }

    /** Before anything was called on that host the names of functions are still kept apart. */
    @Test
    void theSameWithoutAnyCapture() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            e.setTargets(excel("GET /api/users/{id}", "GET /api/users/export"));
            Integer users = row(e, "GET", "/api/users/an");
            assertNotNull(users);
            assertEquals(users, row(e, "GET", "/api/users/15"));
            assertEquals(users + 1, row(e, "GET", "/api/users/export"));
            assertNull(row(e, "GET", "/api/users/me"));
            assertNull(row(e, "GET", "/api/users/search"));
        } finally {
            e.close();
        }
    }

    /** Another list, other rows; no list, no rows. What the first list said about the APIs does not stay behind. */
    @Test
    void anotherListTakesOver() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            for (String u : List.of("an", "binh")) {
                V1614LinesTest.capture(e, SiteTraffic.sent("GET", "shop.test", "/api/tag/" + u, 204, null, null, null, Map.of(), ""));
            }
            e.sameApi().settleNow();
            assertEquals(2, e.groups().size(), "không có gì chứng minh là một API");
            e.setTargets(excel("GET /api/tag/{ten}"));
            e.sameApi().settleNow();
            assertEquals(1, e.groups().size());
            assertNotNull(e.groups().get(0).target());
            e.setTargets(excel("GET /api/khac/{ten}"));
            e.sameApi().settleNow();
            assertEquals(2, e.groups().size(), "file mới không có dòng đó nữa");
            assertTrue(e.groups().stream().allMatch(g -> g.target() == null));
            e.setTargets(excel("GET /api/tag/{ten}", "GET /api/tag/binh"));
            e.sameApi().settleNow();
            assertEquals(2, e.groups().size());
            assertEquals(2, e.groups().stream().map(g -> g.target().rowNo()).distinct().count());
        } finally {
            e.close();
        }
    }
}
