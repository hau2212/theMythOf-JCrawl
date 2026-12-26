package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.SiteTraffic;
import themythofcrawl.excel.PathMatch;
import themythofcrawl.excel.PlaceholderCatalog.MatchKind;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Service;

/** V_16.21: a row with {num}, {uuid} or a part with a Regex holds its APIs as a row with {id} does, and nothing the part does not allow. */
class V1621LimitedRowTest {
    private static final Service S = new Service("shop.test", 443, true);
    private static final String USER = "{\"user\":\"%s\",\"mail\":\"x\",\"phone\":\"1\",\"role\":\"y\"}";

    private static void with(Consumer<Engine> run) {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            run.accept(e);
        } finally {
            e.close();
        }
    }

    private static void get(Engine e, String path, String json) {
        V1614LinesTest.capture(e, V1614ExcelRowTest.call("GET", path, json));
    }

    private static Map<String, ApiGroup> lines(Engine e) {
        e.sameApi().settleNow();
        Map<String, ApiGroup> by = new TreeMap<>();
        e.groups().forEach(g -> g.calls().stream().map(CallSeen::path).forEach(p -> assertNull(by.put(p, g), p)));
        return by;
    }

    private static String rowOf(ApiGroup g) {
        return g.target() == null ? null : g.target().path();
    }

    @Test
    void oneCallIsEnoughForItsRow() {
        with(e -> {
            e.placeholders().upsert("don", MatchKind.CUSTOM_REGEX, "ORD-\\d{4}", "");
            e.savePlaceholders();
            e.setTargets(V1614ExcelRowTest.excel("GET /api/users/{num}", "GET /api/files/{uuid}", "GET /api/orders/{don}", "GET /api/shops/{session}/x"));
            String file = "/api/files/" + UUID.nameUUIDFromBytes(new byte[] {1});
            for (String p : List.of("/api/users/12", file, "/api/orders/ORD-2024", "/api/shops/abc/x")) {
                get(e, p, USER.formatted("a"));
            }
            Map<String, ApiGroup> by = lines(e);
            assertEquals("/api/users/{num}", rowOf(by.get("/api/users/12")));
            assertEquals("/api/files/{uuid}", rowOf(by.get(file)));
            assertEquals("/api/orders/{don}", rowOf(by.get("/api/orders/ORD-2024")));
            assertEquals("/api/shops/{session}/x", rowOf(by.get("/api/shops/abc/x")));
            // the second one is the same API, without a question
            get(e, "/api/users/13", USER.formatted("b"));
            get(e, "/api/orders/ORD-2025", USER.formatted("b"));
            by = lines(e);
            assertSame(by.get("/api/users/12"), by.get("/api/users/13"));
            assertSame(by.get("/api/orders/ORD-2024"), by.get("/api/orders/ORD-2025"));
            assertEquals(4, e.groups().size());
        });
    }

    @Test
    void whatThePartDoesNotAllowStaysOutside() {
        with(e -> {
            e.setTargets(V1614ExcelRowTest.excel("GET /api/users/{num}"));
            get(e, "/api/users/12", USER.formatted("a"));
            get(e, "/api/users/13", USER.formatted("b"));
            get(e, "/api/users/export", "{\"file\":\"a.xlsx\",\"rows\":4}");
            get(e, "/api/users/vip", "{\"items\":[{\"user\":\"an\",\"since\":1}],\"total\":1}");
            Map<String, ApiGroup> by = lines(e);
            assertNotNull(by.get("/api/users/12").target());
            for (String p : List.of("/api/users/export", "/api/users/vip")) {
                assertNull(by.get(p).target(), p);
                assertNotSame(by.get("/api/users/12"), by.get(p));
            }
            assertNull(e.sameApi().row("GET", "/api/users/chi", S));
            assertNotNull(e.sameApi().row("GET", "/api/users/99", S));
        });
    }

    /** Two rows that differ only in what may stand there are two APIs: a value goes to the row the list gives it. */
    @Test
    void twoRowsAtOnePlaceStayTwoApis() {
        for (List<String> names : List.of(List.of("num", "slug"), List.of("zso", "aten"))) {
            with(e -> {
                e.placeholders().upsert(names.get(0), MatchKind.NUMERIC, "", "");
                e.placeholders().upsert(names.get(1), MatchKind.ALPHANUMERIC, "", "");
                e.savePlaceholders();
                String first = "/api/san-pham/{" + names.get(0) + "}", second = "/api/san-pham/{" + names.get(1) + "}";
                e.setTargets(V1614ExcelRowTest.excel("GET " + first, "GET " + second));
                for (String v : List.of("15", "ao-thun", "16", "quan-dai", "17")) {
                    get(e, "/api/san-pham/" + v, USER.formatted(v));
                }
                Map<String, ApiGroup> by = lines(e);
                for (String v : List.of("15", "16", "17")) {
                    assertEquals(first, rowOf(by.get("/api/san-pham/" + v)), v);
                }
                assertEquals(second, rowOf(by.get("/api/san-pham/ao-thun")));
                assertEquals(second, rowOf(by.get("/api/san-pham/quan-dai")));
                assertEquals(2, e.groups().size());
            });
        }
    }

    /** Another kind for a part counts at once for what was captured before, and back again. */
    @Test
    void anotherKindCountsForWhatWasCaptured() {
        with(e -> {
            e.setTargets(V1614ExcelRowTest.excel("GET /api/users/{id}", "GET /api/users/{id}/roles/{id}"));
            for (String p : List.of("/api/users/12", "/api/users/an", "/api/users/12/roles/3")) {
                get(e, p, USER.formatted("a"));
            }
            assertEquals(2, e.groups().size());
            for (int round = 0; round < 3; round++) {
                e.placeholders().upsert("id", MatchKind.NUMERIC, "", "");
                e.savePlaceholders();
                Quiet.flush(e);
                Map<String, ApiGroup> by = lines(e);
                assertEquals("/api/users/{id}", rowOf(by.get("/api/users/12")));
                assertEquals("/api/users/{id}/roles/{id}", rowOf(by.get("/api/users/12/roles/3")));
                assertNull(by.get("/api/users/an").target());
                e.placeholders().upsert("id", MatchKind.ANY_SEGMENT, "", "");
                e.savePlaceholders();
                Quiet.flush(e);
                by = lines(e);
                assertSame(by.get("/api/users/12"), by.get("/api/users/an"));
                assertEquals(2, e.groups().size());
            }
        });
    }

    // ------------------------------------------------------------------ versions
    /** 1.0 and 2.0, 2023-10 and 2024-01 in front of the modules are versions, not coordinates or dates: two APIs in one line would hide one. */
    @Test
    void versionsOfAnApiStayApart() {
        for (List<String> two : List.of(List.of("/api/1.0/users", "/api/2.0/users"), List.of("/1.1/users", "/1.10/users"), List.of("/rest/api/3.1/x", "/rest/api/3.2/x"), List.of("/kho/api/2.0/don", "/kho/api/2.1/don"),
                List.of("/api/2023-10/don", "/api/2024-01/don"), List.of("/2010-04-01/Accounts", "/2015-03-31/Accounts"), List.of("/api/v1/users", "/api/v2/users"))) {
            with(e -> {
                for (String p : two) {
                    get(e, p, USER.formatted("a"));
                }
                Map<String, ApiGroup> by = lines(e);
                assertNotSame(by.get(two.get(0)), by.get(two.get(1)), two.toString());
                assertEquals(two.get(0), e.sameApi().template(by.get(two.get(0))));
            });
        }
        with(e -> {
            for (String p : List.of("/lich/2026-12-01", "/lich/2026-12-02", "/ban-do/10.762622/106.660172", "/ban-do/21.028511/105.804817", "/ban-do/-1.5/36.82")) {
                get(e, p, USER.formatted("a"));
            }
            Map<String, ApiGroup> by = lines(e);
            assertSame(by.get("/lich/2026-12-01"), by.get("/lich/2026-12-02"), "a date below a module is a value");
            assertSame(by.get("/ban-do/10.762622/106.660172"), by.get("/ban-do/21.028511/105.804817"));
        });
    }

    // ------------------------------------------------------------------ real APIs
    private static Map<String, List<String[]>> real() throws Exception {
        Map<String, List<String[]>> out = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(V1621LimitedRowTest.class.getResourceAsStream("/nhanh_that.tsv.gz")), StandardCharsets.UTF_8))) {
            for (String s = r.readLine(); s != null; s = r.readLine()) {
                String[] c = s.split("\t");
                out.computeIfAbsent(c[0], k -> new ArrayList<>()).add(new String[] {c[2], c[3]});
            }
        }
        return out;
    }

    /**
     * The APIs of real sites, every changing part limited to one kind: each call has the row the list gives it, no two rows
     * share a line, and it does not matter that the parts are limited.
     */
    @Test
    void realListsWithLimitedPartsFindEveryApi() throws Exception {
        MatchKind[] kinds = {MatchKind.NUMERIC, MatchKind.UUID, MatchKind.CUSTOM_REGEX, MatchKind.ID_LIKE};
        int seen = 0, sites = 0;
        for (Map.Entry<String, List<String[]>> site : real().entrySet()) {
            Set<String> rows = new LinkedHashSet<>();
            for (String[] c : site.getValue()) {
                if (rows.size() < 60 && c[1].contains("{") && !c[1].contains("?") && c[1].length() < 180) {
                    rows.add(c[0] + " " + c[1]);
                }
            }
            if (rows.size() < 5 || ++sites > Integer.getInteger("sites", 12)) {
                continue;
            }
            int[] n = {0};
            with(e -> {
                Random r = new Random(site.getKey().hashCode());
                Map<String, MatchKind> of = new HashMap<>();
                for (String s : rows) {
                    var m = java.util.regex.Pattern.compile("\\{([^}]+)}").matcher(s);
                    while (m.find()) {
                        MatchKind k = kinds[r.nextInt(kinds.length)];
                        if (of.putIfAbsent(m.group(1).toLowerCase(), k) == null) {
                            e.placeholders().upsert(m.group(1), k, "[A-Z]{3}-\\d{4}", "");
                        }
                    }
                }
                e.savePlaceholders();
                e.setTargets(V1614ExcelRowTest.excel(rows.toArray(String[]::new)));
                Map<String, String> want = new LinkedHashMap<>();
                for (int round = 0; round < 2; round++) {
                    for (String s : rows) {
                        String[] mp = s.split(" ", 2);
                        var m = java.util.regex.Pattern.compile("\\{([^}]+)}").matcher(mp[1]);
                        StringBuilder path = new StringBuilder();
                        while (m.find()) {
                            m.appendReplacement(path, switch (of.get(m.group(1).toLowerCase())) {
                                case NUMERIC -> String.valueOf(1 + r.nextInt(90_000));
                                case UUID -> new UUID(r.nextLong(), r.nextLong()).toString();
                                case CUSTOM_REGEX -> "ORD-" + (1000 + r.nextInt(9000));
                                default -> "k" + (10 + r.nextInt(900_000));
                            });
                        }
                        m.appendTail(path);
                        TargetEntry t = e.targetMatch(mp[0], path.toString(), "shop.test");
                        assertNotNull(t, s + " made " + path);
                        want.put(mp[0] + " " + path, t.rowNo() + "");
                        V1614LinesTest.capture(e, SiteTraffic.sent(mp[0], "shop.test", path.toString(), 200, "application/json", "{\"ten\":\"a\",\"so\":1}", "GET".equals(mp[0]) ? null : "{}", Map.of(), ""));
                    }
                }
                e.sameApi().settleNow();
                Map<String, String> got = new HashMap<>();
                for (ApiGroup g : e.groups()) {
                    Set<String> mine = new LinkedHashSet<>();
                    for (CallSeen c : g.calls()) {
                        String k = g.method() + " " + c.path();
                        mine.add(want.get(k));
                        got.put(k, g.target() == null ? "-" : g.target().rowNo() + "");
                    }
                    assertEquals(1, mine.size(), site.getKey() + ": one line for the rows " + mine + " " + g.path());
                }
                want.forEach((k, v) -> assertEquals(v, got.get(k), () -> site.getKey() + " " + of + ": " + k + e.groups().stream().filter(g -> g.calls().stream().anyMatch(c -> k.endsWith(" " + c.path())))
                        .map(g -> "\n" + e.sameApi().template(g) + " " + g.calls().size() + " " + e.sameApi().row(g.method(), g.path(), S)).toList()));
                n[0] = want.size();
            });
            seen += n[0];
        }
        assertTrue(seen > 300, "" + seen);
    }

    @Test
    void theKindOfARowIsReadWithoutTheCatalogOfAnother() {
        assertEquals("[^/]+", PathMatch.segment("{x}", false, null).regex());
        assertEquals("[^/]+", PathMatch.segment(":x", false, null).regex());
    }
}
