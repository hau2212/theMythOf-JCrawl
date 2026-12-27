package themythofcrawl.excel;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.core.Text;

/** V_16.21: a request is compared only with the rows whose beginning it has; the row found must be the one that looking at all finds. */
class V1621ManyRowsTest {
    private static final int SEEDS = Integer.getInteger("seeds", 1500);
    private static final String[] PARTS = {"api", "API", "Users", "users", "{id}", ":id", "*", "12", "tên", "TÊN", "straße", "STRASSE", "İstanbul", "a{id}b", "v1", "x.y", "(a)", "K", "\u212a"};

    /** As it was before: every row of the method, one after the other. */
    private static TargetEntry slow(TargetList t, String method, String path, String host, boolean ids, TargetList.QueryMode q) {
        String p = PathMatch.normalize(path), at = host == null ? null : PathMatch.bareHost(host);
        Map<String, List<String>> params = path.contains("?") ? PathMatch.parseQuery(path) : Map.of();
        List<TargetEntry> rows = new ArrayList<>(t.entries().stream().filter(e -> e.methods().contains(Text.nz(method).toUpperCase())).toList());
        rows.addAll(t.entries().stream().filter(e -> e.methods().contains(PathMatch.ANY_METHOD)).toList());
        TargetEntry best = null;
        List<Integer> key = null;
        for (TargetEntry e : rows) {
            if (e.host() != null && at != null && !e.host().equals(at) || !e.patterns(ids).exact().matcher(p).matches()) {
                continue;
            }
            boolean use = q != TargetList.QueryMode.IGNORE && !e.query().isEmpty(), fits = !use || e.queryOk(params, q == TargetList.QueryMode.NAMES ? "names" : "values");
            List<Integer> k = List.of(fits ? 1 : 0, e.host() != null && at != null ? 1 : 0, use && fits ? e.query().size() : 0, e.patterns(ids).literal(), -e.line());
            int i = 0;
            while (key != null && i < k.size() && k.get(i).equals(key.get(i))) {
                i++;
            }
            if (key == null || i < k.size() && k.get(i) > key.get(i)) {
                best = e;
                key = k;
            }
        }
        return best;
    }

    private static String path(Random r, boolean row) {
        StringBuilder s = new StringBuilder(row && r.nextInt(8) == 0 ? "https://a.test" : "");
        for (int i = r.nextInt(5); i > 0; i--) {
            s.append('/').append(PARTS[r.nextInt(PARTS.length)]);
        }
        s.append(s.isEmpty() || r.nextInt(6) == 0 ? "/" : "").append(r.nextInt(7) == 0 ? "?a=" + r.nextInt(2) : "");
        return s.toString();
    }

    @Test
    void theSameRowAsLookingAtAll() {
        int found = 0;
        for (long seed = 1; seed <= SEEDS; seed++) {
            Random r = new Random(seed);
            List<List<Object>> rows = new ArrayList<>(List.of(List.of("STT", "PROTOCOL", "PATH")));
            for (int i = 0; i < 25; i++) {
                rows.add(List.of(String.valueOf(i + 1), List.of("GET", "POST", "*", "GET, PUT").get(r.nextInt(4)), path(r, true)));
            }
            TargetList t = TargetList.fromRows(rows, "a.xlsx", "S");
            for (int i = 0; i < 25; i++) {
                String p = path(r, false), m = r.nextInt(4) == 0 ? "post" : "GET", host = r.nextInt(3) == 0 ? "b.test" : "a.test";
                boolean ids = r.nextBoolean();
                TargetList.QueryMode q = TargetList.QueryMode.values()[r.nextInt(TargetList.QueryMode.values().length)];
                TargetEntry want = slow(t, m, p, host, ids, q);
                assertSame(want, t.match(m, p, false, host, ids, q), () -> m + " " + p + " in " + rows);
                found += want == null ? 0 : 1;
            }
        }
        assertTrue(found > SEEDS * 3, found + " found");
    }

    /** 10,000 rows, 20,000 requests: before, each request walked past all rows. */
    @Test
    @Speed
    void manyRowsStayQuick() {
        List<List<Object>> rows = new ArrayList<>(List.of(List.of("STT", "PROTOCOL", "PATH")));
        for (int i = 0; i < 10_000; i++) {
            rows.add(List.of(String.valueOf(i + 1), "GET", "/api/v1/loai" + i + "/{id}"));
        }
        TargetList t = TargetList.fromRows(rows, "a.xlsx", "S");
        t.match("GET", "/", false, "a.test", true, TargetList.QueryMode.NAMES);
        long t0 = System.nanoTime();
        for (int i = 0; i < 20_000; i++) {
            TargetEntry e = t.match("GET", "/api/v1/loai" + i + "/5", false, "a.test", true, TargetList.QueryMode.NAMES);
            assertTrue(i < 10_000 ? e.path().equals("/api/v1/loai" + i + "/{id}") : e == null);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(ms < 3000, ms + " ms");
    }
}
